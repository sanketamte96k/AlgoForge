import { Archive, Check, Pause, Play, X } from 'lucide-react'
import type {
  LiveDeploymentStatus,
  LiveStrategyRegistryRow,
} from '../../types/liveTrading'
import { formatCurrency } from '../../utils/formatters'

interface LiveStrategyRegistryProps {
  registry: LiveStrategyRegistryRow[]
  deploymentLocked: boolean
  onApproveSimulated: (id: string) => void
  onRejectSimulated: (id: string) => void
  onTogglePause: (id: string) => void
  onRetire: (id: string) => void
}

const STATUS_BADGES: Record<LiveDeploymentStatus, string> = {
  'Not Eligible': 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#f87171]',
  'Awaiting Approval': 'border-amber-500/35 bg-amber-500/10 text-amber-300',
  'Approved (Simulated)': 'border-[#22c55e]/35 bg-[#22c55e]/12 text-[#4ade80]',
  Paused: 'border-slate-600/40 bg-slate-700/20 text-slate-300',
  Retired: 'border-[#252c38] bg-[#11151b] text-slate-500',
}

export function LiveStrategyRegistry({
  registry,
  deploymentLocked,
  onApproveSimulated,
  onRejectSimulated,
  onTogglePause,
  onRetire,
}: LiveStrategyRegistryProps) {
  return (
    <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Live Strategy Registry (Simulated UI)
          </h2>
          <p className="text-xs text-slate-400">
            All deployment statuses and controls remain local frontend simulation only.
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          SIMULATED DEMO DATA
        </span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[980px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-3">Strategy & Version</th>
              <th className="px-3 py-3">Instrument</th>
              <th className="px-3 py-3">Direction</th>
              <th className="px-3 py-3">Deployment Status</th>
              <th className="px-3 py-3 text-right">Allocated Capital</th>
              <th className="px-3 py-3 text-right">Net P&L</th>
              <th className="px-3 py-3 text-right">Drawdown</th>
              <th className="px-3 py-3">Last Activity</th>
              <th className="py-3 pl-3 pr-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {registry.map((row) => (
              <tr key={row.id} className="hover:bg-[#181d26]/60">
                <td className="py-3 pl-4 pr-3">
                  <div className="font-semibold text-slate-100">
                    {row.strategyName}
                  </div>
                  <div className="font-mono text-[11px] text-slate-500">
                    {row.immutableVersion} • {row.versionHash}
                  </div>
                </td>
                <td className="px-3 py-3 font-mono text-slate-200">
                  {row.instrument} ({row.timeframe})
                </td>
                <td className="px-3 py-3 text-slate-300">{row.direction}</td>
                <td className="px-3 py-3">
                  <span
                    className={`inline-flex rounded border px-2 py-0.5 text-[11px] font-medium whitespace-nowrap ${STATUS_BADGES[row.status]}`}
                  >
                    {row.status}
                  </span>
                </td>
                <td className="tabular-nums px-3 py-3 text-right font-mono text-slate-200">
                  {formatCurrency(row.allocatedCapitalUsd)}
                </td>
                <td
                  className={`tabular-nums px-3 py-3 text-right font-semibold ${
                    row.netPnl > 0
                      ? 'text-[#4ade80]'
                      : row.netPnl < 0
                        ? 'text-[#f87171]'
                        : 'text-slate-400'
                  }`}
                >
                  {formatCurrency(row.netPnl, true)}
                </td>
                <td className="tabular-nums px-3 py-3 text-right text-[#f87171]">
                  {row.drawdownPct.toFixed(1)}%
                </td>
                <td className="tabular-nums px-3 py-3 font-mono text-[11px] text-slate-400">
                  {row.lastActivity}
                </td>
                <td className="py-3 pl-3 pr-4 text-right">
                  <div className="inline-flex items-center justify-end gap-1.5">
                    {row.status === 'Awaiting Approval' && (
                      <>
                        <button
                          type="button"
                          disabled={!row.eligibleForApproval || deploymentLocked}
                          onClick={() => onApproveSimulated(row.id)}
                          title={
                            row.eligibleForApproval
                              ? 'Mark Approved (Simulated)'
                              : 'Not eligible for approval'
                          }
                          className="inline-flex items-center gap-1 rounded border border-[#22c55e]/35 bg-[#22c55e]/12 px-2 py-1 text-[11px] font-medium text-[#4ade80] hover:bg-[#22c55e]/20 disabled:cursor-not-allowed disabled:opacity-45"
                        >
                          <Check className="h-3 w-3" />
                          Approve (Sim)
                        </button>
                        <button
                          type="button"
                          onClick={() => onRejectSimulated(row.id)}
                          className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2 py-1 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                        >
                          <X className="h-3 w-3" />
                          Deny
                        </button>
                      </>
                    )}

                    {(row.status === 'Approved (Simulated)' ||
                      row.status === 'Paused') && (
                      <button
                        type="button"
                        disabled={row.status === 'Paused' && deploymentLocked}
                        onClick={() => onTogglePause(row.id)}
                        className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 py-1 text-[11px] font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-45"
                      >
                        {row.status === 'Paused' ? (
                          <>
                            <Play className="h-3 w-3 text-[#9fe870]" />
                            Resume (Sim)
                          </>
                        ) : (
                          <>
                            <Pause className="h-3 w-3" />
                            Pause (Sim)
                          </>
                        )}
                      </button>
                    )}

                    {row.status !== 'Retired' && (
                      <button
                        type="button"
                        onClick={() => onRetire(row.id)}
                        className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 py-1 text-[11px] text-slate-400 hover:text-slate-200"
                      >
                        <Archive className="h-3 w-3" />
                        Retire
                      </button>
                    )}
                  </div>
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </section>
  )
}
