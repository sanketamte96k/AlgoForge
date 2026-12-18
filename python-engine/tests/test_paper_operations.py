"""Unit and FastAPI integration tests for Phase 16.4.3.9 Python analytical paper operations."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from decimal import Decimal

from fastapi.testclient import TestClient

from app.main import create_app


def test_paper_ops_analyze_rejects_stale_invalid_and_detects_risk_breach() -> None:
    app = create_app()
    client = TestClient(app)

    now = datetime(2026, 12, 9, 12, 0, 0, tzinfo=timezone.utc)
    payload = {
        "portfolio_uuid": "01900000-0000-7000-8000-000000000001",
        "initial_capital_inr": "10000.00",
        "equity_curve": ["10000.00", "10500.00", "9680.00"],
        "stale_threshold_seconds": 60,
        "evaluated_at_utc": now.isoformat(),
        "observations": [
            {
                "instrument_symbol": "BTCUSD",
                "bid_price": "95000.00",
                "ask_price": "95010.00",
                "mark_price": "95005.00",
                "exchange_timestamp_utc": (now - timedelta(seconds=10)).isoformat(),
                "ingested_at_utc": now.isoformat(),
            },
            {
                "instrument_symbol": "ETHUSD",
                "bid_price": "3200.00",
                "ask_price": "3202.00",
                "mark_price": "3201.00",
                "exchange_timestamp_utc": (now - timedelta(seconds=120)).isoformat(),
                "ingested_at_utc": now.isoformat(),
            },
            {
                "instrument_symbol": "SOLUSD",
                "bid_price": "200.00",
                "ask_price": "201.00",
                "mark_price": "200.50",
                "exchange_timestamp_utc": now.isoformat(),
                "ingested_at_utc": now.isoformat(),
            },
        ],
        "executions": [
            {
                "order_uuid": "ord-1",
                "strategy_version_uuid": "sv-1",
                "instrument_symbol": "BTCUSD",
                "status": "FILLED",
                "requested_price": "95000.00",
                "fill_price": "95019.00",
                "filled_qty": "0.01",
                "remaining_qty": "0",
                "simulated_fee": "5.00",
                "realized_pnl": "-315.00",
                "unrealized_pnl": "0.00",
                "funding_signed": "0.00",
                "signal_time_utc": (now - timedelta(seconds=5)).isoformat(),
                "order_created_utc": (now - timedelta(seconds=4)).isoformat(),
                "filled_at_utc": (now - timedelta(seconds=3)).isoformat(),
            },
            {
                "order_uuid": "ord-2",
                "strategy_version_uuid": "sv-1",
                "instrument_symbol": "PAXGUSD",
                "status": "PARTIALLY_FILLED",
                "requested_price": "2650.00",
                "filled_qty": "0.10",
                "remaining_qty": "0.10",
                "simulated_fee": "0.00",
                "realized_pnl": "0.00",
                "unrealized_pnl": "0.00",
                "funding_signed": "0.00",
                "order_created_utc": (now - timedelta(seconds=2)).isoformat(),
            },
        ],
    }

    resp = client.post("/api/v1/quant/paper-ops/analyze", json=payload)
    assert resp.status_code == 200
    body = resp.json()

    assert body["live_trading_enabled"] is False
    assert body["simulation_only"] is True
    # Stale ETHUSD + unsupported SOLUSD must fail-closed feed_healthy_for_entries
    assert body["feed_healthy_for_entries"] is False
    statuses = [o["status"] for o in body["observation_checks"]]
    assert statuses == ["HEALTHY", "STALE", "INVALID"]

    # Drawdown: peak 10500 -> 9680 => 820 / 10500 = 7.8095% ; loss from 10000 = 3.20% >= 3% emergency
    assert Decimal(body["peak_equity_inr"]) == Decimal("10500.00000000")
    assert Decimal(body["current_drawdown_pct"]) == Decimal("7.8095")
    assert body["daily_loss_limit_breached"] is True
    assert body["emergency_loss_threshold_breached"] is True

    # Execution quality & simulation label
    eq = body["execution_quality"]
    assert eq["simulation_label"] == "SIMULATED_PAPER_EXECUTION"
    assert eq["total_orders"] == 2
    assert eq["filled_orders"] == 1
    assert eq["partially_filled_orders"] == 1
    assert eq["avg_signal_to_order_ms"] == 1000
    assert eq["avg_order_to_fill_ms"] == 1000
    assert Decimal(eq["avg_slippage_bps"]) == Decimal("2.0000")
    assert Decimal(eq["partial_fill_ratio_pct"]) == Decimal("50.0000")
    assert Decimal(eq["unfilled_notional"]) == Decimal("265.00000000")


def test_paper_ops_allows_only_three_delta_products_and_rejects_usdt_and_unsupported() -> None:
    app = create_app()
    client = TestClient(app)

    now = datetime(2026, 12, 10, 10, 0, 0, tzinfo=timezone.utc)
    # 1. All three approved products (BTCUSD, ETHUSD, PAXGUSD) pass; BTCUSDT, ETHUSDT, DOGEUSD observations fail closed
    resp = client.post(
        "/api/v1/quant/paper-ops/analyze",
        json={
            "portfolio_uuid": "01900000-0000-7000-8000-000000000002",
            "initial_capital_inr": "10000.00",
            "stale_threshold_seconds": 60,
            "evaluated_at_utc": now.isoformat(),
            "observations": [
                {
                    "instrument_symbol": "BTCUSD",
                    "bid_price": "95000.00",
                    "ask_price": "95010.00",
                    "mark_price": "95005.00",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
                {
                    "instrument_symbol": "ETHUSD",
                    "bid_price": "3200.00",
                    "ask_price": "3202.00",
                    "mark_price": "3201.00",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
                {
                    "instrument_symbol": "PAXGUSD",
                    "bid_price": "2650.00",
                    "ask_price": "2651.00",
                    "mark_price": "2650.50",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
                {
                    "instrument_symbol": "BTCUSDT",
                    "bid_price": "95000.00",
                    "ask_price": "95010.00",
                    "mark_price": "95005.00",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
                {
                    "instrument_symbol": "ETHUSDT",
                    "bid_price": "3200.00",
                    "ask_price": "3202.00",
                    "mark_price": "3201.00",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
                {
                    "instrument_symbol": "DOGEUSD",
                    "bid_price": "0.35",
                    "ask_price": "0.36",
                    "mark_price": "0.355",
                    "exchange_timestamp_utc": (now - timedelta(seconds=2)).isoformat(),
                    "ingested_at_utc": now.isoformat(),
                },
            ],
            "executions": [],
        },
    )
    assert resp.status_code == 200
    body = resp.json()
    assert body["feed_healthy_for_entries"] is False
    assert [o["status"] for o in body["observation_checks"]] == [
        "HEALTHY",
        "HEALTHY",
        "HEALTHY",
        "INVALID",
        "INVALID",
        "INVALID",
    ]
    assert body["symbol_breakdown"] == {"BTC": 1, "ETH": 1, "PAXG": 1}

    # 2. Execution samples with BTCUSDT, ETHUSDT, or arbitrary unsupported symbol are rejected at API boundary (422)
    for bad_symbol in ("BTCUSDT", "ETHUSDT", "SOLUSD"):
        bad_exec_resp = client.post(
            "/api/v1/quant/paper-ops/analyze",
            json={
                "portfolio_uuid": "01900000-0000-7000-8000-000000000003",
                "initial_capital_inr": "10000.00",
                "evaluated_at_utc": now.isoformat(),
                "observations": [],
                "executions": [
                    {
                        "order_uuid": "ord-bad",
                        "strategy_version_uuid": "sv-1",
                        "instrument_symbol": bad_symbol,
                        "status": "FILLED",
                        "requested_price": "100.00",
                        "order_created_utc": now.isoformat(),
                    }
                ],
            },
        )
        assert bad_exec_resp.status_code == 422

    # 3. Signals/backtest schema boundary rejects BTCUSDT & ETHUSDT & arbitrary symbols
    for bad_symbol in ("BTCUSDT", "ETHUSDT", "XRPUSD"):
        sig_resp = client.post(
            "/api/v1/quant/signals/evaluate",
            json={
                "strategy_version_uuid": "01900000-0000-7000-8000-000000000099",
                "spec_sha256": "a" * 64,
                "instrument": bad_symbol,
                "timeframe": "1h",
                "candles": [],
            },
        )
        assert sig_resp.status_code == 422
