"""FastAPI routes for Phase 16.4.3.6 hybrid backtesting and walk-forward research."""

from __future__ import annotations

from fastapi import APIRouter, Depends

from app.api.deps import get_backtest_simulator, get_walk_forward_simulator
from app.schemas.backtest import (
    BacktestSimulationRequest,
    BacktestSimulationResponse,
    WalkForwardSimulationRequest,
    WalkForwardSimulationResponse,
)
from app.services.backtest_simulator import BacktestSimulatorService
from app.services.backtest_walk_forward import WalkForwardSimulatorService

router = APIRouter(prefix="/api/v1/quant/backtests", tags=["Backtesting Simulation"])


@router.post("/simulate", response_model=BacktestSimulationResponse)
async def simulate_backtest(
    payload: BacktestSimulationRequest,
    simulator: BacktestSimulatorService = Depends(get_backtest_simulator),
) -> BacktestSimulationResponse:
    """
    Runs a deterministic, isolated hybrid backtest (vectorized signal prep + chronological
    event-driven accounting). Strictly simulation-only; never executes real orders.
    """
    return simulator.simulate(payload)


@router.post("/walk-forward", response_model=WalkForwardSimulationResponse)
async def simulate_walk_forward(
    payload: WalkForwardSimulationRequest,
    wf_service: WalkForwardSimulatorService = Depends(get_walk_forward_simulator),
) -> WalkForwardSimulationResponse:
    """Runs chronological in-sample / out-of-sample folds for an immutable strategy version."""
    return wf_service.run_walk_forward(payload)
