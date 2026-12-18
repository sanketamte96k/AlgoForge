package com.algoforge.service.marketdata.historical;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ConflictException;
import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataGapEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.DataQualityStatus;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.MarketDataGapCause;
import com.algoforge.enums.MarketDataGapStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.HistoricalDataJobRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataGapRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBatchResult;
import com.algoforge.service.marketdata.delta.DeltaIndiaPublicRestClient;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.CreateHistoricalIngestionJobRequest;
import com.algoforge.service.marketdata.dto.HistoricalMarketDataDtos.HistoricalIngestionJobResponse;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService.CandleBarValidationResult;
import com.algoforge.service.marketdata.historical.HistoricalCandleValidationService.NormalizedTimeRange;
import com.algoforge.service.marketdata.historical.HistoricalGapTrackingService.Interval;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Checkpointed, resumable, strictly read-only Delta Exchange India historical candle backfill
 * orchestrator. Separates bounded HTTP fetches from short atomic MySQL batch transactions,
 * advances {@code lastCheckpointUtc} only when the corresponding candle batch commits, never
 * overwrites verified OHLCV rows on conflicting duplicates, and delegates gap reconciliation
 * before reaching terminal completion states.
 */
@Service
public class HistoricalDataIngestionJobService {

    private static final int MAX_ERROR_LEN = 2000;
    private static final int MAX_FAILURE_REASON_LEN = 500;

    private record JobContextSnapshot(
        Long jobId,
        UUID jobUuid,
        Long exchangeId,
        String exchangeCode,
        Long instrumentId,
        String symbol,
        StrategyTimeframe timeframe,
        Instant rangeStartUtc,
        Instant rangeEndUtc,
        Instant lastCheckpointUtc,
        HistoricalDataJobStatus jobStatus
    ) {
    }

    private record BatchFetchOutcome(
        DeltaCandleBatchResult batch,
        int retriesUsed
    ) {
    }

    public record BatchPersistOutcome(
        int insertedCount,
        int duplicateCount,
        int rejectedCount,
        int conflictingCount
    ) {
    }

    private final MarketDataProperties properties;
    private final DeltaIndiaPublicRestClient deltaRestClient;
    private final ExchangeRepository exchangeRepository;
    private final InstrumentRepository instrumentRepository;
    private final MarketDataSourceRepository marketDataSourceRepository;
    private final UserRepository userRepository;
    private final HistoricalDataJobRepository jobRepository;
    private final HistoricalCandleRepository candleRepository;
    private final MarketDataGapRepository gapRepository;
    private final HistoricalCandleValidationService validationService;
    private final HistoricalGapTrackingService gapTrackingService;
    private final HistoricalMonitoringHelper monitoringHelper;
    private final TransactionTemplate transactionTemplate;

    public HistoricalDataIngestionJobService(
        MarketDataProperties properties,
        DeltaIndiaPublicRestClient deltaRestClient,
        ExchangeRepository exchangeRepository,
        InstrumentRepository instrumentRepository,
        MarketDataSourceRepository marketDataSourceRepository,
        UserRepository userRepository,
        HistoricalDataJobRepository jobRepository,
        HistoricalCandleRepository candleRepository,
        MarketDataGapRepository gapRepository,
        HistoricalCandleValidationService validationService,
        HistoricalGapTrackingService gapTrackingService,
        HistoricalMonitoringHelper monitoringHelper,
        PlatformTransactionManager transactionManager
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.deltaRestClient = Objects.requireNonNull(deltaRestClient);
        this.exchangeRepository = Objects.requireNonNull(exchangeRepository);
        this.instrumentRepository = Objects.requireNonNull(instrumentRepository);
        this.marketDataSourceRepository = Objects.requireNonNull(marketDataSourceRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.jobRepository = Objects.requireNonNull(jobRepository);
        this.candleRepository = Objects.requireNonNull(candleRepository);
        this.gapRepository = Objects.requireNonNull(gapRepository);
        this.validationService = Objects.requireNonNull(validationService);
        this.gapTrackingService = Objects.requireNonNull(gapTrackingService);
        this.monitoringHelper = Objects.requireNonNull(monitoringHelper);
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager));
    }

    public HistoricalIngestionJobResponse createJob(
        CreateHistoricalIngestionJobRequest request,
        Long actorUserId
    ) {
        Objects.requireNonNull(request, "request must not be null");
        ApprovedInstrumentSpec spec = validationService.requireApprovedInstrument(request.symbol());
        StrategyTimeframe timeframe = validationService.requireSupportedTimeframe(request.timeframe());
        NormalizedTimeRange range = validationService.validateAndNormalizeRange(
            request.rangeStartUtc(),
            request.rangeEndUtc(),
            timeframe,
            properties.getDeltaIndia().getHistoricalMaxRangeDays()
        );

        HistoricalDataJobEntity created = transactionTemplate.execute(status -> {
            ExchangeEntity exchange = requireDeltaExchange();
            InstrumentEntity instrument = requireSupportedInstrument(spec.canonicalSymbol());
            instrumentRepository.findByIdForUpdate(instrument.getId());

            List<HistoricalDataJobEntity> overlapping = jobRepository.findOverlappingJobsForScope(
                exchange.getId(),
                instrument.getId(),
                timeframe,
                HistoricalDataJobStatus.activeStatuses(),
                range.rangeStartUtc(),
                range.rangeEndUtc()
            );
            if (!overlapping.isEmpty()) {
                throw new ConflictException(
                    "HISTORICAL_JOB_OVERLAP",
                    "An active or pending historical backfill job already overlaps this instrument, timeframe, and time range."
                );
            }

            UserEntity actor = actorUserId != null
                ? userRepository.findById(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("User", actorUserId.toString()))
                : null;

            HistoricalDataJobEntity job = new HistoricalDataJobEntity();
            job.setExternalUuid(UUID.randomUUID());
            job.setExchange(exchange);
            job.setInstrument(instrument);
            job.setMarketDataSource(requireDeltaRestDataSource());
            job.setTimeframe(timeframe);
            job.setRangeStartUtc(range.rangeStartUtc());
            job.setRangeEndUtc(range.rangeEndUtc());
            job.setDataQualityStatus(DataQualityStatus.STALE);
            job.setJobStatus(HistoricalDataJobStatus.QUEUED);
            job.setTriggeredBy(actor);
            return jobRepository.save(job);
        });

        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_CREATED",
            SystemEventSeverity.INFO,
            created.getExternalUuid().toString(),
            Map.of(
                "symbol", spec.canonicalSymbol(),
                "timeframe", timeframe.getCode(),
                "rangeStartUtc", range.rangeStartUtc().toString(),
                "rangeEndUtc", range.rangeEndUtc().toString()
            )
        );

        if (Boolean.TRUE.equals(request.autoExecute())) {
            return executeJob(created.getExternalUuid());
        }
        return loadJobResponse(created.getExternalUuid());
    }

    public HistoricalIngestionJobResponse repairGap(
        UUID gapUuid,
        Long actorUserId,
        boolean autoExecute
    ) {
        Objects.requireNonNull(gapUuid, "gapUuid must not be null");
        JobContextSnapshot repairCtx = transactionTemplate.execute(status -> {
            MarketDataGapEntity initialGap = gapRepository.findByExternalUuid(gapUuid)
                .orElseThrow(() -> new ResourceNotFoundException("MarketDataGap", gapUuid.toString()));
            Long instrumentId = initialGap.getInstrument().getId();
            InstrumentEntity instrument = instrumentRepository.findByIdForUpdate(instrumentId)
                .orElseThrow(() -> new ResourceNotFoundException("Instrument", String.valueOf(instrumentId)));
            MarketDataGapEntity gap = gapRepository.findByExternalUuid(gapUuid)
                .orElseThrow(() -> new ResourceNotFoundException("MarketDataGap", gapUuid.toString()));

            if (gap.getGapStatus() == MarketDataGapStatus.RESOLVED) {
                throw new ConflictException("GAP_ALREADY_RESOLVED", "Market data gap is already resolved.");
            }
            if (gap.getGapStatus() == MarketDataGapStatus.BACKFILLING) {
                throw new ConflictException("GAP_REPAIR_IN_PROGRESS", "Market data gap already has a repair job in progress.");
            }

            List<HistoricalDataJobEntity> overlapping = jobRepository.findOverlappingJobsForScope(
                gap.getExchange().getId(),
                instrument.getId(),
                gap.getTimeframe(),
                HistoricalDataJobStatus.activeStatuses(),
                gap.getGapStartUtc(),
                gap.getGapEndUtc()
            );
            if (!overlapping.isEmpty()) {
                throw new ConflictException(
                    "HISTORICAL_JOB_OVERLAP",
                    "An active or pending ingestion job already covers this gap window."
                );
            }

            UserEntity actor = actorUserId != null
                ? userRepository.findById(actorUserId)
                    .orElseThrow(() -> new ResourceNotFoundException("User", actorUserId.toString()))
                : null;

            HistoricalDataJobEntity job = new HistoricalDataJobEntity();
            job.setExternalUuid(UUID.randomUUID());
            job.setExchange(gap.getExchange());
            job.setInstrument(instrument);
            job.setMarketDataSource(requireDeltaRestDataSource());
            job.setTimeframe(gap.getTimeframe());
            job.setRangeStartUtc(gap.getGapStartUtc());
            job.setRangeEndUtc(gap.getGapEndUtc());
            job.setDataQualityStatus(DataQualityStatus.STALE);
            job.setJobStatus(HistoricalDataJobStatus.QUEUED);
            job.setTriggeredBy(actor);
            HistoricalDataJobEntity savedJob = jobRepository.save(job);

            gapTrackingService.bindRepairJobToGap(gap.getExternalUuid(), savedJob.getExternalUuid(), Instant.now());
            return toContextSnapshot(savedJob);
        });

        monitoringHelper.recordEvent(
            "HISTORICAL_GAP_REPAIR_QUEUED",
            SystemEventSeverity.INFO,
            repairCtx.jobUuid().toString(),
            Map.of(
                "gapUuid", gapUuid.toString(),
                "symbol", repairCtx.symbol(),
                "timeframe", repairCtx.timeframe().getCode(),
                "rangeStartUtc", repairCtx.rangeStartUtc().toString(),
                "rangeEndUtc", repairCtx.rangeEndUtc().toString()
            )
        );

        if (autoExecute) {
            return executeJob(repairCtx.jobUuid());
        }
        return loadJobResponse(repairCtx.jobUuid());
    }

    public HistoricalIngestionJobResponse pauseJob(UUID jobUuid) {
        HistoricalIngestionJobResponse response = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(jobUuid);
            HistoricalDataJobStatus current = job.getJobStatus();
            if (current.isTerminal()) {
                throw new ConflictException(
                    "INVALID_JOB_STATE_TRANSITION",
                    "Cannot pause historical ingestion job in terminal status " + current + "."
                );
            }
            if (current == HistoricalDataJobStatus.PAUSED) {
                throw new ConflictException(
                    "INVALID_JOB_STATE_TRANSITION",
                    "Historical ingestion job is already PAUSED."
                );
            }
            job.setJobStatus(HistoricalDataJobStatus.PAUSED);
            jobRepository.save(job);
            return toJobResponse(job);
        });
        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_PAUSED",
            SystemEventSeverity.INFO,
            jobUuid.toString(),
            Map.of("jobUuid", jobUuid.toString())
        );
        return response;
    }

    public HistoricalIngestionJobResponse resumeJob(UUID jobUuid, boolean autoExecute) {
        HistoricalIngestionJobResponse response = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(jobUuid);
            if (job.getJobStatus() != HistoricalDataJobStatus.PAUSED) {
                throw new ConflictException(
                    "INVALID_JOB_STATE_TRANSITION",
                    "Only PAUSED jobs can be resumed; current status is " + job.getJobStatus() + "."
                );
            }
            List<HistoricalDataJobEntity> overlapping = jobRepository.findOverlappingJobsForScope(
                job.getExchange().getId(),
                job.getInstrument().getId(),
                job.getTimeframe(),
                HistoricalDataJobStatus.activeStatuses(),
                job.getRangeStartUtc(),
                job.getRangeEndUtc()
            );
            boolean otherOverlap = overlapping.stream().anyMatch(other -> !other.getId().equals(job.getId()));
            if (otherOverlap) {
                throw new ConflictException(
                    "HISTORICAL_JOB_OVERLAP",
                    "Cannot resume job while another overlapping active/pending job exists."
                );
            }
            job.setJobStatus(HistoricalDataJobStatus.QUEUED);
            job.setFailureReason(null);
            jobRepository.save(job);
            return toJobResponse(job);
        });
        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_RESUMED",
            SystemEventSeverity.INFO,
            jobUuid.toString(),
            Map.of("jobUuid", jobUuid.toString())
        );
        if (autoExecute) {
            return executeJob(jobUuid);
        }
        return response;
    }

    public HistoricalIngestionJobResponse cancelJob(UUID jobUuid) {
        HistoricalIngestionJobResponse response = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(jobUuid);
            if (job.getJobStatus().isTerminal()) {
                throw new ConflictException(
                    "INVALID_JOB_STATE_TRANSITION",
                    "Cannot cancel historical ingestion job in terminal status " + job.getJobStatus() + "."
                );
            }
            job.setJobStatus(HistoricalDataJobStatus.CANCELLED);
            job.setCompletedAtUtc(Instant.now());
            jobRepository.save(job);
            return toJobResponse(job);
        });
        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_CANCELLED",
            SystemEventSeverity.WARNING,
            jobUuid.toString(),
            Map.of("jobUuid", jobUuid.toString())
        );
        return response;
    }

    public HistoricalIngestionJobResponse executeJob(UUID jobUuid) {
        if (!properties.getDeltaIndia().isEnabled()) {
            throw new MarketDataUnavailableException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "MARKET_DATA_DISABLED",
                "Delta Exchange India market data ingestion is disabled by configuration."
            );
        }

        JobContextSnapshot ctx = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(jobUuid);
            if (job.getJobStatus() != HistoricalDataJobStatus.CREATED
                && job.getJobStatus() != HistoricalDataJobStatus.QUEUED) {
                throw new ConflictException(
                    "INVALID_JOB_STATE_TRANSITION",
                    "Job must be CREATED or QUEUED to execute; current status is " + job.getJobStatus() + "."
                );
            }
            job.setJobStatus(HistoricalDataJobStatus.RUNNING);
            if (job.getStartedAtUtc() == null) {
                job.setStartedAtUtc(Instant.now());
            }
            job.setFailureReason(null);
            jobRepository.save(job);
            return toContextSnapshot(job);
        });

        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_STARTED",
            SystemEventSeverity.INFO,
            jobUuid.toString(),
            Map.of(
                "symbol", ctx.symbol(),
                "timeframe", ctx.timeframe().getCode(),
                "resumeCheckpointUtc", String.valueOf(ctx.lastCheckpointUtc())
            )
        );

        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(ctx.timeframe());
        Instant effectiveClosedEndUtc = validationService.effectiveClosedEndUtc(
            ctx.rangeEndUtc(),
            ctx.timeframe(),
            Instant.now()
        );
        Instant cursorUtc = ctx.lastCheckpointUtc() != null ? ctx.lastCheckpointUtc() : ctx.rangeStartUtc();
        int batchBars = Math.min(
            DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL,
            Math.max(1, properties.getDeltaIndia().getHistoricalBatchSize())
        );
        boolean sawUpstreamEmpty = false;
        boolean sawIncompleteWindow = false;

        while (cursorUtc.isBefore(effectiveClosedEndUtc)) {
            HistoricalDataJobStatus liveStatus = readJobStatus(jobUuid);
            if (liveStatus == HistoricalDataJobStatus.PAUSED || liveStatus == HistoricalDataJobStatus.CANCELLED) {
                return loadJobResponse(jobUuid);
            }

            long remainingBars = Math.max(1L, (effectiveClosedEndUtc.getEpochSecond() - cursorUtc.getEpochSecond()) / stepSeconds);
            long windowBars = Math.min(batchBars, remainingBars);
            Instant windowEnd = cursorUtc.plusSeconds(windowBars * stepSeconds);

            BatchFetchOutcome fetchOutcome;
            try {
                fetchOutcome = fetchBatchWithRetry(ctx.symbol(), ctx.timeframe(), cursorUtc, windowEnd, jobUuid);
            } catch (MarketDataUnavailableException ex) {
                MarketDataGapCause failureCause = "MARKET_DATA_RATE_LIMITED".equals(ex.getErrorCode())
                    ? MarketDataGapCause.RATE_LIMITED
                    : MarketDataGapCause.PARTIAL_FAILURE;
                return handleExecutionFailure(
                    ctx,
                    cursorUtc,
                    effectiveClosedEndUtc,
                    failureCause,
                    ex,
                    properties.getDeltaIndia().getHistoricalMaxJobRetries()
                );
            } catch (RuntimeException ex) {
                return handleExecutionFailure(
                    ctx,
                    cursorUtc,
                    effectiveClosedEndUtc,
                    MarketDataGapCause.PARTIAL_FAILURE,
                    ex,
                    0
                );
            }

            if (fetchOutcome.batch().upstreamEmpty()) {
                sawUpstreamEmpty = true;
            }
            if (fetchOutcome.batch().validBars().size() < windowBars) {
                sawIncompleteWindow = true;
            }

            BatchPersistOutcome persisted = persistBatchAndAdvanceCheckpoint(
                jobUuid,
                ctx,
                cursorUtc,
                windowEnd,
                fetchOutcome.batch(),
                fetchOutcome.retriesUsed()
            );

            // Immediately reconcile any missing bars inside the freshly checkpointed window
            if (persisted.insertedCount() + persisted.duplicateCount() < windowBars) {
                MarketDataGapCause missingCause = fetchOutcome.batch().upstreamEmpty()
                    ? MarketDataGapCause.UPSTREAM_EMPTY
                    : MarketDataGapCause.UNKNOWN;
                String note = fetchOutcome.batch().upstreamEmpty()
                    ? "Upstream Delta Exchange returned empty result [] for window [" + cursorUtc + ", " + windowEnd + ")."
                    : "Fewer valid closed bars persisted than expected for window [" + cursorUtc + ", " + windowEnd + ").";
                reconcileWindowGaps(ctx, cursorUtc, windowEnd, missingCause, note);
            }

            cursorUtc = windowEnd;
        }

        return finalizeCompletedRun(ctx, effectiveClosedEndUtc, sawUpstreamEmpty || sawIncompleteWindow);
    }

    /**
     * Atomically persists a validated batch of closed candles into {@code historical_candles} and
     * advances {@code lastCheckpointUtc} and job counters inside the SAME database transaction.
     * Any runtime exception triggers rollback of BOTH candles and checkpoint advancement.
     */
    public BatchPersistOutcome persistBatchAndAdvanceCheckpoint(
        UUID jobUuid,
        JobContextSnapshot ctx,
        Instant windowStartUtc,
        Instant windowEndUtc,
        DeltaCandleBatchResult batch,
        int retriesUsedThisWindow
    ) {
        return transactionTemplate.execute(status -> persistBatchInternal(
            jobUuid,
            ctx.symbol(),
            ctx.timeframe(),
            windowStartUtc,
            windowEndUtc,
            batch,
            retriesUsedThisWindow,
            Instant.now()
        ));
    }

    /**
     * Transactional helper exposed package-locally/publicly for deterministic unit/integration tests
     * of atomic batch persistence + rollback behavior without coupling to REST mocks.
     */
    public BatchPersistOutcome persistBatchInternal(
        UUID jobUuid,
        String symbol,
        StrategyTimeframe timeframe,
        Instant windowStartUtc,
        Instant windowEndUtc,
        DeltaCandleBatchResult batch,
        int retriesUsedThisWindow,
        Instant nowUtc
    ) {
        HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(jobUuid);
        if (job.getJobStatus() != HistoricalDataJobStatus.RUNNING) {
            throw new ConflictException(
                "INVALID_JOB_STATE_TRANSITION",
                "Cannot persist batch when job status is " + job.getJobStatus() + "."
            );
        }

        ApprovedInstrumentSpec spec = MarketDataInstrumentCatalog.requireApprovedSymbol(symbol);
        MarketDataSourceEntity dataSource = requireDeltaRestDataSource();

        List<HistoricalCandleEntity> existingList = candleRepository.findStoredCandlesInRange(
            job.getExchange().getId(),
            job.getInstrument().getId(),
            timeframe,
            windowStartUtc,
            windowEndUtc,
            false,
            PageRequest.of(0, DeltaIndiaPublicRestClient.MAX_CANDLES_PER_REST_CALL + 10)
        ).getContent();

        Map<Instant, HistoricalCandleEntity> existingByOpenTime = new LinkedHashMap<>(existingList.size());
        for (HistoricalCandleEntity existing : existingList) {
            existingByOpenTime.putIfAbsent(existing.getOpenTimeUtc(), existing);
        }

        List<HistoricalCandleEntity> toInsert = new ArrayList<>();
        int insertedCount = 0;
        int duplicateCount = 0;
        int rejectedCount = batch.rejectedCount();
        int conflictingCount = 0;

        for (DeltaCandleBar bar : batch.validBars()) {
            CandleBarValidationResult validation = validationService.validateBarForPersistence(
                bar,
                spec,
                timeframe,
                windowStartUtc,
                windowEndUtc,
                nowUtc
            );
            if (!validation.valid()) {
                rejectedCount++;
                continue;
            }

            HistoricalCandleEntity alreadyStored = existingByOpenTime.get(bar.openTimeUtc());
            if (alreadyStored != null) {
                if (validationService.hasConflictingOhlcv(alreadyStored, bar)) {
                    conflictingCount++;
                    rejectedCount++;
                    monitoringHelper.recordEvent(
                        "CONFLICTING_CANDLE_DETECTED",
                        SystemEventSeverity.WARNING,
                        jobUuid.toString(),
                        Map.of(
                            "symbol", spec.canonicalSymbol(),
                            "timeframe", timeframe.getCode(),
                            "openTimeUtc", bar.openTimeUtc().toString(),
                            "existingClose", alreadyStored.getClosePrice().toPlainString(),
                            "incomingClose", bar.close().toPlainString()
                        )
                    );
                } else {
                    duplicateCount++;
                }
                continue;
            }

            HistoricalCandleEntity candle = buildCandleEntity(
                job,
                dataSource,
                timeframe,
                bar
            );
            toInsert.add(candle);
            existingByOpenTime.put(bar.openTimeUtc(), candle);
            insertedCount++;
            updateAvailableRangeBounds(job, bar.openTimeUtc(), bar.closeTimeUtc());
        }

        if (!toInsert.isEmpty()) {
            candleRepository.saveAll(toInsert);
            candleRepository.flush();
        }

        job.setCandlesFetched(job.getCandlesFetched() + batch.rawCount());
        job.setCandlesInserted(job.getCandlesInserted() + insertedCount);
        job.setDuplicateCandlesSkipped(job.getDuplicateCandlesSkipped() + duplicateCount);
        job.setInvalidCandlesRejected(job.getInvalidCandlesRejected() + rejectedCount);
        if (retriesUsedThisWindow > 0) {
            job.setRetryCount(job.getRetryCount() + retriesUsedThisWindow);
        }
        job.setLastCheckpointUtc(windowEndUtc);
        jobRepository.saveAndFlush(job);

        return new BatchPersistOutcome(insertedCount, duplicateCount, rejectedCount, conflictingCount);
    }

    private BatchFetchOutcome fetchBatchWithRetry(
        String symbol,
        StrategyTimeframe timeframe,
        Instant windowStartUtc,
        Instant windowEndUtc,
        UUID jobUuid
    ) {
        int maxRetries = Math.max(0, properties.getDeltaIndia().getHistoricalMaxJobRetries());
        long baseBackoffMs = Math.max(0L, properties.getDeltaIndia().getHistoricalRateLimitBackoff().toMillis());
        int retriesUsed = 0;

        for (int attempt = 0; attempt <= maxRetries; attempt++) {
            try {
                DeltaCandleBatchResult result = deltaRestClient.fetchHistoricalCandleBatch(
                    symbol,
                    timeframe,
                    windowStartUtc,
                    windowEndUtc
                );
                return new BatchFetchOutcome(result, retriesUsed);
            } catch (MarketDataUnavailableException ex) {
                boolean retryable = "MARKET_DATA_RATE_LIMITED".equals(ex.getErrorCode())
                    || "MARKET_DATA_UPSTREAM_UNAVAILABLE".equals(ex.getErrorCode());
                if ("MARKET_DATA_RATE_LIMITED".equals(ex.getErrorCode())) {
                    monitoringHelper.recordEvent(
                        "HISTORICAL_RATE_LIMITED",
                        SystemEventSeverity.WARNING,
                        jobUuid.toString(),
                        Map.of(
                            "symbol", symbol,
                            "timeframe", timeframe.getCode(),
                            "windowStartUtc", windowStartUtc.toString(),
                            "windowEndUtc", windowEndUtc.toString(),
                            "attempt", attempt + 1
                        )
                    );
                }
                if (!retryable || attempt >= maxRetries) {
                    throw ex;
                }
                retriesUsed++;
                sleepMillis(baseBackoffMs * (attempt + 1L));
            }
        }
        throw new MarketDataUnavailableException(
            "MARKET_DATA_UPSTREAM_UNAVAILABLE",
            "Exhausted bounded retries while fetching historical candles."
        );
    }

    private HistoricalIngestionJobResponse handleExecutionFailure(
        JobContextSnapshot ctx,
        Instant failedWindowStartUtc,
        Instant effectiveClosedEndUtc,
        MarketDataGapCause cause,
        Exception ex,
        int additionalRetries
    ) {
        Instant now = Instant.now();
        String errorCode = ex instanceof MarketDataUnavailableException mdu
            ? mdu.getErrorCode()
            : ex.getClass().getSimpleName();
        String message = errorCode + ": " + ex.getMessage();

        HistoricalIngestionJobResponse response = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(ctx.jobUuid());
            if (!job.getJobStatus().isTerminal() && job.getJobStatus() != HistoricalDataJobStatus.PAUSED) {
                job.setJobStatus(HistoricalDataJobStatus.FAILED);
                job.setDataQualityStatus(DataQualityStatus.FAILED);
                job.setCompletedAtUtc(now);
            }
            if (additionalRetries > 0) {
                job.setRetryCount(job.getRetryCount() + additionalRetries);
            }
            job.setFailureReason(truncate(message, MAX_FAILURE_REASON_LEN));
            job.setGapCount(job.getGapCount() + 1);
            jobRepository.save(job);

            gapTrackingService.recordExplicitFailureGap(
                job.getExchange(),
                job.getInstrument(),
                job.getTimeframe(),
                failedWindowStartUtc,
                effectiveClosedEndUtc,
                job,
                cause,
                "Execution stopped at " + failedWindowStartUtc + " due to " + errorCode,
                now
            );
            return toJobResponse(job);
        });

        monitoringHelper.recordEvent(
            "HISTORICAL_JOB_FAILED",
            SystemEventSeverity.ERROR,
            ctx.jobUuid().toString(),
            Map.of(
                "symbol", ctx.symbol(),
                "timeframe", ctx.timeframe().getCode(),
                "failedWindowStartUtc", failedWindowStartUtc.toString(),
                "errorCode", errorCode
            )
        );
        return response;
    }

    private void reconcileWindowGaps(
        JobContextSnapshot ctx,
        Instant windowStartUtc,
        Instant windowEndUtc,
        MarketDataGapCause cause,
        String note
    ) {
        transactionTemplate.executeWithoutResult(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(ctx.jobUuid());
            gapTrackingService.reconcileRangeAgainstStoredCandles(
                job.getExchange(),
                job.getInstrument(),
                ctx.timeframe(),
                windowStartUtc,
                windowEndUtc,
                job,
                cause,
                note,
                Instant.now()
            );
        });
    }

    private HistoricalIngestionJobResponse finalizeCompletedRun(
        JobContextSnapshot ctx,
        Instant effectiveClosedEndUtc,
        boolean hadEmptyOrIncompleteWindow
    ) {
        Instant now = Instant.now();
        HistoricalIngestionJobResponse response = transactionTemplate.execute(status -> {
            HistoricalDataJobEntity job = lockJobWithInstrumentOrdering(ctx.jobUuid());
            if (job.getJobStatus() == HistoricalDataJobStatus.PAUSED
                || job.getJobStatus() == HistoricalDataJobStatus.CANCELLED) {
                return toJobResponse(job);
            }

            List<Interval> remainingMissing = List.of();
            if (ctx.rangeStartUtc().isBefore(effectiveClosedEndUtc)) {
                remainingMissing = gapTrackingService.reconcileRangeAgainstStoredCandles(
                    job.getExchange(),
                    job.getInstrument(),
                    ctx.timeframe(),
                    ctx.rangeStartUtc(),
                    effectiveClosedEndUtc,
                    job,
                    hadEmptyOrIncompleteWindow ? MarketDataGapCause.UPSTREAM_EMPTY : MarketDataGapCause.UNKNOWN,
                    hadEmptyOrIncompleteWindow ? "Completed backfill scan with missing closed intervals." : null,
                    now
                );
            }

            long expectedClosed = validationService.countExpectedClosedCandles(
                ctx.rangeStartUtc(),
                ctx.rangeEndUtc(),
                ctx.timeframe(),
                now
            );
            boolean complete = expectedClosed > 0 && remainingMissing.isEmpty();
            job.setGapCount(remainingMissing.size());
            job.setDataQualityStatus(complete ? DataQualityStatus.VERIFIED : DataQualityStatus.GAPS_DETECTED);
            job.setJobStatus(complete
                ? HistoricalDataJobStatus.COMPLETED
                : HistoricalDataJobStatus.COMPLETED_WITH_GAPS);
            job.setCompletedAtUtc(now);
            jobRepository.save(job);
            return toJobResponse(job);
        });

        monitoringHelper.recordEvent(
            response.jobStatus() == HistoricalDataJobStatus.COMPLETED
                ? "HISTORICAL_JOB_COMPLETED"
                : "HISTORICAL_JOB_COMPLETED_WITH_GAPS",
            response.jobStatus() == HistoricalDataJobStatus.COMPLETED
                ? SystemEventSeverity.INFO
                : SystemEventSeverity.WARNING,
            ctx.jobUuid().toString(),
            Map.of(
                "symbol", ctx.symbol(),
                "timeframe", ctx.timeframe().getCode(),
                "status", response.jobStatus().name(),
                "candlesInserted", response.candlesInserted(),
                "duplicateCandlesSkipped", response.duplicateCandlesSkipped(),
                "invalidCandlesRejected", response.invalidCandlesRejected()
            )
        );
        return response;
    }

    private HistoricalDataJobStatus readJobStatus(UUID jobUuid) {
        return transactionTemplate.execute(status -> jobRepository.findByExternalUuid(jobUuid)
            .map(HistoricalDataJobEntity::getJobStatus)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString())));
    }

    private HistoricalIngestionJobResponse loadJobResponse(UUID jobUuid) {
        return transactionTemplate.execute(status -> jobRepository.findByExternalUuid(jobUuid)
            .map(this::toJobResponse)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString())));
    }

    private HistoricalDataJobEntity lockJobWithInstrumentOrdering(UUID jobUuid) {
        HistoricalDataJobEntity lightweight = jobRepository.findByExternalUuid(jobUuid)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString()));
        instrumentRepository.findByIdForUpdate(lightweight.getInstrument().getId());
        return jobRepository.findByExternalUuidForUpdate(jobUuid)
            .orElseThrow(() -> new ResourceNotFoundException("HistoricalDataJob", jobUuid.toString()));
    }

    private ExchangeEntity requireDeltaExchange() {
        return exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "DELTA_EXCHANGE_NOT_REGISTERED",
                "DELTA_INDIA exchange record is missing from exchanges table."
            ));
    }

    private InstrumentEntity requireSupportedInstrument(String canonicalSymbol) {
        return instrumentRepository.findBySymbol(canonicalSymbol)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "INSTRUMENT_NOT_REGISTERED",
                "Supported instrument " + canonicalSymbol + " is missing from instruments table."
            ));
    }

    private MarketDataSourceEntity requireDeltaRestDataSource() {
        return marketDataSourceRepository.findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "MARKET_DATA_SOURCE_MISSING",
                "DELTA_INDIA_REST market data source is missing from market_data_sources."
            ));
    }

    private static HistoricalCandleEntity buildCandleEntity(
        HistoricalDataJobEntity job,
        MarketDataSourceEntity source,
        StrategyTimeframe timeframe,
        DeltaCandleBar bar
    ) {
        HistoricalCandleEntity entity = new HistoricalCandleEntity();
        entity.setExchange(job.getExchange());
        entity.setInstrument(job.getInstrument());
        entity.setMarketDataSource(source);
        entity.setHistoricalDataJob(job);
        entity.setTimeframe(timeframe);
        entity.setOpenTimeUtc(bar.openTimeUtc());
        entity.setCloseTimeUtc(bar.closeTimeUtc());
        entity.setOpenPrice(bar.open());
        entity.setHighPrice(bar.high());
        entity.setLowPrice(bar.low());
        entity.setClosePrice(bar.close());
        entity.setVolume(bar.volume() != null ? bar.volume() : BigDecimal.ZERO);
        entity.setIsClosed(Boolean.TRUE);
        entity.setQualityFlag(CandleQualityFlag.CLEAN);
        entity.setArchivedInParquet(Boolean.FALSE);
        return entity;
    }

    private static void updateAvailableRangeBounds(
        HistoricalDataJobEntity job,
        Instant openTimeUtc,
        Instant closeTimeUtc
    ) {
        if (job.getAvailableRangeStartUtc() == null || openTimeUtc.isBefore(job.getAvailableRangeStartUtc())) {
            job.setAvailableRangeStartUtc(openTimeUtc);
        }
        if (job.getAvailableRangeEndUtc() == null || closeTimeUtc.isAfter(job.getAvailableRangeEndUtc())) {
            job.setAvailableRangeEndUtc(closeTimeUtc);
        }
    }

    private static JobContextSnapshot toContextSnapshot(HistoricalDataJobEntity job) {
        return new JobContextSnapshot(
            job.getId(),
            job.getExternalUuid(),
            job.getExchange().getId(),
            job.getExchange().getExchangeCode(),
            job.getInstrument().getId(),
            job.getInstrument().getSymbol(),
            job.getTimeframe(),
            job.getRangeStartUtc(),
            job.getRangeEndUtc(),
            job.getLastCheckpointUtc(),
            job.getJobStatus()
        );
    }

    public HistoricalIngestionJobResponse toJobResponse(HistoricalDataJobEntity job) {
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

    private static void sleepMillis(long millis) {
        if (millis <= 0L) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private static String truncate(String value, int maxLen) {
        if (value == null) {
            return null;
        }
        return value.length() <= maxLen ? value : value.substring(0, maxLen);
    }
}
