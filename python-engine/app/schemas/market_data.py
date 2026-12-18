"""Pydantic v2 market-data schemas aligned with Java backend DTO contracts."""

from __future__ import annotations

from datetime import datetime, timezone
from decimal import Decimal
from enum import StrEnum
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator


class ApprovedInstrument(StrEnum):
    """Delta Exchange India perpetual contracts exclusively approved across AlgoForge."""

    BTCUSD = "BTCUSD"
    ETHUSD = "ETHUSD"
    PAXGUSD = "PAXGUSD"


_INSTRUMENT_ALIASES: dict[str, ApprovedInstrument] = {
    "BTCUSD": ApprovedInstrument.BTCUSD,
    "BTC": ApprovedInstrument.BTCUSD,
    "ETHUSD": ApprovedInstrument.ETHUSD,
    "ETH": ApprovedInstrument.ETHUSD,
    "PAXGUSD": ApprovedInstrument.PAXGUSD,
    "PAXG": ApprovedInstrument.PAXGUSD,
}

_CANONICAL_SYMBOL_MAP: dict[ApprovedInstrument, str] = {
    ApprovedInstrument.BTCUSD: "BTC",
    ApprovedInstrument.ETHUSD: "ETH",
    ApprovedInstrument.PAXGUSD: "PAXG",
}

_DELTA_PRODUCT_ID_MAP: dict[ApprovedInstrument, int] = {
    ApprovedInstrument.BTCUSD: 27,
    ApprovedInstrument.ETHUSD: 3136,
    ApprovedInstrument.PAXGUSD: 123006,
}


def resolve_approved_instrument(raw_symbol: str) -> ApprovedInstrument:
    """Resolves either Delta symbol (BTCUSD) or canonical symbol (BTC) to approved enum."""
    key = raw_symbol.strip().upper()
    if key not in _INSTRUMENT_ALIASES:
        raise ValueError(
            f"Unsupported instrument '{raw_symbol}'. Only BTCUSD (BTC), ETHUSD (ETH), and PAXGUSD (PAXG) are permitted."
        )
    return _INSTRUMENT_ALIASES[key]


def to_canonical_symbol(instrument: ApprovedInstrument) -> str:
    return _CANONICAL_SYMBOL_MAP[instrument]


def to_delta_product_id(instrument: ApprovedInstrument) -> int:
    return _DELTA_PRODUCT_ID_MAP[instrument]


class Timeframe(StrEnum):
    """Approved historical and signal evaluation timeframes matching V3/V4/V14/V15 enums."""

    M1 = "1m"
    M5 = "5m"
    M15 = "15m"
    M30 = "30m"
    H1 = "1h"
    H4 = "4h"
    D1 = "1d"

    @property
    def duration_seconds(self) -> int:
        return _TIMEFRAME_SECONDS[self]


_TIMEFRAME_SECONDS: dict[Timeframe, int] = {
    Timeframe.M1: 60,
    Timeframe.M5: 300,
    Timeframe.M15: 900,
    Timeframe.M30: 1800,
    Timeframe.H1: 3600,
    Timeframe.H4: 14400,
    Timeframe.D1: 86400,
}


class CandleQualityFlag(StrEnum):
    CLEAN = "CLEAN"
    INTERPOLATED_DISABLED_GAP = "INTERPOLATED_DISABLED_GAP"
    SUSPECT = "SUSPECT"


class MarketDataQualityStatus(StrEnum):
    VALID = "VALID"
    INSUFFICIENT_DATA = "INSUFFICIENT_DATA"
    INVALID_DATA = "INVALID_DATA"
    STALE_DATA = "STALE_DATA"
    DATA_UNAVAILABLE = "DATA_UNAVAILABLE"


class RawCandleInput(BaseModel):
    """
    Raw candle payload aligned with Java's MarketCandleResponse / HistoricalCandleResponse.
    Numeric validation, OHLC invariants, duplicate checks, and gap checks happen in
    MarketDataQualityValidator so the engine fails closed with explicit diagnostic reports.
    """

    model_config = ConfigDict(extra="ignore")

    symbol: str | None = None
    exchangeSymbol: str | None = None
    timeframe: str | None = None
    openTimeUtc: datetime
    closeTimeUtc: datetime
    open: Decimal
    high: Decimal
    low: Decimal
    close: Decimal
    volume: Decimal = Decimal("0")
    closed: bool = True
    qualityFlag: CandleQualityFlag = CandleQualityFlag.CLEAN
    source: str | None = None

    @field_validator("openTimeUtc", "closeTimeUtc")
    @classmethod
    def require_timezone_aware_utc(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("Candle timestamps must include an explicit UTC timezone offset.")
        return value.astimezone(timezone.utc)


class NormalizedCandle(BaseModel):
    """Validated closed or bounded-open candle normalized to UTC with exact Decimal prices."""

    model_config = ConfigDict(frozen=True)

    instrument: ApprovedInstrument
    canonicalSymbol: str
    timeframe: Timeframe
    openTimeUtc: datetime
    closeTimeUtc: datetime
    open: Decimal
    high: Decimal
    low: Decimal
    close: Decimal
    volume: Decimal
    closed: bool
    qualityFlag: CandleQualityFlag
    source: str


class TickerSnapshot(BaseModel):
    """Read-only ticker snapshot matching Java's MarketTickerResponse DTO."""

    model_config = ConfigDict(extra="ignore")

    symbol: str
    exchangeSymbol: str | None = None
    lastPrice: Decimal | None = None
    markPrice: Decimal | None = None
    spotPrice: Decimal | None = None
    bestBid: Decimal | None = None
    bestAsk: Decimal | None = None
    exchangeTimestampUtc: datetime | None = None
    ingestedAtUtc: datetime | None = None
    source: str | None = None
    connectionState: str | None = None
    feedState: str | None = None
    stale: bool = False

    @field_validator("exchangeTimestampUtc", "ingestedAtUtc")
    @classmethod
    def normalize_optional_utc(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("Ticker timestamps must include an explicit UTC timezone offset.")
        return value.astimezone(timezone.utc)


class DataQualitySummary(BaseModel):
    """Explicit market-data verification and freshness report attached to every API response."""

    status: MarketDataQualityStatus
    dataSource: Literal["INLINE", "JAVA_API"]
    upstreamSources: list[str] = Field(default_factory=list)
    totalBarsReceived: int = 0
    validClosedBarsCount: int = 0
    incompleteBarsExcluded: int = 0
    duplicateCount: int = 0
    outOfOrderCount: int = 0
    missingIntervalCount: int = 0
    invalidOhlcCount: int = 0
    suspectBarsCount: int = 0
    stale: bool = False
    latestClosedCandleOpenUtc: datetime | None = None
    latestClosedCandleCloseUtc: datetime | None = None
    tickerTimestampUtc: datetime | None = None
    tickerFeedState: str | None = None
    issues: list[str] = Field(default_factory=list)
