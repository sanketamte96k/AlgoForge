"""
Configurable, deterministic, non-executable strategy evaluation service.

Evaluates declarative StrategyDefinition rules against closed validated candles using exact
Decimal comparisons, prevents look-ahead bias, records passed/failed condition explanations,
and computes analytical-only reference price levels (never exchange orders).
"""

from __future__ import annotations

import uuid
from datetime import datetime, timezone
from decimal import Decimal, ROUND_HALF_UP
from typing import Literal

from app.config import Settings
from app.schemas.market_data import (
    ApprovedInstrument,
    DataQualitySummary,
    MarketDataQualityStatus,
    NormalizedCandle,
    Timeframe,
    to_canonical_symbol,
)
from app.schemas.signals import (
    ConditionEvaluationResult,
    SignalDirection,
    SignalEvaluationResponse,
    SignalExplanation,
    SignalStatus,
)
from app.schemas.strategy import (
    PRICE_FIELDS,
    ComparisonOperator,
    DirectionRuleSet,
    IndicatorType,
    RuleCondition,
    RuleDirection,
    StrategyDefinition,
)
from app.services.indicator_service import IndicatorSeriesBundle, IndicatorService


PRICE_QUANT = Decimal("0.00000001")


class StrategyEvaluator:
    """Validates strategy contracts and evaluates closed-candle signals deterministically."""

    def __init__(self, settings: Settings, indicator_service: IndicatorService) -> None:
        self._settings = settings
        self._indicator_service = indicator_service

    def validate_strategy(
        self,
        strategy: StrategyDefinition,
        instrument: ApprovedInstrument,
        timeframe: Timeframe,
    ) -> list[str]:
        """Validates strategy integrity, references, directions, and scope prior to evaluation."""
        errors: list[str] = []

        if instrument not in strategy.normalized_instruments():
            errors.append(
                f"Instrument '{instrument.value}' is not permitted by strategy '{strategy.strategyId}'."
            )

        if timeframe not in strategy.supportedTimeframes:
            errors.append(
                f"Timeframe '{timeframe.value}' is not permitted by strategy '{strategy.strategyId}'."
            )

        seen_aliases: set[str] = set()
        declared_keys: set[str] = set(PRICE_FIELDS)
        atr_aliases: set[str] = set()
        for spec in strategy.indicators:
            if spec.alias in seen_aliases:
                errors.append(f"Duplicate indicator alias '{spec.alias}' in strategy specification.")
            seen_aliases.add(spec.alias)
            declared_keys.update(spec.output_keys())
            if spec.indicator == IndicatorType.ATR:
                atr_aliases.add(spec.alias)
            if spec.timeframe is not None and spec.timeframe != timeframe:
                errors.append(
                    f"Indicator '{spec.alias}' specifies timeframe '{spec.timeframe.value}' != '{timeframe.value}'."
                )

        if RuleDirection.LONG in strategy.allowedDirections and strategy.longRules is None:
            errors.append("allowedDirections includes LONG but longRules is missing.")
        if RuleDirection.SHORT in strategy.allowedDirections and strategy.shortRules is None:
            errors.append("allowedDirections includes SHORT but shortRules is missing.")

        for dir_label, ruleset in (("LONG", strategy.longRules), ("SHORT", strategy.shortRules)):
            if ruleset is None:
                continue
            if ruleset.stopAtrAlias is not None and ruleset.stopAtrAlias not in atr_aliases:
                errors.append(
                    f"{dir_label} stopAtrAlias '{ruleset.stopAtrAlias}' does not match any declared ATR indicator."
                )
            for cond in ruleset.allConditions:
                if cond.lhs not in declared_keys:
                    errors.append(
                        f"{dir_label} condition '{cond.id}': unknown lhs reference '{cond.lhs}'."
                    )
                if cond.rhsType == "REFERENCE" and cond.rhsReference not in declared_keys:
                    errors.append(
                        f"{dir_label} condition '{cond.id}': unknown rhsReference '{cond.rhsReference}'."
                    )

        return errors

    def required_closed_bars(self, strategy: StrategyDefinition) -> int:
        """Computes exact warm-up minimum closed candles required including cross lookbacks."""
        base_min = max((spec.minimum_closed_bars() for spec in strategy.indicators), default=1)
        uses_crossover = any(
            cond.operator in {ComparisonOperator.CROSSES_ABOVE, ComparisonOperator.CROSSES_BELOW}
            for ruleset in (strategy.longRules, strategy.shortRules)
            if ruleset is not None
            for cond in ruleset.allConditions
        )
        if uses_crossover:
            # Need at least `t` and `t-1` settled indicator readings.
            return base_min + 1
        return base_min

    def evaluate(
        self,
        *,
        correlation_id: str,
        instrument: ApprovedInstrument,
        timeframe: Timeframe,
        strategy: StrategyDefinition,
        candles: list[NormalizedCandle],
        quality: DataQualitySummary,
        evaluated_at_utc: datetime | None = None,
    ) -> SignalEvaluationResponse:
        eval_utc = (evaluated_at_utc or datetime.now(timezone.utc)).astimezone(timezone.utc)
        canonical_symbol = to_canonical_symbol(instrument)

        # 1. Fail closed on invalid strategy configuration first.
        strategy_errors = self.validate_strategy(strategy, instrument, timeframe)
        if strategy_errors:
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.NONE,
                status=SignalStatus.STRATEGY_INVALID,
                evaluated_at_utc=eval_utc,
                latest_candle=candles[-1] if candles else None,
                indicator_snapshot={},
                entry_ref=None,
                stop_ref=None,
                target_ref=None,
                explanation=SignalExplanation(
                    summary="Strategy specification failed validation.",
                    blockedReason="; ".join(strategy_errors),
                ),
                quality=quality,
            )

        # 2. Fail closed on corrupted, stale, or missing market data.
        if quality.status in {
            MarketDataQualityStatus.INVALID_DATA,
            MarketDataQualityStatus.STALE_DATA,
            MarketDataQualityStatus.DATA_UNAVAILABLE,
        }:
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.NONE,
                status=SignalStatus.INVALID_DATA,
                evaluated_at_utc=eval_utc,
                latest_candle=candles[-1] if candles else None,
                indicator_snapshot={},
                entry_ref=None,
                stop_ref=None,
                target_ref=None,
                explanation=SignalExplanation(
                    summary=f"Market data rejected ({quality.status.value}); fail-closed with no directional signal.",
                    blockedReason="; ".join(quality.issues) or quality.status.value,
                ),
                quality=quality,
            )

        # 3. Verify warm-up sufficiency cleanly.
        min_bars = self.required_closed_bars(strategy)
        if quality.status == MarketDataQualityStatus.INSUFFICIENT_DATA or len(candles) < min_bars:
            updated_quality = quality.model_copy(
                update={
                    "status": MarketDataQualityStatus.INSUFFICIENT_DATA,
                    "issues": quality.issues
                    + [f"Strategy requires {min_bars} closed candles, got {len(candles)}."],
                }
            )
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.NONE,
                status=SignalStatus.INSUFFICIENT_DATA,
                evaluated_at_utc=eval_utc,
                latest_candle=candles[-1] if candles else None,
                indicator_snapshot={},
                entry_ref=None,
                stop_ref=None,
                target_ref=None,
                explanation=SignalExplanation(
                    summary=f"Insufficient candle history ({len(candles)}/{min_bars} required closed bars).",
                    blockedReason=f"Warm-up requires {min_bars} closed candles.",
                ),
                quality=updated_quality,
            )

        # 4. Calculate indicators strictly on validated closed candles (last candle is current evaluation bar).
        latest_candle = candles[-1]
        bundle = self._indicator_service.calculate(candles, strategy.indicators)

        passed_all: list[ConditionEvaluationResult] = []
        failed_all: list[ConditionEvaluationResult] = []

        long_matched = False
        short_matched = False

        if RuleDirection.LONG in strategy.allowedDirections and strategy.longRules is not None:
            long_matched, l_passed, l_failed = self._evaluate_ruleset(
                "LONG", strategy.longRules, bundle
            )
            passed_all.extend(l_passed)
            failed_all.extend(l_failed)

        if RuleDirection.SHORT in strategy.allowedDirections and strategy.shortRules is not None:
            short_matched, s_passed, s_failed = self._evaluate_ruleset(
                "SHORT", strategy.shortRules, bundle
            )
            passed_all.extend(s_passed)
            failed_all.extend(s_failed)

        # Resolve directional decision conservatively.
        if long_matched and short_matched:
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.NONE,
                status=SignalStatus.NO_SIGNAL,
                evaluated_at_utc=eval_utc,
                latest_candle=latest_candle,
                indicator_snapshot=bundle.latest_values,
                entry_ref=None,
                stop_ref=None,
                target_ref=None,
                explanation=SignalExplanation(
                    summary="Conflicting LONG and SHORT rule matches on the same candle; returning NO_SIGNAL.",
                    passedConditions=passed_all,
                    failedConditions=failed_all,
                    blockedReason="CONFLICTING_DIRECTIONS",
                ),
                quality=quality,
            )

        if long_matched and strategy.longRules is not None:
            entry_ref, stop_ref, target_ref = self._compute_analytical_levels(
                "LONG", latest_candle.close, strategy.longRules, bundle.latest_values
            )
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.LONG,
                status=SignalStatus.LONG,
                evaluated_at_utc=eval_utc,
                latest_candle=latest_candle,
                indicator_snapshot=bundle.latest_values,
                entry_ref=entry_ref,
                stop_ref=stop_ref,
                target_ref=target_ref,
                explanation=SignalExplanation(
                    summary=f"All {len(strategy.longRules.allConditions)} LONG conditions passed on closed bar {latest_candle.openTimeUtc.isoformat()}.",
                    passedConditions=passed_all,
                    failedConditions=failed_all,
                ),
                quality=quality,
            )

        if short_matched and strategy.shortRules is not None:
            entry_ref, stop_ref, target_ref = self._compute_analytical_levels(
                "SHORT", latest_candle.close, strategy.shortRules, bundle.latest_values
            )
            return self._build_response(
                correlation_id=correlation_id,
                instrument=instrument,
                canonical_symbol=canonical_symbol,
                timeframe=timeframe,
                strategy=strategy,
                direction=SignalDirection.SHORT,
                status=SignalStatus.SHORT,
                evaluated_at_utc=eval_utc,
                latest_candle=latest_candle,
                indicator_snapshot=bundle.latest_values,
                entry_ref=entry_ref,
                stop_ref=stop_ref,
                target_ref=target_ref,
                explanation=SignalExplanation(
                    summary=f"All {len(strategy.shortRules.allConditions)} SHORT conditions passed on closed bar {latest_candle.openTimeUtc.isoformat()}.",
                    passedConditions=passed_all,
                    failedConditions=failed_all,
                ),
                quality=quality,
            )

        return self._build_response(
            correlation_id=correlation_id,
            instrument=instrument,
            canonical_symbol=canonical_symbol,
            timeframe=timeframe,
            strategy=strategy,
            direction=SignalDirection.NONE,
            status=SignalStatus.NO_SIGNAL,
            evaluated_at_utc=eval_utc,
            latest_candle=latest_candle,
            indicator_snapshot=bundle.latest_values,
            entry_ref=None,
            stop_ref=None,
            target_ref=None,
            explanation=SignalExplanation(
                summary=f"No directional entry criteria satisfied ({len(failed_all)} condition(s) failed).",
                passedConditions=passed_all,
                failedConditions=failed_all,
            ),
            quality=quality,
        )

    @staticmethod
    def _evaluate_ruleset(
        direction: Literal["LONG", "SHORT"],
        ruleset: DirectionRuleSet,
        bundle: IndicatorSeriesBundle,
    ) -> tuple[bool, list[ConditionEvaluationResult], list[ConditionEvaluationResult]]:
        passed_items: list[ConditionEvaluationResult] = []
        failed_items: list[ConditionEvaluationResult] = []

        for cond in ruleset.allConditions:
            outcome = StrategyEvaluator._evaluate_single_condition(direction, cond, bundle)
            if outcome.passed:
                passed_items.append(outcome)
            else:
                failed_items.append(outcome)

        return len(failed_items) == 0, passed_items, failed_items

    @staticmethod
    def _evaluate_single_condition(
        direction: Literal["LONG", "SHORT"],
        cond: RuleCondition,
        bundle: IndicatorSeriesBundle,
    ) -> ConditionEvaluationResult:
        lhs_series = bundle.series_by_key.get(cond.lhs)
        lhs_curr = lhs_series[-1] if lhs_series else None
        lhs_prev = lhs_series[-2] if (lhs_series and len(lhs_series) >= 2) else None

        if cond.rhsType == "CONSTANT":
            rhs_curr = cond.rhsConstant
            rhs_prev = cond.rhsConstant
            rhs_label = str(cond.rhsConstant)
        else:
            assert cond.rhsReference is not None
            rhs_series = bundle.series_by_key.get(cond.rhsReference)
            rhs_curr = rhs_series[-1] if rhs_series else None
            rhs_prev = rhs_series[-2] if (rhs_series and len(rhs_series) >= 2) else None
            rhs_label = cond.rhsReference

        desc = cond.description or f"{cond.lhs} {cond.operator.value} {rhs_label}"

        if lhs_curr is None or rhs_curr is None:
            return ConditionEvaluationResult(
                conditionId=cond.id,
                description=desc,
                direction=direction,
                passed=False,
                lhs=cond.lhs,
                lhsValue=lhs_curr,
                operator=cond.operator.value,
                rhs=rhs_label,
                rhsValue=rhs_curr,
                detail="Current bar value unavailable (warm-up incomplete or zero denominator).",
            )

        op = cond.operator
        if op in {ComparisonOperator.CROSSES_ABOVE, ComparisonOperator.CROSSES_BELOW}:
            if lhs_prev is None or rhs_prev is None:
                return ConditionEvaluationResult(
                    conditionId=cond.id,
                    description=desc,
                    direction=direction,
                    passed=False,
                    lhs=cond.lhs,
                    lhsValue=lhs_curr,
                    operator=op.value,
                    rhs=rhs_label,
                    rhsValue=rhs_curr,
                    detail="Prior bar value unavailable for crossover check.",
                )
            if op == ComparisonOperator.CROSSES_ABOVE:
                matched = lhs_prev <= rhs_prev and lhs_curr > rhs_curr
                detail = f"prev({lhs_prev} <= {rhs_prev}) and curr({lhs_curr} > {rhs_curr}) -> {matched}"
            else:
                matched = lhs_prev >= rhs_prev and lhs_curr < rhs_curr
                detail = f"prev({lhs_prev} >= {rhs_prev}) and curr({lhs_curr} < {rhs_curr}) -> {matched}"
        else:
            matched = StrategyEvaluator._compare_decimal(lhs_curr, rhs_curr, op)
            detail = f"{lhs_curr} {op.value} {rhs_curr} -> {matched}"

        return ConditionEvaluationResult(
            conditionId=cond.id,
            description=desc,
            direction=direction,
            passed=matched,
            lhs=cond.lhs,
            lhsValue=lhs_curr,
            operator=op.value,
            rhs=rhs_label,
            rhsValue=rhs_curr,
            detail=detail,
        )

    @staticmethod
    def _compare_decimal(lhs: Decimal, rhs: Decimal, op: ComparisonOperator) -> bool:
        if op == ComparisonOperator.GT:
            return lhs > rhs
        if op == ComparisonOperator.GTE:
            return lhs >= rhs
        if op == ComparisonOperator.LT:
            return lhs < rhs
        if op == ComparisonOperator.LTE:
            return lhs <= rhs
        if op == ComparisonOperator.EQ:
            return lhs.compare(rhs) == Decimal("0")
        return False

    @staticmethod
    def _compute_analytical_levels(
        direction: Literal["LONG", "SHORT"],
        entry_close: Decimal,
        ruleset: DirectionRuleSet,
        latest_values: dict[str, Decimal | None],
    ) -> tuple[Decimal, Decimal | None, Decimal | None]:
        entry_ref = entry_close.quantize(PRICE_QUANT, rounding=ROUND_HALF_UP)
        if ruleset.stopAtrAlias is None or ruleset.stopAtrMultiplier is None:
            return entry_ref, None, None

        atr_val = latest_values.get(ruleset.stopAtrAlias)
        if atr_val is None or atr_val <= Decimal("0"):
            return entry_ref, None, None

        stop_distance = (atr_val * ruleset.stopAtrMultiplier).quantize(PRICE_QUANT, rounding=ROUND_HALF_UP)
        if direction == "LONG":
            raw_stop = entry_ref - stop_distance
            stop_ref = max(PRICE_QUANT, raw_stop).quantize(PRICE_QUANT, rounding=ROUND_HALF_UP)
            target_ref = (
                (entry_ref + stop_distance * ruleset.targetRiskRewardRatio).quantize(
                    PRICE_QUANT, rounding=ROUND_HALF_UP
                )
                if ruleset.targetRiskRewardRatio is not None
                else None
            )
        else:
            stop_ref = (entry_ref + stop_distance).quantize(PRICE_QUANT, rounding=ROUND_HALF_UP)
            raw_target = (
                entry_ref - stop_distance * ruleset.targetRiskRewardRatio
                if ruleset.targetRiskRewardRatio is not None
                else None
            )
            target_ref = (
                max(PRICE_QUANT, raw_target).quantize(PRICE_QUANT, rounding=ROUND_HALF_UP)
                if raw_target is not None
                else None
            )

        return entry_ref, stop_ref, target_ref

    def _build_response(
        self,
        *,
        correlation_id: str,
        instrument: ApprovedInstrument,
        canonical_symbol: str,
        timeframe: Timeframe,
        strategy: StrategyDefinition,
        direction: SignalDirection,
        status: SignalStatus,
        evaluated_at_utc: datetime,
        latest_candle: NormalizedCandle | None,
        indicator_snapshot: dict[str, Decimal | None],
        entry_ref: Decimal | None,
        stop_ref: Decimal | None,
        target_ref: Decimal | None,
        explanation: SignalExplanation,
        quality: DataQualitySummary,
    ) -> SignalEvaluationResponse:
        bar_open_key = latest_candle.openTimeUtc.isoformat() if latest_candle else "NONE"
        fingerprint = (
            f"{strategy.strategyId}:{strategy.strategyVersion}:{strategy.strategySpecHash}:"
            f"{instrument.value}:{timeframe.value}:{bar_open_key}:{direction.value}:{status.value}"
        )
        deterministic_signal_id = str(uuid.uuid5(uuid.NAMESPACE_URL, fingerprint))

        return SignalEvaluationResponse(
            signalId=deterministic_signal_id,
            correlationId=correlation_id,
            instrument=instrument,
            canonicalSymbol=canonical_symbol,
            timeframe=timeframe,
            direction=direction,
            signalStatus=status,
            strategyId=strategy.strategyId,
            strategyVersion=strategy.strategyVersion,
            strategySpecHash=strategy.strategySpecHash,
            evaluatedAtUtc=evaluated_at_utc,
            sourceCandleOpenTimeUtc=latest_candle.openTimeUtc if latest_candle else None,
            sourceCandleCloseTimeUtc=latest_candle.closeTimeUtc if latest_candle else None,
            indicatorSnapshot=indicator_snapshot,
            entryReferencePrice=entry_ref,
            suggestedStopReference=stop_ref,
            suggestedTargetReference=target_ref,
            explanation=explanation,
            dataQuality=quality,
            engineVersion=self._settings.engine_version,
            analyticalOnly=True,
            isExampleFixture=strategy.isExampleFixture,
        )
