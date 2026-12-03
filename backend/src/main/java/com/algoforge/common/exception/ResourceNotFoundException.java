package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/** Raised when a requested domain resource cannot be located or is inaccessible in scope. */
public class ResourceNotFoundException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "RESOURCE_NOT_FOUND";

    public ResourceNotFoundException(String message) {
        super(HttpStatus.NOT_FOUND, DEFAULT_CODE, message);
    }

    public ResourceNotFoundException(String errorCode, String message) {
        super(HttpStatus.NOT_FOUND, errorCode, message);
    }

    public ResourceNotFoundException(String message, Throwable cause) {
        super(HttpStatus.NOT_FOUND, DEFAULT_CODE, message, cause);
    }
}
