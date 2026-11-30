package com.algoforge.enums;

/**
 * Market data provenance source types matching {@code market_data_sources.source_type} ENUM in V2.
 */
public enum MarketDataSourceType {
    EXCHANGE_REST,
    EXCHANGE_WS,
    PARQUET_LOCAL
}
