package com.algoforge.enums;

/**
 * Historical data quality statuses matching {@code historical_data_jobs.data_quality_status} ENUM in V4.
 */
public enum DataQualityStatus {
    VERIFIED,
    GAPS_DETECTED,
    STALE,
    FAILED
}
