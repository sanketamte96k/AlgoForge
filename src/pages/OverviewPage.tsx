import { Activity, Info, Layers, TrendingUp, Wallet } from 'lucide-react'
import {
  Area,
  AreaChart,
  CartesianGrid,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { ChartCard } from '../components/ChartCard'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { MonthlyPnlHeatmap } from '../components/overview/MonthlyPnlHeatmap'
import { PortfolioBreakdownCard } from '../components/overview/PortfolioBreakdownCard'
import {
  DEMO_CAPITAL_ALLOCATION,
  DEMO_CUMULATIVE_PNL,
  DEMO_OPEN_POSITIONS,
  DEMO_OVERVIEW_METRICS,
  DEMO_PROFIT_CONTRIBUTION,
  DEMO_RECENT_TRADES,
  DEMO_STRATEGIES,
} from '../services/mockOverviewData'
import {
  CHART_AXIS_COLOR,
  CHART_CURSOR_LINE,
  CHART_GRID_COLOR,
  CHART_MARGIN_DEFAULT,
  CHART_TOOLTIP_STYLE,
  CHART_ZERO_LINE_COLOR,
  formatUsdAxisTick,
} from '../utils/chartTheme'
import { formatCurrency, formatSignedPercent } from '../utils/formatters'

const METRIC_ICONS: Record<string, typeof Wallet> = {
  equity: Wallet,
  'daily-pnl': TrendingUp,
  margin: Layers,
  strategies: Activity,
}

export function OverviewPage() {
  const latestCumulativePnl =
    DEMO_CUMULATIVE_PNL[DEMO_CUMULATIVE_PNL.length - 1]?.cumulativePnl ?? 0
  const activeStrategiesCount = DEMO_STRATEGIES.filter(
    (s) => s.status === 'Active',
  ).length
  const pausedStrategiesCount = DEMO_STRATEGIES.filter(
    (s) => s.status === 'Paused',
  ).length
  const totalStrategiesCount = DEMO_STRATEGIES.length

  const overviewMetrics = DEMO_OVERVIEW_METRICS.map((metric) =>
    metric.id === 'strategies'
      ? {
          ...metric,
          value: `${activeStrategiesCount} / ${totalStrategiesCount}`,
          delta: `${pausedStrategiesCount} paused`,
        }
      : metric,
  )

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Overview"
        description="Simulated portfolio equity, allocation across BTC, ETH & PAXG, and strategy performance."
        badge="DEMO DATA"
        actions={
          <div className="inline-flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs text-slate-400">
            <Info className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            <span>Simulated figures only — not a live account</span>
          </div>
        }
      />

      {/* KPI Metrics Row */}
      <section aria-label="Portfolio summary metrics" className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        {overviewMetrics.map((metric) => {
          const Icon = METRIC_ICONS[metric.id] ?? Activity
          return (
            <MetricCard
              key={metric.id}
              label={metric.label}
              value={metric.value}
              delta={metric.delta}
              deltaTone={metric.deltaTone}
              sublabel={metric.sublabel}
              icon={<Icon className="h-4 w-4" aria-hidden="true" />}
            />
          )
        })}
      </section>

      {/* Primary Charts Row */}
      <section className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Portfolio Cumulative Net P&L"
          subtitle="30-day simulated net profit trajectory across active strategies"
          badge="DEMO DATA"
          className="xl:col-span-9"
          action={
            <div className="flex items-center gap-2 text-xs">
              <span className="text-slate-400">30D Net P&L:</span>
              <span
                className={`tabular-nums font-mono font-semibold ${
                  latestCumulativePnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }`}
              >
                {formatCurrency(latestCumulativePnl, true)}
              </span>
            </div>
          }
        >
          <div className="h-72 w-full sm:h-[360px] lg:h-[380px]">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart
                data={DEMO_CUMULATIVE_PNL}
                margin={CHART_MARGIN_DEFAULT}
              >
                <defs>
                  <linearGradient id="pnlFill" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#9fe870" stopOpacity={0.28} />
                    <stop offset="95%" stopColor="#9fe870" stopOpacity={0.0} />
                  </linearGradient>
                </defs>
                <CartesianGrid
                  stroke={CHART_GRID_COLOR}
                  strokeDasharray="3 3"
                  vertical={false}
                />
                <XAxis
                  dataKey="date"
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
                  formatter={(value) => [
                    formatCurrency(Number(value), true),
                    'Cumulative Net P&L (Demo)',
                  ]}
                />
                <Area
                  type="monotone"
                  dataKey="cumulativePnl"
                  stroke="#9fe870"
                  strokeWidth={2.25}
                  fill="url(#pnlFill)"
                  activeDot={{ r: 4.5, fill: '#9fe870', stroke: '#0b0d10', strokeWidth: 2 }}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <PortfolioBreakdownCard
          allocationData={DEMO_CAPITAL_ALLOCATION}
          profitSummary={DEMO_PROFIT_CONTRIBUTION}
        />
      </section>

      {/* Full-Width Monthly P&L Heatmap Row */}
      <section aria-label="Monthly P&L calendar heatmap">
        <MonthlyPnlHeatmap />
      </section>

      {/* Strategy Performance Row */}
      <section>
        <ChartCard
          title="Strategy Performance"
          subtitle="Simulated attribution by strategy engine"
          badge="DEMO DATA"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[560px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2.5 pr-3">Strategy</th>
                  <th className="pb-2.5 px-3">Pair</th>
                  <th className="pb-2.5 px-3">Status</th>
                  <th className="pb-2.5 px-3 text-right">Win Rate</th>
                  <th className="pb-2.5 px-3 text-right">Sharpe</th>
                  <th className="pb-2.5 px-3 text-right">Max DD</th>
                  <th className="pb-2.5 pl-3 text-right">Net P&L</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {DEMO_STRATEGIES.map((strategy) => (
                  <tr
                    key={strategy.id}
                    className="transition-colors hover:bg-[#181d26]/70"
                  >
                    <td className="py-2.5 pr-3">
                      <div className="font-medium text-slate-100">{strategy.name}</div>
                      <div className="text-[11px] text-slate-500">{strategy.timeframe}</div>
                    </td>
                    <td className="px-3 font-mono text-slate-300">{strategy.pair}</td>
                    <td className="px-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[11px] font-medium ${
                          strategy.status === 'Active'
                            ? 'border-[#9fe870]/30 bg-[#9fe870]/10 text-[#9fe870]'
                            : 'border-[#252c38] bg-[#181d26] text-slate-400'
                        }`}
                      >
                        {strategy.status}
                      </span>
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-300">
                      {strategy.winRatePct.toFixed(1)}%
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-300">
                      {strategy.sharpe.toFixed(2)}
                    </td>
                    <td className="tabular-nums px-3 text-right text-[#f87171]">
                      {strategy.maxDrawdownPct.toFixed(1)}%
                    </td>
                    <td
                      className={`tabular-nums py-2.5 pl-3 text-right font-semibold ${
                        strategy.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(strategy.netPnl, true)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>
      </section>

      {/* Open Positions & Recent Trades Row */}
      <section className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Open Positions Summary"
          subtitle="Active simulated exposures across crypto & gold perps"
          badge="DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[500px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2.5 pr-3">Contract</th>
                  <th className="pb-2.5 px-3">Side</th>
                  <th className="pb-2.5 px-3 text-right">Size</th>
                  <th className="pb-2.5 px-3 text-right">Entry / Mark</th>
                  <th className="pb-2.5 pl-3 text-right">Unrealized P&L</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {DEMO_OPEN_POSITIONS.map((pos) => (
                  <tr key={pos.id} className="hover:bg-[#181d26]/70">
                    <td className="py-3 pr-3">
                      <div className="font-mono font-medium text-slate-100">
                        {pos.symbol}
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {pos.leverage} • {formatCurrency(pos.notionalUsd)}
                      </div>
                    </td>
                    <td className="px-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                          pos.side === 'LONG'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        {pos.side}
                      </span>
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-200">
                      {pos.size}
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-300">
                      <div>{formatCurrency(pos.entryPrice)}</div>
                      <div className="text-[11px] text-slate-500">
                        {formatCurrency(pos.markPrice)}
                      </div>
                    </td>
                    <td className="tabular-nums py-3 pl-3 text-right">
                      <div
                        className={`font-semibold ${
                          pos.unrealizedPnl >= 0
                            ? 'text-[#4ade80]'
                            : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(pos.unrealizedPnl, true)}
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {formatSignedPercent(pos.unrealizedPct)}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>

        <ChartCard
          title="Recent Trades"
          subtitle="Latest simulated paper fills"
          badge="DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[500px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2.5 pr-3">Time</th>
                  <th className="pb-2.5 px-3">Contract</th>
                  <th className="pb-2.5 px-3">Side</th>
                  <th className="pb-2.5 px-3 text-right">Qty / Price</th>
                  <th className="pb-2.5 pl-3 text-right">Realized P&L</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {DEMO_RECENT_TRADES.map((trade) => (
                  <tr key={trade.id} className="hover:bg-[#181d26]/70">
                    <td className="tabular-nums py-3 pr-3 font-mono text-slate-400">
                      {trade.timestamp}
                    </td>
                    <td className="px-3">
                      <div className="font-mono font-medium text-slate-100">
                        {trade.symbol}
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {trade.strategy}
                      </div>
                    </td>
                    <td className="px-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                          trade.side === 'LONG'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        {trade.side}
                      </span>
                    </td>
                    <td className="tabular-nums px-3 text-right text-slate-300">
                      <div>{trade.quantity}</div>
                      <div className="text-[11px] text-slate-500">
                        @ {formatCurrency(trade.fillPrice)}
                      </div>
                    </td>
                    <td
                      className={`tabular-nums py-3 pl-3 text-right font-semibold ${
                        trade.realizedPnl >= 0
                          ? 'text-[#4ade80]'
                          : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(trade.realizedPnl, true)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>
      </section>
    </div>
  )
}
