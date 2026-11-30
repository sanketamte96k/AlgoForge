package com.algoforge.enums;

/**
 * Backtest execution statuses matching {@code backtest_runs.status} ENUM in V4.
 */
public enum BacktestStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED
}
