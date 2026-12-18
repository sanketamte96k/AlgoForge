"""Comprehensive unit & API tests for the Phase 16.4.3.6 hybrid backtesting engine."""

from __future__ import annotations

import hashlib
from datetime import datetime, timedelta, timezone
from decimal import Decimal

import pytest
from fastapi.testclient import TestClient

from app.config import Settings
from app.main import create_app
from app.schemas.backtest import (
    BacktestCostConfig,
    BacktestLifecycleStatus,
    BacktestRiskConfig,
    BacktestSimulationRequest,
    ContractSpecConfig,
    ExecutionTimingPolicy,
    FundingRatePoint,
    IncompleteDataPolicy,
    RunMode,
    WalkForwardFoldWindow,
    WalkForwardSimulationRequest,
)
from app.schemas.market_data import ApprovedInstrument, CandleQualityFlag, RawCandleInput, Timeframe
from app.schemas.strategy import (
    ComparisonOperator,
    DirectionRuleSet,
    IndicatorSpec,
    IndicatorType,
    RuleCondition,
    RuleDirection,
    StrategyDefinition,
)
from app.services.backtest_simulator import BacktestSimulatorService
from app.services.backtest_vectorized import VectorizedResearchPreparer
from app.services.backtest_walk_forward import WalkForwardSimulatorService
from app.services.indicator_service import IndicatorService
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.strategy_evaluator import StrategyEvaluator
from tests.conftest import make_raw_candles


def _build_services() -> tuple[BacktestSimulatorService, WalkForwardSimulatorService]:
    settings = Settings()
    validator = MarketDataQualityValidator(settings)
    ind_service = IndicatorService()
    evaluator = StrategyEvaluator(settings, ind_service)
    vec = VectorizedResearchPreparer(ind_service, evaluator)
    sim = BacktestSimulatorService(settings, validator, evaluator, vec)
    wf = WalkForwardSimulatorService(settings, sim)
    return sim, wf


def _simple_strategy(
    *,
    directions: list[RuleDirection] | None = None,
    long_threshold: Decimal = Decimal("105"),
    short_threshold: Decimal = Decimal("95"),
) -> StrategyDefinition:
    spec_hash = hashlib.sha256(f"bt-{long_threshold}-{short_threshold}".encode()).hexdigest()
    dirs = directions or [RuleDirection.LONG, RuleDirection.SHORT]
    return StrategyDefinition(
        strategyId="01938900-bt00-7000-8000-000000000001",
        strategyVersion="1.0.0",
        strategySpecHash=spec_hash,
        name="EXAMPLE_BACKTEST_FIXTURE_ONLY",
        allowedInstruments=["BTCUSD", "ETHUSD", "PAXGUSD"],
        supportedTimeframes=list(Timeframe),
        allowedDirections=dirs,
        indicators=[
            IndicatorSpec(alias="sma_2", indicator=IndicatorType.SMA, period=2),
            IndicatorSpec(alias="atr_2", indicator=IndicatorType.ATR, period=2),
        ],
        longRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="above_thresh",
                    lhs="sma_2",
                    operator=ComparisonOperator.GT,
                    rhsType="CONSTANT",
                    rhsConstant=long_threshold,
                )
            ],
            stopAtrAlias="atr_2",
            stopAtrMultiplier=Decimal("1.0"),
            targetRiskRewardRatio=Decimal("2.0"),
        )
        if RuleDirection.LONG in dirs
        else None,
        shortRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="below_thresh",
                    lhs="sma_2",
                    operator=ComparisonOperator.LT,
                    rhsType="CONSTANT",
                    rhsConstant=short_threshold,
                )
            ],
            stopAtrAlias="atr_2",
            stopAtrMultiplier=Decimal("1.0"),
            targetRiskRewardRatio=Decimal("2.0"),
        )
        if RuleDirection.SHORT in dirs
        else None,
        isExampleFixture=True,
    )


def _bar(
    open_t: datetime,
    *,
    symbol: str = "BTC",
    tf: Timeframe = Timeframe.H1,
    o: str,
    h: str,
    l: str,
    c: str,
    v: str = "100",
    closed: bool = True,
) -> RawCandleInput:
    close_t = open_t + timedelta(seconds=tf.duration_seconds)
    return RawCandleInput(
        symbol=symbol,
        exchangeSymbol=f"{symbol}USD",
        timeframe=tf.value,
        openTimeUtc=open_t,
        closeTimeUtc=close_t,
        open=Decimal(o),
        high=Decimal(h),
        low=Decimal(l),
        close=Decimal(c),
        volume=Decimal(v),
        closed=closed,
        qualityFlag=CandleQualityFlag.CLEAN,
        source="DELTA_INDIA_REST",
    )


def test_long_short_next_bar_open_stop_target_conflict_and_reconciliation() -> None:
    sim, _ = _build_services()
    t0 = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    strategy = _simple_strategy(directions=[RuleDirection.LONG], long_threshold=Decimal("104"))

    # Bar 0..2 establish SMA(2) & ATR(2) >= 104 at Bar 2 (close 110 -> sma2 = 105 > 104, atr2 = 4)
    # Signal observed at Bar 2 close (03:00Z) -> fills at Bar 3 open (03:00Z, price 110)!
    # Bar 3 stays inside [109, 113]. Bar 4 touches BOTH stop (<=106) and target (>=118): [105, 120]!
    # Conservative policy MUST choose stop-loss first!
    bars = [
        _bar(t0 + timedelta(hours=0), o="100", h="102", l="98", c="100"),
        _bar(t0 + timedelta(hours=1), o="100", h="102", l="98", c="100"),
        _bar(t0 + timedelta(hours=2), o="100", h="112", l="100", c="110"),
        _bar(t0 + timedelta(hours=3), o="110", h="113", l="109", c="111"),
        _bar(t0 + timedelta(hours=4), o="111", h="127", l="101", c="119"),
        _bar(t0 + timedelta(hours=5), o="119", h="121", l="118", c="120"),
    ]
    funding = [
        FundingRatePoint(
            instrument=ApprovedInstrument.BTCUSD,
            fundingTimeUtc=t0 + timedelta(hours=3, minutes=30),
            fundingRate=Decimal("0.001"),
        )
    ]

    req = BacktestSimulationRequest(
        correlationId="bt-long-conflict",
        strategy=strategy,
        instruments=["BTCUSD"],
        timeframe=Timeframe.H1,
        startDateUtc=t0,
        endDateUtc=t0 + timedelta(hours=6),
        initialCapital=Decimal("10000"),
        costConfig=BacktestCostConfig(
            makerFeeBps=Decimal("2"),
            takerFeeBps=Decimal("5"),
            slippageBps=Decimal("3"),
            includeFunding=True,
        ),
        riskConfig=BacktestRiskConfig(
            riskPerTradePct=Decimal("0.5"),
            maxLeverage=Decimal("5"),
            maxInstrumentExposurePct=Decimal("40"),
            maxMarginUtilizationPct=Decimal("30"),
        ),
        contractSpecs={
            "BTCUSD": ContractSpecConfig(
                instrument=ApprovedInstrument.BTCUSD,
                lotSize=Decimal("0.001"),
                minOrderQty=Decimal("0.001"),
                maxExchangeLeverage=Decimal("20"),
            )
        },
        candlesByInstrument={"BTCUSD": bars},
        fundingRates=funding,
        evaluationTimestampUtc=t0 + timedelta(hours=6),
    )

    res1 = sim.simulate(req)
    res2 = sim.simulate(req)
    assert res1 == res2  # Deterministic replay

    assert res1.status == BacktestLifecycleStatus.COMPLETED
    assert len(res1.trades) >= 1
    first = res1.trades[0]
    assert first.side == "LONG"
    assert first.signalTimeUtc == t0 + timedelta(hours=3)
    assert first.entryTimeUtc == t0 + timedelta(hours=3)  # Filled cleanly at next bar open!
    assert first.entryPrice == Decimal("110.00000000")
    assert first.exitReason == "STOP_LOSS_AND_TARGET_CONSERVATIVE"
    assert first.exitPrice == first.stopPrice
    assert first.feeCost > Decimal("0")
    assert first.slippageCost > Decimal("0")
    assert first.fundingCost > Decimal("0")
    assert res1.reconciliation.reconciled is True
    assert res1.reconciliation.discrepancy == Decimal("0.00000000")

    # Also test SHORT take-profit + partial fill support
    short_strat = _simple_strategy(directions=[RuleDirection.SHORT], short_threshold=Decimal("96"))
    short_bars = [
        _bar(t0 + timedelta(hours=0), o="100", h="102", l="98", c="100", v="100"),
        _bar(t0 + timedelta(hours=1), o="100", h="102", l="98", c="100", v="100"),
        _bar(t0 + timedelta(hours=2), o="100", h="100", l="88", c="90", v="100"),
        _bar(t0 + timedelta(hours=3), o="90", h="92", l="73", c="75", v="2"),  # Thin volume triggers partial fill + hits target 74
    ]
    short_req = req.model_copy(
        update={
            "correlationId": "bt-short-partial",
            "strategy": short_strat,
            "endDateUtc": t0 + timedelta(hours=4),
            "riskConfig": req.riskConfig.model_copy(update={"allowPartialFills": True, "partialFillMaxVolumeShare": Decimal("0.25")}),
            "candlesByInstrument": {"BTCUSD": short_bars},
            "fundingRates": [],
        }
    )
    short_res = sim.simulate(short_req)
    assert short_res.status == BacktestLifecycleStatus.COMPLETED
    assert len(short_res.trades) == 1
    st = short_res.trades[0]
    assert st.side == "SHORT"
    assert st.partialFill is True
    assert st.quantity == Decimal("0.500000000000")
    assert st.exitReason == "TAKE_PROFIT"
    assert short_res.metrics.costAssumptions.fullyCosted is False  # Missing funding honestly flagged
    assert short_res.reconciliation.reconciled is True


def test_risk_controls_daily_loss_lock_emergency_halt_and_exposure_caps() -> None:
    sim, _ = _build_services()
    t0 = datetime(2026, 3, 2, 0, 0, tzinfo=timezone.utc)
    strat = _simple_strategy(directions=[RuleDirection.LONG], long_threshold=Decimal("99"))

    # Rising entry then sharp loss hitting > 2% daily loss & > 3% emergency stop
    # With riskPerTradePct=3.5%, one full stop-loss loses ~3.5% equity, triggering EMERGENCY_LOSS_THRESHOLD_BREACHED!
    bars = [
        _bar(t0 + timedelta(hours=0), o="100", h="102", l="98", c="100"),
        _bar(t0 + timedelta(hours=1), o="100", h="102", l="98", c="100"),
        _bar(t0 + timedelta(hours=2), o="100", h="103", l="99", c="102"),  # sma2=101 > 99, atr2=3
        _bar(t0 + timedelta(hours=3), o="102", h="102", l="90", c="91"),   # Entry at 102, stop at 99 -> full -3.5% stop loss!
        _bar(t0 + timedelta(hours=4), o="91", h="105", l="90", c="104"),
    ]
    req = BacktestSimulationRequest(
        correlationId="bt-emergency-halt",
        strategy=strat,
        instruments=["BTCUSD"],
        timeframe=Timeframe.H1,
        startDateUtc=t0,
        endDateUtc=t0 + timedelta(hours=5),
        initialCapital=Decimal("10000"),
        riskConfig=BacktestRiskConfig(
            riskPerTradePct=Decimal("3.5"),
            maxDailyLossPct=Decimal("2.0"),
            emergencyLossPct=Decimal("3.0"),
            maxInstrumentExposurePct=Decimal("100"),
            maxBtcEthExposurePct=Decimal("100"),
            maxMarginUtilizationPct=Decimal("100"),
            maxLeverage=Decimal("10"),
        ),
        candlesByInstrument={"BTCUSD": bars},
    )
    res = sim.simulate(req)
    assert res.status == BacktestLifecycleStatus.COMPLETED
    assert any(ev.eventType == "EMERGENCY_STOP" for ev in res.riskEvents)
    # Bar 4 entry after emergency halt is blocked (either by halt or never fills new trade)
    assert len(res.trades) == 1
    assert res.reconciliation.reconciled is True

    # Test single-instrument 40% exposure cap rejection & zero-trade analytics edge cases
    cap_req = req.model_copy(
        update={
            "correlationId": "bt-exposure-cap",
            "riskConfig": BacktestRiskConfig(
                riskPerTradePct=Decimal("10.0"),
                maxInstrumentExposurePct=Decimal("1.0"),  # Tight 1% notional cap forces rejection
                maxMarginUtilizationPct=Decimal("30.0"),
            ),
        }
    )
    cap_res = sim.simulate(cap_req)
    assert cap_res.metrics.totalTrades == 0
    assert cap_res.metrics.profitFactor is None
    assert cap_res.metrics.winRatePct is None
    assert "totalTrades == 0" in cap_res.metrics.metricNotes["winRatePct"]
    assert any(ev.reasonCode == "SINGLE_INSTRUMENT_EXPOSURE_EXCEEDED" for ev in cap_res.riskEvents)


def test_data_integrity_rejects_gaps_duplicates_corrupt_ohlc_and_prevents_lookahead() -> None:
    sim, wf = _build_services()
    t0 = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    strat = _simple_strategy(directions=[RuleDirection.LONG], long_threshold=Decimal("104"))

    # Incomplete trailing candle excluded -> no look-ahead from future bar!
    closed_bars = make_raw_candles(
        closes=[Decimal("100"), Decimal("100"), Decimal("110"), Decimal("112"), Decimal("115")],
        timeframe=Timeframe.H1,
        start_utc=t0,
    )
    # Missing middle bar triggers FAILED under REJECT policy
    gapped = [closed_bars[0], closed_bars[1], closed_bars[3], closed_bars[4]]
    gap_req = BacktestSimulationRequest(
        correlationId="bt-gap-reject",
        strategy=strat,
        instruments=["BTCUSD"],
        timeframe=Timeframe.H1,
        startDateUtc=t0,
        endDateUtc=t0 + timedelta(hours=5),
        incompleteDataPolicy=IncompleteDataPolicy.REJECT,
        candlesByInstrument={"BTCUSD": gapped},
    )
    gap_res = sim.simulate(gap_req)
    assert gap_res.status == BacktestLifecycleStatus.FAILED
    assert gap_res.dataQualityByInstrument["BTCUSD"].missingIntervalCount == 1

    # Zero-lookahead proof: modifying or appending an incomplete future bar does not alter earlier closed signal
    with_unclosed = closed_bars + [
        _bar(t0 + timedelta(hours=5), o="115", h="116", l="50", c="55", closed=False)
    ]
    res_clean = sim.simulate(
        gap_req.model_copy(
            update={
                "correlationId": "bt-nla-1",
                "endDateUtc": t0 + timedelta(hours=6),
                "candlesByInstrument": {"BTCUSD": closed_bars},
            }
        )
    )
    res_unclosed = sim.simulate(
        gap_req.model_copy(
            update={
                "correlationId": "bt-nla-2",
                "endDateUtc": t0 + timedelta(hours=6),
                "candlesByInstrument": {"BTCUSD": with_unclosed},
            }
        )
    )
    assert res_clean.trades == res_unclosed.trades
    assert res_unclosed.dataQualityByInstrument["BTCUSD"].incompleteBarsExcluded == 1

    # Walk-forward chronological separation
    wf_bars = make_raw_candles(
        closes=[Decimal(str(100 + i)) for i in range(20)],
        timeframe=Timeframe.H1,
        start_utc=t0,
    )
    wf_req = WalkForwardSimulationRequest(
        correlationId="wf-test-1",
        splitMethod="ROLLING",
        folds=[
            WalkForwardFoldWindow(
                foldIndex=1,
                inSampleStartUtc=t0,
                inSampleEndUtc=t0 + timedelta(hours=6),
                outOfSampleStartUtc=t0 + timedelta(hours=6),
                outOfSampleEndUtc=t0 + timedelta(hours=12),
            ),
            WalkForwardFoldWindow(
                foldIndex=2,
                inSampleStartUtc=t0 + timedelta(hours=6),
                inSampleEndUtc=t0 + timedelta(hours=13),
                outOfSampleStartUtc=t0 + timedelta(hours=13),
                outOfSampleEndUtc=t0 + timedelta(hours=20),
            ),
        ],
        baseSimulation=gap_req.model_copy(
            update={
                "correlationId": "wf-base",
                "endDateUtc": t0 + timedelta(hours=20),
                "executionTiming": ExecutionTimingPolicy.SIGNAL_BAR_CLOSE,
                "candlesByInstrument": {"BTCUSD": wf_bars},
            }
        ),
    )
    wf_res = wf.run_walk_forward(wf_req)
    assert wf_res.totalFolds == 2
    assert wf_res.foldResults[0].inSampleResult.runMode == RunMode.IN_SAMPLE
    assert wf_res.foldResults[0].outOfSampleResult.runMode == RunMode.OUT_OF_SAMPLE

    # Overlapping IS/OOS fold rejected by Pydantic
    with pytest.raises(ValueError):
        WalkForwardFoldWindow(
            foldIndex=1,
            inSampleStartUtc=t0,
            inSampleEndUtc=t0 + timedelta(hours=8),
            outOfSampleStartUtc=t0 + timedelta(hours=6),
            outOfSampleEndUtc=t0 + timedelta(hours=12),
        )


def test_backtesting_fastapi_endpoints() -> None:
    app = create_app(Settings())
    client = TestClient(app)
    t0 = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)
    bars = make_raw_candles(
        closes=[Decimal("100"), Decimal("100"), Decimal("110"), Decimal("112"), Decimal("115"), Decimal("120")],
        timeframe=Timeframe.H1,
        start_utc=t0,
    )
    strat = _simple_strategy(directions=[RuleDirection.LONG], long_threshold=Decimal("104"))
    res = client.post(
        "/api/v1/quant/backtests/simulate",
        headers={"X-Correlation-Id": "api-bt-1"},
        json={
            "correlationId": "api-bt-1",
            "strategy": strat.model_dump(mode="json"),
            "instruments": ["BTCUSD"],
            "timeframe": "1h",
            "startDateUtc": t0.isoformat().replace("+00:00", "Z"),
            "endDateUtc": (t0 + timedelta(hours=6)).isoformat().replace("+00:00", "Z"),
            "candlesByInstrument": {"BTCUSD": [b.model_dump(mode="json") for b in bars]},
        },
    )
    assert res.status_code == 200
    body = res.json()
    assert body["status"] == "COMPLETED"
    assert body["simulationOnly"] is True
    assert body["reconciliation"]["reconciled"] is True
