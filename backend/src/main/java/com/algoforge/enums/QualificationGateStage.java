package com.algoforge.enums;

/**
 * Deterministic acceptance gate stages across historical backtesting, OOS, walk-forward,
 * forward paper trading, and independent review.
 */
public enum QualificationGateStage {
    HISTORICAL_BACKTEST,
    OUT_OF_SAMPLE,
    WALK_FORWARD,
    PAPER_TRADING,
    INDEPENDENT_REVIEW
}
