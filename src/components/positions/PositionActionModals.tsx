import { AlertTriangle, X } from 'lucide-react'
import { useState } from 'react'
import type { ManagedPosition } from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'

export type PositionModalState =
  | { type: 'none' }
  | { type: 'stop'; position: ManagedPosition }
  | { type: 'reduce'; position: ManagedPosition }
  | { type: 'exit'; position: ManagedPosition }

interface PositionActionModalsProps {
  modal: PositionModalState
  onClose: () => void
  onConfirmStop: (positionId: string, newStop: number) => void
  onConfirmReduce: (positionId: string, pct: 25 | 50 | 75) => void
  onConfirmExit: (positionId: string) => void
}

export function PositionActionModals({
  modal,
  onClose,
  onConfirmStop,
  onConfirmReduce,
  onConfirmExit,
}: PositionActionModalsProps) {
  const [stopInput, setStopInput] = useState(
    modal.type === 'stop' ? String(modal.position.protectiveStop) : '',
  )
  const [stopError, setStopError] = useState<string | null>(null)
  const [reducePct, setReducePct] = useState<25 | 50 | 75>(50)

  if (modal.type === 'none') return null

  const { position } = modal

  const handleStopSave = () => {
    const val = Number(stopInput)
    if (!Number.isFinite(val) || val <= 0) {
      setStopError('Enter a valid positive stop price.')
      return
    }

    const isLoosening =
      position.direction === 'Long'
        ? val < position.protectiveStop
        : val > position.protectiveStop

    if (isLoosening) {
      const comparator = position.direction === 'Long' ? '>=' : '<='
      setStopError(
        `Safety rule: protective stops cannot be loosened (${position.direction} stop must remain ${comparator} ${formatCurrency(position.protectiveStop)}).`,
      )
      return
    }

    onConfirmStop(position.id, val)
    onClose()
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-label="Position simulated action dialog"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
    >
      <div className="w-full max-w-md rounded-2xl border border-[#252c38] bg-[#13171e] p-5 shadow-2xl">
        <div className="flex items-start justify-between gap-3">
          <div className="flex items-center gap-2">
            <AlertTriangle className="h-5 w-5 text-amber-400" aria-hidden="true" />
            <h3 className="text-sm font-semibold text-slate-100">
              {modal.type === 'stop'
                ? `Update Protective Stop — ${position.id}`
                : modal.type === 'reduce'
                  ? `Reduce Simulated Position — ${position.id}`
                  : `Confirm Simulated Manual Exit — ${position.id}`}
            </h3>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="text-slate-400 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <p className="mt-2 text-xs text-slate-400">
          {position.pair} • {position.direction} {position.quantity}{' '}
          {position.quantityUnit} • {position.tradingMode} (SIMULATED DEMO DATA)
        </p>

        {modal.type === 'stop' && (
          <div className="mt-4 space-y-3 text-xs">
            <div className="flex justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2">
              <span className="text-slate-400">Current Stop</span>
              <span className="font-mono font-semibold text-amber-300">
                {formatCurrency(position.protectiveStop)}
              </span>
            </div>

            <label className="block space-y-1">
              <span className="font-medium text-slate-300">
                New Protective Stop ($)
              </span>
              <input
                type="number"
                step="0.5"
                value={stopInput}
                onChange={(e) => {
                  setStopInput(e.target.value)
                  setStopError(null)
                }}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            {stopError && (
              <p className="rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2.5 py-1.5 text-[11px] text-[#fca5a5]">
                {stopError}
              </p>
            )}

            <p className="text-[11px] text-slate-500">
              Tightening stops only — simulated UI never loosens stops automatically.
            </p>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={onClose}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={handleStopSave}
                className="rounded-lg bg-[#9fe870] px-3.5 py-2 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                Update Stop (Sim)
              </button>
            </div>
          </div>
        )}

        {modal.type === 'reduce' && (
          <div className="mt-4 space-y-3 text-xs">
            <p className="text-slate-300">
              Select simulated percentage to trim from this position:
            </p>
            <div className="grid grid-cols-3 gap-2">
              {([25, 50, 75] as const).map((pct) => (
                <button
                  key={pct}
                  type="button"
                  onClick={() => setReducePct(pct)}
                  className={`rounded-lg border py-2 font-semibold transition-colors ${
                    reducePct === pct
                      ? 'border-[#9fe870]/45 bg-[#9fe870]/15 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#181d26] text-slate-300'
                  }`}
                >
                  {pct}%
                </button>
              ))}
            </div>
            <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3 space-y-1">
              <div className="flex justify-between">
                <span className="text-slate-400">Trim Size</span>
                <span className="tabular-nums font-mono text-slate-100">
                  {Number(((position.quantity * reducePct) / 100).toFixed(3))}{' '}
                  {position.quantityUnit}
                </span>
              </div>
              <div className="flex justify-between">
                <span className="text-slate-400">Est. Realized Net P&L</span>
                <span
                  className={`tabular-nums font-semibold ${
                    position.unrealizedNetPnl >= 0
                      ? 'text-[#4ade80]'
                      : 'text-[#f87171]'
                  }`}
                >
                  {formatCurrency((position.unrealizedNetPnl * reducePct) / 100, true)}
                </span>
              </div>
            </div>
            <p className="text-[11px] text-slate-500">
              Simulated UI action only — no real exchange order is executed.
            </p>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={onClose}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onConfirmReduce(position.id, reducePct)
                  onClose()
                }}
                className="rounded-lg bg-amber-500 px-3.5 py-2 font-semibold text-[#0b0d10] hover:bg-amber-400"
              >
                Confirm {reducePct}% Reduction
              </button>
            </div>
          </div>
        )}

        {modal.type === 'exit' && (
          <div className="mt-4 space-y-3 text-xs">
            <p className="leading-relaxed text-slate-300">
              Close simulated position{' '}
              <strong className="font-mono text-slate-100">
                {position.pair} ({position.quantity} {position.quantityUnit})
              </strong>{' '}
              at simulated mark{' '}
              <strong className="font-mono text-slate-100">
                {formatCurrency(position.currentSimulatedPrice)}
              </strong>{' '}
              with estimated Net P&L{' '}
              <strong
                className={
                  position.unrealizedNetPnl >= 0
                    ? 'text-[#4ade80]'
                    : 'text-[#f87171]'
                }
              >
                {formatCurrency(position.unrealizedNetPnl, true)}
              </strong>
              .
            </p>
            <p className="rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-2.5 py-1.5 text-[11px] text-[#fca5a5]">
              Simulated UI action only — no real exchange order will be sent.
            </p>

            <div className="flex justify-end gap-2 pt-2">
              <button
                type="button"
                onClick={onClose}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onConfirmExit(position.id)
                  onClose()
                }}
                className="rounded-lg bg-[#ef4444] px-3.5 py-2 font-semibold text-white hover:bg-[#dc2626]"
              >
                Confirm Simulated Exit
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
