package com.algoforge.service.risk.dto;

import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable DTO contracts for Domain I centralized portfolio and strategy risk management services. */
public final class RiskDtos {

    private RiskDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SimulationRiskPolicyDefaultsResponse(
        BigDecimal riskPerTradePct,
        BigDecimal dailyLossLimitPct,
        BigDecimal emergencyLossLimitPct,
        BigDecimal maxPortfolioDrawdownPct,
        BigDecimal maxMarginUtilizationPct,
        BigDecimal maxSingleInstrumentAllocationPct,
        BigDecimal maxBtcEthCombinedAllocationPct,
        String correlationCapabilityStatus,
        String disclaimer
    ) {
    }

    public record RiskEntryEvaluationRequest(
        @NotBlank(message = "portfolioUuid is required.")
        @ValidUuid
        String portfolioUuid,

        @NotNull(message = "expectedScope is required.")
        AccountScope expectedScope,

        @NotBlank(message = "strategyVersionUuid is required.")
        @ValidUuid
        String strategyVersionUuid,

        @NotBlank(message = "instrumentUuid is required.")
        @ValidUuid
        String instrumentUuid,

        @ValidUuid
        String contractSpecUuid,

        Boolean allowUnverifiedPaperEstimate,

        @NotNull(message = "direction is required.")
        TradeSide direction,

        @NotNull(message = "entryPrice is required.")
        @DecimalMin(value = "0.00000001", message = "entryPrice must be positive.")
        BigDecimal entryPrice,

        BigDecimal stopLossPrice,

        @NotNull(message = "quantity is required.")
        @DecimalMin(value = "0.000000000001", message = "quantity must be positive.")
        BigDecimal quantity,

        @NotNull(message = "requestedLeverage is required.")
        @DecimalMin(value = "1.0000", message = "requestedLeverage must be >= 1.0000.")
        BigDecimal requestedLeverage,

        @DecimalMin(value = "0.00000000", message = "estimatedFeeAmount must be >= 0.")
        BigDecimal estimatedFeeAmount,

        @DecimalMin(value = "0.000000", message = "estimatedSlippageBps must be >= 0.")
        BigDecimal estimatedSlippageBps,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        Boolean reserveRisk,

        @Size(max = 32, message = "profileCode must not exceed 32 characters.")
        String profileCode
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RiskEvaluationDecision(
        boolean allowed,
        String decisionStatus,
        List<String> reasonCodes,
        String reasonSummary,
        String portfolioUuid,
        AccountScope accountScope,
        String strategyVersionUuid,
        String instrumentUuid,
        String instrumentSymbol,
        String riskConfigurationUuid,
        String riskCalculationStatus,
        boolean liquidationCalculationVerified,
        String correlationCapabilityStatus,
        String correlationCapabilityNote,
        boolean dailyBlockActive,
        boolean emergencyLockActive,
        boolean reconciliationRequired,
        int pendingEntriesCancelRequestedCount,
        boolean emergencyCloseRequested,
        String executionContractStatus,
        String reservationIdempotencyKey,
        Instant reservationExpiresAtUtc,
        BigDecimal currentEquity,
        BigDecimal peakEquityReference,
        String peakEquitySource,
        BigDecimal drawdownPct,
        BigDecimal dailyNetPnl,
        BigDecimal dailyLossPct,
        BigDecimal currentMarginUtilizationPct,
        BigDecimal projectedMarginUtilizationPct,
        BigDecimal proposedNotional,
        BigDecimal proposedMarginRequired,
        BigDecimal proposedRiskAmount,
        BigDecimal maxRiskBudgetAmount,
        BigDecimal projectedSingleInstrumentPct,
        BigDecimal projectedBtcEthCombinedPct,
        List<String> policyDiscrepancies,
        Instant evaluatedAtUtc
    ) {
    }

    public record ReleaseRiskReservationRequest(
        @NotBlank(message = "portfolioUuid is required.")
        @ValidUuid
        String portfolioUuid,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        @NotBlank(message = "reason is required.")
        @Size(min = 3, max = 255, message = "reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RiskReservationReleaseResponse(
        String portfolioUuid,
        String idempotencyKey,
        boolean released,
        Instant releasedAtUtc
    ) {
    }

    public record InitializePaperRiskProfileRequest(
        @Size(min = 2, max = 32, message = "profileCode must be between 2 and 32 characters.")
        String profileCode,

        @Size(min = 2, max = 80, message = "profileName must be between 2 and 80 characters.")
        String profileName,

        @NotBlank(message = "reason is required.")
        @Size(min = 3, max = 255, message = "reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    public record UpdateRiskConfigurationRequest(
        @NotBlank(message = "riskProfileUuid is required.")
        @ValidUuid
        String riskProfileUuid,

        @NotNull(message = "riskPerTradePct is required.")
        @DecimalMin(value = "0.0100", message = "riskPerTradePct must be >= 0.0100%.")
        @DecimalMax(value = "5.0000", message = "riskPerTradePct must be <= 5.0000%.")
        BigDecimal riskPerTradePct,

        @NotNull(message = "maxLeverage is required.")
        @DecimalMin(value = "1.0000", message = "maxLeverage must be >= 1.0000.")
        @DecimalMax(value = "50.0000", message = "maxLeverage must be <= 50.0000.")
        BigDecimal maxLeverage,

        Boolean dynamicLeverageEnabled,

        @NotNull(message = "dailyLossLimitPct is required.")
        @DecimalMin(value = "0.1000", message = "dailyLossLimitPct must be >= 0.1000%.")
        @DecimalMax(value = "25.0000", message = "dailyLossLimitPct must be <= 25.0000%.")
        BigDecimal dailyLossLimitPct,

        @NotNull(message = "emergencyLossLimitPct is required.")
        @DecimalMin(value = "0.1000", message = "emergencyLossLimitPct must be >= 0.1000%.")
        @DecimalMax(value = "35.0000", message = "emergencyLossLimitPct must be <= 35.0000%.")
        BigDecimal emergencyLossLimitPct,

        @NotNull(message = "maxPortfolioDrawdownPct is required.")
        @DecimalMin(value = "0.5000", message = "maxPortfolioDrawdownPct must be >= 0.5000%.")
        @DecimalMax(value = "50.0000", message = "maxPortfolioDrawdownPct must be <= 50.0000%.")
        BigDecimal maxPortfolioDrawdownPct,

        @NotNull(message = "maxMarginUtilizationPct is required.")
        @DecimalMin(value = "1.0000", message = "maxMarginUtilizationPct must be >= 1.0000%.")
        @DecimalMax(value = "90.0000", message = "maxMarginUtilizationPct must be <= 90.0000%.")
        BigDecimal maxMarginUtilizationPct,

        @NotNull(message = "minLiquidationBufferPct is required.")
        @DecimalMin(value = "1.0000", message = "minLiquidationBufferPct must be >= 1.0000%.")
        @DecimalMax(value = "80.0000", message = "minLiquidationBufferPct must be <= 80.0000%.")
        BigDecimal minLiquidationBufferPct,

        @DecimalMin(value = "0.1000", message = "correlationThreshold must be >= 0.1000.")
        @DecimalMax(value = "1.0000", message = "correlationThreshold must be <= 1.0000.")
        BigDecimal correlationThreshold,

        @NotNull(message = "maxCorrelatedExposurePct is required.")
        @DecimalMin(value = "1.0000", message = "maxCorrelatedExposurePct must be >= 1.0000%.")
        @DecimalMax(value = "100.0000", message = "maxCorrelatedExposurePct must be <= 100.0000%.")
        BigDecimal maxCorrelatedExposurePct,

        Boolean confirmSensitiveChange,

        Boolean twoFactorVerified,

        @NotBlank(message = "changeReason is required.")
        @Size(min = 5, max = 255, message = "changeReason must be between 5 and 255 characters.")
        String changeReason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RiskConfigurationResponse(
        String externalUuid,
        String profileUuid,
        String profileCode,
        String profileName,
        String ownerUuid,
        String ownerUsername,
        TradingMode tradingMode,
        int configVersion,
        boolean active,
        String tradingDayTimezone,
        String dailyCutoffLocalTime,
        BigDecimal riskPerTradePct,
        BigDecimal maxLeverage,
        boolean dynamicLeverageEnabled,
        BigDecimal dailyLossLimitPct,
        BigDecimal emergencyLossLimitPct,
        BigDecimal maxPortfolioDrawdownPct,
        BigDecimal maxMarginUtilizationPct,
        BigDecimal minLiquidationBufferPct,
        BigDecimal correlationThreshold,
        BigDecimal maxCorrelatedExposurePct,
        List<String> policyDiscrepancies,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record UpsertPortfolioRiskLimitRequest(
        @NotBlank(message = "riskConfigurationUuid is required.")
        @ValidUuid
        String riskConfigurationUuid,

        @NotNull(message = "maxConcurrentPositions is required.")
        @Min(1)
        @Max(500)
        Short maxConcurrentPositions,

        @NotNull(message = "maxGrossNotionalPct is required.")
        @DecimalMin(value = "1.0000")
        @DecimalMax(value = "500.0000")
        BigDecimal maxGrossNotionalPct,

        @NotNull(message = "maxNetExposurePct is required.")
        @DecimalMin(value = "1.0000")
        @DecimalMax(value = "500.0000")
        BigDecimal maxNetExposurePct,

        Boolean autoFlattenOnEmergency,

        @NotBlank(message = "changeReason is required.")
        @Size(min = 5, max = 255)
        String changeReason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioRiskLimitResponse(
        String portfolioUuid,
        String riskConfigurationUuid,
        Short maxConcurrentPositions,
        BigDecimal maxGrossNotionalPct,
        BigDecimal maxNetExposurePct,
        boolean autoFlattenOnEmergency,
        Instant updatedAtUtc
    ) {
    }

    public record UpsertStrategyRiskLimitRequest(
        @NotBlank(message = "riskConfigurationUuid is required.")
        @ValidUuid
        String riskConfigurationUuid,

        @NotNull(message = "maxStrategyAllocationPct is required.")
        @DecimalMin(value = "0.5000")
        @DecimalMax(value = "100.0000")
        BigDecimal maxStrategyAllocationPct,

        @NotNull(message = "maxStrategyLeverage is required.")
        @DecimalMin(value = "1.0000")
        @DecimalMax(value = "50.0000")
        BigDecimal maxStrategyLeverage,

        @NotNull(message = "maxOpenTrades is required.")
        @Min(1)
        @Max(200)
        Short maxOpenTrades,

        @NotNull(message = "duplicateCooldownSeconds is required.")
        @Min(0)
        @Max(86400)
        Integer duplicateCooldownSeconds,

        @NotBlank(message = "changeReason is required.")
        @Size(min = 5, max = 255)
        String changeReason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StrategyRiskLimitResponse(
        String strategyVersionUuid,
        String riskConfigurationUuid,
        BigDecimal maxStrategyAllocationPct,
        BigDecimal maxStrategyLeverage,
        Short maxOpenTrades,
        Integer duplicateCooldownSeconds,
        Instant updatedAtUtc
    ) {
    }

    public record UpsertInstrumentRiskLimitRequest(
        @NotBlank(message = "riskConfigurationUuid is required.")
        @ValidUuid
        String riskConfigurationUuid,

        @NotNull(message = "maxInstrumentExposurePct is required.")
        @DecimalMin(value = "0.5000")
        @DecimalMax(value = "100.0000")
        BigDecimal maxInstrumentExposurePct,

        @NotNull(message = "maxInstrumentLeverage is required.")
        @DecimalMin(value = "1.0000")
        @DecimalMax(value = "50.0000")
        BigDecimal maxInstrumentLeverage,

        @NotNull(message = "maxAllowedSlippageBps is required.")
        @DecimalMin(value = "0.000000")
        @DecimalMax(value = "5000.000000")
        BigDecimal maxAllowedSlippageBps,

        @NotBlank(message = "changeReason is required.")
        @Size(min = 5, max = 255)
        String changeReason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record InstrumentRiskLimitResponse(
        String instrumentUuid,
        String instrumentSymbol,
        String riskConfigurationUuid,
        BigDecimal maxInstrumentExposurePct,
        BigDecimal maxInstrumentLeverage,
        BigDecimal maxAllowedSlippageBps,
        Instant updatedAtUtc
    ) {
    }

    public record TriggerEmergencyStopRequest(
        @ValidUuid
        String portfolioUuid,

        @NotNull(message = "scope is required.")
        EmergencyStopScope scope,

        @NotNull(message = "triggerSource is required.")
        EmergencyStopTriggerSource triggerSource,

        @NotBlank(message = "reason is required.")
        @Size(min = 5, max = 500, message = "reason must be between 5 and 500 characters.")
        String reason
    ) {
    }

    /**
     * Request to clear an active emergency stop lock.
     *
     * <p>Note: {@code exposureReconciled} is deprecated and ignored by the server;
     * {@code EmergencyStopService} authoritatively verifies persisted reconciliation and
     * emergency-close completion records server-side before clearing any lock.
     */
    public record ResetEmergencyStopRequest(
        Boolean clearanceConfirmed,
        Boolean exposureReconciled,

        @NotBlank(message = "clearanceNote is required.")
        @Size(min = 10, max = 500, message = "clearanceNote must be at least 10 characters.")
        String clearanceNote
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EmergencyStopResponse(
        String externalUuid,
        String portfolioUuid,
        EmergencyStopScope scope,
        EmergencyStopTriggerSource triggerSource,
        boolean active,
        int cancelledOrdersCount,
        String reason,
        String triggeredByUsername,
        String resetByUsername,
        Instant triggeredAtUtc,
        Instant resetAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RiskViolationResponse(
        String ruleCode,
        String configuredLimit,
        String observedValue,
        String breachDelta,
        String strategyVersionUuid,
        Instant createdAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record RiskEventResponse(
        String externalUuid,
        String portfolioUuid,
        String riskConfigurationUuid,
        RiskEventCategory eventCategory,
        RiskEventSeverity severity,
        String actionTaken,
        String correlationId,
        String detail,
        String acknowledgedByUsername,
        Instant occurredAtUtc,
        Instant resolvedAtUtc,
        List<RiskViolationResponse> violations
    ) {
    }

    public record AcknowledgeRiskEventRequest(
        @NotBlank(message = "note is required.")
        @Size(min = 3, max = 255)
        String note
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioRiskStateSummaryResponse(
        String portfolioUuid,
        AccountScope accountScope,
        String activeRiskConfigurationUuid,
        BigDecimal currentEquity,
        BigDecimal peakEquityReference,
        String peakEquitySource,
        BigDecimal drawdownPct,
        BigDecimal dailyNetPnlIst,
        BigDecimal dailyLossPct,
        BigDecimal currentMarginUtilizationPct,
        BigDecimal activeReservedMargin,
        BigDecimal activeReservedNotional,
        int activeReservationCount,
        boolean dailyBlockActive,
        boolean emergencyLockActive,
        String correlationCapabilityStatus,
        String correlationCapabilityNote,
        List<String> policyDiscrepancies,
        Instant evaluatedAtUtc
    ) {
    }
}
