"""Technical indicator calculation REST endpoint."""

from __future__ import annotations

from fastapi import APIRouter, Depends, Request

from app.api.deps import extract_bearer_token, extract_correlation_id, get_signal_engine
from app.schemas.signals import IndicatorCalculationResponse, IndicatorSeriesRequest
from app.services.signal_engine import SignalEngine

router = APIRouter(prefix="/api/v1/quant", tags=["Indicators"])


@router.post("/indicators", response_model=IndicatorCalculationResponse)
async def calculate_indicators(
    payload: IndicatorSeriesRequest,
    request: Request,
    engine: SignalEngine = Depends(get_signal_engine),
) -> IndicatorCalculationResponse:
    """Calculates validated technical indicators on normalized closed candles."""
    return await engine.compute_indicators(
        payload,
        bearer_token=extract_bearer_token(request),
        request_correlation_id=extract_correlation_id(request),
    )
