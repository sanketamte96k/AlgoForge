package com.algoforge.service.marketdata.historical;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ConflictException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataGapEntity;
import com.algoforge.enums.MarketDataGapCause;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.HistoricalDataJobRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataGapRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.MarketDataGapResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Persistent missing-interval tracking and reconciliation service for {@code market_data_gaps}.
 * Detects exact contiguous missing candle intervals from stored {@code historical_candles},
 * merges overlapping/adjacent open gaps atomically under {@code InstrumentEntity} pessimistic lock,
 * validates repair-job scope equality, and resolves gaps only after verified candles exist in DB.
 */
@Service
public class HistoricalGapTrackingService {

    private static final int TIMESTAMP_SCAN_PAGE_SIZE = 4000;
    private static final int MAX_DETAIL_LEN = 255;

    public record Interval(Instant startUtc, Instant endUtc) {
    }

    private final HistoricalCandleRepository candleRepository;
    private final HistoricalDataJobRepository jobRepository;
    private final MarketDataGapRepository gapRepository;
    private final InstrumentRepository instrumentRepository;
    private final HistoricalCandleValidationService validationService;
    private final HistoricalMonitoringHelper monitoringHelper;

    public HistoricalGapTrackingService(
        HistoricalCandleRepository candleRepository,
        HistoricalDataJobRepository jobRepository,
        MarketDataGapRepository gapRepository,
        InstrumentRepository instrumentRepository,
        HistoricalCandleValidationService validationService,
        HistoricalMonitoringHelper monitoringHelper
    ) {
        this.candleRepository = Objects.requireNonNull(candleRepository);
        this.jobRepository = Objects.requireNonNull(jobRepository);
        this.gapRepository = Objects.requireNonNull(gapRepository);
        this.instrumentRepository = Objects.requireNonNull(instrumentRepository);
        this.validationService = Objects.requireNonNull(validationService);
        this.monitoringHelper = Objects.requireNonNull(monitoringHelper);
    }

    /**
     * Scans stored candles in {@code [rangeStartUtc, effectiveClosedEndUtc)}, merges newly missing
     * intervals into {@code market_data_gaps}, splits/shrinks partially filled open gaps, and marks
     * completely filled gaps {@code RESOLVED}.
     */
    @Transactional
    public List<Interval> reconcileRangeAgainstStoredCandles(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        StrategyTimeframe timeframe,
        Instant rangeStartUtc,
        Instant effectiveClosedEndUtc,
        HistoricalDataJobEntity activeJob,
        MarketDataGapCause causeIfMissing,
        String note,
        Instant nowUtc
    ) {
        Objects.requireNonNull(exchange, "exchange must not be null");
        Objects.requireNonNull(instrument, "instrument must not be null");
        Objects.requireNonNull(timeframe, "timeframe must not be null");

        if (!rangeStartUtc.isBefore(effectiveClosedEndUtc)) {
            return List.of();
        }

        // Acquire instrument write lock first for deterministic lock ordering with job mutations
        instrumentRepository.findByIdForUpdate(instrument.getId());

        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        List<Interval> missingIntervals = findMissingIntervalsFromStoredCandles(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            rangeStartUtc,
            effectiveClosedEndUtc,
            stepSeconds
        );

        List<MarketDataGapEntity> overlappingOrAdjacent = gapRepository.findOverlappingOrAdjacentForUpdate(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            rangeStartUtc,
            effectiveClosedEndUtc
        );

        Instant mergedWindowStart = rangeStartUtc;
        Instant mergedWindowEnd = effectiveClosedEndUtc;
        for (MarketDataGapEntity existing : overlappingOrAdjacent) {
            if (existing.getGapStatus() == MarketDataGapStatus.RESOLVED) {
                continue;
            }
            if (existing.getGapStartUtc().isBefore(mergedWindowStart)) {
                mergedWindowStart = existing.getGapStartUtc();
            }
            if (existing.getGapEndUtc().isAfter(mergedWindowEnd)) {
                mergedWindowEnd = existing.getGapEndUtc();
            }
        }

        List<Interval> finalMissingIntervals;
        if (mergedWindowStart.equals(rangeStartUtc) && mergedWindowEnd.equals(effectiveClosedEndUtc)) {
            finalMissingIntervals = missingIntervals;
        } else {
            finalMissingIntervals = findMissingIntervalsFromStoredCandles(
                exchange.getId(),
                instrument.getId(),
                timeframe,
                mergedWindowStart,
                mergedWindowEnd,
                stepSeconds
            );
        }

        List<MarketDataGapEntity> activeOverlapping = overlappingOrAdjacent.stream()
            .filter(g -> g.getGapStatus() != MarketDataGapStatus.RESOLVED)
            .sorted(Comparator.comparing(MarketDataGapEntity::getGapStartUtc))
            .toList();

        if (finalMissingIntervals.isEmpty()) {
            resolveGaps(activeOverlapping, activeJob, nowUtc);
            return List.of();
        }

        if (activeOverlapping.isEmpty()) {
            MarketDataGapCause resolvedCause = causeIfMissing != null ? causeIfMissing : MarketDataGapCause.UNKNOWN;
            for (Interval missing : finalMissingIntervals) {
                MarketDataGapEntity created = newGapEntity(
                    exchange,
                    instrument,
                    timeframe,
                    missing,
                    stepSeconds,
                    resolvedCause,
                    activeJob,
                    nowUtc,
                    note
                );
                gapRepository.save(created);
            }
            emitGapDetectedEvent(instrument.getSymbol(), timeframe, finalMissingIntervals, resolvedCause, activeJob);
            return finalMissingIntervals;
        }

        // Preserve earliest detectedAtUtc & original historicalDataJob across merged gaps
        Instant earliestDetected = activeOverlapping.stream()
            .map(MarketDataGapEntity::getDetectedAtUtc)
            .filter(Objects::nonNull)
            .min(Comparator.naturalOrder())
            .orElse(nowUtc);
        HistoricalDataJobEntity earliestOriginJob = activeOverlapping.get(0).getHistoricalDataJob() != null
            ? activeOverlapping.get(0).getHistoricalDataJob()
            : activeJob;
        MarketDataGapCause preservedOrNewCause = determineGapCause(activeOverlapping, causeIfMissing);

        // Delete superseded non-resolved rows before re-inserting normalized contiguous missing intervals
        // while keeping RESOLVED audit rows untouched unless identical gap_start_utc exists.
        gapRepository.deleteAllInBatch(activeOverlapping);
        gapRepository.flush();

        // Guard against unique constraint uq_mdg_scope_start if an old RESOLVED row had exact same start
        for (Interval missing : finalMissingIntervals) {
            MarketDataGapEntity existingSameStart = gapRepository.findByExchange_IdAndInstrument_IdAndTimeframeAndGapStartUtc(
                exchange.getId(),
                instrument.getId(),
                timeframe,
                missing.startUtc()
            ).orElse(null);

            long missingBars = Duration.between(missing.startUtc(), missing.endUtc()).getSeconds() / stepSeconds;
            if (existingSameStart != null) {
                existingSameStart.setGapEndUtc(missing.endUtc());
                existingSameStart.setMissingBarsCount((int) Math.min(Integer.MAX_VALUE, missingBars));
                existingSameStart.setGapStatus(MarketDataGapStatus.OPEN);
                existingSameStart.setGapCause(preservedOrNewCause);
                existingSameStart.setResolvedAtUtc(null);
                if (existingSameStart.getDetectedAtUtc().isAfter(earliestDetected)) {
                    existingSameStart.setDetectedAtUtc(earliestDetected);
                }
                if (activeJob != null) {
                    existingSameStart.setRepairJob(activeJob);
                }
                existingSameStart.setDetail(truncateDetail(note));
                gapRepository.save(existingSameStart);
            } else {
                MarketDataGapEntity created = newGapEntity(
                    exchange,
                    instrument,
                    timeframe,
                    missing,
                    stepSeconds,
                    preservedOrNewCause,
                    earliestOriginJob,
                    earliestDetected,
                    note
                );
                if (activeJob != null && earliestOriginJob != null && !activeJob.getId().equals(earliestOriginJob.getId())) {
                    created.setRepairJob(activeJob);
                }
                gapRepository.save(created);
            }
        }

        emitGapDetectedEvent(instrument.getSymbol(), timeframe, finalMissingIntervals, preservedOrNewCause, activeJob);
        return finalMissingIntervals;
    }

    /**
     * Records an explicit gap interval (for example when an API call fails mid-run after retries
     * or hits rate limiting), merging cleanly with any overlapping/adjacent active gaps.
     */
    @Transactional
    public MarketDataGapEntity recordExplicitFailureGap(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        StrategyTimeframe timeframe,
        Instant gapStartUtc,
        Instant gapEndUtc,
        HistoricalDataJobEntity originJob,
        MarketDataGapCause cause,
        String note,
        Instant nowUtc
    ) {
        if (!gapStartUtc.isBefore(gapEndUtc)) {
            return null;
        }
        List<Interval> recorded = reconcileRangeAgainstStoredCandles(
            exchange,
            instrument,
            timeframe,
            gapStartUtc,
            gapEndUtc,
            originJob,
            cause,
            note,
            nowUtc
        );
        if (recorded.isEmpty()) {
            return null;
        }
        return gapRepository.findByExchange_IdAndInstrument_IdAndTimeframeAndGapStartUtc(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            recorded.get(0).startUtc()
        ).orElse(null);
    }

    /**
     * Validates that a targeted repair job matches the exact exchange, instrument, and timeframe of
     * the target gap, and transitions the gap to {@code BACKFILLING}.
     */
    @Transactional
    public MarketDataGapEntity bindRepairJobToGap(UUID gapUuid, UUID repairJobUuid, Instant nowUtc) {
        MarketDataGapEntity gap = gapRepository.findByExternalUuid(gapUuid)
            .orElseThrow(() -> new ResourceNotFoundException("MarketDataGap", gapUuid.toString()));
        instrumentRepository.findByIdForUpdate(gap.getInstrument().getId());
        gap = gapRepository.findByExternalUuid(gapUuid)
            .orElseThrow(() -> new ResourceNotFoundException("MarketDataGap", gapUuid.toString()));
        HistoricalDataJobEntity repairJob = jobRepository.findByExternalUuidForUpdate(repairJobUuid)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", repairJobUuid.toString()));

        if (!gap.getExchange().getId().equals(repairJob.getExchange().getId())
            || !gap.getInstrument().getId().equals(repairJob.getInstrument().getId())
            || gap.getTimeframe() != repairJob.getTimeframe()) {
            throw new BusinessRuleViolationException(
                "GAP_REPAIR_SCOPE_MISMATCH",
                "Repair job exchange, instrument, and timeframe must match the target gap exactly."
            );
        }
        if (gap.getGapStatus() == MarketDataGapStatus.RESOLVED) {
            throw new ConflictException("GAP_ALREADY_RESOLVED", "Gap is already resolved.");
        }
        if (gap.getGapStatus() == MarketDataGapStatus.BACKFILLING
            && gap.getRepairJob() != null
            && !gap.getRepairJob().getId().equals(repairJob.getId())) {
            throw new ConflictException("GAP_REPAIR_IN_PROGRESS", "Gap is already assigned to another active repair job.");
        }

        gap.setGapStatus(MarketDataGapStatus.BACKFILLING);
        gap.setRepairJob(repairJob);
        return gapRepository.save(gap);
    }

    @Transactional(readOnly = true)
    public MarketDataGapResponse toResponse(MarketDataGapEntity entity) {
        return new MarketDataGapResponse(
            entity.getExternalUuid(),
            entity.getInstrument().getSymbol(),
            null,
            entity.getExchange().getExchangeCode(),
            entity.getTimeframe().getCode(),
            entity.getGapStartUtc(),
            entity.getGapEndUtc(),
            entity.getMissingBarsCount() != null ? entity.getMissingBarsCount() : 0L,
            entity.getGapStatus(),
            entity.getGapCause(),
            entity.getDetectedAtUtc(),
            entity.getResolvedAtUtc(),
            entity.getHistoricalDataJob() != null ? entity.getHistoricalDataJob().getExternalUuid() : null,
            entity.getRepairJob() != null ? entity.getRepairJob().getExternalUuid() : null,
            entity.getDetail()
        );
    }

    /**
     * Scans {@code historical_candles} in bounded slices to find exact contiguous missing open
     * timestamps across {@code [rangeStartUtc, rangeEndUtc)}.
     */
    public List<Interval> findMissingIntervalsFromStoredCandles(
        Long exchangeId,
        Long instrumentId,
        StrategyTimeframe timeframe,
        Instant rangeStartUtc,
        Instant rangeEndUtc,
        long stepSeconds
    ) {
        List<Interval> missing = new ArrayList<>();
        Instant expectedCursor = validationService.alignFloorUtc(rangeStartUtc, timeframe);
        Instant boundEnd = validationService.alignFloorUtc(rangeEndUtc, timeframe);
        if (!expectedCursor.isBefore(boundEnd)) {
            return List.of();
        }

        Instant currentGapStart = null;
        int page = 0;
        while (true) {
            Slice<Instant> storedSlice = candleRepository.findOpenTimesInRange(
                exchangeId,
                instrumentId,
                timeframe,
                rangeStartUtc,
                boundEnd,
                PageRequest.of(page, TIMESTAMP_SCAN_PAGE_SIZE)
            );
            for (Instant storedTime : storedSlice.getContent()) {
                if (storedTime.isBefore(expectedCursor)) {
                    continue;
                }
                if (storedTime.isAfter(expectedCursor)) {
                    if (currentGapStart == null) {
                        currentGapStart = expectedCursor;
                    }
                    missing.add(new Interval(currentGapStart, storedTime));
                    currentGapStart = null;
                }
                expectedCursor = storedTime.plusSeconds(stepSeconds);
            }
            if (!storedSlice.hasNext()) {
                break;
            }
            page++;
        }

        if (expectedCursor.isBefore(boundEnd)) {
            missing.add(new Interval(currentGapStart != null ? currentGapStart : expectedCursor, boundEnd));
        }
        return List.copyOf(missing);
    }

    private void resolveGaps(
        List<MarketDataGapEntity> activeOverlapping,
        HistoricalDataJobEntity repairJob,
        Instant nowUtc
    ) {
        if (activeOverlapping.isEmpty()) {
            return;
        }
        for (MarketDataGapEntity gap : activeOverlapping) {
            gap.setGapStatus(MarketDataGapStatus.RESOLVED);
            gap.setResolvedAtUtc(nowUtc);
            if (repairJob != null) {
                gap.setRepairJob(repairJob);
            }
        }
        gapRepository.saveAll(activeOverlapping);
        monitoringHelper.recordEvent(
            "HISTORICAL_GAP_RESOLVED",
            SystemEventSeverity.INFO,
            repairJob != null ? repairJob.getExternalUuid().toString() : null,
            Map.of(
                "resolvedGapCount", activeOverlapping.size(),
                "exchange", activeOverlapping.get(0).getExchange().getExchangeCode(),
                "symbol", activeOverlapping.get(0).getInstrument().getSymbol(),
                "timeframe", activeOverlapping.get(0).getTimeframe().getCode()
            )
        );
    }

    private static MarketDataGapEntity newGapEntity(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        StrategyTimeframe timeframe,
        Interval missing,
        long stepSeconds,
        MarketDataGapCause cause,
        HistoricalDataJobEntity originJob,
        Instant detectedAtUtc,
        String note
    ) {
        long missingCount = Duration.between(missing.startUtc(), missing.endUtc()).getSeconds() / stepSeconds;
        MarketDataGapEntity gap = new MarketDataGapEntity();
        gap.setExternalUuid(UUID.randomUUID());
        gap.setExchange(exchange);
        gap.setInstrument(instrument);
        gap.setTimeframe(timeframe);
        gap.setGapStartUtc(missing.startUtc());
        gap.setGapEndUtc(missing.endUtc());
        gap.setMissingBarsCount((int) Math.min(Integer.MAX_VALUE, missingCount));
        gap.setGapStatus(MarketDataGapStatus.OPEN);
        gap.setGapCause(cause != null ? cause : MarketDataGapCause.UNKNOWN);
        gap.setDetectedAtUtc(detectedAtUtc);
        gap.setHistoricalDataJob(originJob);
        gap.setDetail(truncateDetail(note));
        return gap;
    }

    private static MarketDataGapCause determineGapCause(
        List<MarketDataGapEntity> existingGaps,
        MarketDataGapCause incomingCause
    ) {
        if (incomingCause != null && incomingCause != MarketDataGapCause.UNKNOWN) {
            return incomingCause;
        }
        return existingGaps.stream()
            .map(MarketDataGapEntity::getGapCause)
            .filter(c -> c != null && c != MarketDataGapCause.UNKNOWN)
            .findFirst()
            .orElse(MarketDataGapCause.UNKNOWN);
    }

    private void emitGapDetectedEvent(
        String symbol,
        StrategyTimeframe timeframe,
        List<Interval> intervals,
        MarketDataGapCause cause,
        HistoricalDataJobEntity job
    ) {
        monitoringHelper.recordEvent(
            "HISTORICAL_GAP_DETECTED",
            SystemEventSeverity.WARNING,
            job != null ? job.getExternalUuid().toString() : null,
            Map.of(
                "symbol", symbol,
                "timeframe", timeframe.getCode(),
                "gapCount", intervals.size(),
                "firstGapStartUtc", intervals.get(0).startUtc().toString(),
                "lastGapEndUtc", intervals.get(intervals.size() - 1).endUtc().toString(),
                "cause", cause.name()
            )
        );
    }

    private static String truncateDetail(String detail) {
        if (detail == null || detail.isBlank()) {
            return null;
        }
        String trimmed = detail.trim();
        return trimmed.length() <= MAX_DETAIL_LEN ? trimmed : trimmed.substring(0, MAX_DETAIL_LEN);
    }
}
