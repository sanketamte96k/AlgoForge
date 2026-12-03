package com.algoforge.service.execution.paper.dto;

import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.TradeSide;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable REST & service DTO contracts for Domain G paper trading and simulated execution. */
public final class PaperTradingDtos {

    private PaperTradingDtos() {
    }

    public record SimulatedMarketObservationInput(
        @NotNull(message = "bidPrice is required.")
        @DecimalMin(value = "0.00000001", message = "bidPrice must be positive.")
        BigDecimal bidPrice,

        @NotNull(message = "askPrice is required.")
        @DecimalMin(value = "0.00000001", message = "askPrice must be positive.")
        BigDecimal askPrice,

        @NotNull(message = "markPrice is required.")
        @DecimalMin(value = "0.00000001", message = "markPrice must be positive.")
        BigDecimal markPrice,

        @DecimalMin(value = "0.000000000001", message = "availableLiquidityQty must be positive.")
        BigDecimal availableLiquidityQty,

        @NotNull(message = "observedAtUtc is required.")
        Instant observedAtUtc
    ) {
    }

    public record SimulationCostAssumptionsInput(
        @NotNull(message = "configuredFeeRateBps is required.")
        @DecimalMin(value = "0.000000", message = "configuredFeeRateBps must be >= 0.")
        @DecimalMax(value = "5000.000000", message = "configuredFeeRateBps must be <= 5000.")
        BigDecimal configuredFeeRateBps,

        @NotNull(message = "configuredSlippageBps is required.")
        @DecimalMin(value = "0.000000", message = "configuredSlippageBps must be >= 0.")
        @DecimalMax(value = "5000.000000", message = "configuredSlippageBps must be <= 5000.")
        BigDecimal configuredSlippageBps,

        @NotNull(message = "feeRole is required.")
        FeeRole feeRole
    ) {
    }

    public record StartPaperTradingSessionRequest(
        @NotBlank(message = "portfolioUuid is required.")
        @ValidUuid
        String portfolioUuid,

        @NotBlank(message = "strategyVersionUuid is required.")
        @ValidUuid
        String strategyVersionUuid,

        @NotBlank(message = "riskConfigurationUuid is required.")
        @ValidUuid
        String riskConfigurationUuid,

        @NotNull(message = "leverage is required.")
        @DecimalMin(value = "1.0000", message = "leverage must be >= 1.0000.")
        @DecimalMax(value = "50.0000", message = "leverage must be <= 50.0000.")
        BigDecimal leverage,

        @NotNull(message = "riskPerTradePct is required.")
        @DecimalMin(value = "0.0100", message = "riskPerTradePct must be >= 0.0100.")
        @DecimalMax(value = "5.0000", message = "riskPerTradePct must be <= 5.0000.")
        BigDecimal riskPerTradePct
    ) {
    }

    public record SessionLifecycleActionRequest(
        @NotBlank(message = "reason is required.")
        @Size(min = 3, max = 255, message = "reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperTradingSessionResponse(
        String externalUuid,
        String portfolioUuid,
        String strategyVersionUuid,
        String riskConfigurationUuid,
        PaperSessionStatus sessionStatus,
        BigDecimal leverage,
        BigDecimal riskPerTradePct,
        Instant startedAtUtc,
        Instant stoppedAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record SubmitPaperEntryRequest(
        @NotBlank(message = "sessionUuid is required.")
        @ValidUuid
        String sessionUuid,

        @NotBlank(message = "instrumentUuid is required.")
        @ValidUuid
        String instrumentUuid,

        @ValidUuid
        String contractSpecUuid,

        @NotNull(message = "direction is required.")
        TradeSide direction,

        @NotNull(message = "orderType is required.")
        OrderType orderType,

        @NotNull(message = "quantity is required.")
        @DecimalMin(value = "0.000000000001", message = "quantity must be positive.")
        BigDecimal quantity,

        @NotNull(message = "requestedPrice is required.")
        @DecimalMin(value = "0.00000001", message = "requestedPrice must be positive.")
        BigDecimal requestedPrice,

        @NotNull(message = "stopLossPrice is required.")
        @DecimalMin(value = "0.00000001", message = "stopLossPrice must be positive.")
        BigDecimal stopLossPrice,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        @NotNull(message = "marketObservation is required.")
        @Valid
        SimulatedMarketObservationInput marketObservation,

        @NotNull(message = "costAssumptions is required.")
        @Valid
        SimulationCostAssumptionsInput costAssumptions,

        String profileCode
    ) {
    }

    public record SubmitPaperExitRequest(
        @NotBlank(message = "positionUuid is required.")
        @ValidUuid
        String positionUuid,

        @NotNull(message = "orderType is required.")
        OrderType orderType,

        @NotNull(message = "quantity is required.")
        @DecimalMin(value = "0.000000000001", message = "quantity must be positive.")
        BigDecimal quantity,

        @NotNull(message = "requestedPrice is required.")
        @DecimalMin(value = "0.00000001", message = "requestedPrice must be positive.")
        BigDecimal requestedPrice,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        @NotNull(message = "marketObservation is required.")
        @Valid
        SimulatedMarketObservationInput marketObservation
    ) {
    }

    public record SimulatePaperOrderRequest(
        @NotBlank(message = "fillIdempotencyKey is required.")
        @Size(min = 3, max = 128, message = "fillIdempotencyKey must be between 3 and 128 characters.")
        String fillIdempotencyKey,

        @DecimalMin(value = "0.000000000001", message = "maxFillQty must be positive.")
        BigDecimal maxFillQty,

        @NotNull(message = "marketObservation is required.")
        @Valid
        SimulatedMarketObservationInput marketObservation,

        @NotNull(message = "costAssumptions is required.")
        @Valid
        SimulationCostAssumptionsInput costAssumptions
    ) {
    }

    public record CancelPaperOrderRequest(
        @NotBlank(message = "reason is required.")
        @Size(min = 3, max = 255)
        String reason
    ) {
    }

    public record MarkPaperOrderAmbiguousRequest(
        @NotBlank(message = "reason is required.")
        @Size(min = 5, max = 255)
        String reason
    ) {
    }

    public record RecoverPaperOrderRequest(
        @NotBlank(message = "recoveryNote is required.")
        @Size(min = 5, max = 255)
        String recoveryNote
    ) {
    }

    public record ApplyPaperFundingRequest(
        @NotBlank(message = "positionUuid is required.")
        @ValidUuid
        String positionUuid,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128)
        String idempotencyKey,

        @NotNull(message = "fundingRate is required.")
        BigDecimal fundingRate,

        @NotNull(message = "signedFundingAmount is required.")
        BigDecimal signedFundingAmount,

        @NotNull(message = "settledAtUtc is required.")
        Instant settledAtUtc
    ) {
    }

    public record CaptureMarkToMarketRequest(
        @NotBlank(message = "positionUuid is required.")
        @ValidUuid
        String positionUuid,

        @NotNull(message = "marketObservation is required.")
        @Valid
        SimulatedMarketObservationInput marketObservation
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOrderResponse(
        String externalUuid,
        String sessionUuid,
        String portfolioUuid,
        String positionUuid,
        String instrumentUuid,
        String instrumentSymbol,
        String clientOrderId,
        String idempotencyKey,
        String correlationId,
        TradeSide direction,
        OrderIntent intent,
        OrderType orderType,
        OrderStatus status,
        boolean ambiguousRecoveryPending,
        BigDecimal quantity,
        BigDecimal filledQuantity,
        BigDecimal remainingQuantity,
        BigDecimal requestedPrice,
        BigDecimal simulatedAvgFillPrice,
        String rejectionReason,
        String simulationLabel,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOrderFillResponse(
        String externalUuid,
        String paperOrderUuid,
        String positionUuid,
        Short fillSequence,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal simulatedSlippageBps,
        OrderStatus resultingOrderStatus,
        BigDecimal orderRemainingQuantity,
        String simulationLabel,
        Instant filledAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperPositionResponse(
        String externalUuid,
        String sessionUuid,
        String portfolioUuid,
        String strategyVersionUuid,
        String instrumentUuid,
        String instrumentSymbol,
        TradeSide direction,
        PositionStatus status,
        String settlementCurrency,
        BigDecimal quantity,
        BigDecimal entryPrice,
        BigDecimal markPrice,
        BigDecimal exitPrice,
        BigDecimal leverage,
        BigDecimal realizedGrossPnl,
        BigDecimal unrealizedGrossPnl,
        BigDecimal postedFees,
        BigDecimal postedFundingSigned,
        BigDecimal analyticalSlippageVsReq,
        BigDecimal netPnlCumulative,
        Instant openedAtUtc,
        Instant closedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperReconciliationReportResponse(
        String portfolioUuid,
        String currency,
        boolean balanced,
        long checkedOrdersCount,
        long checkedPositionsCount,
        long checkedPaperTxCount,
        int ambiguousOrdersCount,
        List<String> discrepancyNotes,
        Instant reconciledAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperTradingMetricsResponse(
        String portfolioUuid,
        String currency,
        long totalSessions,
        long runningSessions,
        long totalOrders,
        long filledOrders,
        long cancelledOrRejectedOrders,
        long openPositionsCount,
        long closedPositionsCount,
        BigDecimal cumulativeRealizedGrossPnl,
        BigDecimal cumulativeUnrealizedGrossPnl,
        BigDecimal cumulativeSimulatedFees,
        BigDecimal cumulativeFundingSigned,
        BigDecimal cumulativeNetPnl,
        BigDecimal istDailyNetPnl,
        String simulationLabel,
        Instant computedAtUtc
    ) {
    }
}
