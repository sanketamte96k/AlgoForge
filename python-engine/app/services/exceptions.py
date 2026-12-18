"""Structured domain and transport exceptions mapped cleanly to ApiErrorResponse."""

from __future__ import annotations


class QuantEngineError(Exception):
    """Base application exception for the AlgoForge Python Quantitative Engine."""

    def __init__(self, code: str, message: str, status_code: int = 422) -> None:
        super().__init__(message)
        self.code = code
        self.message = message
        self.status_code = status_code


class JavaMarketDataUnavailableError(QuantEngineError):
    """Raised when the Java Spring Boot market-data REST API times out or is unreachable."""

    def __init__(self, code: str, message: str, status_code: int = 503) -> None:
        super().__init__(code=code, message=message, status_code=status_code)


class InvalidRequestDataError(QuantEngineError):
    """Raised when input parameters exceed bounds or contain unsupported symbols/timeframes."""

    def __init__(self, code: str, message: str, status_code: int = 422) -> None:
        super().__init__(code=code, message=message, status_code=status_code)
