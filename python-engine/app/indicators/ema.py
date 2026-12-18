"""Exponential Moving Average (EMA) indicator with SMA seed initialization."""

from __future__ import annotations

from collections.abc import Sequence
from decimal import Decimal

import numpy as np

from app.indicators.utils import series_to_decimals, to_float_array


def compute_ema(values: Sequence[Decimal], period: int) -> list[Decimal | None]:
    """
    Computes Exponential Moving Average (EMA) for ``period >= 1``.

    Method & initialization:
    - Requires at least ``period`` values; indices ``0 .. period - 2`` return ``None``.
    - Index ``period - 1`` is seeded with the simple arithmetic mean ``mean(values[0:period])``.
    - Subsequent indices apply recursive weighting ``ema[t] = alpha * v[t] + (1 - alpha) * ema[t-1]``
      where ``alpha = 2 / (period + 1)``.
    """
    if period < 1:
        raise ValueError(f"EMA period must be >= 1, got {period}.")
    n = len(values)
    out = np.full(n, np.nan, dtype=np.float64)
    if n < period:
        return series_to_decimals(out)

    arr = to_float_array(values, field_name="ema_source")
    if period == 1:
        return series_to_decimals(arr)

    alpha = 2.0 / (period + 1.0)
    one_minus_alpha = 1.0 - alpha
    out[period - 1] = float(np.mean(arr[:period]))
    for idx in range(period, n):
        out[idx] = alpha * arr[idx] + one_minus_alpha * out[idx - 1]
    return series_to_decimals(out)
