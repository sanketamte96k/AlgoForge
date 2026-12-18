"""Versioned REST request, signal evaluation, indicator, and error response schemas."""

from __future__ import annotations

from datetime import datetime, timezone
from decimal import Decimal
from enum import StrEnum
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.schemas.market_data import (
    ApprovedInstrument,
    DataQualitySummary,
    RawCandleInput,
    TickerSnapshot,
    Timeframe,
)
from app.schemas.strategy import IndicatorSpec, StrategyDefinition


class SignalStatus(StrEnum):
    LONG = "LONG"
    SHORT = "SHORT"
    NO_SIGNAL = "NO_SIGNAL"
    INVALID_DATA = "INVALID_DATA"
    INSUFFICIENT_DATA = "INSUFFICIENT_DATA"
    STRATEGY_INVALID = "STRATEGY_INVALID"


class SignalDirection(StrEnum):
    LONG = "LONG"
    SHORT = "SHORT"
    NONE = "NONE"


class IndicatorSeriesRequest(BaseModel):
    """Request payload for POST /api/v1/quant/indicators."""

    model_config = ConfigDict(extra="forbid")

    correlationId: str | None = Field(default=None, max_length=64)
    instrument: str = Field(..., min_length=2, max_length=16)
    timeframe: Timeframe
    dataSourceMode: Literal["INLINE", "JAVA_API"] | None = None
    candles: list[RawCandleInput] | None = Field(default=None, max_length=4000)
    ticker: TickerSnapshot | None = None
    fromUtc: datetime | None = None
    toUtc: datetime | None = None
    limit: int = Field(default=500, ge=1, le=4000)
    indicators: list[IndicatorSpec] = Field(..., min_length=1, max_length=32)
    allowIncompleteLatest: bool = False
    enforceFreshness: bool = False
    evaluationTimestampUtc: datetime | None = None
    maxStalenessSeconds: int | None = Field(default=None, ge=1, le=86400)

    @field_validator("fromUtc", "toUtc", "evaluationTimestampUtc")
    @classmethod
    def ensure_utc_timezone(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("Timestamps must include an explicit UTC timezone offset.")
        return value.astimezone(timezone.utc)


class IndicatorCalculationResponse(BaseModel):
    """Response payload for POST /api/v1/quant/indicators."""

    correlationId: str
    instrument: ApprovedInstrument
    canonicalSymbol: str
    timeframe: Timeframe
    evaluatedAtUtc: datetime
    sourceCandleOpenTimeUtc: datetime | None
    sourceCandleCloseTimeUtc: datetime | None
    values: dict[str, Decimal | None]
    warmUpSatisfied: dict[str, bool]
    dataQuality: DataQualitySummary
    engineVersion: str


class EvaluateSignalRequest(BaseModel):
    """Request payload for POST /api/v1/quant/signals/evaluate."""

    model_config = ConfigDict(extra="forbid")

    correlationId: str | None = Field(default=None, max_length=64)
    instrument: str = Field(..., min_length=2, max_length=16)
    timeframe: Timeframe
    strategy: StrategyDefinition
    dataSourceMode: Literal["INLINE", "JAVA_API"] | None = None
    candles: list[RawCandleInput] | None = Field(default=None, max_length=4000)
    ticker: TickerSnapshot | None = None
    fromUtc: datetime | None = None
    toUtc: datetime | None = None
    limit: int = Field(default=500, ge=1, le=4000)
    enforceFreshness: bool = True
    evaluationTimestampUtc: datetime | None = None
    maxStalenessSeconds: int | None = Field(default=None, ge=1, le=86400)

    @field_validator("fromUtc", "toUtc", "evaluationTimestampUtc")
    @classmethod
    def ensure_utc_timezone(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("Timestamps must include an explicit UTC timezone offset.")
        return value.astimezone(timezone.utc)


class ConditionEvaluationResult(BaseModel):
    conditionId: str
    description: str
    direction: Literal["LONG", "SHORT"]
    passed: bool
    lhs: str
    lhsValue: Decimal | None = None
    operator: str
    rhs: str
    rhsValue: Decimal | None = None
    detail: str


class SignalExplanation(BaseModel):
    summary: str
    passedConditions: list[ConditionEvaluationResult] = Field(default_factory=list)
    failedConditions: list[ConditionEvaluationResult] = Field(default_factory=list)
    blockedReason: str | None = None


class SignalEvaluationResponse(BaseModel):
    """
    Versioned, signal-only analytical evaluation contract returned to Java Spring Boot.
    Never represents an exchange order or execution authorization.
    """

    contractVersion: str = "1.0.0"
    signalId: str
    correlationId: str
    instrument: ApprovedInstrument
    canonicalSymbol: str
    timeframe: Timeframe
    direction: SignalDirection
    signalStatus: SignalStatus
    strategyId: str
    strategyVersion: str
    strategySpecHash: str
    evaluatedAtUtc: datetime
    sourceCandleOpenTimeUtc: datetime | None
    sourceCandleCloseTimeUtc: datetime | None
    indicatorSnapshot: dict[str, Decimal | None]
    entryReferencePrice: Decimal | None = None
    suggestedStopReference: Decimal | None = None
    suggestedTargetReference: Decimal | None = None
    explanation: SignalExplanation
    dataQuality: DataQualitySummary
    engineVersion: str
    analyticalOnly: bool = True
    isExampleFixture: bool = False


class HealthDependencyStatus(BaseModel):
    status: Literal["UP", "DOWN", "DEGRADED", "NOT_CHECKED"]
    detail: str


class QuantHealthResponse(BaseModel):
    status: Literal["UP", "DEGRADED"]
    engineName: str
    engineVersion: str
    liveTradingEnabled: bool = False
    exchangeAccess: str = "DISABLED"
    executionAuthority: str = "JAVA_SPRING_BOOT_PORTFOLIO_RISK_MANAGER"
    checkedAtUtc: datetime
    javaBackend: HealthDependencyStatus | None = None


class ApiFieldError(BaseModel):
    field: str
    message: str


class ApiErrorResponse(BaseModel):
    """Matches Java Spring Boot ApiErrorResponse schema."""

    success: bool = False
    code: str
    message: str
    status: int
    path: str
    timestampUtc: datetime
    correlationId: str | None = None
    fieldErrors: list[ApiFieldError] = Field(default_factory=list)
