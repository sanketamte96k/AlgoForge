"""Shared deterministic market-data fixtures for python-engine unit and API tests."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from decimal import Decimal

from app.schemas.market_data import (
    ApprovedInstrument,
    CandleQualityFlag,
    NormalizedCandle,
    RawCandleInput,
    Timeframe,
    to_canonical_symbol,
)


def make_raw_candles(
    *,
    closes: list[Decimal],
    symbol: str = "BTC",
    timeframe: Timeframe = Timeframe.H1,
    start_utc: datetime = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc),
    volumes: list[Decimal] | None = None,
    spread: Decimal = Decimal("20"),
    close_last_bar: bool = True,
    source: str = "DELTA_INDIA_REST",
) -> list[RawCandleInput]:
    step = timedelta(seconds=timeframe.duration_seconds)
    items: list[RawCandleInput] = []
    for idx, close in enumerate(closes):
        open_t = start_utc + idx * step
        close_t = open_t + step
        prev_close = closes[idx - 1] if idx > 0 else close
        open_p = prev_close
        high_p = max(open_p, close) + spread
        low_p = max(Decimal("0.01"), min(open_p, close) - spread)
        vol = volumes[idx] if volumes is not None else Decimal("100")
        is_closed = True if (idx < len(closes) - 1 or close_last_bar) else False
        items.append(
            RawCandleInput(
                symbol=symbol,
                exchangeSymbol=f"{symbol}USD" if not symbol.endswith("USD") else symbol,
                timeframe=timeframe.value,
                openTimeUtc=open_t,
                closeTimeUtc=close_t,
                open=open_p,
                high=high_p,
                low=low_p,
                close=close,
                volume=vol,
                closed=is_closed,
                qualityFlag=CandleQualityFlag.CLEAN,
                source=source,
            )
        )
    return items


def to_normalized(
    raw_items: list[RawCandleInput],
    *,
    instrument: ApprovedInstrument = ApprovedInstrument.BTCUSD,
    timeframe: Timeframe = Timeframe.H1,
) -> list[NormalizedCandle]:
    canonical = to_canonical_symbol(instrument)
    return [
        NormalizedCandle(
            instrument=instrument,
            canonicalSymbol=canonical,
            timeframe=timeframe,
            openTimeUtc=r.openTimeUtc,
            closeTimeUtc=r.closeTimeUtc,
            open=r.open,
            high=r.high,
            low=r.low,
            close=r.close,
            volume=r.volume,
            closed=r.closed,
            qualityFlag=r.qualityFlag,
            source=r.source or "INLINE",
        )
        for r in raw_items
    ]
