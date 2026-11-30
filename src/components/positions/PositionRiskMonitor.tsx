import { AlertTriangle, ShieldAlert, ShieldCheck } from 'lucide-react'
import { useMemo } from 'react'
import type { ManagedPosition } from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface PositionRiskMonitorProps {
  positions: ManagedPosition[]
  simulatedPortfolioEquity: number
}

export function PositionRiskMonitor({
  positions,
  simulatedPortfolioEquity,
}: PositionRiskMonitorProps) {
  const risk = useMemo(() => {
    const active = positions.filter((p) => p.status !== 'Closed')
    const totalExposure = active.reduce((s, p) => s + p.notionalExposureUsd, 0)
    const totalMargin = active.reduce((s, p) => s + p.initialMarginUsd, 0)
    const marginUtilizationPct = Number(
      ((totalMargin / Math.max(1, simulatedPortfolioEquity)) * 100).toFixed(1),
    )

    const concentration = (['BTC', 'ETH', 'PAXG'] as const).map((inst) => {
      const exp = active
        .filter((p) => p.instrument === inst)
        .reduce((s, p) => s + p.notionalExposureUsd, 0)
      const pct =
        totalExposure > 0 ? Math.round((exp / totalExposure) * 100) : 0
      return { inst, exp, pct }
    })

    const highLeveragePositions = active.filter((p) => p.leverage >= 3.0)
    const nearStopPositions = active.filter((p) => p.stopDistancePct < 2.0)
    const highExposureWarning = totalExposure > simulatedPortfolioEquity * 1.1

    return {
      totalExposure,
      totalMargin,
      marginUtilizationPct,
      concentration,
      highLeveragePositions,
      nearStopPositions,
      highExposureWarning,
    }
  }, [positions, simulatedPortfolioEquity])

  return (
    <ChartCard
      title="Position Risk Monitoring"
      subtitle="All risk calculations below are simulated client-side previews (SIMULATED DEMO DATA)"
      badge="SIMULATED DEMO DATA"
    >
      <div className="grid gap-4 lg:grid-cols-12 text-xs">
        {/* Left: Utilization, Concentration & Daily Loss Status */}
        <div className="space-y-3 lg:col-span-6">
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <div className="flex items-center justify-between">
              <span className="font-medium text-slate-300">
                Simulated Margin Utilization
              </span>
              <span className="tabular-nums font-mono font-semibold text-slate-100">
                {risk.marginUtilizationPct}% ({formatCurrency(risk.totalMargin)} /{' '}
                {formatCurrency(simulatedPortfolioEquity)})
              </span>
            </div>
            <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-[#0b0d10]">
              <div
                className={`h-full rounded-full ${
                  risk.marginUtilizationPct > 70
                    ? 'bg-[#ef4444]'
                    : risk.marginUtilizationPct > 45
                      ? 'bg-amber-400'
                      : 'bg-[#9fe870]'
                }`}
                style={{ width: `${Math.min(100, risk.marginUtilizationPct)}%` }}
              />
            </div>
          </div>

          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3 space-y-2">
            <div className="flex items-center justify-between">
              <span className="font-medium text-slate-300">
                Concentration by Instrument (Simulated)
              </span>
              <span className="font-mono text-[11px] text-slate-400">
                Total: {formatCurrency(risk.totalExposure)}
              </span>
            </div>
            {risk.concentration.map((c) => (
              <div key={c.inst} className="space-y-1">
                <div className="flex justify-between text-[11px]">
                  <span className="font-mono text-slate-200">{c.inst}</span>
                  <span className="tabular-nums text-slate-400">
                    {formatCurrency(c.exp)} ({c.pct}%)
                  </span>
                </div>
                <div className="h-1.5 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                  <div
                    className={`h-full rounded-full ${
                      c.pct > 60 ? 'bg-amber-400' : 'bg-sky-400'
                    }`}
                    style={{ width: `${c.pct}%` }}
                  />
                </div>
              </div>
            ))}
          </div>

          <div className="flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <div className="flex items-center gap-2">
              <ShieldCheck className="h-4 w-4 text-[#9fe870]" />
              <span className="text-slate-300">Simulated Daily Loss Limit</span>
            </div>
            <span className="font-mono font-semibold text-[#9fe870]">
              Within Limit (+0.51% / -2.00% cap)
            </span>
          </div>
        </div>

        {/* Right: Warnings (High Exposure, Leverage, Near Stop) */}
        <div className="space-y-2.5 lg:col-span-6">
          {risk.highExposureWarning && (
            <div className="flex items-start gap-2.5 rounded-lg border border-amber-500/35 bg-amber-500/10 p-3 text-amber-100">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" />
              <div>
                <p className="font-semibold text-amber-300">
                  High Notional Exposure Warning (Simulated)
                </p>
                <p className="mt-0.5 text-[11px] text-amber-100/80">
                  Aggregate notional exposure ({formatCurrency(risk.totalExposure)}) exceeds 110% of simulated portfolio equity.
                </p>
              </div>
            </div>
          )}

          {risk.highLeveragePositions.length > 0 && (
            <div className="flex items-start gap-2.5 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 p-3 text-[#fca5a5]">
              <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
              <div>
                <p className="font-semibold text-[#f87171]">
                  Elevated Leverage Warning (Simulated)
                </p>
                <p className="mt-0.5 text-[11px]">
                  {risk.highLeveragePositions
                    .map((p) => `${p.id} (${p.pair} @ ${p.leverage}x)`)
                    .join(', ')}{' '}
                  exceeds 3.0x simulated leverage threshold.
                </p>
              </div>
            </div>
          )}

          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <h4 className="font-semibold text-slate-200">
              Positions Approaching Protective Stops (&lt; 2.0% buffer)
            </h4>
            {risk.nearStopPositions.length === 0 ? (
              <p className="mt-1.5 text-slate-400">
                No simulated positions currently within 2.0% of protective stops.
              </p>
            ) : (
              <ul className="mt-2 space-y-1.5">
                {risk.nearStopPositions.map((p) => (
                  <li
                    key={p.id}
                    className="flex items-center justify-between rounded border border-amber-500/25 bg-[#13171e] px-2.5 py-1.5"
                  >
                    <span className="font-mono text-slate-200">
                      {p.id} • {p.pair} ({p.direction})
                    </span>
                    <span className="tabular-nums font-mono font-semibold text-amber-300">
                      {p.stopDistancePct.toFixed(2)}% to {formatCurrency(p.protectiveStop)}
                    </span>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>
      </div>
    </ChartCard>
  )
}
