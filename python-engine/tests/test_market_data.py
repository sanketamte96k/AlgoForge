"""Unit tests for JavaMarketDataClient and MarketDataQualityValidator fail-closed behavior."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from decimal import Decimal

import httpx
import pytest

from app.config import Settings
from app.schemas.market_data import (
    ApprovedInstrument,
    CandleQualityFlag,
    MarketDataQualityStatus,
    RawCandleInput,
    TickerSnapshot,
    Timeframe,
    resolve_approved_instrument,
)
from app.services.exceptions import JavaMarketDataUnavailableError
from app.services.market_data_client import JavaMarketDataClient
from app.services.market_data_validator import MarketDataQualityValidator
from tests.conftest import make_raw_candles


def _default_settings() -> Settings:
    return Settings(
        java_backend_base_url="http://127.0.0.1:8080",
        java_backend_timeout_seconds=2.0,
        max_candles_per_request=4000,
        stale_candle_multiplier=3,
        min_stale_threshold_seconds=120,
        live_trading_enabled=False,
    )


def test_validator_accepts_valid_series_and_excludes_trailing_incomplete_candle() -> None:
    validator = MarketDataQualityValidator(_default_settings())
    t0 = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    closes = [Decimal("85000"), Decimal("85100"), Decimal("85200"), Decimal("85999")]
    raw = make_raw_candles(closes=closes, symbol="BTC", timeframe=Timeframe.H1, start_utc=t0, close_last_bar=False)

    # Evaluate right after bar 2 closed (03:00Z), while bar 3 (03:00..04:00Z) is still open
    eval_utc = datetime(2026, 3, 1, 3, 15, tzinfo=timezone.utc)
    res = validator.validate(
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.H1,
        raw_candles=raw,
        data_source="INLINE",
        allow_incomplete_candles=False,
        enforce_freshness=True,
        evaluation_timestamp_utc=eval_utc,
    )

    assert res.is_valid_for_evaluation
    assert res.quality.status == MarketDataQualityStatus.VALID
    assert res.quality.validClosedBarsCount == 3
    assert res.quality.incompleteBarsExcluded == 1
    assert res.candles[-1].close == Decimal("85200")


def test_validator_fails_closed_on_duplicates_gaps_out_of_order_invalid_ohlc_suspect_and_stale() -> None:
    validator = MarketDataQualityValidator(_default_settings())
    t0 = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    base = make_raw_candles(
        closes=[Decimal("3000"), Decimal("3010"), Decimal("3020")],
        symbol="ETH",
        timeframe=Timeframe.H1,
        start_utc=t0,
    )
    eval_fresh = datetime(2026, 3, 1, 3, 5, tzinfo=timezone.utc)

    # 1. Duplicate openTimeUtc
    dup = [base[0], base[1], base[1]]
    dup_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=dup,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_fresh,
    )
    assert not dup_res.is_valid_for_evaluation
    assert dup_res.quality.status == MarketDataQualityStatus.INVALID_DATA
    assert dup_res.quality.duplicateCount == 1

    # 2. Missing interval gap (bar 0 then bar 2 -> bar 1 skipped)
    gapped = [base[0], base[2]]
    gap_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=gapped,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_fresh,
    )
    assert gap_res.quality.status == MarketDataQualityStatus.INVALID_DATA
    assert gap_res.quality.missingIntervalCount == 1

    # 3. Out-of-order candles
    ooo = [base[0], base[2], base[1]]
    ooo_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=ooo,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_fresh,
    )
    assert ooo_res.quality.status == MarketDataQualityStatus.INVALID_DATA
    assert ooo_res.quality.outOfOrderCount >= 1

    # 4. Invalid OHLC (high < close)
    bad_bar = base[1].model_copy(update={"high": Decimal("2900")})
    ohlc_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=[base[0], bad_bar],
        data_source="INLINE",
        evaluation_timestamp_utc=eval_fresh,
    )
    assert ohlc_res.quality.status == MarketDataQualityStatus.INVALID_DATA
    assert ohlc_res.quality.invalidOhlcCount >= 1

    # 5. SUSPECT quality flag rejected
    suspect_bar = base[1].model_copy(update={"qualityFlag": CandleQualityFlag.SUSPECT})
    suspect_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=[base[0], suspect_bar],
        data_source="INLINE",
        evaluation_timestamp_utc=eval_fresh,
    )
    assert suspect_res.quality.status == MarketDataQualityStatus.INVALID_DATA
    assert suspect_res.quality.suspectBarsCount == 1

    # 6. Stale candle age & stale ticker flagged
    stale_eval = datetime(2026, 3, 2, 12, 0, tzinfo=timezone.utc)
    stale_res = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=base,
        data_source="INLINE",
        ticker=TickerSnapshot(symbol="ETH", feedState="STALE", stale=True),
        enforce_freshness=True,
        evaluation_timestamp_utc=stale_eval,
    )
    assert stale_res.quality.status == MarketDataQualityStatus.STALE_DATA
    assert stale_res.quality.stale is True


def test_supported_instruments_rejects_unknown_symbols() -> None:
    assert resolve_approved_instrument("BTC") == ApprovedInstrument.BTCUSD
    assert resolve_approved_instrument("ETHUSD") == ApprovedInstrument.ETHUSD
    assert resolve_approved_instrument("PAXG") == ApprovedInstrument.PAXGUSD
    with pytest.raises(ValueError):
        resolve_approved_instrument("SOLUSD")


@pytest.mark.anyio
async def test_java_market_data_client_fetches_candles_tickers_and_handles_timeouts_or_5xx() -> None:
    seen_headers: list[tuple[str, str | None]] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen_headers.append((request.url.path, request.headers.get("Authorization")))
        if request.url.path == "/api/v1/market-data/historical/candles":
            assert request.url.host == "127.0.0.1"
            return httpx.Response(
                200,
                json={
                    "success": True,
                    "data": {
                        "items": [
                            {
                                "symbol": "BTC",
                                "exchangeSymbol": "BTCUSD",
                                "timeframe": "1h",
                                "openTimeUtc": "2026-03-01T00:00:00Z",
                                "closeTimeUtc": "2026-03-01T01:00:00Z",
                                "open": "85000.00",
                                "high": "85500.00",
                                "low": "84900.00",
                                "close": "85200.00",
                                "volume": "50.5",
                                "closed": True,
                                "qualityFlag": "CLEAN",
                                "source": "DELTA_INDIA_REST",
                            }
                        ],
                        "hasNext": False,
                    },
                },
            )
        if request.url.path == "/api/v1/market-data/tickers/BTC":
            return httpx.Response(
                200,
                json={
                    "success": True,
                    "data": {
                        "symbol": "BTC",
                        "exchangeSymbol": "BTCUSD",
                        "lastPrice": "85200.00",
                        "feedState": "CONNECTED",
                        "stale": False,
                        "exchangeTimestampUtc": "2026-03-01T01:00:05Z",
                    },
                },
            )
        return httpx.Response(404, json={"success": False})

    client = JavaMarketDataClient(_default_settings(), transport=httpx.MockTransport(handler))
    candles = await client.fetch_historical_candles(
        ApprovedInstrument.BTCUSD, Timeframe.H1, bearer_token="jwt-test-token", correlation_id="cid-1"
    )
    ticker = await client.fetch_ticker(ApprovedInstrument.BTCUSD, bearer_token="jwt-test-token")

    assert len(candles) == 1
    assert isinstance(candles[0], RawCandleInput)
    assert candles[0].close == Decimal("85200.00")
    assert ticker.stale is False
    assert seen_headers[0][1] == "Bearer jwt-test-token"

    # Timeout & 503 handling
    def timeout_handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("timed out", request=request)

    timeout_client = JavaMarketDataClient(_default_settings(), transport=httpx.MockTransport(timeout_handler))
    with pytest.raises(JavaMarketDataUnavailableError) as timeout_exc:
        await timeout_client.fetch_historical_candles(ApprovedInstrument.BTCUSD, Timeframe.H1)
    assert timeout_exc.value.code == "JAVA_MARKET_DATA_TIMEOUT"
    assert timeout_exc.value.status_code == 504

    def server_err_handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(503, json={"success": False})

    err_client = JavaMarketDataClient(_default_settings(), transport=httpx.MockTransport(server_err_handler))
    with pytest.raises(JavaMarketDataUnavailableError) as err_exc:
        await err_client.get_market_data_status()
    assert err_exc.value.code == "JAVA_MARKET_DATA_UNAVAILABLE"
