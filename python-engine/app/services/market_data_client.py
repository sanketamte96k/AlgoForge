"""
Strictly read-only HTTP client integrating with Java Spring Boot market-data REST endpoints.

Authority boundary:
- Connects ONLY to the Java Spring Boot backend (``/api/v1/market-data/**``).
- Never connects directly to Delta Exchange India or any exchange API.
- Never transmits or logs credentials/secrets; forwards caller/env JWT only inside the
  outbound ``Authorization`` header.
"""

from __future__ import annotations

from datetime import datetime
from typing import Any

import httpx

from app.config import Settings
from app.schemas.market_data import (
    ApprovedInstrument,
    RawCandleInput,
    TickerSnapshot,
    Timeframe,
    to_canonical_symbol,
)
from app.services.exceptions import JavaMarketDataUnavailableError


class JavaMarketDataClient:
    """Async read-only client for Java Spring Boot `/api/v1/market-data/**` endpoints."""

    def __init__(
        self,
        settings: Settings,
        *,
        transport: httpx.AsyncBaseTransport | None = None,
    ) -> None:
        self._settings = settings
        self._transport = transport

    def _build_headers(
        self,
        *,
        correlation_id: str | None = None,
        bearer_token: str | None = None,
    ) -> dict[str, str]:
        headers: dict[str, str] = {"Accept": "application/json"}
        if correlation_id:
            headers["X-Correlation-Id"] = correlation_id
        token = bearer_token or self._settings.java_backend_bearer_token
        if token:
            normalized = token if token.lower().startswith("bearer ") else f"Bearer {token}"
            headers["Authorization"] = normalized
        return headers

    def _create_client(self) -> httpx.AsyncClient:
        kwargs: dict[str, Any] = {
            "base_url": self._settings.java_backend_base_url,
            "timeout": httpx.Timeout(self._settings.java_backend_timeout_seconds),
        }
        if self._transport is not None:
            kwargs["transport"] = self._transport
        return httpx.AsyncClient(**kwargs)

    async def get_market_data_status(
        self,
        *,
        correlation_id: str | None = None,
        bearer_token: str | None = None,
    ) -> dict[str, Any]:
        payload = await self._get_json(
            "/api/v1/market-data/status",
            correlation_id=correlation_id,
            bearer_token=bearer_token,
        )
        data = payload.get("data")
        if not isinstance(data, dict):
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_INVALID_RESPONSE",
                "Unexpected status payload structure from Java backend.",
            )
        return data

    async def fetch_ticker(
        self,
        instrument: ApprovedInstrument,
        *,
        correlation_id: str | None = None,
        bearer_token: str | None = None,
    ) -> TickerSnapshot:
        canonical = to_canonical_symbol(instrument)
        payload = await self._get_json(
            f"/api/v1/market-data/tickers/{canonical}",
            correlation_id=correlation_id,
            bearer_token=bearer_token,
        )
        data = payload.get("data")
        if not isinstance(data, dict):
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_INVALID_RESPONSE",
                "Unexpected ticker payload structure from Java backend.",
            )
        return TickerSnapshot.model_validate(data)

    async def fetch_historical_candles(
        self,
        instrument: ApprovedInstrument,
        timeframe: Timeframe,
        *,
        from_utc: datetime | None = None,
        to_utc: datetime | None = None,
        limit: int = 500,
        correlation_id: str | None = None,
        bearer_token: str | None = None,
    ) -> list[RawCandleInput]:
        bounded_limit = max(1, min(limit, self._settings.max_candles_per_request))
        canonical = to_canonical_symbol(instrument)

        collected: list[RawCandleInput] = []
        page = 0
        page_size = min(bounded_limit, 2000)

        while len(collected) < bounded_limit:
            params: dict[str, Any] = {
                "symbol": canonical,
                "timeframe": timeframe.value,
                "closedOnly": "true",
                "page": page,
                "size": min(page_size, bounded_limit - len(collected)),
            }
            if from_utc is not None:
                params["fromUtc"] = from_utc.isoformat().replace("+00:00", "Z")
            if to_utc is not None:
                params["toUtc"] = to_utc.isoformat().replace("+00:00", "Z")

            payload = await self._get_json(
                "/api/v1/market-data/historical/candles",
                params=params,
                correlation_id=correlation_id,
                bearer_token=bearer_token,
            )
            data = payload.get("data")
            if not isinstance(data, dict) or not isinstance(data.get("items"), list):
                raise JavaMarketDataUnavailableError(
                    "JAVA_MARKET_DATA_INVALID_RESPONSE",
                    "Unexpected historical candles payload from Java backend.",
                )

            items = data["items"]
            for item in items:
                collected.append(RawCandleInput.model_validate(item))
                if len(collected) >= bounded_limit:
                    break

            has_next = bool(data.get("hasNext"))
            if not has_next or not items:
                break
            page += 1

        return collected

    async def _get_json(
        self,
        path: str,
        *,
        params: dict[str, Any] | None = None,
        correlation_id: str | None = None,
        bearer_token: str | None = None,
    ) -> dict[str, Any]:
        headers = self._build_headers(correlation_id=correlation_id, bearer_token=bearer_token)
        try:
            async with self._create_client() as client:
                response = await client.get(path, params=params, headers=headers)
        except httpx.TimeoutException as exc:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_TIMEOUT",
                f"Timed out waiting for Java market-data API endpoint {path}.",
                status_code=504,
            ) from exc
        except httpx.RequestError as exc:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_UNAVAILABLE",
                f"Unable to reach Java market-data API endpoint {path}: {exc.__class__.__name__}.",
                status_code=503,
            ) from exc

        if response.status_code >= 500:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_UNAVAILABLE",
                f"Java market-data endpoint {path} returned HTTP {response.status_code}.",
                status_code=503,
            )
        if response.status_code in {401, 403}:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_AUTH_REJECTED",
                f"Java market-data endpoint {path} rejected authorization ({response.status_code}).",
                status_code=503,
            )
        if response.status_code >= 400:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_REJECTED",
                f"Java market-data endpoint {path} returned HTTP {response.status_code}.",
                status_code=502,
            )

        try:
            body = response.json()
        except ValueError as exc:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_INVALID_RESPONSE",
                f"Invalid JSON returned by Java market-data endpoint {path}.",
                status_code=502,
            ) from exc

        if not isinstance(body, dict) or body.get("success") is not True:
            raise JavaMarketDataUnavailableError(
                "JAVA_MARKET_DATA_INVALID_RESPONSE",
                f"Unsuccessful response envelope from Java market-data endpoint {path}.",
                status_code=502,
            )
        return body
