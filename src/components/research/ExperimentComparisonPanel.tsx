import { useMemo } from 'react'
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
import type { ResearchExperiment } from '../../types/research'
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

interface ExperimentComparisonPanelProps {
  experiments: ResearchExperiment[]
  selectedIds: string[]
  onToggleCompare: (id: string) => void
}

const COMPARE_COLORS = [
  '#9fe870',
  '#60a5fa',
  '#eab308',
  '#c084fc',
  '#fb7185',
]

export function ExperimentComparisonPanel({
  experiments,
  selectedIds,
  onToggleCompare,
}: ExperimentComparisonPanelProps) {
  const comparedExperiments = useMemo(
    () => experiments.filter((exp) => selectedIds.includes(exp.id)),
    [experiments, selectedIds],
  )

  const chartData = useMemo(() => {
    if (comparedExperiments.length === 0) return []
    const steps = comparedExperiments[0].netPnlSeries.map((pt) => pt.step)
    return steps.map((step, idx) => {
      const row: Record<string, string | number> = { step }
      for (const exp of comparedExperiments) {
        row[exp.id] = exp.netPnlSeries[idx]?.netPnl ?? exp.netPnl
      }
      return row
    })
  }, [comparedExperiments])

  return (
    <div className="space-y-6">
      <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <h2 className="text-sm font-semibold text-slate-100">
              Select Saved Experiments to Compare
            </h2>
            <p className="mt-0.5 text-xs text-slate-400">
              Toggle multiple simulated experiments to compare metrics and cumulative net P&L curves (DEMO DATA).
            </p>
          </div>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[11px] text-slate-400">
            {comparedExperiments.length} selected
          </span>
        </div>

        <div className="mt-3 flex flex-wrap gap-2">
          {experiments.map((exp) => {
            const activeIdx = comparedExperiments.findIndex((c) => c.id === exp.id)
            const active = activeIdx !== -1
            const color = active
              ? COMPARE_COLORS[activeIdx % COMPARE_COLORS.length]
              : '#475569'

            return (
              <button
                key={exp.id}
                type="button"
                onClick={() => onToggleCompare(exp.id)}
                className={`inline-flex items-center gap-2 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors ${
                  active
                    ? 'border-[#9fe870]/45 bg-[#181d26] text-slate-100'
                    : 'border-[#252c38] bg-[#0b0d10] text-slate-400 hover:text-slate-200'
                }`}
              >
                <span
                  className="h-2.5 w-2.5 rounded-sm"
                  style={{ backgroundColor: color }}
                />
                <span>{exp.name}</span>
                <span className="font-mono text-[10px] text-slate-500">
                  {exp.instrument} • {exp.timeframe}
                </span>
              </button>
            )
          })}
        </div>
      </section>

      {comparedExperiments.length === 0 ? (
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-10 text-center text-xs text-slate-400">
          Select at least one saved experiment above to display comparative net P&L graphs and metrics.
        </div>
      ) : (
        <>
          <ChartCard
            title="Comparative Net P&L Performance"
            subtitle="Multi-experiment simulated cumulative net P&L comparison"
            badge="DEMO DATA"
          >
            <div className="h-80 w-full sm:h-[360px]">
              <ResponsiveContainer width="100%" height="100%">
                <LineChart
                  data={chartData}
                  margin={CHART_MARGIN_DEFAULT}
                >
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
                  {comparedExperiments.map((exp, idx) => (
                    <Line
                      key={exp.id}
                      type="monotone"
                      dataKey={exp.id}
                      name={exp.name}
                      stroke={COMPARE_COLORS[idx % COMPARE_COLORS.length]}
                      strokeWidth={2}
                      dot={false}
                    />
                  ))}
                </LineChart>
              </ResponsiveContainer>
            </div>
          </ChartCard>

          <ChartCard
            title="Experiment Metrics Comparison"
            subtitle="Side-by-side simulated evaluation summary"
            badge="DEMO DATA"
          >
            <div className="overflow-x-auto">
              <table className="w-full min-w-[720px] text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                    <th className="pb-2.5 pr-3">Experiment</th>
                    <th className="px-3 pb-2.5">Asset / TF</th>
                    <th className="px-3 pb-2.5 text-right">Net P&L</th>
                    <th className="px-3 pb-2.5 text-right">Profit Factor</th>
                    <th className="px-3 pb-2.5 text-right">Win Rate</th>
                    <th className="px-3 pb-2.5 text-right">Max Drawdown</th>
                    <th className="px-3 pb-2.5 text-right">Trades</th>
                    <th className="pl-3 pb-2.5 text-right">Sharpe Ratio</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {comparedExperiments.map((exp, idx) => (
                    <tr key={exp.id} className="hover:bg-[#181d26]/60">
                      <td className="py-3 pr-3 font-semibold text-slate-100">
                        <div className="flex items-center gap-2">
                          <span
                            className="h-2.5 w-2.5 rounded-sm"
                            style={{
                              backgroundColor:
                                COMPARE_COLORS[idx % COMPARE_COLORS.length],
                            }}
                          />
                          <span>{exp.name}</span>
                        </div>
                      </td>
                      <td className="px-3 font-mono text-slate-300">
                        {exp.instrument} • {exp.timeframe}
                      </td>
                      <td
                        className={`tabular-nums px-3 text-right font-semibold ${
                          exp.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(exp.netPnl, true)}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {exp.profitFactor.toFixed(2)}
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {exp.winRatePct.toFixed(1)}%
                      </td>
                      <td className="tabular-nums px-3 text-right text-[#f87171]">
                        {exp.maxDrawdownPct.toFixed(1)}%
                      </td>
                      <td className="tabular-nums px-3 text-right text-slate-200">
                        {exp.tradesCount}
                      </td>
                      <td className="tabular-nums py-3 pl-3 text-right font-semibold text-slate-100">
                        {exp.sharpeRatio.toFixed(2)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </ChartCard>
        </>
      )}
    </div>
  )
}
