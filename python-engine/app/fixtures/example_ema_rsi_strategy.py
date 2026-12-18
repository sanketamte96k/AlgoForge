"""
Clearly identified EXAMPLE strategy specification fixture FOR TESTING ONLY.

Never automatically activated, never treated as an approved production strategy, and never
claimed to be profitable.
"""

from __future__ import annotations

import hashlib
from decimal import Decimal

from app.schemas.market_data import Timeframe
from app.schemas.strategy import (
    ComparisonOperator,
    DirectionRuleSet,
    IndicatorSpec,
    IndicatorType,
    RuleCondition,
    RuleDirection,
    StrategyDefinition,
)


def build_example_test_strategy(
    *,
    ema_fast_period: int = 3,
    ema_slow_period: int = 5,
    rsi_period: int = 4,
    atr_period: int = 4,
) -> StrategyDefinition:
    """Builds an example declarative strategy fixture exclusively for automated tests."""
    spec_seed = f"example-ema-rsi:{ema_fast_period}:{ema_slow_period}:{rsi_period}:{atr_period}"
    spec_hash = hashlib.sha256(spec_seed.encode("utf-8")).hexdigest()

    return StrategyDefinition(
        strategyId="01938900-test-7000-8000-000000000999",
        strategyVersion="0.1.0-test-fixture",
        strategySpecHash=spec_hash,
        name="EXAMPLE_TEST_FIXTURE_EMA_RSI_ATR_NOT_FOR_LIVE",
        allowedInstruments=["BTCUSD", "ETHUSD", "PAXGUSD"],
        supportedTimeframes=[Timeframe.M15, Timeframe.H1, Timeframe.H4],
        allowedDirections=[RuleDirection.LONG, RuleDirection.SHORT],
        allowIncompleteCandles=False,
        indicators=[
            IndicatorSpec(alias="ema_fast", indicator=IndicatorType.EMA, period=ema_fast_period),
            IndicatorSpec(alias="ema_slow", indicator=IndicatorType.EMA, period=ema_slow_period),
            IndicatorSpec(alias="rsi_main", indicator=IndicatorType.RSI, period=rsi_period),
            IndicatorSpec(alias="atr_main", indicator=IndicatorType.ATR, period=atr_period),
            IndicatorSpec(alias="rvol_main", indicator=IndicatorType.RVOL, period=4),
        ],
        longRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="long_trend",
                    lhs="ema_fast",
                    operator=ComparisonOperator.GT,
                    rhsType="REFERENCE",
                    rhsReference="ema_slow",
                    description="Fast EMA above slow EMA",
                ),
                RuleCondition(
                    id="long_rsi",
                    lhs="rsi_main",
                    operator=ComparisonOperator.GTE,
                    rhsType="CONSTANT",
                    rhsConstant=Decimal("55"),
                    description="RSI >= 55",
                ),
            ],
            stopAtrAlias="atr_main",
            stopAtrMultiplier=Decimal("1.5"),
            targetRiskRewardRatio=Decimal("2.0"),
        ),
        shortRules=DirectionRuleSet(
            allConditions=[
                RuleCondition(
                    id="short_trend",
                    lhs="ema_fast",
                    operator=ComparisonOperator.LT,
                    rhsType="REFERENCE",
                    rhsReference="ema_slow",
                    description="Fast EMA below slow EMA",
                ),
                RuleCondition(
                    id="short_rsi",
                    lhs="rsi_main",
                    operator=ComparisonOperator.LTE,
                    rhsType="CONSTANT",
                    rhsConstant=Decimal("45"),
                    description="RSI <= 45",
                ),
            ],
            stopAtrAlias="atr_main",
            stopAtrMultiplier=Decimal("1.5"),
            targetRiskRewardRatio=Decimal("2.0"),
        ),
        isExampleFixture=True,
    )
