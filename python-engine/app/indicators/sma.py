"""Simple Moving Average (SMA) indicator implemented via rolling closed-bar mean."""

from __future__ import annotations

from collections.abc import Sequence
from decimal import Decimal

import numpy as np
import pandas as pd

from app.indicators.utils import series_to_decimals, to_float_array


def compute_sma(values: Sequence[Decimal], period: int) -> list[Decimal | None]:
    """
    Computes Simple Moving Average (SMA) over trailing ``period`` closed observations.

    Indices ``0 .. period - 2`` return ``None`` during warm-up.
    """
    if period < 1:
        raise ValueError(f"SMA period must be >= 1, got {period}.")
    n = len(values)
    if n < period:
        return [None] * n

    arr = to_float_array(values, field_name="sma_source")
    rolled = pd.Series(arr, dtype="float64").rolling(window=period, min_periods=period).mean()
    return series_to_decimals(rolled.to_numpy(dtype=np.float64))
