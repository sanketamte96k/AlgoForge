package com.algoforge.enums;

/**
 * OHLCV candle quality flags matching {@code historical_candles.quality_flag} ENUM in V4.
 */
public enum CandleQualityFlag {
    CLEAN,
    INTERPOLATED_DISABLED_GAP,
    SUSPECT
}
