package com.algoforge.common.exception;

import java.util.Objects;
import org.springframework.http.HttpStatus;

/**
 * Base runtime exception for domain and application service errors carrying an HTTP status
 * and stable machine-readable error code safe for external API responses.
 */
public abstract class AlgoForgeServiceException extends RuntimeException {

    private final HttpStatus status;
    private final String errorCode;

    protected AlgoForgeServiceException(HttpStatus status, String errorCode, String message) {
        super(Objects.requireNonNull(message, "message must not be null"));
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.errorCode = validateErrorCode(errorCode);
    }

    protected AlgoForgeServiceException(
        HttpStatus status,
        String errorCode,
        String message,
        Throwable cause
    ) {
        super(Objects.requireNonNull(message, "message must not be null"), cause);
        this.status = Objects.requireNonNull(status, "status must not be null");
        this.errorCode = validateErrorCode(errorCode);
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getErrorCode() {
        return errorCode;
    }

    private static String validateErrorCode(String errorCode) {
        if (errorCode == null || errorCode.isBlank()) {
            throw new IllegalArgumentException("errorCode must not be blank");
        }
        return errorCode;
    }
}
