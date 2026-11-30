import { AlertTriangle, CheckCircle2, Info } from 'lucide-react'
import { useState } from 'react'
import type { BacktestReport } from '../../types/backtesting'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface BacktestDetailedAnalysisProps {
  report: BacktestReport
}

type AnalysisTab = 'trades_monthly' | 'direction_stats' | 'oos_wf'

export function BacktestDetailedAnalysis({
  report,
}: BacktestDetailedAnalysisProps) {
  const [tab, setTab] = useState<AnalysisTab>('trades_monthly')

  if (report.status !== 'Completed') {
    return null
  }

  return (
    <section className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Detailed Simulation Analysis
          </h2>
          <p className="text-xs text-slate-400">
            Granular simulated breakdown — does not constitute live trading validation.
          </p>
        </div>

        <div
          role="tablist"
          aria-label="Detailed backtest analysis tabs"
          className="inline-flex flex-wrap rounded-lg border border-[#252c38] bg-[#13171e] p-0.5 text-xs"
        >
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'trades_monthly'}
            onClick={() => setTab('trades_monthly')}
            className={`rounded-md px-3 py-1.5 font-medium transition-colors ${
              tab === 'trades_monthly'
                ? 'bg-[#202733] text-[#9fe870]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Trades & Monthly
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'direction_stats'}
            onClick={() => setTab('direction_stats')}
            className={`rounded-md px-3 py-1.5 font-medium transition-colors ${
              tab === 'direction_stats'
                ? 'bg-[#202733] text-[#9fe870]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            Long/Short, Instrument & Win/Loss
          </button>
          <button
            type="button"
            role="tab"
            aria-selected={tab === 'oos_wf'}
            onClick={() => setTab('oos_wf')}
            className={`rounded-md px-3 py-1.5 font-medium transition-colors ${
              tab === 'oos_wf'
                ? 'bg-[#202733] text-[#9fe870]'
                : 'text-slate-400 hover:text-slate-200'
            }`}
          >
            OOS, Walk-Forward & Warnings
          </button>
        </div>
      </div>

      {tab === 'trades_monthly' && (
        <div className="grid gap-4 xl:grid-cols-12">
          <ChartCard
            title="Simulated Trade History"
            subtitle="Sample simulated fills from the run"
            badge="SIMULATED DEMO DATA"
            className="xl:col-span-6"
          >
            <div className="overflow-x-auto">
              <table className="w-full min-w-[480px] text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                    <th className="pb-2 pr-3">Time</th>
                    <th className="px-3 pb-2">Side</th>
                    <th className="px-3 pb-2 text-right">Size</th>
                    <th className="px-3 pb-2 text-right">Entry / Exit</th>
                    <th className="pl-3 pb-2 text-right">Net P&L</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {report.trades.map((trade) => (
                    <tr key={trade.id} className="hover:bg-[#181d26]/60">
                      <td className="tabular-nums py-2.5 pr-3 font-mono text-slate-400">
                        {trade.timestamp}
                      </td>
                      <td className="px-3">
                        <span
                          className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                            trade.side === 'LONG'
                              ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                              : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                          }`}
                        >
                          {trade.side}
                        </span>
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {trade.size}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-300">
                        {formatCurrency(trade.entryPrice)} → {formatCurrency(trade.exitPrice)}
                      </td>
                      <td
                        className={`tabular-nums py-2.5 pl-3 text-right font-semibold ${
                          trade.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(trade.netPnl, true)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </ChartCard>

          <ChartCard
            title="Monthly Performance Table"
            subtitle="Monthly gross, costs, and net P&L"
            badge="SIMULATED DEMO DATA"
            className="xl:col-span-6"
          >
            <div className="overflow-x-auto">
              <table className="w-full min-w-[480px] text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                    <th className="pb-2 pr-3">Month</th>
                    <th className="px-3 pb-2 text-right">Trades</th>
                    <th className="px-3 pb-2 text-right">Win Rate</th>
                    <th className="px-3 pb-2 text-right">Costs</th>
                    <th className="px-3 pb-2 text-right">Max DD</th>
                    <th className="pl-3 pb-2 text-right">Net P&L</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {report.monthlyPerformance.map((row) => (
                    <tr key={row.month} className="hover:bg-[#181d26]/60">
                      <td className="py-2.5 pr-3 font-mono text-slate-200">
                        {row.month}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-300">
                        {row.trades}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-300">
                        {row.winRatePct.toFixed(1)}%
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-400">
                        -{formatCurrency(row.costs)}
                      </td>
                      <td className="tabular-nums px-3 text-right text-[#f87171]">
                        {row.maxDrawdownPct.toFixed(2)}%
                      </td>
                      <td
                        className={`tabular-nums py-2.5 pl-3 text-right font-semibold ${
                          row.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(row.netPnl, true)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </ChartCard>
        </div>
      )}

      {tab === 'direction_stats' && (
        <div className="grid gap-4 lg:grid-cols-3">
          <ChartCard
            title="Long vs Short Analysis"
            subtitle="Directional attribution"
            badge="SIMULATED DEMO DATA"
          >
            <div className="space-y-3 text-xs">
              {report.longShortAnalysis.map((row) => (
                <div
                  key={row.side}
                  className="rounded-lg border border-[#252c38] bg-[#181d26] p-3"
                >
                  <div className="flex items-center justify-between">
                    <span
                      className={`font-semibold ${
                        row.side === 'Long' ? 'text-[#4ade80]' : 'text-[#f87171]'
                      }`}
                    >
                      {row.side} Trades ({row.trades})
                    </span>
                    <span className="tabular-nums font-semibold text-slate-100">
                      {formatCurrency(row.netPnlUsd, true)}
                    </span>
                  </div>
                  <div className="mt-2 grid grid-cols-3 gap-2 text-[11px] text-slate-400">
                    <div>
                      Win Rate:{' '}
                      <span className="text-slate-200">{row.winRatePct.toFixed(1)}%</span>
                    </div>
                    <div>
                      PF:{' '}
                      <span className="text-slate-200">{row.profitFactor.toFixed(2)}</span>
                    </div>
                    <div>
                      Avg:{' '}
                      <span className="text-slate-200">{formatCurrency(row.avgPnlUsd, true)}</span>
                    </div>
                  </div>
                </div>
              ))}
            </div>
          </ChartCard>

          <ChartCard
            title="Instrument Performance"
            subtitle="Simulated per-contract summary"
            badge="SIMULATED DEMO DATA"
          >
            <div className="space-y-3 text-xs">
              {report.instrumentPerformance.map((inst) => (
                <div
                  key={inst.pair}
                  className="rounded-lg border border-[#252c38] bg-[#181d26] p-3.5"
                >
                  <div className="flex items-center justify-between">
                    <span className="font-mono text-sm font-semibold text-slate-100">
                      {inst.pair}
                    </span>
                    <span
                      className={`tabular-nums font-semibold ${
                        inst.netPnlUsd >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(inst.netPnlUsd, true)}
                    </span>
                  </div>
                  <dl className="mt-3 grid grid-cols-3 gap-2 text-[11px]">
                    <div>
                      <dt className="text-slate-500">Trades</dt>
                      <dd className="tabular-nums mt-0.5 text-slate-200">{inst.trades}</dd>
                    </div>
                    <div>
                      <dt className="text-slate-500">Win Rate</dt>
                      <dd className="tabular-nums mt-0.5 text-slate-200">
                        {inst.winRatePct.toFixed(1)}%
                      </dd>
                    </div>
                    <div>
                      <dt className="text-slate-500">Max DD</dt>
                      <dd className="tabular-nums mt-0.5 text-[#f87171]">
                        {inst.maxDrawdownPct.toFixed(2)}%
                      </dd>
                    </div>
                  </dl>
                </div>
              ))}
            </div>
          </ChartCard>

          <ChartCard
            title="Winning & Losing Trade Statistics"
            subtitle="Distribution & streak diagnostics"
            badge="SIMULATED DEMO DATA"
          >
            <dl className="grid grid-cols-2 gap-2.5 text-xs">
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Winners / Losers</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                  <span className="text-[#4ade80]">{report.winLossStats.winningTrades}</span>
                  {' / '}
                  <span className="text-[#f87171]">{report.winLossStats.losingTrades}</span>
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Payoff Ratio</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                  {report.winLossStats.payoffRatio.toFixed(2)}x
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Largest Win</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-[#4ade80]">
                  {formatCurrency(report.winLossStats.largestWinUsd, true)}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Largest Loss</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-[#f87171]">
                  {formatCurrency(report.winLossStats.largestLossUsd)}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Max Win Streak</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                  {report.winLossStats.maxConsecutiveWins}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Max Loss Streak</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                  {report.winLossStats.maxConsecutiveLosses}
                </dd>
              </div>
            </dl>
          </ChartCard>
        </div>
      )}

      {tab === 'oos_wf' && (
        <div className="grid gap-4 xl:grid-cols-12">
          <ChartCard
            title="Out-of-Sample Performance"
            subtitle="In-sample vs out-of-sample split (simulated preview only)"
            badge="SIMULATED DEMO DATA"
            className="xl:col-span-4"
          >
            <div className="space-y-2.5 text-xs">
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <span className="text-slate-400">In-Sample Net P&L</span>
                <span
                  className={`tabular-nums font-semibold ${
                    report.outOfSample.inSampleNetPnl >= 0
                      ? 'text-[#4ade80]'
                      : 'text-[#f87171]'
                  }`}
                >
                  {formatCurrency(report.outOfSample.inSampleNetPnl, true)}
                </span>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <span className="text-slate-400">Out-of-Sample Net P&L</span>
                <span
                  className={`tabular-nums font-semibold ${
                    report.outOfSample.outOfSampleNetPnl >= 0
                      ? 'text-[#4ade80]'
                      : 'text-[#f87171]'
                  }`}
                >
                  {formatCurrency(report.outOfSample.outOfSampleNetPnl, true)}
                </span>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <span className="text-slate-400">IS / OOS Sharpe</span>
                <span className="tabular-nums font-semibold text-slate-100">
                  {report.outOfSample.inSampleSharpe.toFixed(2)} /{' '}
                  {report.outOfSample.outOfSampleSharpe.toFixed(2)}
                </span>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <span className="text-slate-400">IS / OOS Win Rate</span>
                <span className="tabular-nums font-semibold text-slate-100">
                  {report.outOfSample.inSampleWinRatePct.toFixed(1)}% /{' '}
                  {report.outOfSample.outOfSampleWinRatePct.toFixed(1)}%
                </span>
              </div>
              <div className="flex items-start gap-2 rounded-lg border border-[#252c38] bg-[#11151b] p-2.5 text-[11px] text-slate-400">
                <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#9fe870]" />
                <span>
                  Simulated OOS metrics are illustrative and do not mark this strategy as validated for live capital.
                </span>
              </div>
            </div>
          </ChartCard>

          <ChartCard
            title="Walk-Forward Analysis"
            subtitle="Rolling window stability preview"
            badge="SIMULATED DEMO DATA"
            className="xl:col-span-5"
          >
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                    <th className="pb-2 pr-2">Window</th>
                    <th className="px-2 pb-2 text-right">IS PF</th>
                    <th className="px-2 pb-2 text-right">OOS PF</th>
                    <th className="px-2 pb-2 text-right">OOS P&L</th>
                    <th className="pl-2 pb-2 text-right">Status</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {report.walkForward.map((wf) => (
                    <tr key={wf.id}>
                      <td className="py-2.5 pr-2 text-slate-200">{wf.windowLabel}</td>
                      <td className="tabular-nums px-2 text-right text-slate-300">
                        {wf.inSamplePf.toFixed(2)}
                      </td>
                      <td className="tabular-nums px-2 text-right text-slate-200">
                        {wf.outOfSamplePf.toFixed(2)}
                      </td>
                      <td
                        className={`tabular-nums px-2 text-right font-semibold ${
                          wf.oosNetPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(wf.oosNetPnl, true)}
                      </td>
                      <td className="py-2.5 pl-2 text-right">
                        <span
                          className={`inline-flex items-center gap-1 rounded border px-1.5 py-0.5 text-[10px] font-medium ${
                            wf.status === 'Consistent (Demo)'
                              ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                              : 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                          }`}
                        >
                          <CheckCircle2 className="h-3 w-3" />
                          {wf.status}
                        </span>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </ChartCard>

          <ChartCard
            title="Backtest Warnings"
            subtitle="Automated simulation caveats"
            badge="SIMULATED DEMO DATA"
            className="xl:col-span-3"
          >
            <ul className="space-y-2 text-xs">
              {report.warnings.map((warning) => (
                <li
                  key={warning}
                  className="flex items-start gap-2 rounded-lg border border-amber-500/25 bg-amber-500/8 p-2.5 text-[11px] text-amber-100/90"
                >
                  <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0 text-amber-400" />
                  <span>{warning}</span>
                </li>
              ))}
            </ul>
          </ChartCard>
        </div>
      )}
    </section>
  )
}
