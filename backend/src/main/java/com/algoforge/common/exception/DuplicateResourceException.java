package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/** Raised when creating or registering a resource collides with an existing unique identifier or key. */
public class DuplicateResourceException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "DUPLICATE_RESOURCE";

    public DuplicateResourceException(String message) {
        super(HttpStatus.CONFLICT, DEFAULT_CODE, message);
    }

    public DuplicateResourceException(String errorCode, String message) {
        super(HttpStatus.CONFLICT, errorCode, message);
    }

    public DuplicateResourceException(String message, Throwable cause) {
        super(HttpStatus.CONFLICT, DEFAULT_CODE, message, cause);
    }
}
