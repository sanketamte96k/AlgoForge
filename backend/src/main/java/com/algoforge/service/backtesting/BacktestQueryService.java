package com.algoforge.service.backtesting;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestEquitySnapshotEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRiskEventEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.BacktestTradeEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRiskEventRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestConfigurationSummary;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestEquityPointResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestMetricsResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestRiskEventResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestRunResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestTradeResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.BacktestVersionComparisonResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.WalkForwardFoldResponse;
import com.algoforge.service.backtesting.dto.BacktestingDtos.WalkForwardRunResponse;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

/**
 * Read-only query service for persisted backtest runs, metrics, immutable trade ledgers,
 * virtual equity curves, risk events, walk-forward folds, and version comparisons.
 */
@Service
public class BacktestQueryService {

    private static final int MAX_PAGE_SIZE = 1000;

    private final BacktestRunRepository runRepository;
    private final BacktestConfigurationRepository configRepository;
    private final BacktestMetricsRepository metricsRepository;
    private final BacktestTradeRepository tradeRepository;
    private final BacktestEquitySnapshotRepository equityRepository;
    private final BacktestRiskEventRepository riskEventRepository;
    private final WalkForwardRunRepository walkForwardRepository;
    private final OutOfSampleResultRepository oosRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final ObjectMapper objectMapper;

    public BacktestQueryService(
        BacktestRunRepository runRepository,
        BacktestConfigurationRepository configRepository,
        BacktestMetricsRepository metricsRepository,
        BacktestTradeRepository tradeRepository,
        BacktestEquitySnapshotRepository equityRepository,
        BacktestRiskEventRepository riskEventRepository,
        WalkForwardRunRepository walkForwardRepository,
        OutOfSampleResultRepository oosRepository,
        StrategyVersionRepository strategyVersionRepository,
        ObjectMapper objectMapper
    ) {
        this.runRepository = Objects.requireNonNull(runRepository);
        this.configRepository = Objects.requireNonNull(configRepository);
        this.metricsRepository = Objects.requireNonNull(metricsRepository);
        this.tradeRepository = Objects.requireNonNull(tradeRepository);
        this.equityRepository = Objects.requireNonNull(equityRepository);
        this.riskEventRepository = Objects.requireNonNull(riskEventRepository);
        this.walkForwardRepository = Objects.requireNonNull(walkForwardRepository);
        this.oosRepository = Objects.requireNonNull(oosRepository);
        this.strategyVersionRepository = Objects.requireNonNull(strategyVersionRepository);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    @Transactional(readOnly = true)
    public PagedData<BacktestRunResponse> listRuns(
        UUID strategyVersionUuid,
        BacktestStatus status,
        int page,
        int size
    ) {
        Long versionId = strategyVersionUuid != null
            ? strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("StrategyVersion", strategyVersionUuid.toString()))
                .getId()
            : null;
        int boundedSize = boundSize(size, 25);
        Page<BacktestRunEntity> runs = runRepository.findFilteredRuns(
            versionId,
            status,
            PageRequest.of(Math.max(0, page), boundedSize)
        );
        return PagedData.fromPage(runs, this::toRunResponse);
    }

    @Transactional(readOnly = true)
    public BacktestRunResponse getRun(UUID runUuid) {
        BacktestRunEntity run = runRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
        return toRunResponse(run);
    }

    @Transactional(readOnly = true)
    public BacktestMetricsResponse getMetrics(UUID runUuid) {
        BacktestRunEntity run = runRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
        BacktestConfigurationEntity cfg = configRepository.findByBacktestRun_Id(run.getId()).orElse(null);
        BacktestMetricsEntity metrics = metricsRepository.findByBacktestRun_Id(run.getId())
            .orElseThrow(() -> new ResourceNotFoundException("BacktestMetrics", runUuid.toString()));
        return toMetricsResponse(metrics, cfg);
    }

    @Transactional(readOnly = true)
    public PagedData<BacktestTradeResponse> getTrades(UUID runUuid, int page, int size) {
        BacktestRunEntity run = runRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
        int boundedSize = boundSize(size, 200);
        Page<BacktestTradeEntity> trades = tradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(
            run.getId(),
            PageRequest.of(Math.max(0, page), boundedSize)
        );
        return PagedData.fromPage(trades, t -> new BacktestTradeResponse(
            t.getTradeSeq(),
            t.getInstrument().getSymbol(),
            t.getSide(),
            t.getContractType(),
            t.getSettlementCurrency(),
            t.getEntryTimeUtc(),
            t.getExitTimeUtc(),
            t.getEntryPrice(),
            t.getExitPrice(),
            t.getQuantity(),
            t.getGrossPnl(),
            t.getFeeCost(),
            t.getFundingCost(),
            t.getAnalyticalSlippageVsReq(),
            t.getNetPnl(),
            t.getExitReason()
        ));
    }

    @Transactional(readOnly = true)
    public PagedData<BacktestEquityPointResponse> getEquityCurve(UUID runUuid, int page, int size) {
        BacktestRunEntity run = runRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
        int boundedSize = boundSize(size, 500);
        Page<BacktestEquitySnapshotEntity> points = equityRepository
            .findPageByBacktestRun_IdOrderBySnapshotTimeUtcAscIdAsc(
                run.getId(),
                PageRequest.of(Math.max(0, page), boundedSize)
            );
        return PagedData.fromPage(points, p -> new BacktestEquityPointResponse(
            p.getSnapshotTimeUtc(),
            p.getEquity(),
            p.getCashBalance(),
            p.getRealizedPnl(),
            p.getUnrealizedPnl(),
            p.getUsedMargin(),
            p.getAvailableMargin(),
            p.getCumulativeNetPnl(),
            p.getDrawdownPct()
        ));
    }

    @Transactional(readOnly = true)
    public PagedData<BacktestRiskEventResponse> getRiskEvents(UUID runUuid, int page, int size) {
        BacktestRunEntity run = runRepository.findByExternalUuid(runUuid)
            .orElseThrow(() -> new ResourceNotFoundException("BacktestRun", runUuid.toString()));
        int boundedSize = boundSize(size, 200);
        Page<BacktestRiskEventEntity> events = riskEventRepository
            .findByBacktestRun_IdOrderByEventTimeUtcAscIdAsc(
                run.getId(),
                PageRequest.of(Math.max(0, page), boundedSize)
            );
        return PagedData.fromPage(events, e -> new BacktestRiskEventResponse(
            e.getEventTimeUtc(),
            e.getInstrument() != null ? e.getInstrument().getSymbol() : null,
            e.getEventType(),
            e.getReasonCode(),
            e.getDetail(),
            e.getEquityAtEvent(),
            e.getDailyLossPct(),
            e.getDrawdownPct(),
            e.getMarginUtilizationPct()
        ));
    }

    @Transactional(readOnly = true)
    public WalkForwardRunResponse getWalkForwardRun(UUID walkForwardUuid) {
        WalkForwardRunEntity wf = walkForwardRepository.findByExternalUuid(walkForwardUuid)
            .orElseThrow(() -> new ResourceNotFoundException("WalkForwardRun", walkForwardUuid.toString()));
        return toWalkForwardResponse(wf);
    }

    @Transactional(readOnly = true)
    public PagedData<WalkForwardRunResponse> listWalkForwardRuns(UUID strategyVersionUuid, int page, int size) {
        if (strategyVersionUuid == null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_VERSION_REQUIRED",
                "strategyVersionUuid is required to list walk-forward runs."
            );
        }
        Long versionId = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("StrategyVersion", strategyVersionUuid.toString()))
            .getId();
        Page<WalkForwardRunEntity> runs = walkForwardRepository.findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(
            versionId,
            PageRequest.of(Math.max(0, page), boundSize(size, 25))
        );
        return PagedData.fromPage(runs, this::toWalkForwardResponse);
    }

    @Transactional(readOnly = true)
    public BacktestVersionComparisonResponse compareRuns(List<UUID> runUuids) {
        if (runUuids == null || runUuids.isEmpty() || runUuids.size() > 10) {
            throw new BusinessRuleViolationException(
                "INVALID_COMPARISON_REQUEST",
                "Provide between 1 and 10 backtest run UUIDs to compare."
            );
        }
        List<BacktestRunResponse> responses = new ArrayList<>(runUuids.size());
        for (UUID runUuid : runUuids) {
            responses.add(getRun(runUuid));
        }
        return new BacktestVersionComparisonResponse(
            responses,
            "Analytical historical simulation comparison only; forward paper-trading qualification (60d/50 trades/PF>=1.50/DD<=8%) remains separate."
        );
    }

    public BacktestRunResponse toRunResponse(BacktestRunEntity run) {
        BacktestConfigurationEntity cfg = configRepository.findByBacktestRun_Id(run.getId()).orElse(null);
        BacktestMetricsEntity metrics = metricsRepository.findByBacktestRun_Id(run.getId()).orElse(null);
        return new BacktestRunResponse(
            run.getExternalUuid(),
            run.getStrategyVersion().getStrategy().getExternalUuid(),
            run.getStrategyVersion().getExternalUuid(),
            run.getStrategyVersion().getStrategy().getName(),
            run.getStrategyVersion().getVersionSemver(),
            run.getStrategySpecHash() != null ? run.getStrategySpecHash() : run.getStrategyVersion().getSpecSha256(),
            run.getStatus(),
            Boolean.TRUE.equals(run.getIsDegraded()),
            run.getCorrelationId(),
            run.getIdempotencyKey(),
            run.getErrorMessage(),
            run.getStartedAtUtc(),
            run.getCompletedAtUtc(),
            run.getCreatedAtUtc(),
            run.getUpdatedAtUtc(),
            cfg != null ? toConfigSummary(cfg) : null,
            metrics != null ? toMetricsResponse(metrics, cfg) : null,
            true
        );
    }

    private BacktestConfigurationSummary toConfigSummary(BacktestConfigurationEntity cfg) {
        List<String> instruments = parseJson(cfg.getInstrumentsJson(), new TypeReference<>() {
        });
        return new BacktestConfigurationSummary(
            cfg.getTimeframe() != null ? cfg.getTimeframe().getCode() : null,
            instruments != null ? instruments : List.of(),
            cfg.getStartDateUtc(),
            cfg.getEndDateUtc(),
            cfg.getSimulatedStartingEquity(),
            cfg.getSettlementCurrency(),
            cfg.getRunMode(),
            cfg.getExecutionTiming(),
            cfg.getSameBarConflictPolicy(),
            cfg.getIncompleteDataPolicy(),
            cfg.getMakerFeeBps(),
            cfg.getTakerFeeBps(),
            cfg.getSlippageBps(),
            Boolean.TRUE.equals(cfg.getIncludeFunding()),
            cfg.getRiskPerTradePct(),
            cfg.getMaxDailyLossPct(),
            cfg.getEmergencyLossPct(),
            cfg.getMaxDrawdownPct(),
            cfg.getMaxMarginUtilizationPct(),
            cfg.getMaxInstrumentExposurePct(),
            cfg.getMaxBtcEthExposurePct(),
            cfg.getMaxLeverage(),
            cfg.getStrategyVersionSemver(),
            cfg.getStrategySpecHash()
        );
    }

    private BacktestMetricsResponse toMetricsResponse(
        BacktestMetricsEntity m,
        BacktestConfigurationEntity cfg
    ) {
        Object detail = parseJson(m.getAnalyticsDetailJson(), new TypeReference<>() {
        });
        return new BacktestMetricsResponse(
            cfg != null ? cfg.getSimulatedStartingEquity() : null,
            m.getFinalEquity(),
            m.getGrossPnl(),
            m.getGrossProfit(),
            m.getGrossLoss(),
            m.getTotalFees(),
            m.getTotalFunding(),
            m.getTotalSlippage(),
            m.getNetPnl(),
            m.getNetReturnPct(),
            m.getSharpeRatio(),
            m.getSortinoRatio(),
            m.getCalmarRatio(),
            m.getProfitFactor(),
            m.getMaxDrawdownPct(),
            m.getWinRatePct(),
            m.getTotalTrades() != null ? m.getTotalTrades() : 0,
            m.getWinningTrades() != null ? m.getWinningTrades() : 0,
            m.getLosingTrades() != null ? m.getLosingTrades() : 0,
            m.getAverageWin(),
            m.getAverageLoss(),
            m.getPayoffRatio(),
            m.getExpectancyPerTrade(),
            m.getCagrPct(),
            m.getAvgHoldingSeconds(),
            detail
        );
    }

    private WalkForwardRunResponse toWalkForwardResponse(WalkForwardRunEntity wf) {
        List<WalkForwardFoldResponse> allFolds = new ArrayList<>();
        oosRepository.findByWalkForwardRun_IdAndPassedFold(wf.getId(), true)
            .forEach(r -> allFolds.add(toFoldDto(r)));
        oosRepository.findByWalkForwardRun_IdAndPassedFold(wf.getId(), false)
            .forEach(r -> allFolds.add(toFoldDto(r)));
        allFolds.sort(Comparator.comparingInt(WalkForwardFoldResponse::foldIndex));

        return new WalkForwardRunResponse(
            wf.getExternalUuid(),
            wf.getStrategyVersion().getExternalUuid(),
            wf.getSplitMethod().name(),
            wf.getFoldCount(),
            wf.getInSampleDays(),
            wf.getOutOfSampleDays(),
            wf.getStabilityScore(),
            wf.getStatus().name(),
            wf.getCreatedAtUtc(),
            allFolds
        );
    }

    private static WalkForwardFoldResponse toFoldDto(OutOfSampleResultEntity r) {
        return new WalkForwardFoldResponse(
            r.getFoldIndex(),
            r.getBacktestRun() != null ? r.getBacktestRun().getExternalUuid() : null,
            r.getOosStartUtc(),
            r.getOosEndUtc(),
            r.getOosNetPnl(),
            r.getOosSharpe(),
            r.getOosProfitFactor(),
            r.getOosMaxDrawdownPct(),
            r.getOosTradesCount(),
            Boolean.TRUE.equals(r.getPassedFold())
        );
    }

    private <T> T parseJson(String raw, TypeReference<T> ref) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(raw, ref);
        } catch (Exception ex) {
            return null;
        }
    }

    private static int boundSize(int requested, int defaultSize) {
        if (requested <= 0) {
            return defaultSize;
        }
        return Math.min(requested, MAX_PAGE_SIZE);
    }
}
