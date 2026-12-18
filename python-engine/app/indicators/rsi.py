"""Relative Strength Index (RSI) using Wilder's smoothing method."""

from __future__ import annotations

from collections.abc import Sequence
from decimal import Decimal

import numpy as np

from app.indicators.utils import to_decimal_or_none, to_float_array


def compute_rsi(closes: Sequence[Decimal], period: int = 14) -> list[Decimal | None]:
    """
    Computes Wilder's RSI (default period 14).

    Method & edge cases:
    - Requires at least ``period + 1`` closed candles because first-bar return needs ``close[t-1]``.
    - Initial average gain/loss at index ``period`` is the arithmetic mean of gains/losses over
      bars ``1 .. period``.
    - Subsequent bars apply Wilder recurrence ``(prev * (period - 1) + current) / period``.
    - Zero-denominator handling:
      - Flat window (``avg_gain == 0`` and ``avg_loss == 0``) returns ``50.00000000``.
      - Pure uptrend (``avg_loss == 0`` and ``avg_gain > 0``) returns ``100.00000000``.
      - Pure downtrend (``avg_gain == 0`` and ``avg_loss > 0``) returns ``0.00000000``.
    """
    if period < 2:
        raise ValueError(f"RSI period must be >= 2, got {period}.")
    n = len(closes)
    result: list[Decimal | None] = [None] * n
    if n < period + 1:
        return result

    arr = to_float_array(closes, field_name="rsi_close")
    deltas = np.diff(arr)
    gains = np.where(deltas > 0.0, deltas, 0.0)
    losses = np.where(deltas < 0.0, -deltas, 0.0)

    avg_gain = float(np.mean(gains[:period]))
    avg_loss = float(np.mean(losses[:period]))
    result[period] = _rsi_from_averages(avg_gain, avg_loss)

    for idx in range(period + 1, n):
        d_idx = idx - 1
        avg_gain = (avg_gain * (period - 1) + float(gains[d_idx])) / period
        avg_loss = (avg_loss * (period - 1) + float(losses[d_idx])) / period
        result[idx] = _rsi_from_averages(avg_gain, avg_loss)

    return result


def _rsi_from_averages(avg_gain: float, avg_loss: float) -> Decimal:
    eps = 1e-15
    if avg_gain <= eps and avg_loss <= eps:
        return Decimal("50.00000000")
    if avg_loss <= eps:
        return Decimal("100.00000000")
    if avg_gain <= eps:
        return Decimal("0.00000000")
    rs = avg_gain / avg_loss
    rsi = 100.0 - (100.0 / (1.0 + rs))
    out = to_decimal_or_none(rsi)
    return out if out is not None else Decimal("50.00000000")
