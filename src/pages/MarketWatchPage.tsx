import { Info } from 'lucide-react'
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
import { ChartCard } from '../components/ChartCard'
import { NetPnlChart } from '../components/NetPnlChart'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { DEMO_MARKET_ASSETS } from '../services/mockChartsData'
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

export function MarketWatchPage() {
  const [selectedAsset, setSelectedAsset] = useState<'BTC' | 'ETH' | 'PAXG'>('BTC')

  const activeAsset =
    DEMO_MARKET_ASSETS.find((item) => item.asset === selectedAsset) ??
    DEMO_MARKET_ASSETS[0]

  const comparisonData = useMemo(() => {
    const dates = DEMO_MARKET_ASSETS[0].pnlSeries.map((pt) => pt.date)
    return dates.map((date, idx) => ({
      date,
      BTC: DEMO_MARKET_ASSETS[0].pnlSeries[idx]?.netPnl ?? 0,
      ETH: DEMO_MARKET_ASSETS[1].pnlSeries[idx]?.netPnl ?? 0,
      PAXG: DEMO_MARKET_ASSETS[2].pnlSeries[idx]?.netPnl ?? 0,
    }))
  }, [])

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Market Watch"
        description="BTC, ETH, and PAXG market telemetry alongside simulated net P&L performance."
        badge="DEMO DATA"
        actions={
          <StatusIndicator
            label="Market Feed"
            value="Offline (Demo)"
            tone="neutral"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2 text-xs text-slate-400">
        <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          Simulated DEMO DATA only. Market Watch displays asset telemetry and cumulative net P&L performance curves (no candlestick or live exchange feeds).
        </span>
      </div>

      {/* BTC / ETH / PAXG Market Info Cards */}
      <section aria-label="Asset market summary" className="grid gap-4 md:grid-cols-3">
        {DEMO_MARKET_ASSETS.map((item) => {
          const isSelected = item.asset === selectedAsset
          return (
            <button
              key={item.asset}
              type="button"
              onClick={() => setSelectedAsset(item.asset)}
              className={`rounded-xl border p-4 text-left transition-colors ${
                isSelected
                  ? 'border-[#9fe870]/45 bg-[#181d26]'
                  : 'border-[#252c38] bg-[#13171e] hover:border-[#323c4c]'
              }`}
            >
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <span
                    className="h-2.5 w-2.5 rounded-sm"
                    style={{ backgroundColor: item.color }}
                    aria-hidden="true"
                  />
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {item.pair}
                  </span>
                </div>
                <span
                  className={`tabular-nums rounded border px-1.5 py-0.5 text-[11px] font-medium ${
                    item.change24hPct >= 0
                      ? 'border-[#22c55e]/25 bg-[#22c55e]/10 text-[#4ade80]'
                      : 'border-[#ef4444]/25 bg-[#ef4444]/10 text-[#f87171]'
                  }`}
                >
                  {formatSignedPercent(item.change24hPct)}
                </span>
              </div>

              <div className="mt-3 flex items-baseline justify-between">
                <div>
                  <span className="text-[11px] text-slate-500">Demo Mark</span>
                  <p className="tabular-nums font-mono text-lg font-semibold text-slate-100">
                    {formatCurrency(item.markPrice)}
                  </p>
                </div>
                <div className="text-right">
                  <span className="text-[11px] text-slate-500">Strategy Net P&L</span>
                  <p className="tabular-nums text-base font-semibold text-[#4ade80]">
                    {formatCurrency(item.demoNetPnl, true)}
                  </p>
                </div>
              </div>

              <div className="mt-3 grid grid-cols-3 gap-2 border-t border-[#252c38] pt-2.5 text-[11px]">
                <div>
                  <span className="text-slate-500">Funding</span>
                  <p className="font-mono text-slate-300">{item.fundingRatePct}</p>
                </div>
                <div>
                  <span className="text-slate-500">Spread</span>
                  <p className="font-mono text-slate-300">{item.spreadBps} bps</p>
                </div>
                <div>
                  <span className="text-slate-500">Realized Vol</span>
                  <p className="font-mono text-slate-300">{item.realizedVolPct}%</p>
                </div>
              </div>
            </button>
          )
        })}
      </section>

      {/* Net P&L Performance Graphs (Recharts only) */}
      <section className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title={`${activeAsset.pair} Net P&L Performance`}
          subtitle={`${activeAsset.name} • Simulated cumulative strategy net P&L`}
          badge="DEMO DATA"
          className="xl:col-span-6"
        >
          <NetPnlChart
            data={activeAsset.pnlSeries}
            strokeColor={activeAsset.color}
            heightClassName="h-72 sm:h-[340px]"
            tooltipLabel={`${activeAsset.asset} Net P&L (Demo)`}
          />
        </ChartCard>

        <ChartCard
          title="Cross-Asset Net P&L Comparison"
          subtitle="BTC vs ETH vs PAXG simulated net P&L curves"
          badge="DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="h-72 w-full sm:h-[340px]">
            <ResponsiveContainer width="100%" height="100%">
              <LineChart
                data={comparisonData}
                margin={CHART_MARGIN_DEFAULT}
              >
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
                  formatter={(value, name) => [
                    formatCurrency(Number(value), true),
                    `${name} Net P&L (Demo)`,
                  ]}
                />
                <Legend wrapperStyle={{ fontSize: '11px', color: '#94a3b8', paddingTop: '6px' }} />
                <Line
                  type="monotone"
                  dataKey="BTC"
                  stroke="#9fe870"
                  strokeWidth={2}
                  dot={false}
                />
                <Line
                  type="monotone"
                  dataKey="ETH"
                  stroke="#60a5fa"
                  strokeWidth={2}
                  dot={false}
                />
                <Line
                  type="monotone"
                  dataKey="PAXG"
                  stroke="#eab308"
                  strokeWidth={2}
                  dot={false}
                />
              </LineChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </section>

      {/* Market Telemetry Table */}
      <ChartCard
        title="Tracked Instruments Overview"
        subtitle="Simulated market snapshot and net P&L attribution"
        badge="DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[700px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Instrument</th>
                <th className="px-3 pb-2.5 text-right">Demo Mark</th>
                <th className="px-3 pb-2.5 text-right">24h Change</th>
                <th className="px-3 pb-2.5 text-right">24h Volume</th>
                <th className="px-3 pb-2.5 text-right">Funding Rate</th>
                <th className="px-3 pb-2.5 text-right">Realized Vol</th>
                <th className="pl-3 pb-2.5 text-right">Simulated Net P&L</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {DEMO_MARKET_ASSETS.map((item) => (
                <tr key={item.asset} className="hover:bg-[#181d26]/60">
                  <td className="py-3 pr-3">
                    <div className="font-mono font-semibold text-slate-100">
                      {item.pair}
                    </div>
                    <div className="text-[11px] text-slate-500">{item.name}</div>
                  </td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                    {formatCurrency(item.markPrice)}
                  </td>
                  <td
                    className={`tabular-nums px-3 text-right font-medium ${
                      item.change24hPct >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatSignedPercent(item.change24hPct)}
                  </td>
                  <td className="tabular-nums px-3 text-right text-slate-300">
                    {item.volume24hUsd}
                  </td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                    {item.fundingRatePct}
                  </td>
                  <td className="tabular-nums px-3 text-right text-slate-300">
                    {item.realizedVolPct}%
                  </td>
                  <td className="tabular-nums py-3 pl-3 text-right font-semibold text-[#4ade80]">
                    {formatCurrency(item.demoNetPnl, true)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </ChartCard>
    </div>
  )
}
