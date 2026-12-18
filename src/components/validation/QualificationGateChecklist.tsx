import { AlertCircle, CheckCircle2, Clock } from 'lucide-react'
import type { QualificationGateResponse, QualificationGateStage } from '../../types/backendDomain'
import { formatNotificationTimestampIst } from '../../utils/formatters'

interface QualificationGateChecklistProps {
  gates: QualificationGateResponse[]
}

const STAGE_LABELS: Record<QualificationGateStage, string> = {
  HISTORICAL_BACKTEST: 'Stage A — Historical Backtest',
  OUT_OF_SAMPLE: 'Stage B — Out-of-Sample',
  WALK_FORWARD: 'Stage C — Walk-Forward Consistency',
  PAPER_TRADING: 'Stage D — Forward Paper Trading',
  INDEPENDENT_REVIEW: 'Stage E — Independent Review',
}

function outcomeBadge(status: QualificationGateResponse['status']) {
  if (status === 'PASS') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-[#22c55e]/35 bg-[#22c55e]/10 px-1.5 py-0.5 text-[10px] font-semibold text-[#4ade80]">
        <CheckCircle2 className="h-3 w-3" aria-hidden="true" />
        PASS
      </span>
    )
  }
  if (status === 'FAIL') {
    return (
      <span className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-1.5 py-0.5 text-[10px] font-semibold text-[#f87171]">
        <AlertCircle className="h-3 w-3" aria-hidden="true" />
        FAIL
      </span>
    )
  }
  return (
    <span className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-semibold text-amber-200">
      <Clock className="h-3 w-3" aria-hidden="true" />
      PENDING
    </span>
  )
}

export function QualificationGateChecklist({ gates }: QualificationGateChecklistProps) {
  if (gates.length === 0) {
    return (
      <p className="rounded-lg border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
        No acceptance gate evaluations recorded yet for this run.
      </p>
    )
  }

  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[780px] text-left text-xs">
        <thead className="border-b border-[#252c38] text-[11px] uppercase tracking-wider text-slate-400">
          <tr>
            <th className="py-2 pr-3">Stage</th>
            <th className="py-2 pr-3">Acceptance Gate</th>
            <th className="py-2 pr-3">Status</th>
            <th className="py-2 pr-3">Observed</th>
            <th className="py-2 pr-3">Required Threshold</th>
            <th className="py-2 pr-3">Evidence Source</th>
            <th className="py-2 pr-3">Detail / Reason</th>
            <th className="py-2">Evaluated (IST)</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-[#252c38]/60 text-slate-200">
          {gates.map((gate) => (
            <tr key={gate.gateCode} className="hover:bg-[#181d26]/60">
              <td className="py-2 pr-3 text-[11px] text-slate-300">
                {STAGE_LABELS[gate.gateStage] ?? gate.gateStage}
              </td>
              <td className="py-2 pr-3">
                <div className="font-medium text-slate-100">{gate.gateName}</div>
                <div className="font-mono text-[10px] text-slate-500">{gate.gateCode}</div>
              </td>
              <td className="py-2 pr-3">{outcomeBadge(gate.status)}</td>
              <td className="py-2 pr-3 font-mono tabular-nums text-slate-200">
                {gate.observedValue ?? '—'}
              </td>
              <td className="py-2 pr-3 font-mono tabular-nums text-slate-400">
                {gate.requiredThreshold}
              </td>
              <td className="py-2 pr-3 font-mono text-[11px] text-slate-400">
                {gate.evidenceSource ?? '—'}
              </td>
              <td className="py-2 pr-3 text-slate-300">{gate.detail ?? '—'}</td>
              <td className="py-2 text-slate-400">
                {formatNotificationTimestampIst(gate.evaluatedAtUtc)}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
