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
import { DEMO_LIVE_ANALYTICS_SERIES } from '../../services/mockLiveTradingData'
import type { LiveStrategyRegistryRow } from '../../types/liveTrading'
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

interface LivePerformanceAnalyticsProps {
  registry: LiveStrategyRegistryRow[]
}

export function LivePerformanceAnalytics({
  registry,
}: LivePerformanceAnalyticsProps) {
  const cumulativeSeries = DEMO_LIVE_ANALYTICS_SERIES.map((pt) => ({
    date: pt.date,
    netPnl: pt.cumulativeNetPnl,
  }))

  const strategyData = registry.map((row) => ({
    id: row.id,
    name: row.strategyName,
    netPnl: row.netPnl,
  }))

  const instrumentData = (['BTC', 'ETH', 'PAXG'] as const).map((asset) => ({
    instrument: asset,
    netPnl: Number(
      registry
        .filter((r) => r.instrument === asset)
        .reduce((sum, r) => sum + r.netPnl, 0)
        .toFixed(2),
    ),
  }))

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Live Performance Analytics (Simulated Preview)
          </h2>
          <p className="text-xs text-slate-400">
            Recharts Net P&L and drawdown analytics only (SIMULATED DEMO DATA • No candlesticks or OHLC).
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#13171e] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          Net P&L Analytics Only
        </span>
      </div>

      {/* Row 1: Cumulative Net P&L & Daily Net P&L */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Cumulative Net P&L"
          subtitle="Simulated live registry cumulative net P&L"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <NetPnlChart
            data={cumulativeSeries}
            strokeColor="#9fe870"
            heightClassName="h-72 sm:h-80"
            tooltipLabel="Cumulative Net P&L (Demo)"
          />
        </ChartCard>

        <ChartCard
          title="Daily Net P&L"
          subtitle="Daily simulated net profit and loss"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={DEMO_LIVE_ANALYTICS_SERIES}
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
                    'Daily Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="dailyNetPnl" radius={[4, 4, 0, 0]}>
                  {DEMO_LIVE_ANALYTICS_SERIES.map((pt) => (
                    <Cell
                      key={pt.date}
                      fill={pt.dailyNetPnl >= 0 ? '#22c55e' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </div>

      {/* Row 2: Strategy-wise Net P&L, Drawdown, Instrument-wise Net P&L */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Strategy-Wise Net P&L"
          subtitle="Simulated net P&L by registry strategy"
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
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {strategyData.map((row) => (
                    <Cell
                      key={row.id}
                      fill={row.netPnl >= 0 ? '#9fe870' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Drawdown (%)"
          subtitle="Simulated live registry underwater drawdown"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart
                data={DEMO_LIVE_ANALYTICS_SERIES}
                margin={CHART_MARGIN_DEFAULT}
              >
                <defs>
                  <linearGradient id="liveDdFill" x1="0" y1="0" x2="0" y2="1">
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
                  fill="url(#liveDdFill)"
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Instrument-Wise Net P&L"
          subtitle="BTC, ETH, and PAXG simulated net attribution"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={instrumentData}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="instrument"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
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
                    'Instrument Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {instrumentData.map((item) => (
                    <Cell
                      key={item.instrument}
                      fill={item.netPnl >= 0 ? '#60a5fa' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </div>
    </section>
  )
}
