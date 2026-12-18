package com.algoforge.enums;

/**
 * Explicit cause classifications matching {@code market_data_gaps.gap_cause} ENUM in V15. Unknown
 * causes remain {@link #UNKNOWN} unless upstream evidence supports a specific classification.
 */
public enum MarketDataGapCause {
    UNKNOWN,
    UPSTREAM_EMPTY,
    RATE_LIMITED,
    PARTIAL_FAILURE,
    MAINTENANCE
}
