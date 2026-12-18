"""Health and readiness endpoints exposing signal-only safety boundaries."""

from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, Query, Request

from app.api.deps import extract_bearer_token, extract_correlation_id, get_market_data_client
from app.config import Settings, get_settings
from app.schemas.signals import HealthDependencyStatus, QuantHealthResponse
from app.services.exceptions import JavaMarketDataUnavailableError
from app.services.market_data_client import JavaMarketDataClient

router = APIRouter(tags=["Health & Readiness"])


@router.get("/health", response_model=QuantHealthResponse)
async def liveness(settings: Settings = Depends(get_settings)) -> QuantHealthResponse:
    """Fast liveness probe reporting engine metadata and non-trading boundary flags."""
    return QuantHealthResponse(
        status="UP",
        engineName=settings.engine_name,
        engineVersion=settings.engine_version,
        liveTradingEnabled=False,
        exchangeAccess="DISABLED",
        executionAuthority="JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER",
        checkedAtUtc=datetime.now(timezone.utc),
        javaBackend=None,
    )


@router.get("/api/v1/quant/health", response_model=QuantHealthResponse)
async def quant_readiness(
    request: Request,
    checkBackend: bool = Query(default=False, description="When true, probes Java backend /api/v1/market-data/status"),
    settings: Settings = Depends(get_settings),
    client: JavaMarketDataClient = Depends(get_market_data_client),
) -> QuantHealthResponse:
    """Detailed readiness probe for the quantitative signal engine."""
    now = datetime.now(timezone.utc)
    if not checkBackend:
        return QuantHealthResponse(
            status="UP",
            engineName=settings.engine_name,
            engineVersion=settings.engine_version,
            liveTradingEnabled=False,
            exchangeAccess="DISABLED",
            executionAuthority="JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER",
            checkedAtUtc=now,
            javaBackend=HealthDependencyStatus(
                status="NOT_CHECKED",
                detail="Pass checkBackend=true to probe Java Spring Boot market-data status.",
            ),
        )

    correlation_id = extract_correlation_id(request)
    token = extract_bearer_token(request)
    try:
        status_payload = await client.get_market_data_status(
            correlation_id=correlation_id,
            bearer_token=token,
        )
        overall = str(status_payload.get("overallState") or "UNKNOWN")
        live_exec = bool(status_payload.get("liveExecutionEnabled", False))
        return QuantHealthResponse(
            status="UP",
            engineName=settings.engine_name,
            engineVersion=settings.engine_version,
            liveTradingEnabled=False,
            exchangeAccess="DISABLED",
            executionAuthority="JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER",
            checkedAtUtc=now,
            javaBackend=HealthDependencyStatus(
                status="UP",
                detail=f"Java market-data status reachable (overallState={overall}, liveExecutionEnabled={live_exec}).",
            ),
        )
    except JavaMarketDataUnavailableError as exc:
        return QuantHealthResponse(
            status="DEGRADED",
            engineName=settings.engine_name,
            engineVersion=settings.engine_version,
            liveTradingEnabled=False,
            exchangeAccess="DISABLED",
            executionAuthority="JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER",
            checkedAtUtc=now,
            javaBackend=HealthDependencyStatus(
                status="DEGRADED" if exc.code == "JAVA_MARKET_DATA_AUTH_REJECTED" else "DOWN",
                detail=f"{exc.code}: {exc.message}",
            ),
        )
