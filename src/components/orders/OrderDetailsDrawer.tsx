import { AnimatePresence, motion } from 'framer-motion'
import { AlertTriangle, ExternalLink, Lock, RefreshCw, X } from 'lucide-react'
import {
  getOrderAvgSlippageBps,
  getOrderFillFeesUsd,
} from '../../services/mockOrdersData'
import type { ManagedOrder } from '../../types/orders'
import { formatCurrency } from '../../utils/formatters'
import { OrderStatusBadge } from './OrderStatusBadge'

interface OrderDetailsDrawerProps {
  order: ManagedOrder | null
  onClose: () => void
  onNavigatePositions: () => void
  onOpenReconcile: (order: ManagedOrder) => void
}

export function OrderDetailsDrawer({
  order,
  onClose,
  onNavigatePositions,
  onOpenReconcile,
}: OrderDetailsDrawerProps) {
  const isBlockedUnknown =
    order?.status === 'UNKNOWN' ||
    order?.reconciliationStatus === 'Awaiting Reconciliation' ||
    order?.reconciliationStatus === 'Mismatch Detected'

  return (
    <AnimatePresence>
      {order && (
        <div className="fixed inset-0 z-50 flex justify-end">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.15 }}
            onClick={onClose}
            className="fixed inset-0 bg-black/70"
            aria-hidden="true"
          />

          <motion.aside
            role="dialog"
            aria-modal="true"
            aria-label={`Order details for ${order.id}`}
            initial={{ x: 480 }}
            animate={{ x: 0 }}
            exit={{ x: 480 }}
            transition={{ duration: 0.2, ease: 'easeOut' }}
            className="relative z-10 flex h-full w-full max-w-xl flex-col border-l border-[#252c38] bg-[#11151b] shadow-2xl"
          >
            {/* Header */}
            <div className="flex items-center justify-between border-b border-[#252c38] px-5 py-4">
              <div>
                <div className="flex flex-wrap items-center gap-2">
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {order.id} • {order.pair}
                  </span>
                  <OrderStatusBadge status={order.status} />
                  <span className="rounded border border-[#9fe870]/30 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-[#9fe870]">
                    SIMULATED DEMO DATA
                  </span>
                </div>
                <p className="mt-0.5 text-xs text-slate-400">
                  {order.tradingMode} • {order.intent} {order.orderType} ({order.direction})
                </p>
              </div>
              <button
                type="button"
                onClick={onClose}
                aria-label="Close order details drawer"
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-1.5 text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 space-y-5 overflow-y-auto p-5 text-xs">
              {/* UNKNOWN / Reconciliation Block Warning */}
              {isBlockedUnknown && (
                <div className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/40 bg-[#ef4444]/12 p-3.5 text-[#fca5a5]">
                  <Lock className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
                  <div className="space-y-1">
                    <p className="font-semibold text-[#f87171]">
                      Retry Disabled — Reconciliation Required
                    </p>
                    <p className="text-[11px] leading-relaxed">
                      {order.mismatchDetail ??
                        'Orders in UNKNOWN or mismatched state must be reconciled against the simulated ledger before any retry or new order.'}
                    </p>
                  </div>
                </div>
              )}

              {/* Rejection Reason if applicable */}
              {order.rejectionReason && (
                <div className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3.5 text-[#fca5a5]">
                  <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
                  <div>
                    <p className="font-semibold text-[#f87171]">Rejection Reason</p>
                    <p className="mt-0.5 text-[11px]">{order.rejectionReason}</p>
                  </div>
                </div>
              )}

              {/* Complete Order Information */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-2.5">
                <h3 className="font-semibold uppercase tracking-wider text-slate-400">
                  Order Information & Strategy Attribution
                </h3>
                <dl className="grid grid-cols-2 gap-2.5 sm:grid-cols-3">
                  <div>
                    <dt className="text-[11px] text-slate-500">Strategy</dt>
                    <dd className="font-semibold text-slate-100">
                      {order.strategyName} ({order.strategyVersion})
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Related Position</dt>
                    <dd>
                      {order.relatedPositionId ? (
                        <button
                          type="button"
                          onClick={onNavigatePositions}
                          className="inline-flex items-center gap-1 font-mono font-semibold text-[#9fe870] hover:underline"
                        >
                          <span>{order.relatedPositionId}</span>
                          <ExternalLink className="h-3 w-3" />
                        </button>
                      ) : (
                        <span className="text-slate-500">None</span>
                      )}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Reconciliation</dt>
                    <dd className="font-semibold text-slate-200">
                      {order.reconciliationStatus}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Total / Filled / Rem</dt>
                    <dd className="tabular-nums font-mono text-slate-100">
                      {order.quantity} / {order.filledQuantity} / {order.remainingQuantity}{' '}
                      {order.quantityUnit}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Requested Price</dt>
                    <dd className="tabular-nums font-mono text-slate-200">
                      {formatCurrency(order.requestedPrice)}
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Sim Avg Fill</dt>
                    <dd className="tabular-nums font-mono text-slate-100">
                      {order.simulatedAvgFillPrice !== null
                        ? formatCurrency(order.simulatedAvgFillPrice)
                        : '—'}
                    </dd>
                  </div>
                </dl>
              </div>

              {/* Visual Order Lifecycle Timeline */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                <h3 className="font-semibold uppercase tracking-wider text-slate-400">
                  Order Lifecycle Timeline
                </h3>
                <ol className="mt-3 space-y-2.5 border-l border-[#2c3543] pl-4">
                  {order.lifecycle.map((step, idx) => (
                    <li key={`${step.state}-${idx}`} className="relative">
                      <span
                        className={`absolute -left-[21px] top-1 h-2.5 w-2.5 rounded-full border border-[#0b0d10] ${
                          step.state === 'FILLED'
                            ? 'bg-[#22c55e]'
                            : step.state === 'REJECTED' || step.state === 'UNKNOWN'
                              ? 'bg-[#ef4444]'
                              : step.state === 'PARTIALLY_FILLED'
                                ? 'bg-amber-400'
                                : 'bg-[#9fe870]'
                        }`}
                      />
                      <div className="flex items-center justify-between gap-2">
                        <OrderStatusBadge status={step.state} />
                        <span className="font-mono text-[10px] text-slate-500">
                          {step.timestamp}
                        </span>
                      </div>
                      <p className="mt-1 text-slate-300">{step.detail}</p>
                    </li>
                  ))}
                </ol>
              </div>

              {/* Partial-Fill & Fill Breakdown + Fees/Slippage */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 space-y-3">
                <div className="flex items-center justify-between">
                  <h3 className="font-semibold uppercase tracking-wider text-slate-400">
                    Simulated Fill, Fees & Slippage Breakdown
                  </h3>
                  <span className="font-mono text-[11px] text-slate-400">
                    Fill Rate:{' '}
                    {((order.filledQuantity / Math.max(0.0001, order.quantity)) * 100).toFixed(0)}%
                  </span>
                </div>

                <div className="grid grid-cols-3 gap-2.5">
                  <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                    <span className="text-[11px] text-slate-500">Fees</span>
                    <p className="tabular-nums mt-0.5 font-semibold text-slate-100">
                      {formatCurrency(getOrderFillFeesUsd(order))}
                    </p>
                  </div>
                  <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                    <span className="text-[11px] text-slate-500">Slippage</span>
                    <p className="tabular-nums mt-0.5 font-semibold text-slate-100">
                      {(getOrderAvgSlippageBps(order) ?? order.slippageBps).toFixed(1)} bps ({formatCurrency(order.slippageUsd)})
                    </p>
                  </div>
                  <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                    <span className="text-[11px] text-slate-500">Sim Latency</span>
                    <p className="tabular-nums mt-0.5 font-mono font-semibold text-slate-100">
                      {order.latencyMs} ms
                    </p>
                  </div>
                </div>

                {order.fills.length === 0 ? (
                  <p className="text-slate-500">No simulated fills recorded.</p>
                ) : (
                  <table className="w-full text-left text-xs">
                    <thead>
                      <tr className="border-b border-[#252c38] text-[10px] uppercase text-slate-500">
                        <th className="pb-1.5">Time</th>
                        <th className="pb-1.5 text-right">Qty</th>
                        <th className="pb-1.5 text-right">Fill Price</th>
                        <th className="pb-1.5 text-right">Fee</th>
                        <th className="pb-1.5 text-right">Slippage</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-[#202733]">
                      {order.fills.map((f) => (
                        <tr key={f.id}>
                          <td className="py-1.5 font-mono text-slate-400">
                            {f.timestamp}
                          </td>
                          <td className="tabular-nums py-1.5 text-right text-slate-200">
                            {f.qty} {order.quantityUnit}
                          </td>
                          <td className="tabular-nums py-1.5 text-right font-mono text-slate-100">
                            {formatCurrency(f.price)}
                          </td>
                          <td className="tabular-nums py-1.5 text-right text-slate-300">
                            {formatCurrency(f.feeUsd)}
                          </td>
                          <td className="tabular-nums py-1.5 text-right font-mono text-slate-300">
                            {f.slippageBps.toFixed(1)} bps
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>

              {/* Audit History */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                <h3 className="font-semibold uppercase tracking-wider text-slate-400">
                  Order Audit Notes
                </h3>
                <ul className="mt-2 space-y-1.5 text-slate-300">
                  {order.auditNotes.map((note) => (
                    <li key={note}>• {note}</li>
                  ))}
                </ul>
              </div>
            </div>

            {/* Footer */}
            <div className="flex items-center justify-between gap-2 border-t border-[#252c38] bg-[#13171e] px-5 py-3 text-xs">
              <span className="text-[11px] text-slate-500">
                No automatic retry permitted.
              </span>
              {isBlockedUnknown && (
                <button
                  type="button"
                  onClick={() => onOpenReconcile(order)}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-amber-500 px-3.5 py-1.5 font-semibold text-[#0b0d10] hover:bg-amber-400"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                  Reconcile Order (Sim)
                </button>
              )}
            </div>
          </motion.aside>
        </div>
      )}
    </AnimatePresence>
  )
}
