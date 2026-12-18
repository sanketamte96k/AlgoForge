"""
Numeric precision and warm-up helpers for analytical indicator series calculations.

Precision policy:
- Inbound OHLCV prices and volumes arrive as exact ``Decimal`` objects.
- Indicator kernels convert price/volume vectors to IEEE-754 ``float64`` NumPy/pandas
  arrays solely for deterministic rolling/recursive mathematical transforms (EMA, SMA,
  Wilder RSI/ATR/ADX, population standard deviation, RVOL, rolling extrema).
- Output values are quantized back to ``Decimal`` (8 decimal places by default) before
  returning to strategy rules or API responses, keeping all threshold comparisons and
  analytical reference price arithmetic in ``Decimal``.
"""

from __future__ import annotations

import math
from collections.abc import Sequence
from decimal import Decimal, ROUND_HALF_UP

import numpy as np

DEFAULT_QUANT = Decimal("0.00000001")


def to_float_array(values: Sequence[Decimal], *, field_name: str = "series") -> np.ndarray:
    """Converts a Decimal sequence into a finite float64 NumPy array for analytical transforms."""
    arr = np.empty(len(values), dtype=np.float64)
    for idx, item in enumerate(values):
        val = float(item)
        if not math.isfinite(val):
            raise ValueError(f"Non-finite value detected in {field_name} at index {idx}: {item!r}")
        arr[idx] = val
    return arr


def to_decimal_or_none(value: float, *, quant: Decimal = DEFAULT_QUANT) -> Decimal | None:
    """Converts finite float output cleanly to quantized Decimal; returns None for NaN."""
    if value is None or not math.isfinite(value):
        return None
    formatted = f"{value:.12f}"
    return Decimal(formatted).quantize(quant, rounding=ROUND_HALF_UP)


def series_to_decimals(arr: np.ndarray, *, quant: Decimal = DEFAULT_QUANT) -> list[Decimal | None]:
    """Converts a float64 indicator output vector to Decimal|None preserving warm-up nulls."""
    return [to_decimal_or_none(float(v), quant=quant) for v in arr]
