"""Average True Range (ATR) using Wilder's True Range definition and smoothing."""

from __future__ import annotations

from collections.abc import Sequence
from decimal import Decimal

import numpy as np

from app.indicators.utils import series_to_decimals, to_float_array


def compute_atr(
    highs: Sequence[Decimal],
    lows: Sequence[Decimal],
    closes: Sequence[Decimal],
    period: int = 14,
) -> list[Decimal | None]:
    """
    Computes Wilder's Average True Range (default period 14).

    Method:
    - Requires equal-length ``highs``, ``lows``, ``closes`` and at least ``period + 1`` bars.
    - True Range at index ``t >= 1`` is
      ``max(high[t] - low[t], abs(high[t] - close[t-1]), abs(low[t] - close[t-1]))``.
    - Initial ATR at index ``period`` equals the mean of ``TR[1 .. period]``.
    - Subsequent indices apply Wilder smoothing ``atr[t] = (atr[t-1] * (period - 1) + tr[t]) / period``.
    """
    if period < 2:
        raise ValueError(f"ATR period must be >= 2, got {period}.")
    n = len(highs)
    if len(lows) != n or len(closes) != n:
        raise ValueError("ATR inputs highs, lows, and closes must have identical lengths.")

    out = np.full(n, np.nan, dtype=np.float64)
    if n < period + 1:
        return series_to_decimals(out)

    h = to_float_array(highs, field_name="atr_high")
    l = to_float_array(lows, field_name="atr_low")
    c = to_float_array(closes, field_name="atr_close")

    tr = np.zeros(n, dtype=np.float64)
    tr[0] = h[0] - l[0]
    for idx in range(1, n):
        hl = h[idx] - l[idx]
        hc = abs(h[idx] - c[idx - 1])
        lc = abs(l[idx] - c[idx - 1])
        tr[idx] = max(hl, hc, lc)

    out[period] = float(np.mean(tr[1 : period + 1]))
    for idx in range(period + 1, n):
        out[idx] = (out[idx - 1] * (period - 1) + tr[idx]) / period

    return series_to_decimals(out)
