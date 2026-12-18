package com.algoforge.service.backtesting;

import com.algoforge.common.exception.MarketDataUnavailableException;
import com.algoforge.config.QuantEngineProperties;
import java.net.URI;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated HTTP client communicating exclusively with the Python FastAPI Quantitative Signal
 * Engine ({@code /api/v1/quant/backtests/**}). Never calls exchange APIs directly and fails closed
 * cleanly when disabled or unreachable.
 */
@Component
public class PythonQuantEngineClient {

    private final QuantEngineProperties properties;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    public PythonQuantEngineClient(
        QuantEngineProperties properties,
        @Qualifier("quantEngineRestClient") RestClient restClient,
        ObjectMapper objectMapper
    ) {
        this.properties = Objects.requireNonNull(properties);
        this.restClient = Objects.requireNonNull(restClient);
        this.objectMapper = Objects.requireNonNull(objectMapper);
    }

    public JsonNode simulateBacktest(Map<String, Object> payload, String correlationId) {
        return postJson("/api/v1/quant/backtests/simulate", payload, correlationId);
    }

    public JsonNode simulateWalkForward(Map<String, Object> payload, String correlationId) {
        return postJson("/api/v1/quant/backtests/walk-forward", payload, correlationId);
    }

    private JsonNode postJson(String path, Map<String, Object> payload, String correlationId) {
        if (!properties.isEnabled()) {
            throw new MarketDataUnavailableException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "QUANT_ENGINE_DISABLED",
                "Python Quantitative Engine integration is disabled by configuration."
            );
        }

        URI uri = UriComponentsBuilder.fromUriString(properties.getBaseUrl().trim())
            .path(path)
            .build(true)
            .toUri();

        try {
            String requestBody = objectMapper.writeValueAsString(payload);
            String responseBody = restClient.post()
                .uri(uri)
                .header(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE)
                .header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .header("X-Correlation-Id", correlationId)
                .body(requestBody)
                .retrieve()
                .body(String.class);
            if (responseBody == null || responseBody.isBlank()) {
                throw new MarketDataUnavailableException(
                    HttpStatus.BAD_GATEWAY,
                    "QUANT_ENGINE_INVALID_RESPONSE",
                    "Empty response received from Python Quantitative Engine."
                );
            }
            return objectMapper.readTree(responseBody);
        } catch (HttpClientErrorException ex) {
            throw new MarketDataUnavailableException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "QUANT_ENGINE_REJECTED",
                "Python Quantitative Engine rejected simulation payload: " + ex.getStatusCode().value()
            );
        } catch (HttpServerErrorException | ResourceAccessException ex) {
            throw new MarketDataUnavailableException(
                HttpStatus.SERVICE_UNAVAILABLE,
                "QUANT_ENGINE_UNAVAILABLE",
                "Python Quantitative Engine is unavailable: " + ex.getClass().getSimpleName()
            );
        }
    }
}
