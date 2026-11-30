import { useMemo, useState } from 'react'
import type { PaperActivityCategory, PaperActivityEvent } from '../../types/paperTrading'
import { ChartCard } from '../ChartCard'

interface PaperActivityLogPanelProps {
  events: PaperActivityEvent[]
}

const ALL_CATEGORIES: PaperActivityCategory[] = [
  'Strategy activation',
  'Strategy pause/resume',
  'Entry signals',
  'Simulated entries',
  'Protective stop updates',
  'Manual exits',
  'Risk limit warnings',
  'Strategy termination',
]

const SEVERITY_BADGE: Record<PaperActivityEvent['severity'], string> = {
  info: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
  success: 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]',
  warning: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  danger: 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]',
}

export function PaperActivityLogPanel({ events }: PaperActivityLogPanelProps) {
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | PaperActivityCategory>('ALL')

  const filtered = useMemo(() => {
    if (categoryFilter === 'ALL') return events
    return events.filter((ev) => ev.category === categoryFilter)
  }, [events, categoryFilter])

  return (
    <ChartCard
      title="Paper Trading Activity Log"
      subtitle="Chronological simulated event stream"
      badge="SIMULATED DEMO DATA"
      action={
        <select
          aria-label="Filter paper activity log"
          value={categoryFilter}
          onChange={(e) =>
            setCategoryFilter(e.target.value as 'ALL' | PaperActivityCategory)
          }
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
        >
          <option value="ALL">All Events ({events.length})</option>
          {ALL_CATEGORIES.map((cat) => (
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
            No simulated events for the selected category.
          </li>
        ) : (
          filtered.map((ev) => (
            <li
              key={ev.id}
              className="flex flex-col gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <span
                    className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${SEVERITY_BADGE[ev.severity]}`}
                  >
                    {ev.category}
                  </span>
                  <span className="font-semibold text-slate-200">
                    {ev.strategyName}
                  </span>
                </div>
                <p className="text-slate-300">{ev.message}</p>
              </div>
              <span className="tabular-nums shrink-0 font-mono text-[11px] text-slate-500">
                {ev.timestamp}
              </span>
            </li>
          ))
        )}
      </ul>
    </ChartCard>
  )
}
