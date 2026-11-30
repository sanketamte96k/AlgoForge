import { Cell, Pie, PieChart, ResponsiveContainer, Tooltip } from 'recharts'
import { DEMO_STRATEGY_EXPOSURES } from '../../services/mockRiskCenterData'
import type { RiskPolicyConfig } from '../../types/riskCenter'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface PortfolioExposureMonitorProps {
  policy: RiskPolicyConfig
  portfolioEquityUsd: number
}

export function PortfolioExposureMonitor({
  policy,
  portfolioEquityUsd,
}: PortfolioExposureMonitorProps) {
  const btcExposureUsd = 54888.0
  const ethExposureUsd = 20293.0
  const paxgExposureUsd = 10728.0
  const longExposureUsd = 65616.0
  const shortExposureUsd = 20293.0
  const netExposureUsd = longExposureUsd - shortExposureUsd
  const grossExposureUsd = longExposureUsd + shortExposureUsd

  const btcPct = Number(((btcExposureUsd / portfolioEquityUsd) * 100).toFixed(1))
  const ethPct = Number(((ethExposureUsd / portfolioEquityUsd) * 100).toFixed(1))
  const paxgPct = Number(((paxgExposureUsd / portfolioEquityUsd) * 100).toFixed(1))
  const combinedBtcEthPct = Number((btcPct + ethPct).toFixed(1))

  const allocData = [
    {
      asset: 'BTC',
      usd: btcExposureUsd,
      pct: Math.round((btcExposureUsd / grossExposureUsd) * 100),
      color: '#9fe870',
    },
    {
      asset: 'ETH',
      usd: ethExposureUsd,
      pct: Math.round((ethExposureUsd / grossExposureUsd) * 100),
      color: '#60a5fa',
    },
    {
      asset: 'PAXG',
      usd: paxgExposureUsd,
      pct: Math.max(
        0,
        100 -
          Math.round((btcExposureUsd / grossExposureUsd) * 100) -
          Math.round((ethExposureUsd / grossExposureUsd) * 100),
      ),
      color: '#eab308',
    },
  ]

  return (
    <div className="space-y-6">
      <div className="grid gap-4 xl:grid-cols-12">
        {/* Exposure Breakdown + Asset Allocation Donut */}
        <ChartCard
          title="Portfolio Exposure & Asset Allocation"
          subtitle="BTC, ETH, PAXG, Long/Short, Net, and Gross simulated exposures"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-7"
        >
          <div className="grid gap-4 md:grid-cols-12">
            <dl className="grid grid-cols-2 gap-2.5 text-xs md:col-span-7">
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">BTC Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-[#9fe870]">
                  {formatCurrency(btcExposureUsd)} ({btcPct}%)
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">ETH Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-sky-400">
                  {formatCurrency(ethExposureUsd)} ({ethPct}%)
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">PAXG Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-amber-400">
                  {formatCurrency(paxgExposureUsd)} ({paxgPct}%)
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Gross Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                  {formatCurrency(grossExposureUsd)}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Long Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-[#4ade80]">
                  {formatCurrency(longExposureUsd)}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="text-[11px] text-slate-500">Short Exposure</dt>
                <dd className="tabular-nums mt-0.5 font-semibold text-[#f87171]">
                  {formatCurrency(shortExposureUsd)}
                </dd>
              </div>
              <div className="col-span-2 flex items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <dt className="font-medium text-slate-300">Net Exposure (Long - Short)</dt>
                <dd className="tabular-nums font-semibold text-slate-100">
                  {formatCurrency(netExposureUsd, true)}
                </dd>
              </div>
            </dl>

            <div className="flex flex-col justify-between md:col-span-5">
              <div className="h-52 w-full">
                <ResponsiveContainer width="100%" height="100%">
                  <PieChart>
                    <Pie
                      data={allocData}
                      dataKey="pct"
                      nameKey="asset"
                      cx="50%"
                      cy="50%"
                      innerRadius={48}
                      outerRadius={74}
                      paddingAngle={3}
                      stroke="#13171e"
                      strokeWidth={2}
                    >
                      {allocData.map((slice) => (
                        <Cell key={slice.asset} fill={slice.color} />
                      ))}
                    </Pie>
                    <Tooltip
                      contentStyle={{
                        backgroundColor: '#13171e',
                        borderColor: '#252c38',
                        borderRadius: '8px',
                        fontSize: '12px',
                        color: '#f1f5f9',
                      }}
                      formatter={(val, name) => [`${val}%`, `${name} (Demo)`]}
                    />
                  </PieChart>
                </ResponsiveContainer>
              </div>

              <ul className="space-y-1 border-t border-[#252c38] pt-2 text-xs">
                {allocData.map((slice) => (
                  <li key={slice.asset} className="flex justify-between">
                    <span className="flex items-center gap-1.5 font-mono text-slate-200">
                      <span
                        className="h-2.5 w-2.5 rounded-sm"
                        style={{ backgroundColor: slice.color }}
                      />
                      {slice.asset}
                    </span>
                    <span className="tabular-nums text-slate-300">
                      {slice.pct}% of gross
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          </div>
        </ChartCard>

        {/* Instrument Concentration vs Policy Caps */}
        <ChartCard
          title="Instrument Concentration vs Caps"
          subtitle="Evaluated against proposed single-instrument & BTC+ETH limits"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-5"
        >
          <div className="space-y-3.5 text-xs">
            {[
              {
                label: 'BTC Allocation vs Single Cap',
                valuePct: btcPct,
                limitPct: policy.maxSingleInstrumentPct,
              },
              {
                label: 'ETH Allocation vs Single Cap',
                valuePct: ethPct,
                limitPct: policy.maxSingleInstrumentPct,
              },
              {
                label: 'PAXG Allocation vs Single Cap',
                valuePct: paxgPct,
                limitPct: policy.maxSingleInstrumentPct,
              },
              {
                label: 'Combined BTC + ETH Allocation',
                valuePct: combinedBtcEthPct,
                limitPct: policy.combinedBtcEthPct,
              },
            ].map((bar) => {
              const over = bar.valuePct > bar.limitPct
              const ratio = Math.min(100, (bar.valuePct / Math.max(1, bar.limitPct)) * 100)
              return (
                <div
                  key={bar.label}
                  className="rounded-lg border border-[#252c38] bg-[#181d26] p-3"
                >
                  <div className="flex items-center justify-between">
                    <span className="text-slate-300">{bar.label}</span>
                    <span
                      className={`tabular-nums font-mono font-semibold ${
                        over ? 'text-[#f87171]' : 'text-slate-100'
                      }`}
                    >
                      {bar.valuePct}% / {bar.limitPct}%
                    </span>
                  </div>
                  <div className="mt-2 h-2 w-full overflow-hidden rounded-full bg-[#0b0d10]">
                    <div
                      className={`h-full rounded-full ${
                        over ? 'bg-[#ef4444]' : 'bg-[#9fe870]'
                      }`}
                      style={{ width: `${ratio}%` }}
                    />
                  </div>
                </div>
              )
            })}
          </div>
        </ChartCard>
      </div>

      {/* Strategy-wise Exposure */}
      <ChartCard
        title="Strategy-Wise Exposure"
        subtitle="Simulated notional and net exposure attribution across strategies"
        badge="SIMULATED DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[680px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Strategy</th>
                <th className="px-3 pb-2.5">Pair</th>
                <th className="px-3 pb-2.5">Mode</th>
                <th className="px-3 pb-2.5 text-right">Gross Exposure</th>
                <th className="px-3 pb-2.5 text-right">Net Exposure</th>
                <th className="px-3 pb-2.5 text-right">Leverage</th>
                <th className="pl-3 pb-2.5 text-right">% of Equity</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {DEMO_STRATEGY_EXPOSURES.map((row) => (
                <tr key={row.strategyName} className="hover:bg-[#181d26]/60">
                  <td className="py-2.5 pr-3 font-medium text-slate-100">
                    {row.strategyName}
                  </td>
                  <td className="px-3 font-mono text-slate-200">{row.pair}</td>
                  <td className="px-3 text-slate-300">{row.mode}</td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                    {formatCurrency(row.grossExposureUsd)}
                  </td>
                  <td
                    className={`tabular-nums px-3 text-right font-mono font-semibold ${
                      row.netExposureUsd >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatCurrency(row.netExposureUsd, true)}
                  </td>
                  <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                    {row.leverage.toFixed(1)}x
                  </td>
                  <td className="tabular-nums py-2.5 pl-3 text-right font-semibold text-slate-200">
                    {row.pctOfEquity.toFixed(1)}%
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
