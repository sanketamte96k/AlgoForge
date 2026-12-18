"""Rolling swing high and swing low levels over strictly prior closed candles."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from decimal import Decimal

import numpy as np

from app.indicators.utils import series_to_decimals, to_float_array


@dataclass(frozen=True, slots=True)
class SwingLevelsSeries:
    swing_high: list[Decimal | None]
    swing_low: list[Decimal | None]


def compute_swing_levels(
    highs: Sequence[Decimal],
    lows: Sequence[Decimal],
    period: int = 10,
) -> SwingLevelsSeries:
    """
    Computes rolling prior ``period``-bar Swing High and Swing Low levels.

    Look-ahead invariant:
    - For bar ``t``, scans strictly prior closed bars ``[t - period .. t - 1]`` so bar ``t``'s
      close can validly compare against ``swing_high`` / ``swing_low`` for breakout evaluation.
    - Indices ``0 .. period - 1`` return ``None``.
    """
    if period < 1:
        raise ValueError(f"Swing level period must be >= 1, got {period}.")
    n = len(highs)
    if len(lows) != n:
        raise ValueError("Swing level inputs highs and lows must have identical lengths.")

    hi_out = np.full(n, np.nan, dtype=np.float64)
    lo_out = np.full(n, np.nan, dtype=np.float64)
    if n < period + 1:
        return SwingLevelsSeries(series_to_decimals(hi_out), series_to_decimals(lo_out))

    h = to_float_array(highs, field_name="swing_high")
    l = to_float_array(lows, field_name="swing_low")
    for idx in range(period, n):
        hi_out[idx] = float(np.max(h[idx - period : idx]))
        lo_out[idx] = float(np.min(l[idx - period : idx]))

    return SwingLevelsSeries(
        swing_high=series_to_decimals(hi_out),
        swing_low=series_to_decimals(lo_out),
    )
