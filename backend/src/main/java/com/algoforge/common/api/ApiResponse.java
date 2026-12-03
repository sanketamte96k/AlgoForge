package com.algoforge.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.persistence.Entity;
import java.time.Instant;
import java.util.Collection;

/**
 * Standard API success response envelope wrapping DTO payloads with UTC metadata.
 * Enforces DTO-entity separation by rejecting JPA {@code @Entity} objects.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiResponse<T>(
    boolean success,
    T data,
    ApiMeta meta
) {

    public ApiResponse {
        rejectJpaEntities(data);
    }

    public static <T> ApiResponse<T> ok(T data) {
        return new ApiResponse<>(true, data, new ApiMeta(Instant.now(), null));
    }

    public static <T> ApiResponse<T> ok(T data, String correlationId) {
        return new ApiResponse<>(true, data, new ApiMeta(Instant.now(), correlationId));
    }

    private static void rejectJpaEntities(Object value) {
        if (value == null) {
            return;
        }
        if (value.getClass().isAnnotationPresent(Entity.class)) {
            throw new IllegalArgumentException(
                "JPA entity must never be exposed directly in ApiResponse: " + value.getClass().getSimpleName()
            );
        }
        if (value instanceof Collection<?> items) {
            for (Object item : items) {
                rejectJpaEntities(item);
            }
        }
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ApiMeta(
        Instant timestampUtc,
        String correlationId
    ) {
    }
}
