import { AlertTriangle, CheckCircle2, ShieldAlert, TrendingUp } from 'lucide-react'
import { useMemo, useState } from 'react'
import { ChartCard } from '../ChartCard'
import { MetricCard } from '../MetricCard'
import { NetPnlChart } from '../NetPnlChart'
import { MonthlyPnlHeatmap } from '../overview/MonthlyPnlHeatmap'
import type {
  BacktestEquityPointResponse,
  BacktestRiskEventResponse,
  BacktestRunResponse,
  BacktestTradeResponse,
  BacktestVersionComparisonResponse,
  DailyPnlResponse,
  WalkForwardRunResponse,
} from '../../types/backendDomain'
import {
  formatDecimalQuantity,
  formatInr,
  formatNotificationTimestampIst,
  formatSignedPercent,
  isDecimalNegative,
  isDecimalPositive,
  toChartNumber,
} from '../../utils/formatters'

interface BacktestResultsWorkspaceProps {
  selectedRun: BacktestRunResponse | null
  trades: BacktestTradeResponse[]
  equityCurve: BacktestEquityPointResponse[]
  riskEvents: BacktestRiskEventResponse[]
  walkForwardRuns: WalkForwardRunResponse[]
  comparison: BacktestVersionComparisonResponse | null
}

type WorkspaceTab = 'trades' | 'risk' | 'walkforward' | 'comparison'

function formatRatio(val: number | string | null | undefined): string {
  if (val === null || val === undefined || val === '') {
    return '—'
  }
  const num = Number(val)
  return Number.isFinite(num) ? num.toFixed(2) : '—'
}

export function BacktestResultsWorkspace({
  selectedRun,
  trades,
  equityCurve,
  riskEvents,
  walkForwardRuns,
  comparison,
}: BacktestResultsWorkspaceProps) {
  const [activeTab, setActiveTab] = useState<WorkspaceTab>('trades')

  const chartPoints = useMemo(
    () =>
      equityCurve.map((pt) => ({
        date: formatNotificationTimestampIst(pt.snapshotTimeUtc).replace(' IST', ''),
        netPnl: toChartNumber(pt.cumulativeNetPnl),
      })),
    [equityCurve],
  )

  const dailyRecords = useMemo<DailyPnlResponse[]>(() => {
    const rawDaily = selectedRun?.metrics?.analyticsDetail?.dailyPnl
    if (!Array.isArray(rawDaily) || !selectedRun) {
      return []
    }
    return rawDaily.map((d) => ({
      portfolioUuid: selectedRun.runUuid,
      accountScope: 'PAPER',
      pnlDateIst: d.dateIst,
      tradingDayTimezone: 'Asia/Kolkata',
      windowStartUtc: `${d.dateIst}T00:00:00Z`,
      windowEndExclusiveUtc: `${d.dateIst}T23:59:59Z`,
      settlementCurrency: selectedRun.configuration?.settlementCurrency ?? 'INR',
      openingCashBalance: '0.00',
      closingCashBalance: '0.00',
      realizedGrossPnl: String(d.realizedPnl ?? '0.00'),
      unrealizedGrossSod: '0.00',
      unrealizedGrossEod: '0.00',
      unrealizedGrossDelta: '0.00',
      postedTradingFees: String(d.fees ?? '0.00'),
      postedFundingSigned: String(d.funding ?? '0.00'),
      dailyNetPnl: String(d.netPnl ?? '0.00'),
      netCapitalFlowsExcluded: '0.00',
      dayStatus: d.tradesCount > 0 ? 'TRADED' : 'NO_TRADES',
    }))
  }, [selectedRun])

  if (!selectedRun) {
    return (
      <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-8 text-center text-xs text-slate-400">
        Select a persisted backtest run above or execute a new hybrid simulation to inspect
        Net P&L curves, cost attribution, risk halts, and walk-forward evidence.
      </div>
    )
  }

  const metrics = selectedRun.metrics
  const detail = metrics?.analyticsDetail ?? null
  const currency = selectedRun.configuration?.settlementCurrency ?? 'INR'
  const netTone = !metrics
    ? 'neutral'
    : isDecimalPositive(metrics.netPnl)
      ? 'profit'
      : isDecimalNegative(metrics.netPnl)
        ? 'loss'
        : 'neutral'

  const totalCost = metrics
    ? Number(metrics.totalFees || 0) +
      Number(metrics.totalSlippage || 0) +
      Math.max(0, Number(metrics.totalFunding || 0))
    : 0

  return (
    <div className="space-y-4">
      {selectedRun.status === 'FAILED' && (
        <div className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3.5 text-xs text-[#fca5a5]">
          <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <div>
            <div className="font-semibold text-[#fecaca]">Backtest Run Failed (Fail-Closed)</div>
            <p className="mt-0.5">{selectedRun.errorMessage || 'Simulation aborted cleanly.'}</p>
          </div>
        </div>
      )}

      {(selectedRun.degraded || (detail?.dataQualityFlags?.length ?? 0) > 0) && (
        <div className="flex items-start gap-2.5 rounded-xl border border-amber-500/35 bg-amber-500/10 p-3.5 text-xs text-amber-200">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
          <div>
            <div className="font-semibold text-amber-100">
              Degraded Historical Coverage Notice
            </div>
            <p className="mt-0.5">
              Missing or unclosed intervals were skipped according to{' '}
              <code>{selectedRun.configuration?.incompleteDataPolicy}</code>. Flags:{' '}
              {detail?.dataQualityFlags?.join(', ') || 'DEGRADED'}
            </p>
          </div>
        </div>
      )}

      {metrics ? (
        <>
          <section className="grid grid-cols-1 gap-3 sm:grid-cols-2 xl:grid-cols-6">
            <MetricCard
              label="Net P&L (Virtual)"
              value={formatInr(metrics.netPnl, true)}
              delta={formatSignedPercent(metrics.netReturnPct)}
              deltaTone={netTone}
              sublabel={`Capital: ${formatInr(metrics.initialCapital)} → ${formatInr(metrics.finalEquity)}`}
              icon={<TrendingUp className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />}
            />
            <MetricCard
              label="Sharpe / Sortino"
              value={`${formatRatio(metrics.sharpeRatio)} / ${formatRatio(metrics.sortinoRatio)}`}
              sublabel={`Calmar: ${formatRatio(metrics.calmarRatio)}`}
            />
            <MetricCard
              label="Max Drawdown"
              value={`${formatRatio(metrics.maxDrawdownPct)}%`}
              deltaTone={Number(metrics.maxDrawdownPct) > 0 ? 'loss' : 'neutral'}
              delta={`CAGR: ${metrics.cagrPct != null ? `${formatRatio(metrics.cagrPct)}%` : '—'}`}
              sublabel="Peak-to-trough virtual equity"
            />
            <MetricCard
              label="Trades & Win Rate"
              value={`${metrics.totalTrades} trades`}
              delta={metrics.winRatePct != null ? `${formatRatio(metrics.winRatePct)}% win` : '—'}
              sublabel={`${metrics.winningTrades} W · ${metrics.losingTrades} L`}
            />
            <MetricCard
              label="Profit Factor"
              value={formatRatio(metrics.profitFactor)}
              sublabel={`Payoff: ${formatRatio(metrics.payoffRatio)} · Exp: ${metrics.expectancyPerTrade != null ? formatInr(metrics.expectancyPerTrade, true) : '—'}`}
            />
            <MetricCard
              label="Friction Attribution"
              value={formatInr(totalCost.toFixed(2))}
              sublabel={`Fees ${formatInr(metrics.totalFees)} · Slip ${formatInr(metrics.totalSlippage)} · Fund ${formatInr(metrics.totalFunding, true)}`}
            />
          </section>

          <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[#252c38] bg-[#13171e] px-4 py-2.5 text-xs">
            <div className="flex flex-wrap items-center gap-3 text-slate-300">
              <span>
                Timing:{' '}
                <strong className="text-slate-100">
                  {selectedRun.configuration?.executionTiming}
                </strong>
              </span>
              <span>
                Warm-up:{' '}
                <strong className="text-slate-100">
                  {detail?.warmupBars ?? '—'} bars (sim start idx {detail?.simulationStartIndex ?? 0})
                </strong>
              </span>
              {detail?.reconciliation && (
                <span className="inline-flex items-center gap-1 text-[#9fe870]">
                  <CheckCircle2 className="h-3.5 w-3.5" aria-hidden="true" />
                  Ledger Reconciled:{' '}
                  {detail.reconciliation.reconciled ? 'EXACT MATCH' : 'MISMATCH'}
                </span>
              )}
            </div>
            <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-medium uppercase tracking-wider text-slate-300">
              {selectedRun.analyticalOnly ? 'Analytical Simulation Only' : 'Research'}
            </span>
          </div>

          {detail?.metricNotes && Object.keys(detail.metricNotes).length > 0 && (
            <div className="rounded-xl border border-[#252c38] bg-[#13171e] px-4 py-2.5 text-xs text-slate-300">
              <span className="font-semibold text-slate-200">Metric Calculation Notes: </span>
              {Object.entries(detail.metricNotes)
                .map(([key, note]) => `${key}: ${note}`)
                .join(' | ')}
            </div>
          )}

          <div className="grid grid-cols-1 gap-4 xl:grid-cols-12">
            <ChartCard
              title="Cumulative Net P&L Curve"
              subtitle={`Closed-bar event simulation in ${currency} (${selectedRun.configuration?.timeframe ?? '1h'}) · Asia/Kolkata`}
              badge="NET P&L ONLY"
              className="xl:col-span-7"
            >
              <NetPnlChart
                data={chartPoints}
                currency={currency}
                tooltipLabel="Cumulative Net P&L"
                emptyMessage="No equity snapshots recorded for this run yet."
              />
            </ChartCard>

            <ChartCard
              title="Daily IST Performance Heatmap"
              subtitle="Grouped by Asia/Kolkata trading day"
              badge="IST DAILY"
              className="xl:col-span-5"
            >
              <MonthlyPnlHeatmap dailyRecords={dailyRecords} currency={currency} />
            </ChartCard>
          </div>
        </>
      ) : (
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-6 text-xs text-slate-400">
          Metrics will appear once run <code>{selectedRun.runUuid}</code> finishes execution.
        </div>
      )}

      <section className="rounded-xl border border-[#252c38] bg-[#13171e]">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-2.5">
          <div className="flex flex-wrap gap-1.5">
            {(
              [
                ['trades', `Simulated Trades (${trades.length})`],
                ['risk', `Risk & Halt Events (${riskEvents.length})`],
                ['walkforward', `Walk-Forward Folds (${walkForwardRuns.length})`],
                ['comparison', `Run Comparison (${comparison?.runs.length ?? 0})`],
              ] as const
            ).map(([tabKey, label]) => (
              <button
                key={tabKey}
                type="button"
                onClick={() => setActiveTab(tabKey)}
                className={`rounded-lg px-2.5 py-1 text-xs font-medium transition-colors ${
                  activeTab === tabKey
                    ? 'bg-[#9fe870] text-[#0b0d12]'
                    : 'bg-[#181d26] text-slate-300 hover:text-slate-100'
                }`}
              >
                {label}
              </button>
            ))}
          </div>
          <span className="text-[11px] text-slate-400">
            Version {selectedRun.strategyVersionSemver} · SHA {selectedRun.strategySpecHash.slice(0, 12)}
          </span>
        </div>

        <div className="overflow-x-auto p-4">
          {activeTab === 'trades' &&
            (trades.length === 0 ? (
              <p className="text-xs text-slate-400">No closed simulated trades in this run.</p>
            ) : (
              <table className="w-full min-w-[780px] text-left text-xs">
                <thead className="border-b border-[#252c38] text-[11px] uppercase tracking-wider text-slate-400">
                  <tr>
                    <th className="py-2 pr-3">#</th>
                    <th className="py-2 pr-3">Instrument</th>
                    <th className="py-2 pr-3">Side</th>
                    <th className="py-2 pr-3">Entry (IST)</th>
                    <th className="py-2 pr-3">Exit (IST)</th>
                    <th className="py-2 pr-3">Qty</th>
                    <th className="py-2 pr-3">Entry / Exit</th>
                    <th className="py-2 pr-3">Costs (Fee/Slip/Fund)</th>
                    <th className="py-2 pr-3">Net P&L</th>
                    <th className="py-2">Exit Reason</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#252c38]/60 text-slate-200">
                  {trades.map((tr) => (
                    <tr key={tr.tradeSeq} className="hover:bg-[#181d26]/60">
                      <td className="py-2 pr-3 tabular-nums text-slate-400">{tr.tradeSeq}</td>
                      <td className="py-2 pr-3 font-medium">{tr.symbol}</td>
                      <td className="py-2 pr-3">
                        <span
                          className={`rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                            tr.side === 'LONG'
                              ? 'bg-[#22c55e]/15 text-[#4ade80]'
                              : 'bg-[#ef4444]/15 text-[#f87171]'
                          }`}
                        >
                          {tr.side}
                        </span>
                      </td>
                      <td className="py-2 pr-3 text-slate-400">
                        {formatNotificationTimestampIst(tr.entryTimeUtc)}
                      </td>
                      <td className="py-2 pr-3 text-slate-400">
                        {formatNotificationTimestampIst(tr.exitTimeUtc)}
                      </td>
                      <td className="py-2 pr-3 tabular-nums">
                        {formatDecimalQuantity(tr.quantity, 4)}
                      </td>
                      <td className="py-2 pr-3 tabular-nums">
                        {formatDecimalQuantity(tr.entryPrice, 2)} →{' '}
                        {formatDecimalQuantity(tr.exitPrice, 2)}
                      </td>
                      <td className="py-2 pr-3 tabular-nums text-slate-400">
                        {formatInr(tr.feeCost)} / {formatInr(tr.slippageCost)} /{' '}
                        {formatInr(tr.fundingCost, true)}
                      </td>
                      <td
                        className={`py-2 pr-3 tabular-nums font-medium ${
                          isDecimalPositive(tr.netPnl)
                            ? 'text-[#4ade80]'
                            : isDecimalNegative(tr.netPnl)
                              ? 'text-[#f87171]'
                              : 'text-slate-300'
                        }`}
                      >
                        {formatInr(tr.netPnl, true)}
                      </td>
                      <td className="py-2 text-slate-300">{tr.exitReason}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ))}

          {activeTab === 'risk' &&
            (riskEvents.length === 0 ? (
              <p className="text-xs text-slate-400">
                No simulated risk rejections or halt circuit-breakers were triggered.
              </p>
            ) : (
              <table className="w-full min-w-[700px] text-left text-xs">
                <thead className="border-b border-[#252c38] text-[11px] uppercase tracking-wider text-slate-400">
                  <tr>
                    <th className="py-2 pr-3">Timestamp (IST)</th>
                    <th className="py-2 pr-3">Symbol</th>
                    <th className="py-2 pr-3">Type</th>
                    <th className="py-2 pr-3">Reason Code</th>
                    <th className="py-2 pr-3">Equity</th>
                    <th className="py-2">Detail</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#252c38]/60 text-slate-200">
                  {riskEvents.map((ev, idx) => (
                    <tr key={`${ev.eventTimeUtc}-${idx}`} className="hover:bg-[#181d26]/60">
                      <td className="py-2 pr-3 text-slate-400">
                        {formatNotificationTimestampIst(ev.eventTimeUtc)}
                      </td>
                      <td className="py-2 pr-3 font-medium">{ev.symbol ?? 'PORTFOLIO'}</td>
                      <td className="py-2 pr-3 text-amber-300">{ev.eventType}</td>
                      <td className="py-2 pr-3">
                        <code>{ev.reasonCode}</code>
                      </td>
                      <td className="py-2 pr-3 tabular-nums">{formatInr(ev.equityAtEvent)}</td>
                      <td className="py-2 text-slate-300">{ev.detail}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            ))}

          {activeTab === 'walkforward' &&
            (walkForwardRuns.length === 0 ? (
              <p className="text-xs text-slate-400">
                No walk-forward studies persisted for this strategy version yet.
              </p>
            ) : (
              <div className="space-y-4">
                {walkForwardRuns.map((wf) => (
                  <div
                    key={wf.walkForwardUuid}
                    className="rounded-lg border border-[#252c38] bg-[#0b0d12]/70 p-3"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
                      <div className="font-semibold text-slate-100">
                        {wf.splitMethod} Walk-Forward · {wf.foldCount} folds ({wf.inSampleDays}d
                        IS / {wf.outOfSampleDays}d OOS)
                      </div>
                      <div className="flex items-center gap-2">
                        <span className="text-slate-400">
                          Stability:{' '}
                          <strong className="text-[#9fe870]">
                            {wf.stabilityScore != null ? formatRatio(wf.stabilityScore) : '—'}
                          </strong>
                        </span>
                        <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] uppercase text-slate-200">
                          {wf.status}
                        </span>
                      </div>
                    </div>
                    <div className="mt-2 overflow-x-auto">
                      <table className="w-full min-w-[640px] text-left text-xs">
                        <thead className="border-b border-[#252c38] text-[10px] uppercase text-slate-400">
                          <tr>
                            <th className="py-1.5 pr-3">Fold</th>
                            <th className="py-1.5 pr-3">OOS Window (IST)</th>
                            <th className="py-1.5 pr-3">OOS Net P&L</th>
                            <th className="py-1.5 pr-3">OOS Sharpe</th>
                            <th className="py-1.5 pr-3">OOS PF</th>
                            <th className="py-1.5 pr-3">OOS Max DD</th>
                            <th className="py-1.5 pr-3">Trades</th>
                            <th className="py-1.5">Verdict</th>
                          </tr>
                        </thead>
                        <tbody className="divide-y divide-[#252c38]/50 text-slate-200">
                          {wf.folds.map((f) => (
                            <tr key={f.foldIndex}>
                              <td className="py-1.5 pr-3 tabular-nums">#{f.foldIndex}</td>
                              <td className="py-1.5 pr-3 text-slate-400">
                                {formatNotificationTimestampIst(f.oosStartUtc)} →{' '}
                                {formatNotificationTimestampIst(f.oosEndUtc)}
                              </td>
                              <td className="py-1.5 pr-3 tabular-nums">
                                {f.oosNetPnl != null ? formatInr(f.oosNetPnl, true) : '—'}
                              </td>
                              <td className="py-1.5 pr-3 tabular-nums">
                                {formatRatio(f.oosSharpe)}
                              </td>
                              <td className="py-1.5 pr-3 tabular-nums">
                                {formatRatio(f.oosProfitFactor)}
                              </td>
                              <td className="py-1.5 pr-3 tabular-nums">
                                {f.oosMaxDrawdownPct != null
                                  ? `${formatRatio(f.oosMaxDrawdownPct)}%`
                                  : '—'}
                              </td>
                              <td className="py-1.5 pr-3 tabular-nums">{f.oosTradesCount}</td>
                              <td className="py-1.5">
                                <span
                                  className={`rounded px-1.5 py-0.5 text-[10px] font-semibold ${
                                    f.passedFold
                                      ? 'bg-[#22c55e]/15 text-[#4ade80]'
                                      : 'bg-[#ef4444]/15 text-[#f87171]'
                                  }`}
                                >
                                  {f.passedFold ? 'PASSED' : 'FAILED'}
                                </span>
                              </td>
                            </tr>
                          ))}
                        </tbody>
                      </table>
                    </div>
                  </div>
                ))}
              </div>
            ))}

          {activeTab === 'comparison' &&
            (!comparison || comparison.runs.length === 0 ? (
              <p className="text-xs text-slate-400">
                Select two or more completed runs in the Runs table above and click Compare Selected
                Runs.
              </p>
            ) : (
              <div className="space-y-2">
                <p className="text-xs text-slate-400">{comparison.comparisonNote}</p>
                <table className="w-full min-w-[680px] text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[10px] uppercase text-slate-400">
                    <tr>
                      <th className="py-1.5 pr-3">Strategy Version</th>
                      <th className="py-1.5 pr-3">Timeframe / Inst</th>
                      <th className="py-1.5 pr-3">Net P&L</th>
                      <th className="py-1.5 pr-3">Return %</th>
                      <th className="py-1.5 pr-3">Sharpe</th>
                      <th className="py-1.5 pr-3">Profit Factor</th>
                      <th className="py-1.5 pr-3">Max DD</th>
                      <th className="py-1.5">Trades</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/50 text-slate-200">
                    {comparison.runs.map((r) => (
                      <tr key={r.runUuid}>
                        <td className="py-1.5 pr-3 font-medium">
                          {r.strategyName} v{r.strategyVersionSemver}
                        </td>
                        <td className="py-1.5 pr-3 text-slate-400">
                          {r.configuration?.timeframe} ·{' '}
                          {r.configuration?.instruments.join(', ')}
                        </td>
                        <td className="py-1.5 pr-3 tabular-nums">
                          {r.metrics ? formatInr(r.metrics.netPnl, true) : '—'}
                        </td>
                        <td className="py-1.5 pr-3 tabular-nums">
                          {r.metrics ? formatSignedPercent(r.metrics.netReturnPct) : '—'}
                        </td>
                        <td className="py-1.5 pr-3 tabular-nums">
                          {formatRatio(r.metrics?.sharpeRatio)}
                        </td>
                        <td className="py-1.5 pr-3 tabular-nums">
                          {formatRatio(r.metrics?.profitFactor)}
                        </td>
                        <td className="py-1.5 pr-3 tabular-nums">
                          {r.metrics ? `${formatRatio(r.metrics.maxDrawdownPct)}%` : '—'}
                        </td>
                        <td className="py-1.5 tabular-nums">{r.metrics?.totalTrades ?? 0}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            ))}
        </div>
      </section>
    </div>
  )
}
