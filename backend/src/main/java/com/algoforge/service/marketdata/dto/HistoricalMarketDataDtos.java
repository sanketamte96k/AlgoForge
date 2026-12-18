package com.algoforge.service.marketdata.dto;

import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.DataQualityStatus;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.MarketDataGapCause;
import com.algoforge.enums.MarketDataGapStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Request and response DTOs for Phase 16.4.3.4 historical market-data backfill jobs,
 * persistent gap tracking, coverage inspection, and persisted candle queries.
 */
public final class HistoricalMarketDataDtos {

    private HistoricalMarketDataDtos() {
    }

    public record CreateHistoricalIngestionJobRequest(
        @NotBlank @Size(max = 16) @Pattern(regexp = "^[A-Za-z0-9_-]{1,16}$") String symbol,
        @NotBlank @Size(max = 8) String timeframe,
        @NotNull Instant rangeStartUtc,
        @NotNull Instant rangeEndUtc,
        Boolean autoExecute
    ) {
    }

    public record RepairGapRequest(
        Boolean autoExecute
    ) {
    }

    public record HistoricalIngestionJobResponse(
        UUID jobUuid,
        String symbol,
        String exchangeSymbol,
        String exchangeCode,
        String timeframe,
        HistoricalDataJobStatus jobStatus,
        DataQualityStatus dataQualityStatus,
        Instant requestedRangeStartUtc,
        Instant requestedRangeEndUtc,
        Instant lastCheckpointUtc,
        Instant availableRangeStartUtc,
        Instant availableRangeEndUtc,
        long candlesFetched,
        long candlesInserted,
        long duplicateCandlesSkipped,
        long invalidCandlesRejected,
        int gapCount,
        int retryCount,
        String failureReason,
        UUID triggeredByUserUuid,
        String triggeredByUsername,
        Instant createdAtUtc,
        Instant startedAtUtc,
        Instant completedAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record HistoricalJobProgressResponse(
        UUID jobUuid,
        String symbol,
        String timeframe,
        HistoricalDataJobStatus jobStatus,
        Instant requestedRangeStartUtc,
        Instant requestedRangeEndUtc,
        Instant lastCheckpointUtc,
        long expectedClosedCandles,
        long candlesFetched,
        long candlesInserted,
        long duplicateCandlesSkipped,
        long invalidCandlesRejected,
        BigDecimal completionPct,
        long openGapCount,
        int retryCount,
        Instant startedAtUtc,
        Instant completedAtUtc
    ) {
    }

    public record MarketDataGapResponse(
        UUID gapUuid,
        String symbol,
        String exchangeSymbol,
        String exchangeCode,
        String timeframe,
        Instant gapStartUtc,
        Instant gapEndUtc,
        long expectedMissingCandles,
        MarketDataGapStatus gapStatus,
        MarketDataGapCause gapCause,
        Instant detectedAtUtc,
        Instant resolvedAtUtc,
        UUID originJobUuid,
        UUID repairJobUuid,
        String detail
    ) {
    }

    public record HistoricalCoverageSummaryResponse(
        String symbol,
        String exchangeSymbol,
        String exchangeCode,
        String timeframe,
        Instant requestedRangeStartUtc,
        Instant requestedRangeEndUtc,
        Instant ingestedRangeStartUtc,
        Instant ingestedRangeEndUtc,
        Instant availableExchangeRangeStartUtc,
        Instant availableExchangeRangeEndUtc,
        long expectedClosedCandles,
        long totalStoredCandles,
        long cleanCandles,
        long suspectCandles,
        long openGapCount,
        long unrecoverableGapCount,
        long missingCandleEstimate,
        BigDecimal completenessPct,
        boolean completeForRequestedRange,
        List<MarketDataGapResponse> missingGaps
    ) {
    }

    public record HistoricalCandleResponse(
        String symbol,
        String exchangeSymbol,
        String timeframe,
        Instant openTimeUtc,
        Instant closeTimeUtc,
        BigDecimal open,
        BigDecimal high,
        BigDecimal low,
        BigDecimal close,
        BigDecimal volume,
        boolean closed,
        CandleQualityFlag qualityFlag,
        String source,
        boolean archivedInParquet
    ) {
    }
}
