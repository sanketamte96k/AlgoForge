import { Info } from 'lucide-react'
import type { ValidationCheckItem } from '../../types/validation'
import { ChartCard } from '../ChartCard'
import { ValidationStatusBadge } from './ValidationStatusBadge'

interface ValidationChecksMatrixProps {
  checks: ValidationCheckItem[]
}

export function ValidationChecksMatrix({ checks }: ValidationChecksMatrixProps) {
  const passCount = checks.filter((c) => c.status === 'PASS').length
  const failCount = checks.filter((c) => c.status === 'FAIL').length
  const incompleteCount = checks.filter((c) => c.status === 'INCOMPLETE').length

  return (
    <ChartCard
      title="Validation Checks Matrix (11 Guardrails)"
      subtitle="Proposed demo thresholds — illustrative benchmarks only, not universally proven trading rules"
      badge="SIMULATED DEMO DATA"
      action={
        <div className="flex flex-wrap items-center gap-2 text-[11px]">
          <span className="rounded border border-[#22c55e]/30 bg-[#22c55e]/10 px-2 py-0.5 font-medium text-[#4ade80]">
            {passCount} PASS
          </span>
          <span className="rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-2 py-0.5 font-medium text-[#f87171]">
            {failCount} FAIL
          </span>
          <span className="rounded border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 font-medium text-amber-300">
            {incompleteCount} INCOMPLETE
          </span>
        </div>
      }
    >
      <div className="mb-3 flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2 text-[11px] text-slate-400">
        <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          Thresholds shown below are configurable proposed demo thresholds for educational and UI evaluation purposes, not universally proven trading rules.
        </span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[760px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="pb-2.5 pr-3">Validation Check</th>
              <th className="px-3 pb-2.5">Measured Value (Demo)</th>
              <th className="px-3 pb-2.5">Proposed Demo Threshold</th>
              <th className="px-3 pb-2.5">Notes</th>
              <th className="pl-3 pb-2.5 text-right">Status</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {checks.map((check) => (
              <tr key={check.id} className="hover:bg-[#181d26]/60">
                <td className="py-3 pr-3 font-semibold text-slate-100">
                  {check.name}
                </td>
                <td className="tabular-nums px-3 font-mono text-slate-200">
                  {check.measuredDisplay}
                </td>
                <td className="tabular-nums px-3 font-mono text-slate-400">
                  {check.thresholdDisplay}
                </td>
                <td className="px-3 text-slate-400">{check.note}</td>
                <td className="py-3 pl-3 text-right">
                  <ValidationStatusBadge status={check.status} />
                </td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </ChartCard>
  )
}
