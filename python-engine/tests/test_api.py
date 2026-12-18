"""FastAPI endpoint tests covering health, indicators, signal evaluation, errors, and safety."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from decimal import Decimal

import httpx
import pytest
from fastapi.testclient import TestClient

from app.config import Settings, get_settings
from app.fixtures.example_ema_rsi_strategy import build_example_test_strategy
from app.main import create_app
from app.schemas.market_data import Timeframe
from app.services.market_data_client import JavaMarketDataClient
from app.services.signal_engine import SignalEngine
from app.services.indicator_service import IndicatorService
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.strategy_evaluator import StrategyEvaluator
from app.api.deps import get_market_data_client, get_signal_engine
from tests.conftest import make_raw_candles


def _candles_json(closes: list[Decimal], *, symbol: str = "BTC", tf: Timeframe = Timeframe.H1) -> tuple[list[dict], str]:
    start = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    raw = make_raw_candles(closes=closes, symbol=symbol, timeframe=tf, start_utc=start)
    eval_utc = (start + timedelta(seconds=tf.duration_seconds * len(closes))).isoformat().replace("+00:00", "Z")
    return [c.model_dump(mode="json") for c in raw], eval_utc


def test_health_endpoints_and_no_live_trading_guard(monkeypatch: pytest.MonkeyPatch) -> None:
    app = create_app(Settings())
    client = TestClient(app)

    res = client.get("/health", headers={"X-Correlation-Id": "corr-health-1"})
    assert res.status_code == 200
    assert res.headers["X-Correlation-Id"] == "corr-health-1"
    body = res.json()
    assert body["status"] == "UP"
    assert body["liveTradingEnabled"] is False
    assert body["exchangeAccess"] == "DISABLED"
    assert body["executionAuthority"] == "JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER"

    # Readiness without backend probe
    q_res = client.get("/api/v1/quant/health")
    assert q_res.status_code == 200
    assert q_res.json()["javaBackend"]["status"] == "NOT_CHECKED"

    # Rejects LIVE_TRADING_ENABLED=true cleanly
    get_settings.cache_clear()
    monkeypatch.setenv("LIVE_TRADING_ENABLED", "true")
    with pytest.raises(ValueError):
        get_settings()
    get_settings.cache_clear()


def test_indicators_and_signal_evaluation_api_with_correlation_and_validation() -> None:
    app = create_app(Settings())
    client = TestClient(app)

    closes = [Decimal(str(x)) for x in [100, 102, 104, 107, 111, 116, 122, 130]]
    candles, eval_utc = _candles_json(closes, symbol="BTC", tf=Timeframe.H1)

    # 1. Valid indicator calculation
    ind_res = client.post(
        "/api/v1/quant/indicators",
        headers={"X-Correlation-Id": "corr-ind-99"},
        json={
            "instrument": "BTCUSD",
            "timeframe": "1h",
            "dataSourceMode": "INLINE",
            "candles": candles,
            "indicators": [
                {"alias": "ema_3", "indicator": "EMA", "period": 3},
                {"alias": "rsi_4", "indicator": "RSI", "period": 4},
                {"alias": "bb_4", "indicator": "BBANDS", "period": 4, "stdDev": "2.0"},
            ],
        },
    )
    assert ind_res.status_code == 200
    ind_body = ind_res.json()
    assert ind_body["correlationId"] == "corr-ind-99"
    assert ind_body["instrument"] == "BTCUSD"
    assert ind_body["canonicalSymbol"] == "BTC"
    assert ind_body["warmUpSatisfied"]["ema_3"] is True
    assert ind_body["warmUpSatisfied"]["rsi_4"] is True
    assert Decimal(ind_body["values"]["bb_4.upper"]) > Decimal(ind_body["values"]["bb_4.lower"])

    # 2. Valid strategy evaluation -> LONG
    strategy = build_example_test_strategy(ema_fast_period=3, ema_slow_period=5, rsi_period=4, atr_period=4)
    sig_res = client.post(
        "/api/v1/quant/signals/evaluate",
        headers={"X-Correlation-Id": "corr-eval-1"},
        json={
            "instrument": "BTCUSD",
            "timeframe": "1h",
            "dataSourceMode": "INLINE",
            "candles": candles,
            "evaluationTimestampUtc": eval_utc,
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert sig_res.status_code == 200
    sig_body = sig_res.json()
    assert sig_body["correlationId"] == "corr-eval-1"
    assert sig_body["signalStatus"] == "LONG"
    assert sig_body["direction"] == "LONG"
    assert sig_body["analyticalOnly"] is True
    assert sig_body["strategySpecHash"] == strategy.strategySpecHash
    assert sig_body["dataQuality"]["status"] == "VALID"

    # 3. Invalid instrument -> consistent 422 ApiErrorResponse
    bad_inst = client.post(
        "/api/v1/quant/signals/evaluate",
        headers={"X-Correlation-Id": "corr-bad-inst"},
        json={
            "instrument": "DOGEUSD",
            "timeframe": "1h",
            "dataSourceMode": "INLINE",
            "candles": candles,
            "evaluationTimestampUtc": eval_utc,
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert bad_inst.status_code == 422
    assert bad_inst.json()["success"] is False
    assert bad_inst.json()["code"] == "UNSUPPORTED_INSTRUMENT"
    assert bad_inst.json()["correlationId"] == "corr-bad-inst"

    # 4. Invalid timeframe -> consistent 422 ApiErrorResponse
    bad_tf = client.post(
        "/api/v1/quant/signals/evaluate",
        json={
            "instrument": "BTCUSD",
            "timeframe": "2h",
            "dataSourceMode": "INLINE",
            "candles": candles,
            "evaluationTimestampUtc": eval_utc,
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert bad_tf.status_code == 422
    assert bad_tf.json()["code"] == "VALIDATION_FAILED"

    # 5. Stale evaluation timestamp fails closed as INVALID_DATA (not LONG)
    stale_res = client.post(
        "/api/v1/quant/signals/evaluate",
        json={
            "instrument": "BTCUSD",
            "timeframe": "1h",
            "dataSourceMode": "INLINE",
            "candles": candles,
            "enforceFreshness": True,
            "evaluationTimestampUtc": "2026-03-10T00:00:00Z",
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert stale_res.status_code == 200
    assert stale_res.json()["signalStatus"] == "INVALID_DATA"
    assert stale_res.json()["direction"] == "NONE"
    assert stale_res.json()["dataQuality"]["stale"] is True

    # 6. Zero exchange order endpoints exposed
    assert client.post("/api/v1/quant/orders", json={}).status_code == 404


def test_java_api_mode_and_readiness_dependency_override() -> None:
    settings = Settings()
    closes = [Decimal(str(x)) for x in [100, 102, 104, 107, 111, 116, 122, 130]]
    candles, eval_utc = _candles_json(closes, symbol="PAXG", tf=Timeframe.H4)

    def mock_java_handler(request: httpx.Request) -> httpx.Response:
        if request.url.path == "/api/v1/market-data/status":
            return httpx.Response(200, json={"success": True, "data": {"overallState": "CONNECTED", "liveExecutionEnabled": False}})
        if request.url.path == "/api/v1/market-data/historical/candles":
            return httpx.Response(200, json={"success": True, "data": {"items": candles, "hasNext": False}})
        if request.url.path == "/api/v1/market-data/tickers/PAXG":
            return httpx.Response(
                200,
                json={
                    "success": True,
                    "data": {
                        "symbol": "PAXG",
                        "exchangeSymbol": "PAXGUSD",
                        "lastPrice": "130.00",
                        "feedState": "CONNECTED",
                        "stale": False,
                        "exchangeTimestampUtc": eval_utc,
                    },
                },
            )
        return httpx.Response(404)

    mock_client = JavaMarketDataClient(settings, transport=httpx.MockTransport(mock_java_handler))
    validator = MarketDataQualityValidator(settings)
    ind_service = IndicatorService()
    evaluator = StrategyEvaluator(settings, ind_service)
    mock_engine = SignalEngine(settings, mock_client, validator, ind_service, evaluator)

    app = create_app(settings)
    app.dependency_overrides[get_market_data_client] = lambda: mock_client
    app.dependency_overrides[get_signal_engine] = lambda: mock_engine
    client = TestClient(app)

    health_res = client.get("/api/v1/quant/health?checkBackend=true")
    assert health_res.status_code == 200
    assert health_res.json()["javaBackend"]["status"] == "UP"

    strategy = build_example_test_strategy(ema_fast_period=3, ema_slow_period=5, rsi_period=4, atr_period=4)
    eval_res = client.post(
        "/api/v1/quant/signals/evaluate",
        json={
            "instrument": "PAXGUSD",
            "timeframe": "4h",
            "dataSourceMode": "JAVA_API",
            "evaluationTimestampUtc": eval_utc,
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert eval_res.status_code == 200
    body = eval_res.json()
    assert body["signalStatus"] == "LONG"
    assert body["dataQuality"]["dataSource"] == "JAVA_API"
    assert body["instrument"] == "PAXGUSD"
    assert body["canonicalSymbol"] == "PAXG"

    # Simulated Java API outage returns clean 503 ApiErrorResponse & DEGRADED readiness
    def outage_handler(request: httpx.Request) -> httpx.Response:
        return httpx.Response(503, json={"success": False})

    down_client = JavaMarketDataClient(settings, transport=httpx.MockTransport(outage_handler))
    down_engine = SignalEngine(settings, down_client, validator, ind_service, evaluator)
    app.dependency_overrides[get_market_data_client] = lambda: down_client
    app.dependency_overrides[get_signal_engine] = lambda: down_engine

    degraded_health = client.get("/api/v1/quant/health?checkBackend=true")
    assert degraded_health.status_code == 200
    assert degraded_health.json()["status"] == "DEGRADED"
    assert degraded_health.json()["javaBackend"]["status"] == "DOWN"

    outage_eval = client.post(
        "/api/v1/quant/signals/evaluate",
        headers={"X-Correlation-Id": "corr-outage-503"},
        json={
            "instrument": "PAXGUSD",
            "timeframe": "4h",
            "dataSourceMode": "JAVA_API",
            "evaluationTimestampUtc": eval_utc,
            "strategy": strategy.model_dump(mode="json"),
        },
    )
    assert outage_eval.status_code == 503
    assert outage_eval.json()["code"] == "JAVA_MARKET_DATA_UNAVAILABLE"
    assert outage_eval.json()["correlationId"] == "corr-outage-503"
