"""Service layer orchestrating technical indicator calculation over verified closed candles."""

from __future__ import annotations

from dataclasses import dataclass
from decimal import Decimal

from app.indicators import (
    compute_adx,
    compute_atr,
    compute_bollinger_bands,
    compute_ema,
    compute_rsi,
    compute_rvol,
    compute_sma,
    compute_swing_levels,
)
from app.schemas.market_data import NormalizedCandle
from app.schemas.strategy import IndicatorSpec, IndicatorType, PriceSourceField


@dataclass(frozen=True, slots=True)
class IndicatorSeriesBundle:
    """
    Holds full per-bar indicator series aligned to validated candles plus warm-up status.
    Preserving bar ``t-1`` and ``t`` supports non-look-ahead crossover rule evaluation.
    """

    series_by_key: dict[str, list[Decimal | None]]
    latest_values: dict[str, Decimal | None]
    warm_up_satisfied: dict[str, bool]


class IndicatorService:
    """Computes deterministic technical indicator series without mutating input candles."""

    def calculate(
        self,
        candles: list[NormalizedCandle],
        specs: list[IndicatorSpec],
    ) -> IndicatorSeriesBundle:
        opens = [c.open for c in candles]
        highs = [c.high for c in candles]
        lows = [c.low for c in candles]
        closes = [c.close for c in candles]
        volumes = [c.volume for c in candles]

        source_map: dict[PriceSourceField, list[Decimal]] = {
            PriceSourceField.OPEN: opens,
            PriceSourceField.HIGH: highs,
            PriceSourceField.LOW: lows,
            PriceSourceField.CLOSE: closes,
            PriceSourceField.VOLUME: volumes,
        }

        series_by_key: dict[str, list[Decimal | None]] = {
            "open": [v for v in opens],
            "high": [v for v in highs],
            "low": [v for v in lows],
            "close": [v for v in closes],
            "volume": [v for v in volumes],
        }
        latest_values: dict[str, Decimal | None] = {}
        warm_up_satisfied: dict[str, bool] = {}

        for spec in specs:
            src_values = source_map[spec.sourceField]
            if spec.indicator == IndicatorType.EMA:
                values = compute_ema(src_values, spec.period)
                self._register_scalar(series_by_key, latest_values, warm_up_satisfied, spec.alias, values)
            elif spec.indicator == IndicatorType.SMA:
                values = compute_sma(src_values, spec.period)
                self._register_scalar(series_by_key, latest_values, warm_up_satisfied, spec.alias, values)
            elif spec.indicator == IndicatorType.RSI:
                values = compute_rsi(src_values, spec.period)
                self._register_scalar(series_by_key, latest_values, warm_up_satisfied, spec.alias, values)
            elif spec.indicator == IndicatorType.ATR:
                values = compute_atr(highs, lows, closes, spec.period)
                self._register_scalar(series_by_key, latest_values, warm_up_satisfied, spec.alias, values)
            elif spec.indicator == IndicatorType.ADX:
                adx_series = compute_adx(highs, lows, closes, spec.period)
                # Populate both `<alias>` and `<alias>.adx` cleanly for flexible DSL rules
                series_by_key[spec.alias] = adx_series.adx
                series_by_key[f"{spec.alias}.adx"] = adx_series.adx
                series_by_key[f"{spec.alias}.plus_di"] = adx_series.plus_di
                series_by_key[f"{spec.alias}.minus_di"] = adx_series.minus_di
                last_adx = adx_series.adx[-1] if adx_series.adx else None
                last_pdi = adx_series.plus_di[-1] if adx_series.plus_di else None
                last_mdi = adx_series.minus_di[-1] if adx_series.minus_di else None
                latest_values[f"{spec.alias}.adx"] = last_adx
                latest_values[f"{spec.alias}.plus_di"] = last_pdi
                latest_values[f"{spec.alias}.minus_di"] = last_mdi
                warm_up_satisfied[spec.alias] = last_adx is not None
            elif spec.indicator == IndicatorType.BBANDS:
                bb = compute_bollinger_bands(src_values, spec.period, spec.stdDev)
                for suffix, vec in (
                    ("upper", bb.upper),
                    ("middle", bb.middle),
                    ("lower", bb.lower),
                    ("bandwidth", bb.bandwidth),
                    ("percent_b", bb.percent_b),
                ):
                    key = f"{spec.alias}.{suffix}"
                    series_by_key[key] = vec
                    latest_values[key] = vec[-1] if vec else None
                warm_up_satisfied[spec.alias] = bool(bb.middle and bb.middle[-1] is not None)
            elif spec.indicator == IndicatorType.RVOL:
                values = compute_rvol(volumes, spec.period)
                self._register_scalar(series_by_key, latest_values, warm_up_satisfied, spec.alias, values)
            elif spec.indicator == IndicatorType.SWING:
                swing = compute_swing_levels(highs, lows, spec.period)
                for suffix, vec in (("high", swing.swing_high), ("low", swing.swing_low)):
                    key = f"{spec.alias}.{suffix}"
                    series_by_key[key] = vec
                    latest_values[key] = vec[-1] if vec else None
                warm_up_satisfied[spec.alias] = bool(swing.swing_high and swing.swing_high[-1] is not None)

        return IndicatorSeriesBundle(
            series_by_key=series_by_key,
            latest_values=latest_values,
            warm_up_satisfied=warm_up_satisfied,
        )

    @staticmethod
    def _register_scalar(
        series_by_key: dict[str, list[Decimal | None]],
        latest_values: dict[str, Decimal | None],
        warm_up_satisfied: dict[str, bool],
        alias: str,
        values: list[Decimal | None],
    ) -> None:
        series_by_key[alias] = values
        last_val = values[-1] if values else None
        latest_values[alias] = last_val
        warm_up_satisfied[alias] = last_val is not None
