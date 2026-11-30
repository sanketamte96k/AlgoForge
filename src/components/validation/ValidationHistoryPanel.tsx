import { Eye, GitCompare, Search } from 'lucide-react'
import { useMemo, useState } from 'react'
import {
  CartesianGrid,
  Legend,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type {
  ValidationInstrument,
  ValidationReport,
  ValidationResultStatus,
} from '../../types/validation'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { ValidationStatusBadge } from './ValidationStatusBadge'

interface ValidationHistoryPanelProps {
  reports: ValidationReport[]
  activeReportId: string
  onViewReport: (report: ValidationReport) => void
}

const COMPARE_COLORS = ['#9fe870', '#60a5fa', '#eab308', '#c084fc']

export function ValidationHistoryPanel({
  reports,
  activeReportId,
  onViewReport,
}: ValidationHistoryPanelProps) {
  const [searchQuery, setSearchQuery] = useState('')
  const [instrumentFilter, setInstrumentFilter] = useState<'ALL' | ValidationInstrument>('ALL')
  const [resultFilter, setResultFilter] = useState<'ALL' | ValidationResultStatus>('ALL')
  const [compareIds, setCompareIds] = useState<string[]>(
    reports.slice(0, 2).map((r) => r.id),
  )

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    return reports.filter((rep) => {
      if (instrumentFilter !== 'ALL' && rep.config.instrument !== instrumentFilter) {
        return false
      }
      if (resultFilter !== 'ALL' && rep.overallResult !== resultFilter) {
        return false
      }
      if (!q) return true
      return (
        rep.config.strategyName.toLowerCase().includes(q) ||
        rep.config.immutableVersion.toLowerCase().includes(q) ||
        rep.config.instrument.toLowerCase().includes(q) ||
        rep.config.profile.toLowerCase().includes(q)
      )
    })
  }, [reports, searchQuery, instrumentFilter, resultFilter])

  const comparedReports = useMemo(
    () => reports.filter((r) => compareIds.includes(r.id)),
    [reports, compareIds],
  )

  const compareChartData = useMemo(() => {
    if (comparedReports.length === 0) return []
    const steps = comparedReports[0].netPnlTrajectory.map((pt) => pt.step)
    return steps.map((step, idx) => {
      const row: Record<string, string | number> = { step }
      for (const rep of comparedReports) {
        row[rep.id] = rep.netPnlTrajectory[idx]?.netPnl ?? rep.netPnl
      }
      return row
    })
  }, [comparedReports])

  const toggleCompare = (id: string) => {
    setCompareIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    )
  }

  return (
    <div className="space-y-6">
      <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
        <div className="flex flex-col gap-3 border-b border-[#252c38] p-4 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-sm font-semibold text-slate-100">
                Validation History
              </h2>
              <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                SIMULATED DEMO DATA
              </span>
            </div>
            <p className="mt-0.5 text-xs text-slate-400">
              Search, view, and compare historical simulated validation evaluations.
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
                placeholder="Search strategy or version..."
                aria-label="Search validation history"
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] py-1.5 pl-8 pr-2.5 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
              />
            </div>

            <select
              aria-label="Filter validation history by instrument"
              value={instrumentFilter}
              onChange={(e) =>
                setInstrumentFilter(e.target.value as 'ALL' | ValidationInstrument)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Assets</option>
              <option value="BTC">BTC</option>
              <option value="ETH">ETH</option>
              <option value="PAXG">PAXG</option>
            </select>

            <select
              aria-label="Filter validation history by result"
              value={resultFilter}
              onChange={(e) =>
                setResultFilter(e.target.value as 'ALL' | ValidationResultStatus)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Results</option>
              <option value="PASS">PASS</option>
              <option value="FAIL">FAIL</option>
              <option value="INCOMPLETE">INCOMPLETE</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[960px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="py-3 pl-4 pr-3">Strategy & Version</th>
                <th className="px-3 py-3">Instrument</th>
                <th className="px-3 py-3">Validation Date</th>
                <th className="px-3 py-3">Result</th>
                <th className="px-3 py-3 text-right">Net P&L</th>
                <th className="px-3 py-3 text-right">PF / Sharpe</th>
                <th className="px-3 py-3 text-right">Max DD</th>
                <th className="px-3 py-3">Review Status</th>
                <th className="py-3 pl-3 pr-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-8 text-center text-slate-400">
                    No validation reports match the current filters.
                  </td>
                </tr>
              ) : (
                filtered.map((rep) => {
                  const isActive = rep.id === activeReportId
                  const isCompared = compareIds.includes(rep.id)
                  return (
                    <tr
                      key={rep.id}
                      className={`transition-colors ${isActive ? 'bg-[#181d26]' : 'hover:bg-[#181d26]/60'
                        }`}
                    >
                      <td className="py-3 pl-4 pr-3">
                        <div className="font-semibold text-slate-100">
                          {rep.config.strategyName}
                        </div>
                        <div className="font-mono text-[11px] text-slate-500">
                          {rep.config.immutableVersion} • {rep.config.versionHash}
                        </div>
                      </td>
                      <td className="px-3 font-mono text-slate-200">
                        {rep.config.instrument} ({rep.config.timeframe})
                      </td>
                      <td className="tabular-nums px-3 font-mono text-slate-400">
                        {rep.validationDate}
                      </td>
                      <td className="px-3">
                        <ValidationStatusBadge status={rep.overallResult} />
                      </td>
                      <td
                        className={`tabular-nums px-3 text-right font-semibold ${rep.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                          }`}
                      >
                        {formatCurrency(rep.netPnl, true)}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {rep.profitFactor.toFixed(2)} / {rep.sharpeRatio.toFixed(2)}
                      </td>
                      <td className="tabular-nums px-3 text-right text-[#f87171]">
                        {rep.maxDrawdownPct.toFixed(2)}%
                      </td>
                      <td className="px-3 text-slate-300">{rep.reviewStatus}</td>
                      <td className="py-3 pl-3 pr-4 text-right">
                        <div className="inline-flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => onViewReport(rep)}
                            className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[11px] font-medium ${isActive
                                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                                : 'border-[#252c38] bg-[#161b23] text-slate-200 hover:border-[#323c4c]'
                              }`}
                          >
                            <Eye className="h-3 w-3" />
                            View Report
                          </button>

                          <button
                            type="button"
                            onClick={() => toggleCompare(rep.id)}
                            className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[11px] font-medium ${isCompared
                                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                                : 'border-[#252c38] bg-[#161b23] text-slate-400 hover:text-slate-200'
                              }`}
                          >
                            <GitCompare className="h-3 w-3" />
                            {isCompared ? 'Compared' : 'Compare'}
                          </button>
                        </div>
                      </td>
                    </tr>
                  )
                })
              )}
            </tbody>
          </table>
        </div>
      </section>

      {comparedReports.length >= 2 && (
        <ChartCard
          title="Validation Comparison (Net P&L)"
          subtitle={`Comparing ${comparedReports.length} simulated validation reports`}
          badge="SIMULATED DEMO DATA"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart
                data={compareChartData}
                margin={{ top: 10, right: 14, left: 2, bottom: 2 }}
              >
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="step"
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={24}
                />
                <YAxis
                  width={58}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={(v: number) =>
                    v < 0
                      ? `-$${Math.abs(v).toLocaleString('en-US')}`
                      : `$${v.toLocaleString('en-US')}`
                  }
                />
                <ReferenceLine y={0} stroke="#323c4c" strokeDasharray="2 2" />
                <Tooltip
                  contentStyle={{
                    backgroundColor: '#13171e',
                    borderColor: '#252c38',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val, name) => [
                    formatCurrency(Number(val), true),
                    `${name} (Demo)`,
                  ]}
                />
                <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8' }} />
                {comparedReports.map((rep, idx) => {
                  const label = `${rep.config.strategyName} (${rep.config.immutableVersion})`
                  return (
                    <Line
                      key={rep.id}
                      type="monotone"
                      dataKey={rep.id}
                      name={label}
                      stroke={COMPARE_COLORS[idx % COMPARE_COLORS.length]}
                      strokeWidth={2}
                      dot={false}
                    />
                  )
                })}
              </LineChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      )}
    </div>
  )
}
