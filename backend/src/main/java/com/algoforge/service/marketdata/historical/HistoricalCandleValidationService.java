package com.algoforge.service.marketdata.historical;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog.ApprovedInstrumentSpec;
import com.algoforge.service.marketdata.delta.DeltaIndiaApiDtos.DeltaCandleBar;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Locale;
import java.util.Objects;
import org.springframework.stereotype.Service;

/**
 * Pure domain validation and alignment service for Delta Exchange India historical candle
 * backfill jobs. Enforces approved instrument/timeframe allow-lists, exact UTC boundary alignment,
 * strict {@link BigDecimal} OHLCV invariants, closed-candle bounds, and duplicate vs conflicting
 * candle comparisons.
 */
@Service
public class HistoricalCandleValidationService {

    public record NormalizedTimeRange(
        Instant rangeStartUtc,
        Instant rangeEndUtc
    ) {
    }

    public record CandleBarValidationResult(
        boolean valid,
        boolean closed,
        String rejectionReason
    ) {
        public static CandleBarValidationResult accepted(boolean closed) {
            return new CandleBarValidationResult(true, closed, null);
        }

        public static CandleBarValidationResult rejected(String reason) {
            return new CandleBarValidationResult(false, false, reason);
        }
    }

    public ApprovedInstrumentSpec requireApprovedInstrument(String rawSymbol) {
        return MarketDataInstrumentCatalog.requireApprovedSymbol(rawSymbol);
    }

    public StrategyTimeframe requireSupportedTimeframe(String rawTimeframe) {
        if (rawTimeframe == null || rawTimeframe.isBlank()) {
            throw new BusinessRuleViolationException(
                "INVALID_TIMEFRAME",
                "Timeframe is required and must be one of 1m, 5m, 15m, 30m, 1h, 4h, 1d."
            );
        }
        try {
            return StrategyTimeframe.fromCode(rawTimeframe.trim().toLowerCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException(
                "INVALID_TIMEFRAME",
                "Unsupported timeframe '" + rawTimeframe + "'. Supported: 1m, 5m, 15m, 30m, 1h, 4h, 1d."
            );
        }
    }

    /**
     * Validates requested time range, truncates sub-second precision, aligns start/end cleanly to
     * UTC timeframe boundaries, and enforces bounded maximum range duration.
     */
    public NormalizedTimeRange validateAndNormalizeRange(
        Instant rawStartUtc,
        Instant rawEndUtc,
        StrategyTimeframe timeframe,
        int maxRangeDays
    ) {
        Objects.requireNonNull(timeframe, "timeframe must not be null");
        if (rawStartUtc == null || rawEndUtc == null) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "rangeStartUtc and rangeEndUtc are required."
            );
        }
        Instant truncatedStart = rawStartUtc.truncatedTo(ChronoUnit.SECONDS);
        Instant truncatedEnd = rawEndUtc.truncatedTo(ChronoUnit.SECONDS);
        if (!truncatedStart.isBefore(truncatedEnd)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "rangeStartUtc must be strictly before rangeEndUtc."
            );
        }
        int effectiveMaxDays = Math.max(1, maxRangeDays);
        if (Duration.between(truncatedStart, truncatedEnd).toSeconds() > (long) effectiveMaxDays * 86_400L) {
            throw new BusinessRuleViolationException(
                "HISTORICAL_RANGE_TOO_LARGE",
                "Requested historical range exceeds maximum allowed " + effectiveMaxDays + " days."
            );
        }

        Instant alignedStart = alignFloorUtc(truncatedStart, timeframe);
        Instant alignedEnd = alignCeilUtc(truncatedEnd, timeframe);
        if (!alignedStart.isBefore(alignedEnd)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIME_RANGE",
                "Normalized candle range must contain at least one timeframe interval."
            );
        }
        return new NormalizedTimeRange(alignedStart, alignedEnd);
    }

    public Instant alignFloorUtc(Instant instant, StrategyTimeframe timeframe) {
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        long epochSeconds = instant.truncatedTo(ChronoUnit.SECONDS).getEpochSecond();
        long floored = Math.floorDiv(epochSeconds, stepSeconds) * stepSeconds;
        return Instant.ofEpochSecond(floored);
    }

    public Instant alignCeilUtc(Instant instant, StrategyTimeframe timeframe) {
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        long epochSeconds = instant.truncatedTo(ChronoUnit.SECONDS).getEpochSecond();
        long remainder = Math.floorMod(epochSeconds, stepSeconds);
        long ceiled = remainder == 0L ? epochSeconds : epochSeconds + (stepSeconds - remainder);
        return Instant.ofEpochSecond(ceiled);
    }

    public boolean isAlignedOpenTime(Instant openTimeUtc, StrategyTimeframe timeframe) {
        if (openTimeUtc == null || timeframe == null) {
            return false;
        }
        if (openTimeUtc.getNano() != 0) {
            return false;
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        return Math.floorMod(openTimeUtc.getEpochSecond(), stepSeconds) == 0L;
    }

    /**
     * Returns the upper exclusive boundary up to which closed historical candles can exist at
     * {@code nowUtc} within {@code requestedEndUtc}.
     */
    public Instant effectiveClosedEndUtc(Instant requestedEndUtc, StrategyTimeframe timeframe, Instant nowUtc) {
        Instant currentBarOpenUtc = alignFloorUtc(nowUtc, timeframe);
        return requestedEndUtc.isBefore(currentBarOpenUtc) ? requestedEndUtc : currentBarOpenUtc;
    }

    public long countExpectedClosedCandles(
        Instant rangeStartUtc,
        Instant rangeEndUtc,
        StrategyTimeframe timeframe,
        Instant nowUtc
    ) {
        Instant alignedStart = alignFloorUtc(rangeStartUtc, timeframe);
        Instant effectiveEnd = effectiveClosedEndUtc(alignCeilUtc(rangeEndUtc, timeframe), timeframe, nowUtc);
        if (!alignedStart.isBefore(effectiveEnd)) {
            return 0L;
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(timeframe);
        return Duration.between(alignedStart, effectiveEnd).getSeconds() / stepSeconds;
    }

    public CandleBarValidationResult validateBarForPersistence(
        DeltaCandleBar bar,
        ApprovedInstrumentSpec expectedSpec,
        StrategyTimeframe expectedTimeframe,
        Instant windowStartUtc,
        Instant windowEndUtc,
        Instant nowUtc
    ) {
        if (bar == null) {
            return CandleBarValidationResult.rejected("Candle bar is null.");
        }
        if (!expectedSpec.canonicalSymbol().equals(bar.canonicalSymbol())) {
            return CandleBarValidationResult.rejected(
                "Symbol mismatch: expected " + expectedSpec.canonicalSymbol() + " got " + bar.canonicalSymbol()
            );
        }
        if (expectedTimeframe != bar.timeframe()) {
            return CandleBarValidationResult.rejected(
                "Timeframe mismatch: expected " + expectedTimeframe.getCode() + " got " + bar.timeframe()
            );
        }
        if (!isAlignedOpenTime(bar.openTimeUtc(), expectedTimeframe)) {
            return CandleBarValidationResult.rejected(
                "Unaligned openTimeUtc " + bar.openTimeUtc() + " for timeframe " + expectedTimeframe.getCode()
            );
        }
        long stepSeconds = MarketDataInstrumentCatalog.durationSeconds(expectedTimeframe);
        Instant expectedCloseTimeUtc = bar.openTimeUtc().plusSeconds(stepSeconds);
        if (!expectedCloseTimeUtc.equals(bar.closeTimeUtc())) {
            return CandleBarValidationResult.rejected(
                "Invalid closeTimeUtc " + bar.closeTimeUtc() + " for openTimeUtc " + bar.openTimeUtc()
            );
        }
        if (bar.openTimeUtc().isBefore(windowStartUtc) || !bar.openTimeUtc().isBefore(windowEndUtc)) {
            return CandleBarValidationResult.rejected(
                "Candle openTimeUtc " + bar.openTimeUtc() + " outside window [" + windowStartUtc + ", " + windowEndUtc + ")"
            );
        }
        if (!isPositive(bar.open()) || !isPositive(bar.high()) || !isPositive(bar.low()) || !isPositive(bar.close())) {
            return CandleBarValidationResult.rejected("OHLC values must be strictly positive.");
        }
        if (bar.volume() == null || bar.volume().compareTo(BigDecimal.ZERO) < 0) {
            return CandleBarValidationResult.rejected("Volume must be non-negative.");
        }
        if (bar.high().compareTo(bar.low()) < 0
            || bar.high().compareTo(bar.open()) < 0
            || bar.high().compareTo(bar.close()) < 0
            || bar.low().compareTo(bar.open()) > 0
            || bar.low().compareTo(bar.close()) > 0) {
            return CandleBarValidationResult.rejected("OHLC high/low envelope invariant violated.");
        }
        boolean closed = !bar.closeTimeUtc().isAfter(nowUtc);
        if (!closed) {
            return CandleBarValidationResult.rejected(
                "Open in-progress candle at " + bar.openTimeUtc() + " excluded from historical closed dataset."
            );
        }
        return CandleBarValidationResult.accepted(true);
    }

    public boolean hasConflictingOhlcv(HistoricalCandleEntity existing, DeltaCandleBar incoming) {
        if (existing == null || incoming == null) {
            return false;
        }
        return existing.getOpenPrice().compareTo(incoming.open()) != 0
            || existing.getHighPrice().compareTo(incoming.high()) != 0
            || existing.getLowPrice().compareTo(incoming.low()) != 0
            || existing.getClosePrice().compareTo(incoming.close()) != 0
            || existing.getVolume().compareTo(incoming.volume()) != 0;
    }

    private static boolean isPositive(BigDecimal value) {
        return value != null && value.compareTo(BigDecimal.ZERO) > 0;
    }
}
