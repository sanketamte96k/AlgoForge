"""Unit tests for all 8 quantitative indicators against reference fixtures & edge cases."""

from __future__ import annotations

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


def test_sma_and_ema_reference_values_and_warmup() -> None:
    prices = [Decimal(str(x)) for x in [10, 11, 12, 13, 14, 15]]

    sma_3 = compute_sma(prices, 3)
    assert sma_3[:2] == [None, None]
    assert sma_3[2] == Decimal("11.00000000")
    assert sma_3[3] == Decimal("12.00000000")
    assert sma_3[5] == Decimal("14.00000000")

    # EMA(3): alpha = 2/(3+1) = 0.5
    # seed[2] = mean(10,11,12) = 11.0
    # ema[3] = 0.5*13 + 0.5*11 = 12.0
    # ema[4] = 0.5*14 + 0.5*12 = 13.0
    # ema[5] = 0.5*15 + 0.5*13 = 14.0
    ema_3 = compute_ema(prices, 3)
    assert ema_3[:2] == [None, None]
    assert ema_3[2] == Decimal("11.00000000")
    assert ema_3[3] == Decimal("12.00000000")
    assert ema_3[4] == Decimal("13.00000000")
    assert ema_3[5] == Decimal("14.00000000")

    # Supported periods 20, 50, 200 respect warm-up on insufficient history
    assert all(v is None for v in compute_ema(prices, 20))
    assert all(v is None for v in compute_ema(prices, 50))
    assert all(v is None for v in compute_sma(prices, 200))

    # Sufficient 200-bar history produces SMA(200) on last bar only
    long_series = [Decimal(str(100 + i)) for i in range(200)]
    sma_200 = compute_sma(long_series, 200)
    assert all(v is None for v in sma_200[:-1])
    assert sma_200[-1] == Decimal("199.50000000")


def test_rsi_wilder_reference_and_edge_cases() -> None:
    # 1. Pure monotonic uptrend -> RSI = 100
    up = [Decimal(str(100 + i)) for i in range(15)]
    rsi_up = compute_rsi(up, 14)
    assert all(v is None for v in rsi_up[:14])
    assert rsi_up[14] == Decimal("100.00000000")

    # 2. Pure monotonic downtrend -> RSI = 0
    down = [Decimal(str(200 - i)) for i in range(15)]
    rsi_down = compute_rsi(down, 14)
    assert rsi_down[14] == Decimal("0.00000000")

    # 3. Completely flat closes -> RSI = 50
    flat = [Decimal("100")] * 15
    assert compute_rsi(flat, 14)[14] == Decimal("50.00000000")

    # 4. Mixed gain/loss Wilder reference check for period=3:
    # closes: [10, 12, 11, 13, 12] -> diffs: [+2, -1, +2, -1]
    # at idx=3 (first 3 diffs +2,-1,+2): avg_gain = 4/3, avg_loss = 1/3 -> RS = 4 -> RSI = 80
    # at idx=4 (diff=-1): avg_gain = (4/3*2 + 0)/3 = 8/9, avg_loss = (1/3*2 + 1)/3 = 5/9
    # -> RS = 8/5 = 1.6 -> RSI = 100 - 100/2.6 = 61.53846154
    mixed = [Decimal("10"), Decimal("12"), Decimal("11"), Decimal("13"), Decimal("12")]
    rsi_3 = compute_rsi(mixed, 3)
    assert rsi_3[:3] == [None, None, None]
    assert rsi_3[3] == Decimal("80.00000000")
    assert rsi_3[4] == Decimal("61.53846154")


def test_atr_and_adx_reference_and_zero_tr_guards() -> None:
    # 5-bar fixture for ATR(3):
    # idx 1..3 TRs = [5, 7, 3] -> initial ATR[3] = 5.0
    # idx 4: max(120-112=8, |120-110|=10, |112-110|=2) = 10 -> ATR[4] = (5*2 + 10)/3 = 6.66666667
    highs = [Decimal("100"), Decimal("105"), Decimal("110"), Decimal("111"), Decimal("120")]
    lows = [Decimal("98"), Decimal("101"), Decimal("103"), Decimal("108"), Decimal("112")]
    closes = [Decimal("100"), Decimal("104"), Decimal("109"), Decimal("110"), Decimal("119")]

    atr_3 = compute_atr(highs, lows, closes, 3)
    assert atr_3[:3] == [None, None, None]
    assert atr_3[3] == Decimal("5.00000000")
    assert atr_3[4] == Decimal("6.66666667")

    # Strong clean uptrend for ADX(14): requires >= 28 bars; +DI > -DI and ADX high
    n = 35
    u_highs = [Decimal(str(102 + 2 * i)) for i in range(n)]
    u_lows = [Decimal(str(99 + 2 * i)) for i in range(n)]
    u_closes = [Decimal(str(101 + 2 * i)) for i in range(n)]
    adx_res = compute_adx(u_highs, u_lows, u_closes, 14)
    assert adx_res.adx[26] is None
    assert adx_res.adx[27] is not None
    assert adx_res.plus_di[-1] is not None and adx_res.minus_di[-1] is not None
    assert adx_res.plus_di[-1] > adx_res.minus_di[-1]
    assert adx_res.adx[-1] == Decimal("100.00000000")

    # Zero true range (flat H=L=C) must not divide by zero
    flat = [Decimal("100")] * 30
    adx_flat = compute_adx(flat, flat, flat, 14)
    assert adx_flat.plus_di[-1] == Decimal("0.00000000")
    assert adx_flat.minus_di[-1] == Decimal("0.00000000")
    assert adx_flat.adx[-1] == Decimal("0.00000000")


def test_bollinger_bands_rvol_and_swing_levels() -> None:
    # Bollinger(3, k=2): closes [10, 12, 14] -> mid=12, std=sqrt(((4+0+4)/3))=sqrt(8/3)=1.632993161855
    closes = [Decimal("10"), Decimal("12"), Decimal("14"), Decimal("12")]
    bb = compute_bollinger_bands(closes, period=3, std_dev=Decimal("2.0"))
    assert bb.middle[:2] == [None, None]
    assert bb.middle[2] == Decimal("12.00000000")
    assert bb.upper[2] == Decimal("15.26598632")
    assert bb.lower[2] == Decimal("8.73401368")

    # Zero-std band edge case -> percent_b = 0.5, bandwidth = 0
    bb_flat = compute_bollinger_bands([Decimal("50")] * 4, period=3, std_dev=Decimal("2.0"))
    assert bb_flat.upper[-1] == Decimal("50.00000000")
    assert bb_flat.lower[-1] == Decimal("50.00000000")
    assert bb_flat.bandwidth[-1] == Decimal("0.00000000")
    assert bb_flat.percent_b[-1] == Decimal("0.50000000")

    # RVOL(3): volumes [10, 20, 30, 60] -> baseline mean for idx=3 is mean(10,20,30)=20 -> 60/20 = 3.0
    rvol = compute_rvol([Decimal("10"), Decimal("20"), Decimal("30"), Decimal("60")], period=3)
    assert rvol[:3] == [None, None, None]
    assert rvol[3] == Decimal("3.00000000")

    # Zero-volume baseline returns None instead of dividing by zero
    rvol_zero = compute_rvol([Decimal("0"), Decimal("0"), Decimal("0"), Decimal("50")], period=3)
    assert rvol_zero[3] is None

    # Swing levels(3): uses strictly prior 3 bars [t-3..t-1]
    highs = [Decimal("105"), Decimal("110"), Decimal("108"), Decimal("150")]
    lows = [Decimal("95"), Decimal("92"), Decimal("97"), Decimal("80")]
    swing = compute_swing_levels(highs, lows, period=3)
    assert swing.swing_high[:3] == [None, None, None]
    # Bar 3 checks strictly bars 0..2 -> high=110, low=92 (NOT bar 3's 150/80!)
    assert swing.swing_high[3] == Decimal("110.00000000")
    assert swing.swing_low[3] == Decimal("92.00000000")
