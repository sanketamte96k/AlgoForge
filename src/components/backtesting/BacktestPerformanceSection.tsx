import {
  Activity,
  AlertCircle,
  BarChart3,
  Percent,
  TrendingDown,
} from 'lucide-react'
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type { BacktestReport } from '../../types/backtesting'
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
import { formatCurrency, formatSignedPercent } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { MetricCard } from '../MetricCard'
import { NetPnlChart } from '../NetPnlChart'

interface BacktestPerformanceSectionProps {
  report: BacktestReport
}

export function BacktestPerformanceSection({
  report,
}: BacktestPerformanceSectionProps) {
  if (report.status !== 'Completed') {
    return (
      <section className="rounded-xl border border-[#ef4444]/35 bg-[#13171e] p-6 text-center">
        <AlertCircle
          className="mx-auto h-7 w-7 text-[#ef4444]"
          aria-hidden="true"
        />
        <h3 className="mt-2 text-sm font-semibold text-slate-100">
          Simulation {report.status} — {report.config.strategyLabel}
        </h3>
        <p className="mt-1 text-xs text-slate-400">
          {report.failureReason ?? 'No simulated performance report generated.'}
        </p>
        <p className="mt-2 text-[11px] uppercase tracking-wider text-slate-500">
          SIMULATED DEMO DATA
        </p>
      </section>
    )
  }

  return (
    <div className="space-y-6">
      {/* Top 4 KPI Summary Cards */}
      <section className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Simulated Net P&L"
          value={formatCurrency(report.netPnl, true)}
          delta={formatSignedPercent(report.netReturnPct)}
          deltaTone={report.netPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • After costs"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Profit Factor / Sharpe"
          value={`${report.profitFactor.toFixed(2)} / ${report.sharpeRatio.toFixed(2)}`}
          delta={`${report.numberOfTrades} trades`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Not validated"
          icon={<BarChart3 className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Win Rate / Payoff"
          value={`${report.winRatePct.toFixed(1)}%`}
          delta={`${report.payoffRatio.toFixed(2)}x payoff`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Avg win / loss"
          icon={<Percent className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Maximum Drawdown"
          value={`${report.maxDrawdownPct.toFixed(2)}%`}
          delta={report.config.riskProfile}
          deltaTone="loss"
          sublabel="SIMULATED DEMO DATA • Peak-to-trough"
          icon={<TrendingDown className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Complete 13-Metric Performance Breakdown */}
      <ChartCard
        title={`Performance Report — ${report.config.strategyLabel} (${report.config.version})`}
        subtitle={`${report.config.instrument}-PERP • ${report.config.direction} • ${report.config.timeframe} • ${report.config.startDate} to ${report.config.endDate}`}
        badge="SIMULATED DEMO DATA"
      >
        <dl className="grid gap-3 text-xs sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Gross P&L</dt>
            <dd className="tabular-nums mt-1 font-semibold text-[#4ade80]">
              {formatCurrency(report.grossPnl, true)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Total Fees</dt>
            <dd className="tabular-nums mt-1 font-semibold text-[#f87171]">
              -{formatCurrency(report.totalFees)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Funding Costs</dt>
            <dd className="tabular-nums mt-1 font-semibold text-[#f87171]">
              -{formatCurrency(report.fundingCosts)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Slippage Costs</dt>
            <dd className="tabular-nums mt-1 font-semibold text-[#f87171]">
              -{formatCurrency(report.slippageCosts)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Net P&L</dt>
            <dd
              className={`tabular-nums mt-1 font-semibold ${
                report.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
              }`}
            >
              {formatCurrency(report.netPnl, true)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Net Return %</dt>
            <dd
              className={`tabular-nums mt-1 font-semibold ${
                report.netReturnPct >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
              }`}
            >
              {formatSignedPercent(report.netReturnPct)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Profit Factor</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              {report.profitFactor.toFixed(2)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Win Rate</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              {report.winRatePct.toFixed(1)}%
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Maximum Drawdown</dt>
            <dd className="tabular-nums mt-1 font-semibold text-[#f87171]">
              {report.maxDrawdownPct.toFixed(2)}%
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Sharpe Ratio</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              {report.sharpeRatio.toFixed(2)}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Average Win / Loss</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              <span className="text-[#4ade80]">{formatCurrency(report.avgWinUsd, true)}</span>
              {' / '}
              <span className="text-[#f87171]">{formatCurrency(report.avgLossUsd)}</span>
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Number of Trades</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              {report.numberOfTrades}
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-400">Payoff Ratio</dt>
            <dd className="tabular-nums mt-1 font-semibold text-slate-100">
              {report.payoffRatio.toFixed(2)}x
            </dd>
          </div>
        </dl>
      </ChartCard>

      {/* 4 Recharts Graphs: Cumulative Net P&L, Underwater Drawdown, Monthly Net P&L, Risk Profile Comparison */}
      <section className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Cumulative Net P&L"
          subtitle="Simulated net profit curve after fees, slippage & funding"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <NetPnlChart
            data={report.curve.map((pt) => ({ date: pt.date, netPnl: pt.netPnl }))}
            strokeColor={report.netPnl >= 0 ? '#9fe870' : '#ef4444'}
            heightClassName="h-72 sm:h-80"
            tooltipLabel="Cumulative Net P&L (Simulated)"
          />
        </ChartCard>

        <ChartCard
          title="Underwater Drawdown (%)"
          subtitle="Simulated peak-to-trough percentage drawdown"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart
                data={report.curve}
                margin={CHART_MARGIN_DEFAULT}
              >
                <defs>
                  <linearGradient id="btDdGrad" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="5%" stopColor="#ef4444" stopOpacity={0.05} />
                    <stop offset="95%" stopColor="#ef4444" stopOpacity={0.28} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="date"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  minTickGap={24}
                />
                <YAxis
                  width={48}
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  domain={['auto', 0]}
                  tickFormatter={(v: number) => `${v}%`}
                />
                <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} />
                <Tooltip
                  cursor={CHART_CURSOR_LINE}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(value) => [
                    `${Number(value).toFixed(2)}%`,
                    'Drawdown (Simulated)',
                  ]}
                />
                <Area
                  type="monotone"
                  dataKey="drawdownPct"
                  stroke="#ef4444"
                  strokeWidth={2}
                  fill="url(#btDdGrad)"
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Monthly Net P&L"
          subtitle="Monthly simulated net profit and loss attribution"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={report.monthlyPerformance}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="month"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={58}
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
                  formatter={(value) => [
                    formatCurrency(Number(value), true),
                    'Monthly Net P&L (Simulated)',
                  ]}
                />
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {report.monthlyPerformance.map((entry) => (
                    <Cell
                      key={entry.month}
                      fill={entry.netPnl >= 0 ? '#22c55e' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Risk Profile Comparison"
          subtitle="Conservative vs Balanced vs Aggressive simulated Net P&L"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-80">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={report.riskProfileComparison}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="profile"
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={58}
                  stroke={CHART_AXIS_COLOR}
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={formatUsdAxisTick}
                />
                <Tooltip
                  cursor={CHART_CURSOR_BAR}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(value, name) => [
                    name === 'netPnl'
                      ? formatCurrency(Number(value), true)
                      : `${Number(value).toFixed(2)}%`,
                    name === 'netPnl' ? 'Net P&L (Simulated)' : 'Return %',
                  ]}
                />
                <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8', paddingTop: '6px' }} />
                <Bar
                  dataKey="netPnl"
                  name="Net P&L ($)"
                  fill="#9fe870"
                  radius={[4, 4, 0, 0]}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </section>
    </div>
  )
}
