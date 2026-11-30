import { AlertTriangle, LogOut, X } from 'lucide-react'
import { useState } from 'react'
import type { LiveOrderRow, LivePositionRow } from '../../types/liveTrading'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'

interface LivePositionsAndOrdersPanelProps {
  positions: LivePositionRow[]
  orders: LiveOrderRow[]
  onManualExitPosition: (positionId: string) => void
  onCancelPendingOrder: (orderId: string) => void
}

export function LivePositionsAndOrdersPanel({
  positions,
  orders,
  onManualExitPosition,
  onCancelPendingOrder,
}: LivePositionsAndOrdersPanelProps) {
  const [confirmExitPos, setConfirmExitPos] = useState<LivePositionRow | null>(
    null,
  )

  const pendingOrders = orders.filter((o) => o.state === 'Pending (Sim)')
  const completedOrders = orders.filter((o) => o.state === 'Completed (Sim)')
  const rejectedOrders = orders.filter(
    (o) => o.state === 'Rejected (Sim)' || o.state === 'Cancelled (Sim)',
  )

  return (
    <div className="space-y-6">
      {/* 1. Open Positions Table */}
      <ChartCard
        title={`Open Positions — Simulated (${positions.length})`}
        subtitle="Visual-only open exposures; manual exits are local UI simulations"
        badge="SIMULATED DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[880px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Strategy</th>
                <th className="px-3 pb-2.5">Instrument</th>
                <th className="px-3 pb-2.5">Side</th>
                <th className="px-3 pb-2.5 text-right">Quantity</th>
                <th className="px-3 pb-2.5 text-right">Entry / Sim Mark</th>
                <th className="px-3 pb-2.5 text-right">Fees</th>
                <th className="px-3 pb-2.5 text-right">Net P&L</th>
                <th className="px-3 pb-2.5">Timestamp</th>
                <th className="pl-3 pb-2.5 text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {positions.length === 0 ? (
                <tr>
                  <td colSpan={9} className="py-6 text-center text-slate-500">
                    No simulated open live positions.
                  </td>
                </tr>
              ) : (
                positions.map((pos) => (
                  <tr key={pos.id} className="hover:bg-[#181d26]/60">
                    <td className="py-3 pr-3 font-medium text-slate-100">
                      {pos.strategyName}
                    </td>
                    <td className="px-3 font-mono text-slate-200">{pos.pair}</td>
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
                      {pos.quantityLabel}
                    </td>
                    <td className="tabular-nums px-3 text-right font-mono text-slate-300">
                      {formatCurrency(pos.entryPrice)} /{' '}
                      {formatCurrency(pos.simulatedMarkPrice)}
                    </td>
                    <td className="tabular-nums px-3 text-right text-[#f87171]">
                      -{formatCurrency(pos.feesUsd)}
                    </td>
                    <td
                      className={`tabular-nums px-3 text-right font-semibold ${
                        pos.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(pos.netPnl, true)}
                    </td>
                    <td className="tabular-nums px-3 font-mono text-[11px] text-slate-400">
                      {pos.timestamp}
                    </td>
                    <td className="py-3 pl-3 text-right">
                      <button
                        type="button"
                        onClick={() => setConfirmExitPos(pos)}
                        className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2.5 py-1 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                      >
                        <LogOut className="h-3 w-3" />
                        Manual Exit (Sim)
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </ChartCard>

      {/* 2. Pending Orders Table */}
      <ChartCard
        title={`Pending Orders — Simulated (${pendingOrders.length})`}
        subtitle="Simulated resting orders (not submitted to any exchange)"
        badge="SIMULATED DEMO DATA"
      >
        <div className="overflow-x-auto">
          <table className="w-full min-w-[780px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="pb-2.5 pr-3">Strategy</th>
                <th className="px-3 pb-2.5">Pair / Side</th>
                <th className="px-3 pb-2.5">Type</th>
                <th className="px-3 pb-2.5 text-right">Qty</th>
                <th className="px-3 pb-2.5 text-right">Target Price</th>
                <th className="px-3 pb-2.5">Order State</th>
                <th className="px-3 pb-2.5">Timestamp</th>
                <th className="pl-3 pb-2.5 text-right">Action</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {pendingOrders.length === 0 ? (
                <tr>
                  <td colSpan={8} className="py-6 text-center text-slate-500">
                    No simulated pending orders.
                  </td>
                </tr>
              ) : (
                pendingOrders.map((ord) => (
                  <tr key={ord.id} className="hover:bg-[#181d26]/60">
                    <td className="py-3 pr-3 font-medium text-slate-100">
                      {ord.strategyName}
                    </td>
                    <td className="px-3 font-mono text-slate-200">
                      {ord.pair} ({ord.side})
                    </td>
                    <td className="px-3 text-slate-300">{ord.orderType}</td>
                    <td className="tabular-nums px-3 text-right text-slate-200">
                      {ord.quantityLabel}
                    </td>
                    <td className="tabular-nums px-3 text-right font-mono text-slate-200">
                      {formatCurrency(ord.price)}
                    </td>
                    <td className="px-3">
                      <span className="rounded border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-[11px] text-amber-300">
                        {ord.state}
                      </span>
                    </td>
                    <td className="tabular-nums px-3 font-mono text-[11px] text-slate-400">
                      {ord.timestamp}
                    </td>
                    <td className="py-3 pl-3 text-right">
                      <button
                        type="button"
                        onClick={() => onCancelPendingOrder(ord.id)}
                        className="rounded border border-[#252c38] bg-[#161b23] px-2.5 py-1 text-[11px] text-slate-300 hover:text-white"
                      >
                        Cancel (Sim)
                      </button>
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </ChartCard>

      {/* 3 & 4. Completed Orders & Rejected Orders Tables */}
      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title={`Completed Orders — Simulated (${completedOrders.length})`}
          subtitle="Illustrative simulated fills"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[480px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2 pr-2">Pair / Strategy</th>
                  <th className="px-2 pb-2 text-right">Qty / Price</th>
                  <th className="px-2 pb-2 text-right">Fees / Net P&L</th>
                  <th className="pl-2 pb-2 text-right">State / Time</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {completedOrders.map((ord) => (
                  <tr key={ord.id}>
                    <td className="py-2.5 pr-2">
                      <div className="font-mono font-medium text-slate-100">
                        {ord.pair} ({ord.side})
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {ord.strategyName}
                      </div>
                    </td>
                    <td className="tabular-nums px-2 text-right text-slate-300">
                      <div>{ord.quantityLabel}</div>
                      <div className="font-mono text-[11px] text-slate-500">
                        @ {formatCurrency(ord.price)}
                      </div>
                    </td>
                    <td className="tabular-nums px-2 text-right">
                      <div className="text-[#f87171]">
                        -{formatCurrency(ord.feesUsd)}
                      </div>
                      <div
                        className={`font-semibold ${
                          (ord.netPnl ?? 0) >= 0
                            ? 'text-[#4ade80]'
                            : 'text-[#f87171]'
                        }`}
                      >
                        {ord.netPnl !== null
                          ? formatCurrency(ord.netPnl, true)
                          : '—'}
                      </div>
                    </td>
                    <td className="py-2.5 pl-2 text-right">
                      <span className="rounded border border-[#22c55e]/30 bg-[#22c55e]/10 px-1.5 py-0.5 text-[10px] text-[#4ade80]">
                        {ord.state}
                      </span>
                      <div className="mt-0.5 font-mono text-[10px] text-slate-500">
                        {ord.timestamp}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>

        <ChartCard
          title={`Rejected / Cancelled Orders — Simulated (${rejectedOrders.length})`}
          subtitle="Blocked by disabled execution or safety limits"
          badge="SIMULATED DEMO DATA"
          className="xl:col-span-6"
        >
          <div className="overflow-x-auto">
            <table className="w-full min-w-[480px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2 pr-2">Pair / Strategy</th>
                  <th className="px-2 pb-2">Reason</th>
                  <th className="pl-2 pb-2 text-right">State / Time</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {rejectedOrders.map((ord) => (
                  <tr key={ord.id}>
                    <td className="py-2.5 pr-2">
                      <div className="font-mono font-medium text-slate-100">
                        {ord.pair} ({ord.side})
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {ord.quantityLabel} • {ord.strategyName}
                      </div>
                    </td>
                    <td className="px-2 text-slate-300">
                      {ord.reason ?? 'Blocked by demo safety engine.'}
                    </td>
                    <td className="py-2.5 pl-2 text-right">
                      <span className="rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-1.5 py-0.5 text-[10px] text-[#f87171]">
                        {ord.state}
                      </span>
                      <div className="mt-0.5 font-mono text-[10px] text-slate-500">
                        {ord.timestamp}
                      </div>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </ChartCard>
      </div>

      {/* Visual-Only Manual Exit Confirmation Modal */}
      {confirmExitPos && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="confirm-live-exit-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-[#ef4444]/40 bg-[#13171e] p-5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <AlertTriangle className="h-5 w-5 text-[#ef4444]" />
                <h3
                  id="confirm-live-exit-title"
                  className="text-sm font-semibold text-slate-100"
                >
                  Confirm Simulated Manual Exit
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setConfirmExitPos(null)}
                aria-label="Close modal"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <p className="mt-3 text-xs leading-relaxed text-slate-300">
              Simulated UI action only: close demo position{' '}
              <strong className="font-mono text-slate-100">
                {confirmExitPos.pair} ({confirmExitPos.quantityLabel})
              </strong>{' '}
              with estimated Net P&L{' '}
              <strong
                className={
                  confirmExitPos.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }
              >
                {formatCurrency(confirmExitPos.netPnl, true)}
              </strong>
              .
            </p>
            <p className="mt-2 rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-2.5 py-1.5 text-[11px] text-[#fca5a5]">
              No exchange is connected. This action only updates local SIMULATED DEMO DATA.
            </p>

            <div className="mt-5 flex justify-end gap-2 text-xs">
              <button
                type="button"
                onClick={() => setConfirmExitPos(null)}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300 hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onManualExitPosition(confirmExitPos.id)
                  setConfirmExitPos(null)
                }}
                className="rounded-lg bg-[#ef4444] px-3.5 py-2 font-semibold text-white hover:bg-[#dc2626]"
              >
                Confirm Simulated Exit
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
