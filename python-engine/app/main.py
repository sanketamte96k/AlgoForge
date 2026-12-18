"""FastAPI application factory with structured logging, correlation IDs, and error envelopes."""

from __future__ import annotations

import json
import logging
import re
import time
import uuid
from datetime import datetime, timezone

from fastapi import FastAPI, Request
from fastapi.exceptions import RequestValidationError
from fastapi.responses import JSONResponse

from app.api.backtesting import router as backtesting_router
from app.api.health import router as health_router
from app.api.indicators import router as indicators_router
from app.api.paper_ops import router as paper_ops_router
from app.api.signals import router as signals_router
from app.config import Settings, get_settings
from app.schemas.signals import ApiErrorResponse, ApiFieldError
from app.services.exceptions import QuantEngineError

_CORRELATION_SANITIZE = re.compile(r"^[A-Za-z0-9._-]{1,64}$")


def configure_logging(level_name: str) -> logging.Logger:
    logger = logging.getLogger("algoforge.quant")
    logger.setLevel(getattr(logging, level_name, logging.INFO))
    if not logger.handlers:
        handler = logging.StreamHandler()
        handler.setFormatter(logging.Formatter("%(message)s"))
        logger.addHandler(handler)
    logger.propagate = False
    return logger


def create_app(custom_settings: Settings | None = None) -> FastAPI:
    settings = custom_settings or get_settings()
    if settings.live_trading_enabled:
        raise RuntimeError("Signal-only invariant violated: live_trading_enabled must be False.")

    logger = configure_logging(settings.log_level)

    app = FastAPI(
        title="AlgoForge Quantitative Signal Engine",
        version=settings.engine_version,
        description=(
            "Signal-only quantitative indicator and strategy evaluation engine for AlgoForge. "
            "Never executes exchange orders or bypasses Java Spring Boot PortfolioRiskManager."
        ),
        docs_url="/docs",
        openapi_url="/openapi.json",
    )

    @app.middleware("http")
    async def correlation_and_structured_logging(request: Request, call_next):
        raw_corr = (request.headers.get("X-Correlation-Id") or "").strip()
        correlation_id = raw_corr if _CORRELATION_SANITIZE.match(raw_corr) else str(uuid.uuid4())
        request.state.correlation_id = correlation_id
        started = time.perf_counter()

        response = await call_next(request)
        duration_ms = round((time.perf_counter() - started) * 1000.0, 2)
        response.headers["X-Correlation-Id"] = correlation_id

        # Log strictly non-secret metadata (never log Authorization headers or tokens)
        log_record = {
            "timestampUtc": datetime.now(timezone.utc).isoformat(),
            "level": "INFO",
            "service": settings.engine_name,
            "correlationId": correlation_id,
            "method": request.method,
            "path": request.url.path,
            "status": response.status_code,
            "durationMs": duration_ms,
        }
        logger.info(json.dumps(log_record))
        return response

    @app.exception_handler(QuantEngineError)
    async def handle_quant_error(request: Request, exc: QuantEngineError) -> JSONResponse:
        correlation_id = getattr(request.state, "correlation_id", None)
        body = ApiErrorResponse(
            code=exc.code,
            message=exc.message,
            status=exc.status_code,
            path=request.url.path,
            timestampUtc=datetime.now(timezone.utc),
            correlationId=correlation_id,
        )
        return JSONResponse(status_code=exc.status_code, content=body.model_dump(mode="json"))

    @app.exception_handler(RequestValidationError)
    async def handle_validation_error(request: Request, exc: RequestValidationError) -> JSONResponse:
        correlation_id = getattr(request.state, "correlation_id", None)
        field_errors = [
            ApiFieldError(
                field=".".join(str(part) for part in err.get("loc", ())),
                message=str(err.get("msg", "Invalid value")),
            )
            for err in exc.errors()
        ]
        body = ApiErrorResponse(
            code="VALIDATION_FAILED",
            message="Request payload failed Pydantic validation.",
            status=422,
            path=request.url.path,
            timestampUtc=datetime.now(timezone.utc),
            correlationId=correlation_id,
            fieldErrors=field_errors,
        )
        return JSONResponse(status_code=422, content=body.model_dump(mode="json"))

    @app.exception_handler(Exception)
    async def handle_unexpected_error(request: Request, exc: Exception) -> JSONResponse:
        correlation_id = getattr(request.state, "correlation_id", None)
        logger.error(
            json.dumps(
                {
                    "timestampUtc": datetime.now(timezone.utc).isoformat(),
                    "level": "ERROR",
                    "service": settings.engine_name,
                    "correlationId": correlation_id,
                    "path": request.url.path,
                    "errorType": exc.__class__.__name__,
                }
            )
        )
        body = ApiErrorResponse(
            code="INTERNAL_ENGINE_ERROR",
            message="Unexpected quantitative engine failure.",
            status=500,
            path=request.url.path,
            timestampUtc=datetime.now(timezone.utc),
            correlationId=correlation_id,
        )
        return JSONResponse(status_code=500, content=body.model_dump(mode="json"))

    app.include_router(health_router)
    app.include_router(indicators_router)
    app.include_router(signals_router)
    app.include_router(backtesting_router)
    app.include_router(paper_ops_router)

    return app


app = create_app()
