"""Average Directional Index (ADX, +DI, -DI) using Wilder's smoothing."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from decimal import Decimal

import numpy as np

from app.indicators.utils import series_to_decimals, to_float_array


@dataclass(frozen=True, slots=True)
class AdxSeries:
    adx: list[Decimal | None]
    plus_di: list[Decimal | None]
    minus_di: list[Decimal | None]


def compute_adx(
    highs: Sequence[Decimal],
    lows: Sequence[Decimal],
    closes: Sequence[Decimal],
    period: int = 14,
) -> AdxSeries:
    """
    Computes Wilder's ADX, +DI, and -DI (default period 14).

    Method & warm-up:
    - Requires at least ``2 * period`` closed candles for a settled ADX value.
    - +DM / -DM and True Range start at index 1.
    - Smoothed TR, +DM, and -DM initialize at index ``period`` as the sum of bars ``1 .. period``,
      updating via Wilder recurrence ``prev - (prev / period) + current``.
    - Zero-denominator handling: if smoothed TR is 0, +DI and -DI evaluate to ``0``;
      if ``+DI + -DI == 0``, DX evaluates to ``0``.
    - ADX initializes at index ``2 * period - 1`` as the mean of ``DX[period .. 2*period - 1]``.
    """
    if period < 2:
        raise ValueError(f"ADX period must be >= 2, got {period}.")
    n = len(highs)
    if len(lows) != n or len(closes) != n:
        raise ValueError("ADX inputs highs, lows, and closes must have identical lengths.")

    adx_arr = np.full(n, np.nan, dtype=np.float64)
    pdi_arr = np.full(n, np.nan, dtype=np.float64)
    mdi_arr = np.full(n, np.nan, dtype=np.float64)

    if n < period + 1:
        return AdxSeries(
            adx=series_to_decimals(adx_arr),
            plus_di=series_to_decimals(pdi_arr),
            minus_di=series_to_decimals(mdi_arr),
        )

    h = to_float_array(highs, field_name="adx_high")
    l = to_float_array(lows, field_name="adx_low")
    c = to_float_array(closes, field_name="adx_close")

    tr = np.zeros(n, dtype=np.float64)
    pdm = np.zeros(n, dtype=np.float64)
    mdm = np.zeros(n, dtype=np.float64)

    for idx in range(1, n):
        tr[idx] = max(h[idx] - l[idx], abs(h[idx] - c[idx - 1]), abs(l[idx] - c[idx - 1]))
        up_move = h[idx] - h[idx - 1]
        down_move = l[idx - 1] - l[idx]
        pdm[idx] = up_move if (up_move > down_move and up_move > 0.0) else 0.0
        mdm[idx] = down_move if (down_move > up_move and down_move > 0.0) else 0.0

    sm_tr = float(np.sum(tr[1 : period + 1]))
    sm_pdm = float(np.sum(pdm[1 : period + 1]))
    sm_mdm = float(np.sum(mdm[1 : period + 1]))

    dx = np.full(n, np.nan, dtype=np.float64)

    for idx in range(period, n):
        if idx > period:
            sm_tr = sm_tr - (sm_tr / period) + tr[idx]
            sm_pdm = sm_pdm - (sm_pdm / period) + pdm[idx]
            sm_mdm = sm_mdm - (sm_mdm / period) + mdm[idx]

        eps = 1e-15
        if sm_tr <= eps:
            plus_di = 0.0
            minus_di = 0.0
        else:
            plus_di = 100.0 * (sm_pdm / sm_tr)
            minus_di = 100.0 * (sm_mdm / sm_tr)

        pdi_arr[idx] = plus_di
        mdi_arr[idx] = minus_di
        di_sum = plus_di + minus_di
        dx[idx] = 0.0 if di_sum <= eps else (100.0 * abs(plus_di - minus_di) / di_sum)

    first_adx_idx = 2 * period - 1
    if n > first_adx_idx:
        adx_arr[first_adx_idx] = float(np.mean(dx[period : first_adx_idx + 1]))
        for idx in range(first_adx_idx + 1, n):
            adx_arr[idx] = ((adx_arr[idx - 1] * (period - 1)) + dx[idx]) / period

    return AdxSeries(
        adx=series_to_decimals(adx_arr),
        plus_di=series_to_decimals(pdi_arr),
        minus_di=series_to_decimals(mdi_arr),
    )
