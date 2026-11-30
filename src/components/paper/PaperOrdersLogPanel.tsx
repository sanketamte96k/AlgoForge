import { useMemo, useState } from 'react'
import type { PaperOrderRecord } from '../../types/paperTrading'
import { formatCurrency } from '../../utils/formatters'

interface PaperOrdersLogPanelProps {
  orders: PaperOrderRecord[]
}

type OrderFilterTab =
  | 'all'
  | 'entry'
  | 'exit'
  | 'filled'
  | 'rejected'
  | 'cancelled'

export function PaperOrdersLogPanel({ orders }: PaperOrdersLogPanelProps) {
  const [filterTab, setFilterTab] = useState<OrderFilterTab>('all')

  const filteredOrders = useMemo(() => {
    switch (filterTab) {
      case 'entry':
        return orders.filter((o) => o.orderKind === 'Entry')
      case 'exit':
        return orders.filter((o) => o.orderKind === 'Exit')
      case 'filled':
        return orders.filter((o) => o.status === 'Filled')
      case 'rejected':
        return orders.filter((o) => o.status === 'Rejected')
      case 'cancelled':
        return orders.filter((o) => o.status === 'Cancelled')
      default:
        return orders
    }
  }, [orders, filterTab])

  const tabs: { id: OrderFilterTab; label: string; count: number }[] = [
    { id: 'all', label: 'All Orders', count: orders.length },
    {
      id: 'entry',
      label: 'Entry Orders',
      count: orders.filter((o) => o.orderKind === 'Entry').length,
    },
    {
      id: 'exit',
      label: 'Exit Orders',
      count: orders.filter((o) => o.orderKind === 'Exit').length,
    },
    {
      id: 'filled',
      label: 'Filled',
      count: orders.filter((o) => o.status === 'Filled').length,
    },
    {
      id: 'rejected',
      label: 'Rejected',
      count: orders.filter((o) => o.status === 'Rejected').length,
    },
    {
      id: 'cancelled',
      label: 'Cancelled',
      count: orders.filter((o) => o.status === 'Cancelled').length,
    },
  ]

  return (
    <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
      <div className="flex flex-col gap-3 border-b border-[#252c38] p-4 lg:flex-row lg:items-center lg:justify-between">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              Paper Orders & Execution Log
            </h2>
            <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              SIMULATED DEMO DATA
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Simulated order lifecycle transitions — fills are virtual and never sent to any exchange.
          </p>
        </div>

        <div className="flex flex-wrap gap-1.5 text-xs">
          {tabs.map((tab) => (
            <button
              key={tab.id}
              type="button"
              onClick={() => setFilterTab(tab.id)}
              className={`rounded-lg border px-2.5 py-1.5 font-medium transition-colors ${
                filterTab === tab.id
                  ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                  : 'border-[#252c38] bg-[#0b0d10] text-slate-400 hover:text-slate-200'
              }`}
            >
              {tab.label} ({tab.count})
            </button>
          ))}
        </div>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[960px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-3">Order / Strategy</th>
              <th className="px-3 py-3">Pair / Type</th>
              <th className="px-3 py-3">State Transition</th>
              <th className="px-3 py-3">Status</th>
              <th className="px-3 py-3">Execution Time</th>
              <th className="px-3 py-3 text-right">Sim Fill Price</th>
              <th className="px-3 py-3 text-right">Fees</th>
              <th className="px-3 py-3 text-right">Slippage</th>
              <th className="py-3 pl-3 pr-4">Note</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {filteredOrders.length === 0 ? (
              <tr>
                <td colSpan={9} className="py-8 text-center text-slate-400">
                  No simulated orders in this category.
                </td>
              </tr>
            ) : (
              filteredOrders.map((ord) => (
                <tr key={ord.id} className="hover:bg-[#181d26]/60">
                  <td className="py-3 pl-4 pr-3">
                    <div className="font-mono text-[11px] text-slate-400">
                      {ord.id}
                    </div>
                    <div className="font-semibold text-slate-100">
                      {ord.strategyName}
                    </div>
                  </td>
                  <td className="px-3 py-3">
                    <div className="font-mono text-slate-200">{ord.pair}</div>
                    <div className="text-[11px] text-slate-400">
                      {ord.orderKind} • {ord.side} ({ord.quantityLabel})
                    </div>
                  </td>
                  <td className="px-3 py-3 font-mono text-[11px] text-slate-300">
                    {ord.stateTransition}
                  </td>
                  <td className="px-3 py-3">
                    <span
                      className={`inline-flex rounded border px-2 py-0.5 text-[11px] font-medium ${
                        ord.status === 'Filled'
                          ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                          : ord.status === 'Rejected'
                            ? 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                            : 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                      }`}
                    >
                      {ord.status}
                    </span>
                  </td>
                  <td className="tabular-nums px-3 py-3 font-mono text-[11px] text-slate-400">
                    {ord.executionTime}
                  </td>
                  <td className="tabular-nums px-3 py-3 text-right font-mono text-slate-200">
                    {ord.simulatedFillPrice !== null
                      ? formatCurrency(ord.simulatedFillPrice)
                      : '—'}
                  </td>
                  <td className="tabular-nums px-3 py-3 text-right text-slate-300">
                    {ord.feesUsd > 0 ? formatCurrency(ord.feesUsd) : '—'}
                  </td>
                  <td className="tabular-nums px-3 py-3 text-right text-slate-300">
                    {ord.slippageUsd > 0 ? formatCurrency(ord.slippageUsd) : '—'}
                  </td>
                  <td className="py-3 pl-3 pr-4 text-slate-400">{ord.note}</td>
                </tr>
              ))
            )}
          </tbody>
        </table>
      </div>
    </section>
  )
}
