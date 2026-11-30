import { AnimatePresence, motion } from 'framer-motion'
import { Eye, Lock, RotateCcw, Search, X } from 'lucide-react'
import { useMemo, useState } from 'react'
import { ALL_AUDIT_CATEGORIES } from '../../services/mockAuditMonitoringData'
import type {
  AuditCategory,
  AuditEventRecord,
  AuditSeverity,
} from '../../types/auditMonitoring'

interface AuditExplorerAndDrawerProps {
  events: AuditEventRecord[]
}

const SEVERITY_BADGE: Record<AuditSeverity, string> = {
  Critical: 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]',
  Warning: 'border-amber-500/35 bg-amber-500/12 text-amber-300',
  Info: 'border-sky-500/35 bg-sky-500/12 text-sky-300',
}

export function AuditExplorerAndDrawer({ events }: AuditExplorerAndDrawerProps) {
  const [search, setSearch] = useState('')
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | AuditCategory>('ALL')
  const [severityFilter, setSeverityFilter] = useState<'ALL' | AuditSeverity>('ALL')
  const [selectedEvent, setSelectedEvent] = useState<AuditEventRecord | null>(
    null,
  )

  const filtered = useMemo(() => {
    const q = search.trim().toLowerCase()
    return events.filter((ev) => {
      if (categoryFilter !== 'ALL' && ev.category !== categoryFilter) {
        return false
      }
      if (severityFilter !== 'ALL' && ev.severity !== severityFilter) {
        return false
      }
      if (!q) return true
      return (
        ev.id.toLowerCase().includes(q) ||
        ev.action.toLowerCase().includes(q) ||
        ev.actor.toLowerCase().includes(q) ||
        ev.relatedEntity.toLowerCase().includes(q) ||
        ev.details.toLowerCase().includes(q)
      )
    })
  }, [events, search, categoryFilter, severityFilter])

  const hasFilters =
    search.trim() !== '' ||
    categoryFilter !== 'ALL' ||
    severityFilter !== 'ALL'

  return (
    <div className="space-y-4">
      {/* Immutability Notice & Filters */}
      <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-3">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2 text-xs text-slate-300">
            <Lock className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>
              <strong>Immutable Audit Ledger (Read-Only):</strong> Records cannot be edited or deleted in the UI.
            </span>
          </div>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
            SIMULATED DEMO DATA • {filtered.length} events
          </span>
        </div>

        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between text-xs">
          <div className="relative flex-1 lg:max-w-sm">
            <Search
              className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500"
              aria-hidden="true"
            />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Search Event ID, actor, action, or entity..."
              aria-label="Search audit events"
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
            />
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <select
              aria-label="Filter audit events by category"
              value={categoryFilter}
              onChange={(e) =>
                setCategoryFilter(e.target.value as 'ALL' | AuditCategory)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All 13 Categories</option>
              {ALL_AUDIT_CATEGORIES.map((cat) => (
                <option key={cat} value={cat}>
                  {cat}
                </option>
              ))}
            </select>

            <select
              aria-label="Filter audit events by severity"
              value={severityFilter}
              onChange={(e) =>
                setSeverityFilter(e.target.value as 'ALL' | AuditSeverity)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Severities</option>
              <option value="Critical">Critical</option>
              <option value="Warning">Warning</option>
              <option value="Info">Info</option>
            </select>

            {hasFilters && (
              <button
                type="button"
                onClick={() => {
                  setSearch('')
                  setCategoryFilter('ALL')
                  setSeverityFilter('ALL')
                }}
                className="inline-flex items-center gap-1 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-2 text-slate-300 hover:text-white"
              >
                <RotateCcw className="h-3 w-3" />
                Reset
              </button>
            )}
          </div>
        </div>
      </section>

      {/* Chronological Audit Table */}
      <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
        <div className="overflow-x-auto">
          <table className="w-full min-w-[1040px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] bg-[#11151b] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="py-3 pl-4 pr-3">Event ID</th>
                <th className="px-3 py-3">Timestamp</th>
                <th className="px-3 py-3">Category</th>
                <th className="px-3 py-3">Severity</th>
                <th className="px-3 py-3">Actor</th>
                <th className="px-3 py-3">Action</th>
                <th className="px-3 py-3">Related Entity</th>
                <th className="px-3 py-3">Result</th>
                <th className="py-3 pl-3 pr-4 text-right">Inspect</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-slate-400">
                    No immutable audit records match the current filters.
                  </td>
                </tr>
              ) : (
                filtered.map((ev) => (
                  <tr
                    key={ev.id}
                    onClick={() => setSelectedEvent(ev)}
                    className="cursor-pointer transition-colors hover:bg-[#181d26]/65"
                  >
                    <td className="py-3 pl-4 pr-3 font-mono font-semibold text-slate-200">
                      {ev.id}
                    </td>
                    <td className="tabular-nums px-3 py-3 font-mono text-[11px] text-slate-400">
                      {ev.timestamp}
                    </td>
                    <td className="px-3 py-3 text-slate-300">{ev.category}</td>
                    <td className="px-3 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${SEVERITY_BADGE[ev.severity]}`}
                      >
                        {ev.severity}
                      </span>
                    </td>
                    <td className="px-3 py-3 text-slate-300">{ev.actor}</td>
                    <td className="px-3 py-3 font-medium text-slate-100">
                      {ev.action}
                    </td>
                    <td className="px-3 py-3 font-mono text-slate-300">
                      {ev.relatedEntity}
                    </td>
                    <td className="px-3 py-3">
                      <span
                        className={`font-medium ${
                          ev.result === 'Success (Demo)'
                            ? 'text-[#4ade80]'
                            : ev.result === 'Blocked (Demo)'
                              ? 'text-[#f87171]'
                              : 'text-amber-300'
                        }`}
                      >
                        {ev.result}
                      </span>
                    </td>
                    <td
                      className="py-3 pl-3 pr-4 text-right"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <button
                        type="button"
                        onClick={() => setSelectedEvent(ev)}
                        aria-label={`Inspect audit event ${ev.id}`}
                        className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 text-[11px] text-slate-200 hover:border-[#323c4c]"
                      >
                        <Eye className="h-3 w-3 text-[#9fe870]" />
                        Details
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </section>

      {/* Immutable Audit Event Details Drawer */}
      <AnimatePresence>
        {selectedEvent && (
          <div className="fixed inset-0 z-50 flex justify-end">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.15 }}
              onClick={() => setSelectedEvent(null)}
              className="fixed inset-0 bg-black/70"
              aria-hidden="true"
            />
            <motion.aside
              role="dialog"
              aria-modal="true"
              aria-label={`Audit event details for ${selectedEvent.id}`}
              initial={{ x: 440 }}
              animate={{ x: 0 }}
              exit={{ x: 440 }}
              transition={{ duration: 0.2, ease: 'easeOut' }}
              className="relative z-10 flex h-full w-full max-w-md flex-col border-l border-[#252c38] bg-[#11151b] shadow-2xl"
            >
              <div className="flex items-center justify-between border-b border-[#252c38] px-5 py-4">
                <div className="flex items-center gap-2">
                  <Lock className="h-4 w-4 text-[#9fe870]" />
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {selectedEvent.id} (Immutable)
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => setSelectedEvent(null)}
                  aria-label="Close audit event drawer"
                  className="rounded-lg border border-[#252c38] bg-[#181d26] p-1.5 text-slate-400 hover:text-white"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>

              <div className="flex-1 space-y-4 overflow-y-auto p-5 text-xs">
                <div>
                  <span
                    className={`inline-flex rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${SEVERITY_BADGE[selectedEvent.severity]}`}
                  >
                    {selectedEvent.severity} • {selectedEvent.category}
                  </span>
                  <h3 className="mt-2 text-base font-semibold text-slate-100">
                    {selectedEvent.action}
                  </h3>
                  <p className="mt-1.5 leading-relaxed text-slate-300">
                    {selectedEvent.details}
                  </p>
                </div>

                <dl className="space-y-2 rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                  <div className="flex justify-between">
                    <dt className="text-slate-400">Timestamp</dt>
                    <dd className="font-mono text-slate-200">
                      {selectedEvent.timestamp}
                    </dd>
                  </div>
                  <div className="flex justify-between">
                    <dt className="text-slate-400">Actor</dt>
                    <dd className="font-medium text-slate-200">
                      {selectedEvent.actor}
                    </dd>
                  </div>
                  <div className="flex justify-between">
                    <dt className="text-slate-400">Related Entity</dt>
                    <dd className="font-mono text-slate-100">
                      {selectedEvent.relatedEntity}
                    </dd>
                  </div>
                  {selectedEvent.relatedStrategyVersion && (
                    <div className="flex justify-between gap-2">
                      <dt className="text-slate-400">Strategy / Version</dt>
                      <dd className="text-right font-medium text-slate-100">
                        {selectedEvent.relatedStrategyVersion}
                      </dd>
                    </div>
                  )}
                  {selectedEvent.relatedOrderOrPosition && (
                    <div className="flex justify-between">
                      <dt className="text-slate-400">Order / Position</dt>
                      <dd className="font-mono text-[#9fe870]">
                        {selectedEvent.relatedOrderOrPosition}
                      </dd>
                    </div>
                  )}
                  <div className="flex justify-between">
                    <dt className="text-slate-400">Event Outcome</dt>
                    <dd className="font-semibold text-slate-100">
                      {selectedEvent.result}
                    </dd>
                  </div>
                </dl>

                {(selectedEvent.previousValue || selectedEvent.newValue) && (
                  <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-2">
                    <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                      State Diff (Previous → New)
                    </h4>
                    <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                      <span className="text-[10px] uppercase text-slate-500">
                        Previous Value
                      </span>
                      <p className="mt-0.5 font-mono text-slate-300">
                        {selectedEvent.previousValue ?? '—'}
                      </p>
                    </div>
                    <div className="rounded-lg border border-[#9fe870]/25 bg-[#9fe870]/8 p-2.5">
                      <span className="text-[10px] uppercase text-[#9fe870]">
                        New Value
                      </span>
                      <p className="mt-0.5 font-mono text-slate-100">
                        {selectedEvent.newValue ?? '—'}
                      </p>
                    </div>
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
