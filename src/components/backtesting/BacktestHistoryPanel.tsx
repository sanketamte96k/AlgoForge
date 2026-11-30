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
  BacktestInstrument,
  BacktestReport,
  RiskProfileName,
} from '../../types/backtesting'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface BacktestHistoryPanelProps {
  history: BacktestReport[]
  activeReportId: string
  onViewReport: (report: BacktestReport) => void
}

const COMPARE_COLORS = ['#9fe870', '#60a5fa', '#eab308', '#c084fc']

export function BacktestHistoryPanel({
  history,
  activeReportId,
  onViewReport,
}: BacktestHistoryPanelProps) {
  const [searchQuery, setSearchQuery] = useState('')
  const [instrumentFilter, setInstrumentFilter] = useState<'ALL' | BacktestInstrument>('ALL')
  const [profileFilter, setProfileFilter] = useState<'ALL' | RiskProfileName>('ALL')
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'Completed' | 'Failed' | 'Cancelled'>('ALL')
  const [compareIds, setCompareIds] = useState<string[]>(
    history
      .filter((r) => r.status === 'Completed')
      .slice(0, 2)
      .map((r) => r.id),
  )

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    return history.filter((item) => {
      if (instrumentFilter !== 'ALL' && item.config.instrument !== instrumentFilter) {
        return false
      }
      if (profileFilter !== 'ALL' && item.config.riskProfile !== profileFilter) {
        return false
      }
      if (statusFilter !== 'ALL' && item.status !== statusFilter) {
        return false
      }
      if (!q) return true
      return (
        item.config.strategyLabel.toLowerCase().includes(q) ||
        item.config.version.toLowerCase().includes(q) ||
        item.config.instrument.toLowerCase().includes(q)
      )
    })
  }, [history, searchQuery, instrumentFilter, profileFilter, statusFilter])

  const comparedReports = useMemo(
    () =>
      history.filter(
        (r) => compareIds.includes(r.id) && r.status === 'Completed',
      ),
    [history, compareIds],
  )

  const compareChartData = useMemo(() => {
    if (comparedReports.length === 0) return []
    const dates = comparedReports[0].curve.map((pt) => pt.date)
    return dates.map((date, idx) => {
      const row: Record<string, string | number> = { date }
      for (const rep of comparedReports) {
        row[rep.id] = rep.curve[idx]?.netPnl ?? rep.netPnl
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
                Backtest History
              </h2>
              <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
                SIMULATED DEMO DATA
              </span>
            </div>
            <p className="mt-0.5 text-xs text-slate-400">
              Search, filter, view, and compare previous simulated backtest reports.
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
                placeholder="Search history..."
                aria-label="Search backtest history"
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] py-1.5 pl-8 pr-2.5 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
              />
            </div>

            <select
              aria-label="Filter history by instrument"
              value={instrumentFilter}
              onChange={(e) =>
                setInstrumentFilter(e.target.value as 'ALL' | BacktestInstrument)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Assets</option>
              <option value="BTC">BTC</option>
              <option value="ETH">ETH</option>
              <option value="PAXG">PAXG</option>
            </select>

            <select
              aria-label="Filter history by risk profile"
              value={profileFilter}
              onChange={(e) =>
                setProfileFilter(e.target.value as 'ALL' | RiskProfileName)
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Profiles</option>
              <option value="Conservative">Conservative</option>
              <option value="Balanced">Balanced</option>
              <option value="Aggressive">Aggressive</option>
              <option value="Custom">Custom</option>
            </select>

            <select
              aria-label="Filter history by status"
              value={statusFilter}
              onChange={(e) =>
                setStatusFilter(
                  e.target.value as 'ALL' | 'Completed' | 'Failed' | 'Cancelled',
                )
              }
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
            >
              <option value="ALL">All Statuses</option>
              <option value="Completed">Completed</option>
              <option value="Failed">Failed</option>
              <option value="Cancelled">Cancelled</option>
            </select>
          </div>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[960px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="py-3 pl-4 pr-3">Strategy & Version</th>
                <th className="px-3 py-3">Instrument</th>
                <th className="px-3 py-3">Timeframe</th>
                <th className="px-3 py-3">Risk Profile</th>
                <th className="px-3 py-3 text-right">Net P&L</th>
                <th className="px-3 py-3 text-right">Profit Factor</th>
                <th className="px-3 py-3 text-right">Drawdown</th>
                <th className="px-3 py-3">Execution Date</th>
                <th className="px-3 py-3">Status</th>
                <th className="py-3 pl-3 pr-4 text-right">Actions</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {filtered.length === 0 ? (
                <tr>
                  <td colSpan={10} className="py-8 text-center text-slate-400">
                    No simulated backtest records match the current filters.
                  </td>
                </tr>
              ) : (
                filtered.map((item) => {
                  const isActive = item.id === activeReportId
                  const isCompared = compareIds.includes(item.id)
                  return (
                    <tr
                      key={item.id}
                      className={`transition-colors ${
                        isActive ? 'bg-[#181d26]' : 'hover:bg-[#181d26]/60'
                      }`}
                    >
                      <td className="py-3 pl-4 pr-3">
                        <div className="font-semibold text-slate-100">
                          {item.config.strategyLabel}
                        </div>
                        <div className="font-mono text-[11px] text-slate-500">
                          {item.config.version}
                        </div>
                      </td>
                      <td className="px-3 font-mono text-slate-200">
                        {item.config.instrument}
                      </td>
                      <td className="px-3 font-mono text-slate-300">
                        {item.config.timeframe}
                      </td>
                      <td className="px-3 text-slate-300">
                        {item.config.riskProfile}
                      </td>
                      <td
                        className={`tabular-nums px-3 text-right font-semibold ${
                          item.netPnl > 0
                            ? 'text-[#4ade80]'
                            : item.netPnl < 0
                              ? 'text-[#f87171]'
                              : 'text-slate-400'
                        }`}
                      >
                        {item.status === 'Completed'
                          ? formatCurrency(item.netPnl, true)
                          : '—'}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {item.status === 'Completed'
                          ? item.profitFactor.toFixed(2)
                          : '—'}
                      </td>
                      <td className="tabular-nums px-3 text-right text-[#f87171]">
                        {item.status === 'Completed'
                          ? `${item.maxDrawdownPct.toFixed(2)}%`
                          : '—'}
                      </td>
                      <td className="tabular-nums px-3 font-mono text-slate-400">
                        {item.executedAt}
                      </td>
                      <td className="px-3">
                        <span
                          className={`inline-flex rounded border px-2 py-0.5 text-[11px] font-medium ${
                            item.status === 'Completed'
                              ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                              : item.status === 'Failed'
                                ? 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                                : 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                          }`}
                        >
                          {item.status}
                        </span>
                      </td>
                      <td className="py-3 pl-3 pr-4 text-right">
                        <div className="inline-flex items-center justify-end gap-1.5">
                          <button
                            type="button"
                            onClick={() => onViewReport(item)}
                            className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[11px] font-medium ${
                              isActive
                                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                                : 'border-[#252c38] bg-[#161b23] text-slate-200 hover:border-[#323c4c]'
                            }`}
                          >
                            <Eye className="h-3 w-3" />
                            View
                          </button>

                          {item.status === 'Completed' && (
                            <button
                              type="button"
                              onClick={() => toggleCompare(item.id)}
                              className={`inline-flex items-center gap-1 rounded border px-2 py-1 text-[11px] font-medium ${
                                isCompared
                                  ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                                  : 'border-[#252c38] bg-[#161b23] text-slate-400 hover:text-slate-200'
                              }`}
                            >
                              <GitCompare className="h-3 w-3" />
                              {isCompared ? 'Selected' : 'Compare'}
                            </button>
                          )}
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
          title="Previous Backtest Reports Comparison"
          subtitle={`Comparing ${comparedReports.length} completed simulated runs`}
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
                  dataKey="date"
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
                    v < 0 ? `-$${Math.abs(v).toLocaleString('en-US')}` : `$${v.toLocaleString('en-US')}`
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
                    `${name} (Simulated)`,
                  ]}
                />
                <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8' }} />
                {comparedReports.map((rep, idx) => {
                  const label = `${rep.config.strategyLabel} (${rep.config.riskProfile})`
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
