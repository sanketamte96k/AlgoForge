import { AnimatePresence, motion } from 'framer-motion'
import { Eye, Lock, Search, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import type { AuditLogResponse } from '../../types/backendDomain'
import { formatNotificationTimestampIst } from '../../utils/formatters'

interface AuditExplorerAndDrawerProps {
  logs: AuditLogResponse[]
}

export function AuditExplorerAndDrawer({ logs }: AuditExplorerAndDrawerProps) {
  const [search, setSearch] = useState('')
  const [selectedEvent, setSelectedEvent] = useState<AuditLogResponse | null>(null)

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase()
    if (!q) return logs
    return logs.filter(
      (ev) =>
        ev.externalUuid.toLowerCase().includes(q) ||
        ev.eventType.toLowerCase().includes(q) ||
        ev.entityType.toLowerCase().includes(q) ||
        (ev.actorUsername?.toLowerCase().includes(q) ?? false) ||
        ev.actionSummary.toLowerCase().includes(q) ||
        (ev.correlationId?.toLowerCase().includes(q) ?? false),
    )
  }, [logs, search])

  return (
    <div className="space-y-4">
      <section className="space-y-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4">
        <div className="flex flex-wrap items-center justify-between gap-2 text-xs">
          <div className="flex items-center gap-2 text-slate-300">
            <Lock className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>
              <strong>Immutable Audit Ledger (Read-Only):</strong> Persisted backend records cannot be edited or deleted.
            </span>
          </div>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 font-mono text-[10px] font-semibold uppercase text-slate-300">
            {filtered.length} RECORDS
          </span>
        </div>

        <div className="relative text-xs sm:max-w-sm">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500" />
          <input
            type="search"
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Filter audit logs by actor, event type, correlation..."
            aria-label="Search audit events"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>
      </section>

      {filtered.length === 0 ? (
        <div className="rounded-xl border border-dashed border-[#252c38] bg-[#13171e] p-8 text-center text-xs text-slate-400">
          No persisted audit logs match this query.
        </div>
      ) : (
        <div className="overflow-x-auto rounded-xl border border-[#252c38] bg-[#13171e] p-4">
          <table className="w-full text-left text-xs">
            <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
              <tr>
                <th className="py-2 pr-3">Occurred (IST)</th>
                <th className="py-2 pr-3">Event Type</th>
                <th className="py-2 pr-3">Actor</th>
                <th className="py-2 pr-3">Entity</th>
                <th className="py-2 pr-3">Summary</th>
                <th className="py-2 pr-3">Inspect</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#252c38]/60">
              {filtered.map((ev) => (
                <tr key={ev.externalUuid}>
                  <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-400">
                    {formatNotificationTimestampIst(ev.occurredAtUtc)}
                  </td>
                  <td className="py-2.5 pr-3 font-mono font-semibold text-[#9fe870]">
                    {ev.eventType}
                  </td>
                  <td className="py-2.5 pr-3 text-slate-300">
                    {ev.actorUsername || ev.actorType}
                  </td>
                  <td className="py-2.5 pr-3 font-mono text-slate-300">{ev.entityType}</td>
                  <td className="py-2.5 pr-3 text-slate-300">{ev.actionSummary}</td>
                  <td className="py-2.5 pr-3">
                    <button
                      type="button"
                      onClick={() => setSelectedEvent(ev)}
                      className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2 py-1 text-[11px] text-slate-200 hover:border-[#9fe870]/45"
                    >
                      <Eye className="h-3 w-3 text-[#9fe870]" />
                      View
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}

      <AnimatePresence>
        {selectedEvent && (
          <div className="fixed inset-0 z-50 flex justify-end bg-black/70">
            <motion.aside
              initial={{ x: '100%' }}
              animate={{ x: 0 }}
              exit={{ x: '100%' }}
              transition={{ type: 'spring', stiffness: 320, damping: 32 }}
              className="flex h-full w-full max-w-lg flex-col border-l border-[#252c38] bg-[#13171e] p-5 text-xs shadow-2xl"
            >
              <div className="flex items-start justify-between border-b border-[#252c38] pb-3">
                <div>
                  <span className="font-mono font-semibold text-[#9fe870]">
                    {selectedEvent.eventType}
                  </span>
                  <h2 className="mt-1 text-sm font-semibold text-slate-100">
                    {selectedEvent.actionSummary}
                  </h2>
                </div>
                <button
                  type="button"
                  onClick={() => setSelectedEvent(null)}
                  aria-label="Close audit detail"
                  className="rounded p-1 text-slate-400 hover:bg-[#181d26] hover:text-white"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
              <div className="mt-4 flex-1 space-y-3 overflow-y-auto">
                <div className="space-y-1.5 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                  <p>
                    <strong className="text-slate-400">Audit UUID:</strong>{' '}
                    <span className="font-mono text-slate-200">{selectedEvent.externalUuid}</span>
                  </p>
                  <p>
                    <strong className="text-slate-400">Occurred (IST):</strong>{' '}
                    <span className="font-mono text-slate-200">
                      {formatNotificationTimestampIst(selectedEvent.occurredAtUtc)}
                    </span>
                  </p>
                  {selectedEvent.correlationId && (
                    <p>
                      <strong className="text-slate-400">Correlation ID:</strong>{' '}
                      <span className="font-mono text-[#9fe870]">
                        {selectedEvent.correlationId}
                      </span>
                    </p>
                  )}
                </div>
                {selectedEvent.beforeStateJson && (
                  <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                    <p className="mb-1 font-semibold text-slate-400">Before State</p>
                    <pre className="overflow-x-auto font-mono text-[11px] text-slate-300">
                      {selectedEvent.beforeStateJson}
                    </pre>
                  </div>
                )}
                {selectedEvent.afterStateJson && (
                  <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                    <p className="mb-1 font-semibold text-slate-400">After State</p>
                    <pre className="overflow-x-auto font-mono text-[11px] text-slate-300">
                      {selectedEvent.afterStateJson}
                    </pre>
                  </div>
                )}
              </div>
            </motion.aside>
          </div>
        )}
      </AnimatePresence>
    </div>
  )
}
