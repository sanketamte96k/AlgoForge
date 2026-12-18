package com.algoforge.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly typed configuration for authenticated per-user WebSocket/STOMP notification delivery
 * under {@code algoforge.notifications.websocket.*}. Disabled by default in tests and standard
 * deployments until explicitly opted in.
 */
@ConfigurationProperties(prefix = "algoforge.notifications.websocket")
public class WebSocketNotificationProperties {

    public static final int MIN_MESSAGE_SIZE_LIMIT_BYTES = 1024;
    public static final int MAX_MESSAGE_SIZE_LIMIT_BYTES = 65536;
    public static final int MAX_SESSIONS_PER_USER_CAP = 50;

    private boolean enabled = false;
    private String endpoint = "/ws/notifications";
    private List<String> allowedOrigins = List.of("http://localhost:5173", "http://127.0.0.1:5173");
    private long serverHeartbeatMs = 15000L;
    private long clientHeartbeatMs = 15000L;
    private int messageSizeLimitBytes = 16384;
    private int sendBufferSizeLimitBytes = 65536;
    private int sendTimeLimitMs = 10000;
    private int maxSessionsPerUser = 5;
    private int maxTotalSessions = 1000;
    private long staleSessionTtlMs = 90000L;
    private long staleCleanupIntervalMs = 30000L;
    private boolean requireClientAck = true;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getEndpoint() {
        return endpoint;
    }

    public void setEndpoint(String endpoint) {
        this.endpoint = endpoint;
    }

    public List<String> getAllowedOrigins() {
        return allowedOrigins;
    }

    public void setAllowedOrigins(List<String> allowedOrigins) {
        this.allowedOrigins = allowedOrigins;
    }

    public long getServerHeartbeatMs() {
        return serverHeartbeatMs;
    }

    public void setServerHeartbeatMs(long serverHeartbeatMs) {
        this.serverHeartbeatMs = serverHeartbeatMs;
    }

    public long getClientHeartbeatMs() {
        return clientHeartbeatMs;
    }

    public void setClientHeartbeatMs(long clientHeartbeatMs) {
        this.clientHeartbeatMs = clientHeartbeatMs;
    }

    public int getMessageSizeLimitBytes() {
        return messageSizeLimitBytes;
    }

    public void setMessageSizeLimitBytes(int messageSizeLimitBytes) {
        this.messageSizeLimitBytes = messageSizeLimitBytes;
    }

    public int getSendBufferSizeLimitBytes() {
        return sendBufferSizeLimitBytes;
    }

    public void setSendBufferSizeLimitBytes(int sendBufferSizeLimitBytes) {
        this.sendBufferSizeLimitBytes = sendBufferSizeLimitBytes;
    }

    public int getSendTimeLimitMs() {
        return sendTimeLimitMs;
    }

    public void setSendTimeLimitMs(int sendTimeLimitMs) {
        this.sendTimeLimitMs = sendTimeLimitMs;
    }

    public int getMaxSessionsPerUser() {
        return maxSessionsPerUser;
    }

    public void setMaxSessionsPerUser(int maxSessionsPerUser) {
        this.maxSessionsPerUser = maxSessionsPerUser;
    }

    public int getMaxTotalSessions() {
        return maxTotalSessions;
    }

    public void setMaxTotalSessions(int maxTotalSessions) {
        this.maxTotalSessions = maxTotalSessions;
    }

    public long getStaleSessionTtlMs() {
        return staleSessionTtlMs;
    }

    public void setStaleSessionTtlMs(long staleSessionTtlMs) {
        this.staleSessionTtlMs = staleSessionTtlMs;
    }

    public long getStaleCleanupIntervalMs() {
        return staleCleanupIntervalMs;
    }

    public void setStaleCleanupIntervalMs(long staleCleanupIntervalMs) {
        this.staleCleanupIntervalMs = staleCleanupIntervalMs;
    }

    public boolean isRequireClientAck() {
        return requireClientAck;
    }

    public void setRequireClientAck(boolean requireClientAck) {
        this.requireClientAck = requireClientAck;
    }

    public List<String> resolvedAllowedOrigins() {
        if (allowedOrigins == null || allowedOrigins.isEmpty()) {
            throw new IllegalStateException("At least one explicit WebSocket allowed origin must be configured.");
        }
        return allowedOrigins.stream()
            .filter(origin -> origin != null && !origin.isBlank())
            .map(String::trim)
            .peek(origin -> {
                if ("*".equals(origin) || origin.contains("*")) {
                    throw new IllegalStateException(
                        "Wildcard WebSocket allowed origins ('*') are forbidden; configure explicit origins."
                    );
                }
            })
            .toList();
    }

    public int effectiveMessageSizeLimitBytes() {
        return Math.min(MAX_MESSAGE_SIZE_LIMIT_BYTES, Math.max(MIN_MESSAGE_SIZE_LIMIT_BYTES, messageSizeLimitBytes));
    }

    public int effectiveSendBufferSizeLimitBytes() {
        return Math.max(effectiveMessageSizeLimitBytes(), sendBufferSizeLimitBytes);
    }

    public int effectiveSendTimeLimitMs() {
        return Math.max(1000, sendTimeLimitMs);
    }

    public int effectiveMaxSessionsPerUser() {
        return Math.min(MAX_SESSIONS_PER_USER_CAP, Math.max(1, maxSessionsPerUser));
    }

    public int effectiveMaxTotalSessions() {
        return Math.max(effectiveMaxSessionsPerUser(), maxTotalSessions);
    }

    public long effectiveServerHeartbeatMs() {
        return Math.max(1000L, serverHeartbeatMs);
    }

    public long effectiveClientHeartbeatMs() {
        return Math.max(1000L, clientHeartbeatMs);
    }

    public long effectiveStaleSessionTtlMs() {
        return Math.max(5000L, staleSessionTtlMs);
    }

    public long effectiveStaleCleanupIntervalMs() {
        return Math.max(1000L, staleCleanupIntervalMs);
    }
}
