import { AlertTriangle, Eye, LogOut, Sliders, X } from 'lucide-react'
import { Fragment, useState } from 'react'
import type { PaperPosition } from '../../types/paperTrading'
import { formatCurrency } from '../../utils/formatters'

interface OpenPaperPositionsTableProps {
  positions: PaperPosition[]
  onAdjustStop: (positionId: string, newStop: number) => void
  onManualExit: (positionId: string) => void
}

export function OpenPaperPositionsTable({
  positions,
  onAdjustStop,
  onManualExit,
}: OpenPaperPositionsTableProps) {
  const [viewingId, setViewingId] = useState<string | null>(null)
  const [editingStopId, setEditingStopId] = useState<string | null>(null)
  const [stopDraft, setStopDraft] = useState<string>('')
  const [confirmExitPos, setConfirmExitPos] = useState<PaperPosition | null>(
    null,
  )

  const openAdjustStop = (pos: PaperPosition) => {
    setEditingStopId(pos.id)
    setStopDraft(String(pos.protectiveStop))
  }

  const saveStop = (positionId: string) => {
    const parsed = Number(stopDraft)
    if (!Number.isFinite(parsed) || parsed <= 0) return
    onAdjustStop(positionId, parsed)
    setEditingStopId(null)
  }

  return (
    <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Open Paper Positions
          </h2>
          <p className="text-xs text-slate-400">
            Simulated open positions with protective stop editing and confirmed manual exits.
          </p>
        </div>
        <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
          SIMULATED DEMO DATA • {positions.length} open
        </span>
      </div>

      <div className="overflow-x-auto">
        <table className="w-full min-w-[1160px] text-left text-xs">
          <thead>
            <tr className="border-b border-[#252c38] bg-[#11151b] text-[10px] font-semibold uppercase tracking-wider text-slate-500">
              <th className="py-3 pl-4 pr-2">Strategy</th>
              <th className="px-2 py-3">Instrument</th>
              <th className="px-2 py-3">Dir.</th>
              <th className="px-2 py-3 text-right">Entry Price</th>
              <th className="px-2 py-3 text-right">Sim Price</th>
              <th className="px-2 py-3 text-right">Quantity</th>
              <th className="px-2 py-3 text-right">Lev.</th>
              <th className="px-2 py-3 text-right">Gross P&L</th>
              <th className="px-2 py-3 text-right">Fees & Fund.</th>
              <th className="px-2 py-3 text-right">Net P&L</th>
              <th className="px-2 py-3 text-right">Protective Stop</th>
              <th className="px-2 py-3">Entry Time</th>
              <th className="py-3 pl-2 pr-4 text-right">Actions</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-[#202733]">
            {positions.length === 0 ? (
              <tr>
                <td colSpan={13} className="py-8 text-center text-slate-400">
                  No open simulated paper positions.
                </td>
              </tr>
            ) : (
              positions.map((pos) => {
                const isViewing = viewingId === pos.id
                const isEditingStop = editingStopId === pos.id

                return (
                  <Fragment key={pos.id}>
                    <tr className="hover:bg-[#181d26]/65">
                      <td className="py-3 pl-4 pr-2 font-medium text-slate-100">
                        {pos.strategyName}
                      </td>
                      <td className="px-2 py-3 font-mono text-slate-200">
                        {pos.pair}
                      </td>
                      <td className="px-2 py-3">
                        <span
                          className={`inline-flex rounded border px-1.5 py-0.5 text-[10px] font-semibold ${
                            pos.direction === 'LONG'
                              ? 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
                              : 'border-[#ef4444]/30 bg-[#ef4444]/10 text-[#f87171]'
                          }`}
                        >
                          {pos.direction}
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
                          pos.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                        }`}
                      >
                        {formatCurrency(pos.netPnl, true)}
                      </td>
                      <td className="tabular-nums px-2 py-3 text-right font-mono text-amber-300">
                        {isEditingStop ? (
                          <div className="inline-flex items-center gap-1">
                            <input
                              type="number"
                              step="0.5"
                              value={stopDraft}
                              onChange={(e) => setStopDraft(e.target.value)}
                              aria-label="New protective stop price"
                              className="w-24 rounded border border-[#9fe870] bg-[#0b0d10] px-1.5 py-0.5 text-right text-xs text-slate-100 outline-none"
                            />
                            <button
                              type="button"
                              onClick={() => saveStop(pos.id)}
                              className="rounded bg-[#9fe870] px-1.5 py-0.5 text-[10px] font-semibold text-[#0b0d10]"
                            >
                              Save
                            </button>
                            <button
                              type="button"
                              onClick={() => setEditingStopId(null)}
                              className="rounded border border-[#252c38] px-1 py-0.5 text-[10px] text-slate-400"
                            >
                              ×
                            </button>
                          </div>
                        ) : (
                          formatCurrency(pos.protectiveStop)
                        )}
                      </td>
                      <td className="tabular-nums px-2 py-3 font-mono text-[11px] text-slate-400">
                        {pos.entryTime}
                      </td>
                      <td className="py-3 pl-2 pr-4 text-right">
                        <div className="inline-flex items-center justify-end gap-1">
                          <button
                            type="button"
                            onClick={() =>
                              setViewingId((prev) =>
                                prev === pos.id ? null : pos.id,
                              )
                            }
                            title="View position details"
                            aria-label={`View ${pos.pair}`}
                            className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 text-[11px] text-slate-200 hover:border-[#323c4c]"
                          >
                            <Eye className="h-3 w-3 text-[#9fe870]" />
                            View
                          </button>

                          <button
                            type="button"
                            onClick={() => openAdjustStop(pos)}
                            title="Adjust protective stop (simulated)"
                            aria-label={`Adjust protective stop for ${pos.pair}`}
                            className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 text-[11px] text-slate-300 hover:border-[#323c4c]"
                          >
                            <Sliders className="h-3 w-3" />
                            Stop
                          </button>

                          <button
                            type="button"
                            onClick={() => setConfirmExitPos(pos)}
                            title="Manually exit paper position"
                            aria-label={`Manually exit ${pos.pair}`}
                            className="inline-flex h-7 items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                          >
                            <LogOut className="h-3 w-3" />
                            Exit
                          </button>
                        </div>
                      </td>
                    </tr>

                    {isViewing && (
                      <tr>
                        <td
                          colSpan={13}
                          className="border-t border-[#252c38] bg-[#0f1319] p-4"
                        >
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <span className="text-xs font-semibold text-slate-100">
                              Simulated Position Details — {pos.pair} ({pos.strategyName})
                            </span>
                            <button
                              type="button"
                              onClick={() => setViewingId(null)}
                              className="text-xs text-slate-400 hover:text-white"
                            >
                              Close
                            </button>
                          </div>
                          <dl className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
                            <div className="rounded-lg border border-[#252c38] bg-[#13171e] p-2.5">
                              <dt className="text-[11px] text-slate-500">
                                Used Margin
                              </dt>
                              <dd className="tabular-nums mt-0.5 font-semibold text-slate-100">
                                {formatCurrency(pos.usedMarginUsd)}
                              </dd>
                            </div>
                            <div className="rounded-lg border border-[#252c38] bg-[#13171e] p-2.5">
                              <dt className="text-[11px] text-slate-500">
                                Distance to Protective Stop
                              </dt>
                              <dd className="tabular-nums mt-0.5 font-mono font-semibold text-amber-300">
                                {(
                                  (Math.abs(
                                    pos.currentSimulatedPrice - pos.protectiveStop,
                                  ) /
                                    pos.currentSimulatedPrice) *
                                  100
                                ).toFixed(2)}
                                %
                              </dd>
                            </div>
                            <div className="rounded-lg border border-[#252c38] bg-[#13171e] p-2.5">
                              <dt className="text-[11px] text-slate-500">
                                Estimated Fees & Funding
                              </dt>
                              <dd className="tabular-nums mt-0.5 font-semibold text-[#f87171]">
                                -{formatCurrency(pos.feesAndFundingUsd)}
                              </dd>
                            </div>
                            <div className="rounded-lg border border-[#252c38] bg-[#13171e] p-2.5">
                              <dt className="text-[11px] text-slate-500">
                                Status
                              </dt>
                              <dd className="mt-0.5 font-semibold text-[#9fe870]">
                                Simulated Paper Position (DEMO DATA)
                              </dd>
                            </div>
                          </dl>
                        </td>
                      </tr>
                    )}
                  </Fragment>
                )
              })
            )}
          </tbody>
        </table>
      </div>

      {/* Confirmation Modal Before Manual Exit */}
      {confirmExitPos && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="confirm-paper-exit-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
        >
          <div className="w-full max-w-md rounded-2xl border border-[#252c38] bg-[#13171e] p-5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <div className="flex items-center gap-2.5">
                <AlertTriangle className="h-5 w-5 text-amber-400" />
                <h3
                  id="confirm-paper-exit-title"
                  className="text-sm font-semibold text-slate-100"
                >
                  Confirm Simulated Manual Exit
                </h3>
              </div>
              <button
                type="button"
                onClick={() => setConfirmExitPos(null)}
                aria-label="Close exit confirmation"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <p className="mt-3 text-xs leading-relaxed text-slate-300">
              You are about to manually close the simulated paper position{' '}
              <strong className="font-mono text-slate-100">
                {confirmExitPos.pair} ({confirmExitPos.direction}{' '}
                {confirmExitPos.quantity} {confirmExitPos.quantityUnit})
              </strong>{' '}
              at simulated mark price{' '}
              <strong className="font-mono text-slate-100">
                {formatCurrency(confirmExitPos.currentSimulatedPrice)}
              </strong>
              . Estimated net P&L impact:{' '}
              <strong
                className={
                  confirmExitPos.netPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                }
              >
                {formatCurrency(confirmExitPos.netPnl, true)}
              </strong>
              .
            </p>
            <p className="mt-2 text-[11px] text-slate-500">
              SIMULATED DEMO DATA: No real exchange order will be sent.
            </p>

            <div className="mt-5 flex justify-end gap-2 text-xs">
              <button
                type="button"
                onClick={() => setConfirmExitPos(null)}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 font-medium text-slate-300 hover:text-white"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onManualExit(confirmExitPos.id)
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
    </section>
  )
}
