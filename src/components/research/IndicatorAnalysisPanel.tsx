import { BookOpen, Info } from 'lucide-react'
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
import { INDICATOR_CATALOG } from '../../services/mockResearchData'
import type { IndicatorId, ResearchInstrument } from '../../types/research'
import {
  CHART_AXIS_COLOR,
  CHART_CURSOR_LINE,
  CHART_GRID_COLOR,
  CHART_MARGIN_DEFAULT,
  CHART_TOOLTIP_STYLE,
  CHART_ZERO_LINE_COLOR,
  formatUsdAxisTick,
} from '../../utils/chartTheme'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

export function IndicatorAnalysisPanel() {
  const [instrument, setInstrument] = useState<ResearchInstrument>('BTC')
  const [selectedIds, setSelectedIds] = useState<IndicatorId[]>([
    'ema_20_50',
    'rsi_14',
    'adx_14',
  ])

  const toggleIndicator = (id: IndicatorId) => {
    setSelectedIds((prev) => {
      if (prev.includes(id)) {
        return prev.length > 1 ? prev.filter((item) => item !== id) : prev
      }
      return [...prev, id]
    })
  }

  const selectedIndicators = useMemo(
    () => INDICATOR_CATALOG.filter((ind) => selectedIds.includes(ind.id)),
    [selectedIds],
  )

  const chartData = useMemo(() => {
    const steps = INDICATOR_CATALOG[0].byInstrument[instrument].pnlSeries.map(
      (pt) => pt.step,
    )
    return steps.map((step, idx) => {
      const row: Record<string, string | number> = { step }
      for (const ind of selectedIndicators) {
        row[ind.name] = ind.byInstrument[instrument].pnlSeries[idx]?.netPnl ?? 0
      }
      return row
    })
  }, [instrument, selectedIndicators])

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Indicator Selection & Comparison
          </h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Compare deterministic signal statistics and net P&L attribution across technical indicators (DEMO DATA).
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="text-slate-400">Instrument:</span>
          {(['BTC', 'ETH', 'PAXG'] as ResearchInstrument[]).map((asset) => (
            <button
              key={asset}
              type="button"
              onClick={() => setInstrument(asset)}
              className={`rounded-lg border px-3 py-1.5 font-mono font-medium transition-colors ${
                instrument === asset
                  ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                  : 'border-[#252c38] bg-[#0b0d10] text-slate-400 hover:text-slate-200'
              }`}
            >
              {asset}
            </button>
          ))}
        </div>
      </div>

      {/* Indicator Selector Chips */}
      <div className="flex flex-wrap gap-2">
        {INDICATOR_CATALOG.map((ind) => {
          const active = selectedIds.includes(ind.id)
          return (
            <button
              key={ind.id}
              type="button"
              onClick={() => toggleIndicator(ind.id)}
              className={`inline-flex items-center gap-2 rounded-lg border px-3 py-2 text-xs font-medium transition-colors ${
                active
                  ? 'border-[#9fe870]/45 bg-[#181d26] text-slate-100'
                  : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
              }`}
            >
              <span
                className="h-2.5 w-2.5 rounded-sm"
                style={{ backgroundColor: active ? ind.color : '#475569' }}
                aria-hidden="true"
              />
              <span>{ind.name}</span>
              <span className="rounded bg-[#0b0d10] px-1.5 py-0.5 text-[10px] text-slate-500">
                {ind.category}
              </span>
            </button>
          )
        })}
      </div>

      {/* Comparative Net P&L Graph (Recharts only) */}
      <ChartCard
        title={`Indicator Net P&L Attribution — ${instrument}-PERP`}
        subtitle="Cumulative simulated net P&L by indicator signal (no candlestick or OHLC charts)"
        badge="DEMO DATA"
      >
        <div className="h-80 w-full sm:h-[360px]">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={chartData} margin={CHART_MARGIN_DEFAULT}>
              <CartesianGrid
                stroke={CHART_GRID_COLOR}
                strokeDasharray="3 3"
                vertical={false}
              />
              <XAxis
                dataKey="step"
                stroke={CHART_AXIS_COLOR}
                fontSize={11}
                tickLine={false}
                axisLine={false}
                minTickGap={24}
              />
              <YAxis
                width={58}
                stroke={CHART_AXIS_COLOR}
                fontSize={11}
                tickLine={false}
                axisLine={false}
                tickFormatter={formatUsdAxisTick}
              />
              <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} strokeDasharray="2 2" />
              <Tooltip
                cursor={CHART_CURSOR_LINE}
                contentStyle={CHART_TOOLTIP_STYLE}
                formatter={(value, name) => [
                  formatCurrency(Number(value), true),
                  `${name} (Demo)`,
                ]}
              />
              <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8', paddingTop: '6px' }} />
              {selectedIndicators.map((ind) => (
                <Line
                  key={ind.id}
                  type="monotone"
                  dataKey={ind.name}
                  stroke={ind.color}
                  strokeWidth={2}
                  dot={false}
                />
              ))}
            </LineChart>
          </ResponsiveContainer>
        </div>
      </ChartCard>

      {/* Comparison Table */}
      <ChartCard
        title={`Indicator Comparison Table (${instrument})`}
        subtitle="Deterministic mock signal statistics"
        badge="DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[700px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Indicator</th>
                <th className="px-3 pb-2.5">Category</th>
                <th className="px-3 pb-2.5">Simulated Reading</th>
                <th className="px-3 pb-2.5 text-right">Win Rate</th>
                <th className="px-3 pb-2.5 text-right">Profit Factor</th>
                <th className="px-3 pb-2.5 text-right">Max Drawdown</th>
                <th className="pl-3 pb-2.5 text-right">Net P&L</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {selectedIndicators.map((ind) => {
                const stats = ind.byInstrument[instrument]
                return (
                  <tr key={ind.id} className="hover:bg-[#181d26]/60">
                    <td className="py-3 pr-3 font-semibold text-slate-100">
                      <div className="flex items-center gap-2">
                        <span
                          className="h-2 w-2 rounded-full"
                          style={{ backgroundColor: ind.color }}
                        />
                        {ind.name}
                      </div>
                    </td>
                    <td className="px-3 text-slate-300">{ind.category}</td>
                    <td className="px-3 font-mono text-slate-300">
                      {stats.currentState}
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-200">
                      {stats.winRatePct.toFixed(1)}%
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-200">
                      {stats.profitFactor.toFixed(2)}
                    </td>
                    <td className="tabular-nums px-3 text-right text-[#f87171]">
                      {stats.maxDrawdownPct.toFixed(1)}%
                    </td>
                    <td className="tabular-nums py-3 pl-3 text-right font-semibold text-[#4ade80]">
                      {formatCurrency(stats.netPnl, true)}
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </ChartCard>

      {/* Explanatory Descriptions */}
      <section className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
        {selectedIndicators.map((ind) => (
          <article
            key={ind.id}
            className="rounded-xl border border-[#252c38] bg-[#13171e] p-4"
          >
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <BookOpen className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
                <h3 className="text-xs font-semibold text-slate-100">{ind.name}</h3>
              </div>
              <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] uppercase text-slate-400">
                {ind.category}
              </span>
            </div>
            <p className="mt-2 text-xs leading-relaxed text-slate-300">
              {ind.description}
            </p>
            <div className="mt-3 flex items-start gap-2 rounded-lg border border-[#252c38] bg-[#181d26] p-2.5 text-[11px] text-slate-400">
              <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#9fe870]" />
              <span>{ind.beginnerTip}</span>
            </div>
          </article>
        ))}
      </section>
    </div>
  )
}
