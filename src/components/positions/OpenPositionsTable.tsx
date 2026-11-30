import {
  ArrowUpDown,
  ChevronLeft,
  ChevronRight,
  ExternalLink,
  Eye,
  LogOut,
  MinusCircle,
  Sliders,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import type { ManagedPosition } from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'

export type PositionSortField =
  | 'id'
  | 'notionalExposureUsd'
  | 'unrealizedNetPnl'
  | 'leverage'
  | 'openTime'

interface OpenPositionsTableProps {
  positions: ManagedPosition[]
  selectedPositionId: string | null
  onSelectDetails: (position: ManagedPosition) => void
  onRequestUpdateStop: (position: ManagedPosition) => void
  onRequestReduce: (position: ManagedPosition) => void
  onRequestManualExit: (position: ManagedPosition) => void
  onViewStrategy: () => void
}

const PAGE_SIZE = 4

export function OpenPositionsTable({
  positions,
  selectedPositionId,
  onSelectDetails,
  onRequestUpdateStop,
  onRequestReduce,
  onRequestManualExit,
  onViewStrategy,
}: OpenPositionsTableProps) {
  const [sortField, setSortField] = useState<PositionSortField>('openTime')
  const [sortAsc, setSortAsc] = useState(false)
  const [page, setPage] = useState(1)

  const handleSort = (field: PositionSortField) => {
    if (sortField === field) {
      setSortAsc((prev) => !prev)
    } else {
      setSortField(field)
      setSortAsc(false)
    }
    setPage(1)
  }

  const sorted = useMemo(() => {
    const copy = [...positions]
    copy.sort((a, b) => {
      let cmp = 0
      switch (sortField) {
        case 'id':
          cmp = a.id.localeCompare(b.id)
          break
        case 'notionalExposureUsd':
          cmp = a.notionalExposureUsd - b.notionalExposureUsd
          break
        case 'unrealizedNetPnl':
          cmp = a.unrealizedNetPnl - b.unrealizedNetPnl
          break
        case 'leverage':
          cmp = a.leverage - b.leverage
          break
        case 'openTime':
          cmp = a.openTime.localeCompare(b.openTime)
          break
      }
      return sortAsc ? cmp : -cmp
    })
    return copy
  }, [positions, sortField, sortAsc])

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
            Simulated Positions Blotter
          </h2>
          <p className="text-xs text-slate-400">
            Click a row to inspect full attribution and Net P&L curve. All actions affect local UI state only.
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          SIMULATED DEMO DATA • {positions.length} matching
        </span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[1480px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-2">
                <button
                  type="button"
                  onClick={() => handleSort('id')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Position ID</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3">Mode</th>
              <th className="px-2 py-3">Strategy & Version</th>
              <th className="px-2 py-3">Instrument</th>
              <th className="px-2 py-3">Dir.</th>
              <th className="px-2 py-3 text-right">Entry Price</th>
              <th className="px-2 py-3 text-right">Sim Price</th>
              <th className="px-2 py-3 text-right">Qty</th>
              <th className="px-2 py-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('leverage')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Lev.</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('notionalExposureUsd')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Notional</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3 text-right">Init. Margin</th>
              <th className="px-2 py-3 text-right">Gross P&L</th>
              <th className="px-2 py-3 text-right">Fees & Fund.</th>
              <th className="px-2 py-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('unrealizedNetPnl')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Net P&L</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3 text-right">Prot. Stop</th>
              <th className="px-2 py-3">
                <button
                  type="button"
                  onClick={() => handleSort('openTime')}
                  className="inline-flex items-center gap-1 hover:text-slate-200"
                >
                  <span>Open Time</span>
                  <ArrowUpDown className="h-3 w-3" />
                </button>
              </th>
              <th className="px-2 py-3">Status</th>
              <th className="py-3 pl-2 pr-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {pagedRows.length === 0 ? (
              <tr>
                <td colSpan={18} className="py-10 text-center text-slate-400">
                  No simulated positions match your current filters.
                </td>
              </tr>
            ) : (
              pagedRows.map((pos) => {
                const isSelected = pos.id === selectedPositionId
                const isClosed = pos.status === 'Closed'

                return (
                  <tr
                    key={pos.id}
                    onClick={() => onSelectDetails(pos)}
                    className={`cursor-pointer transition-colors ${
                      isSelected ? 'bg-[#181d26]' : 'hover:bg-[#181d26]/65'
                    }`}
                  >
                    <td className="py-3 pl-4 pr-2 font-mono font-semibold text-slate-200">
                      {pos.id}
                    </td>
                    <td className="px-2 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold whitespace-nowrap ${
                          pos.tradingMode === 'Paper'
                            ? 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870]'
                            : 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#fca5a5]'
                        }`}
                      >
                        {pos.tradingMode}
                      </span>
                    </td>
                    <td className="px-2 py-3">
                      <div className="font-medium text-slate-100">
                        {pos.strategyName}
                      </div>
                      <div className="font-mono text-[10px] text-slate-500">
                        {pos.strategyVersion}
                      </div>
                    </td>
                    <td className="px-2 py-3 font-mono text-slate-200">
                      {pos.pair}
                    </td>
                    <td className="px-2 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                          pos.direction === 'Long'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        {pos.direction.toUpperCase()}
                      </span>
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-300">
                      {formatCurrency(pos.entryPrice)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-100">
                      {formatCurrency(pos.currentSimulatedPrice)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-slate-200">
                      {pos.quantity} {pos.quantityUnit}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-300">
                      {pos.leverage.toFixed(1)}x
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-200">
                      {formatCurrency(pos.notionalExposureUsd)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-slate-300">
                      {formatCurrency(pos.initialMarginUsd)}
                    </td>
                    <td
                      className={`tabular-nums px-2 py-3 text-right font-medium ${
                        pos.unrealizedGrossPnl >= 0
                          ? 'text-[#4ade80]'
                          : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(pos.unrealizedGrossPnl, true)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right text-[#f87171]">
                      -{formatCurrency(pos.feesAndFundingUsd)}
                    </td>
                    <td
                      className={`tabular-nums px-2 py-3 text-right font-semibold ${
                        pos.unrealizedNetPnl >= 0
                          ? 'text-[#4ade80]'
                          : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(pos.unrealizedNetPnl, true)}
                    </td>
                    <td className="tabular-nums px-2 py-3 text-right font-mono text-amber-300">
                      {formatCurrency(pos.protectiveStop)}
                    </td>
                    <td className="tabular-nums px-2 py-3 font-mono text-[11px] text-slate-400">
                      {pos.openTime}
                    </td>
                    <td className="px-2 py-3">
                      <span
                        className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-medium ${
                          pos.status === 'Open'
                            ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                            : pos.status === 'Closing'
                              ? 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                              : 'border-[#252c38] bg-[#181d26] text-slate-400'
                        }`}
                      >
                        {pos.status}
                      </span>
                    </td>
                    <td
                      className="py-3 pl-2 pr-4 text-right"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <div className="inline-flex items-center justify-end gap-1">
                        <button
                          type="button"
                          onClick={() => onSelectDetails(pos)}
                          title="View Details"
                          aria-label={`View details for ${pos.id}`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-200 hover:border-[#323c4c]"
                        >
                          <Eye className="h-3.5 w-3.5 text-[#9fe870]" />
                        </button>

                        {!isClosed && (
                          <>
                            <button
                              type="button"
                              onClick={() => onRequestUpdateStop(pos)}
                              title="Update Protective Stop"
                              aria-label={`Update protective stop for ${pos.id}`}
                              className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c]"
                            >
                              <Sliders className="h-3.5 w-3.5" />
                            </button>
                            <button
                              type="button"
                              onClick={() => onRequestReduce(pos)}
                              title="Reduce Position"
                              aria-label={`Reduce position ${pos.id}`}
                              className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-amber-300 hover:border-amber-500/40"
                            >
                              <MinusCircle className="h-3.5 w-3.5" />
                            </button>
                            <button
                              type="button"
                              onClick={() => onRequestManualExit(pos)}
                              title="Manual Exit (Sim)"
                              aria-label={`Manual exit ${pos.id}`}
                              className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#ef4444]/35 bg-[#ef4444]/10 text-[#fca5a5] hover:bg-[#ef4444]/20"
                            >
                              <LogOut className="h-3.5 w-3.5" />
                            </button>
                          </>
                        )}

                        <button
                          type="button"
                          onClick={onViewStrategy}
                          title="View Strategy"
                          aria-label={`View strategy for ${pos.id}`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#161b23] text-slate-400 hover:text-white"
                        >
                          <ExternalLink className="h-3.5 w-3.5" />
                        </button>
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
          positions)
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
