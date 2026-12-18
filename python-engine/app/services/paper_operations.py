"""Deterministic Decimal-only analytical service for Phase 16.4.3.9 forward paper operations."""

from __future__ import annotations

from datetime import timedelta
from decimal import Decimal, ROUND_HALF_UP
from typing import Dict, List, Optional, Tuple

from app.schemas.market_data import resolve_approved_instrument, to_canonical_symbol
from app.schemas.paper_ops import (
    PaperExecutionQualitySummary,
    PaperOpsAnalyzeRequest,
    PaperOpsAnalyzeResponse,
    PaperObservationHealthResult,
    StrategyAttributionSummary,
)

# Strictly matches Delta Exchange India product registry (BTCUSD=27, ETHUSD=3136, PAXGUSD=123006)
# and canonical symbols BTC, ETH, PAXG. Never permit USDT aliases.
APPROVED_SYMBOLS = frozenset({"BTC", "BTCUSD", "ETH", "ETHUSD", "PAXG", "PAXGUSD"})
ZERO_8 = Decimal("0.00000000")
ZERO_4 = Decimal("0.0000")
ONE_HUNDRED = Decimal("100")
TEN_THOUSAND = Decimal("10000")
DAILY_LOSS_LIMIT_PCT = Decimal("2.0000")
EMERGENCY_LOSS_LIMIT_PCT = Decimal("3.0000")


def _canonical_symbol(raw: str) -> str:
    return to_canonical_symbol(resolve_approved_instrument(raw))


def _q8(val: Decimal) -> Decimal:
    return val.quantize(Decimal("0.00000001"), rounding=ROUND_HALF_UP)


def _q4(val: Decimal) -> Decimal:
    return val.quantize(Decimal("0.0001"), rounding=ROUND_HALF_UP)


class PaperOperationsAnalyzerService:
    """Analytical helper computing paper operations risk, feed health, and execution quality."""

    def analyze(self, request: PaperOpsAnalyzeRequest) -> PaperOpsAnalyzeResponse:
        obs_results: List[PaperObservationHealthResult] = []
        feed_healthy = True
        last_by_sym: Dict[str, Tuple] = {}
        symbol_counts: Dict[str, int] = {"BTC": 0, "ETH": 0, "PAXG": 0}

        for obs in request.observations:
            upper = obs.instrument_symbol.strip().upper()
            delay_ms = int((obs.ingested_at_utc - obs.exchange_timestamp_utc).total_seconds() * 1000)

            try:
                approved = resolve_approved_instrument(upper)
            except ValueError:
                feed_healthy = False
                obs_results.append(
                    PaperObservationHealthResult(
                        instrument_symbol=upper,
                        status="INVALID",
                        delay_ms=delay_ms,
                        stale=False,
                        reason=f"Unsupported instrument symbol '{upper}'. Only BTCUSD, ETHUSD, and PAXGUSD are permitted.",
                    )
                )
                continue

            canon = to_canonical_symbol(approved)
            symbol_counts[canon] = symbol_counts.get(canon, 0) + 1

            if (
                obs.bid_price <= Decimal("0")
                or obs.ask_price <= Decimal("0")
                or obs.mark_price <= Decimal("0")
                or obs.ask_price < obs.bid_price
                or obs.exchange_timestamp_utc > obs.ingested_at_utc + timedelta(seconds=5)
            ):
                feed_healthy = False
                obs_results.append(
                    PaperObservationHealthResult(
                        instrument_symbol=canon,
                        status="INVALID",
                        delay_ms=delay_ms,
                        stale=False,
                        reason="Non-positive price, crossed spread, or future exchange timestamp rejected.",
                    )
                )
                continue

            prev = last_by_sym.get(canon)
            if prev is not None:
                prev_ts, prev_bid, prev_ask, prev_mark = prev
                if obs.exchange_timestamp_utc < prev_ts:
                    obs_results.append(
                        PaperObservationHealthResult(
                            instrument_symbol=canon,
                            status="OUT_OF_ORDER",
                            delay_ms=delay_ms,
                            stale=False,
                            reason="Exchange timestamp precedes previously processed observation.",
                        )
                    )
                    continue
                if (
                    obs.exchange_timestamp_utc == prev_ts
                    and obs.bid_price == prev_bid
                    and obs.ask_price == prev_ask
                    and obs.mark_price == prev_mark
                ):
                    obs_results.append(
                        PaperObservationHealthResult(
                            instrument_symbol=canon,
                            status="DUPLICATE",
                            delay_ms=delay_ms,
                            stale=False,
                            reason="Exact duplicate observation skipped.",
                        )
                    )
                    continue

            last_by_sym[canon] = (
                obs.exchange_timestamp_utc,
                obs.bid_price,
                obs.ask_price,
                obs.mark_price,
            )
            age_seconds = (request.evaluated_at_utc - obs.exchange_timestamp_utc).total_seconds()
            if age_seconds > request.stale_threshold_seconds:
                feed_healthy = False
                obs_results.append(
                    PaperObservationHealthResult(
                        instrument_symbol=canon,
                        status="STALE",
                        delay_ms=delay_ms,
                        stale=True,
                        reason=f"Observation age {age_seconds:.1f}s exceeds threshold {request.stale_threshold_seconds}s.",
                    )
                )
            else:
                obs_results.append(
                    PaperObservationHealthResult(
                        instrument_symbol=canon,
                        status="HEALTHY",
                        delay_ms=delay_ms,
                        stale=False,
                    )
                )

        # Compute drawdown & strategy attribution purely in Decimal
        total_realized = Decimal("0")
        total_unrealized = Decimal("0")
        total_fees = Decimal("0")
        total_funding = Decimal("0")
        strategy_buckets: Dict[str, Dict[str, Decimal | int]] = {}

        total_orders = 0
        filled_orders = 0
        partially_filled_orders = 0
        rejected_orders = 0
        cancelled_orders = 0
        sig_latencies: List[int] = []
        fill_latencies: List[int] = []
        slip_bps_list: List[Decimal] = []
        max_slip_bps = Decimal("0")
        unfilled_notional = Decimal("0")

        for ex in request.executions:
            total_orders += 1
            st = ex.status.strip().upper()
            if st == "FILLED":
                filled_orders += 1
            elif st == "PARTIALLY_FILLED":
                partially_filled_orders += 1
            elif st == "REJECTED":
                rejected_orders += 1
            elif st in {"CANCELLED", "EXPIRED"}:
                cancelled_orders += 1

            if st in {"CREATED", "SUBMITTED", "ACKNOWLEDGED", "PARTIALLY_FILLED"}:
                unfilled_notional += ex.remaining_qty * ex.requested_price

            if ex.signal_time_utc is not None:
                sig_ms = max(0, int((ex.order_created_utc - ex.signal_time_utc).total_seconds() * 1000))
                sig_latencies.append(sig_ms)
            if ex.filled_at_utc is not None:
                fill_ms = max(0, int((ex.filled_at_utc - ex.order_created_utc).total_seconds() * 1000))
                fill_latencies.append(fill_ms)
            if ex.fill_price is not None and ex.requested_price > Decimal("0"):
                slip = (abs(ex.fill_price - ex.requested_price) * TEN_THOUSAND) / ex.requested_price
                slip_bps_list.append(slip)
                if slip > max_slip_bps:
                    max_slip_bps = slip

            total_realized += ex.realized_pnl
            total_unrealized += ex.unrealized_pnl
            total_fees += ex.simulated_fee
            total_funding += ex.funding_signed

            bucket = strategy_buckets.setdefault(
                ex.strategy_version_uuid,
                {
                    "count": 0,
                    "realized": Decimal("0"),
                    "unrealized": Decimal("0"),
                    "fees": Decimal("0"),
                    "funding": Decimal("0"),
                },
            )
            bucket["count"] = int(bucket["count"]) + 1
            bucket["realized"] = Decimal(bucket["realized"]) + ex.realized_pnl
            bucket["unrealized"] = Decimal(bucket["unrealized"]) + ex.unrealized_pnl
            bucket["fees"] = Decimal(bucket["fees"]) + ex.simulated_fee
            bucket["funding"] = Decimal(bucket["funding"]) + ex.funding_signed

        net_pnl_total = total_realized + total_unrealized - total_fees + total_funding
        computed_current = request.initial_capital_inr + net_pnl_total
        curve = list(request.equity_curve) if request.equity_curve else [request.initial_capital_inr, computed_current]

        peak = request.initial_capital_inr
        max_dd_pct = Decimal("0")
        for point in curve:
            if point > peak:
                peak = point
            if peak > Decimal("0") and point < peak:
                dd = ((peak - point) * ONE_HUNDRED) / peak
                if dd > max_dd_pct:
                    max_dd_pct = dd

        current_eq = curve[-1]
        current_dd_pct = (
            ((peak - current_eq) * ONE_HUNDRED) / peak
            if peak > Decimal("0") and current_eq < peak
            else Decimal("0")
        )

        loss_from_initial_pct = (
            ((request.initial_capital_inr - current_eq) * ONE_HUNDRED) / request.initial_capital_inr
            if current_eq < request.initial_capital_inr
            else Decimal("0")
        )

        strat_list = [
            StrategyAttributionSummary(
                strategy_version_uuid=sv,
                executions_count=int(b["count"]),
                realized_gross_pnl=_q8(Decimal(b["realized"])),
                unrealized_gross_pnl=_q8(Decimal(b["unrealized"])),
                fees_paid=_q8(Decimal(b["fees"])),
                funding_signed=_q8(Decimal(b["funding"])),
                net_pnl=_q8(
                    Decimal(b["realized"])
                    + Decimal(b["unrealized"])
                    - Decimal(b["fees"])
                    + Decimal(b["funding"])
                ),
            )
            for sv, b in strategy_buckets.items()
        ]

        avg_slip = (
            sum(slip_bps_list, Decimal("0")) / Decimal(len(slip_bps_list))
            if slip_bps_list
            else Decimal("0")
        )
        total_dec = Decimal(total_orders) if total_orders > 0 else Decimal("1")

        exec_quality = PaperExecutionQualitySummary(
            total_orders=total_orders,
            filled_orders=filled_orders,
            partially_filled_orders=partially_filled_orders,
            rejected_orders=rejected_orders,
            cancelled_orders=cancelled_orders,
            avg_signal_to_order_ms=int(sum(sig_latencies) / len(sig_latencies)) if sig_latencies else None,
            avg_order_to_fill_ms=int(sum(fill_latencies) / len(fill_latencies)) if fill_latencies else None,
            avg_slippage_bps=_q4(avg_slip),
            max_slippage_bps=_q4(max_slip_bps),
            partial_fill_ratio_pct=_q4((Decimal(partially_filled_orders) * ONE_HUNDRED) / total_dec)
            if total_orders > 0
            else ZERO_4,
            rejection_rate_pct=_q4((Decimal(rejected_orders) * ONE_HUNDRED) / total_dec)
            if total_orders > 0
            else ZERO_4,
            cancellation_rate_pct=_q4((Decimal(cancelled_orders) * ONE_HUNDRED) / total_dec)
            if total_orders > 0
            else ZERO_4,
            unfilled_notional=_q8(unfilled_notional),
        )

        return PaperOpsAnalyzeResponse(
            portfolio_uuid=request.portfolio_uuid,
            evaluated_at_utc=request.evaluated_at_utc,
            live_trading_enabled=False,
            simulation_only=True,
            feed_healthy_for_entries=feed_healthy,
            observation_checks=obs_results,
            peak_equity_inr=_q8(peak),
            current_equity_inr=_q8(current_eq),
            current_drawdown_pct=_q4(current_dd_pct),
            max_drawdown_pct=_q4(max_dd_pct),
            daily_loss_limit_breached=loss_from_initial_pct >= DAILY_LOSS_LIMIT_PCT,
            emergency_loss_threshold_breached=loss_from_initial_pct >= EMERGENCY_LOSS_LIMIT_PCT,
            strategy_attribution=strat_list,
            execution_quality=exec_quality,
            symbol_breakdown=symbol_counts,
        )
