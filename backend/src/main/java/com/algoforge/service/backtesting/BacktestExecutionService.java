package com.algoforge.service.backtesting;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ConflictException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.config.QuantEngineProperties;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestEquitySnapshotEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRiskEventEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.BacktestTradeEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.BacktestConflictPolicy;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestIncompleteDataPolicy;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.WalkForwardSplitMethod;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRiskEventRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestRunResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.CreateBacktestRunRequest;
import com.algoforge.service.backtesting.dto.BacktestingDtos.CreateWalkForwardRequest;
import com.algoforge.service.backtesting.dto.BacktestingDtos.FundingRateInput;
import com.algoforge.service.backtesting.dto.BacktestingDtos.WalkForwardRunResponse;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.historical.HistoricalGapTrackingService;
import com.algoforge.service.marketdata.historical.HistoricalGapTrackingService.Interval;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Orchestrates historical backtesting lifecycle on the Java Spring Boot side:
 * - Validates RBAC actor, idempotency, immutable StrategyVersionEntity, and BTC/ETH/PAXG scope.
 * - Reads strictly closed historical candles from MySQL without ever modifying live/paper ledgers.
 * - Delegates deterministic simulation outside open DB transactions to Python FastAPI Quant Engine.
 * - Persists virtual portfolio trades, equity ledger, risk events, analytics, and audit logs atomically.
 */
@Service
public class BacktestExecutionService {

    private static final BigDecimal DEFAULT_INITIAL_CAPITAL = new BigDecimal("10000.00000000");
    private static final String DEFAULT_SETTLEMENT_CURRENCY = "INR";
    private static final BigDecimal DEFAULT_MAKER_FEE_BPS = new BigDecimal("2.000000");
    private static final BigDecimal DEFAULT_TAKER_FEE_BPS = new BigDecimal("5.000000");
    private static final BigDecimal DEFAULT_SLIPPAGE_BPS = new BigDecimal("3.000000");
    private static final BigDecimal DEFAULT_RISK_PER_TRADE_PCT = new BigDecimal("0.5000");
    private static final BigDecimal DEFAULT_MAX_DAILY_LOSS_PCT = new BigDecimal("2.0000");
    private static final BigDecimal DEFAULT_EMERGENCY_LOSS_PCT = new BigDecimal("3.0000");
    private static final BigDecimal DEFAULT_MAX_DRAWDOWN_PCT = new BigDecimal("8.0000");
    private static final BigDecimal DEFAULT_MAX_MARGIN_UTIL_PCT = new BigDecimal("30.0000");
    private static final BigDecimal DEFAULT_MAX_INST_EXP_PCT = new BigDecimal("40.0000");
    private static final BigDecimal DEFAULT_MAX_BTC_ETH_EXP_PCT = new BigDecimal("60.0000");
    private static final BigDecimal DEFAULT_MAX_LEVERAGE = new BigDecimal("5.0000");
    private static final BigDecimal DEFAULT_STOP_PCT = new BigDecimal("0.0200");

    private record PreparedSimulationContext(
        UUID runUuid,
        String correlationId,
        String expectedSpecHash,
        Map<String, Object> pythonPayload,
        Map<String, Long> instrumentIdsByCanonical,
        boolean degradedByGapCheck
    ) {
    }

    private final QuantEngineProperties quantProperties;
    private final PythonQuantEngineClient quantClient;
    private final StrategyVersionRepository strategyVersionRepository;
    private final UserRepository userRepository;
    private final ExchangeRepository exchangeRepository;
    private final InstrumentRepository instrumentRepository;
    private final ExchangeContractSpecRepository contractSpecRepository;
    private final MarketDataSourceRepository marketDataSourceRepository;
    private final HistoricalCandleRepository candleRepository;
    private final HistoricalGapTrackingService gapTrackingService;
    private final BacktestRunRepository runRepository;
    private final BacktestConfigurationRepository configRepository;
    private final BacktestMetricsRepository metricsRepository;
    private final BacktestTradeRepository tradeRepository;
    private final BacktestEquitySnapshotRepository equityRepository;
    private final BacktestRiskEventRepository riskEventRepository;
    private final WalkForwardRunRepository walkForwardRepository;
    private final OutOfSampleResultRepository oosRepository;
    private final BacktestQueryService queryService;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final TransactionTemplate transactionTemplate;

    public BacktestExecutionService(
        QuantEngineProperties quantProperties,
        PythonQuantEngineClient quantClient,
        StrategyVersionRepository strategyVersionRepository,
        UserRepository userRepository,
        ExchangeRepository exchangeRepository,
        InstrumentRepository instrumentRepository,
        ExchangeContractSpecRepository contractSpecRepository,
        MarketDataSourceRepository marketDataSourceRepository,
        HistoricalCandleRepository candleRepository,
        HistoricalGapTrackingService gapTrackingService,
        BacktestRunRepository runRepository,
        BacktestConfigurationRepository configRepository,
        BacktestMetricsRepository metricsRepository,
        BacktestTradeRepository tradeRepository,
        BacktestEquitySnapshotRepository equityRepository,
        BacktestRiskEventRepository riskEventRepository,
        WalkForwardRunRepository walkForwardRepository,
        OutOfSampleResultRepository oosRepository,
        BacktestQueryService queryService,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        PlatformTransactionManager transactionManager
    ) {
        this.quantProperties = Objects.requireNonNull(quantProperties);
        this.quantClient = Objects.requireNonNull(quantClient);
        this.strategyVersionRepository = Objects.requireNonNull(strategyVersionRepository);
        this.userRepository = Objects.requireNonNull(userRepository);
        this.exchangeRepository = Objects.requireNonNull(exchangeRepository);
        this.instrumentRepository = Objects.requireNonNull(instrumentRepository);
        this.contractSpecRepository = Objects.requireNonNull(contractSpecRepository);
        this.marketDataSourceRepository = Objects.requireNonNull(marketDataSourceRepository);
        this.candleRepository = Objects.requireNonNull(candleRepository);
        this.gapTrackingService = Objects.requireNonNull(gapTrackingService);
        this.runRepository = Objects.requireNonNull(runRepository);
        this.configRepository = Objects.requireNonNull(configRepository);
        this.metricsRepository = Objects.requireNonNull(metricsRepository);
        this.tradeRepository = Objects.requireNonNull(tradeRepository);
        this.equityRepository = Objects.requireNonNull(equityRepository);
        this.riskEventRepository = Objects.requireNonNull(riskEventRepository);
        this.walkForwardRepository = Objects.requireNonNull(walkForwardRepository);
        this.oosRepository = Objects.requireNonNull(oosRepository);
        this.queryService = Objects.requireNonNull(queryService);
        this.securityAuditService = Objects.requireNonNull(securityAuditService);
        this.objectMapper = Objects.requireNonNull(objectMapper);
        this.transactionTemplate = new TransactionTemplate(Objects.requireNonNull(transactionManager));
    }

    public BacktestRunResponse createAndMaybeExecuteRun(
        CreateBacktestRunRequest request,
        Long actorUserId,
        String sourceIp,
        String headerCorrelationId
    ) {
        Objects.requireNonNull(request, "request must not be null");
        String trimmedIdemp = request.idempotencyKey() != null && !request.idempotencyKey().isBlank()
            ? request.idempotencyKey().trim()
            : null;

        // Idempotent replay check before creating any duplicate run
        if (trimmedIdemp != null && actorUserId != null) {
            BacktestRunResponse existing = transactionTemplate.execute(status ->
                runRepository.findByRequestedBy_IdAndIdempotencyKey(actorUserId, trimmedIdemp)
                    .map(queryService::toRunResponse)
                    .orElse(null)
            );
            if (existing != null) {
                return existing;
            }
        }

        StrategyTimeframe timeframe = parseTimeframe(request.timeframe());
        if (!request.startDateUtc().isBefore(request.endDateUtc())) {
            throw new BusinessRuleViolationException(
                "INVALID_BACKTEST_RANGE",
                "startDateUtc must be strictly before endDateUtc."
            );
        }
        List<ApprovedInstrumentSpec> specs = resolveApprovedSpecs(request.instruments());

        UUID createdUuid = transactionTemplate.execute(status -> {
            if (trimmedIdemp != null && actorUserId != null) {
                BacktestRunEntity replay = runRepository
                    .findByRequestedBy_IdAndIdempotencyKey(actorUserId, trimmedIdemp)
                    .orElse(null);
                if (replay != null) {
                    return replay.getExternalUuid();
                }
            }

            UserEntity actor = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", String.valueOf(actorUserId)));
            StrategyVersionEntity version = strategyVersionRepository
                .findByExternalUuid(request.strategyVersionUuid())
                .orElseThrow(() -> new ResourceNotFoundException(
                    "StrategyVersion", request.strategyVersionUuid().toString()
                ));

            if (!Boolean.TRUE.equals(version.getIsImmutable())) {
                throw new BusinessRuleViolationException(
                    "STRATEGY_VERSION_NOT_IMMUTABLE",
                    "Backtests require an immutable strategy version snapshot."
                );
            }
            validateDslSpecPresent(version.getDslSpecJson());

            ExchangeEntity deltaExchange = exchangeRepository
                .findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA)
                .orElseThrow(() -> new BusinessRuleViolationException(
                    "EXCHANGE_MISSING", "DELTA_INDIA exchange record not found."
                ));
            MarketDataSourceEntity dataSource = marketDataSourceRepository
                .findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST)
                .orElseThrow(() -> new BusinessRuleViolationException(
                    "DATA_SOURCE_MISSING", "DELTA_INDIA_REST market data source not found."
                ));

            InstrumentEntity primaryInst = instrumentRepository
                .findBySymbol(specs.get(0).canonicalSymbol())
                .orElseThrow(() -> new BusinessRuleViolationException(
                    "INSTRUMENT_MISSING", "Instrument missing: " + specs.get(0).canonicalSymbol()
                ));
            ExchangeContractSpecEntity primarySpec = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(deltaExchange.getId(), primaryInst.getId())
                .stream()
                .findFirst()
                .orElse(null);

            UUID runUuid = UUID.randomUUID();
            String corrId = normalizeCorrelationId(headerCorrelationId, runUuid);

            BacktestRunEntity run = new BacktestRunEntity();
            run.setExternalUuid(runUuid);
            run.setStrategyVersion(version);
            run.setRequestedBy(actor);
            run.setMarketDataSource(dataSource);
            run.setStatus(BacktestStatus.QUEUED);
            run.setCorrelationId(corrId);
            run.setIdempotencyKey(trimmedIdemp);
            run.setStrategySpecHash(version.getSpecSha256());
            run.setIsDegraded(Boolean.FALSE);
            BacktestRunEntity savedRun = runRepository.saveAndFlush(run);

            BacktestConfigurationEntity cfg = new BacktestConfigurationEntity();
            cfg.setBacktestRun(savedRun);
            cfg.setExchangeContractSpec(primarySpec);
            cfg.setTimeframe(timeframe);
            cfg.setInstrumentsJson(writeJson(specs.stream().map(ApprovedInstrumentSpec::exchangeSymbol).toList()));
            cfg.setRunMode(orDefault(request.runMode(), BacktestRunMode.FULL));
            cfg.setExecutionTiming(orDefault(request.executionTiming(), BacktestExecutionTiming.NEXT_BAR_OPEN));
            cfg.setSameBarConflictPolicy(orDefault(request.sameBarConflictPolicy(), BacktestConflictPolicy.CONSERVATIVE_STOP_FIRST));
            cfg.setIncompleteDataPolicy(orDefault(request.incompleteDataPolicy(), BacktestIncompleteDataPolicy.REJECT));
            cfg.setStartDateUtc(request.startDateUtc());
            cfg.setEndDateUtc(request.endDateUtc());
            cfg.setSimulatedStartingEquity(orDefault(request.initialCapital(), DEFAULT_INITIAL_CAPITAL));
            cfg.setSettlementCurrency(
                request.settlementCurrency() != null && !request.settlementCurrency().isBlank()
                    ? request.settlementCurrency().trim().toUpperCase(Locale.ROOT)
                    : DEFAULT_SETTLEMENT_CURRENCY
            );
            cfg.setMakerFeeBps(orDefault(request.makerFeeBps(), DEFAULT_MAKER_FEE_BPS));
            cfg.setTakerFeeBps(orDefault(request.takerFeeBps(), DEFAULT_TAKER_FEE_BPS));
            cfg.setSlippageBps(orDefault(request.slippageBps(), DEFAULT_SLIPPAGE_BPS));
            cfg.setIncludeFunding(!Boolean.FALSE.equals(request.includeFunding()));
            cfg.setRiskPerTradePct(orDefault(request.riskPerTradePct(), DEFAULT_RISK_PER_TRADE_PCT));
            cfg.setMaxDailyLossPct(orDefault(request.maxDailyLossPct(), DEFAULT_MAX_DAILY_LOSS_PCT));
            cfg.setEmergencyLossPct(orDefault(request.emergencyLossPct(), DEFAULT_EMERGENCY_LOSS_PCT));
            cfg.setMaxDrawdownPct(orDefault(request.maxDrawdownPct(), DEFAULT_MAX_DRAWDOWN_PCT));
            cfg.setMaxMarginUtilizationPct(orDefault(request.maxMarginUtilizationPct(), DEFAULT_MAX_MARGIN_UTIL_PCT));
            cfg.setMaxInstrumentExposurePct(orDefault(request.maxInstrumentExposurePct(), DEFAULT_MAX_INST_EXP_PCT));
            cfg.setMaxBtcEthExposurePct(orDefault(request.maxBtcEthExposurePct(), DEFAULT_MAX_BTC_ETH_EXP_PCT));
            cfg.setMaxLeverage(orDefault(request.maxLeverage(), DEFAULT_MAX_LEVERAGE));
            cfg.setStrategyVersionSemver(version.getVersionSemver());
            cfg.setStrategySpecHash(version.getSpecSha256());
            configRepository.saveAndFlush(cfg);

            securityAuditService.recordSecurityAndAudit(
                actor,
                AuditActorType.USER,
                null,
                "BACKTEST_RUN_CREATED",
                SecurityEventSeverity.INFO,
                SecurityEventOutcome.SUCCESS,
                "BacktestRun",
                savedRun.getExternalUuid().toString(),
                "Created isolated historical backtest run for strategy v" + version.getVersionSemver(),
                null,
                Map.of(
                    "strategyVersionUuid", version.getExternalUuid().toString(),
                    "specSha256", version.getSpecSha256(),
                    "timeframe", timeframe.getCode(),
                    "runMode", cfg.getRunMode().name()
                ),
                sourceIp,
                corrId
            );

            return savedRun.getExternalUuid();
        });

        boolean shouldExecute = !Boolean.FALSE.equals(request.autoExecute());
        if (shouldExecute) {
            return executeRun(createdUuid, request, sourceIp);
        }
        return queryService.getRun(createdUuid);
    }

    public BacktestRunResponse executeRun(UUID runUuid) {
        return executeRun(runUuid, null, null);
    }

    private BacktestRunResponse executeRun(UUID runUuid, CreateBacktestRunRequest originalRequest, String sourceIp) {
        PreparedSimulationContext ctx = transactionTemplate.execute(status -> {
            BacktestRunEntity run = runRepository.findByExternalUuidForUpdate(runUuid)
                .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
            if (run.getStatus() != BacktestStatus.QUEUED) {
                throw new ConflictException(
                    "INVALID_BACKTEST_STATE_TRANSITION",
                    "Backtest run must be QUEUED to execute; current status is " + run.getStatus() + "."
                );
            }

            BacktestConfigurationEntity cfg = configRepository.findByBacktestRun_Id(run.getId())
                .orElseThrow(() -> new ResourceNotFoundException("BacktestConfiguration", runUuid.toString()));
            ExchangeEntity deltaExchange = exchangeRepository
                .findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA)
                .orElseThrow();
            StrategyVersionEntity version = run.getStrategyVersion();
            List<String> exchangeSymbols = parseInstrumentList(cfg.getInstrumentsJson());
            List<ApprovedInstrumentSpec> specs = resolveApprovedSpecs(exchangeSymbols);
            StrategyTimeframe timeframe = cfg.getTimeframe();

            Map<String, List<Map<String, Object>>> candlesByInst = new LinkedHashMap<>();
            Map<String, Object> contractSpecsPayload = new LinkedHashMap<>();
            Map<String, Long> instrumentIds = new LinkedHashMap<>();
            boolean anyDegraded = false;
            List<String> missingGapIssues = new ArrayList<>();

            long stepSec = MarketDataInstrumentCatalog.durationSeconds(timeframe);
            for (ApprovedInstrumentSpec spec : specs) {
                InstrumentEntity inst = instrumentRepository.findBySymbol(spec.canonicalSymbol())
                    .orElseThrow(() -> new BusinessRuleViolationException(
                        "INSTRUMENT_MISSING", "Supported instrument missing: " + spec.canonicalSymbol()
                    ));
                instrumentIds.put(spec.canonicalSymbol(), inst.getId());
                instrumentIds.put(spec.exchangeSymbol(), inst.getId());

                List<Interval> missingIntervals = gapTrackingService.findMissingIntervalsFromStoredCandles(
                    deltaExchange.getId(),
                    inst.getId(),
                    timeframe,
                    cfg.getStartDateUtc(),
                    cfg.getEndDateUtc(),
                    stepSec
                );
                if (!missingIntervals.isEmpty()) {
                    String msg = spec.exchangeSymbol() + " has " + missingIntervals.size()
                        + " missing historical interval(s) between " + cfg.getStartDateUtc() + " and " + cfg.getEndDateUtc();
                    if (cfg.getIncompleteDataPolicy() == BacktestIncompleteDataPolicy.REJECT) {
                        missingGapIssues.add(msg);
                    } else {
                        anyDegraded = true;
                    }
                }

                Page<HistoricalCandleEntity> candlePage = candleRepository.findStoredCandlesInRange(
                    deltaExchange.getId(),
                    inst.getId(),
                    timeframe,
                    cfg.getStartDateUtc(),
                    cfg.getEndDateUtc(),
                    true,
                    PageRequest.of(0, Math.max(100, quantProperties.getMaxCandlesPerRun()))
                );
                List<Map<String, Object>> candleMaps = new ArrayList<>(candlePage.getNumberOfElements());
                for (HistoricalCandleEntity c : candlePage.getContent()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("symbol", spec.canonicalSymbol());
                    row.put("exchangeSymbol", spec.exchangeSymbol());
                    row.put("timeframe", timeframe.getCode());
                    row.put("openTimeUtc", c.getOpenTimeUtc().toString());
                    row.put("closeTimeUtc", c.getCloseTimeUtc().toString());
                    row.put("open", c.getOpenPrice());
                    row.put("high", c.getHighPrice());
                    row.put("low", c.getLowPrice());
                    row.put("close", c.getClosePrice());
                    row.put("volume", c.getVolume());
                    row.put("closed", Boolean.TRUE);
                    row.put("qualityFlag", c.getQualityFlag().name());
                    row.put("source", c.getMarketDataSource().getSourceCode());
                    candleMaps.add(row);
                }
                candlesByInst.put(spec.exchangeSymbol(), candleMaps);

                ExchangeContractSpecEntity ecs = contractSpecRepository
                    .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(deltaExchange.getId(), inst.getId())
                    .stream()
                    .findFirst()
                    .orElse(null);
                if (ecs != null) {
                    Map<String, Object> specMap = new LinkedHashMap<>();
                    specMap.put("instrument", spec.exchangeSymbol());
                    specMap.put("contractType", ecs.getContractType().name());
                    specMap.put("tickSize", ecs.getTickSize());
                    specMap.put("lotSize", ecs.getLotSize());
                    specMap.put("minOrderQty", ecs.getMinOrderQty());
                    specMap.put("maxExchangeLeverage", ecs.getMaxExchangeLeverage());
                    specMap.put("contractMultiplier", ecs.getContractMultiplier());
                    specMap.put("settlementCurrency", cfg.getSettlementCurrency());
                    contractSpecsPayload.put(spec.exchangeSymbol(), specMap);
                }
            }

            if (!missingGapIssues.isEmpty()) {
                run.setStatus(BacktestStatus.FAILED);
                run.setCompletedAtUtc(Instant.now());
                run.setErrorMessage(truncate(String.join("; ", missingGapIssues), 500));
                runRepository.saveAndFlush(run);
                return null;
            }

            run.setStatus(BacktestStatus.RUNNING);
            run.setStartedAtUtc(Instant.now());
            run.setIsDegraded(anyDegraded);
            runRepository.saveAndFlush(run);

            Map<String, Object> strategyPayload = buildPythonStrategyPayload(version, specs, timeframe);

            Map<String, Object> costConfig = new LinkedHashMap<>();
            costConfig.put("makerFeeBps", cfg.getMakerFeeBps());
            costConfig.put("takerFeeBps", cfg.getTakerFeeBps());
            costConfig.put("slippageBps", cfg.getSlippageBps());
            costConfig.put("includeFunding", Boolean.TRUE.equals(cfg.getIncludeFunding()));
            costConfig.put("feeScheduleAvailable", originalRequest == null || !Boolean.FALSE.equals(originalRequest.feeScheduleAvailable()));
            costConfig.put("useMakerEntry", originalRequest != null && Boolean.TRUE.equals(originalRequest.useMakerEntry()));
            costConfig.put("useMakerExit", originalRequest != null && Boolean.TRUE.equals(originalRequest.useMakerExit()));

            Map<String, Object> riskConfig = new LinkedHashMap<>();
            riskConfig.put("riskPerTradePct", cfg.getRiskPerTradePct());
            riskConfig.put("maxDailyLossPct", cfg.getMaxDailyLossPct());
            riskConfig.put("emergencyLossPct", cfg.getEmergencyLossPct());
            riskConfig.put("maxDrawdownPct", cfg.getMaxDrawdownPct());
            riskConfig.put("maxMarginUtilizationPct", cfg.getMaxMarginUtilizationPct());
            riskConfig.put("maxInstrumentExposurePct", cfg.getMaxInstrumentExposurePct());
            riskConfig.put("maxBtcEthExposurePct", cfg.getMaxBtcEthExposurePct());
            riskConfig.put("maxLeverage", cfg.getMaxLeverage());
            riskConfig.put("defaultStopPct", originalRequest != null && originalRequest.defaultStopPct() != null
                ? originalRequest.defaultStopPct()
                : DEFAULT_STOP_PCT);
            riskConfig.put("allowPartialFills", originalRequest != null && Boolean.TRUE.equals(originalRequest.allowPartialFills()));

            List<Map<String, Object>> fundingPayload = new ArrayList<>();
            if (originalRequest != null && originalRequest.fundingRates() != null) {
                for (FundingRateInput f : originalRequest.fundingRates()) {
                    ApprovedInstrumentSpec fSpec = MarketDataInstrumentCatalog.requireApprovedSymbol(f.instrument());
                    fundingPayload.add(Map.of(
                        "instrument", fSpec.exchangeSymbol(),
                        "fundingTimeUtc", f.fundingTimeUtc().toString(),
                        "fundingRate", f.fundingRate()
                    ));
                }
            }

            Map<String, Object> pyPayload = new LinkedHashMap<>();
            pyPayload.put("correlationId", run.getCorrelationId());
            pyPayload.put("strategy", strategyPayload);
            pyPayload.put("instruments", specs.stream().map(ApprovedInstrumentSpec::exchangeSymbol).toList());
            pyPayload.put("timeframe", timeframe.getCode());
            pyPayload.put("startDateUtc", cfg.getStartDateUtc().toString());
            pyPayload.put("endDateUtc", cfg.getEndDateUtc().toString());
            pyPayload.put("initialCapital", cfg.getSimulatedStartingEquity());
            pyPayload.put("settlementCurrency", cfg.getSettlementCurrency());
            pyPayload.put("runMode", cfg.getRunMode().name());
            pyPayload.put("executionTiming", cfg.getExecutionTiming().name());
            pyPayload.put("sameBarConflictPolicy", cfg.getSameBarConflictPolicy().name());
            pyPayload.put("incompleteDataPolicy", cfg.getIncompleteDataPolicy().name());
            pyPayload.put("costConfig", costConfig);
            pyPayload.put("riskConfig", riskConfig);
            pyPayload.put("contractSpecs", contractSpecsPayload);
            pyPayload.put("candlesByInstrument", candlesByInst);
            pyPayload.put("fundingRates", fundingPayload);

            return new PreparedSimulationContext(
                run.getExternalUuid(),
                run.getCorrelationId(),
                version.getSpecSha256(),
                pyPayload,
                instrumentIds,
                anyDegraded
            );
        });

        if (ctx == null) {
            return queryService.getRun(runUuid);
        }

        JsonNode pythonResult;
        try {
            pythonResult = quantClient.simulateBacktest(ctx.pythonPayload(), ctx.correlationId());
        } catch (RuntimeException ex) {
            markRunFailed(runUuid, ex.getMessage(), sourceIp, ctx.correlationId());
            throw ex;
        }

        persistPythonOutcome(ctx, pythonResult, sourceIp);
        return queryService.getRun(runUuid);
    }

    public BacktestRunResponse cancelRun(UUID runUuid, Long actorUserId, String sourceIp, String correlationId) {
        BacktestRunResponse result = transactionTemplate.execute(status -> {
            BacktestRunEntity run = runRepository.findByExternalUuidForUpdate(runUuid)
                .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
            if (isTerminal(run.getStatus())) {
                throw new ConflictException(
                    "INVALID_BACKTEST_STATE_TRANSITION",
                    "Cannot cancel backtest run in immutable terminal status " + run.getStatus() + "."
                );
            }
            run.setStatus(BacktestStatus.CANCELLED);
            run.setCompletedAtUtc(Instant.now());
            runRepository.saveAndFlush(run);

            UserEntity actor = actorUserId != null ? userRepository.findById(actorUserId).orElse(null) : run.getRequestedBy();
            securityAuditService.recordSecurityAndAudit(
                actor,
                AuditActorType.USER,
                null,
                "BACKTEST_RUN_CANCELLED",
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.SUCCESS,
                "BacktestRun",
                run.getExternalUuid().toString(),
                "Cancelled backtest run cleanly before completion",
                null,
                Map.of("runUuid", run.getExternalUuid().toString()),
                sourceIp,
                correlationId != null ? correlationId : run.getCorrelationId()
            );
            return queryService.toRunResponse(run);
        });
        return result;
    }

    public WalkForwardRunResponse executeWalkForward(
        CreateWalkForwardRequest request,
        Long actorUserId,
        String sourceIp,
        String headerCorrelationId
    ) {
        StrategyTimeframe timeframe = parseTimeframe(request.timeframe());
        List<ApprovedInstrumentSpec> specs = resolveApprovedSpecs(request.instruments());
        WalkForwardSplitMethod splitMethod;
        try {
            splitMethod = WalkForwardSplitMethod.valueOf(request.splitMethod().trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException(
                "INVALID_SPLIT_METHOD",
                "splitMethod must be ROLLING or ANCHORED."
            );
        }

        UUID wfUuid = transactionTemplate.execute(status -> {
            UserEntity actor = userRepository.findById(actorUserId)
                .orElseThrow(() -> new ResourceNotFoundException("User", String.valueOf(actorUserId)));
            StrategyVersionEntity version = strategyVersionRepository
                .findByExternalUuid(request.strategyVersionUuid())
                .orElseThrow(() -> new ResourceNotFoundException(
                    "StrategyVersion", request.strategyVersionUuid().toString()
                ));
            if (!Boolean.TRUE.equals(version.getIsImmutable())) {
                throw new BusinessRuleViolationException(
                    "STRATEGY_VERSION_NOT_IMMUTABLE",
                    "Walk-forward evaluation requires an immutable strategy version."
                );
            }

            WalkForwardRunEntity wf = new WalkForwardRunEntity();
            wf.setExternalUuid(UUID.randomUUID());
            wf.setStrategyVersion(version);
            wf.setRequestedBy(actor);
            wf.setSplitMethod(splitMethod);
            wf.setFoldCount((short) request.foldCount());
            wf.setInSampleDays((short) request.inSampleDays());
            wf.setOutOfSampleDays((short) request.outOfSampleDays());
            wf.setStatus(AsyncJobStatus.RUNNING);
            wf = walkForwardRepository.saveAndFlush(wf);
            return wf.getExternalUuid();
        });

        try {
            // Execute chronologically separated OOS folds using our exact BacktestRun pipeline (no leakage!)
            List<OutOfSampleResultEntity> oosEntities = new ArrayList<>();
            int passedFolds = 0;

            for (int foldIdx = 1; foldIdx <= request.foldCount(); foldIdx++) {
                int offsetDays = (foldIdx - 1) * request.outOfSampleDays();
                Instant isEnd = request.startDateUtc().plus((long) request.inSampleDays() + offsetDays, ChronoUnit.DAYS);
                Instant oosStart = isEnd;
                Instant oosEnd = oosStart.plus(request.outOfSampleDays(), ChronoUnit.DAYS);

                CreateBacktestRunRequest oosRunReq = new CreateBacktestRunRequest(
                    request.strategyVersionUuid(),
                    specs.stream().map(ApprovedInstrumentSpec::canonicalSymbol).toList(),
                    timeframe.getCode(),
                    oosStart,
                    oosEnd,
                    orDefault(request.initialCapital(), DEFAULT_INITIAL_CAPITAL),
                    DEFAULT_SETTLEMENT_CURRENCY,
                    BacktestRunMode.OUT_OF_SAMPLE,
                    BacktestExecutionTiming.NEXT_BAR_OPEN,
                    BacktestConflictPolicy.CONSERVATIVE_STOP_FIRST,
                    BacktestIncompleteDataPolicy.REJECT,
                    request.makerFeeBps(),
                    request.takerFeeBps(),
                    request.slippageBps(),
                    Boolean.TRUE,
                    Boolean.TRUE,
                    Boolean.FALSE,
                    Boolean.FALSE,
                    request.riskPerTradePct(),
                    null, null, null, null, null, null,
                    request.maxLeverage(),
                    null,
                    Boolean.FALSE,
                    "wf-" + wfUuid + "-fold-" + foldIdx,
                    Boolean.TRUE,
                    List.of()
                );

                BacktestRunResponse oosRes = createAndMaybeExecuteRun(
                    oosRunReq,
                    actorUserId,
                    sourceIp,
                    headerCorrelationId != null ? headerCorrelationId : wfUuid.toString()
                );

                boolean passed = oosRes.status() == BacktestStatus.COMPLETED
                    && oosRes.metrics() != null
                    && oosRes.metrics().netPnl().compareTo(BigDecimal.ZERO) > 0
                    && oosRes.metrics().maxDrawdownPct().compareTo(new BigDecimal("8.0000")) <= 0
                    && oosRes.metrics().totalTrades() > 0;
                if (passed) {
                    passedFolds++;
                }

                BacktestRunEntity oosRunEntity = runRepository.findByExternalUuid(oosRes.runUuid()).orElse(null);
                OutOfSampleResultEntity oos = new OutOfSampleResultEntity();
                oos.setBacktestRun(oosRunEntity);
                oos.setFoldIndex((short) foldIdx);
                oos.setOosStartUtc(oosStart);
                oos.setOosEndUtc(oosEnd);
                oos.setOosNetPnl(oosRes.metrics() != null ? oosRes.metrics().netPnl() : BigDecimal.ZERO);
                oos.setOosSharpe(oosRes.metrics() != null && oosRes.metrics().sharpeRatio() != null
                    ? oosRes.metrics().sharpeRatio()
                    : BigDecimal.ZERO);
                oos.setOosProfitFactor(oosRes.metrics() != null && oosRes.metrics().profitFactor() != null
                    ? oosRes.metrics().profitFactor()
                    : BigDecimal.ZERO);
                oos.setOosMaxDrawdownPct(oosRes.metrics() != null ? oosRes.metrics().maxDrawdownPct() : BigDecimal.ZERO);
                oos.setOosTradesCount(oosRes.metrics() != null ? oosRes.metrics().totalTrades() : 0);
                oos.setPassedFold(passed);
                oosEntities.add(oos);
            }

            BigDecimal stability = BigDecimal.valueOf(passedFolds)
                .multiply(new BigDecimal("100"))
                .divide(BigDecimal.valueOf(request.foldCount()), 4, java.math.RoundingMode.HALF_UP);

            transactionTemplate.executeWithoutResult(status -> {
                WalkForwardRunEntity wf = walkForwardRepository.findByExternalUuid(wfUuid).orElseThrow();
                for (OutOfSampleResultEntity item : oosEntities) {
                    item.setWalkForwardRun(wf);
                }
                oosRepository.saveAll(oosEntities);
                wf.setStabilityScore(stability);
                wf.setStatus(AsyncJobStatus.COMPLETED);
                walkForwardRepository.saveAndFlush(wf);
            });
        } catch (RuntimeException ex) {
            transactionTemplate.executeWithoutResult(status ->
                walkForwardRepository.findByExternalUuid(wfUuid).ifPresent(wf -> {
                    wf.setStatus(AsyncJobStatus.FAILED);
                    walkForwardRepository.saveAndFlush(wf);
                })
            );
            throw ex;
        }

        return queryService.getWalkForwardRun(wfUuid);
    }

    private void persistPythonOutcome(
        PreparedSimulationContext ctx,
        JsonNode root,
        String sourceIp
    ) {
        String returnedHash = root.path("strategySpecHash").asString("");
        if (!ctx.expectedSpecHash().equalsIgnoreCase(returnedHash)) {
            throw new BusinessRuleViolationException(
                "STRATEGY_HASH_MISMATCH",
                "Returned simulation strategySpecHash does not match persisted StrategyVersion SHA-256."
            );
        }

        String pyStatus = root.path("status").asString("FAILED");
        boolean pyDegraded = root.path("degraded").asBoolean(false);
        String pyErr = root.path("errorMessage").isNull() ? null : root.path("errorMessage").asString(null);

        transactionTemplate.executeWithoutResult(status -> {
            BacktestRunEntity run = runRepository.findByExternalUuidForUpdate(ctx.runUuid()).orElseThrow();
            if (run.getStatus() == BacktestStatus.CANCELLED) {
                return;
            }
            if (!"COMPLETED".equals(pyStatus)) {
                run.setStatus(BacktestStatus.FAILED);
                run.setCompletedAtUtc(Instant.now());
                run.setIsDegraded(ctx.degradedByGapCheck() || pyDegraded);
                run.setErrorMessage(truncate(pyErr != null ? pyErr : "Simulation reported FAILED status.", 500));
                runRepository.saveAndFlush(run);
                return;
            }

            JsonNode m = root.path("metrics");
            BacktestMetricsEntity metrics = new BacktestMetricsEntity();
            metrics.setBacktestRun(run);
            metrics.setGrossPnl(decimal(m, "grossPnl", BigDecimal.ZERO));
            metrics.setFinalEquity(decimalOrNull(m, "finalEquity"));
            metrics.setGrossProfit(decimal(m, "grossProfit", BigDecimal.ZERO));
            metrics.setGrossLoss(decimal(m, "grossLoss", BigDecimal.ZERO));
            metrics.setTotalFees(decimal(m, "totalFees", BigDecimal.ZERO));
            metrics.setTotalFunding(decimal(m, "totalFunding", BigDecimal.ZERO));
            metrics.setTotalSlippage(decimal(m, "totalSlippage", BigDecimal.ZERO));
            metrics.setNetPnl(decimal(m, "netPnl", BigDecimal.ZERO));
            metrics.setNetReturnPct(decimal(m, "netReturnPct", BigDecimal.ZERO));
            metrics.setSharpeRatio(decimalOrNull(m, "sharpeRatio"));
            metrics.setSortinoRatio(decimalOrNull(m, "sortinoRatio"));
            metrics.setCalmarRatio(decimalOrNull(m, "calmarRatio"));
            metrics.setProfitFactor(decimalOrNull(m, "profitFactor"));
            metrics.setMaxDrawdownPct(decimal(m, "maxDrawdownPct", BigDecimal.ZERO));
            metrics.setWinRatePct(decimalOrNull(m, "winRatePct"));
            metrics.setTotalTrades(m.path("totalTrades").asInt(0));
            metrics.setWinningTrades(m.path("winningTrades").asInt(0));
            metrics.setLosingTrades(m.path("losingTrades").asInt(0));
            metrics.setAverageWin(decimalOrNull(m, "averageWin"));
            metrics.setAverageLoss(decimalOrNull(m, "averageLoss"));
            metrics.setPayoffRatio(decimalOrNull(m, "payoffRatio"));
            metrics.setExpectancyPerTrade(decimalOrNull(m, "expectancyPerTrade"));
            metrics.setCagrPct(decimalOrNull(m, "cagrPct"));
            metrics.setAvgHoldingSeconds(m.path("avgHoldingSeconds").isNull() ? null : m.path("avgHoldingSeconds").asLong());

            Map<String, Object> detailEnvelope = new LinkedHashMap<>();
            detailEnvelope.put("longPerformance", objectMapper.convertValue(m.path("longPerformance"), Object.class));
            detailEnvelope.put("shortPerformance", objectMapper.convertValue(m.path("shortPerformance"), Object.class));
            detailEnvelope.put("instrumentBreakdown", objectMapper.convertValue(m.path("instrumentBreakdown"), Object.class));
            detailEnvelope.put("dailyPnl", objectMapper.convertValue(m.path("dailyPnl"), Object.class));
            detailEnvelope.put("costAssumptions", objectMapper.convertValue(m.path("costAssumptions"), Object.class));
            detailEnvelope.put("metricNotes", objectMapper.convertValue(m.path("metricNotes"), Object.class));
            detailEnvelope.put("reconciliation", objectMapper.convertValue(root.path("reconciliation"), Object.class));
            detailEnvelope.put("dataQualityByInstrument", objectMapper.convertValue(root.path("dataQualityByInstrument"), Object.class));
            metrics.setAnalyticsDetailJson(writeJson(detailEnvelope));
            metricsRepository.saveAndFlush(metrics);

            List<BacktestTradeEntity> tradeEntities = new ArrayList<>();
            for (JsonNode t : root.path("trades")) {
                String sym = t.path("instrument").asString();
                Long instId = ctx.instrumentIdsByCanonical().get(sym);
                InstrumentEntity instRef = instrumentRepository.getReferenceById(instId);

                BacktestTradeEntity te = new BacktestTradeEntity();
                te.setBacktestRun(run);
                te.setInstrument(instRef);
                te.setTradeSeq(t.path("tradeSeq").asInt());
                te.setSide(TradeSide.valueOf(t.path("side").asString()));
                te.setContractType(ContractType.valueOf(t.path("contractType").asString("LINEAR")));
                te.setSettlementCurrency(t.path("settlementCurrency").asString(DEFAULT_SETTLEMENT_CURRENCY));
                te.setEntryTimeUtc(Instant.parse(t.path("entryTimeUtc").asString()));
                te.setExitTimeUtc(Instant.parse(t.path("exitTimeUtc").asString()));
                te.setEntryPrice(decimal(t, "entryPrice", BigDecimal.ZERO));
                te.setExitPrice(decimal(t, "exitPrice", BigDecimal.ZERO));
                te.setQuantity(decimal(t, "quantity", BigDecimal.ZERO));
                te.setGrossPnl(decimal(t, "grossPnl", BigDecimal.ZERO));
                te.setFeeCost(decimal(t, "feeCost", BigDecimal.ZERO));
                te.setFundingCost(decimal(t, "fundingCost", BigDecimal.ZERO));
                te.setAnalyticalSlippageVsReq(decimal(t, "slippageCost", BigDecimal.ZERO));
                te.setNetPnl(decimal(t, "netPnl", BigDecimal.ZERO));
                te.setExitReason(truncate(t.path("exitReason").asString("SIGNAL"), 64));
                tradeEntities.add(te);
            }
            if (!tradeEntities.isEmpty()) {
                tradeRepository.saveAll(tradeEntities);
            }

            List<BacktestEquitySnapshotEntity> eqEntities = new ArrayList<>();
            for (JsonNode eq : root.path("equityCurve")) {
                BacktestEquitySnapshotEntity pt = new BacktestEquitySnapshotEntity();
                pt.setBacktestRun(run);
                pt.setSnapshotTimeUtc(Instant.parse(eq.path("snapshotTimeUtc").asString()));
                pt.setEquity(decimal(eq, "equity", BigDecimal.ZERO));
                pt.setCashBalance(decimalOrNull(eq, "cashBalance"));
                pt.setRealizedPnl(decimalOrNull(eq, "realizedPnl"));
                pt.setUnrealizedPnl(decimalOrNull(eq, "unrealizedPnl"));
                pt.setUsedMargin(decimalOrNull(eq, "usedMargin"));
                pt.setAvailableMargin(decimalOrNull(eq, "availableMargin"));
                pt.setCumulativeNetPnl(decimal(eq, "cumulativeNetPnl", BigDecimal.ZERO));
                pt.setDrawdownPct(decimal(eq, "drawdownPct", BigDecimal.ZERO));
                eqEntities.add(pt);
            }
            if (!eqEntities.isEmpty()) {
                equityRepository.saveAll(eqEntities);
            }

            List<BacktestRiskEventEntity> riskEntities = new ArrayList<>();
            for (JsonNode re : root.path("riskEvents")) {
                String sym = re.path("instrument").isNull() ? null : re.path("instrument").asString(null);
                InstrumentEntity instRef = sym != null && ctx.instrumentIdsByCanonical().containsKey(sym)
                    ? instrumentRepository.getReferenceById(ctx.instrumentIdsByCanonical().get(sym))
                    : null;

                BacktestRiskEventEntity riskEv = new BacktestRiskEventEntity();
                riskEv.setBacktestRun(run);
                riskEv.setInstrument(instRef);
                riskEv.setEventTimeUtc(Instant.parse(re.path("eventTimeUtc").asString()));
                riskEv.setEventType(truncate(re.path("eventType").asString("RISK_REJECTED"), 32));
                riskEv.setReasonCode(truncate(re.path("reasonCode").asString("RISK_LIMIT"), 64));
                riskEv.setDetail(truncate(re.path("detail").asString(""), 500));
                riskEv.setEquityAtEvent(decimal(re, "equityAtEvent", BigDecimal.ZERO));
                riskEv.setDailyLossPct(decimal(re, "dailyLossPct", BigDecimal.ZERO));
                riskEv.setDrawdownPct(decimal(re, "drawdownPct", BigDecimal.ZERO));
                riskEv.setMarginUtilizationPct(decimal(re, "marginUtilizationPct", BigDecimal.ZERO));
                riskEntities.add(riskEv);
            }
            if (!riskEntities.isEmpty()) {
                riskEventRepository.saveAll(riskEntities);
            }

            run.setStatus(BacktestStatus.COMPLETED);
            run.setCompletedAtUtc(Instant.now());
            run.setIsDegraded(ctx.degradedByGapCheck() || pyDegraded);
            runRepository.saveAndFlush(run);

            securityAuditService.recordSecurityAndAudit(
                run.getRequestedBy(),
                AuditActorType.USER,
                null,
                "BACKTEST_RUN_COMPLETED",
                SecurityEventSeverity.INFO,
                SecurityEventOutcome.SUCCESS,
                "BacktestRun",
                run.getExternalUuid().toString(),
                "Completed historical backtest simulation (totalTrades=" + metrics.getTotalTrades() + ", netPnl=" + metrics.getNetPnl() + ")",
                null,
                Map.of(
                    "netPnl", metrics.getNetPnl().toPlainString(),
                    "totalTrades", metrics.getTotalTrades(),
                    "degraded", run.getIsDegraded()
                ),
                sourceIp,
                run.getCorrelationId()
            );
        });
    }

    private boolean isTerminal(BacktestStatus status) {
        return status == BacktestStatus.COMPLETED
            || status == BacktestStatus.FAILED
            || status == BacktestStatus.CANCELLED;
    }

    private void markRunFailed(UUID runUuid, String message, String sourceIp, String corrId) {
        transactionTemplate.executeWithoutResult(status ->
            runRepository.findByExternalUuidForUpdate(runUuid).ifPresent(run -> {
                if (!isTerminal(run.getStatus())) {
                    run.setStatus(BacktestStatus.FAILED);
                    run.setCompletedAtUtc(Instant.now());
                    run.setErrorMessage(truncate(message, 500));
                    runRepository.saveAndFlush(run);
                    securityAuditService.recordSecurityAndAudit(
                        run.getRequestedBy(),
                        AuditActorType.USER,
                        null,
                        "BACKTEST_RUN_FAILED",
                        SecurityEventSeverity.WARNING,
                        SecurityEventOutcome.FAILURE,
                        "BacktestRun",
                        run.getExternalUuid().toString(),
                        truncate(message, 255),
                        null,
                        Map.of("error", truncate(message, 255)),
                        sourceIp,
                        corrId
                    );
                }
            })
        );
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> buildPythonStrategyPayload(
        StrategyVersionEntity version,
        List<ApprovedInstrumentSpec> specs,
        StrategyTimeframe timeframe
    ) {
        Map<String, Object> parsed;
        try {
            parsed = objectMapper.readValue(version.getDslSpecJson(), LinkedHashMap.class);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "Strategy DSL JSON is invalid.");
        }

        if (!parsed.containsKey("indicators")
            || (!parsed.containsKey("longRules") && !parsed.containsKey("shortRules"))) {
            throw new BusinessRuleViolationException(
                "STRATEGY_DSL_MISSING_RULES",
                "Strategy version dslSpecJson must define 'indicators' and at least one of 'longRules' or 'shortRules'."
            );
        }

        Map<String, Object> payload = new LinkedHashMap<>(parsed);
        payload.put("strategyId", version.getStrategy().getExternalUuid().toString());
        payload.put("strategyVersion", version.getVersionSemver());
        payload.put("strategySpecHash", version.getSpecSha256());
        payload.putIfAbsent("name", version.getStrategy().getName());
        payload.put("allowedInstruments", specs.stream().map(ApprovedInstrumentSpec::exchangeSymbol).toList());
        payload.put("supportedTimeframes", List.of(timeframe.getCode()));
        payload.putIfAbsent("allowedDirections", inferAllowedDirections(parsed));
        payload.putIfAbsent("allowIncompleteCandles", false);
        return payload;
    }

    private static List<String> inferAllowedDirections(Map<String, Object> parsed) {
        List<String> dirs = new ArrayList<>();
        if (parsed.get("longRules") != null) {
            dirs.add("LONG");
        }
        if (parsed.get("shortRules") != null) {
            dirs.add("SHORT");
        }
        return dirs;
    }

    private static void validateDslSpecPresent(String rawDsl) {
        if (rawDsl == null || rawDsl.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_DSL_SPEC", "Strategy version dslSpecJson is empty.");
        }
    }

    private static List<ApprovedInstrumentSpec> resolveApprovedSpecs(List<String> rawSymbols) {
        List<ApprovedInstrumentSpec> result = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (String raw : rawSymbols) {
            ApprovedInstrumentSpec spec = resolveApprovedSingle(raw);
            if (!seen.contains(spec.canonicalSymbol())) {
                seen.add(spec.canonicalSymbol());
                result.add(spec);
            }
        }
        return result;
    }

    private static ApprovedInstrumentSpec resolveApprovedSingle(String rawSymbol) {
        if (rawSymbol == null || rawSymbol.isBlank()) {
            throw new BusinessRuleViolationException("UNSUPPORTED_INSTRUMENT", "Instrument symbol is required.");
        }
        String upper = rawSymbol.trim().toUpperCase(Locale.ROOT);
        return MarketDataInstrumentCatalog.findByExchangeSymbol(upper)
            .orElseGet(() -> MarketDataInstrumentCatalog.requireApprovedSymbol(upper));
    }

    private static StrategyTimeframe parseTimeframe(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_TIMEFRAME", "Timeframe is required.");
        }
        try {
            return StrategyTimeframe.fromCode(raw.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("INVALID_TIMEFRAME", "Unsupported timeframe: " + raw);
        }
    }

    private List<String> parseInstrumentList(String json) {
        if (json == null || json.isBlank()) {
            return List.of("BTCUSD");
        }
        try {
            List<?> raw = objectMapper.readValue(json, List.class);
            List<String> out = new ArrayList<>(raw.size());
            for (Object item : raw) {
                if (item != null) {
                    out.add(item.toString());
                }
            }
            return out.isEmpty() ? List.of("BTCUSD") : out;
        } catch (Exception ex) {
            return List.of("BTCUSD");
        }
    }

    private String writeJson(Object obj) {
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to serialize JSON", ex);
        }
    }

    private static BigDecimal decimal(JsonNode node, String field, BigDecimal fallback) {
        JsonNode val = node.get(field);
        if (val == null || val.isNull() || val.asString("").isBlank()) {
            return fallback;
        }
        return new BigDecimal(val.asString());
    }

    private static BigDecimal decimalOrNull(JsonNode node, String field) {
        JsonNode val = node.get(field);
        if (val == null || val.isNull() || val.asString("").isBlank()) {
            return null;
        }
        return new BigDecimal(val.asString());
    }

    private static String normalizeCorrelationId(String header, UUID runUuid) {
        if (header != null && !header.isBlank() && header.trim().length() <= 64) {
            return header.trim();
        }
        return "bt-" + runUuid;
    }

    private static <T> T orDefault(T val, T fallback) {
        return val != null ? val : fallback;
    }

    private static String truncate(String val, int maxLen) {
        if (val == null) {
            return null;
        }
        return val.length() <= maxLen ? val : val.substring(0, maxLen);
    }
}
