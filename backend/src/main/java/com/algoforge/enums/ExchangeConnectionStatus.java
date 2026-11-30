package com.algoforge.enums;

/**
 * Exchange account connectivity states matching {@code exchange_accounts.connection_status} ENUM in V2.
 */
public enum ExchangeConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    DEGRADED
}
