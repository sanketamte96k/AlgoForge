"""
Walk-forward in-sample / out-of-sample simulation orchestrator preserving strict chronological
separation and immutable strategy specification identity across all folds.
"""

from __future__ import annotations

from decimal import Decimal, ROUND_HALF_UP

from app.config import Settings
from app.schemas.backtest import (
    BacktestLifecycleStatus,
    RunMode,
    WalkForwardFoldResult,
    WalkForwardSimulationRequest,
    WalkForwardSimulationResponse,
)
from app.services.backtest_simulator import BacktestSimulatorService


class WalkForwardSimulatorService:
    """Executes rolling/anchored IS + OOS fold pairs cleanly without cross-period leakage."""

    def __init__(self, settings: Settings, simulator: BacktestSimulatorService) -> None:
        self._settings = settings
        self._simulator = simulator

    def run_walk_forward(self, request: WalkForwardSimulationRequest) -> WalkForwardSimulationResponse:
        fold_results: list[WalkForwardFoldResult] = []
        passed_count = 0

        for fold in sorted(request.folds, key=lambda f: f.foldIndex):
            is_req = request.baseSimulation.model_copy(
                update={
                    "correlationId": f"{request.correlationId}-is-{fold.foldIndex}",
                    "runMode": RunMode.IN_SAMPLE,
                    "startDateUtc": fold.inSampleStartUtc,
                    "endDateUtc": fold.inSampleEndUtc,
                }
            )
            oos_req = request.baseSimulation.model_copy(
                update={
                    "correlationId": f"{request.correlationId}-oos-{fold.foldIndex}",
                    "runMode": RunMode.OUT_OF_SAMPLE,
                    "startDateUtc": fold.outOfSampleStartUtc,
                    "endDateUtc": fold.outOfSampleEndUtc,
                }
            )

            is_res = self._simulator.simulate(is_req)
            oos_res = self._simulator.simulate(oos_req)

            oos_ok = (
                oos_res.status == BacktestLifecycleStatus.COMPLETED
                and oos_res.metrics.netPnl > Decimal("0")
                and oos_res.metrics.maxDrawdownPct <= Decimal("8.0000")
                and oos_res.metrics.totalTrades > 0
            )
            if oos_ok:
                passed_count += 1
                note = "OOS fold profitable within max drawdown limit."
            else:
                note = "OOS fold did not achieve positive net P&L with trades within 8% drawdown cap."

            fold_results.append(
                WalkForwardFoldResult(
                    foldIndex=fold.foldIndex,
                    inSampleResult=is_res,
                    outOfSampleResult=oos_res,
                    passedFold=oos_ok,
                    foldNote=note,
                )
            )

        stability = (
            (Decimal(passed_count) / Decimal(len(fold_results))) * Decimal("100")
            if fold_results
            else Decimal("0")
        ).quantize(Decimal("0.0001"), rounding=ROUND_HALF_UP)

        return WalkForwardSimulationResponse(
            correlationId=request.correlationId,
            splitMethod=request.splitMethod,
            strategyId=request.baseSimulation.strategy.strategyId,
            strategyVersion=request.baseSimulation.strategy.strategyVersion,
            strategySpecHash=request.baseSimulation.strategy.strategySpecHash,
            stabilityScore=stability,
            foldsPassed=passed_count,
            totalFolds=len(fold_results),
            foldResults=fold_results,
            engineVersion=self._settings.engine_version,
        )
