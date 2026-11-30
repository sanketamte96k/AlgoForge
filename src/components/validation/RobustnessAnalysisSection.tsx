import {
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  Legend,
  Line,
  LineChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type { ValidationReport } from '../../types/validation'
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
import { ValidationStatusBadge } from './ValidationStatusBadge'

interface RobustnessAnalysisSectionProps {
  report: ValidationReport
}

export function RobustnessAnalysisSection({
  report,
}: RobustnessAnalysisSectionProps) {
  const {
    isVsOos,
    walkForwardWindows,
    marketRegimes,
    parameterSensitivity,
    costSensitivity,
    longVsShort,
  } = report.robustness

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Robustness Analysis (Net P&L Only)
          </h2>
          <p className="text-xs text-slate-400">
            Simulated out-of-sample, walk-forward, regime, sensitivity, and directional Net P&L evaluations (SIMULATED DEMO DATA).
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#13171e] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          Recharts Net P&L Only
        </span>
      </div>

      {/* Row 1: In-Sample vs Out-of-Sample & Walk-Forward Windows */}
      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="In-Sample vs Out-of-Sample Net P&L"
          subtitle="Simulated cumulative net P&L comparison"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="mb-3 grid grid-cols-2 gap-2.5 text-xs sm:grid-cols-4">
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <span className="text-[11px] text-slate-500">IS Net P&L</span>
              <p className="tabular-nums mt-0.5 font-semibold text-[#9fe870]">
                {formatCurrency(isVsOos.inSampleNetPnl, true)}
              </p>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <span className="text-[11px] text-slate-500">OOS Net P&L</span>
              <p className="tabular-nums mt-0.5 font-semibold text-sky-400">
                {formatCurrency(isVsOos.outOfSampleNetPnl, true)}
              </p>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <span className="text-[11px] text-slate-500">IS / OOS PF</span>
              <p className="tabular-nums mt-0.5 font-semibold text-slate-100">
                {isVsOos.inSamplePf.toFixed(2)} / {isVsOos.outOfSamplePf.toFixed(2)}
              </p>
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
              <span className="text-[11px] text-slate-500">IS / OOS Sharpe</span>
              <p className="tabular-nums mt-0.5 font-semibold text-slate-100">
                {isVsOos.inSampleSharpe.toFixed(2)} / {isVsOos.outOfSampleSharpe.toFixed(2)}
              </p>
            </div>
          </div>

          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart
                data={isVsOos.curve}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="period"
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
                <Line
                  type="monotone"
                  dataKey="inSampleNetPnl"
                  name="In-Sample Net P&L"
                  stroke="#9fe870"
                  strokeWidth={2}
                  dot={false}
                />
                <Line
                  type="monotone"
                  dataKey="outOfSampleNetPnl"
                  name="Out-of-Sample Net P&L"
                  stroke="#60a5fa"
                  strokeWidth={2}
                  dot={false}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Walk-Forward Validation Windows"
          subtitle="Rolling OOS Net P&L & stability per window"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-56 w-full sm:h-60">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={walkForwardWindows}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="window"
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
                  formatter={(value) => [
                    formatCurrency(Number(value), true),
                    'OOS Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="outOfSampleNetPnl" radius={[4, 4, 0, 0]}>
                  {walkForwardWindows.map((w) => (
                    <Cell
                      key={w.id}
                      fill={w.outOfSampleNetPnl >= 0 ? '#9fe870' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>

          <div className="mt-3 overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2 pr-2">Window</th>
                  <th className="px-2 pb-2 text-right">OOS PF</th>
                  <th className="px-2 pb-2 text-right">OOS Net P&L</th>
                  <th className="pl-2 pb-2 text-right">Result</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {walkForwardWindows.map((w) => (
                  <tr key={w.id}>
                    <td className="py-2 pr-2 text-slate-200">{w.window}</td>
                    <td className="tabular-nums px-2 text-right text-slate-300">
                      {w.oosProfitFactor.toFixed(2)}
                    </td>
                    <td
                      className={`tabular-nums px-2 text-right font-semibold ${
                        w.outOfSampleNetPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(w.outOfSampleNetPnl, true)}
                    </td>
                    <td className="py-2 pl-2 text-right">
                      <ValidationStatusBadge status={w.status} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>
      </div>

      {/* Row 2: Market Regime (Bull / Bear / Sideways) & Long vs Short Performance */}
      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Market Regime Performance (Bull / Bear / Sideways)"
          subtitle="Simulated net P&L stability across market regimes"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-7"
        >
          <div className="grid gap-4 md:grid-cols-12">
            <div className="h-64 md:col-span-5">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={marketRegimes}
                  margin={CHART_MARGIN_DEFAULT}
                >
                  <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                  <XAxis
                    dataKey="regime"
                    stroke={CHART_AXIS_COLOR}
                    fontSize={11}
                    tickLine={false}
                    axisLine={false}
                  />
                  <YAxis
                    width={54}
                    stroke={CHART_AXIS_COLOR}
                    fontSize={11}
                    tickLine={false}
                    axisLine={false}
                    tickFormatter={formatUsdAxisTick}
                  />
                  <ReferenceLine y={0} stroke="#323c4c" />
                  <Tooltip
                    contentStyle={{
                      backgroundColor: '#13171e',
                      borderColor: '#252c38',
                      borderRadius: '8px',
                      fontSize: '12px',
                      color: '#f1f5f9',
                    }}
                    formatter={(val) => [
                      formatCurrency(Number(val), true),
                      'Regime Net P&L (Demo)',
                    ]}
                  />
                  <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                    {marketRegimes.map((r) => (
                      <Cell
                        key={r.regime}
                        fill={r.netPnl >= 0 ? '#22c55e' : '#ef4444'}
                      />
                    ))}
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>

            <div className="overflow-x-auto md:col-span-7">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                    <th className="pb-2 pr-2">Regime</th>
                    <th className="px-2 pb-2 text-right">Trades</th>
                    <th className="px-2 pb-2 text-right">Win Rate</th>
                    <th className="px-2 pb-2 text-right">PF</th>
                    <th className="pl-2 pb-2 text-right">Net P&L</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {marketRegimes.map((r) => (
                    <tr key={r.regime}>
                      <td className="py-2.5 pr-2 font-semibold text-slate-100">
                        {r.regime}
                      </td>
                      <td className="tabular-nums px-2 text-right text-slate-300">
                        {r.trades}
                      </td>
                      <td className="tabular-nums px-2 text-right text-slate-300">
                        {r.winRatePct.toFixed(1)}%
                      </td>
                      <td className="tabular-nums px-2 text-right text-slate-200">
                        {r.profitFactor.toFixed(2)}
                      </td>
                      <td
                        className={`tabular-nums py-2.5 pl-2 text-right font-semibold ${
                          r.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(r.netPnl, true)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>
        </ChartCard>

        <ChartCard
          title="Long vs Short Net P&L Performance"
          subtitle="Directional robustness breakdown"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-5"
        >
          <div className="h-52 w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={longVsShort}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="side"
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
                <ReferenceLine y={0} stroke="#323c4c" />
                <Tooltip
                  contentStyle={{
                    backgroundColor: '#13171e',
                    borderColor: '#252c38',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [
                    formatCurrency(Number(val), true),
                    'Directional Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {longVsShort.map((row) => (
                    <Cell
                      key={row.side}
                      fill={row.netPnl >= 0 ? '#9fe870' : '#ef4444'}
                    />
                  ))}
                </Bar>
              </BarChart>
            </ResponsiveContainer>
          </div>

          <div className="mt-3 grid grid-cols-2 gap-2.5 text-xs">
            {longVsShort.map((row) => (
              <div
                key={row.side}
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5"
              >
                <div className="flex items-center justify-between">
                  <span className="font-semibold text-slate-200">{row.side}</span>
                  <span className="text-[11px] text-slate-400">
                    {row.trades} trades
                  </span>
                </div>
                <p
                  className={`tabular-nums mt-1 font-semibold ${
                    row.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                  }`}
                >
                  {formatCurrency(row.netPnl, true)}
                </p>
                <p className="mt-0.5 text-[11px] text-slate-400">
                  Win {row.winRatePct.toFixed(1)}% • PF {row.profitFactor.toFixed(2)}
                </p>
              </div>
            ))}
          </div>
        </ChartCard>
      </div>

      {/* Row 3: Parameter Sensitivity & Cost Sensitivity */}
      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Parameter Sensitivity (Net P&L)"
          subtitle="Simulated net P&L across +/-20% parameter perturbation"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart
                data={parameterSensitivity}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="label"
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
                <ReferenceLine y={0} stroke={CHART_ZERO_LINE_COLOR} strokeDasharray="2 2" />
                <Tooltip
                  cursor={CHART_CURSOR_LINE}
                  contentStyle={CHART_TOOLTIP_STYLE}
                  formatter={(val) => [
                    formatCurrency(Number(val), true),
                    'Simulated Net P&L',
                  ]}
                />
                <Line
                  type="monotone"
                  dataKey="netPnl"
                  stroke="#9fe870"
                  strokeWidth={2}
                  dot={{ r: 3.5, fill: '#9fe870' }}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Cost Sensitivity (Net P&L)"
          subtitle="Simulated net P&L under 0.5x to 2.0x fee & slippage stress"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={costSensitivity}
                margin={CHART_MARGIN_DEFAULT}
              >
                <CartesianGrid stroke={CHART_GRID_COLOR} strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="label"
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
                  formatter={(val) => [
                    formatCurrency(Number(val), true),
                    'Stressed Net P&L (Demo)',
                  ]}
                />
                <Bar dataKey="netPnl" radius={[4, 4, 0, 0]}>
                  {costSensitivity.map((pt) => (
                    <Cell
                      key={pt.label}
                      fill={pt.netPnl >= 0 ? '#60a5fa' : '#ef4444'}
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
