import {
  ChevronDown,
  ChevronRight,
  Edit3,
  GitCommit,
  MessageSquarePlus,
  Search,
  Trash2,
} from 'lucide-react'
import { Fragment, useMemo, useState } from 'react'
import type { FormEvent } from 'react'
import { getIndicatorName } from '../../services/mockResearchData'
import type {
  ExperimentStatus,
  ResearchExperiment,
  ResearchInstrument,
} from '../../types/research'
import { formatCurrency } from '../../utils/formatters'
import { NetPnlChart } from '../NetPnlChart'

interface SavedExperimentsPanelProps {
  experiments: ResearchExperiment[]
  compareIds: string[]
  onToggleCompare: (id: string) => void
  onEditExperiment: (experiment: ResearchExperiment) => void
  onDeleteExperiment: (id: string) => void
  onAddNote: (experimentId: string, content: string) => void
}

const STATUS_BADGE_MAP: Record<ExperimentStatus, string> = {
  Draft: 'border-[#2c3543] bg-[#181d26] text-slate-300',
  Testing: 'border-amber-500/30 bg-amber-500/10 text-amber-300',
  Completed: 'border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]',
  Archived: 'border-slate-600/40 bg-slate-700/20 text-slate-400',
}

export function SavedExperimentsPanel({
  experiments,
  compareIds,
  onToggleCompare,
  onEditExperiment,
  onDeleteExperiment,
  onAddNote,
}: SavedExperimentsPanelProps) {
  const [searchQuery, setSearchQuery] = useState('')
  const [instrumentFilter, setInstrumentFilter] = useState<'ALL' | ResearchInstrument>('ALL')
  const [statusFilter, setStatusFilter] = useState<'ALL' | ExperimentStatus>('ALL')
  const [expandedId, setExpandedId] = useState<string | null>(
    experiments[0]?.id ?? null,
  )
  const [noteInput, setNoteInput] = useState('')

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    return experiments.filter((exp) => {
      if (instrumentFilter !== 'ALL' && exp.instrument !== instrumentFilter) {
        return false
      }
      if (statusFilter !== 'ALL' && exp.status !== statusFilter) {
        return false
      }
      if (!q) return true
      return (
        exp.name.toLowerCase().includes(q) ||
        exp.strategyType.toLowerCase().includes(q) ||
        exp.instrument.toLowerCase().includes(q) ||
        exp.version.toLowerCase().includes(q)
      )
    })
  }, [experiments, searchQuery, instrumentFilter, statusFilter])

  const handleNoteSubmit = (e: FormEvent, experimentId: string) => {
    e.preventDefault()
    if (!noteInput.trim()) return
    onAddNote(experimentId, noteInput.trim())
    setNoteInput('')
  }

  return (
    <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
      <div className="flex flex-col gap-3 border-b border-[#252c38] p-4 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              Saved Research Experiments
            </h2>
            <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              DEMO DATA
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Search, filter, inspect research notes & version history, edit, or remove local experiments.
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <div className="relative">
            <Search
              className="pointer-events-none absolute left-2.5 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500"
              aria-hidden="true"
            />
            <input
              type="search"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search experiments..."
              aria-label="Search saved experiments"
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] py-1.5 pl-8 pr-2.5 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
            />
          </div>

          <select
            aria-label="Filter saved experiments by instrument"
            value={instrumentFilter}
            onChange={(e) =>
              setInstrumentFilter(e.target.value as 'ALL' | ResearchInstrument)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Assets</option>
            <option value="BTC">BTC</option>
            <option value="ETH">ETH</option>
            <option value="PAXG">PAXG</option>
          </select>

          <select
            aria-label="Filter saved experiments by status"
            value={statusFilter}
            onChange={(e) =>
              setStatusFilter(e.target.value as 'ALL' | ExperimentStatus)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
          >
            <option value="ALL">All Statuses</option>
            <option value="Draft">Draft</option>
            <option value="Testing">Testing</option>
            <option value="Completed">Completed</option>
            <option value="Archived">Archived</option>
          </select>
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[920px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-3">Experiment Name</th>
              <th className="px-3 py-3">Strategy</th>
              <th className="px-3 py-3">Instrument</th>
              <th className="px-3 py-3">Timeframe</th>
              <th className="px-3 py-3">Created Date</th>
              <th className="px-3 py-3">Status</th>
              <th className="px-3 py-3">Version</th>
              <th className="py-3 pl-3 pr-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {filtered.length === 0 ? (
              <tr>
                <td colSpan={8} className="py-8 text-center text-slate-400">
                  No saved experiments match your search or filter criteria.
                </td>
              </tr>
            ) : (
              filtered.map((exp) => {
                const isExpanded = expandedId === exp.id
                const isCompared = compareIds.includes(exp.id)

                return (
                  <Fragment key={exp.id}>
                    <tr
                      onClick={() =>
                        setExpandedId((prev) => (prev === exp.id ? null : exp.id))
                      }
                      className={`cursor-pointer transition-colors ${
                        isExpanded ? 'bg-[#181d26]' : 'hover:bg-[#181d26]/65'
                      }`}
                    >
                      <td className="py-3.5 pl-4 pr-3">
                        <div className="flex items-center gap-2">
                          {isExpanded ? (
                            <ChevronDown className="h-4 w-4 shrink-0 text-[#9fe870]" />
                          ) : (
                            <ChevronRight className="h-4 w-4 shrink-0 text-slate-500" />
                          )}
                          <div>
                            <div className="font-semibold text-slate-100">
                              {exp.name}
                            </div>
                            <div
                              className={`tabular-nums text-[11px] ${
                                exp.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                              }`}
                            >
                              {formatCurrency(exp.netPnl, true)} (Demo)
                            </div>
                          </div>
                        </div>
                      </td>
                      <td className="px-3 py-3.5 text-slate-300">
                        {exp.strategyType}
                      </td>
                      <td className="px-3 py-3.5">
                        <span className="inline-flex rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 font-mono font-medium text-slate-200">
                          {exp.instrument}
                        </span>
                      </td>
                      <td className="px-3 py-3.5 font-mono text-slate-300">
                        {exp.timeframe}
                      </td>
                      <td className="tabular-nums px-3 py-3.5 font-mono text-slate-400">
                        {exp.createdDate}
                      </td>
                      <td className="px-3 py-3.5">
                        <span
                          className={`inline-flex rounded border px-2 py-0.5 text-[11px] font-medium ${STATUS_BADGE_MAP[exp.status]}`}
                        >
                          {exp.status}
                        </span>
                      </td>
                      <td className="px-3 py-3.5 font-mono text-slate-300">
                        {exp.version}
                      </td>
                      <td
                        className="py-3.5 pl-3 pr-4 text-right"
                        onClick={(e) => e.stopPropagation()}
                      >
                        <div className="inline-flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => onToggleCompare(exp.id)}
                            className={`rounded border px-2 py-1 text-[11px] font-medium transition-colors ${
                              isCompared
                                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                                : 'border-[#252c38] bg-[#161b23] text-slate-400 hover:text-slate-200'
                            }`}
                          >
                            {isCompared ? 'Compared' : 'Compare'}
                          </button>

                          <button
                            type="button"
                            onClick={() =>
                              setExpandedId((prev) =>
                                prev === exp.id ? null : exp.id,
                              )
                            }
                            className="rounded border border-[#252c38] bg-[#161b23] px-2 py-1 text-[11px] font-medium text-slate-200 hover:border-[#323c4c] hover:text-white"
                          >
                            {isExpanded ? 'Hide' : 'View'}
                          </button>

                          <button
                            type="button"
                            onClick={() => onEditExperiment(exp)}
                            aria-label={`Edit ${exp.name}`}
                            title="Edit experiment in Research Form"
                            className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white"
                          >
                            <Edit3 className="h-3.5 w-3.5" />
                          </button>

                          <button
                            type="button"
                            onClick={() => onDeleteExperiment(exp.id)}
                            aria-label={`Delete ${exp.name}`}
                            title="Delete experiment"
                            className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-400 hover:border-[#ef4444]/40 hover:text-[#f87171]"
                          >
                            <Trash2 className="h-3.5 w-3.5" />
                          </button>
                        </div>
                      </td>
                    </tr>

                    {isExpanded && (
                      <tr>
                        <td colSpan={8} className="border-t border-[#252c38] bg-[#0f1319] p-4 sm:p-5">
                          <div className="grid gap-4 xl:grid-cols-12">
                            {/* Left: Conditions, Indicators & Net P&L Graph */}
                            <div className="space-y-4 xl:col-span-7">
                              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
                                <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
                                  <h3 className="font-semibold text-slate-100">
                                    Blueprint Specification ({exp.direction} • {exp.timeframe})
                                  </h3>
                                  <span className="text-[10px] uppercase text-slate-500">
                                    DEMO DATA
                                  </span>
                                </div>
                                <dl className="mt-3 space-y-2">
                                  <div>
                                    <dt className="text-[11px] text-slate-500">Entry Conditions</dt>
                                    <dd className="mt-0.5 text-slate-200">{exp.entryConditions}</dd>
                                  </div>
                                  <div>
                                    <dt className="text-[11px] text-slate-500">Exit Conditions</dt>
                                    <dd className="mt-0.5 text-slate-200">{exp.exitConditions}</dd>
                                  </div>
                                </dl>
                                <div className="mt-3 flex flex-wrap gap-1.5 border-t border-[#252c38] pt-3">
                                  {exp.indicators.map((indId) => (
                                    <span
                                      key={indId}
                                      className="rounded border border-[#9fe870]/25 bg-[#9fe870]/10 px-2 py-0.5 text-[11px] text-[#9fe870]"
                                    >
                                      {getIndicatorName(indId)}
                                    </span>
                                  ))}
                                </div>
                              </div>

                              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                                <div className="mb-2 flex items-center justify-between">
                                  <h4 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                                    Experiment Simulated Net P&L
                                  </h4>
                                  <span className="text-[10px] font-semibold uppercase text-slate-500">
                                    DEMO DATA
                                  </span>
                                </div>
                                <NetPnlChart
                                  data={exp.netPnlSeries.map((pt) => ({
                                    date: pt.step,
                                    netPnl: pt.netPnl,
                                  }))}
                                  strokeColor={exp.netPnl >= 0 ? '#9fe870' : '#ef4444'}
                                  heightClassName="h-60 sm:h-64"
                                  tooltipLabel={`${exp.name} (Demo)`}
                                />
                              </div>
                            </div>

                            {/* Right: Research Notes & Version History */}
                            <div className="space-y-4 xl:col-span-5">
                              {/* Research Notes */}
                              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                                <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
                                  <div className="flex items-center gap-1.5 text-xs font-semibold text-slate-100">
                                    <MessageSquarePlus className="h-3.5 w-3.5 text-[#9fe870]" />
                                    Research Notes
                                  </div>
                                  <span className="text-[11px] text-slate-500">
                                    {exp.notes.length} notes
                                  </span>
                                </div>

                                <form
                                  onSubmit={(e) => handleNoteSubmit(e, exp.id)}
                                  className="mt-3 flex gap-2"
                                >
                                  <input
                                    type="text"
                                    value={noteInput}
                                    onChange={(e) => setNoteInput(e.target.value)}
                                    placeholder="Add a research observation..."
                                    aria-label={`Add note to ${exp.name}`}
                                    className="flex-1 rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
                                  />
                                  <button
                                    type="submit"
                                    className="rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
                                  >
                                    Add
                                  </button>
                                </form>

                                <ul className="mt-3 max-h-40 space-y-2 overflow-y-auto">
                                  {exp.notes.length === 0 ? (
                                    <li className="text-xs text-slate-500">
                                      No notes recorded yet.
                                    </li>
                                  ) : (
                                    exp.notes.map((note) => (
                                      <li
                                        key={note.id}
                                        className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5 text-xs"
                                      >
                                        <p className="text-slate-200">{note.content}</p>
                                        <p className="mt-1 font-mono text-[10px] text-slate-500">
                                          {note.createdAt} • {note.author}
                                        </p>
                                      </li>
                                    ))
                                  )}
                                </ul>
                              </div>

                              {/* Version History */}
                              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                                <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
                                  <div className="flex items-center gap-1.5 text-xs font-semibold text-slate-100">
                                    <GitCommit className="h-3.5 w-3.5 text-[#9fe870]" />
                                    Version History
                                  </div>
                                  <span className="text-[11px] text-slate-500">
                                    {exp.versionHistory.length} revisions
                                  </span>
                                </div>

                                <ul className="mt-3 max-h-44 space-y-2 overflow-y-auto">
                                  {exp.versionHistory.map((rev) => (
                                    <li
                                      key={rev.version}
                                      className="flex items-start justify-between gap-3 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2 text-xs"
                                    >
                                      <div>
                                        <div className="flex items-center gap-2">
                                          <span className="font-mono font-semibold text-[#9fe870]">
                                            {rev.version}
                                          </span>
                                          <span className="font-mono text-[10px] text-slate-500">
                                            {rev.updatedAt}
                                          </span>
                                        </div>
                                        <p className="mt-0.5 text-slate-300">
                                          {rev.summary}
                                        </p>
                                      </div>
                                      <span
                                        className={`tabular-nums shrink-0 font-semibold ${
                                          rev.netPnl >= 0
                                            ? 'text-[#4ade80]'
                                            : 'text-[#f87171]'
                                        }`}
                                      >
                                        {formatCurrency(rev.netPnl, true)}
                                      </span>
                                    </li>
                                  ))}
                                </ul>
                              </div>
                            </div>
                          </div>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                )
              })
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}
