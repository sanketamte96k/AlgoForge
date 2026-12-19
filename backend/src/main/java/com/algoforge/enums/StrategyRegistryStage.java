package com.algoforge.enums;

/**
 * Conceptual registry lifecycle stage derived deterministically from existing
 * {@link StrategyLifecycleState}, immutability, archive status, and validation state.
 * Note: {@link #QUALIFIED} indicates qualification approval only and never enables LIVE execution.
 */
public enum StrategyRegistryStage {
    DRAFT,
    REGISTERED,
    BACKTESTING,
    VALIDATION,
    PAPER_TRADING,
    QUALIFICATION_REVIEW,
    QUALIFIED,
    SUSPENDED,
    REJECTED,
    ARCHIVED
}
