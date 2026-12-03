package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/** Raised when a request is structurally valid but violates a domain invariant or business rule. */
public class BusinessRuleViolationException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "BUSINESS_RULE_VIOLATION";

    public BusinessRuleViolationException(String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, DEFAULT_CODE, message);
    }

    public BusinessRuleViolationException(String errorCode, String message) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, errorCode, message);
    }

    public BusinessRuleViolationException(String message, Throwable cause) {
        super(HttpStatus.UNPROCESSABLE_CONTENT, DEFAULT_CODE, message, cause);
    }
}
