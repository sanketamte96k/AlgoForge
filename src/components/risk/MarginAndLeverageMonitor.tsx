import { AlertTriangle, Lock, ShieldCheck } from 'lucide-react'
import { DEMO_POSITION_MARGINS } from '../../services/mockRiskCenterData'
import type { RiskPolicyConfig } from '../../types/riskCenter'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface MarginAndLeverageMonitorProps {
  policy: RiskPolicyConfig
  portfolioEquityUsd: number
}

export function MarginAndLeverageMonitor({
  policy,
  portfolioEquityUsd,
}: MarginAndLeverageMonitorProps) {
  const usedMarginUsd = DEMO_POSITION_MARGINS.reduce(
    (sum, row) => sum + row.usedMarginUsd,
    0,
  )
  const availableMarginUsd = Math.max(0, portfolioEquityUsd - usedMarginUsd)
  const marginUtilizationPct = Number(
    ((usedMarginUsd / Math.max(1, portfolioEquityUsd)) * 100).toFixed(1),
  )
  const overMarginCap = marginUtilizationPct > policy.maxMarginUtilizationPct

  return (
    <div className="space-y-6">
      <div className="grid gap-4 xl:grid-cols-12">
        {/* Margin Utilization & Mode Status */}
        <ChartCard
          title="Margin Utilization & Margin Mode"
          subtitle="Isolated margin enforced; cross margin disabled by default"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-5"
        >
          <div className="space-y-4 text-xs">
            <div className="grid grid-cols-2 gap-2.5">
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
                <span className="text-[11px] text-slate-500">Used Margin</span>
                <p className="tabular-nums mt-0.5 text-base font-semibold text-slate-100">
                  {formatCurrency(usedMarginUsd)}
                </p>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
                <span className="text-[11px] text-slate-500">Available Margin</span>
                <p className="tabular-nums mt-0.5 text-base font-semibold text-[#4ade80]">
                  {formatCurrency(availableMarginUsd)}
                </p>
              </div>
            </div>

            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
              <div className="flex items-center justify-between">
                <span className="text-slate-300">
                  Margin Utilization (vs {policy.maxMarginUtilizationPct}% max)
                </span>
                <span
                  className={`tabular-nums font-mono font-semibold ${
                    overMarginCap ? 'text-[#f87171]' : 'text-amber-300'
                  }`}
                >
                  {marginUtilizationPct}%
                </span>
              </div>
              <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                <div
                  className={`h-full rounded-full ${
                    overMarginCap ? 'bg-[#ef4444]' : 'bg-amber-400'
                  }`}
                  style={{ width: `${Math.min(100, marginUtilizationPct)}%` }}
                />
              </div>
              {overMarginCap && (
                <p className="mt-2 text-[11px] text-[#f87171]">
                  Simulated margin utilization exceeds the configured {policy.maxMarginUtilizationPct}% guardrail.
                </p>
              )}
            </div>

            <div className="grid grid-cols-2 gap-2.5">
              <div className="flex items-center gap-2 rounded-lg border border-[#22c55e]/30 bg-[#22c55e]/10 px-3 py-2.5 text-[#4ade80]">
                <ShieldCheck className="h-4 w-4 shrink-0" />
                <div>
                  <p className="font-semibold">Isolated Margin</p>
                  <p className="text-[10px]">Active (Demo)</p>
                </div>
              </div>
              <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2.5 text-slate-300">
                <Lock className="h-4 w-4 shrink-0 text-amber-400" />
                <div>
                  <p className="font-semibold">Cross Margin</p>
                  <p className="text-[10px] text-slate-400">Disabled by default</p>
                </div>
              </div>
            </div>
          </div>
        </ChartCard>

        {/* Position Leverage & Simulated Liquidation Distance */}
        <ChartCard
          title="Position Leverage & Liquidation Distance (Simulated)"
          subtitle={`Evaluated against ${policy.maxLeverage.toFixed(1)}x max leverage guardrail`}
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-7"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[540px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2.5 pr-3">Position</th>
                  <th className="px-3 pb-2.5">Margin Mode</th>
                  <th className="px-3 pb-2.5 text-right">Used Margin</th>
                  <th className="px-3 pb-2.5 text-right">Leverage</th>
                  <th className="px-3 pb-2.5 text-right">Sim Liq. Distance</th>
                  <th className="pl-3 pb-2.5 text-right">Warning</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {DEMO_POSITION_MARGINS.map((row) => {
                  const exceedsLev = row.leverage > policy.maxLeverage
                  return (
                    <tr key={row.id} className="hover:bg-[#181d26]/60">
                      <td className="py-2.5 pr-3 font-mono font-semibold text-slate-100">
                        {row.id} • {row.pair} ({row.direction})
                      </td>
                      <td className="px-3 text-slate-300">{row.marginMode}</td>
                      <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                        {formatCurrency(row.usedMarginUsd)}
                      </td>
                      <td
                        className={`tabular-nums px-3 text-right font-mono font-semibold ${
                          exceedsLev ? 'text-[#f87171]' : 'text-slate-100'
                        }`}
                      >
                        {row.leverage.toFixed(1)}x
                      </td>
                      <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                        {row.simLiquidationDistancePct.toFixed(1)}%
                      </td>
                      <td className="py-2.5 pl-3 text-right">
                        {row.atRisk || exceedsLev ? (
                          <span className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2 py-0.5 text-[10px] font-semibold text-[#f87171]">
                            <AlertTriangle className="h-3 w-3" />
                            High Lev / Watch
                          </span>
                        ) : (
                          <span className="inline-flex rounded border border-[#22c55e]/30 bg-[#22c55e]/10 px-2 py-0.5 text-[10px] text-[#4ade80]">
                            Safe Buffer
                          </span>
                        )}
                      </td>
                    </tr>
                  )
                })}
              </tbody>
            </table>
          </div>
        </ChartCard>
      </div>
    </div>
  )
}
