"""Pydantic v2 schemas for Phase 16.4.3.9 forward paper-trading analytical operations."""

from __future__ import annotations

from datetime import datetime
from decimal import Decimal
from typing import Dict, List, Optional

from pydantic import BaseModel, ConfigDict, Field, field_validator

from app.schemas.market_data import resolve_approved_instrument


class PaperObservationInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    instrument_symbol: str = Field(..., min_length=2, max_length=32)
    bid_price: Decimal
    ask_price: Decimal
    mark_price: Decimal
    exchange_timestamp_utc: datetime
    ingested_at_utc: datetime


class PaperExecutionSampleInput(BaseModel):
    model_config = ConfigDict(extra="forbid")

    order_uuid: str = Field(..., min_length=1, max_length=64)
    strategy_version_uuid: str = Field(..., min_length=1, max_length=64)
    instrument_symbol: str = Field(..., min_length=2, max_length=32)

    @field_validator("instrument_symbol")
    @classmethod
    def validate_approved_symbol(cls, value: str) -> str:
        return resolve_approved_instrument(value).value
    status: str = Field(..., min_length=2, max_length=32)
    requested_price: Decimal = Field(..., gt=Decimal("0"))
    fill_price: Optional[Decimal] = None
    filled_qty: Decimal = Field(default=Decimal("0"), ge=Decimal("0"))
    remaining_qty: Decimal = Field(default=Decimal("0"), ge=Decimal("0"))
    simulated_fee: Decimal = Field(default=Decimal("0"), ge=Decimal("0"))
    realized_pnl: Decimal = Field(default=Decimal("0"))
    unrealized_pnl: Decimal = Field(default=Decimal("0"))
    funding_signed: Decimal = Field(default=Decimal("0"))
    signal_time_utc: Optional[datetime] = None
    order_created_utc: datetime
    filled_at_utc: Optional[datetime] = None


class PaperOpsAnalyzeRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")

    portfolio_uuid: str = Field(..., min_length=1, max_length=64)
    initial_capital_inr: Decimal = Field(default=Decimal("10000.00000000"), gt=Decimal("0"))
    equity_curve: List[Decimal] = Field(default_factory=list)
    stale_threshold_seconds: int = Field(default=60, ge=1, le=86400)
    evaluated_at_utc: datetime
    observations: List[PaperObservationInput] = Field(default_factory=list)
    executions: List[PaperExecutionSampleInput] = Field(default_factory=list)


class PaperObservationHealthResult(BaseModel):
    model_config = ConfigDict(extra="forbid")

    instrument_symbol: str
    status: str
    delay_ms: int
    stale: bool
    reason: Optional[str] = None


class StrategyAttributionSummary(BaseModel):
    model_config = ConfigDict(extra="forbid")

    strategy_version_uuid: str
    executions_count: int
    realized_gross_pnl: Decimal
    unrealized_gross_pnl: Decimal
    fees_paid: Decimal
    funding_signed: Decimal
    net_pnl: Decimal


class PaperExecutionQualitySummary(BaseModel):
    model_config = ConfigDict(extra="forbid")

    total_orders: int
    filled_orders: int
    partially_filled_orders: int
    rejected_orders: int
    cancelled_orders: int
    avg_signal_to_order_ms: Optional[int] = None
    avg_order_to_fill_ms: Optional[int] = None
    avg_slippage_bps: Decimal
    max_slippage_bps: Decimal
    partial_fill_ratio_pct: Decimal
    rejection_rate_pct: Decimal
    cancellation_rate_pct: Decimal
    unfilled_notional: Decimal
    simulation_label: str = "SIMULATED_PAPER_EXECUTION"


class PaperOpsAnalyzeResponse(BaseModel):
    model_config = ConfigDict(extra="forbid")

    portfolio_uuid: str
    evaluated_at_utc: datetime
    live_trading_enabled: bool = False
    simulation_only: bool = True
    feed_healthy_for_entries: bool
    observation_checks: List[PaperObservationHealthResult]
    peak_equity_inr: Decimal
    current_equity_inr: Decimal
    current_drawdown_pct: Decimal
    max_drawdown_pct: Decimal
    daily_loss_limit_breached: bool
    emergency_loss_threshold_breached: bool
    strategy_attribution: List[StrategyAttributionSummary]
    execution_quality: PaperExecutionQualitySummary
    symbol_breakdown: Dict[str, int]
