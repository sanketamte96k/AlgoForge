import {
  Activity,
  CheckCircle2,
  Edit3,
  Info,
  Shield,
  Sliders,
  X,
} from 'lucide-react'
import type { StrategyRecord } from '../../types/strategy'
import { formatCurrency } from '../../utils/formatters'
import { NetPnlChart } from '../NetPnlChart'
import { StrategyStatusBadge } from './StrategyStatusBadge'

export type StrategyDetailTab = 'performance' | 'risk' | 'history'

interface StrategyDetailsPanelProps {
  strategy: StrategyRecord
  activeTab: StrategyDetailTab
  onChangeTab: (tab: StrategyDetailTab) => void
  onEdit: (strategy: StrategyRecord) => void
  onClose: () => void
}

export function StrategyDetailsPanel({
  strategy,
  activeTab,
  onChangeTab,
  onEdit,
  onClose,
}: StrategyDetailsPanelProps) {
  return (
    <div className="border-t border-[#252c38] bg-[#0f1319] p-4 sm:p-5">
      {/* Top detail header + tabs */}
      <div className="flex flex-col gap-3 border-b border-[#252c38] pb-3.5 lg:flex-row lg:items-center lg:justify-between">
        <div className="flex flex-wrap items-center gap-2.5">
          <h3 className="text-sm font-semibold text-slate-100">
            {strategy.name}
          </h3>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 font-mono text-[11px] text-slate-400">
            {strategy.version}
          </span>
          <StrategyStatusBadge status={strategy.status} />
          <span className="rounded border border-[#9fe870]/25 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
            DEMO DATA
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          <div
            role="tablist"
            aria-label="Strategy detail sections"
            className="inline-flex rounded-lg border border-[#252c38] bg-[#13171e] p-0.5 text-xs"
          >
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'performance'}
              onClick={() => onChangeTab('performance')}
              className={`rounded-md px-2.5 py-1 font-medium transition-colors ${
                activeTab === 'performance'
                  ? 'bg-[#202733] text-[#9fe870]'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              Overview & Performance
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'risk'}
              onClick={() => onChangeTab('risk')}
              className={`rounded-md px-2.5 py-1 font-medium transition-colors ${
                activeTab === 'risk'
                  ? 'bg-[#202733] text-[#9fe870]'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              Parameters & Risk
            </button>
            <button
              type="button"
              role="tab"
              aria-selected={activeTab === 'history'}
              onClick={() => onChangeTab('history')}
              className={`rounded-md px-2.5 py-1 font-medium transition-colors ${
                activeTab === 'history'
                  ? 'bg-[#202733] text-[#9fe870]'
                  : 'text-slate-400 hover:text-slate-200'
              }`}
            >
              Trades & Validation
            </button>
          </div>

          <button
            type="button"
            onClick={() => onEdit(strategy)}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#161b23] px-2.5 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] hover:text-white"
          >
            <Edit3 className="h-3.5 w-3.5 text-[#9fe870]" />
            Edit Config
          </button>

          <button
            type="button"
            onClick={onClose}
            aria-label="Collapse strategy details"
            className="inline-flex h-7 w-7 items-center justify-center rounded-lg border border-[#252c38] bg-[#161b23] text-slate-400 hover:text-white"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>

      {/* Disclaimer note */}
      <div className="mt-3 flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2 text-xs text-slate-400">
        <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          Simulated DEMO DATA only. Lifecycle statuses are UI previews and do not indicate approval for live exchange trading.
        </span>
      </div>

      {/* Tab 1: Overview, Instrument/Timeframe, Net P&L Performance, Performance Metrics */}
      {activeTab === 'performance' && (
        <div className="mt-4 grid gap-4 xl:grid-cols-12">
          <div className="space-y-4 xl:col-span-5">
            <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
              <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                Strategy Overview
              </h4>
              <p className="mt-2 text-xs leading-relaxed text-slate-300">
                {strategy.overview}
              </p>

              <div className="mt-4 grid grid-cols-3 gap-2 border-t border-[#252c38] pt-3 text-xs">
                <div>
                  <span className="text-[11px] text-slate-500">Instrument</span>
                  <p className="mt-0.5 font-mono font-medium text-slate-100">
                    {strategy.pair}
                  </p>
                </div>
                <div>
                  <span className="text-[11px] text-slate-500">Direction</span>
                  <p className="mt-0.5 font-medium text-slate-100">
                    {strategy.direction}
                  </p>
                </div>
                <div>
                  <span className="text-[11px] text-slate-500">Timeframe</span>
                  <p className="mt-0.5 font-mono font-medium text-slate-100">
                    {strategy.timeframe}
                  </p>
                </div>
              </div>
            </div>

            <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
              <div className="flex items-center justify-between">
                <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-400">
                  Performance Metrics
                </h4>
                <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                  DEMO DATA
                </span>
              </div>
              <dl className="mt-3 grid grid-cols-2 gap-3 text-xs sm:grid-cols-3">
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Net P&L</dt>
                  <dd
                    className={`tabular-nums mt-0.5 font-semibold ${
                      strategy.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatCurrency(strategy.netPnl, true)}
                  </dd>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Win Rate</dt>
                  <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                    {strategy.winRatePct.toFixed(1)}%
                  </dd>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Profit Factor</dt>
                  <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                    {strategy.profitFactor.toFixed(2)}
                  </dd>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Max Drawdown</dt>
                  <dd className="tabular-nums mt-0.5 font-semibold text-[#f87171]">
                    {strategy.maxDrawdownPct.toFixed(1)}%
                  </dd>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Sharpe Ratio</dt>
                  <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                    {strategy.sharpe.toFixed(2)}
                  </dd>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                  <dt className="text-[11px] text-slate-500">Trades / Exp.</dt>
                  <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                    {strategy.totalTrades} ({formatCurrency(strategy.expectancyUsd, true)})
                  </dd>
                </div>
              </dl>
            </div>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 xl:col-span-7">
            <div className="flex items-center justify-between border-b border-[#252c38] pb-2.5">
              <div className="flex items-center gap-2">
                <Activity className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
                <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-200">
                  Strategy Net P&L Performance
                </h4>
              </div>
              <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                Cumulative Net P&L • DEMO DATA
              </span>
            </div>

            <div className="mt-3">
              <NetPnlChart
                data={strategy.netPnlCurve}
                strokeColor={strategy.netPnl >= 0 ? '#9fe870' : '#ef4444'}
                heightClassName="h-64 sm:h-72"
                tooltipLabel="Strategy Net P&L (Demo)"
              />
            </div>
          </div>
        </div>
      )}

      {/* Tab 2: Strategy Parameters, Risk Configuration, Stop-Loss, Volatility-Adaptive Break-Even */}
      {activeTab === 'risk' && (
        <div className="mt-4 grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-slate-300">
              <Sliders className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
              Strategy Parameters
            </div>
            <dl className="mt-3 space-y-2 text-xs">
              {strategy.parameters.map((param) => (
                <div
                  key={param.key}
                  className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2"
                >
                  <dt className="text-slate-400">{param.label}</dt>
                  <dd className="font-mono font-medium text-slate-100">
                    {param.value}
                  </dd>
                </div>
              ))}
            </dl>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
            <div className="flex items-center gap-2 text-xs font-semibold uppercase tracking-wider text-slate-300">
              <Shield className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
              Risk Configuration
            </div>
            <dl className="mt-3 space-y-2 text-xs">
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Max Position Size</dt>
                <dd className="tabular-nums font-medium text-slate-100">
                  {strategy.riskConfig.maxPositionPct}% equity
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Max Daily Loss</dt>
                <dd className="tabular-nums font-medium text-[#f87171]">
                  {strategy.riskConfig.maxDailyLossPct}%
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Leverage Cap</dt>
                <dd className="font-mono font-medium text-slate-100">
                  {strategy.riskConfig.maxLeverage}
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Max Concurrent</dt>
                <dd className="tabular-nums font-medium text-slate-100">
                  {strategy.riskConfig.maxConcurrentTrades} positions
                </dd>
              </div>
            </dl>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
            <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
              Initial Stop-Loss Configuration
            </h4>
            <dl className="mt-3 space-y-2 text-xs">
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Method</dt>
                <dd className="font-medium text-slate-100">
                  {strategy.stopLossConfig.method}
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Stop Distance</dt>
                <dd className="font-mono font-medium text-slate-100">
                  {strategy.stopLossConfig.value}
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Max Slippage Guard</dt>
                <dd className="tabular-nums font-mono font-medium text-slate-100">
                  {strategy.stopLossConfig.maxSlippageBps} bps
                </dd>
              </div>
            </dl>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
            <div className="flex items-center justify-between">
              <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                Volatility Break-Even
              </h4>
              <span
                className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${
                  strategy.breakEvenConfig.enabled
                    ? 'border-[#9fe870]/30 bg-[#9fe870]/10 text-[#9fe870]'
                    : 'border-[#252c38] bg-[#181d26] text-slate-400'
                }`}
              >
                {strategy.breakEvenConfig.enabled ? 'Enabled' : 'Disabled'}
              </span>
            </div>
            <dl className="mt-3 space-y-2 text-xs">
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Trigger Threshold</dt>
                <dd className="font-mono font-medium text-slate-100">
                  {strategy.breakEvenConfig.triggerMultiple}
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">ATR Lookback</dt>
                <dd className="tabular-nums font-mono font-medium text-slate-100">
                  {strategy.breakEvenConfig.atrLookback} bars
                </dd>
              </div>
              <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
                <dt className="text-slate-400">Lock Offset</dt>
                <dd className="tabular-nums font-mono font-medium text-slate-100">
                  +{strategy.breakEvenConfig.lockOffsetBps} bps
                </dd>
              </div>
            </dl>
          </div>
        </div>
      )}

      {/* Tab 3: Simulated Trade History & Validation History */}
      {activeTab === 'history' && (
        <div className="mt-4 grid gap-4 xl:grid-cols-12">
          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 xl:col-span-7">
            <div className="flex items-center justify-between border-b border-[#252c38] pb-2.5">
              <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                Simulated Trade History
              </h4>
              <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                DEMO DATA
              </span>
            </div>

            {strategy.tradeHistory.length === 0 ? (
              <p className="py-8 text-center text-xs text-slate-500">
                No simulated trades recorded yet for this strategy.
              </p>
            ) : (
              <div className="mt-3 overflow-x-auto">
                <table className="w-full min-w-[480px] text-left text-xs">
                  <thead>
                    <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                      <th className="pb-2 pr-3">Timestamp</th>
                      <th className="pb-2 px-3">Side</th>
                      <th className="pb-2 px-3 text-right">Size</th>
                      <th className="pb-2 px-3 text-right">Entry / Exit</th>
                      <th className="pb-2 pl-3 text-right">Net P&L</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#202733]">
                    {strategy.tradeHistory.map((trade) => (
                      <tr key={trade.id}>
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
                            trade.pnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                          }`}
                        >
                          {formatCurrency(trade.pnl, true)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 xl:col-span-5">
            <div className="flex items-center justify-between border-b border-[#252c38] pb-2.5">
              <div className="flex items-center gap-2">
                <CheckCircle2 className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
                <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                  Validation History
                </h4>
              </div>
              <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                Simulated Only
              </span>
            </div>

            {strategy.validationHistory.length === 0 ? (
              <p className="py-8 text-center text-xs text-slate-500">
                No validation checks executed yet.
              </p>
            ) : (
              <ul className="mt-3 space-y-2.5">
                {strategy.validationHistory.map((item) => (
                  <li
                    key={item.id}
                    className="rounded-lg border border-[#252c38] bg-[#181d26] p-3 text-xs"
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-slate-200">
                        {item.stage}
                      </span>
                      <span
                        className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                          item.outcome === 'Passed (Demo)'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : item.outcome === 'Review'
                              ? 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                              : 'border-[#252c38] bg-[#13171e] text-slate-400'
                        }`}
                      >
                        {item.outcome}
                      </span>
                    </div>
                    <p className="mt-1.5 text-slate-400">{item.summary}</p>
                    <p className="mt-1 font-mono text-[11px] text-slate-500">
                      Run Date: {item.date}
                    </p>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  )
}
