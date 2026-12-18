"""Unit tests for deterministic strategy validation, LONG/SHORT/NO_SIGNAL, and zero look-ahead."""

from __future__ import annotations

from datetime import datetime, timedelta, timezone
from decimal import Decimal

from app.config import Settings
from app.fixtures.example_ema_rsi_strategy import build_example_test_strategy
from app.schemas.market_data import ApprovedInstrument, Timeframe
from app.schemas.signals import SignalDirection, SignalStatus
from app.schemas.strategy import (
    ComparisonOperator,
    DirectionRuleSet,
    IndicatorSpec,
    IndicatorType,
    RuleCondition,
    RuleDirection,
    StrategyDefinition,
)
from app.services.indicator_service import IndicatorService
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.strategy_evaluator import StrategyEvaluator
from tests.conftest import make_raw_candles


def _evaluator() -> tuple[MarketDataQualityValidator, StrategyEvaluator]:
    settings = Settings(live_trading_enabled=False, stale_candle_multiplier=3, min_stale_threshold_seconds=120)
    return MarketDataQualityValidator(settings), StrategyEvaluator(settings, IndicatorService())


def test_valid_long_short_no_signal_and_determinism() -> None:
    validator, evaluator = _evaluator()
    strategy = build_example_test_strategy(ema_fast_period=3, ema_slow_period=5, rsi_period=4, atr_period=4)
    start = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)

    # Strong rising closes -> EMA_3 > EMA_5 and RSI_4 >= 55 => LONG
    rising = [Decimal(str(x)) for x in [100, 101, 102, 104, 107, 112, 118, 125]]
    raw_up = make_raw_candles(closes=rising, symbol="BTC", timeframe=Timeframe.H1, start_utc=start)
    eval_utc = start + timedelta(hours=len(rising))
    val_up = validator.validate(
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.H1,
        raw_candles=raw_up,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_utc,
    )

    sig_1 = evaluator.evaluate(
        correlation_id="corr-long",
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.H1,
        strategy=strategy,
        candles=val_up.candles,
        quality=val_up.quality,
        evaluated_at_utc=eval_utc,
    )
    sig_2 = evaluator.evaluate(
        correlation_id="corr-long",
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.H1,
        strategy=strategy,
        candles=val_up.candles,
        quality=val_up.quality,
        evaluated_at_utc=eval_utc,
    )

    assert sig_1.signalStatus == SignalStatus.LONG
    assert sig_1.direction == SignalDirection.LONG
    assert sig_1.analyticalOnly is True
    assert sig_1.isExampleFixture is True
    assert sig_1.strategyVersion == strategy.strategyVersion
    assert sig_1.strategySpecHash == strategy.strategySpecHash
    assert sig_1.entryReferencePrice == Decimal("125.00000000")
    assert sig_1.suggestedStopReference is not None and sig_1.suggestedStopReference < sig_1.entryReferencePrice
    assert sig_1.suggestedTargetReference is not None and sig_1.suggestedTargetReference > sig_1.entryReferencePrice
    assert len(sig_1.explanation.passedConditions) >= 2
    assert sig_1.signalId == sig_2.signalId
    assert sig_1.indicatorSnapshot == sig_2.indicatorSnapshot

    # Strong falling closes -> EMA_3 < EMA_5 and RSI_4 <= 45 => SHORT
    falling = [Decimal(str(x)) for x in [200, 198, 195, 191, 186, 180, 173, 165]]
    raw_dn = make_raw_candles(closes=falling, symbol="ETH", timeframe=Timeframe.H1, start_utc=start)
    val_dn = validator.validate(
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        raw_candles=raw_dn,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_utc,
    )
    sig_short = evaluator.evaluate(
        correlation_id="corr-short",
        instrument=ApprovedInstrument.ETHUSD,
        timeframe=Timeframe.H1,
        strategy=strategy,
        candles=val_dn.candles,
        quality=val_dn.quality,
        evaluated_at_utc=eval_utc,
    )
    assert sig_short.signalStatus == SignalStatus.SHORT
    assert sig_short.direction == SignalDirection.SHORT
    assert sig_short.suggestedStopReference is not None and sig_short.suggestedStopReference > sig_short.entryReferencePrice
    assert sig_short.suggestedTargetReference is not None and sig_short.suggestedTargetReference < sig_short.entryReferencePrice

    # Flat market (RSI=50, EMA_fast == EMA_slow) -> NO_SIGNAL with failed condition explanations
    flat = [Decimal("100")] * 8
    raw_flat = make_raw_candles(closes=flat, symbol="PAXG", timeframe=Timeframe.H1, start_utc=start)
    val_flat = validator.validate(
        instrument=ApprovedInstrument.PAXGUSD,
        timeframe=Timeframe.H1,
        raw_candles=raw_flat,
        data_source="INLINE",
        evaluation_timestamp_utc=eval_utc,
    )
    sig_none = evaluator.evaluate(
        correlation_id="corr-none",
        instrument=ApprovedInstrument.PAXGUSD,
        timeframe=Timeframe.H1,
        strategy=strategy,
        candles=val_flat.candles,
        quality=val_flat.quality,
        evaluated_at_utc=eval_utc,
    )
    assert sig_none.signalStatus == SignalStatus.NO_SIGNAL
    assert sig_none.direction == SignalDirection.NONE
    assert len(sig_none.explanation.failedConditions) > 0


def test_no_lookahead_incomplete_bar_exclusion_insufficient_and_invalid_strategy() -> None:
    validator, evaluator = _evaluator()
    strategy = build_example_test_strategy(ema_fast_period=3, ema_slow_period=5, rsi_period=4, atr_period=4)
    start = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)

    closed_closes = [Decimal(str(x)) for x in [100, 101, 102, 104, 107, 112, 118, 125]]
    # Append an extreme unclosed live bar crashing to 50 -> MUST NOT change closed signal!
    with_open_crash = closed_closes + [Decimal("50")]
    raw_with_open = make_raw_candles(
        closes=with_open_crash,
        symbol="BTC",
        timeframe=Timeframe.M15,
        start_utc=start,
        close_last_bar=False,
    )
    eval_utc = start + timedelta(minutes=15 * len(closed_closes) + 3)

    val_res = validator.validate(
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.M15,
        raw_candles=raw_with_open,
        data_source="INLINE",
        allow_incomplete_candles=strategy.allowIncompleteCandles,
        evaluation_timestamp_utc=eval_utc,
    )
    sig = evaluator.evaluate(
        correlation_id="corr-nla",
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.M15,
        strategy=strategy,
        candles=val_res.candles,
        quality=val_res.quality,
        evaluated_at_utc=eval_utc,
    )
    assert sig.signalStatus == SignalStatus.LONG
    assert sig.entryReferencePrice == Decimal("125.00000000")
    assert sig.dataQuality.incompleteBarsExcluded == 1

    # Insufficient history (only 3 bars when EMA(5) needs >= 5) -> INSUFFICIENT_DATA
    short_raw = make_raw_candles(closes=[Decimal("100"), Decimal("101"), Decimal("102")], timeframe=Timeframe.M15, start_utc=start)
    val_short = validator.validate(
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.M15,
        raw_candles=short_raw,
        data_source="INLINE",
        evaluation_timestamp_utc=start + timedelta(minutes=45),
    )
    sig_insuff = evaluator.evaluate(
        correlation_id="corr-short-bars",
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.M15,
        strategy=strategy,
        candles=val_short.candles,
        quality=val_short.quality,
        evaluated_at_utc=start + timedelta(minutes=45),
    )
    assert sig_insuff.signalStatus == SignalStatus.INSUFFICIENT_DATA
    assert sig_insuff.direction == SignalDirection.NONE

    # Strategy referencing undeclared indicator fails cleanly as STRATEGY_INVALID
    broken_strategy = StrategyDefinition(
        strategyId="bad-strat",
        strategyVersion="1.0.0",
        strategySpecHash="a" * 64,
        name="INVALID_REF_TEST",
        allowedInstruments=["BTCUSD"],
        supportedTimeframes=[Timeframe.H1],
        allowedDirections=[RuleDirection.LONG],
        indicators=[IndicatorSpec(alias="ema_20", indicator=IndicatorType.EMA, period=3)],
        longRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="bad_cond",
                    lhs="non_existent_ind",
                    operator=ComparisonOperator.GT,
                    rhsType="CONSTANT",
                    rhsConstant=Decimal("0"),
                )
            ]
        ),
    )
    sig_bad = evaluator.evaluate(
        correlation_id="corr-bad-strat",
        instrument=ApprovedInstrument.BTCUSD,
        timeframe=Timeframe.H1,
        strategy=broken_strategy,
        candles=val_res.candles,
        quality=val_res.quality,
        evaluated_at_utc=eval_utc,
    )
    assert sig_bad.signalStatus == SignalStatus.STRATEGY_INVALID
    assert sig_bad.direction == SignalDirection.NONE


def test_crossover_and_all_supported_timeframes() -> None:
    validator, evaluator = _evaluator()
    start = datetime(2026, 3, 1, 0, 0, tzinfo=timezone.utc)

    # Crossover strategy: close CROSSES_ABOVE sma_3
    cross_strategy = StrategyDefinition(
        strategyId="cross-test-1",
        strategyVersion="1.0.0",
        strategySpecHash="b" * 64,
        name="EXAMPLE_CROSSOVER_TEST_ONLY",
        allowedInstruments=["BTCUSD"],
        supportedTimeframes=list(Timeframe),
        allowedDirections=[RuleDirection.LONG],
        indicators=[IndicatorSpec(alias="sma_3", indicator=IndicatorType.SMA, period=3)],
        longRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="cross_up",
                    lhs="close",
                    operator=ComparisonOperator.CROSSES_ABOVE,
                    rhsType="REFERENCE",
                    rhsReference="sma_3",
                )
            ]
        ),
        isExampleFixture=True,
    )

    # bar 2: close=100, sma_3=101.67 (below); bar 3: close=110, sma_3=104.0 (crosses above!)
    closes = [Decimal("105"), Decimal("100"), Decimal("100"), Decimal("110")]
    for tf in Timeframe:
        raw = make_raw_candles(closes=closes, symbol="BTC", timeframe=tf, start_utc=start)
        eval_utc = start + timedelta(seconds=tf.duration_seconds * len(closes))
        val = validator.validate(
            instrument=ApprovedInstrument.BTCUSD,
            timeframe=tf,
            raw_candles=raw,
            data_source="INLINE",
            evaluation_timestamp_utc=eval_utc,
        )
        sig = evaluator.evaluate(
            correlation_id=f"corr-{tf.value}",
            instrument=ApprovedInstrument.BTCUSD,
            timeframe=tf,
            strategy=cross_strategy,
            candles=val.candles,
            quality=val.quality,
            evaluated_at_utc=eval_utc,
        )
        assert sig.signalStatus == SignalStatus.LONG
        assert sig.direction == SignalDirection.LONG
        assert sig.timeframe == tf
