package com.algoforge.enums;

/**
 * Guarded qualification lifecycle statuses for Phase 16.4.3.7 Strategy Validation & Qualification.
 */
public enum QualificationStatus {
    NOT_SUBMITTED,
    PENDING_BACKTEST,
    BACKTEST_FAILED,
    PENDING_OUT_OF_SAMPLE,
    OUT_OF_SAMPLE_FAILED,
    PENDING_WALK_FORWARD,
    WALK_FORWARD_FAILED,
    PENDING_PAPER_TRADING,
    PAPER_TRADING_IN_PROGRESS,
    PAPER_TRADING_FAILED,
    READY_FOR_INDEPENDENT_REVIEW,
    APPROVED_FOR_DEPLOYMENT_REVIEW,
    REJECTED,
    SUSPENDED,
    EXPIRED;

    public boolean isTerminalReviewOutcome() {
        return this == APPROVED_FOR_DEPLOYMENT_REVIEW
            || this == REJECTED
            || this == EXPIRED;
    }

    public boolean canBeReviewed() {
        return this == READY_FOR_INDEPENDENT_REVIEW;
    }

    public boolean canBeSuspended() {
        return this != REJECTED && this != SUSPENDED && this != EXPIRED;
    }
}
