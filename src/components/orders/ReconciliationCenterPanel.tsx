import {
  AlertTriangle,
  CheckCircle2,
  Lock,
  RefreshCw,
  X,
} from 'lucide-react'
import { useState } from 'react'
import type { ManagedOrder } from '../../types/orders'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { OrderStatusBadge } from './OrderStatusBadge'

interface ReconciliationCenterPanelProps {
  orders: ManagedOrder[]
  reconcileTarget: ManagedOrder | null
  onSelectReconcileTarget: (order: ManagedOrder | null) => void
  onResolveReconciliation: (
    orderId: string,
    resolution: 'FILLED' | 'CANCELLED',
  ) => void
}

export function ReconciliationCenterPanel({
  orders,
  reconcileTarget,
  onSelectReconcileTarget,
  onResolveReconciliation,
}: ReconciliationCenterPanelProps) {
  const [resolutionChoice, setResolutionChoice] = useState<'FILLED' | 'CANCELLED'>(
    'CANCELLED',
  )

  const awaitingReconciliation = orders.filter(
    (o) =>
      o.reconciliationStatus === 'Awaiting Reconciliation' ||
      o.reconciliationStatus === 'Mismatch Detected',
  )
  const unknownOrders = orders.filter((o) => o.status === 'UNKNOWN')
  const mismatchedOrders = orders.filter(
    (o) => o.reconciliationStatus === 'Mismatch Detected',
  )
  const duplicateWarnings = orders.filter((o) => Boolean(o.duplicateWarning))
  const resolvedOrders = orders.filter(
    (o) => o.reconciliationStatus === 'Resolved (Demo)',
  )

  return (
    <div className="space-y-6">
      {/* Safety Rule Banner */}
      <div className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3.5 text-xs text-[#fca5a5]">
        <Lock className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
        <div>
          <p className="font-semibold text-[#f87171]">
            Strict UNKNOWN & Discrepancy Reconciliation Rule
          </p>
          <p className="mt-0.5 text-[11px]">
            Orders in <strong>UNKNOWN</strong> or unreconciled states cannot be retried or resubmitted. Perform simulated reconciliation against the demo ledger below before any follow-up action.
          </p>
        </div>
      </div>

      {/* 4 Summary Tiles */}
      <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4 text-xs">
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">
            Awaiting Reconciliation / UNKNOWN
          </span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-[#f87171]">
            {awaitingReconciliation.length} ({unknownOrders.length} UNKNOWN)
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">
            Position / Order Mismatches
          </span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-amber-300">
            {mismatchedOrders.length}
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">
            Duplicate-Order Warnings
          </span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-amber-300">
            {duplicateWarnings.length}
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
        <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
          <span className="text-[11px] text-slate-400">
            Resolved Discrepancies
          </span>
          <p className="tabular-nums mt-1 text-xl font-semibold text-[#4ade80]">
            {resolvedOrders.length}
          </p>
          <span className="text-[10px] text-slate-500">SIMULATED DEMO DATA</span>
        </div>
      </div>

      {/* Active Discrepancies Table */}
      <ChartCard
        title="Orders Requiring Reconciliation & Warnings"
        subtitle="Inspect UNKNOWN states, mismatches, and duplicate-order warnings"
        badge="SIMULATED DEMO DATA"
      >
        {awaitingReconciliation.length === 0 ? (
          <p className="py-6 text-center text-xs text-slate-400">
            All simulated orders are reconciled with the demo ledger.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[780px] text-left text-xs">
              <thead>
                <tr className="border-b border-[#252c38] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                  <th className="pb-2.5 pr-3">Order ID / Pair</th>
                  <th className="px-3 pb-2.5">Status</th>
                  <th className="px-3 pb-2.5">Reconciliation State</th>
                  <th className="px-3 pb-2.5">Discrepancy / Warning</th>
                  <th className="pl-3 pb-2.5 text-right">Action</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#202733]">
                {awaitingReconciliation.map((ord) => (
                  <tr key={ord.id} className="hover:bg-[#181d26]/60">
                    <td className="py-3 pr-3">
                      <div className="font-mono font-semibold text-slate-100">
                        {ord.id} • {ord.pair}
                      </div>
                      <div className="text-[11px] text-slate-500">
                        {ord.strategyName} • {ord.quantity} {ord.quantityUnit} @{' '}
                        {formatCurrency(ord.requestedPrice)}
                      </div>
                    </td>
                    <td className="px-3">
                      <OrderStatusBadge status={ord.status} />
                    </td>
                    <td className="px-3 font-semibold text-amber-300">
                      {ord.reconciliationStatus}
                    </td>
                    <td className="px-3 text-slate-300">
                      {ord.mismatchDetail ?? ord.duplicateWarning}
                    </td>
                    <td className="py-3 pl-3 text-right">
                      <button
                        type="button"
                        onClick={() => onSelectReconcileTarget(ord)}
                        className="inline-flex items-center gap-1.5 rounded-lg bg-amber-500 px-3 py-1.5 text-[11px] font-semibold text-[#0b0d10] hover:bg-amber-400"
                      >
                        <RefreshCw className="h-3 w-3" />
                        Reconcile (Sim)
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </ChartCard>

      {/* Resolved Discrepancies */}
      <ChartCard
        title={`Resolved Discrepancies (${resolvedOrders.length})`}
        subtitle="Completed simulated ledger reconciliations"
        badge="SIMULATED DEMO DATA"
      >
        {resolvedOrders.length === 0 ? (
          <p className="py-4 text-center text-xs text-slate-500">
            No resolved discrepancies recorded yet.
          </p>
        ) : (
          <ul className="space-y-2 text-xs">
            {resolvedOrders.map((ord) => (
              <li
                key={ord.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5"
              >
                <div className="flex items-center gap-2.5">
                  <CheckCircle2 className="h-4 w-4 text-[#4ade80]" />
                  <span className="font-mono font-semibold text-slate-100">
                    {ord.id} ({ord.pair})
                  </span>
                  <OrderStatusBadge status={ord.status} />
                  <span className="text-slate-400">
                    {ord.auditNotes[0] ?? 'Reconciled in demo ledger.'}
                  </span>
                </div>
                <span className="font-mono text-[11px] text-slate-500">
                  {ord.updatedTime}
                </span>
              </li>
            ))}
          </ul>
        )}
      </ChartCard>

      {/* Confirmation Modal for Simulated Reconciliation */}
      {reconcileTarget && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="reconcile-modal-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-amber-500/40 bg-[#13171e] p-5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2">
                <AlertTriangle className="h-5 w-5 text-amber-400" />
                <h3
                  id="reconcile-modal-title"
                  className="text-sm font-semibold text-slate-100"
                >
                  Confirm Simulated Order Reconciliation
                </h3>
              </div>
              <button
                type="button"
                onClick={() => onSelectReconcileTarget(null)}
                aria-label="Close reconciliation dialog"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <p className="mt-3 text-xs text-slate-300">
              Reconciling{' '}
              <strong className="font-mono text-slate-100">
                {reconcileTarget.id} ({reconcileTarget.pair} •{' '}
                {reconcileTarget.status})
              </strong>
              . Choose the simulated ledger state to record:
            </p>

            <div className="mt-3 space-y-2 text-xs">
              <label className="flex cursor-pointer items-center gap-2.5 rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <input
                  type="radio"
                  name="reconcileOutcome"
                  checked={resolutionChoice === 'CANCELLED'}
                  onChange={() => setResolutionChoice('CANCELLED')}
                  className="accent-[#9fe870]"
                />
                <span className="text-slate-200">
                  Confirm Cancelled / Not Filled in Demo Ledger
                </span>
              </label>

              <label className="flex cursor-pointer items-center gap-2.5 rounded-lg border border-[#252c38] bg-[#181d26] p-2.5">
                <input
                  type="radio"
                  name="reconcileOutcome"
                  checked={resolutionChoice === 'FILLED'}
                  onChange={() => setResolutionChoice('FILLED')}
                  className="accent-[#9fe870]"
                />
                <span className="text-slate-200">
                  Confirm Filled @ Requested Price in Demo Ledger
                </span>
              </label>
            </div>

            <p className="mt-3 text-[11px] text-slate-500">
              SIMULATED DEMO DATA: Updates local frontend state only; never retries or submits exchange orders.
            </p>

            <div className="mt-5 flex justify-end gap-2 text-xs">
              <button
                type="button"
                onClick={() => onSelectReconcileTarget(null)}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onResolveReconciliation(reconcileTarget.id, resolutionChoice)
                  onSelectReconcileTarget(null)
                }}
                className="rounded-lg bg-[#9fe870] px-3.5 py-2 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                Confirm Reconciliation
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
