package com.algoforge.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration properties for the read-only market-data engine (REST, public WebSocket, and
 * optional Redis snapshot cache). Kept strictly isolated from {@code algoforge.exchange.delta-india}
 * live-trading toggles and holds zero exchange credentials.
 */
@Configuration
@ConfigurationProperties(prefix = "algoforge.market-data")
public class MarketDataProperties {

    private DeltaIndiaProperties deltaIndia = new DeltaIndiaProperties();
    private RedisProperties redis = new RedisProperties();

    public DeltaIndiaProperties getDeltaIndia() {
        return deltaIndia;
    }

    public void setDeltaIndia(DeltaIndiaProperties deltaIndia) {
        this.deltaIndia = deltaIndia != null ? deltaIndia : new DeltaIndiaProperties();
    }

    public RedisProperties getRedis() {
        return redis;
    }

    public void setRedis(RedisProperties redis) {
        this.redis = redis != null ? redis : new RedisProperties();
    }

    public static class DeltaIndiaProperties {

        /**
         * Master toggle for outbound read-only Delta Exchange India public market-data calls.
         * Disabled by default for safe startup and deterministic tests.
         */
        private boolean enabled = false;

        private String restBaseUrl = "https://api.india.delta.exchange";

        private boolean wsEnabled = true;

        private String wsBaseUrl = "wss://public-socket.india.delta.exchange";

        private Duration connectTimeout = Duration.ofSeconds(3);

        private Duration readTimeout = Duration.ofSeconds(8);

        private int maxRetries = 2;

        private Duration initialBackoff = Duration.ofMillis(250);

        private int minRequestIntervalMs = 150;

        private long tickerStaleThresholdSeconds = 60L;

        private Duration wsConnectTimeout = Duration.ofSeconds(5);

        private long wsHeartbeatIntervalSeconds = 30L;

        private long wsWatchdogTimeoutSeconds = 35L;

        private Duration wsReconnectInitialDelay = Duration.ofSeconds(1);

        private Duration wsReconnectMaxDelay = Duration.ofSeconds(60);

        private int wsConsecutiveDisconnectThreshold = 5;

        private Duration wsCircuitCooldown = Duration.ofSeconds(30);

        private int wsInboundQueueCapacity = 512;

        private boolean wsSubscribeSystemStatus = true;

        private boolean wsSubscribeAllTrades = false;

        private List<String> wsCandleResolutions = List.of("1m", "5m", "15m", "30m", "1h", "4h", "1d");

        private int historicalBatchSize = 2000;

        private int historicalMaxRangeDays = 366;

        private int historicalMaxJobRetries = 3;

        private Duration historicalRateLimitBackoff = Duration.ofMillis(500);

        private int historicalQueryDefaultLimit = 500;

        private int historicalQueryMaxLimit = 2000;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getRestBaseUrl() {
            return restBaseUrl;
        }

        public void setRestBaseUrl(String restBaseUrl) {
            this.restBaseUrl = restBaseUrl;
        }

        public boolean isWsEnabled() {
            return wsEnabled;
        }

        public void setWsEnabled(boolean wsEnabled) {
            this.wsEnabled = wsEnabled;
        }

        public String getWsBaseUrl() {
            return wsBaseUrl;
        }

        public void setWsBaseUrl(String wsBaseUrl) {
            this.wsBaseUrl = wsBaseUrl;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getReadTimeout() {
            return readTimeout;
        }

        public void setReadTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }

        public Duration getInitialBackoff() {
            return initialBackoff;
        }

        public void setInitialBackoff(Duration initialBackoff) {
            this.initialBackoff = initialBackoff;
        }

        public int getMinRequestIntervalMs() {
            return minRequestIntervalMs;
        }

        public void setMinRequestIntervalMs(int minRequestIntervalMs) {
            this.minRequestIntervalMs = minRequestIntervalMs;
        }

        public long getTickerStaleThresholdSeconds() {
            return tickerStaleThresholdSeconds;
        }

        public void setTickerStaleThresholdSeconds(long tickerStaleThresholdSeconds) {
            this.tickerStaleThresholdSeconds = tickerStaleThresholdSeconds;
        }

        public Duration getWsConnectTimeout() {
            return wsConnectTimeout;
        }

        public void setWsConnectTimeout(Duration wsConnectTimeout) {
            this.wsConnectTimeout = wsConnectTimeout;
        }

        public long getWsHeartbeatIntervalSeconds() {
            return wsHeartbeatIntervalSeconds;
        }

        public void setWsHeartbeatIntervalSeconds(long wsHeartbeatIntervalSeconds) {
            this.wsHeartbeatIntervalSeconds = wsHeartbeatIntervalSeconds;
        }

        public long getWsWatchdogTimeoutSeconds() {
            return wsWatchdogTimeoutSeconds;
        }

        public void setWsWatchdogTimeoutSeconds(long wsWatchdogTimeoutSeconds) {
            this.wsWatchdogTimeoutSeconds = wsWatchdogTimeoutSeconds;
        }

        public Duration getWsReconnectInitialDelay() {
            return wsReconnectInitialDelay;
        }

        public void setWsReconnectInitialDelay(Duration wsReconnectInitialDelay) {
            this.wsReconnectInitialDelay = wsReconnectInitialDelay;
        }

        public Duration getWsReconnectMaxDelay() {
            return wsReconnectMaxDelay;
        }

        public void setWsReconnectMaxDelay(Duration wsReconnectMaxDelay) {
            this.wsReconnectMaxDelay = wsReconnectMaxDelay;
        }

        public int getWsConsecutiveDisconnectThreshold() {
            return wsConsecutiveDisconnectThreshold;
        }

        public void setWsConsecutiveDisconnectThreshold(int wsConsecutiveDisconnectThreshold) {
            this.wsConsecutiveDisconnectThreshold = wsConsecutiveDisconnectThreshold;
        }

        public Duration getWsCircuitCooldown() {
            return wsCircuitCooldown;
        }

        public void setWsCircuitCooldown(Duration wsCircuitCooldown) {
            this.wsCircuitCooldown = wsCircuitCooldown;
        }

        public int getWsInboundQueueCapacity() {
            return wsInboundQueueCapacity;
        }

        public void setWsInboundQueueCapacity(int wsInboundQueueCapacity) {
            this.wsInboundQueueCapacity = wsInboundQueueCapacity;
        }

        public boolean isWsSubscribeSystemStatus() {
            return wsSubscribeSystemStatus;
        }

        public void setWsSubscribeSystemStatus(boolean wsSubscribeSystemStatus) {
            this.wsSubscribeSystemStatus = wsSubscribeSystemStatus;
        }

        public boolean isWsSubscribeAllTrades() {
            return wsSubscribeAllTrades;
        }

        public void setWsSubscribeAllTrades(boolean wsSubscribeAllTrades) {
            this.wsSubscribeAllTrades = wsSubscribeAllTrades;
        }

        public List<String> getWsCandleResolutions() {
            return wsCandleResolutions;
        }

        public void setWsCandleResolutions(List<String> wsCandleResolutions) {
            this.wsCandleResolutions = wsCandleResolutions != null ? List.copyOf(wsCandleResolutions) : List.of();
        }

        public int getHistoricalBatchSize() {
            return historicalBatchSize;
        }

        public void setHistoricalBatchSize(int historicalBatchSize) {
            this.historicalBatchSize = historicalBatchSize;
        }

        public int getHistoricalMaxRangeDays() {
            return historicalMaxRangeDays;
        }

        public void setHistoricalMaxRangeDays(int historicalMaxRangeDays) {
            this.historicalMaxRangeDays = historicalMaxRangeDays;
        }

        public int getHistoricalMaxJobRetries() {
            return historicalMaxJobRetries;
        }

        public void setHistoricalMaxJobRetries(int historicalMaxJobRetries) {
            this.historicalMaxJobRetries = historicalMaxJobRetries;
        }

        public Duration getHistoricalRateLimitBackoff() {
            return historicalRateLimitBackoff;
        }

        public void setHistoricalRateLimitBackoff(Duration historicalRateLimitBackoff) {
            this.historicalRateLimitBackoff = historicalRateLimitBackoff;
        }

        public int getHistoricalQueryDefaultLimit() {
            return historicalQueryDefaultLimit;
        }

        public void setHistoricalQueryDefaultLimit(int historicalQueryDefaultLimit) {
            this.historicalQueryDefaultLimit = historicalQueryDefaultLimit;
        }

        public int getHistoricalQueryMaxLimit() {
            return historicalQueryMaxLimit;
        }

        public void setHistoricalQueryMaxLimit(int historicalQueryMaxLimit) {
            this.historicalQueryMaxLimit = historicalQueryMaxLimit;
        }
    }

    public static class RedisProperties {

        private boolean enabled = false;

        private String host = "localhost";

        private int port = 6379;

        private Duration connectTimeout = Duration.ofMillis(1500);

        private Duration readTimeout = Duration.ofMillis(1500);

        private long tickerTtlSeconds = 120L;

        private long statusTtlSeconds = 90L;

        private String keyPrefix = "algoforge:md";

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getHost() {
            return host;
        }

        public void setHost(String host) {
            this.host = host;
        }

        public int getPort() {
            return port;
        }

        public void setPort(int port) {
            this.port = port;
        }

        public Duration getConnectTimeout() {
            return connectTimeout;
        }

        public void setConnectTimeout(Duration connectTimeout) {
            this.connectTimeout = connectTimeout;
        }

        public Duration getReadTimeout() {
            return readTimeout;
        }

        public void setReadTimeout(Duration readTimeout) {
            this.readTimeout = readTimeout;
        }

        public long getTickerTtlSeconds() {
            return tickerTtlSeconds;
        }

        public void setTickerTtlSeconds(long tickerTtlSeconds) {
            this.tickerTtlSeconds = tickerTtlSeconds;
        }

        public long getStatusTtlSeconds() {
            return statusTtlSeconds;
        }

        public void setStatusTtlSeconds(long statusTtlSeconds) {
            this.statusTtlSeconds = statusTtlSeconds;
        }

        public String getKeyPrefix() {
            return keyPrefix;
        }

        public void setKeyPrefix(String keyPrefix) {
            this.keyPrefix = keyPrefix;
        }
    }
}
