"""Deterministic strategy signal evaluation REST endpoint (signal-only)."""

from __future__ import annotations

from fastapi import APIRouter, Depends, Request

from app.api.deps import extract_bearer_token, extract_correlation_id, get_signal_engine
from app.schemas.signals import EvaluateSignalRequest, SignalEvaluationResponse
from app.services.signal_engine import SignalEngine

router = APIRouter(prefix="/api/v1/quant", tags=["Signals"])


@router.post("/signals/evaluate", response_model=SignalEvaluationResponse)
async def evaluate_signal(
    payload: EvaluateSignalRequest,
    request: Request,
    engine: SignalEngine = Depends(get_signal_engine),
) -> SignalEvaluationResponse:
    """
    Evaluates an immutable strategy definition on validated market data and returns an
    analytical-only trading signal (never an exchange order or risk approval).
    """
    return await engine.evaluate_signal(
        payload,
        bearer_token=extract_bearer_token(request),
        request_correlation_id=extract_correlation_id(request),
    )
