package com.algoforge.common.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

/**
 * Sanitized standard API error response structure used for validation failures,
 * business rule errors, conflicts, authorization failures, and unexpected server errors.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiErrorResponse(
    boolean success,
    String code,
    String message,
    int status,
    String path,
    Instant timestampUtc,
    String correlationId,
    @JsonInclude(JsonInclude.Include.NON_EMPTY)
    List<ApiFieldError> fieldErrors
) {

    public ApiErrorResponse {
        fieldErrors = fieldErrors == null ? List.of() : List.copyOf(fieldErrors);
    }

    public static ApiErrorResponse of(
        String code,
        String message,
        int status,
        String path,
        String correlationId
    ) {
        return new ApiErrorResponse(
            false,
            code,
            message,
            status,
            path,
            Instant.now(),
            correlationId,
            List.of()
        );
    }

    public static ApiErrorResponse validationFailed(
        String message,
        int status,
        String path,
        String correlationId,
        List<ApiFieldError> fieldErrors
    ) {
        return new ApiErrorResponse(
            false,
            "VALIDATION_FAILED",
            message,
            status,
            path,
            Instant.now(),
            correlationId,
            fieldErrors
        );
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ApiFieldError(
        String field,
        String code,
        String message
    ) {
    }
}
