package com.algoforge.service.portfolio.dto;

import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.DailyPnlDayStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import com.algoforge.enums.TradeSide;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** Immutable REST and service DTO contracts for Domain H portfolio & accounting services. */
public final class PortfolioDtos {

    private PortfolioDtos() {
    }

    public record CreatePortfolioRequest(
        @NotNull(message = "accountScope is required.")
        AccountScope accountScope,

        @NotBlank(message = "portfolioName is required.")
        @Size(min = 2, max = 80, message = "portfolioName must be between 2 and 80 characters.")
        String portfolioName,

        @NotBlank(message = "reportingCurrency is required.")
        @Size(min = 2, max = 16, message = "reportingCurrency must be between 2 and 16 characters.")
        @Pattern(regexp = "^[A-Za-z0-9]{2,16}$", message = "reportingCurrency must be alphanumeric.")
        String reportingCurrency,

        @ValidUuid
        String exchangeAccountUuid
    ) {
    }

    public record UpdatePortfolioMetadataRequest(
        @NotBlank(message = "portfolioName is required.")
        @Size(min = 2, max = 80, message = "portfolioName must be between 2 and 80 characters.")
        String portfolioName
    ) {
    }

    public record PortfolioLifecycleRequest(
        @NotBlank(message = "Reason is required.")
        @Size(min = 3, max = 255, message = "Reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioResponse(
        String externalUuid,
        String ownerUuid,
        String ownerUsername,
        AccountScope accountScope,
        String exchangeAccountUuid,
        String portfolioName,
        String reportingCurrency,
        boolean active,
        boolean deletionAllowed,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioBalanceSummaryResponse(
        String portfolioUuid,
        AccountScope accountScope,
        String currency,
        BigDecimal cashBalance,
        BigDecimal lockedMargin,
        BigDecimal availableBalance,
        BigDecimal marginUtilizationPct,
        BigDecimal realizedNetPnlCumulative,
        BigDecimal unrealizedGrossPnlCurrent,
        BigDecimal totalEquityCurrency,
        BigDecimal ledgerDerivedCashBalance,
        BigDecimal ledgerDerivedLockedMargin,
        BigDecimal ledgerDerivedAvailableBalance,
        BigDecimal ledgerDerivedRealizedNetPnl,
        String lastReconciledTxUuid,
        boolean reconciledWithLedger,
        String marginAccuracyNote,
        Instant updatedAtUtc
    ) {
    }

    public record PostPortfolioTransactionRequest(
        @NotNull(message = "expectedScope is required.")
        AccountScope expectedScope,

        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        @NotNull(message = "entryType is required.")
        PortfolioTransactionEntryType entryType,

        @NotBlank(message = "settlementCurrency is required.")
        @Size(min = 2, max = 16, message = "settlementCurrency must be between 2 and 16 characters.")
        @Pattern(regexp = "^[A-Za-z0-9]{2,16}$", message = "settlementCurrency must be alphanumeric.")
        String settlementCurrency,

        @NotNull(message = "signedAmountSettlement is required.")
        BigDecimal signedAmountSettlement,

        BigDecimal marginDeltaSettlement,

        BigDecimal fxRateToReporting,

        @Size(max = 48, message = "referenceEntityType must not exceed 48 characters.")
        String referenceEntityType,

        Long referenceEntityId,

        Instant occurredAtUtc
    ) {
    }

    public record ReversePortfolioTransactionRequest(
        @NotBlank(message = "idempotencyKey is required.")
        @Size(min = 3, max = 128, message = "idempotencyKey must be between 3 and 128 characters.")
        String idempotencyKey,

        @NotBlank(message = "Reversal reason is required.")
        @Size(min = 3, max = 255, message = "Reversal reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioTransactionResponse(
        String externalUuid,
        String portfolioUuid,
        AccountScope accountScope,
        String reversalOfTxUuid,
        String idempotencyKey,
        String correlationId,
        PortfolioTransactionEntryType entryType,
        ReversiblePortfolioEntryType reversedEntryType,
        boolean countsTowardTradingPnl,
        String settlementCurrency,
        BigDecimal signedAmountSettlement,
        BigDecimal marginDeltaSettlement,
        BigDecimal cashBalanceAfter,
        BigDecimal lockedMarginAfter,
        BigDecimal availableBalanceAfter,
        String reportingCurrency,
        BigDecimal fxRateToReporting,
        BigDecimal amountReportingEquiv,
        String referenceEntityType,
        Long referenceEntityId,
        Instant occurredAtUtc
    ) {
    }

    public record UpsertAllocationRequest(
        @NotBlank(message = "instrumentUuid is required.")
        @ValidUuid
        String instrumentUuid,

        @NotNull(message = "targetWeightPct is required.")
        @DecimalMin(value = "0.0000", message = "targetWeightPct must be >= 0.")
        @DecimalMax(value = "100.0000", message = "targetWeightPct must be <= 100.")
        BigDecimal targetWeightPct,

        @NotNull(message = "allocatedCapitalReporting is required.")
        @DecimalMin(value = "0.00000000", message = "allocatedCapitalReporting must be >= 0.")
        BigDecimal allocatedCapitalReporting,

        @DecimalMin(value = "0.0000", message = "actualWeightPct must be >= 0.")
        @DecimalMax(value = "100.0000", message = "actualWeightPct must be <= 100.")
        BigDecimal actualWeightPct
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record AssetAllocationResponse(
        String portfolioUuid,
        String instrumentUuid,
        String instrumentSymbol,
        String reportingCurrency,
        BigDecimal targetWeightPct,
        BigDecimal allocatedCapitalReporting,
        BigDecimal actualWeightPct,
        Instant computedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioExposureSummaryResponse(
        String portfolioUuid,
        AccountScope accountScope,
        String positionSource,
        long openPositionCount,
        BigDecimal totalGrossNotionalExposure,
        BigDecimal totalNetSignedExposure,
        BigDecimal totalRealizedGrossPnl,
        BigDecimal totalUnrealizedGrossPnl,
        BigDecimal totalPostedFees,
        BigDecimal totalPostedFundingSigned,
        String marginAccuracyNote
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PortfolioPositionSummaryResponse(
        String externalUuid,
        AccountScope accountScope,
        String instrumentUuid,
        String instrumentSymbol,
        TradeSide direction,
        String status,
        String settlementCurrency,
        BigDecimal quantity,
        BigDecimal entryPrice,
        BigDecimal markPrice,
        BigDecimal leverage,
        BigDecimal grossNotionalExposure,
        BigDecimal realizedGrossPnl,
        BigDecimal unrealizedGrossPnl,
        BigDecimal postedFees,
        BigDecimal postedFundingSigned,
        BigDecimal netPnlCumulative,
        Instant openedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record DailyPnlResponse(
        String portfolioUuid,
        AccountScope accountScope,
        LocalDate pnlDateIst,
        String tradingDayTimezone,
        Instant windowStartUtc,
        Instant windowEndExclusiveUtc,
        String settlementCurrency,
        BigDecimal openingCashBalance,
        BigDecimal closingCashBalance,
        BigDecimal realizedGrossPnl,
        BigDecimal unrealizedGrossSod,
        BigDecimal unrealizedGrossEod,
        BigDecimal unrealizedGrossDelta,
        BigDecimal postedTradingFees,
        BigDecimal postedFundingSigned,
        BigDecimal dailyNetPnl,
        BigDecimal netCapitalFlowsExcluded,
        DailyPnlDayStatus dayStatus
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ReconciliationReportResponse(
        String portfolioUuid,
        AccountScope accountScope,
        String currency,
        boolean balanced,
        boolean cursorSynced,
        BigDecimal cachedCashBalance,
        BigDecimal ledgerCashBalance,
        BigDecimal cashDiscrepancy,
        BigDecimal cachedLockedMargin,
        BigDecimal ledgerLockedMargin,
        BigDecimal marginDiscrepancy,
        BigDecimal cachedAvailableBalance,
        BigDecimal ledgerAvailableBalance,
        BigDecimal availableDiscrepancy,
        BigDecimal cachedRealizedNetPnl,
        BigDecimal ledgerRealizedNetPnl,
        BigDecimal realizedPnlDiscrepancy,
        BigDecimal cachedTotalEquity,
        BigDecimal ledgerTotalEquity,
        BigDecimal equityDiscrepancy,
        String cachedLastReconciledTxUuid,
        String ledgerLatestTxUuid,
        long scannedTransactionCount,
        List<String> discrepancyNotes,
        Instant reconciledAtUtc
    ) {
    }
}
