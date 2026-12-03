package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/** Raised when state transitions, concurrent updates, or optimistic/pessimistic locks conflict. */
public class ConflictException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "CONFLICT";

    public ConflictException(String message) {
        super(HttpStatus.CONFLICT, DEFAULT_CODE, message);
    }

    public ConflictException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }

    public ConflictException(String message, Throwable cause) {
        super(HttpStatus.CONFLICT, DEFAULT_CODE, message, cause);
    }
}
