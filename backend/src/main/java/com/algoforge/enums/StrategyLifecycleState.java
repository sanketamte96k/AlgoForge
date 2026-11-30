package com.algoforge.enums;

/**
 * Strategy version lifecycle states matching {@code strategy_versions.lifecycle_state} ENUM in V3.
 */
public enum StrategyLifecycleState {
    DEVELOPMENT,
    BACKTESTING,
    VALIDATION,
    PAPER_TRADING,
    MANUAL_APPROVAL_PENDING,
    LIVE_APPROVED,
    LIVE_ACTIVE,
    PAUSED,
    RETIRED
}
