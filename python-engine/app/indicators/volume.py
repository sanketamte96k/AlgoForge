"""Relative Volume (RVOL) indicator against strictly prior closed-bar volume baseline."""

from __future__ import annotations

from collections.abc import Sequence
from decimal import Decimal

import numpy as np

from app.indicators.utils import series_to_decimals, to_float_array


def compute_rvol(volumes: Sequence[Decimal], period: int = 20) -> list[Decimal | None]:
    """
    Computes Relative Volume (``volume[t] / mean(volume[t - period : t])``).

    Look-ahead & zero-volume behavior:
    - Uses strictly the preceding ``period`` bars (indices ``t - period .. t - 1``) for the
      baseline average so bar ``t``'s own spike never distorts its reference baseline.
    - Requires ``period + 1`` bars before the first value appears at index ``period``.
    - If the baseline mean volume is 0, returns ``None`` for bar ``t`` to avoid fabricated ratios.
    """
    if period < 2:
        raise ValueError(f"RVOL period must be >= 2, got {period}.")
    n = len(volumes)
    out = np.full(n, np.nan, dtype=np.float64)
    if n < period + 1:
        return series_to_decimals(out)

    arr = to_float_array(volumes, field_name="rvol_volume")
    eps = 1e-15
    for idx in range(period, n):
        baseline = float(np.mean(arr[idx - period : idx]))
        if baseline > eps:
            out[idx] = arr[idx] / baseline
    return series_to_decimals(out)
