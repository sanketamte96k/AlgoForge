"""FastAPI routes for Phase 16.4.3.9 analytical forward paper-trading operations."""

from __future__ import annotations

from fastapi import APIRouter

from app.schemas.paper_ops import PaperOpsAnalyzeRequest, PaperOpsAnalyzeResponse
from app.services.paper_operations import PaperOperationsAnalyzerService

router = APIRouter(prefix="/api/v1/quant/paper-ops", tags=["Paper Operations Analytics"])
_analyzer = PaperOperationsAnalyzerService()


@router.post("/analyze", response_model=PaperOpsAnalyzeResponse)
async def analyze_paper_operations(payload: PaperOpsAnalyzeRequest) -> PaperOpsAnalyzeResponse:
    """
    Computes deterministic Decimal market-data health verification, drawdown & risk threshold
    breach flags, strategy P&L attribution, and simulated execution quality analytics.
    """
    return _analyzer.analyze(payload)
