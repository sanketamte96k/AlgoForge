package com.algoforge.service.execution.paper.dto;

import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OperationalDispatchStatus;
import com.algoforge.enums.OperationalNotificationChannel;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PaperReportType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingMetricsResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Immutable DTO contracts for Phase 16.4.3.9 Controlled Forward Paper-Trading Operations,
 * Market Data Health, Execution Quality, Risk Monitoring, Reconciliation, Evidence, and Alerts.
 */
public final class PaperOperationsDtos {

    private PaperOperationsDtos() {
    }

    public record RecordMarketObservationRequest(
        @NotBlank(message = "instrumentSymbol is required.")
        @Size(max = 32)
        String instrumentSymbol,

        @NotNull(message = "bidPrice is required.")
        @DecimalMin(value = "0.00000001", message = "bidPrice must be positive.")
        BigDecimal bidPrice,

        @NotNull(message = "askPrice is required.")
        @DecimalMin(value = "0.00000001", message = "askPrice must be positive.")
        BigDecimal askPrice,

        @NotNull(message = "markPrice is required.")
        @DecimalMin(value = "0.00000001", message = "markPrice must be positive.")
        BigDecimal markPrice,

        @NotNull(message = "exchangeTimestampUtc is required.")
        Instant exchangeTimestampUtc,

        Instant ingestedAtUtc,

        Boolean simulateOutage,

        @Size(max = 255)
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record InstrumentFeedHealthItem(
        String instrumentSymbol,
        PaperFeedHealthStatus healthStatus,
        Instant lastExchangeEventUtc,
        Instant lastIngestedUtc,
        Long lastObservationDelayMs,
        BigDecimal latestBid,
        BigDecimal latestAsk,
        BigDecimal latestMark,
        int missingCount,
        int duplicateCount,
        int invalidCount,
        int outOfOrderCount,
        int outageCount,
        Instant lastOutageUtc,
        Instant lastRecoveredUtc,
        String lastErrorDetail,
        boolean stale,
        boolean entryPermitted
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record MarketDataHealthSummaryResponse(
        boolean overallHealthyForEntries,
        long staleThresholdSeconds,
        String safetyBanner,
        Instant checkedAtUtc,
        List<InstrumentFeedHealthItem> instruments
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExecutionQualityMetricsResponse(
        String portfolioUuid,
        String currency,
        long totalOrders,
        long filledOrders,
        long partiallyFilledOrders,
        long rejectedOrders,
        long cancelledOrders,
        long openOrdersCount,
        Long avgSignalToOrderLatencyMs,
        Long avgOrderToFillLatencyMs,
        Long maxOrderToFillLatencyMs,
        BigDecimal avgSimulatedSlippageBps,
        BigDecimal maxSimulatedSlippageBps,
        BigDecimal totalSlippageCostSettlement,
        BigDecimal partialFillRatioPct,
        BigDecimal rejectionRatePct,
        BigDecimal cancellationRatePct,
        BigDecimal unfilledOpenNotionalExposure,
        String simulationLabel,
        String simulationDisclaimer,
        Instant computedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperStrategyRiskSummaryItem(
        String strategyUuid,
        String strategyName,
        String strategyVersionUuid,
        String versionSemver,
        PaperSessionStatus sessionStatus,
        int openPositionsCount,
        BigDecimal grossExposureSettlement,
        BigDecimal realizedNetPnlSettlement,
        BigDecimal unrealizedGrossPnlSettlement,
        BigDecimal netPnlSettlement
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperPortfolioRiskSummaryResponse(
        String portfolioUuid,
        String currency,
        BigDecimal currentEquity,
        BigDecimal peakEquityReference,
        BigDecimal currentDrawdownPct,
        BigDecimal maxHistoricalDrawdownPct,
        BigDecimal istDailyNetPnl,
        BigDecimal dailyLossPct,
        BigDecimal dailyLossLimitPct,
        BigDecimal emergencyLossLimitPct,
        BigDecimal maxPortfolioDrawdownPct,
        BigDecimal marginUtilizationPct,
        BigDecimal maxMarginUtilizationPct,
        boolean dailyLossLimitReached,
        boolean emergencyLossThresholdReached,
        boolean activeEmergencyStopPresent,
        Map<String, BigDecimal> exposureByInstrument,
        List<PaperStrategyRiskSummaryItem> strategyBreakdown,
        Instant evaluatedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOperationalReconciliationRunResponse(
        String runUuid,
        String portfolioUuid,
        LocalDate reconciliationDateIst,
        String currency,
        PaperReconciliationStatus status,
        boolean entryBlocked,
        int ordersChecked,
        int fillsChecked,
        int positionsChecked,
        int snapshotsChecked,
        int ambiguousOrdersCount,
        int discrepancyCount,
        List<String> discrepancies,
        String correlationId,
        Instant reconciledAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperDailyPnlRecordResponse(
        LocalDate pnlDateIst,
        String settlementCurrency,
        BigDecimal realizedGrossPnl,
        BigDecimal unrealizedGrossDelta,
        BigDecimal postedTradingFees,
        BigDecimal postedFundingSigned,
        BigDecimal netPnl,
        int tradesCount,
        int winningTrades,
        Instant updatedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOperationEvidenceResponse(
        String externalUuid,
        String correlationId,
        String portfolioUuid,
        String sessionUuid,
        String strategyVersionUuid,
        String evidenceCategory,
        String sourceRef,
        Instant eventTimeUtc,
        String payloadJson,
        String payloadSha256,
        String supersedesEvidenceUuid,
        Instant createdAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOperationReportResponse(
        String externalUuid,
        PaperReportType reportType,
        String portfolioUuid,
        String sessionUuid,
        LocalDate reportDateIst,
        String correlationId,
        String summaryJson,
        String reportSha256,
        Instant generatedAtUtc
    ) {
    }

    public record GeneratePaperReportRequest(
        @NotBlank(message = "portfolioUuid is required.")
        @ValidUuid
        String portfolioUuid,

        @NotNull(message = "reportType is required.")
        PaperReportType reportType,

        @ValidUuid
        String sessionUuid,

        LocalDate reportDateIst
    ) {
    }

    public record TriggerPaperEmergencyCloseRequest(
        @NotBlank(message = "portfolioUuid is required.")
        @ValidUuid
        String portfolioUuid,

        @NotBlank(message = "reason is required.")
        @Size(min = 5, max = 500)
        String reason,

        BigDecimal fallbackMarkPriceBtc,
        BigDecimal fallbackMarkPriceEth,
        BigDecimal fallbackMarkPricePaxg
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperEmergencyCloseResponse(
        String portfolioUuid,
        String emergencyStopUuid,
        int cancelledPendingOrdersCount,
        int closedPaperPositionsCount,
        int haltedSessionsCount,
        boolean liveExecutionDisabled,
        String summary,
        Instant executedAtUtc,
        boolean completed,
        String executionStatus,
        String executionUuid,
        int releasedReservationsCount,
        int failedOperationsCount,
        int unresolvedOrdersCount,
        int unresolvedPositionsCount
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOperationalAlertDispatchResponse(
        String externalUuid,
        String notificationUuid,
        OperationalNotificationChannel channel,
        OperationalAlertSeverity severity,
        OperationalDispatchStatus dispatchStatus,
        String correlationId,
        String detail,
        Instant dispatchedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperOperationsOverviewResponse(
        String portfolioUuid,
        String currency,
        boolean liveExecutionDisabled,
        MarketDataHealthSummaryResponse marketDataHealth,
        PaperTradingMetricsResponse metrics,
        ExecutionQualityMetricsResponse executionQuality,
        PaperPortfolioRiskSummaryResponse riskSummary,
        PaperOperationalReconciliationRunResponse latestReconciliation,
        List<PaperTradingSessionResponse> activeSessions,
        List<PaperDailyPnlRecordResponse> dailyPnlHistory,
        List<PaperOperationEvidenceResponse> recentEvidence,
        List<PaperOperationReportResponse> recentReports,
        List<PaperOperationalAlertDispatchResponse> recentAlerts,
        Instant assembledAtUtc
    ) {
    }
}
