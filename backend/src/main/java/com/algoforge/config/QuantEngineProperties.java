package com.algoforge.config;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Configuration properties and bounded HTTP client for the Python FastAPI Quantitative Engine.
 * Strictly isolated from exchange credentials and disabled by default in standalone environments.
 */
@Configuration
@ConfigurationProperties(prefix = "algoforge.quant-engine")
public class QuantEngineProperties {

    private boolean enabled = false;
    private String baseUrl = "http://127.0.0.1:8095";
    private Duration connectTimeout = Duration.ofSeconds(3);
    private Duration readTimeout = Duration.ofSeconds(30);
    private int maxCandlesPerRun = 4000;

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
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

    public int getMaxCandlesPerRun() {
        return maxCandlesPerRun;
    }

    public void setMaxCandlesPerRun(int maxCandlesPerRun) {
        this.maxCandlesPerRun = maxCandlesPerRun;
    }

    @Bean
    @Qualifier("quantEngineRestClient")
    public RestClient quantEngineRestClient(QuantEngineProperties properties) {
        HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(properties.getConnectTimeout())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(properties.getReadTimeout());
        return RestClient.builder()
            .requestFactory(requestFactory)
            .build();
    }
}
