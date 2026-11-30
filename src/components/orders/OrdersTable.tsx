import {
  ArrowUpDown,
  ChevronLeft,
  ChevronRight,
  Eye,
  RefreshCw,
  XCircle,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import {
  getOrderAvgSlippageBps,
  getOrderFillFeesUsd,
} from '../../services/mockOrdersData'
import type { ManagedOrder } from '../../types/orders'
import { formatCurrency } from '../../utils/formatters'
import { OrderStatusBadge } from './OrderStatusBadge'

type SortField = 'id' | 'feesUsd' | 'slippageBps' | 'createdTime' | 'updatedTime'

interface OrdersTableProps {
  orders: ManagedOrder[]
  selectedOrderId: string | null
  onSelectOrder: (order: ManagedOrder) => void
  onCancelOrder: (orderId: string) => void
  onOpenReconcile: (order: ManagedOrder) => void
}

const PAGE_SIZE = 5

function isCancellable(order: ManagedOrder): boolean {
  return (
    order.status === 'CREATED' ||
    order.status === 'SUBMITTED' ||
    order.status === 'ACKNOWLEDGED' ||
    order.status === 'PARTIALLY_FILLED'
  )
}

export function OrdersTable({
  orders,
  selectedOrderId,
  onSelectOrder,
  onCancelOrder,
  onOpenReconcile,
}: OrdersTableProps) {
  const [sortField, setSortField] = useState<SortField>('createdTime')
  const [sortAsc, setSortAsc] = useState(false)
  const [page, setPage] = useState(1)

  const handleSort = (field: SortField) => {
    if (sortField === field) {
      setSortAsc((prev) => !prev)
    } else {
      setSortField(field)
      setSortAsc(false)
    }
    setPage(1)
  }

  const sorted = useMemo(() => {
    const copy = [...orders]
    copy.sort((a, b) => {
      let cmp = 0
      switch (sortField) {
        case 'id':
          cmp = a.id.localeCompare(b.id)
          break
        case 'feesUsd':
          cmp = getOrderFillFeesUsd(a) - getOrderFillFeesUsd(b)
          break
        case 'slippageBps':
          cmp = (getOrderAvgSlippageBps(a) ?? 0) - (getOrderAvgSlippageBps(b) ?? 0)
          break
        case 'createdTime':
          cmp = a.createdTime.localeCompare(b.createdTime)
          break
        case 'updatedTime':
          cmp = a.updatedTime.localeCompare(b.updatedTime)
          break
      }
      return sortAsc ? cmp : -cmp
    })
    return copy
  }, [orders, sortField, sortAsc])

  const totalPages = Math.max(1, Math.ceil(sorted.length / PAGE_SIZE))
  const safePage = Math.min(page, totalPages)
  const pagedRows = sorted.slice(
    (safePage - 1) * PAGE_SIZE,
    safePage * PAGE_SIZE,
  )

  return (
    <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Simulated Orders Blotter
          </h2>
          <p className="text-xs text-slate-400">
            Select any order to inspect its lifecycle timeline, fills, and reconciliation state.
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          SIMULATED DEMO DATA • {orders.length} matching
        </span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[1460px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-2">
                <button
                  type="button"
                  onClick={() => handleSort('id')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Order ID</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3">Mode</th>
              <th className="px-2 py-3">Strategy & Version</th>
              <th className="px-2 py-3">Instrument</th>
              <th className="px-2 py-3">Dir.</th>
              <th className="px-2 py-3">Order Type</th>
              <th className="px-2 py-3 text-right">Qty</th>
              <th className="px-2 py-3 text-right">Filled Qty</th>
              <th className="px-2 py-3 text-right">Rem. Qty</th>
              <th className="px-2 py-3 text-right">Req. Price</th>
              <th className="px-2 py-3 text-right">Sim Avg Fill</th>
              <th className="px-2 py-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('feesUsd')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Fees</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('slippageBps')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Slippage</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3">Status</th>
              <th className="px-2 py-3">
                <button
                  type="button"
                  onClick={() => handleSort('createdTime')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Created</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3">
                <button
                  type="button"
                  onClick={() => handleSort('updatedTime')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Updated</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="py-3 pl-2 pr-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {pagedRows.length === 0 ? (
              <tr>
                <td colSpan={17} className="py-10 text-center text-slate-400">
                  No simulated orders match your filters.
                </td>
              </tr>
            ) : (
              pagedRows.map((ord) => {
                const isSelected = ord.id === selectedOrderId
                const needsReconcile =
                  ord.status === 'UNKNOWN' ||
                  ord.reconciliationStatus === 'Awaiting Reconciliation' ||
                  ord.reconciliationStatus === 'Mismatch Detected'

                return (
                  <tr
                    key={ord.id}
                    onClick={() => onSelectOrder(ord)}
                    className={`cursor-pointer transition-colors ${
                      isSelected ? 'bg-[#181d26]' : 'hover:bg-[#181d26]/65'
                    }`}
                  >
                    <td className="py-3 pl-4 pr-2 font-mono font-semibold text-slate-200">
                      {ord.id}
                    </td>
                    <td className="px-2 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap ${
                          ord.tradingMode === 'Paper'
                            ? 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870]'
                            : 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#fca5a5]'
                        }`}
                      >
                        {ord.tradingMode}
                      </span>
                    </td>
                    <td className="px-2 py-3">
                      <div className="font-medium text-slate-100">
                        {ord.strategyName}
                      </div>
                      <div className="font-mono text-[10px] text-slate-500">
                        {ord.strategyVersion}
                      </div>
                    </td>
                    <td className="px-2 py-3 font-mono text-slate-200">
                      {ord.pair}
                    </td>
                    <td className="px-2 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                          ord.direction === 'Long'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        {ord.direction.toUpperCase()}
                      </span>
                    </td>
                    <td className="px-2 py-3 text-slate-300">
                      {ord.orderType}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-slate-200">
                      {ord.quantity} {ord.quantityUnit}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-[#4ade80]">
                      {ord.filledQuantity}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-slate-400">
                      {ord.remainingQuantity}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-300">
                      {formatCurrency(ord.requestedPrice)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-100">
                      {ord.simulatedAvgFillPrice !== null
                        ? formatCurrency(ord.simulatedAvgFillPrice)
                        : '—'}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-slate-300">
                      {getOrderFillFeesUsd(ord) > 0
                        ? formatCurrency(getOrderFillFeesUsd(ord))
                        : '—'}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-300">
                      {(() => {
                        const slip = getOrderAvgSlippageBps(ord)
                        return slip !== null && slip > 0
                          ? `${slip.toFixed(1)} bps`
                          : '—'
                      })()}
                    </td>
                    <td className="px-2 py-3">
                      <OrderStatusBadge status={ord.status} />
                    </td>
                    <td className="tabular-nums px-2 py-3 font-mono text-[11px] text-slate-400">
                      {ord.createdTime}
                    </td>
                    <td className="tabular-nums px-2 py-3 font-mono text-[11px] text-slate-400">
                      {ord.updatedTime}
                    </td>
                    <td
                      className="py-3 pl-2 pr-4 text-right"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <div className="inline-flex items-center justify-end gap-1">
                        <button
                          type="button"
                          onClick={() => onSelectOrder(ord)}
                          title="View Order Details"
                          aria-label={`View order ${ord.id}`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-200 hover:border-[#323c4c]"
                        >
                          <Eye className="h-3.5 w-3.5 text-[#9fe870]" />
                        </button>

                        {isCancellable(ord) && (
                          <button
                            type="button"
                            onClick={() => onCancelOrder(ord.id)}
                            title="Cancel Simulated Order"
                            aria-label={`Cancel order ${ord.id}`}
                            className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#ef4444]/40 hover:text-[#f87171]"
                          >
                            <XCircle className="h-3.5 w-3.5" />
                          </button>
                        )}

                        {needsReconcile && (
                          <button
                            type="button"
                            onClick={() => onOpenReconcile(ord)}
                            title="Reconcile Order (Sim)"
                            aria-label={`Reconcile order ${ord.id}`}
                            className="inline-flex h-7 w-7 items-center justify-center rounded border border-amber-500/40 bg-amber-500/10 text-amber-300 hover:bg-amber-500/20"
                          >
                            <RefreshCw className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                    </td>
                  </tr>
                )
              })
            )}
          </tbody>
        </table>
      </div>

      {/* Pagination Bar */}
      <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] px-4 py-2.5 text-xs text-slate-400">
        <span>
          Page <strong className="text-slate-200">{safePage}</strong> of{' '}
          <strong className="text-slate-200">{totalPages}</strong> ({sorted.length}{' '}
          orders)
        </span>
        <div className="flex items-center gap-1.5">
          <button
            type="button"
            disabled={safePage <= 1}
            onClick={() => setPage((p) => Math.max(1, p - 1))}
            className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2.5 py-1 text-slate-300 hover:text-white disabled:opacity-40"
          >
            <ChevronLeft className="h-3.5 w-3.5" />
            Prev
          </button>
          <button
            type="button"
            disabled={safePage >= totalPages}
            onClick={() => setPage((p) => Math.min(totalPages, p + 1))}
            className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2.5 py-1 text-slate-300 hover:text-white disabled:opacity-40"
          >
            Next
            <ChevronRight className="h-3.5 w-3.5" />
          </button>
        </div>
      </div>
    </section>
  )
}
