import { useMemo } from 'react'
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import {
  getOrderAvgSlippageBps,
  getOrderFillFeesUsd,
} from '../../services/mockOrdersData'
import type { ManagedOrder } from '../../types/orders'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface ExecutionQualityAnalyticsProps {
  orders: ManagedOrder[]
}

export function ExecutionQualityAnalytics({
  orders,
}: ExecutionQualityAnalyticsProps) {
  const stats = useMemo(() => {
    const total = Math.max(1, orders.length)
    const filled = orders.filter((o) => o.status === 'FILLED')
    const partial = orders.filter((o) => o.status === 'PARTIALLY_FILLED')
    const rejected = orders.filter((o) => o.status === 'REJECTED')

    const fillRatePct = Number(
      (((filled.length + partial.length) / total) * 100).toFixed(1),
    )
    const partialFillRatePct = Number(
      ((partial.length / total) * 100).toFixed(1),
    )
    const rejectionRatePct = Number(
      ((rejected.length / total) * 100).toFixed(1),
    )
    const avgLatencyMs = Math.round(
      orders.reduce((s, o) => s + o.latencyMs, 0) / total,
    )

    const filledWithPrice = orders.filter(
      (o) => o.fills.length > 0 && o.simulatedAvgFillPrice !== null,
    )
    const slippageValues = filledWithPrice
      .map((o) => ({
        order: o,
        slippageBps: getOrderAvgSlippageBps(o) ?? o.slippageBps,
      }))
    const avgSlippageBps =
      slippageValues.length > 0
        ? Number(
            (
              slippageValues.reduce((s, item) => s + item.slippageBps, 0) /
              slippageValues.length
            ).toFixed(2),
          )
        : 0

    const feesByInstrument = (['BTC', 'ETH', 'PAXG'] as const).map((inst) => ({
      instrument: inst,
      feesUsd: Number(
        orders
          .filter((o) => o.instrument === inst)
          .reduce((s, o) => s + getOrderFillFeesUsd(o), 0)
          .toFixed(2),
      ),
    }))

    const slippageSeries = slippageValues.map(({ order, slippageBps }) => ({
      orderId: order.id,
      slippageBps: Number(slippageBps.toFixed(2)),
    }))

    const latencySeries = orders.map((o) => ({
      orderId: o.id,
      latencyMs: o.latencyMs,
    }))

    return {
      fillRatePct,
      partialFillRatePct,
      rejectionRatePct,
      avgLatencyMs,
      avgSlippageBps,
      feesByInstrument,
      slippageSeries,
      latencySeries,
      filledWithPrice,
    }
  }, [orders])

  return (
    <section className="space-y-6">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Execution Quality Analytics
          </h2>
          <p className="text-xs text-slate-400">
            Simulated fill efficiency, fees, slippage, and latency telemetry (SIMULATED DEMO DATA).
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#13171e] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          No Candlestick / OHLC Charts
        </span>
      </div>

      {/* Rate & Latency Summary Strip */}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5 text-xs">
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">Fill Rate (Incl. Partial)</span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-[#4ade80]">
            {stats.fillRatePct}%
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">Partial-Fill Rate</span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-amber-300">
            {stats.partialFillRatePct}%
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">Rejection Rate</span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-[#f87171]">
            {stats.rejectionRatePct}%
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">Avg Simulated Slippage</span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-slate-100">
            {stats.avgSlippageBps.toFixed(2)} bps
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">Avg Execution Latency</span>
          <p className="tabular-nums mt-1 font-mono text-xl font-semibold text-slate-100">
            {stats.avgLatencyMs} ms
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
      </div>

      {/* Charts Row */}
      <div className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Fees by Instrument ($)"
          subtitle="Simulated execution fees across BTC, ETH, and PAXG"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={stats.feesByInstrument}
                margin={{ top: 10, right: 12, left: 2, bottom: 2 }}
              >
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="instrument"
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={46}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={(v: number) => `$${v}`}
                />
                <Tooltip
                  cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
                  contentStyle={{
                    backgroundColor: '#0f1217',
                    borderColor: '#323c4c',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [formatCurrency(Number(val)), 'Fees (Demo)']}
                />
                <Bar dataKey="feesUsd" fill="#60a5fa" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Simulated Slippage by Order (bps)"
          subtitle="Basis-point deviation on filled simulated orders"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={stats.slippageSeries}
                margin={{ top: 10, right: 12, left: 2, bottom: 2 }}
              >
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="orderId"
                  stroke="#64748b"
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={52}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={(v: number) => `${v} bps`}
                />
                <Tooltip
                  cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
                  contentStyle={{
                    backgroundColor: '#0f1217',
                    borderColor: '#323c4c',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [`${Number(val).toFixed(1)} bps`, 'Slippage (Demo)']}
                />
                <Bar dataKey="slippageBps" fill="#eab308" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>

        <ChartCard
          title="Execution Latency by Order (ms)"
          subtitle="Simulated dispatch-to-acknowledge latency"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-4"
        >
          <div className="h-64 w-full sm:h-72">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart
                data={stats.latencySeries}
                margin={{ top: 10, right: 12, left: 2, bottom: 2 }}
              >
                <CartesianGrid stroke="#202733" strokeDasharray="3 3" vertical={false} />
                <XAxis
                  dataKey="orderId"
                  stroke="#64748b"
                  fontSize={10}
                  tickLine={false}
                  axisLine={false}
                />
                <YAxis
                  width={50}
                  stroke="#64748b"
                  fontSize={11}
                  tickLine={false}
                  axisLine={false}
                  tickFormatter={(v: number) => `${v}ms`}
                />
                <Tooltip
                  cursor={{ fill: 'rgba(148, 163, 184, 0.06)' }}
                  contentStyle={{
                    backgroundColor: '#0f1217',
                    borderColor: '#323c4c',
                    borderRadius: '8px',
                    fontSize: '12px',
                    color: '#f1f5f9',
                  }}
                  formatter={(val) => [`${val} ms`, 'Sim Latency']}
                />
                <Bar dataKey="latencyMs" fill="#9fe870" radius={[4, 4, 0, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </ChartCard>
      </div>

      {/* Requested vs Simulated Fill Price Comparison */}
      <ChartCard
        title="Requested vs Simulated Fill Price Comparison"
        subtitle="Tabular benchmark comparing requested trigger prices against simulated fill averages"
        badge="SIMULATED DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[680px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Order ID</th>
                <th className="px-3 pb-2.5">Instrument / Type</th>
                <th className="px-3 pb-2.5 text-right">Requested Price</th>
                <th className="px-3 pb-2.5 text-right">Simulated Avg Fill</th>
                <th className="px-3 pb-2.5 text-right">Price Delta</th>
                <th className="pl-3 pb-2.5 text-right">Slippage (bps)</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {stats.filledWithPrice.map((ord) => {
                const fill = ord.simulatedAvgFillPrice ?? ord.requestedPrice
                const delta = fill - ord.requestedPrice
                return (
                  <tr key={ord.id} className="hover:bg-[#181d26]/60">
                    <td className="py-2.5 pr-3 font-mono font-semibold text-slate-200">
                      {ord.id}
                    </td>
                    <td className="px-3 text-slate-300">
                      <span className="font-mono text-slate-100">{ord.pair}</span> •{' '}
                      {ord.orderType} ({ord.direction})
                    </td>
                    <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                      {formatCurrency(ord.requestedPrice)}
                    </td>
                    <td className="tabular-nums px-3 text-right font-mono text-slate-100">
                      {formatCurrency(fill)}
                    </td>
                    <td className="tabular-nums px-3 text-right font-mono text-amber-300">
                      {formatCurrency(delta, true)}
                    </td>
                    <td className="tabular-nums py-2.5 pl-3 text-right font-mono text-slate-200">
                      {ord.slippageBps.toFixed(1)} bps
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </ChartCard>
    </section>
  )
}
