package com.algoforge.service.backtesting.dto;

import com.algoforge.enums.BacktestConflictPolicy;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestIncompleteDataPolicy;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.TradeSide;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Immutable request and response DTOs for Phase 16.4.3.6 Hybrid Backtesting APIs. */
public final class BacktestingDtos {

    private BacktestingDtos() {
    }

    public record FundingRateInput(
        @NotBlank String instrument,
        @NotNull Instant fundingTimeUtc,
        @NotNull @DecimalMin("-0.05") @DecimalMax("0.05") BigDecimal fundingRate
    ) {
    }

    public record CreateBacktestRunRequest(
        @NotNull UUID strategyVersionUuid,
        @NotEmpty @Size(max = 3) List<@NotBlank String> instruments,
        @NotBlank String timeframe,
        @NotNull Instant startDateUtc,
        @NotNull Instant endDateUtc,
        @DecimalMin("1.0") BigDecimal initialCapital,
        @Size(max = 16) String settlementCurrency,
        BacktestRunMode runMode,
        BacktestExecutionTiming executionTiming,
        BacktestConflictPolicy sameBarConflictPolicy,
        BacktestIncompleteDataPolicy incompleteDataPolicy,
        @DecimalMin("0") @DecimalMax("500") BigDecimal makerFeeBps,
        @DecimalMin("0") @DecimalMax("500") BigDecimal takerFeeBps,
        @DecimalMin("0") @DecimalMax("500") BigDecimal slippageBps,
        Boolean includeFunding,
        Boolean feeScheduleAvailable,
        Boolean useMakerEntry,
        Boolean useMakerExit,
        @DecimalMin("0.01") @DecimalMax("25") BigDecimal riskPerTradePct,
        @DecimalMin("0.1") @DecimalMax("50") BigDecimal maxDailyLossPct,
        @DecimalMin("0.1") @DecimalMax("100") BigDecimal emergencyLossPct,
        @DecimalMin("0.1") @DecimalMax("100") BigDecimal maxDrawdownPct,
        @DecimalMin("1") @DecimalMax("100") BigDecimal maxMarginUtilizationPct,
        @DecimalMin("1") @DecimalMax("100") BigDecimal maxInstrumentExposurePct,
        @DecimalMin("1") @DecimalMax("100") BigDecimal maxBtcEthExposurePct,
        @DecimalMin("1") @DecimalMax("50") BigDecimal maxLeverage,
        @DecimalMin("0.0001") @DecimalMax("0.5") BigDecimal defaultStopPct,
        Boolean allowPartialFills,
        @Size(max = 128) String idempotencyKey,
        Boolean autoExecute,
        List<FundingRateInput> fundingRates
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BacktestConfigurationSummary(
        String timeframe,
        List<String> instruments,
        Instant startDateUtc,
        Instant endDateUtc,
        BigDecimal simulatedStartingEquity,
        String settlementCurrency,
        BacktestRunMode runMode,
        BacktestExecutionTiming executionTiming,
        BacktestConflictPolicy sameBarConflictPolicy,
        BacktestIncompleteDataPolicy incompleteDataPolicy,
        BigDecimal makerFeeBps,
        BigDecimal takerFeeBps,
        BigDecimal slippageBps,
        boolean includeFunding,
        BigDecimal riskPerTradePct,
        BigDecimal maxDailyLossPct,
        BigDecimal emergencyLossPct,
        BigDecimal maxDrawdownPct,
        BigDecimal maxMarginUtilizationPct,
        BigDecimal maxInstrumentExposurePct,
        BigDecimal maxBtcEthExposurePct,
        BigDecimal maxLeverage,
        String strategyVersionSemver,
        String strategySpecHash
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BacktestMetricsResponse(
        BigDecimal initialCapital,
        BigDecimal finalEquity,
        BigDecimal grossPnl,
        BigDecimal grossProfit,
        BigDecimal grossLoss,
        BigDecimal totalFees,
        BigDecimal totalFunding,
        BigDecimal totalSlippage,
        BigDecimal netPnl,
        BigDecimal netReturnPct,
        BigDecimal sharpeRatio,
        BigDecimal sortinoRatio,
        BigDecimal calmarRatio,
        BigDecimal profitFactor,
        BigDecimal maxDrawdownPct,
        BigDecimal winRatePct,
        int totalTrades,
        int winningTrades,
        int losingTrades,
        BigDecimal averageWin,
        BigDecimal averageLoss,
        BigDecimal payoffRatio,
        BigDecimal expectancyPerTrade,
        BigDecimal cagrPct,
        Long avgHoldingSeconds,
        Object analyticsDetail
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BacktestRunResponse(
        UUID runUuid,
        UUID strategyUuid,
        UUID strategyVersionUuid,
        String strategyName,
        String strategyVersionSemver,
        String strategySpecHash,
        BacktestStatus status,
        boolean degraded,
        String correlationId,
        String idempotencyKey,
        String errorMessage,
        Instant startedAtUtc,
        Instant completedAtUtc,
        Instant createdAtUtc,
        Instant updatedAtUtc,
        BacktestConfigurationSummary configuration,
        BacktestMetricsResponse metrics,
        boolean analyticalOnly
    ) {
    }

    public record BacktestTradeResponse(
        int tradeSeq,
        String symbol,
        TradeSide side,
        ContractType contractType,
        String settlementCurrency,
        Instant entryTimeUtc,
        Instant exitTimeUtc,
        BigDecimal entryPrice,
        BigDecimal exitPrice,
        BigDecimal quantity,
        BigDecimal grossPnl,
        BigDecimal feeCost,
        BigDecimal fundingCost,
        BigDecimal slippageCost,
        BigDecimal netPnl,
        String exitReason
    ) {
    }

    public record BacktestEquityPointResponse(
        Instant snapshotTimeUtc,
        BigDecimal equity,
        BigDecimal cashBalance,
        BigDecimal realizedPnl,
        BigDecimal unrealizedPnl,
        BigDecimal usedMargin,
        BigDecimal availableMargin,
        BigDecimal cumulativeNetPnl,
        BigDecimal drawdownPct
    ) {
    }

    public record BacktestRiskEventResponse(
        Instant eventTimeUtc,
        String symbol,
        String eventType,
        String reasonCode,
        String detail,
        BigDecimal equityAtEvent,
        BigDecimal dailyLossPct,
        BigDecimal drawdownPct,
        BigDecimal marginUtilizationPct
    ) {
    }

    public record CreateWalkForwardRequest(
        @NotNull UUID strategyVersionUuid,
        @NotEmpty @Size(max = 3) List<@NotBlank String> instruments,
        @NotBlank String timeframe,
        @NotBlank String splitMethod,
        @Min(2) @Max(12) int foldCount,
        @Min(1) @Max(365) int inSampleDays,
        @Min(1) @Max(180) int outOfSampleDays,
        @NotNull Instant startDateUtc,
        @DecimalMin("1.0") BigDecimal initialCapital,
        BigDecimal makerFeeBps,
        BigDecimal takerFeeBps,
        BigDecimal slippageBps,
        BigDecimal riskPerTradePct,
        BigDecimal maxLeverage
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WalkForwardFoldResponse(
        int foldIndex,
        UUID backtestRunUuid,
        Instant oosStartUtc,
        Instant oosEndUtc,
        BigDecimal oosNetPnl,
        BigDecimal oosSharpe,
        BigDecimal oosProfitFactor,
        BigDecimal oosMaxDrawdownPct,
        int oosTradesCount,
        boolean passedFold
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record WalkForwardRunResponse(
        UUID walkForwardUuid,
        UUID strategyVersionUuid,
        String splitMethod,
        int foldCount,
        int inSampleDays,
        int outOfSampleDays,
        BigDecimal stabilityScore,
        String status,
        Instant createdAtUtc,
        List<WalkForwardFoldResponse> folds
    ) {
    }

    public record BacktestVersionComparisonResponse(
        List<BacktestRunResponse> runs,
        String comparisonNote
    ) {
    }
}
