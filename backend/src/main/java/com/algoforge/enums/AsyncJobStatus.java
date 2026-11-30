package com.algoforge.enums;

/**
 * Shared asynchronous job statuses matching {@code research_experiments.status},
 * {@code historical_data_jobs.job_status}, and {@code walk_forward_runs.status} ENUMs in V4.
 */
public enum AsyncJobStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED
}
