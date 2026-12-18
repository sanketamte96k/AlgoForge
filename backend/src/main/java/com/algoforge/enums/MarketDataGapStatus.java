package com.algoforge.enums;

/**
 * Lifecycle statuses matching {@code market_data_gaps.gap_status} ENUM in V15.
 */
public enum MarketDataGapStatus {
    OPEN,
    BACKFILLING,
    RESOLVED,
    UNRECOVERABLE
}
