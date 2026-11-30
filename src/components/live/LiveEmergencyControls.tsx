import {
  AlertTriangle,
  Ban,
  CheckCircle2,
  Lock,
  ShieldAlert,
  X,
  XCircle,
} from 'lucide-react'
import { useState } from 'react'

interface LiveEmergencyControlsProps {
  newEntriesDisabled: boolean
  deploymentLocked: boolean
  pendingOrdersCount: number
  openPositionsCount: number
  exposureSummaryText: string | null
  onToggleDisableNewEntries: () => void
  onCancelPendingEntryOrders: () => void
  onEmergencyCloseSimulation: () => void
  onVerifySimulatedExposure: () => void
  onToggleLockDeployment: () => void
}

export function LiveEmergencyControls({
  newEntriesDisabled,
  deploymentLocked,
  pendingOrdersCount,
  openPositionsCount,
  exposureSummaryText,
  onToggleDisableNewEntries,
  onCancelPendingEntryOrders,
  onEmergencyCloseSimulation,
  onVerifySimulatedExposure,
  onToggleLockDeployment,
}: LiveEmergencyControlsProps) {
  const [confirmEmergencyClose, setConfirmEmergencyClose] = useState(false)

  return (
    <section className="rounded-xl border border-[#ef4444]/40 bg-[#161114] p-5">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#ef4444]/25 pb-3.5">
        <div className="flex items-center gap-2.5">
          <ShieldAlert className="h-5 w-5 text-[#ef4444]" aria-hidden="true" />
          <div>
            <h2 className="text-sm font-semibold text-slate-100">
              Simulated Emergency Controls
            </h2>
            <p className="text-xs text-[#fca5a5]">
              Frontend UI prototype only — these controls update local DEMO state and have NO real exchange effect.
            </p>
          </div>
        </div>
        <span className="rounded border border-[#ef4444]/35 bg-[#ef4444]/12 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#f87171]">
          No Real Exchange Effect
        </span>
      </div>

      <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-5 text-xs">
        <button
          type="button"
          onClick={onToggleDisableNewEntries}
          className={`flex items-center justify-center gap-2 rounded-lg border px-3 py-2.5 font-semibold transition-colors ${
            newEntriesDisabled
              ? 'border-amber-500/45 bg-amber-500/15 text-amber-200'
              : 'border-[#252c38] bg-[#13171e] text-slate-200 hover:border-[#ef4444]/40'
          }`}
        >
          <Ban className="h-4 w-4 text-amber-400" aria-hidden="true" />
          <span>
            {newEntriesDisabled
              ? 'New Entries Disabled (Sim)'
              : 'Disable New Entries (Sim)'}
          </span>
        </button>

        <button
          type="button"
          disabled={pendingOrdersCount === 0}
          onClick={onCancelPendingEntryOrders}
          className="flex items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2.5 font-semibold text-slate-200 transition-colors hover:border-[#ef4444]/40 disabled:opacity-45"
        >
          <XCircle className="h-4 w-4 text-[#f87171]" aria-hidden="true" />
          <span>Cancel Pending Entries ({pendingOrdersCount})</span>
        </button>

        <button
          type="button"
          disabled={openPositionsCount === 0}
          onClick={() => setConfirmEmergencyClose(true)}
          className="flex items-center justify-center gap-2 rounded-lg border border-[#ef4444]/45 bg-[#ef4444]/15 px-3 py-2.5 font-semibold text-[#fca5a5] transition-colors hover:bg-[#ef4444]/25 disabled:opacity-45"
        >
          <AlertTriangle className="h-4 w-4 text-[#ef4444]" aria-hidden="true" />
          <span>Emergency Close Sim ({openPositionsCount})</span>
        </button>

        <button
          type="button"
          onClick={onVerifySimulatedExposure}
          className="flex items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2.5 font-semibold text-slate-200 transition-colors hover:border-[#9fe870]/45"
        >
          <CheckCircle2 className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />
          <span>Verify Simulated Exposure</span>
        </button>

        <button
          type="button"
          onClick={onToggleLockDeployment}
          className={`flex items-center justify-center gap-2 rounded-lg border px-3 py-2.5 font-semibold transition-colors ${
            deploymentLocked
              ? 'border-[#ef4444]/45 bg-[#ef4444]/20 text-[#fca5a5]'
              : 'border-[#252c38] bg-[#13171e] text-slate-200 hover:border-amber-500/40'
          }`}
        >
          <Lock className="h-4 w-4 text-amber-400" aria-hidden="true" />
          <span>
            {deploymentLocked
              ? 'Deployment Locked (Unlock)'
              : 'Lock Deployment Pending Review'}
          </span>
        </button>
      </div>

      {exposureSummaryText && (
        <div className="mt-3 flex items-center gap-2 rounded-lg border border-[#9fe870]/30 bg-[#9fe870]/10 px-3 py-2 text-xs text-[#9fe870]">
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          <span>{exposureSummaryText}</span>
        </div>
      )}

      {confirmEmergencyClose && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="emergency-close-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-[#ef4444]/45 bg-[#13171e] p-5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2">
                <AlertTriangle className="h-5 w-5 text-[#ef4444]" />
                <h3
                  id="emergency-close-title"
                  className="text-sm font-semibold text-slate-100"
                >
                  Confirm Emergency Close Simulation
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setConfirmEmergencyClose(false)}
                aria-label="Close modal"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <p className="mt-3 text-xs leading-relaxed text-slate-300">
              This will clear all {openPositionsCount} simulated open positions and pause active registry entries in the frontend state.
            </p>
            <p className="mt-2 rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-2.5 py-1.5 text-[11px] text-[#fca5a5]">
              Simulated UI action only — no real exchange orders or API calls will be made.
            </p>

            <div className="mt-5 flex justify-end gap-2 text-xs">
              <button
                type="button"
                onClick={() => setConfirmEmergencyClose(false)}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  setConfirmEmergencyClose(false)
                  onEmergencyCloseSimulation()
                }}
                className="rounded-lg bg-[#ef4444] px-3.5 py-2 font-semibold text-white hover:bg-[#dc2626]"
              >
                Confirm Simulated Close All
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}
