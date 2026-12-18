"""Declarative, non-executable Pydantic v2 strategy specification contracts."""

from __future__ import annotations

import re
from decimal import Decimal
from enum import StrEnum
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.schemas.market_data import ApprovedInstrument, Timeframe, resolve_approved_instrument


_ALIAS_PATTERN = re.compile(r"^[A-Za-z][A-Za-z0-9_]{0,63}$")
_SHA256_PATTERN = re.compile(r"^[a-fA-F0-9]{64}$")

PRICE_FIELDS: frozenset[str] = frozenset({"open", "high", "low", "close", "volume"})


class IndicatorType(StrEnum):
    EMA = "EMA"
    SMA = "SMA"
    RSI = "RSI"
    ATR = "ATR"
    ADX = "ADX"
    BBANDS = "BBANDS"
    RVOL = "RVOL"
    SWING = "SWING"


class PriceSourceField(StrEnum):
    CLOSE = "close"
    HIGH = "high"
    LOW = "low"
    OPEN = "open"
    VOLUME = "volume"


class ComparisonOperator(StrEnum):
    GT = "GT"
    GTE = "GTE"
    LT = "LT"
    LTE = "LTE"
    EQ = "EQ"
    CROSSES_ABOVE = "CROSSES_ABOVE"
    CROSSES_BELOW = "CROSSES_BELOW"


class RuleDirection(StrEnum):
    LONG = "LONG"
    SHORT = "SHORT"


class IndicatorSpec(BaseModel):
    """Validated indicator declaration mapped to deterministic NumPy/pandas calculators."""

    model_config = ConfigDict(frozen=True)

    alias: str = Field(..., min_length=1, max_length=64)
    indicator: IndicatorType
    period: int = Field(default=14, ge=1, le=500)
    stdDev: Decimal = Field(default=Decimal("2.0"), ge=Decimal("0.1"), le=Decimal("10.0"))
    sourceField: PriceSourceField = PriceSourceField.CLOSE
    timeframe: Timeframe | None = None

    @field_validator("alias")
    @classmethod
    def validate_alias(cls, value: str) -> str:
        trimmed = value.strip()
        if not _ALIAS_PATTERN.match(trimmed):
            raise ValueError(
                f"Invalid indicator alias '{value}'. Must start with a letter and use [A-Za-z0-9_]."
            )
        if trimmed.lower() in PRICE_FIELDS:
            raise ValueError(f"Indicator alias '{trimmed}' collides with reserved OHLCV field names.")
        return trimmed

    @model_validator(mode="after")
    def validate_indicator_specific_periods(self) -> IndicatorSpec:
        if self.indicator in {IndicatorType.RSI, IndicatorType.ATR, IndicatorType.ADX, IndicatorType.BBANDS, IndicatorType.RVOL}:
            if self.period < 2:
                raise ValueError(f"Indicator {self.indicator} requires period >= 2 (got {self.period}).")
        return self

    def output_keys(self) -> set[str]:
        """Returns valid reference keys produced by this indicator definition."""
        if self.indicator == IndicatorType.ADX:
            return {self.alias, f"{self.alias}.adx", f"{self.alias}.plus_di", f"{self.alias}.minus_di"}
        if self.indicator == IndicatorType.BBANDS:
            return {
                f"{self.alias}.upper",
                f"{self.alias}.middle",
                f"{self.alias}.lower",
                f"{self.alias}.bandwidth",
                f"{self.alias}.percent_b",
            }
        if self.indicator == IndicatorType.SWING:
            return {f"{self.alias}.high", f"{self.alias}.low"}
        return {self.alias}

    def minimum_closed_bars(self) -> int:
        """Exact minimum closed candles needed for a non-NaN value on the latest bar."""
        if self.indicator == IndicatorType.EMA:
            return self.period
        if self.indicator == IndicatorType.SMA:
            return self.period
        if self.indicator == IndicatorType.RSI:
            return self.period + 1
        if self.indicator == IndicatorType.ATR:
            return self.period + 1
        if self.indicator == IndicatorType.ADX:
            return 2 * self.period
        if self.indicator == IndicatorType.BBANDS:
            return self.period
        if self.indicator == IndicatorType.RVOL:
            # Uses strictly prior `period` closed bars as baseline for current bar t
            return self.period + 1
        if self.indicator == IndicatorType.SWING:
            # Uses strictly prior `period` closed bars [t-period .. t-1]
            return self.period + 1
        return self.period


class RuleCondition(BaseModel):
    """Single deterministic declarative comparison between fields/indicators or constants."""

    model_config = ConfigDict(frozen=True)

    id: str = Field(..., min_length=1, max_length=64)
    lhs: str = Field(..., min_length=1, max_length=80)
    operator: ComparisonOperator
    rhsType: Literal["REFERENCE", "CONSTANT"] = "REFERENCE"
    rhsReference: str | None = Field(default=None, max_length=80)
    rhsConstant: Decimal | None = None
    description: str | None = Field(default=None, max_length=255)

    @model_validator(mode="after")
    def validate_rhs_mode(self) -> RuleCondition:
        if self.rhsType == "REFERENCE":
            if not self.rhsReference or not self.rhsReference.strip():
                raise ValueError(f"Condition '{self.id}': rhsReference is required when rhsType='REFERENCE'.")
            if self.rhsConstant is not None:
                raise ValueError(f"Condition '{self.id}': rhsConstant must be omitted when rhsType='REFERENCE'.")
        else:
            if self.rhsConstant is None:
                raise ValueError(f"Condition '{self.id}': rhsConstant is required when rhsType='CONSTANT'.")
            if self.rhsReference is not None:
                raise ValueError(f"Condition '{self.id}': rhsReference must be omitted when rhsType='CONSTANT'.")
        return self


class DirectionRuleSet(BaseModel):
    """Boolean conjunction (AND) of validated conditions plus optional ATR stop/target geometry."""

    model_config = ConfigDict(frozen=True)

    allConditions: list[RuleCondition] = Field(..., min_length=1, max_length=32)
    stopAtrAlias: str | None = Field(default=None, max_length=64)
    stopAtrMultiplier: Decimal | None = Field(default=None, gt=Decimal("0"), le=Decimal("20"))
    targetRiskRewardRatio: Decimal | None = Field(default=None, gt=Decimal("0"), le=Decimal("20"))


class StrategyDefinition(BaseModel):
    """Immutable declarative strategy definition supplied by Java Spring Boot."""

    model_config = ConfigDict(frozen=True)

    strategyId: str = Field(..., min_length=1, max_length=64)
    strategyVersion: str = Field(..., min_length=1, max_length=32)
    strategySpecHash: str = Field(..., min_length=64, max_length=64)
    name: str = Field(..., min_length=1, max_length=120)
    allowedInstruments: list[str] = Field(..., min_length=1, max_length=10)
    supportedTimeframes: list[Timeframe] = Field(..., min_length=1, max_length=7)
    allowedDirections: list[RuleDirection] = Field(..., min_length=1, max_length=2)
    allowIncompleteCandles: bool = False
    indicators: list[IndicatorSpec] = Field(default_factory=list, max_length=32)
    longRules: DirectionRuleSet | None = None
    shortRules: DirectionRuleSet | None = None
    isExampleFixture: bool = False

    @field_validator("strategySpecHash")
    @classmethod
    def validate_sha256_hash(cls, value: str) -> str:
        trimmed = value.strip().lower()
        if not _SHA256_PATTERN.match(trimmed):
            raise ValueError("strategySpecHash must be a valid 64-character SHA-256 hex digest.")
        return trimmed

    @field_validator("allowedInstruments")
    @classmethod
    def validate_approved_instruments(cls, values: list[str]) -> list[str]:
        normalized: list[str] = []
        for raw in values:
            resolved = resolve_approved_instrument(raw)
            if resolved.value not in normalized:
                normalized.append(resolved.value)
        return normalized

    def normalized_instruments(self) -> list[ApprovedInstrument]:
        return [resolve_approved_instrument(item) for item in self.allowedInstruments]
