"""
Deterministic Decimal performance analytics calculator with explicit edge-case handling.
All ratios and return metrics document undefined states explicitly in ``metricNotes`` rather
than silently emitting misleading zeros.
"""

from __future__ import annotations

import math
from datetime import datetime
from decimal import Decimal, ROUND_HALF_UP
from zoneinfo import ZoneInfo

from app.schemas.backtest import (
    BacktestCostConfig,
    BacktestEquityPoint,
    BacktestPerformanceMetrics,
    CostAssumptionsSummary,
    DailyBacktestPnlSummary,
    DirectionPerformanceSummary,
    InstrumentPerformanceSummary,
    LedgerReconciliationSummary,
    SimulatedTradeRecord,
)
from app.schemas.market_data import ApprovedInstrument, to_canonical_symbol

IST_ZONE = ZoneInfo("Asia/Kolkata")
MONEY_QUANT = Decimal("0.00000001")
RATIO_QUANT = Decimal("0.0001")
HUNDRED = Decimal("100")


def _q_money(val: Decimal) -> Decimal:
    return val.quantize(MONEY_QUANT, rounding=ROUND_HALF_UP)


def _q_ratio(val: Decimal) -> Decimal:
    return val.quantize(RATIO_QUANT, rounding=ROUND_HALF_UP)


def compute_backtest_analytics(
    *,
    initial_capital: Decimal,
    final_equity: Decimal,
    realized_gross_pnl: Decimal,
    total_fees: Decimal,
    total_slippage: Decimal,
    net_funding_signed: Decimal,
    ending_unrealized_pnl: Decimal,
    trades: list[SimulatedTradeRecord],
    equity_curve: list[BacktestEquityPoint],
    cost_config: BacktestCostConfig,
    funding_observations_count: int,
    start_date_utc: datetime,
    end_date_utc: datetime,
) -> tuple[BacktestPerformanceMetrics, LedgerReconciliationSummary]:
    """Calculates full performance breakdown, daily IST P&L, and exact ledger reconciliation."""
    metric_notes: dict[str, str] = {}

    gross_profit = sum((t.grossPnl for t in trades if t.netPnl > Decimal("0")), Decimal("0"))
    gross_loss_abs = sum((abs(t.grossPnl) for t in trades if t.netPnl < Decimal("0")), Decimal("0"))
    net_winners = [t for t in trades if t.netPnl > Decimal("0")]
    net_losers = [t for t in trades if t.netPnl < Decimal("0")]

    net_pnl = final_equity - initial_capital
    net_return_pct = (net_pnl / initial_capital) * HUNDRED

    # Max drawdown across equity curve
    max_dd = max((pt.drawdownPct for pt in equity_curve), default=Decimal("0.0000"))

    total_trades = len(trades)
    win_count = len(net_winners)
    loss_count = len(net_losers)

    if total_trades == 0:
        win_rate_pct: Decimal | None = None
        profit_factor: Decimal | None = None
        avg_win: Decimal | None = None
        avg_loss: Decimal | None = None
        payoff_ratio: Decimal | None = None
        expectancy: Decimal | None = None
        avg_holding: int | None = None
        metric_notes["trades"] = "No completed trades during simulation window."
        metric_notes["winRatePct"] = "Undefined because totalTrades == 0."
        metric_notes["profitFactor"] = "Undefined because totalTrades == 0."
        metric_notes["payoffRatio"] = "Undefined because totalTrades == 0."
        metric_notes["expectancyPerTrade"] = "Undefined because totalTrades == 0."
    else:
        win_rate_pct = _q_ratio((Decimal(win_count) / Decimal(total_trades)) * HUNDRED)
        expectancy = _q_money(sum((t.netPnl for t in trades), Decimal("0")) / Decimal(total_trades))
        avg_holding = int(sum(t.holdingSeconds for t in trades) // total_trades)

        if win_count > 0:
            avg_win = _q_money(sum((t.netPnl for t in net_winners), Decimal("0")) / Decimal(win_count))
        else:
            avg_win = None
            metric_notes["averageWin"] = "Zero winning trades."

        if loss_count > 0:
            avg_loss = _q_money(sum((abs(t.netPnl) for t in net_losers), Decimal("0")) / Decimal(loss_count))
        else:
            avg_loss = None
            metric_notes["averageLoss"] = "Zero losing trades."

        net_gross_profit = sum((t.netPnl for t in net_winners), Decimal("0"))
        net_gross_loss = sum((abs(t.netPnl) for t in net_losers), Decimal("0"))
        if loss_count == 0 or net_gross_loss == Decimal("0"):
            profit_factor = None
            payoff_ratio = None
            metric_notes["profitFactor"] = "Undefined (infinite): zero losing trades or zero net loss."
            metric_notes["payoffRatio"] = "Undefined (infinite): zero losing trades or zero average loss."
        else:
            profit_factor = _q_ratio(net_gross_profit / net_gross_loss)
            if avg_win is not None and avg_loss is not None and avg_loss > Decimal("0"):
                payoff_ratio = _q_ratio(avg_win / avg_loss)
            else:
                payoff_ratio = None
                metric_notes["payoffRatio"] = "Undefined because zero winning or losing trades."

    # Daily IST Equity & Realized/Unrealized P&L Aggregation
    daily_pnl = _build_daily_ist_summary(equity_curve, trades, initial_capital)

    # CAGR, Sharpe, Sortino, Calmar
    elapsed_days = max(0.0, (end_date_utc - start_date_utc).total_seconds() / 86400.0)
    if elapsed_days < 1.0:
        cagr_pct: Decimal | None = None
        metric_notes["cagrPct"] = "Span under 1 calendar day; annualized CAGR omitted to avoid short-window distortion."
    elif final_equity <= Decimal("0"):
        cagr_pct = None
        metric_notes["cagrPct"] = "Undefined because finalEquity <= 0."
    else:
        ratio = float(final_equity / initial_capital)
        exponent = 365.0 / elapsed_days
        try:
            cagr_raw = (math.pow(ratio, exponent) - 1.0) * 100.0
            if math.isfinite(cagr_raw) and abs(cagr_raw) < 99999.0:
                cagr_pct = _q_ratio(Decimal(f"{cagr_raw:.6f}"))
            else:
                cagr_pct = None
                metric_notes["cagrPct"] = "Annualized extrapolation exceeded display bound for short horizon."
        except OverflowError:
            cagr_pct = None
            metric_notes["cagrPct"] = "Annualized CAGR overflowed numeric bound."

    sharpe_ratio, sortino_ratio = _compute_daily_sharpe_sortino(daily_pnl, metric_notes)
    if cagr_pct is not None and max_dd > Decimal("0"):
        calmar_ratio: Decimal | None = _q_ratio(cagr_pct / max_dd)
    else:
        calmar_ratio = None
        if max_dd == Decimal("0"):
            metric_notes["calmarRatio"] = "Undefined because maxDrawdownPct == 0."
        else:
            metric_notes["calmarRatio"] = "Undefined because annualized CAGR is unavailable."

    long_summary = _direction_summary([t for t in trades if t.side == "LONG"])
    short_summary = _direction_summary([t for t in trades if t.side == "SHORT"])
    inst_breakdown = _instrument_summary(trades)

    assumptions: list[str] = []
    funding_avail = funding_observations_count > 0 or not cost_config.includeFunding
    if not cost_config.feeScheduleAvailable:
        assumptions.append("Exchange fee schedule marked unavailable; using configured fallback fee bps.")
    if cost_config.includeFunding and funding_observations_count == 0:
        assumptions.append("Historical exchange funding rates not supplied; funding cost reported conservatively as uncosted (0).")
    if not assumptions:
        assumptions.append("All configured exchange fee, slippage, and funding parameters applied cleanly.")

    fully_costed = cost_config.feeScheduleAvailable and (not cost_config.includeFunding or funding_observations_count > 0)

    # Funding column convention in V4 `backtest_metrics`: total_funding represents net signed funding cost
    # (`+` = cost paid, `-` = credit received; net_funding_signed = credits - charges -> cost = -net_funding_signed)
    funding_cost_net = _q_money(-net_funding_signed)

    # Equity reconciliation invariant
    expected_final = _q_money(
        initial_capital + realized_gross_pnl - total_fees - total_slippage + net_funding_signed + ending_unrealized_pnl
    )
    discrepancy = _q_money(final_equity - expected_final)
    reconciliation = LedgerReconciliationSummary(
        reconciled=abs(discrepancy) <= Decimal("0.00010000"),
        initialCapital=_q_money(initial_capital),
        realizedGrossPnl=_q_money(realized_gross_pnl),
        totalFees=_q_money(total_fees),
        totalSlippage=_q_money(total_slippage),
        netFundingSigned=_q_money(net_funding_signed),
        endingUnrealizedPnl=_q_money(ending_unrealized_pnl),
        expectedFinalEquity=expected_final,
        observedFinalEquity=_q_money(final_equity),
        discrepancy=discrepancy,
    )

    metrics = BacktestPerformanceMetrics(
        initialCapital=_q_money(initial_capital),
        finalEquity=_q_money(final_equity),
        grossPnl=_q_money(realized_gross_pnl),
        grossProfit=_q_money(gross_profit),
        grossLoss=_q_money(gross_loss_abs),
        totalFees=_q_money(total_fees),
        totalSlippage=_q_money(total_slippage),
        totalFunding=funding_cost_net,
        netPnl=_q_money(net_pnl),
        netReturnPct=_q_ratio(net_return_pct),
        profitFactor=profit_factor,
        winRatePct=win_rate_pct,
        totalTrades=total_trades,
        winningTrades=win_count,
        losingTrades=loss_count,
        averageWin=avg_win,
        averageLoss=avg_loss,
        payoffRatio=payoff_ratio,
        expectancyPerTrade=expectancy,
        maxDrawdownPct=_q_ratio(max_dd),
        cagrPct=cagr_pct,
        sharpeRatio=sharpe_ratio,
        sortinoRatio=sortino_ratio,
        calmarRatio=calmar_ratio,
        avgHoldingSeconds=avg_holding,
        longPerformance=long_summary,
        shortPerformance=short_summary,
        instrumentBreakdown=inst_breakdown,
        dailyPnl=daily_pnl,
        costAssumptions=CostAssumptionsSummary(
            fullyCosted=fully_costed,
            feeScheduleAvailable=cost_config.feeScheduleAvailable,
            fundingHistoryAvailable=funding_observations_count > 0,
            fundingObservationsCount=funding_observations_count,
            assumptions=assumptions,
        ),
        metricNotes=metric_notes,
    )
    return metrics, reconciliation


def _direction_summary(subset: list[SimulatedTradeRecord]) -> DirectionPerformanceSummary:
    wins = sum(1 for t in subset if t.netPnl > Decimal("0"))
    losses = sum(1 for t in subset if t.netPnl < Decimal("0"))
    total = len(subset)
    win_rate = _q_ratio((Decimal(wins) / Decimal(total)) * HUNDRED) if total > 0 else None
    return DirectionPerformanceSummary(
        trades=total,
        wins=wins,
        losses=losses,
        winRatePct=win_rate,
        grossProfit=_q_money(sum((t.grossPnl for t in subset if t.netPnl > Decimal("0")), Decimal("0"))),
        grossLoss=_q_money(sum((abs(t.grossPnl) for t in subset if t.netPnl < Decimal("0")), Decimal("0"))),
        netPnl=_q_money(sum((t.netPnl for t in subset), Decimal("0"))),
    )


def _instrument_summary(trades: list[SimulatedTradeRecord]) -> list[InstrumentPerformanceSummary]:
    grouped: dict[ApprovedInstrument, list[SimulatedTradeRecord]] = {}
    for trade in trades:
        grouped.setdefault(trade.instrument, []).append(trade)
    out: list[InstrumentPerformanceSummary] = []
    for inst in sorted(grouped.keys(), key=lambda i: i.value):
        items = grouped[inst]
        wins = sum(1 for t in items if t.netPnl > Decimal("0"))
        losses = sum(1 for t in items if t.netPnl < Decimal("0"))
        total = len(items)
        out.append(
            InstrumentPerformanceSummary(
                instrument=inst,
                canonicalSymbol=to_canonical_symbol(inst),
                trades=total,
                wins=wins,
                losses=losses,
                winRatePct=_q_ratio((Decimal(wins) / Decimal(total)) * HUNDRED) if total > 0 else None,
                grossPnl=_q_money(sum((t.grossPnl for t in items), Decimal("0"))),
                totalFees=_q_money(sum((t.feeCost for t in items), Decimal("0"))),
                totalSlippage=_q_money(sum((t.slippageCost for t in items), Decimal("0"))),
                totalFunding=_q_money(sum((t.fundingCost for t in items), Decimal("0"))),
                netPnl=_q_money(sum((t.netPnl for t in items), Decimal("0"))),
            )
        )
    return out


def _build_daily_ist_summary(
    equity_curve: list[BacktestEquityPoint],
    trades: list[SimulatedTradeRecord],
    initial_capital: Decimal,
) -> list[DailyBacktestPnlSummary]:
    if not equity_curve:
        return []

    by_day_pts: dict[str, list[BacktestEquityPoint]] = {}
    for pt in equity_curve:
        day_str = pt.snapshotTimeUtc.astimezone(IST_ZONE).date().isoformat()
        by_day_pts.setdefault(day_str, []).append(pt)

    by_day_trades: dict[str, list[SimulatedTradeRecord]] = {}
    for trade in trades:
        day_str = trade.exitTimeUtc.astimezone(IST_ZONE).date().isoformat()
        by_day_trades.setdefault(day_str, []).append(trade)

    summaries: list[DailyBacktestPnlSummary] = []
    prev_equity = initial_capital
    prev_realized = Decimal("0")

    for day_str in sorted(by_day_pts.keys()):
        pts = by_day_pts[day_str]
        eod_pt = pts[-1]
        day_trades = by_day_trades.get(day_str, [])
        realized_delta = eod_pt.realizedPnl - prev_realized
        day_fees = sum((t.feeCost for t in day_trades), Decimal("0"))
        day_slippage = sum((t.slippageCost for t in day_trades), Decimal("0"))
        day_funding = sum((-t.fundingCost for t in day_trades), Decimal("0"))
        net_daily = eod_pt.equity - prev_equity

        summaries.append(
            DailyBacktestPnlSummary(
                pnlDateIst=day_str,
                realizedPnl=_q_money(realized_delta),
                unrealizedPnlEod=_q_money(eod_pt.unrealizedPnl),
                fees=_q_money(day_fees),
                slippage=_q_money(day_slippage),
                fundingSigned=_q_money(day_funding),
                netPnl=_q_money(net_daily),
                tradesClosed=len(day_trades),
                equityEod=_q_money(eod_pt.equity),
            )
        )
        prev_equity = eod_pt.equity
        prev_realized = eod_pt.realizedPnl

    return summaries


def _compute_daily_sharpe_sortino(
    daily_pnl: list[DailyBacktestPnlSummary],
    metric_notes: dict[str, str],
) -> tuple[Decimal | None, Decimal | None]:
    """
    Computes annualized Sharpe & Sortino from daily IST equity returns (risk-free rate = 0%, 365
    calendar crypto trading days/year). Returns None cleanly when observations < 2 or zero volatility.
    """
    if len(daily_pnl) < 2:
        metric_notes["sharpeRatio"] = "Insufficient daily return observations (< 2 IST days) for Sharpe ratio."
        metric_notes["sortinoRatio"] = "Insufficient daily return observations (< 2 IST days) for Sortino ratio."
        return None, None

    returns: list[float] = []
    for idx, day in enumerate(daily_pnl):
        prev_eq = day.equityEod - day.netPnl
        if idx == 0 and prev_eq <= Decimal("0"):
            continue
        if prev_eq <= Decimal("0"):
            returns.append(0.0)
        else:
            returns.append(float(day.netPnl / prev_eq))

    if len(returns) < 2:
        metric_notes["sharpeRatio"] = "Insufficient positive-equity daily returns for Sharpe ratio."
        metric_notes["sortinoRatio"] = "Insufficient positive-equity daily returns for Sortino ratio."
        return None, None

    mean_ret = sum(returns) / len(returns)
    variance = sum((r - mean_ret) ** 2 for r in returns) / (len(returns) - 1)
    std_dev = math.sqrt(variance)

    ann_factor = math.sqrt(365.0)
    if std_dev <= 1e-12:
        sharpe: Decimal | None = None
        metric_notes["sharpeRatio"] = "Zero daily return volatility; Sharpe ratio undefined."
    else:
        sharpe = _q_ratio(Decimal(f"{(mean_ret / std_dev) * ann_factor:.6f}"))

    downside = [min(0.0, r) for r in returns]
    neg_only = [r for r in returns if r < 0.0]
    if not neg_only:
        sortino: Decimal | None = None
        metric_notes["sortinoRatio"] = "Zero negative daily return days; Sortino ratio undefined."
    else:
        downside_dev = math.sqrt(sum(d * d for d in downside) / len(returns))
        if downside_dev <= 1e-12:
            sortino = None
            metric_notes["sortinoRatio"] = "Zero downside deviation; Sortino ratio undefined."
        else:
            sortino = _q_ratio(Decimal(f"{(mean_ret / downside_dev) * ann_factor:.6f}"))

    return sharpe, sortino
