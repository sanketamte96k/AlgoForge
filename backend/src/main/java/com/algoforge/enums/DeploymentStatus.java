package com.algoforge.enums;

/**
 * Deployment record statuses matching {@code strategy_deployment_records.deployment_status} ENUM in V3.
 */
public enum DeploymentStatus {
    REQUESTED,
    ACTIVE,
    PAUSED,
    HALTED,
    RETIRED,
    REJECTED
}
