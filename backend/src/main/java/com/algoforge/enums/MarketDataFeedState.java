package com.algoforge.enums;

/**
 * Runtime market-data feed states exposed to monitoring, Redis snapshots, and API consumers.
 */
public enum MarketDataFeedState {
    CONNECTED,
    DISCONNECTED,
    STALE,
    RECONNECTING,
    DEGRADED,
    UNAVAILABLE
}
