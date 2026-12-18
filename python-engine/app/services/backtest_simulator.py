"""
Authoritative event-driven historical backtest simulator (Phase 16.4.3.6 Component B).

Strictly research/simulation only:
- Never executes real orders or connects to exchange APIs.
- All financial accounting (positions, fees, slippage, funding, margin, P&L, equity) uses exact
  ``Decimal`` arithmetic and reconciles every event deterministically.
- Enforces isolated virtual research risk controls and conservative intrabar conflict rules.
"""

from __future__ import annotations

from dataclasses import dataclass
from datetime import datetime, timezone
from decimal import Decimal, ROUND_DOWN, ROUND_HALF_UP
from typing import Literal
from zoneinfo import ZoneInfo

from app.config import Settings
from app.schemas.backtest import (
    BacktestEquityPoint,
    BacktestLifecycleStatus,
    BacktestRiskConfig,
    BacktestRiskEventRecord,
    BacktestSimulationRequest,
    BacktestSimulationResponse,
    ContractSpecConfig,
    ExecutionTimingPolicy,
    IncompleteDataPolicy,
    SameBarConflictPolicy,
    SimulatedTradeRecord,
)
from app.schemas.market_data import (
    ApprovedInstrument,
    DataQualitySummary,
    MarketDataQualityStatus,
    NormalizedCandle,
    resolve_approved_instrument,
    to_canonical_symbol,
)
from app.services.backtest_analytics import compute_backtest_analytics
from app.services.backtest_vectorized import CandidateSignal, VectorizedPreparedSeries, VectorizedResearchPreparer
from app.services.market_data_validator import MarketDataQualityValidator
from app.services.strategy_evaluator import StrategyEvaluator

IST_ZONE = ZoneInfo("Asia/Kolkata")
MONEY_QUANT = Decimal("0.00000001")
RATIO_QUANT = Decimal("0.0001")
QTY_QUANT = Decimal("0.000000000001")
TEN_THOUSAND = Decimal("10000")
HUNDRED = Decimal("100")


def _qm(v: Decimal) -> Decimal:
    return v.quantize(MONEY_QUANT, rounding=ROUND_HALF_UP)


def _qr(v: Decimal) -> Decimal:
    return v.quantize(RATIO_QUANT, rounding=ROUND_HALF_UP)


def _qq(v: Decimal) -> Decimal:
    return v.quantize(QTY_QUANT, rounding=ROUND_DOWN)


def _quantize_to_lot(raw_qty: Decimal, lot_size: Decimal) -> Decimal:
    if lot_size <= Decimal("0"):
        return _qq(raw_qty)
    steps = (raw_qty / lot_size).to_integral_value(rounding=ROUND_DOWN)
    return _qq(steps * lot_size)


@dataclass
class _OpenPosition:
    instrument: ApprovedInstrument
    spec: ContractSpecConfig
    side: Literal["LONG", "SHORT"]
    signal_time_utc: datetime
    entry_time_utc: datetime
    entry_price: Decimal
    quantity: Decimal
    requested_quantity: Decimal
    partial_fill: bool
    leverage_used: Decimal
    locked_margin: Decimal
    stop_price: Decimal
    target_price: Decimal | None
    entry_fee: Decimal
    entry_slippage: Decimal
    funding_cost_accrued: Decimal = Decimal("0")
    skip_exit_on_bar_open: datetime | None = None

    def unrealized_pnl(self, mark_price: Decimal) -> Decimal:
        diff = (mark_price - self.entry_price) if self.side == "LONG" else (self.entry_price - mark_price)
        return diff * self.quantity * self.spec.contractMultiplier


@dataclass
class _PendingEntry:
    signal: CandidateSignal


class BacktestSimulatorService:
    """Runs hybrid vectorized-signal + chronological event-driven backtest simulations."""

    def __init__(
        self,
        settings: Settings,
        validator: MarketDataQualityValidator,
        strategy_evaluator: StrategyEvaluator,
        vectorized_preparer: VectorizedResearchPreparer,
    ) -> None:
        self._settings = settings
        self._validator = validator
        self._strategy_evaluator = strategy_evaluator
        self._vectorized = vectorized_preparer

    def simulate(self, request: BacktestSimulationRequest) -> BacktestSimulationResponse:
        sim_now = (request.evaluationTimestampUtc or datetime.now(timezone.utc)).astimezone(timezone.utc)
        resolved_instruments = [resolve_approved_instrument(s) for s in request.instruments]

        # 1. Validate historical data & strategy compatibility per instrument (strict zero look-ahead)
        prepared_map: dict[ApprovedInstrument, VectorizedPreparedSeries] = {}
        quality_map: dict[str, DataQualitySummary] = {}
        degraded = False
        failure_reasons: list[str] = []

        for inst in resolved_instruments:
            strat_errors = self._strategy_evaluator.validate_strategy(request.strategy, inst, request.timeframe)
            if strat_errors:
                failure_reasons.extend(strat_errors)

            raw_candles = self._lookup_candles(request.candlesByInstrument, inst)
            # Filter strictly inside requested [startDateUtc, endDateUtc) before validator check
            bounded_raw = [
                c for c in raw_candles if request.startDateUtc <= c.openTimeUtc and c.closeTimeUtc <= request.endDateUtc
            ]

            validation = self._validator.validate(
                instrument=inst,
                timeframe=request.timeframe,
                raw_candles=bounded_raw,
                data_source="INLINE",
                allow_incomplete_candles=request.strategy.allowIncompleteCandles,
                enforce_freshness=False,
                evaluation_timestamp_utc=request.endDateUtc,
            )
            quality_map[inst.value] = validation.quality

            min_required = self._strategy_evaluator.required_closed_bars(request.strategy)
            if validation.quality.status == MarketDataQualityStatus.INVALID_DATA:
                if request.incompleteDataPolicy == IncompleteDataPolicy.REJECT:
                    failure_reasons.append(
                        f"{inst.value} rejected due to INVALID_DATA: {'; '.join(validation.quality.issues[:3])}"
                    )
                else:
                    degraded = True
            if len(validation.candles) < min_required:
                failure_reasons.append(
                    f"{inst.value} insufficient closed candles ({len(validation.candles)}/{min_required} required)."
                )

            if validation.candles and len(validation.candles) >= min_required and not strat_errors:
                prepared_map[inst] = self._vectorized.prepare(
                    instrument=inst,
                    candles=validation.candles,
                    strategy=request.strategy,
                )

        if failure_reasons or len(prepared_map) != len(resolved_instruments):
            empty_metrics, empty_recon = compute_backtest_analytics(
                initial_capital=request.initialCapital,
                final_equity=request.initialCapital,
                realized_gross_pnl=Decimal("0"),
                total_fees=Decimal("0"),
                total_slippage=Decimal("0"),
                net_funding_signed=Decimal("0"),
                ending_unrealized_pnl=Decimal("0"),
                trades=[],
                equity_curve=[],
                cost_config=request.costConfig,
                funding_observations_count=len(request.fundingRates),
                start_date_utc=request.startDateUtc,
                end_date_utc=request.endDateUtc,
            )
            return BacktestSimulationResponse(
                correlationId=request.correlationId,
                status=BacktestLifecycleStatus.FAILED,
                degraded=degraded,
                errorMessage="; ".join(failure_reasons) or "Backtest data validation failed.",
                strategyId=request.strategy.strategyId,
                strategyVersion=request.strategy.strategyVersion,
                strategySpecHash=request.strategy.strategySpecHash,
                timeframe=request.timeframe,
                runMode=request.runMode,
                executionTiming=request.executionTiming,
                sameBarConflictPolicy=request.sameBarConflictPolicy,
                startDateUtc=request.startDateUtc,
                endDateUtc=request.endDateUtc,
                simulatedAtUtc=sim_now,
                settlementCurrency=request.settlementCurrency,
                vectorizedCandidateSignals=0,
                metrics=empty_metrics,
                trades=[],
                equityCurve=[],
                riskEvents=[],
                dataQualityByInstrument=quality_map,
                reconciliation=empty_recon,
                engineVersion=self._settings.engine_version,
            )

        # 2. Build chronological bar event timeline across all approved instruments
        bar_lookup: dict[tuple[datetime, ApprovedInstrument], tuple[int, NormalizedCandle]] = {}
        all_times_set: set[datetime] = set()
        for inst, prep in prepared_map.items():
            for idx, bar in enumerate(prep.candles):
                bar_lookup[(bar.openTimeUtc, inst)] = (idx, bar)
                all_times_set.add(bar.openTimeUtc)
        sorted_times = sorted(all_times_set)

        total_candidates = sum(prep.total_candidates for prep in prepared_map.values())

        # Organize funding observations by (instrument, openTimeUtc-matching interval)
        funding_by_inst: dict[ApprovedInstrument, list[tuple[datetime, Decimal]]] = {}
        for fpt in request.fundingRates:
            if request.startDateUtc <= fpt.fundingTimeUtc <= request.endDateUtc:
                funding_by_inst.setdefault(fpt.instrument, []).append((fpt.fundingTimeUtc, fpt.fundingRate))
        applied_funding_indices: dict[ApprovedInstrument, set[int]] = {inst: set() for inst in resolved_instruments}

        # Initialize isolated virtual accounting state
        initial_capital = request.initialCapital
        realized_gross_pnl = Decimal("0")
        total_fees = Decimal("0")
        total_slippage = Decimal("0")
        net_funding_signed = Decimal("0")  # positive = net credit, negative = net charge
        peak_equity = initial_capital

        open_positions: dict[ApprovedInstrument, _OpenPosition] = {}
        pending_entries: dict[ApprovedInstrument, _PendingEntry] = {}
        latest_mark_prices: dict[ApprovedInstrument, Decimal] = {}
        closed_trades: list[SimulatedTradeRecord] = []
        equity_curve: list[BacktestEquityPoint] = []
        risk_events: list[BacktestRiskEventRecord] = []

        current_ist_date: str | None = None
        sod_equity_ist = initial_capital
        daily_loss_locked = False
        simulation_halted = False
        trade_seq = 0

        def wallet_balance() -> Decimal:
            return initial_capital + realized_gross_pnl - total_fees - total_slippage + net_funding_signed

        def current_unrealized() -> Decimal:
            return sum(
                (pos.unrealized_pnl(latest_mark_prices.get(inst, pos.entry_price)) for inst, pos in open_positions.items()),
                Decimal("0"),
            )

        def current_used_margin() -> Decimal:
            return sum((pos.locked_margin for pos in open_positions.values()), Decimal("0"))

        def current_equity() -> Decimal:
            return wallet_balance() + current_unrealized()

        def close_position(
            pos: _OpenPosition,
            *,
            exit_time_utc: datetime,
            exit_price: Decimal,
            exit_reason: str,
        ) -> None:
            nonlocal realized_gross_pnl, total_fees, total_slippage, trade_seq
            diff = (exit_price - pos.entry_price) if pos.side == "LONG" else (pos.entry_price - exit_price)
            gross = _qm(diff * pos.quantity * pos.spec.contractMultiplier)

            exit_notional = exit_price * pos.quantity * pos.spec.contractMultiplier
            exit_fee_bps = (
                request.costConfig.makerFeeBps
                if request.costConfig.useMakerExit
                else request.costConfig.takerFeeBps
            )
            exit_fee = _qm(exit_notional * exit_fee_bps / TEN_THOUSAND)
            exit_slippage = _qm(exit_notional * request.costConfig.slippageBps / TEN_THOUSAND)

            trade_fees = _qm(pos.entry_fee + exit_fee)
            trade_slippage = _qm(pos.entry_slippage + exit_slippage)
            trade_funding_cost = _qm(pos.funding_cost_accrued)
            trade_net = _qm(gross - trade_fees - trade_slippage - trade_funding_cost)

            realized_gross_pnl += gross
            total_fees += exit_fee
            total_slippage += exit_slippage

            trade_seq += 1
            holding_sec = max(0, int((exit_time_utc - pos.entry_time_utc).total_seconds()))
            closed_trades.append(
                SimulatedTradeRecord(
                    tradeSeq=trade_seq,
                    instrument=pos.instrument,
                    canonicalSymbol=to_canonical_symbol(pos.instrument),
                    side=pos.side,
                    contractType=pos.spec.contractType,
                    settlementCurrency=request.settlementCurrency,
                    signalTimeUtc=pos.signal_time_utc,
                    entryTimeUtc=pos.entry_time_utc,
                    exitTimeUtc=exit_time_utc,
                    entryPrice=_qm(pos.entry_price),
                    exitPrice=_qm(exit_price),
                    quantity=pos.quantity,
                    requestedQuantity=pos.requested_quantity,
                    partialFill=pos.partial_fill,
                    leverageUsed=pos.leverage_used,
                    stopPrice=_qm(pos.stop_price),
                    targetPrice=_qm(pos.target_price) if pos.target_price is not None else None,
                    grossPnl=gross,
                    feeCost=trade_fees,
                    fundingCost=trade_funding_cost,
                    slippageCost=trade_slippage,
                    netPnl=trade_net,
                    exitReason=exit_reason,
                    holdingSeconds=holding_sec,
                )
            )
            open_positions.pop(pos.instrument, None)

        def try_open_entry(
            *,
            signal: CandidateSignal,
            fill_time_utc: datetime,
            fill_price: Decimal,
            bar_volume: Decimal,
            is_signal_bar_close: bool,
        ) -> None:
            nonlocal total_fees, total_slippage

            inst = signal.instrument
            spec = self._resolve_contract_spec(request.contractSpecs, inst)
            eq_now = current_equity()
            used_m = current_used_margin()
            avail_m = eq_now - used_m
            dd_pct = self._drawdown_pct(eq_now, peak_equity)
            daily_l_pct = self._daily_loss_pct(eq_now, sod_equity_ist)
            margin_util = (used_m / eq_now * HUNDRED) if eq_now > Decimal("0") else HUNDRED

            if simulation_halted or daily_loss_locked:
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="DAILY_LOSS_LOCK" if daily_loss_locked else "EMERGENCY_STOP",
                        reasonCode="DAILY_LOSS_LOCKED" if daily_loss_locked else "SIMULATION_HALTED",
                        detail="New entry blocked because risk lock is active.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            # If opposite direction open position exists, close before flipping; if same direction, skip duplicate entry.
            existing = open_positions.get(inst)
            if existing is not None:
                if existing.side == signal.direction:
                    return
                close_position(
                    existing,
                    exit_time_utc=fill_time_utc,
                    exit_price=fill_price,
                    exit_reason="SIGNAL_REVERSAL",
                )
                eq_now = current_equity()
                used_m = current_used_margin()
                avail_m = eq_now - used_m
                margin_util = (used_m / eq_now * HUNDRED) if eq_now > Decimal("0") else HUNDRED

            stop_price = signal.stop_price_ref
            if stop_price is None:
                stop_offset = fill_price * request.riskConfig.defaultStopPct
                stop_price = (fill_price - stop_offset) if signal.direction == "LONG" else (fill_price + stop_offset)
                stop_price = max(MONEY_QUANT, stop_price)

            stop_distance = abs(fill_price - stop_price)
            if stop_distance <= Decimal("0"):
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="RISK_REJECTED",
                        reasonCode="INVALID_STOP_DISTANCE",
                        detail="Computed stop distance is zero; entry rejected.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            if eq_now <= Decimal("0"):
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="RISK_REJECTED",
                        reasonCode="NON_POSITIVE_EQUITY",
                        detail="Equity is non-positive; entry rejected.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            risk_budget = eq_now * (request.riskConfig.riskPerTradePct / HUNDRED)
            raw_qty = risk_budget / (stop_distance * spec.contractMultiplier)
            desired_qty = _quantize_to_lot(raw_qty, spec.lotSize)
            if desired_qty < spec.minOrderQty:
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="RISK_REJECTED",
                        reasonCode="BELOW_MIN_ORDER_QTY",
                        detail=f"Sized qty {desired_qty} < minOrderQty {spec.minOrderQty}.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            # Optional partial fill guard on thin candle volume
            fill_qty = desired_qty
            is_partial = False
            if request.riskConfig.allowPartialFills and bar_volume > Decimal("0"):
                max_vol_qty = _quantize_to_lot(
                    bar_volume * request.riskConfig.partialFillMaxVolumeShare, spec.lotSize
                )
                if max_vol_qty < desired_qty:
                    if max_vol_qty < spec.minOrderQty:
                        risk_events.append(
                            BacktestRiskEventRecord(
                                eventTimeUtc=fill_time_utc,
                                instrument=inst,
                                eventType="RISK_REJECTED",
                                reasonCode="INSUFFICIENT_BAR_LIQUIDITY",
                                detail=f"Max partial qty {max_vol_qty} < minOrderQty {spec.minOrderQty}.",
                                equityAtEvent=_qm(eq_now),
                                dailyLossPct=daily_l_pct,
                                drawdownPct=dd_pct,
                                marginUtilizationPct=_qr(margin_util),
                            )
                        )
                        return
                    fill_qty = max_vol_qty
                    is_partial = True

            notional = fill_price * fill_qty * spec.contractMultiplier

            # Single-instrument exposure check (default 40%)
            max_inst_notional = eq_now * (request.riskConfig.maxInstrumentExposurePct / HUNDRED)
            if notional > max_inst_notional:
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="EXPOSURE_CAP",
                        reasonCode="SINGLE_INSTRUMENT_EXPOSURE_EXCEEDED",
                        detail=f"Notional {_qm(notional)} exceeds {request.riskConfig.maxInstrumentExposurePct}% cap {_qm(max_inst_notional)}.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            # BTC + ETH combined exposure check (default 60%)
            if inst in {ApprovedInstrument.BTCUSD, ApprovedInstrument.ETHUSD}:
                existing_btc_eth = sum(
                    (
                        latest_mark_prices.get(p_inst, p.entry_price) * p.quantity * p.spec.contractMultiplier
                        for p_inst, p in open_positions.items()
                        if p_inst in {ApprovedInstrument.BTCUSD, ApprovedInstrument.ETHUSD}
                    ),
                    Decimal("0"),
                )
                max_combined = eq_now * (request.riskConfig.maxBtcEthExposurePct / HUNDRED)
                if existing_btc_eth + notional > max_combined:
                    risk_events.append(
                        BacktestRiskEventRecord(
                            eventTimeUtc=fill_time_utc,
                            instrument=inst,
                            eventType="EXPOSURE_CAP",
                            reasonCode="BTC_ETH_COMBINED_EXPOSURE_EXCEEDED",
                            detail=f"Combined BTC+ETH notional exceeds {request.riskConfig.maxBtcEthExposurePct}% cap.",
                            equityAtEvent=_qm(eq_now),
                            dailyLossPct=daily_l_pct,
                            drawdownPct=dd_pct,
                            marginUtilizationPct=_qr(margin_util),
                        )
                    )
                    return

            effective_leverage = min(request.riskConfig.maxLeverage, spec.maxExchangeLeverage)
            needed_margin = _qm(notional / effective_leverage)

            entry_fee_bps = (
                request.costConfig.makerFeeBps
                if request.costConfig.useMakerEntry
                else request.costConfig.takerFeeBps
            )
            entry_fee = _qm(notional * entry_fee_bps / TEN_THOUSAND)
            entry_slippage = _qm(notional * request.costConfig.slippageBps / TEN_THOUSAND)

            if needed_margin + entry_fee + entry_slippage > avail_m:
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="MARGIN_CAP",
                        reasonCode="INSUFFICIENT_AVAILABLE_MARGIN",
                        detail=f"Required margin+cost {_qm(needed_margin + entry_fee + entry_slippage)} > available {_qm(avail_m)}.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            new_used_margin = used_m + needed_margin
            post_util = (new_used_margin / eq_now) * HUNDRED
            if post_util > request.riskConfig.maxMarginUtilizationPct:
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=fill_time_utc,
                        instrument=inst,
                        eventType="MARGIN_CAP",
                        reasonCode="MARGIN_UTILIZATION_LIMIT_EXCEEDED",
                        detail=f"Post-entry utilization {_qr(post_util)}% exceeds {request.riskConfig.maxMarginUtilizationPct}% limit.",
                        equityAtEvent=_qm(eq_now),
                        dailyLossPct=daily_l_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
                return

            # Entry accepted: book entry fees & slippage and lock margin cleanly
            total_fees += entry_fee
            total_slippage += entry_slippage
            open_positions[inst] = _OpenPosition(
                instrument=inst,
                spec=spec,
                side=signal.direction,
                signal_time_utc=signal.signal_close_time_utc,
                entry_time_utc=fill_time_utc,
                entry_price=fill_price,
                quantity=fill_qty,
                requested_quantity=desired_qty,
                partial_fill=is_partial,
                leverage_used=effective_leverage,
                locked_margin=needed_margin,
                stop_price=stop_price,
                target_price=signal.target_price_ref,
                entry_fee=entry_fee,
                entry_slippage=entry_slippage,
                skip_exit_on_bar_open=fill_time_utc if is_signal_bar_close else None,
            )

        # 3. Authoritative chronological event loop across all timestamps
        for ts in sorted_times:
            # Handle IST trading-day boundary reset for daily loss lock
            ist_day = ts.astimezone(IST_ZONE).date().isoformat()
            if ist_day != current_ist_date:
                current_ist_date = ist_day
                sod_equity_ist = current_equity()
                if not simulation_halted:
                    daily_loss_locked = False

            latest_close_ts: datetime | None = None

            for inst in resolved_instruments:
                entry = bar_lookup.get((ts, inst))
                if entry is None:
                    continue
                bar_idx, bar = entry
                latest_mark_prices[inst] = bar.close
                if latest_close_ts is None or bar.closeTimeUtc > latest_close_ts:
                    latest_close_ts = bar.closeTimeUtc

                # (a) Execute pending NEXT_BAR_OPEN entries queued from bar[t-1] at bar.openTimeUtc
                if not simulation_halted and inst in pending_entries:
                    pend = pending_entries.pop(inst)
                    try_open_entry(
                        signal=pend.signal,
                        fill_time_utc=bar.openTimeUtc,
                        fill_price=bar.open,
                        bar_volume=bar.volume,
                        is_signal_bar_close=False,
                    )

                # (b) Apply historical funding events occurring during [bar.openTimeUtc, bar.closeTimeUtc]
                if request.costConfig.includeFunding and inst in open_positions:
                    pos = open_positions[inst]
                    for f_idx, (f_time, f_rate) in enumerate(funding_by_inst.get(inst, [])):
                        if f_idx in applied_funding_indices[inst]:
                            continue
                        if bar.openTimeUtc <= f_time <= bar.closeTimeUtc and f_time >= pos.entry_time_utc:
                            applied_funding_indices[inst].add(f_idx)
                            pos_notional = bar.close * pos.quantity * pos.spec.contractMultiplier
                            # Positive fundingRate: LONGS pay (+cost), SHORTS receive (-cost / +credit)
                            signed_cost = _qm(
                                pos_notional * f_rate * (Decimal("1") if pos.side == "LONG" else Decimal("-1"))
                            )
                            pos.funding_cost_accrued += signed_cost
                            net_funding_signed -= signed_cost

                # (c) Check intrabar Stop-Loss & Take-Profit with conservative conflict handling
                if inst in open_positions:
                    pos = open_positions[inst]
                    if pos.skip_exit_on_bar_open != bar.openTimeUtc:
                        exit_info = self._check_intrabar_exit(pos, bar, request.sameBarConflictPolicy)
                        if exit_info is not None:
                            exit_price, exit_reason = exit_info
                            close_position(
                                pos,
                                exit_time_utc=bar.closeTimeUtc,
                                exit_price=exit_price,
                                exit_reason=exit_reason,
                            )

                # (d) Observe closed-bar candidate signal (no future peek beyond bar_idx)
                if not simulation_halted:
                    cand = prepared_map[inst].candidates_by_bar_index.get(bar_idx)
                    if cand is not None:
                        if request.executionTiming == ExecutionTimingPolicy.SIGNAL_BAR_CLOSE:
                            try_open_entry(
                                signal=cand,
                                fill_time_utc=bar.closeTimeUtc,
                                fill_price=bar.close,
                                bar_volume=bar.volume,
                                is_signal_bar_close=True,
                            )
                        else:
                            pending_entries[inst] = _PendingEntry(signal=cand)

            # (e) End-of-step portfolio mark-to-market, drawdown, emergency loss & daily lock evaluation
            eq = current_equity()
            if eq > peak_equity:
                peak_equity = eq

            dd_pct = self._drawdown_pct(eq, peak_equity)
            daily_loss_pct = self._daily_loss_pct(eq, sod_equity_ist)
            total_loss_pct = self._daily_loss_pct(eq, initial_capital)
            used_m = current_used_margin()
            avail_m = max(Decimal("0"), eq - used_m)
            margin_util = (used_m / eq * HUNDRED) if eq > Decimal("0") else HUNDRED
            snap_ts = latest_close_ts or ts

            if not simulation_halted and (
                total_loss_pct >= request.riskConfig.emergencyLossPct
                or dd_pct >= request.riskConfig.maxDrawdownPct
            ):
                breach_type = (
                    "EMERGENCY_STOP"
                    if total_loss_pct >= request.riskConfig.emergencyLossPct
                    else "DRAWDOWN_HALT"
                )
                breach_code = (
                    "EMERGENCY_LOSS_THRESHOLD_BREACHED"
                    if breach_type == "EMERGENCY_STOP"
                    else "MAX_DRAWDOWN_BREACHED"
                )
                for p_inst in list(open_positions.keys()):
                    p = open_positions[p_inst]
                    close_position(
                        p,
                        exit_time_utc=snap_ts,
                        exit_price=latest_mark_prices.get(p_inst, p.entry_price),
                        exit_reason=breach_code,
                    )
                pending_entries.clear()
                simulation_halted = True
                eq = current_equity()
                used_m = Decimal("0")
                avail_m = max(Decimal("0"), eq)
                dd_pct = self._drawdown_pct(eq, peak_equity)
                daily_loss_pct = self._daily_loss_pct(eq, sod_equity_ist)
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=snap_ts,
                        instrument=None,
                        eventType=breach_type,
                        reasonCode=breach_code,
                        detail=f"Simulation halted: totalLoss={total_loss_pct}%, drawdown={dd_pct}%.",
                        equityAtEvent=_qm(eq),
                        dailyLossPct=daily_loss_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )
            elif not simulation_halted and not daily_loss_locked and daily_loss_pct >= request.riskConfig.maxDailyLossPct:
                daily_loss_locked = True
                pending_entries.clear()
                risk_events.append(
                    BacktestRiskEventRecord(
                        eventTimeUtc=snap_ts,
                        instrument=None,
                        eventType="DAILY_LOSS_LOCK",
                        reasonCode="MAX_DAILY_LOSS_LOCKED",
                        detail=f"Daily loss {daily_loss_pct}% >= {request.riskConfig.maxDailyLossPct}% IST cap.",
                        equityAtEvent=_qm(eq),
                        dailyLossPct=daily_loss_pct,
                        drawdownPct=dd_pct,
                        marginUtilizationPct=_qr(margin_util),
                    )
                )

            realized_net_cum = eq - initial_capital
            unreal = current_unrealized()
            cash_bal = wallet_balance()
            equity_curve.append(
                BacktestEquityPoint(
                    snapshotTimeUtc=snap_ts,
                    equity=_qm(eq),
                    cashBalance=_qm(cash_bal),
                    realizedPnl=_qm(realized_gross_pnl - total_fees - total_slippage + net_funding_signed),
                    unrealizedPnl=_qm(unreal),
                    usedMargin=_qm(used_m),
                    availableMargin=_qm(avail_m),
                    cumulativeNetPnl=_qm(realized_net_cum),
                    drawdownPct=dd_pct,
                )
            )

        # 4. Close any residual open positions at end of backtest window (MTM final settlement)
        if open_positions:
            final_ts = equity_curve[-1].snapshotTimeUtc if equity_curve else request.endDateUtc
            for p_inst in list(open_positions.keys()):
                p = open_positions[p_inst]
                close_position(
                    p,
                    exit_time_utc=final_ts,
                    exit_price=latest_mark_prices.get(p_inst, p.entry_price),
                    exit_reason="END_OF_BACKTEST_WINDOW",
                )
            final_eq = current_equity()
            if final_eq > peak_equity:
                peak_equity = final_eq
            dd_pct = self._drawdown_pct(final_eq, peak_equity)
            if equity_curve:
                equity_curve[-1] = BacktestEquityPoint(
                    snapshotTimeUtc=final_ts,
                    equity=_qm(final_eq),
                    cashBalance=_qm(wallet_balance()),
                    realizedPnl=_qm(realized_gross_pnl - total_fees - total_slippage + net_funding_signed),
                    unrealizedPnl=Decimal("0.00000000"),
                    usedMargin=Decimal("0.00000000"),
                    availableMargin=_qm(max(Decimal("0"), final_eq)),
                    cumulativeNetPnl=_qm(final_eq - initial_capital),
                    drawdownPct=dd_pct,
                )

        ending_eq = current_equity()
        ending_unreal = current_unrealized()

        metrics, reconciliation = compute_backtest_analytics(
            initial_capital=initial_capital,
            final_equity=ending_eq,
            realized_gross_pnl=realized_gross_pnl,
            total_fees=total_fees,
            total_slippage=total_slippage,
            net_funding_signed=net_funding_signed,
            ending_unrealized_pnl=ending_unreal,
            trades=closed_trades,
            equity_curve=equity_curve,
            cost_config=request.costConfig,
            funding_observations_count=len(request.fundingRates),
            start_date_utc=request.startDateUtc,
            end_date_utc=request.endDateUtc,
        )

        return BacktestSimulationResponse(
            correlationId=request.correlationId,
            status=BacktestLifecycleStatus.COMPLETED,
            degraded=degraded,
            errorMessage=None,
            strategyId=request.strategy.strategyId,
            strategyVersion=request.strategy.strategyVersion,
            strategySpecHash=request.strategy.strategySpecHash,
            timeframe=request.timeframe,
            runMode=request.runMode,
            executionTiming=request.executionTiming,
            sameBarConflictPolicy=request.sameBarConflictPolicy,
            startDateUtc=request.startDateUtc,
            endDateUtc=request.endDateUtc,
            simulatedAtUtc=sim_now,
            settlementCurrency=request.settlementCurrency,
            vectorizedCandidateSignals=total_candidates,
            metrics=metrics,
            trades=closed_trades,
            equityCurve=equity_curve,
            riskEvents=risk_events,
            dataQualityByInstrument=quality_map,
            reconciliation=reconciliation,
            engineVersion=self._settings.engine_version,
        )

    @staticmethod
    def _check_intrabar_exit(
        pos: _OpenPosition,
        bar: NormalizedCandle,
        conflict_policy: SameBarConflictPolicy,
    ) -> tuple[Decimal, str] | None:
        if pos.side == "LONG":
            stop_hit = bar.low <= pos.stop_price
            target_hit = pos.target_price is not None and bar.high >= pos.target_price
            if stop_hit and target_hit:
                # Conservative rule: assume stop triggers first when intrabar sequence is unknown
                return pos.stop_price, "STOP_LOSS_AND_TARGET_CONSERVATIVE"
            if stop_hit:
                return pos.stop_price, "STOP_LOSS"
            if target_hit:
                assert pos.target_price is not None
                return pos.target_price, "TAKE_PROFIT"
        else:
            stop_hit = bar.high >= pos.stop_price
            target_hit = pos.target_price is not None and bar.low <= pos.target_price
            if stop_hit and target_hit:
                return pos.stop_price, "STOP_LOSS_AND_TARGET_CONSERVATIVE"
            if stop_hit:
                return pos.stop_price, "STOP_LOSS"
            if target_hit:
                assert pos.target_price is not None
                return pos.target_price, "TAKE_PROFIT"
        return None

    @staticmethod
    def _resolve_contract_spec(
        specs: dict[str, ContractSpecConfig],
        instrument: ApprovedInstrument,
    ) -> ContractSpecConfig:
        for key in (instrument.value, to_canonical_symbol(instrument)):
            if key in specs:
                return specs[key]
        return ContractSpecConfig(instrument=instrument)

    @staticmethod
    def _lookup_candles(candles_map: dict[str, list], instrument: ApprovedInstrument) -> list:
        for key in (instrument.value, to_canonical_symbol(instrument)):
            if key in candles_map:
                return candles_map[key]
        return []

    @staticmethod
    def _drawdown_pct(equity: Decimal, peak_equity: Decimal) -> Decimal:
        if peak_equity <= Decimal("0") or equity >= peak_equity:
            return Decimal("0.0000")
        return _qr(((peak_equity - equity) / peak_equity) * HUNDRED)

    @staticmethod
    def _daily_loss_pct(equity: Decimal, sod_equity: Decimal) -> Decimal:
        if sod_equity <= Decimal("0") or equity >= sod_equity:
            return Decimal("0.0000")
        return _qr(((sod_equity - equity) / sod_equity) * HUNDRED)
