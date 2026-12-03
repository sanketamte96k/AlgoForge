package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/** Raised when an authenticated caller lacks permission or ownership for the target operation. */
public class UnauthorizedOperationException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "UNAUTHORIZED_OPERATION";

    public UnauthorizedOperationException(String message) {
        super(HttpStatus.FORBIDDEN, DEFAULT_CODE, message);
    }

    public UnauthorizedOperationException(String errorCode, String message) {
        super(HttpStatus.FORBIDDEN, errorCode, message);
    }

    public UnauthorizedOperationException(String message, Throwable cause) {
        super(HttpStatus.FORBIDDEN, DEFAULT_CODE, message, cause);
    }
}
