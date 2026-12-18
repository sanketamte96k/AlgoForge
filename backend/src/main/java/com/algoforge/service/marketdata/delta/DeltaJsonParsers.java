package com.algoforge.service.marketdata.delta;

import com.algoforge.common.exception.MarketDataUnavailableException;
import java.math.BigDecimal;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/**
 * Strict parsing and UTC timestamp normalization utilities for Delta Exchange India JSON payloads.
 * Handles mixed numeric and numeric-string decimal fields without IEEE-754 floating point loss,
 * and rejects out-of-unit epoch timestamps cleanly.
 */
public final class DeltaJsonParsers {

    // Plausible UTC range: 2017-07-14T02:40:00Z .. 2100-01-01T00:00:00Z
    static final long MIN_EPOCH_SECONDS = 1_500_000_000L;
    static final long MAX_EPOCH_SECONDS = 4_102_444_800L;
    static final long MIN_EPOCH_MICROS = MIN_EPOCH_SECONDS * 1_000_000L;
    static final long MAX_EPOCH_MICROS = MAX_EPOCH_SECONDS * 1_000_000L;

    private DeltaJsonParsers() {
    }

    public static BigDecimal parseRequiredDecimal(JsonNode parent, String fieldName) {
        BigDecimal value = parseOptionalDecimal(parent, fieldName);
        if (value == null) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing required numeric field '" + fieldName + "' in Delta Exchange response."
            );
        }
        return value;
    }

    public static BigDecimal parseRequiredPositiveDecimal(JsonNode parent, String fieldName) {
        BigDecimal value = parseRequiredDecimal(parent, fieldName);
        if (value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Field '" + fieldName + "' must be positive in Delta Exchange response."
            );
        }
        return value;
    }

    public static BigDecimal parseOptionalPositiveDecimal(JsonNode parent, String fieldName) {
        BigDecimal value = parseOptionalDecimal(parent, fieldName);
        if (value != null && value.compareTo(BigDecimal.ZERO) <= 0) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Field '" + fieldName + "' must be positive when present in Delta Exchange response."
            );
        }
        return value;
    }

    public static BigDecimal parseOptionalNonNegativeDecimal(JsonNode parent, String fieldName) {
        BigDecimal value = parseOptionalDecimal(parent, fieldName);
        if (value != null && value.compareTo(BigDecimal.ZERO) < 0) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Field '" + fieldName + "' must be non-negative in Delta Exchange response."
            );
        }
        return value;
    }

    public static BigDecimal parseOptionalDecimal(JsonNode parent, String fieldName) {
        if (parent == null || parent.isMissingNode() || parent.isNull()) {
            return null;
        }
        JsonNode node = parent.get(fieldName);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isBoolean() || node.isObject() || node.isArray()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Invalid non-scalar numeric value for field '" + fieldName + "'."
            );
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String raw = node.asString();
        if (raw == null || raw.isBlank()) {
            return null;
        }
        String trimmed = raw.trim();
        try {
            return new BigDecimal(trimmed);
        } catch (NumberFormatException ex) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Malformed decimal value for field '" + fieldName + "'."
            );
        }
    }

    public static String parseRequiredText(JsonNode parent, String fieldName) {
        String text = parseOptionalText(parent, fieldName);
        if (text == null) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing required text field '" + fieldName + "' in Delta Exchange response."
            );
        }
        return text;
    }

    public static String parseOptionalText(JsonNode parent, String fieldName) {
        if (parent == null || parent.isMissingNode() || parent.isNull()) {
            return null;
        }
        JsonNode node = parent.get(fieldName);
        if (node == null || node.isNull() || node.isMissingNode() || !node.isValueNode()) {
            return null;
        }
        String text = node.asString();
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static long parseRequiredLong(JsonNode parent, String fieldName) {
        if (parent == null || parent.isMissingNode() || parent.isNull()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing parent node for integer field '" + fieldName + "'."
            );
        }
        JsonNode node = parent.get(fieldName);
        if (node == null || node.isNull() || node.isMissingNode() || node.isBoolean() || !node.isValueNode()) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Missing or invalid integer field '" + fieldName + "'."
            );
        }
        if (node.isIntegralNumber()) {
            return node.longValue();
        }
        try {
            BigDecimal bd = new BigDecimal(node.asString().trim());
            return bd.longValueExact();
        } catch (RuntimeException ex) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_PAYLOAD",
                "Malformed integer field '" + fieldName + "'."
            );
        }
    }

    /**
     * Converts a Delta ticker Unix-microsecond timestamp to UTC {@link Instant}. Rejects seconds
     * or millisecond values to guarantee strict unit integrity.
     */
    public static Instant normalizeUnixMicroseconds(JsonNode parent, String fieldName) {
        long micros = parseRequiredLong(parent, fieldName);
        if (micros < MIN_EPOCH_MICROS || micros > MAX_EPOCH_MICROS) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_TIMESTAMP",
                "Ticker field '" + fieldName + "' is outside valid Unix-microsecond bounds."
            );
        }
        long epochSeconds = Math.floorDiv(micros, 1_000_000L);
        long nanoAdjustment = Math.floorMod(micros, 1_000_000L) * 1_000L;
        return Instant.ofEpochSecond(epochSeconds, nanoAdjustment);
    }

    /**
     * Converts a Delta historical-candle Unix-second timestamp to UTC {@link Instant}. Rejects
     * milliseconds or microseconds to guarantee strict unit integrity.
     */
    public static Instant normalizeUnixSeconds(JsonNode parent, String fieldName) {
        long seconds = parseRequiredLong(parent, fieldName);
        if (seconds < MIN_EPOCH_SECONDS || seconds > MAX_EPOCH_SECONDS) {
            throw new MarketDataUnavailableException(
                "MARKET_DATA_INVALID_TIMESTAMP",
                "Candle field '" + fieldName + "' is outside valid Unix-second bounds."
            );
        }
        return Instant.ofEpochSecond(seconds);
    }
}
