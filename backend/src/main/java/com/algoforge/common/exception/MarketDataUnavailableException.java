package com.algoforge.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Raised when read-only market-data integration is disabled, rate-limited, or upstream exchange
 * data is temporarily unavailable. Never masks failures with fabricated prices.
 */
public class MarketDataUnavailableException extends AlgoForgeServiceException {

    public static final String DEFAULT_CODE = "MARKET_DATA_UNAVAILABLE";

    public MarketDataUnavailableException(String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, DEFAULT_CODE, message);
    }

    public MarketDataUnavailableException(String errorCode, String message) {
        super(HttpStatus.SERVICE_UNAVAILABLE, errorCode, message);
    }

    public MarketDataUnavailableException(HttpStatus status, String errorCode, String message) {
        super(status, errorCode, message);
    }

    public MarketDataUnavailableException(String errorCode, String message, Throwable cause) {
        super(HttpStatus.SERVICE_UNAVAILABLE, errorCode, message, cause);
    }
}
