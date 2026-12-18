package com.algoforge.service.marketdata.historical;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataGapEntity;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.HistoricalDataJobRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataGapRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalCandleResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalCoverageSummaryResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalIngestionJobResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalJobProgressResponse;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.MarketDataGapResponse;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService.NormalizedTimeRange;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Strictly read-only query service serving persisted MySQL historical candles, backfill job
 * metadata/progress, missing-interval gap listings, and honest range coverage summaries. Never
 * synthesizes or interpolates candles.
 */
@Service
public class HistoricalDataQueryService {

    private static final BigDecimal HUNDRED = new BigDecimal("100.00");

    private final MarketDataProperties properties;
    private final ExchangeRepository exchangeRepository;
    private final InstrumentRepository instrumentRepository;
    private final HistoricalDataJobRepository jobRepository;
    private final HistoricalCandleRepository candleRepository;
    private final MarketDataGapRepository gapRepository;
    private final HistoricalCandleValidationService validationService;

    public HistoricalDataQueryService(
        MarketDataProperties properties,
        ExchangeRepository exchangeRepository,
        InstrumentRepository instrumentRepository,
        HistoricalDataJobRepository jobRepository,
        HistoricalCandleRepository candleRepository,
        MarketDataGapRepository gapRepository,
        HistoricalCandleValidationService validationService
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.exchangeRepository = Objects.requireNonNull(exchangeRepository);
        this.instrumentRepository = Objects.requireNonNull(instrumentRepository);
        this.jobRepository = Objects.requireNonNull(jobRepository);
        this.candleRepository = Objects.requireNonNull(candleRepository);
        this.gapRepository = Objects.requireNonNull(gapRepository);
        this.validationService = Objects.requireNonNull(validationService);
    }

    @Transactional(readOnly = true)
    public HistoricalIngestionJobResponse getJob(UUID jobUuid) {
        HistoricalDataJobEntity job = jobRepository.findByExternalUuid(jobUuid)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString()));
        return toJobResponse(job);
    }

    @Transactional(readOnly = true)
    public PagedData<HistoricalIngestionJobResponse> listJobs(
        String symbol,
        String timeframeCode,
        HistoricalDataJobStatus status,
        int page,
        int size
    ) {
        Long instrumentId = resolveOptionalInstrumentId(symbol);
        StrategyTimeframe timeframe = resolveOptionalTimeframe(timeframeCode);
        int boundedSize = boundPageSize(size);
        Page<HistoricalDataJobEntity> pageData = jobRepository.findFilteredJobs(
            instrumentId,
            timeframe,
            status,
            PageRequest.of(Math.max(0, page), boundedSize)
        );
        return PagedData.fromPage(pageData, this::toJobResponse);
    }

    @Transactional(readOnly = true)
    public HistoricalJobProgressResponse getJobProgress(UUID jobUuid) {
        HistoricalDataJobEntity job = jobRepository.findByExternalUuid(jobUuid)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString()));

        Instant now = Instant.now();
        long expectedClosed = validationService.countExpectedClosedCandles(
            job.getRangeStartUtc(),
            job.getRangeEndUtc(),
            job.getTimeframe(),
            now
        );

        BigDecimal completionPct = computeCheckpointProgressPct(job, expectedClosed, now);
        long openGapCount = gapRepository.countByExchange_IdAndInstrument_IdAndTimeframeAndGapStatusIn(
            job.getExchange().getId(),
            job.getInstrument().getId(),
            job.getTimeframe(),
            List.of(MarketDataGapStatus.OPEN, MarketDataGapStatus.BACKFILLING)
        );

        return new HistoricalJobProgressResponse(
            job.getExternalUuid(),
            job.getInstrument().getSymbol(),
            job.getTimeframe().getCode(),
            job.getJobStatus(),
            job.getRangeStartUtc(),
            job.getRangeEndUtc(),
            job.getLastCheckpointUtc(),
            expectedClosed,
            job.getCandlesFetched(),
            job.getCandlesInserted(),
            job.getDuplicateCandlesSkipped(),
            job.getInvalidCandlesRejected(),
            completionPct,
            openGapCount,
            job.getRetryCount(),
            job.getStartedAtUtc(),
            job.getCompletedAtUtc()
        );
    }

    @Transactional(readOnly = true)
    public PagedData<HistoricalCandleResponse> queryStoredCandles(
        String symbol,
        String timeframeCode,
        Instant fromUtc,
        Instant toUtc,
        boolean closedOnly,
        int page,
        int size
    ) {
        ApprovedInstrumentSpec spec = validationService.requireApprovedInstrument(symbol);
        StrategyTimeframe timeframe = validationService.requireSupportedTimeframe(timeframeCode);
        if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "fromUtc must be strictly before toUtc."
            );
        }

        ExchangeEntity exchange = requireDeltaExchange();
        InstrumentEntity instrument = requireInstrument(spec.canonicalSymbol());
        int boundedSize = boundPageSize(size);

        Page<HistoricalCandleEntity> candles = candleRepository.findStoredCandlesInRange(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            fromUtc,
            toUtc,
            closedOnly,
            PageRequest.of(Math.max(0, page), boundedSize)
        );

        return PagedData.fromPage(candles, c -> new HistoricalCandleResponse(
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
            c.getTimeframe().getCode(),
            c.getOpenTimeUtc(),
            c.getCloseTimeUtc(),
            c.getOpenPrice(),
            c.getHighPrice(),
            c.getLowPrice(),
            c.getClosePrice(),
            c.getVolume(),
            Boolean.TRUE.equals(c.getIsClosed()),
            c.getQualityFlag(),
            c.getMarketDataSource().getSourceCode(),
            Boolean.TRUE.equals(c.getArchivedInParquet())
        ));
    }

    @Transactional(readOnly = true)
    public PagedData<MarketDataGapResponse> listGaps(
        String symbol,
        String timeframeCode,
        MarketDataGapStatus status,
        Instant fromUtc,
        Instant toUtc,
        int page,
        int size
    ) {
        if (fromUtc != null && toUtc != null && !fromUtc.isBefore(toUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "fromUtc must be strictly before toUtc."
            );
        }
        Long instrumentId = resolveOptionalInstrumentId(symbol);
        StrategyTimeframe timeframe = resolveOptionalTimeframe(timeframeCode);
        int boundedSize = boundPageSize(size);

        Page<MarketDataGapEntity> gaps = gapRepository.findFilteredGaps(
            instrumentId,
            timeframe,
            status,
            fromUtc,
            toUtc,
            PageRequest.of(Math.max(0, page), boundedSize)
        );
        return PagedData.fromPage(gaps, this::toGapResponse);
    }

    @Transactional(readOnly = true)
    public HistoricalCoverageSummaryResponse getCoverageSummary(
        String symbol,
        String timeframeCode,
        Instant fromUtc,
        Instant toUtc
    ) {
        ApprovedInstrumentSpec spec = validationService.requireApprovedInstrument(symbol);
        StrategyTimeframe timeframe = validationService.requireSupportedTimeframe(timeframeCode);
        NormalizedTimeRange range = validationService.validateAndNormalizeRange(
            fromUtc,
            toUtc,
            timeframe,
            properties.getDeltaIndia().getHistoricalMaxRangeDays()
        );

        ExchangeEntity exchange = requireDeltaExchange();
        InstrumentEntity instrument = requireInstrument(spec.canonicalSymbol());
        Instant now = Instant.now();

        long expectedClosedCandles = validationService.countExpectedClosedCandles(
            range.rangeStartUtc(),
            range.rangeEndUtc(),
            timeframe,
            now
        );

        List<Object[]> summaryRows = candleRepository.summarizeCoverageInRange(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            range.rangeStartUtc(),
            range.rangeEndUtc()
        );
        Instant ingestedStart = null;
        Instant ingestedEnd = null;
        long totalStored = 0L;
        if (!summaryRows.isEmpty() && summaryRows.get(0) != null) {
            Object[] row = summaryRows.get(0);
            ingestedStart = (Instant) row[0];
            ingestedEnd = (Instant) row[1];
            totalStored = row[2] != null ? ((Number) row[2]).longValue() : 0L;
        }

        long cleanCandles = candleRepository.countByQualityInRange(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            CandleQualityFlag.CLEAN,
            range.rangeStartUtc(),
            range.rangeEndUtc()
        );
        long suspectCandles = candleRepository.countByQualityInRange(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            CandleQualityFlag.SUSPECT,
            range.rangeStartUtc(),
            range.rangeEndUtc()
        );

        HistoricalDataJobEntity latestBoundedJob = jobRepository
            .findTopByExchange_IdAndInstrument_IdAndTimeframeAndAvailableRangeStartUtcIsNotNullOrderByUpdatedAtUtcDescIdDesc(
                exchange.getId(),
                instrument.getId(),
                timeframe
            )
            .orElse(null);

        List<MarketDataGapEntity> overlappingGaps = gapRepository.findOverlappingGapsInRange(
            exchange.getId(),
            instrument.getId(),
            timeframe,
            range.rangeStartUtc(),
            range.rangeEndUtc()
        );
        List<MarketDataGapResponse> missingGapDtos = overlappingGaps.stream()
            .filter(g -> g.getGapStatus() != MarketDataGapStatus.RESOLVED)
            .map(this::toGapResponse)
            .toList();

        long openGapCount = overlappingGaps.stream()
            .filter(g -> g.getGapStatus() == MarketDataGapStatus.OPEN
                || g.getGapStatus() == MarketDataGapStatus.BACKFILLING)
            .count();
        long unrecoverableGapCount = overlappingGaps.stream()
            .filter(g -> g.getGapStatus() == MarketDataGapStatus.UNRECOVERABLE)
            .count();

        long missingEstimate = Math.max(0L, expectedClosedCandles - totalStored);
        BigDecimal completenessPct = computeCompletenessPct(totalStored, expectedClosedCandles);
        boolean complete = expectedClosedCandles > 0
            && totalStored >= expectedClosedCandles
            && openGapCount == 0
            && unrecoverableGapCount == 0;

        return new HistoricalCoverageSummaryResponse(
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
            exchange.getExchangeCode(),
            timeframe.getCode(),
            range.rangeStartUtc(),
            range.rangeEndUtc(),
            ingestedStart,
            ingestedEnd,
            latestBoundedJob != null ? latestBoundedJob.getAvailableRangeStartUtc() : null,
            latestBoundedJob != null ? latestBoundedJob.getAvailableRangeEndUtc() : null,
            expectedClosedCandles,
            totalStored,
            cleanCandles,
            suspectCandles,
            openGapCount,
            unrecoverableGapCount,
            missingEstimate,
            completenessPct,
            complete,
            missingGapDtos
        );
    }

    private HistoricalIngestionJobResponse toJobResponse(HistoricalDataJobEntity job) {
        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(job.getInstrument().getSymbol());
        return new HistoricalIngestionJobResponse(
            job.getExternalUuid(),
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
            job.getExchange().getExchangeCode(),
            job.getTimeframe().getCode(),
            job.getJobStatus(),
            job.getDataQualityStatus(),
            job.getRangeStartUtc(),
            job.getRangeEndUtc(),
            job.getLastCheckpointUtc(),
            job.getAvailableRangeStartUtc(),
            job.getAvailableRangeEndUtc(),
            job.getCandlesFetched(),
            job.getCandlesInserted(),
            job.getDuplicateCandlesSkipped(),
            job.getInvalidCandlesRejected(),
            job.getGapCount(),
            job.getRetryCount(),
            job.getFailureReason(),
            job.getTriggeredBy() != null ? job.getTriggeredBy().getExternalUuid() : null,
            job.getTriggeredBy() != null ? job.getTriggeredBy().getUsername() : null,
            job.getCreatedAtUtc(),
            job.getStartedAtUtc(),
            job.getCompletedAtUtc(),
            job.getUpdatedAtUtc()
        );
    }

    private MarketDataGapResponse toGapResponse(MarketDataGapEntity entity) {
        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(entity.getInstrument().getSymbol());
        return new MarketDataGapResponse(
            entity.getExternalUuid(),
            spec.canonicalSymbol(),
            spec.exchangeSymbol(),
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

    private BigDecimal computeCheckpointProgressPct(
        HistoricalDataJobEntity job,
        long expectedClosedCandles,
        Instant nowUtc
    ) {
        if (job.getJobStatus() == HistoricalDataJobStatus.COMPLETED) {
            return HUNDRED;
        }
        if (expectedClosedCandles <= 0L || job.getLastCheckpointUtc() == null) {
            return new BigDecimal("0.00");
        }
        Instant effectiveEnd = validationService.effectiveClosedEndUtc(job.getRangeEndUtc(), job.getTimeframe(), nowUtc);
        Instant clampedCheckpoint = job.getLastCheckpointUtc().isAfter(effectiveEnd) ? effectiveEnd : job.getLastCheckpointUtc();
        if (!clampedCheckpoint.isAfter(job.getRangeStartUtc())) {
            return new BigDecimal("0.00");
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(job.getTimeframe());
        long processedBars = Duration.between(job.getRangeStartUtc(), clampedCheckpoint).getSeconds() / stepSeconds;
        return computeCompletenessPct(processedBars, expectedClosedCandles);
    }

    private static BigDecimal computeCompletenessPct(long numerator, long denominator) {
        if (denominator <= 0L || numerator <= 0L) {
            return new BigDecimal("0.00");
        }
        BigDecimal pct = BigDecimal.valueOf(numerator)
            .multiply(new BigDecimal("100"))
            .divide(BigDecimal.valueOf(denominator), 2, RoundingMode.HALF_UP);
        return pct.compareTo(HUNDRED) > 0 ? HUNDRED : pct;
    }

    private Long resolveOptionalInstrumentId(String symbol) {
        if (symbol == null || symbol.isBlank()) {
            return null;
        }
        ApprovedInstrumentSpec spec = validationService.requireApprovedInstrument(symbol);
        return requireInstrument(spec.canonicalSymbol()).getId();
    }

    private StrategyTimeframe resolveOptionalTimeframe(String timeframeCode) {
        if (timeframeCode == null || timeframeCode.isBlank()) {
            return null;
        }
        return validationService.requireSupportedTimeframe(timeframeCode);
    }

    private int boundPageSize(int requestedSize) {
        int maxLimit = Math.max(1, properties.getDeltaIndia().getHistoricalQueryMaxLimit());
        int defaultLimit = Math.min(maxLimit, Math.max(1, properties.getDeltaIndia().getHistoricalQueryDefaultLimit()));
        if (requestedSize <= 0) {
            return defaultLimit;
        }
        return Math.min(requestedSize, maxLimit);
    }

    private ExchangeEntity requireDeltaExchange() {
        return exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "DELTA_EXCHANGE_NOT_REGISTERED",
                "DELTA_INDIA exchange record is missing from exchanges table."
            ));
    }

    private InstrumentEntity requireInstrument(String symbol) {
        return instrumentRepository.findBySymbol(symbol)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "INSTRUMENT_NOT_REGISTERED",
                "Supported instrument " + symbol + " is missing from instruments table."
            ));
    }
}
