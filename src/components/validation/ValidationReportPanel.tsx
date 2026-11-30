import { AlertTriangle, CheckCircle2, ClipboardCheck, GitCommit, Lightbulb, Shield } from 'lucide-react'
import type { ValidationReport } from '../../types/validation'
import { ChartCard } from '../ChartCard'
import { ValidationStatusBadge } from './ValidationStatusBadge'

interface ValidationReportPanelProps {
  report: ValidationReport
}

export function ValidationReportPanel({ report }: ValidationReportPanelProps) {
  const passedChecks = report.checks.filter((c) => c.status === 'PASS')
  const failedOrIncomplete = report.checks.filter((c) => c.status !== 'PASS')

  return (
    <ChartCard
      title="Simulated Validation Report"
      subtitle={`${report.config.strategyName} (${report.config.immutableVersion} • ${report.config.versionHash})`}
      badge="SIMULATED DEMO DATA"
      action={
        <div className="flex items-center gap-2">
          <span className="font-mono text-xs text-slate-400">
            Date: {report.validationDate}
          </span>
          <ValidationStatusBadge status={report.overallResult} />
        </div>
      }
    >
      <div className="space-y-5 text-xs">
        {/* Passed & Failed Checks Summary */}
        <div className="grid gap-4 md:grid-cols-2">
          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 font-semibold text-[#4ade80]">
                <CheckCircle2 className="h-4 w-4" aria-hidden="true" />
                <span>Passed Checks ({passedChecks.length})</span>
              </div>
            </div>
            <ul className="mt-2.5 flex flex-wrap gap-1.5">
              {passedChecks.map((c) => (
                <li
                  key={c.id}
                  className="rounded border border-[#22c55e]/25 bg-[#22c55e]/10 px-2 py-0.5 text-[11px] text-[#4ade80]"
                >
                  {c.name}
                </li>
              ))}
            </ul>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
            <div className="flex items-center justify-between">
              <div className="flex items-center gap-2 font-semibold text-amber-300">
                <AlertTriangle className="h-4 w-4" aria-hidden="true" />
                <span>
                  Failed / Incomplete Checks ({failedOrIncomplete.length})
                </span>
              </div>
            </div>
            {failedOrIncomplete.length === 0 ? (
              <p className="mt-2.5 text-slate-400">
                All 11 proposed demo checks passed under current thresholds.
              </p>
            ) : (
              <ul className="mt-2.5 flex flex-wrap gap-1.5">
                {failedOrIncomplete.map((c) => (
                  <li
                    key={c.id}
                    className={`rounded border px-2 py-0.5 text-[11px] ${
                      c.status === 'FAIL'
                        ? 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                        : 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                    }`}
                  >
                    {c.name} ({c.status})
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>

        {/* Risk Observations, Robustness Findings, Recommendations */}
        <div className="grid gap-4 lg:grid-cols-3">
          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
            <div className="flex items-center gap-2 font-semibold text-slate-100">
              <Shield className="h-4 w-4 text-[#f87171]" aria-hidden="true" />
              <span>Risk Observations</span>
            </div>
            <ul className="mt-2.5 space-y-2 text-slate-300">
              {report.riskObservations.map((item) => (
                <li key={item} className="leading-relaxed">
                  • {item}
                </li>
              ))}
            </ul>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
            <div className="flex items-center gap-2 font-semibold text-slate-100">
              <ClipboardCheck className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
              <span>Robustness Findings</span>
            </div>
            <ul className="mt-2.5 space-y-2 text-slate-300">
              {report.robustnessFindings.map((item) => (
                <li key={item} className="leading-relaxed">
                  • {item}
                </li>
              ))}
            </ul>
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
            <div className="flex items-center gap-2 font-semibold text-slate-100">
              <Lightbulb className="h-4 w-4 text-amber-400" aria-hidden="true" />
              <span>Recommendations</span>
            </div>
            <ul className="mt-2.5 space-y-2 text-slate-300">
              {report.recommendations.map((item) => (
                <li key={item} className="leading-relaxed">
                  • {item}
                </li>
              ))}
            </ul>
          </div>
        </div>

        {/* Approval History */}
        <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4">
          <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
            <div className="flex items-center gap-2 font-semibold text-slate-100">
              <GitCommit className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
              <span>Approval & Review History</span>
            </div>
            <span className="text-[11px] text-slate-400">
              Current Status: {report.reviewStatus}
            </span>
          </div>
          <ul className="mt-3 space-y-2">
            {report.approvalHistory.map((entry) => (
              <li
                key={entry.id}
                className="flex flex-col gap-1 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2 sm:flex-row sm:items-center sm:justify-between"
              >
                <div>
                  <span className="font-semibold text-slate-200">{entry.action}</span>
                  <p className="text-slate-400">{entry.note}</p>
                </div>
                <div className="shrink-0 font-mono text-[11px] text-slate-500 sm:text-right">
                  <div>{entry.timestamp}</div>
                  <div>{entry.actor}</div>
                </div>
              </li>
            ))}
          </ul>
        </div>
      </div>
    </ChartCard>
  )
}
