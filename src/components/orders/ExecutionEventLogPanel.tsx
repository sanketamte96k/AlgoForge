import { useMemo, useState } from 'react'
import type {
  ExecutionEventRecord,
  ExecutionEventType,
} from '../../types/orders'
import { ChartCard } from '../ChartCard'

interface ExecutionEventLogPanelProps {
  events: ExecutionEventRecord[]
}

const EVENT_TYPES: ExecutionEventType[] = [
  'Order created',
  'Order submitted',
  'Acknowledged',
  'Partial fill',
  'Full fill',
  'Rejected',
  'Cancelled',
  'Expired',
  'UNKNOWN state',
  'Reconciliation completed',
]

const SEVERITY_CLASS: Record<ExecutionEventRecord['severity'], string> = {
  info: 'border-sky-500/30 bg-sky-500/10 text-sky-300',
  success: 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]',
  warning: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  danger: 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]',
}

export function ExecutionEventLogPanel({
  events,
}: ExecutionEventLogPanelProps) {
  const [eventFilter, setEventFilter] = useState<'ALL' | ExecutionEventType>(
    'ALL',
  )

  const filtered = useMemo(() => {
    if (eventFilter === 'ALL') return events
    return events.filter((ev) => ev.eventType === eventFilter)
  }, [events, eventFilter])

  return (
    <ChartCard
      title="Execution Event Log"
      subtitle="Chronological simulated order lifecycle events"
      badge="SIMULATED DEMO DATA"
      action={
        <select
          aria-label="Filter execution event log"
          value={eventFilter}
          onChange={(e) =>
            setEventFilter(e.target.value as 'ALL' | ExecutionEventType)
          }
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
        >
          <option value="ALL">All Event Types ({events.length})</option>
          {EVENT_TYPES.map((t) => (
            <option key={t} value={t}>
              {t}
            </option>
          ))}
        </select>
      }
    >
      <ul className="max-h-96 space-y-2 overflow-y-auto pr-1 text-xs">
        {filtered.length === 0 ? (
          <li className="py-6 text-center text-slate-500">
            No simulated execution events match this filter.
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
                    className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${SEVERITY_CLASS[ev.severity]}`}
                  >
                    {ev.eventType}
                  </span>
                  <span className="font-mono font-semibold text-slate-200">
                    {ev.orderId}
                  </span>
                  <span className="font-mono text-[11px] text-slate-400">
                    {ev.instrument}-PERP
                  </span>
                </div>
                <p className="text-slate-300">{ev.detail}</p>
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
