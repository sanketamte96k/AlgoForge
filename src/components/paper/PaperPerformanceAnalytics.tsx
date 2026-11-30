import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { DEMO_PAPER_DAILY_PNL } from '../../services/mockPaperTradingData'
import type { PaperStrategyDeployment } from '../../types/paperTrading'
import {
  CHART_AXIS_COLOR,
  CHART_CURSOR_BAR,
  CHART_CURSOR_LINE,
  CHART_GRID_COLOR,
  CHART_MARGIN_DEFAULT,
  CHART_TOOLTIP_STYLE,
  CHART_ZERO_LINE_COLOR,
  formatUsdAxisTick,
} from '../../utils/chartTheme'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { NetPnlChart } from '../NetPnlChart'

interface PaperPerformanceAnalyticsProps {
  deployments: PaperStrategyDeployment[]
}

export function PaperPerformanceAnalytics({
  deployments,
}: PaperPerformanceAnalyticsProps) {
  const cumulativeSeries = DEMO_PAPER_DAILY_PNL.reduce<
    { date: string; netPnl: number }[]
  >((acc, row) => {
    const prev = acc.length > 0 ? acc[acc.length - 1].netPnl : 0
    acc.push({
      date: row.date,
      netPnl: Number((prev + row.netPnl).toFixed(2)),
    })
    return acc
  }, [])

  const strategyData = deployments.map((d) => ({
    name: d.strategyName,
    netPnl: d.realizedNetPnl,
    winRatePct: d.winRatePct,
    profitFactor: d.profitFactor,
  }))

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Paper Trading Performance Analytics
          </h2>
          <p className="text-xs text-slate-400">
            Recharts Net P&L, drawdown, and strategy efficiency telemetry (SIMULATED DEMO DATA).
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#13171e] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          Net P&L Analytics Only
        </span>
      </div>

      {/* Row 1: Cumulative Net P&L & Daily Net P&L */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Cumulative Paper Net P&L"
          subtitle="Simulated cumulative paper session profit"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <NetPnlChart
            data={cumulativeSeries}
            strokeColor="#9fe870"
            heightClassName="h-72 sm:h-80"
            tooltipLabel="Cumulative Paper Net P&L (Demo)"
          />
        </ChartCard>

        <ChartCard
          title="Daily Paper Net P&L"
          subtitle="Daily simulated net profit and loss"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={DEMO_PAPER_DAILY_PNL}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="date"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={20}
                />
                <YAxis
                  width={56}
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={formatUsdAxisTick}
                />
                <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
                <Tooltip
                  cursor={CHART_CURSOR_BAR}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(val) => [
                    formatCurrency(Number(val), true),
                    'Daily Paper Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {DEMO_PAPER_DAILY_PNL.map((row) => (
                    <Cell
                      key={row.date}
                      fill={row.netPnl >= 0 ? '#22c55e' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </div>

      {/* Row 2: Strategy-wise Net P&L, Drawdown, Win Rate & Profit Factor */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Strategy-Wise Net P&L"
          subtitle="Simulated realized paper net P&L by strategy"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={strategyData}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="name"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={56}
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={formatUsdAxisTick}
                />
                <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
                <Tooltip
                  cursor={CHART_CURSOR_BAR}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(val) => [
                    formatCurrency(Number(val), true),
                    'Strategy Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="netPnl" fill="#9fe870" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Paper Drawdown (%)"
          subtitle="Simulated underwater equity drawdown"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart
                data={DEMO_PAPER_DAILY_PNL}
                margin={CHART_MARGIN_DEFAULT}
              >
                <defs>
                  <linearGradient id="paperDdFill" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#ef4444" stopOpacity={0.05} />
                    <stop offset="95%" stopColor="#ef4444" stopOpacity={0.28} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="date"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={44}
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  domain={[-3, 0]}
                  tickFormatter={(v: number) => `${v}%`}
                />
                <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
                <Tooltip
                  cursor={CHART_CURSOR_LINE}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(val) => [`${Number(val).toFixed(2)}%`, 'Drawdown (Demo)']}
                />
                <Area
                  type="monotone"
                  dataKey="drawdownPct"
                  stroke="#ef4444"
                  strokeWidth={2}
                  fill="url(#paperDdFill)"
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Win Rate & Profit Factor"
          subtitle="Simulated strategy efficiency breakdown"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="space-y-3 text-xs">
            {deployments.map((dep) => (
              <div
                key={dep.id}
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-3"
              >
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-slate-100">
                    {dep.strategyName}
                  </span>
                  <span className="font-mono text-[11px] text-slate-400">
                    {dep.tradesCount} trades
                  </span>
                </div>
                <div className="mt-2 grid grid-cols-2 gap-2">
                  <div>
                    <span className="text-[11px] text-slate-500">Win Rate</span>
                    <p className="tabular-nums font-semibold text-[#9fe870]">
                      {dep.winRatePct.toFixed(1)}%
                    </p>
                  </div>
                  <div className="text-right">
                    <span className="text-[11px] text-slate-500">Profit Factor</span>
                    <p className="tabular-nums font-semibold text-slate-100">
                      {dep.profitFactor.toFixed(2)}
                    </p>
                  </div>
                </div>
              </div>
            ))}
          </div>
        </ChartCard>
      </div>
    </section>
  )
}
