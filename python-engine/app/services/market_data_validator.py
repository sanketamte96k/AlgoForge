"""
Market-data integrity validator enforcing strict closed-candle, OHLCV consistency,
chronological ordering, duplicate, gap, quality-flag, and freshness guards.
Never interpolates or fabricates missing bars.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from decimal import Decimal
from typing import Literal

from app.config import Settings
from app.schemas.market_data import (
    ApprovedInstrument,
    CandleQualityFlag,
    DataQualitySummary,
    MarketDataQualityStatus,
    NormalizedCandle,
    RawCandleInput,
    TickerSnapshot,
    Timeframe,
    resolve_approved_instrument,
    to_canonical_symbol,
)


@dataclass(frozen=True, slots=True)
class MarketDataValidationResult:
    candles: list[NormalizedCandle]
    quality: DataQualitySummary

    @property
    def is_valid_for_evaluation(self) -> bool:
        return self.quality.status == MarketDataQualityStatus.VALID and len(self.candles) > 0


class MarketDataQualityValidator:
    """Validates normalized market-data series strictly; fails closed on corrupted or stale feeds."""

    def __init__(self, settings: Settings) -> None:
        self._settings = settings

    def validate(
        self,
        *,
        instrument: ApprovedInstrument,
        timeframe: Timeframe,
        raw_candles: list[RawCandleInput],
        data_source: Literal["INLINE", "JAVA_API"],
        ticker: TickerSnapshot | None = None,
        allow_incomplete_candles: bool = False,
        enforce_freshness: bool = True,
        evaluation_timestamp_utc: datetime | None = None,
        max_staleness_seconds: int | None = None,
    ) -> MarketDataValidationResult:
        eval_utc = (evaluation_timestamp_utc or datetime.now(timezone.utc)).astimezone(timezone.utc)
        canonical_symbol = to_canonical_symbol(instrument)
        step = timedelta(seconds=timeframe.duration_seconds)

        issues: list[str] = []
        sources: list[str] = []
        out_of_order = 0
        duplicates = 0
        missing_intervals = 0
        invalid_ohlc = 0
        suspect_bars = 0
        incomplete_excluded = 0

        total_received = len(raw_candles)
        if total_received > self._settings.max_candles_per_request:
            issues.append(
                f"Input candle count {total_received} exceeds max_candles_per_request={self._settings.max_candles_per_request}."
            )
            return MarketDataValidationResult(
                candles=[],
                quality=DataQualitySummary(
                    status=MarketDataQualityStatus.INVALID_DATA,
                    dataSource=data_source,
                    totalBarsReceived=total_received,
                    issues=issues,
                ),
            )

        if total_received == 0:
            issues.append("No historical candles supplied for evaluation.")
            return MarketDataValidationResult(
                candles=[],
                quality=DataQualitySummary(
                    status=MarketDataQualityStatus.INSUFFICIENT_DATA,
                    dataSource=data_source,
                    totalBarsReceived=0,
                    tickerTimestampUtc=ticker.exchangeTimestampUtc if ticker else None,
                    tickerFeedState=ticker.feedState if ticker else None,
                    issues=issues,
                ),
            )

        # Track seen timestamps & chronological ordering while safely handling trailing incomplete bars.
        accepted: list[NormalizedCandle] = []
        seen_open_times: set[datetime] = set()
        saw_trailing_incomplete = False

        for idx, raw in enumerate(raw_candles):
            if raw.source and raw.source not in sources:
                sources.append(raw.source)

            if raw.symbol:
                try:
                    raw_inst = resolve_approved_instrument(raw.symbol)
                    if raw_inst != instrument:
                        invalid_ohlc += 1
                        issues.append(f"Candle[{idx}] symbol '{raw.symbol}' mismatches '{instrument.value}'.")
                except ValueError as exc:
                    invalid_ohlc += 1
                    issues.append(f"Candle[{idx}] invalid symbol: {exc}")

            if raw.timeframe and raw.timeframe.strip().lower() != timeframe.value:
                invalid_ohlc += 1
                issues.append(f"Candle[{idx}] timeframe '{raw.timeframe}' mismatches '{timeframe.value}'.")

            is_bar_closed = raw.closed and raw.closeTimeUtc <= eval_utc
            if not is_bar_closed:
                if not allow_incomplete_candles:
                    # Only trailing unclosed live bar(s) can be excluded safely; mid-series unclosed is invalid.
                    if idx < total_received - 1 and any(c.closed and c.closeTimeUtc <= eval_utc for c in raw_candles[idx + 1 :]):
                        invalid_ohlc += 1
                        issues.append(
                            f"Mid-series incomplete candle at {raw.openTimeUtc.isoformat()} before later closed bars."
                        )
                    else:
                        incomplete_excluded += 1
                        saw_trailing_incomplete = True
                    continue

            if saw_trailing_incomplete and not allow_incomplete_candles:
                invalid_ohlc += 1
                issues.append(f"Unexpected closed bar after trailing incomplete candle at index {idx}.")

            if raw.qualityFlag != CandleQualityFlag.CLEAN:
                suspect_bars += 1
                issues.append(
                    f"Candle at {raw.openTimeUtc.isoformat()} has non-clean qualityFlag={raw.qualityFlag.value}."
                )

            if not self._validate_ohlc_and_alignment(raw, timeframe.duration_seconds, step, idx, issues):
                invalid_ohlc += 1

            if raw.openTimeUtc in seen_open_times:
                duplicates += 1
                issues.append(f"Duplicate candle openTimeUtc detected: {raw.openTimeUtc.isoformat()}.")
                continue
            seen_open_times.add(raw.openTimeUtc)

            if accepted:
                prev = accepted[-1]
                if raw.openTimeUtc < prev.openTimeUtc:
                    out_of_order += 1
                    issues.append(
                        f"Out-of-order candle {raw.openTimeUtc.isoformat()} after {prev.openTimeUtc.isoformat()}."
                    )
                elif raw.openTimeUtc - prev.openTimeUtc != step:
                    gap_bars = int((raw.openTimeUtc - prev.openTimeUtc).total_seconds() // step.total_seconds()) - 1
                    missing_intervals += max(1, gap_bars)
                    issues.append(
                        f"Missing interval detected between {prev.openTimeUtc.isoformat()} and {raw.openTimeUtc.isoformat()}."
                    )

            accepted.append(
                NormalizedCandle(
                    instrument=instrument,
                    canonicalSymbol=canonical_symbol,
                    timeframe=timeframe,
                    openTimeUtc=raw.openTimeUtc,
                    closeTimeUtc=raw.closeTimeUtc,
                    open=raw.open,
                    high=raw.high,
                    low=raw.low,
                    close=raw.close,
                    volume=raw.volume,
                    closed=is_bar_closed,
                    qualityFlag=raw.qualityFlag,
                    source=raw.source or data_source,
                )
            )

        # Freshness validation
        is_stale = False
        if ticker is not None:
            if ticker.stale:
                is_stale = True
                issues.append("Live ticker snapshot is flagged stale.")
            if ticker.feedState and ticker.feedState.upper() in {"DISCONNECTED", "STALE", "UNAVAILABLE"}:
                is_stale = True
                issues.append(f"Live ticker feedState is {ticker.feedState}.")
            if enforce_freshness and ticker.exchangeTimestampUtc is not None:
                stale_limit = max_staleness_seconds or max(
                    timeframe.duration_seconds * self._settings.stale_candle_multiplier,
                    self._settings.min_stale_threshold_seconds,
                )
                age_sec = (eval_utc - ticker.exchangeTimestampUtc).total_seconds()
                if age_sec > stale_limit:
                    is_stale = True
                    issues.append(
                        f"Ticker snapshot age {int(age_sec)}s exceeds threshold {stale_limit}s."
                    )

        if enforce_freshness and accepted:
            latest_close = accepted[-1].closeTimeUtc
            stale_limit = max_staleness_seconds or max(
                timeframe.duration_seconds * self._settings.stale_candle_multiplier,
                self._settings.min_stale_threshold_seconds,
            )
            candle_age = (eval_utc - latest_close).total_seconds()
            if candle_age > stale_limit:
                is_stale = True
                issues.append(
                    f"Latest closed candle age {int(candle_age)}s exceeds freshness threshold {stale_limit}s."
                )

        has_structural_corruption = (
            duplicates > 0 or out_of_order > 0 or missing_intervals > 0 or invalid_ohlc > 0 or suspect_bars > 0
        )

        if has_structural_corruption:
            status = MarketDataQualityStatus.INVALID_DATA
        elif not accepted:
            status = MarketDataQualityStatus.INSUFFICIENT_DATA
            issues.append("Zero closed valid candles remain after excluding incomplete candles.")
        elif is_stale:
            status = MarketDataQualityStatus.STALE_DATA
        else:
            status = MarketDataQualityStatus.VALID

        return MarketDataValidationResult(
            candles=accepted,
            quality=DataQualitySummary(
                status=status,
                dataSource=data_source,
                upstreamSources=sources,
                totalBarsReceived=total_received,
                validClosedBarsCount=len(accepted),
                incompleteBarsExcluded=incomplete_excluded,
                duplicateCount=duplicates,
                outOfOrderCount=out_of_order,
                missingIntervalCount=missing_intervals,
                invalidOhlcCount=invalid_ohlc,
                suspectBarsCount=suspect_bars,
                stale=is_stale,
                latestClosedCandleOpenUtc=accepted[-1].openTimeUtc if accepted else None,
                latestClosedCandleCloseUtc=accepted[-1].closeTimeUtc if accepted else None,
                tickerTimestampUtc=ticker.exchangeTimestampUtc if ticker else None,
                tickerFeedState=ticker.feedState if ticker else None,
                issues=issues[:50],
            ),
        )

    @staticmethod
    def _validate_ohlc_and_alignment(
        raw: RawCandleInput,
        step_seconds: int,
        step_delta: timedelta,
        idx: int,
        issues: list[str],
    ) -> bool:
        valid = True
        zero = Decimal("0")
        if raw.open <= zero or raw.high <= zero or raw.low <= zero or raw.close <= zero:
            issues.append(f"Candle[{idx}] OHLC prices must be strictly positive.")
            valid = False
        if raw.volume < zero:
            issues.append(f"Candle[{idx}] volume cannot be negative.")
            valid = False
        if raw.high < raw.low or raw.high < raw.open or raw.high < raw.close:
            issues.append(f"Candle[{idx}] high violates high >= max(open, close, low).")
            valid = False
        if raw.low > raw.open or raw.low > raw.close:
            issues.append(f"Candle[{idx}] low violates low <= min(open, close).")
            valid = False
        epoch_sec = int(raw.openTimeUtc.timestamp())
        if raw.openTimeUtc.microsecond != 0 or epoch_sec % step_seconds != 0:
            issues.append(f"Candle[{idx}] openTimeUtc {raw.openTimeUtc.isoformat()} is not aligned to {step_seconds}s.")
            valid = False
        if raw.closeTimeUtc - raw.openTimeUtc != step_delta:
            issues.append(f"Candle[{idx}] closeTimeUtc - openTimeUtc does not match timeframe duration.")
            valid = False
        return valid
