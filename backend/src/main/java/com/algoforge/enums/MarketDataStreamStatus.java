package com.algoforge.enums;

/**
 * Feed connection and health states matching {@code market_data_stream_state.stream_status} ENUM in V14.
 */
public enum MarketDataStreamStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    STALE,
    DEGRADED,
    RATE_LIMITED
}
