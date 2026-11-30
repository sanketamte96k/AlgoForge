package com.algoforge.enums;

/**
 * Execution and context timeframes matching {@code strategy_timeframes.timeframe} ENUM in V3.
 */
public enum StrategyTimeframe {
    M1("1m"),
    M5("5m"),
    M15("15m"),
    M30("30m"),
    H1("1h"),
    H4("4h"),
    D1("1d");

    private final String code;

    StrategyTimeframe(String code) {
        this.code = code;
    }

    public String getCode() {
        return code;
    }

    public static StrategyTimeframe fromCode(String code) {
        if (code == null) {
            return null;
        }
        for (StrategyTimeframe tf : values()) {
            if (tf.code.equals(code)) {
                return tf;
            }
        }
        throw new IllegalArgumentException("Unknown strategy timeframe code: " + code);
    }
}
