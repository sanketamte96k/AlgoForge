"""
Vectorized historical research & candidate signal preparation layer (Phase 16.4.3.6 Component A).

Computes full-series indicators over verified closed candles per instrument without look-ahead
bias, enforces explicit warm-up indices, and emits deterministic candidate entry/exit signals
paired with optional ATR stop/target references for the authoritative event-driven simulator.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime
from decimal import Decimal
from typing import Literal

from app.schemas.market_data import ApprovedInstrument, NormalizedCandle
from app.schemas.strategy import ComparisonOperator, DirectionRuleSet, RuleCondition, RuleDirection, StrategyDefinition
from app.services.indicator_service import IndicatorSeriesBundle, IndicatorService
from app.services.strategy_evaluator import StrategyEvaluator


@dataclass(frozen=True, slots=True)
class CandidateSignal:
    """Candidate directional event observed strictly at bar ``openTimeUtc`` / ``closeTimeUtc``."""

    instrument: ApprovedInstrument
    bar_index: int
    signal_open_time_utc: datetime
    signal_close_time_utc: datetime
    direction: Literal["LONG", "SHORT"]
    signal_close_price: Decimal
    stop_price_ref: Decimal | None
    target_price_ref: Decimal | None


@dataclass(frozen=True, slots=True)
class VectorizedPreparedSeries:
    instrument: ApprovedInstrument
    candles: list[NormalizedCandle]
    bundle: IndicatorSeriesBundle
    warmup_bars: int
    candidates_by_bar_index: dict[int, CandidateSignal]

    @property
    def total_candidates(self) -> int:
        return len(self.candidates_by_bar_index)


class VectorizedResearchPreparer:
    """
    Prepares indicator matrices and candidate signals using strictly closed bar history up to ``t``.
    """

    def __init__(self, indicator_service: IndicatorService, strategy_evaluator: StrategyEvaluator) -> None:
        self._indicator_service = indicator_service
        self._strategy_evaluator = strategy_evaluator

    def prepare(
        self,
        *,
        instrument: ApprovedInstrument,
        candles: list[NormalizedCandle],
        strategy: StrategyDefinition,
    ) -> VectorizedPreparedSeries:
        bundle = self._indicator_service.calculate(candles, strategy.indicators)
        warmup = self._strategy_evaluator.required_closed_bars(strategy)

        candidates: dict[int, CandidateSignal] = {}
        # Start strictly at index `warmup - 1` so every indicator & optional crossover prev-bar is settled.
        start_idx = max(0, warmup - 1)
        for idx in range(start_idx, len(candles)):
            long_ok = (
                RuleDirection.LONG in strategy.allowedDirections
                and strategy.longRules is not None
                and self._matches_at_index(strategy.longRules, bundle, idx)
            )
            short_ok = (
                RuleDirection.SHORT in strategy.allowedDirections
                and strategy.shortRules is not None
                and self._matches_at_index(strategy.shortRules, bundle, idx)
            )

            # Conflicting simultaneous signals never emit a trade candidate
            if long_ok and short_ok:
                continue
            if not long_ok and not short_ok:
                continue

            direction: Literal["LONG", "SHORT"] = "LONG" if long_ok else "SHORT"
            ruleset = strategy.longRules if direction == "LONG" else strategy.shortRules
            assert ruleset is not None

            bar = candles[idx]
            latest_at_idx = {key: vec[idx] for key, vec in bundle.series_by_key.items()}
            _, stop_ref, target_ref = StrategyEvaluator._compute_analytical_levels(
                direction, bar.close, ruleset, latest_at_idx
            )
            candidates[idx] = CandidateSignal(
                instrument=instrument,
                bar_index=idx,
                signal_open_time_utc=bar.openTimeUtc,
                signal_close_time_utc=bar.closeTimeUtc,
                direction=direction,
                signal_close_price=bar.close,
                stop_price_ref=stop_ref,
                target_price_ref=target_ref,
            )

        return VectorizedPreparedSeries(
            instrument=instrument,
            candles=candles,
            bundle=bundle,
            warmup_bars=warmup,
            candidates_by_bar_index=candidates,
        )

    @staticmethod
    def _matches_at_index(ruleset: DirectionRuleSet, bundle: IndicatorSeriesBundle, idx: int) -> bool:
        for cond in ruleset.allConditions:
            if not VectorizedResearchPreparer._eval_condition_at(cond, bundle, idx):
                return False
        return True

    @staticmethod
    def _eval_condition_at(cond: RuleCondition, bundle: IndicatorSeriesBundle, idx: int) -> bool:
        lhs_vec = bundle.series_by_key.get(cond.lhs)
        if lhs_vec is None or idx >= len(lhs_vec):
            return False
        lhs_curr = lhs_vec[idx]
        if lhs_curr is None:
            return False

        if cond.rhsType == "CONSTANT":
            rhs_curr = cond.rhsConstant
            rhs_prev = cond.rhsConstant
        else:
            assert cond.rhsReference is not None
            rhs_vec = bundle.series_by_key.get(cond.rhsReference)
            if rhs_vec is None or idx >= len(rhs_vec):
                return False
            rhs_curr = rhs_vec[idx]
            rhs_prev = rhs_vec[idx - 1] if idx > 0 else None

        if rhs_curr is None:
            return False

        op = cond.operator
        if op in {ComparisonOperator.CROSSES_ABOVE, ComparisonOperator.CROSSES_BELOW}:
            if idx == 0:
                return False
            lhs_prev = lhs_vec[idx - 1]
            if lhs_prev is None or rhs_prev is None:
                return False
            if op == ComparisonOperator.CROSSES_ABOVE:
                return lhs_prev <= rhs_prev and lhs_curr > rhs_curr
            return lhs_prev >= rhs_prev and lhs_curr < rhs_curr

        return StrategyEvaluator._compare_decimal(lhs_curr, rhs_curr, op)
