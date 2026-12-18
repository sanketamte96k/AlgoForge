package com.algoforge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuration properties for the isolated {@code NOTIFICATION_DISPATCH} outbox dispatcher
 * and optional polling scheduler (disabled by default in tests and dormant until opted in).
 */
@ConfigurationProperties(prefix = "algoforge.notifications.dispatch")
public class NotificationDispatchProperties {

    public static final int MAX_ALLOWED_BATCH_SIZE = 200;
    public static final int MAX_DATABASE_RETRY_LIMIT = Byte.MAX_VALUE; // 127 (TINYINT UNSIGNED)

    private boolean schedulerEnabled = false;
    private long pollIntervalMs = 2000L;
    private int batchSize = 50;
    private int maxRetries = 5;
    private long initialBackoffMs = 1000L;
    private long maxBackoffMs = 60000L;

    public boolean isSchedulerEnabled() {
        return schedulerEnabled;
    }

    public void setSchedulerEnabled(boolean schedulerEnabled) {
        this.schedulerEnabled = schedulerEnabled;
    }

    public long getPollIntervalMs() {
        return pollIntervalMs;
    }

    public void setPollIntervalMs(long pollIntervalMs) {
        this.pollIntervalMs = pollIntervalMs;
    }

    public int getBatchSize() {
        return batchSize;
    }

    public void setBatchSize(int batchSize) {
        this.batchSize = batchSize;
    }

    public int getMaxRetries() {
        return maxRetries;
    }

    public void setMaxRetries(int maxRetries) {
        this.maxRetries = maxRetries;
    }

    public long getInitialBackoffMs() {
        return initialBackoffMs;
    }

    public void setInitialBackoffMs(long initialBackoffMs) {
        this.initialBackoffMs = initialBackoffMs;
    }

    public long getMaxBackoffMs() {
        return maxBackoffMs;
    }

    public void setMaxBackoffMs(long maxBackoffMs) {
        this.maxBackoffMs = maxBackoffMs;
    }

    public int effectiveBatchSize() {
        return Math.min(MAX_ALLOWED_BATCH_SIZE, Math.max(1, batchSize));
    }

    public int effectiveMaxRetries() {
        return Math.min(MAX_DATABASE_RETRY_LIMIT, Math.max(1, maxRetries));
    }

    public long effectiveInitialBackoffMs() {
        return Math.max(0L, initialBackoffMs);
    }

    public long effectiveMaxBackoffMs() {
        return Math.max(effectiveInitialBackoffMs(), maxBackoffMs);
    }
}
