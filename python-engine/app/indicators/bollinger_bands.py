"""Bollinger Bands indicator using trailing SMA and population standard deviation."""

from __future__ import annotations

from collections.abc import Sequence
from dataclasses import dataclass
from decimal import Decimal

import numpy as np
import pandas as pd

from app.indicators.utils import series_to_decimals, to_float_array


@dataclass(frozen=True, slots=True)
class BollingerBandsSeries:
    upper: list[Decimal | None]
    middle: list[Decimal | None]
    lower: list[Decimal | None]
    bandwidth: list[Decimal | None]
    percent_b: list[Decimal | None]


def compute_bollinger_bands(
    closes: Sequence[Decimal],
    period: int = 20,
    std_dev: Decimal = Decimal("2.0"),
) -> BollingerBandsSeries:
    """
    Computes Bollinger Bands (default period 20, 2.0 standard deviations).

    Method:
    - ``middle`` is the trailing ``period`` SMA.
    - ``std`` is the trailing ``period`` population standard deviation (``ddof=0``), consistent
      with institutional TA packages and TradingView defaults.
    - ``upper = middle + k * std``, ``lower = middle - k * std``.
    - Zero-width bands guard ``percent_b`` to ``0.5`` (midpoint) and ``bandwidth`` to ``0``.
    """
    if period < 2:
        raise ValueError(f"Bollinger Bands period must be >= 2, got {period}.")
    k = float(std_dev)
    if k <= 0.0:
        raise ValueError(f"Bollinger Bands std_dev multiplier must be > 0, got {std_dev}.")

    n = len(closes)
    empty = [None] * n
    if n < period:
        return BollingerBandsSeries(empty.copy(), empty.copy(), empty.copy(), empty.copy(), empty.copy())

    arr = to_float_array(closes, field_name="bb_close")
    s = pd.Series(arr, dtype="float64")
    mid = s.rolling(window=period, min_periods=period).mean().to_numpy(dtype=np.float64)
    std = s.rolling(window=period, min_periods=period).std(ddof=0).to_numpy(dtype=np.float64)

    upper = mid + k * std
    lower = mid - k * std

    bandwidth = np.full(n, np.nan, dtype=np.float64)
    percent_b = np.full(n, np.nan, dtype=np.float64)

    eps = 1e-15
    for idx in range(period - 1, n):
        band_width_abs = upper[idx] - lower[idx]
        bandwidth[idx] = 0.0 if abs(mid[idx]) <= eps else (band_width_abs / mid[idx])
        percent_b[idx] = 0.5 if abs(band_width_abs) <= eps else ((arr[idx] - lower[idx]) / band_width_abs)

    return BollingerBandsSeries(
        upper=series_to_decimals(upper),
        middle=series_to_decimals(mid),
        lower=series_to_decimals(lower),
        bandwidth=series_to_decimals(bandwidth),
        percent_b=series_to_decimals(percent_b),
    )
