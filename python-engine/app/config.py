"""Environment-based configuration for the AlgoForge Python Quantitative Signal Engine."""

from __future__ import annotations

import os
from dataclasses import dataclass
from functools import lru_cache
from urllib.parse import urlparse


def _parse_bool(raw: str | None, default: bool) -> bool:
    if raw is None:
        return default
    normalized = raw.strip().lower()
    if normalized in {"1", "true", "yes", "on"}:
        return True
    if normalized in {"0", "false", "no", "off"}:
        return False
    return default


def _parse_positive_int(raw: str | None, default: int, *, minimum: int = 1, maximum: int = 100_000) -> int:
    if raw is None or not raw.strip():
        return default
    try:
        value = int(raw.strip())
    except ValueError:
        return default
    return max(minimum, min(maximum, value))


def _parse_positive_float(raw: str | None, default: float, *, minimum: float = 0.1, maximum: float = 60.0) -> float:
    if raw is None or not raw.strip():
        return default
    try:
        value = float(raw.strip())
    except ValueError:
        return default
    return max(minimum, min(maximum, value))


def _validate_backend_base_url(raw: str | None) -> str:
    candidate = (raw or "http://127.0.0.1:8080").strip().rstrip("/")
    parsed = urlparse(candidate)
    if parsed.scheme not in {"http", "https"} or not parsed.netloc:
        raise ValueError(f"Invalid JAVA_BACKEND_BASE_URL: {candidate!r}")
    return candidate


@dataclass(frozen=True, slots=True)
class Settings:
    """Immutable runtime settings; strictly enforces signal-only non-trading invariants."""

    engine_name: str = "algoforge-quant-engine"
    engine_version: str = "16.4.3.5-v1"
    host: str = "127.0.0.1"
    port: int = 8095
    log_level: str = "INFO"
    java_backend_base_url: str = "http://127.0.0.1:8080"
    java_backend_timeout_seconds: float = 5.0
    java_backend_bearer_token: str | None = None
    max_candles_per_request: int = 4000
    stale_candle_multiplier: int = 3
    min_stale_threshold_seconds: int = 120
    # Hard safety invariant: this engine can never enable live trading or exchange execution.
    live_trading_enabled: bool = False


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    """Loads settings from process environment without mutating live trading safeguards."""
    requested_live = _parse_bool(os.getenv("LIVE_TRADING_ENABLED"), False)
    if requested_live:
        raise ValueError("LIVE_TRADING_ENABLED must remain false in the signal-only Python engine.")

    token = os.getenv("JAVA_BACKEND_BEARER_TOKEN")
    sanitized_token = token.strip() if token and token.strip() else None

    return Settings(
        host=(os.getenv("QUANT_ENGINE_HOST") or "127.0.0.1").strip(),
        port=_parse_positive_int(os.getenv("QUANT_ENGINE_PORT"), 8095, minimum=1, maximum=65535),
        log_level=(os.getenv("QUANT_ENGINE_LOG_LEVEL") or "INFO").strip().upper(),
        java_backend_base_url=_validate_backend_base_url(os.getenv("JAVA_BACKEND_BASE_URL")),
        java_backend_timeout_seconds=_parse_positive_float(
            os.getenv("JAVA_BACKEND_TIMEOUT_SECONDS"),
            5.0,
            minimum=0.2,
            maximum=30.0,
        ),
        java_backend_bearer_token=sanitized_token,
        max_candles_per_request=_parse_positive_int(
            os.getenv("MAX_CANDLES_PER_REQUEST"),
            4000,
            minimum=10,
            maximum=4000,
        ),
        stale_candle_multiplier=_parse_positive_int(
            os.getenv("STALE_CANDLE_MULTIPLIER"),
            3,
            minimum=1,
            maximum=100,
        ),
        min_stale_threshold_seconds=_parse_positive_int(
            os.getenv("MIN_STALE_THRESHOLD_SECONDS"),
            120,
            minimum=10,
            maximum=86400,
        ),
        live_trading_enabled=False,
    )
