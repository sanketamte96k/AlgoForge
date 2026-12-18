"""Pydantic v2 contracts for the Phase 16.4.3.6 hybrid backtesting engine."""

from __future__ import annotations

from datetime import datetime, timezone
from decimal import Decimal
from enum import StrEnum
from typing import Literal

from pydantic import BaseModel, ConfigDict, Field, field_validator, model_validator

from app.schemas.market_data import (
    ApprovedInstrument,
    DataQualitySummary,
    RawCandleInput,
    Timeframe,
    resolve_approved_instrument,
)
from app.schemas.strategy import StrategyDefinition


class RunMode(StrEnum):
    FULL = "FULL"
    IN_SAMPLE = "IN_SAMPLE"
    OUT_OF_SAMPLE = "OUT_OF_SAMPLE"
    WALK_FORWARD = "WALK_FORWARD"


class ExecutionTimingPolicy(StrEnum):
    NEXT_BAR_OPEN = "NEXT_BAR_OPEN"
    SIGNAL_BAR_CLOSE = "SIGNAL_BAR_CLOSE"


class SameBarConflictPolicy(StrEnum):
    CONSERVATIVE_STOP_FIRST = "CONSERVATIVE_STOP_FIRST"


class IncompleteDataPolicy(StrEnum):
    REJECT = "REJECT"
    MARK_DEGRADED = "MARK_DEGRADED"


class BacktestLifecycleStatus(StrEnum):
    COMPLETED = "COMPLETED"
    FAILED = "FAILED"


class ContractSpecConfig(BaseModel):
    """Instrument contract constraints supplied from Java exchange_contract_specs."""

    model_config = ConfigDict(frozen=True)

    instrument: ApprovedInstrument
    contractType: Literal["LINEAR", "INVERSE", "OTHER_SUPPORTED"] = "LINEAR"
    tickSize: Decimal = Field(default=Decimal("0.5"), gt=Decimal("0"))
    lotSize: Decimal = Field(default=Decimal("0.001"), gt=Decimal("0"))
    minOrderQty: Decimal = Field(default=Decimal("0.001"), gt=Decimal("0"))
    maxExchangeLeverage: Decimal = Field(default=Decimal("20"), ge=Decimal("1"))
    contractMultiplier: Decimal = Field(default=Decimal("1"), gt=Decimal("0"))
    settlementCurrency: str = Field(default="INR", min_length=1, max_length=16)


class FundingRatePoint(BaseModel):
    """Historical exchange funding observation at a UTC settlement timestamp."""

    model_config = ConfigDict(frozen=True)

    instrument: ApprovedInstrument
    fundingTimeUtc: datetime
    fundingRate: Decimal = Field(..., ge=Decimal("-0.05"), le=Decimal("0.05"))

    @field_validator("fundingTimeUtc")
    @classmethod
    def ensure_utc(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("fundingTimeUtc must include timezone.")
        return value.astimezone(timezone.utc)


class BacktestCostConfig(BaseModel):
    """Explicit trading cost assumptions (never invents missing exchange fee/funding data)."""

    model_config = ConfigDict(frozen=True)

    makerFeeBps: Decimal = Field(default=Decimal("2"), ge=Decimal("0"), le=Decimal("500"))
    takerFeeBps: Decimal = Field(default=Decimal("5"), ge=Decimal("0"), le=Decimal("500"))
    slippageBps: Decimal = Field(default=Decimal("3"), ge=Decimal("0"), le=Decimal("500"))
    includeFunding: bool = True
    feeScheduleAvailable: bool = True
    useMakerEntry: bool = False
    useMakerExit: bool = False


class BacktestRiskConfig(BaseModel):
    """Isolated virtual research risk parameters (never authorizes live trading)."""

    model_config = ConfigDict(frozen=True)

    riskPerTradePct: Decimal = Field(default=Decimal("0.5000"), gt=Decimal("0"), le=Decimal("25"))
    maxDailyLossPct: Decimal = Field(default=Decimal("2.0000"), gt=Decimal("0"), le=Decimal("50"))
    emergencyLossPct: Decimal = Field(default=Decimal("3.0000"), gt=Decimal("0"), le=Decimal("100"))
    maxDrawdownPct: Decimal = Field(default=Decimal("8.0000"), gt=Decimal("0"), le=Decimal("100"))
    maxMarginUtilizationPct: Decimal = Field(default=Decimal("30.0000"), gt=Decimal("0"), le=Decimal("100"))
    maxInstrumentExposurePct: Decimal = Field(default=Decimal("40.0000"), gt=Decimal("0"), le=Decimal("100"))
    maxBtcEthExposurePct: Decimal = Field(default=Decimal("60.0000"), gt=Decimal("0"), le=Decimal("100"))
    maxLeverage: Decimal = Field(default=Decimal("5.0000"), ge=Decimal("1"), le=Decimal("50"))
    defaultStopPct: Decimal = Field(default=Decimal("0.0200"), gt=Decimal("0"), le=Decimal("0.5"))
    allowPartialFills: bool = False
    partialFillMaxVolumeShare: Decimal = Field(default=Decimal("0.25"), gt=Decimal("0"), le=Decimal("1"))


class BacktestSimulationRequest(BaseModel):
    """Complete deterministic request to simulate a strategy version on validated closed candles."""

    model_config = ConfigDict(extra="forbid")

    correlationId: str = Field(..., min_length=1, max_length=64)
    strategy: StrategyDefinition
    instruments: list[str] = Field(..., min_length=1, max_length=3)
    timeframe: Timeframe
    startDateUtc: datetime
    endDateUtc: datetime
    initialCapital: Decimal = Field(default=Decimal("10000.00000000"), gt=Decimal("0"))
    settlementCurrency: str = Field(default="INR", min_length=1, max_length=16)
    runMode: RunMode = RunMode.FULL
    executionTiming: ExecutionTimingPolicy = ExecutionTimingPolicy.NEXT_BAR_OPEN
    sameBarConflictPolicy: SameBarConflictPolicy = SameBarConflictPolicy.CONSERVATIVE_STOP_FIRST
    incompleteDataPolicy: IncompleteDataPolicy = IncompleteDataPolicy.REJECT
    costConfig: BacktestCostConfig = Field(default_factory=BacktestCostConfig)
    riskConfig: BacktestRiskConfig = Field(default_factory=BacktestRiskConfig)
    contractSpecs: dict[str, ContractSpecConfig] = Field(default_factory=dict)
    candlesByInstrument: dict[str, list[RawCandleInput]]
    fundingRates: list[FundingRatePoint] = Field(default_factory=list)
    evaluationTimestampUtc: datetime | None = None

    @field_validator("startDateUtc", "endDateUtc", "evaluationTimestampUtc")
    @classmethod
    def ensure_utc(cls, value: datetime | None) -> datetime | None:
        if value is None:
            return None
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("All timestamps must include UTC timezone offset.")
        return value.astimezone(timezone.utc)

    @model_validator(mode="after")
    def validate_scope(self) -> BacktestSimulationRequest:
        if self.startDateUtc >= self.endDateUtc:
            raise ValueError("startDateUtc must be strictly before endDateUtc.")
        normalized_insts: list[str] = []
        for raw in self.instruments:
            resolved = resolve_approved_instrument(raw).value
            if resolved not in normalized_insts:
                normalized_insts.append(resolved)
        self.instruments = normalized_insts
        return self


class SimulatedTradeRecord(BaseModel):
    tradeSeq: int
    instrument: ApprovedInstrument
    canonicalSymbol: str
    side: Literal["LONG", "SHORT"]
    contractType: Literal["LINEAR", "INVERSE", "OTHER_SUPPORTED"]
    settlementCurrency: str
    signalTimeUtc: datetime
    entryTimeUtc: datetime
    exitTimeUtc: datetime
    entryPrice: Decimal
    exitPrice: Decimal
    quantity: Decimal
    requestedQuantity: Decimal
    partialFill: bool = False
    leverageUsed: Decimal
    stopPrice: Decimal | None = None
    targetPrice: Decimal | None = None
    grossPnl: Decimal
    feeCost: Decimal
    fundingCost: Decimal
    slippageCost: Decimal
    netPnl: Decimal
    exitReason: str
    holdingSeconds: int


class BacktestEquityPoint(BaseModel):
    snapshotTimeUtc: datetime
    equity: Decimal
    cashBalance: Decimal
    realizedPnl: Decimal
    unrealizedPnl: Decimal
    usedMargin: Decimal
    availableMargin: Decimal
    cumulativeNetPnl: Decimal
    drawdownPct: Decimal


class BacktestRiskEventRecord(BaseModel):
    eventTimeUtc: datetime
    instrument: ApprovedInstrument | None = None
    eventType: Literal["RISK_REJECTED", "DAILY_LOSS_LOCK", "EMERGENCY_STOP", "DRAWDOWN_HALT", "MARGIN_CAP", "EXPOSURE_CAP"]
    reasonCode: str
    detail: str
    equityAtEvent: Decimal
    dailyLossPct: Decimal
    drawdownPct: Decimal
    marginUtilizationPct: Decimal


class DirectionPerformanceSummary(BaseModel):
    trades: int
    wins: int
    losses: int
    winRatePct: Decimal | None
    grossProfit: Decimal
    grossLoss: Decimal
    netPnl: Decimal


class InstrumentPerformanceSummary(BaseModel):
    instrument: ApprovedInstrument
    canonicalSymbol: str
    trades: int
    wins: int
    losses: int
    winRatePct: Decimal | None
    grossPnl: Decimal
    totalFees: Decimal
    totalSlippage: Decimal
    totalFunding: Decimal
    netPnl: Decimal


class DailyBacktestPnlSummary(BaseModel):
    pnlDateIst: str
    realizedPnl: Decimal
    unrealizedPnlEod: Decimal
    fees: Decimal
    slippage: Decimal
    fundingSigned: Decimal
    netPnl: Decimal
    tradesClosed: int
    equityEod: Decimal


class CostAssumptionsSummary(BaseModel):
    fullyCosted: bool
    feeScheduleAvailable: bool
    fundingHistoryAvailable: bool
    fundingObservationsCount: int
    assumptions: list[str] = Field(default_factory=list)


class LedgerReconciliationSummary(BaseModel):
    reconciled: bool
    initialCapital: Decimal
    realizedGrossPnl: Decimal
    totalFees: Decimal
    totalSlippage: Decimal
    netFundingSigned: Decimal
    endingUnrealizedPnl: Decimal
    expectedFinalEquity: Decimal
    observedFinalEquity: Decimal
    discrepancy: Decimal


class BacktestPerformanceMetrics(BaseModel):
    initialCapital: Decimal
    finalEquity: Decimal
    grossPnl: Decimal
    grossProfit: Decimal
    grossLoss: Decimal
    totalFees: Decimal
    totalSlippage: Decimal
    totalFunding: Decimal
    netPnl: Decimal
    netReturnPct: Decimal
    profitFactor: Decimal | None
    winRatePct: Decimal | None
    totalTrades: int
    winningTrades: int
    losingTrades: int
    averageWin: Decimal | None
    averageLoss: Decimal | None
    payoffRatio: Decimal | None
    expectancyPerTrade: Decimal | None
    maxDrawdownPct: Decimal
    cagrPct: Decimal | None
    sharpeRatio: Decimal | None
    sortinoRatio: Decimal | None
    calmarRatio: Decimal | None
    avgHoldingSeconds: int | None
    longPerformance: DirectionPerformanceSummary
    shortPerformance: DirectionPerformanceSummary
    instrumentBreakdown: list[InstrumentPerformanceSummary] = Field(default_factory=list)
    dailyPnl: list[DailyBacktestPnlSummary] = Field(default_factory=list)
    costAssumptions: CostAssumptionsSummary
    metricNotes: dict[str, str] = Field(default_factory=dict)


class BacktestSimulationResponse(BaseModel):
    """Authoritative hybrid simulation response returned to Java Spring Boot."""

    contractVersion: str = "1.0.0"
    correlationId: str
    status: BacktestLifecycleStatus
    degraded: bool = False
    errorMessage: str | None = None
    strategyId: str
    strategyVersion: str
    strategySpecHash: str
    timeframe: Timeframe
    runMode: RunMode
    executionTiming: ExecutionTimingPolicy
    sameBarConflictPolicy: SameBarConflictPolicy
    startDateUtc: datetime
    endDateUtc: datetime
    simulatedAtUtc: datetime
    settlementCurrency: str = "INR"
    vectorizedCandidateSignals: int = 0
    metrics: BacktestPerformanceMetrics
    trades: list[SimulatedTradeRecord] = Field(default_factory=list)
    equityCurve: list[BacktestEquityPoint] = Field(default_factory=list)
    riskEvents: list[BacktestRiskEventRecord] = Field(default_factory=list)
    dataQualityByInstrument: dict[str, DataQualitySummary] = Field(default_factory=dict)
    reconciliation: LedgerReconciliationSummary
    engineVersion: str
    simulationOnly: bool = True


class WalkForwardFoldWindow(BaseModel):
    foldIndex: int = Field(..., ge=1)
    inSampleStartUtc: datetime
    inSampleEndUtc: datetime
    outOfSampleStartUtc: datetime
    outOfSampleEndUtc: datetime

    @field_validator("inSampleStartUtc", "inSampleEndUtc", "outOfSampleStartUtc", "outOfSampleEndUtc")
    @classmethod
    def ensure_utc(cls, value: datetime) -> datetime:
        if value.tzinfo is None or value.utcoffset() is None:
            raise ValueError("Fold timestamps must include UTC timezone offset.")
        return value.astimezone(timezone.utc)

    @model_validator(mode="after")
    def validate_chronological_separation(self) -> WalkForwardFoldWindow:
        if self.inSampleStartUtc >= self.inSampleEndUtc:
            raise ValueError(f"Fold {self.foldIndex}: inSampleStartUtc must precede inSampleEndUtc.")
        if self.outOfSampleStartUtc >= self.outOfSampleEndUtc:
            raise ValueError(f"Fold {self.foldIndex}: outOfSampleStartUtc must precede outOfSampleEndUtc.")
        if self.outOfSampleStartUtc < self.inSampleEndUtc:
            raise ValueError(
                f"Fold {self.foldIndex}: outOfSampleStartUtc must not overlap in-sample period."
            )
        return self


class WalkForwardSimulationRequest(BaseModel):
    """Reproducible chronological walk-forward simulation separating IS & OOS runs."""

    model_config = ConfigDict(extra="forbid")

    correlationId: str = Field(..., min_length=1, max_length=64)
    splitMethod: Literal["ROLLING", "ANCHORED"]
    folds: list[WalkForwardFoldWindow] = Field(..., min_length=2, max_length=24)
    baseSimulation: BacktestSimulationRequest


class WalkForwardFoldResult(BaseModel):
    foldIndex: int
    inSampleResult: BacktestSimulationResponse
    outOfSampleResult: BacktestSimulationResponse
    passedFold: bool
    foldNote: str


class WalkForwardSimulationResponse(BaseModel):
    contractVersion: str = "1.0.0"
    correlationId: str
    splitMethod: Literal["ROLLING", "ANCHORED"]
    strategyId: str
    strategyVersion: str
    strategySpecHash: str
    stabilityScore: Decimal
    foldsPassed: int
    totalFolds: int
    foldResults: list[WalkForwardFoldResult]
    engineVersion: str
    simulationOnly: bool = True
