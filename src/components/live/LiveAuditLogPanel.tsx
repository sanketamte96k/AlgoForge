import { useMemo, useState } from 'react'
import type { LiveAuditCategory, LiveAuditEntry } from '../../types/liveTrading'
import { ChartCard } from '../ChartCard'

interface LiveAuditLogPanelProps {
  entries: LiveAuditEntry[]
}

const AUDIT_CATEGORIES: LiveAuditCategory[] = [
  'Deployment review',
  'Approval decision',
  'Strategy pause/resume',
  'Manual exit',
  'Emergency action',
  'Risk configuration change',
]

const SEVERITY_CLASS: Record<LiveAuditEntry['severity'], string> = {
  info: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
  success: 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]',
  warning: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  danger: 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]',
}

export function LiveAuditLogPanel({ entries }: LiveAuditLogPanelProps) {
  const [filter, setFilter] = useState<'ALL' | LiveAuditCategory>('ALL')

  const filtered = useMemo(() => {
    if (filter === 'ALL') return entries
    return entries.filter((e) => e.category === filter)
  }, [entries, filter])

  return (
    <ChartCard
      title="Audit & Safety Log"
      subtitle="Chronological log of simulated reviews, approvals, exits, emergency actions, and risk changes"
      badge="SIMULATED DEMO DATA"
      action={
        <select
          aria-label="Filter live audit log"
          value={filter}
          onChange={(e) =>
            setFilter(e.target.value as 'ALL' | LiveAuditCategory)
          }
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
        >
          <option value="ALL">All Events ({entries.length})</option>
          {AUDIT_CATEGORIES.map((cat) => (
            <option key={cat} value={cat}>
              {cat}
            </option>
          ))}
        </select>
      }
    >
      <ul className="max-h-96 space-y-2 overflow-y-auto pr-1 text-xs">
        {filtered.length === 0 ? (
          <li className="py-6 text-center text-slate-500">
            No audit events recorded for this filter.
          </li>
        ) : (
          filtered.map((entry) => (
            <li
              key={entry.id}
              className="flex flex-col gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span
                    className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${SEVERITY_CLASS[entry.severity]}`}
                  >
                    {entry.category}
                  </span>
                  <span className="font-mono text-[11px] text-slate-400">
                    {entry.actor}
                  </span>
                </div>
                <p className="text-slate-200">{entry.summary}</p>
              </div>
              <span className="tabular-nums shrink-0 font-mono text-[11px] text-slate-500">
                {entry.timestamp}
              </span>
            </li>
          ))
        )}
      </ul>
    </ChartCard>
  )
}
