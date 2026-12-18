package com.algoforge.enums;

import java.util.List;

/**
 * Resumable lifecycle states for historical candle ingestion jobs matching
 * {@code historical_data_jobs.job_status} ENUM in V15.
 */
public enum HistoricalDataJobStatus {
    CREATED,
    QUEUED,
    RUNNING,
    PAUSED,
    COMPLETED,
    COMPLETED_WITH_GAPS,
    FAILED,
    CANCELLED;

    public static List<HistoricalDataJobStatus> activeStatuses() {
        return List.of(CREATED, QUEUED, RUNNING, PAUSED);
    }

    public boolean isTerminal() {
        return this == COMPLETED || this == COMPLETED_WITH_GAPS || this == FAILED || this == CANCELLED;
    }

    public boolean isActiveOrPending() {
        return this == CREATED || this == QUEUED || this == RUNNING || this == PAUSED;
    }
}
