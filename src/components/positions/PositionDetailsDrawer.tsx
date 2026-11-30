import { AnimatePresence, motion } from 'framer-motion'
import { ExternalLink, LogOut, MinusCircle, Shield, Sliders, X } from 'lucide-react'
import type { ManagedPosition } from '../../types/positions'
import { formatCurrency } from '../../utils/formatters'
import { NetPnlChart } from '../NetPnlChart'

interface PositionDetailsDrawerProps {
  position: ManagedPosition | null
  onClose: () => void
  onRequestUpdateStop: (position: ManagedPosition) => void
  onRequestReduce: (position: ManagedPosition) => void
  onRequestManualExit: (position: ManagedPosition) => void
  onViewStrategy: () => void
}

export function PositionDetailsDrawer({
  position,
  onClose,
  onRequestUpdateStop,
  onRequestReduce,
  onRequestManualExit,
  onViewStrategy,
}: PositionDetailsDrawerProps) {
  return (
    <AnimatePresence>
      {position && (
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
            aria-label={`Position details for ${position.id}`}
            initial={{ x: 480 }}
            animate={{ x: 0 }}
            exit={{ x: 480 }}
            transition={{ duration: 0.2, ease: 'easeOut' }}
            className="relative z-10 flex h-full w-full max-w-xl flex-col border-l border-[#252c38] bg-[#11151b] shadow-2xl"
          >
            {/* Header */}
            <div className="flex items-center justify-between border-b border-[#252c38] px-5 py-4">
              <div>
                <div className="flex items-center gap-2">
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {position.id} • {position.pair}
                  </span>
                  <span className="rounded border border-[#9fe870]/30 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase text-[#9fe870]">
                    SIMULATED DEMO DATA
                  </span>
                </div>
                <p className="mt-0.5 text-xs text-slate-400">
                  {position.tradingMode} • {position.direction} • {position.status}
                </p>
              </div>
              <button
                type="button"
                onClick={onClose}
                aria-label="Close position details drawer"
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-1.5 text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            {/* Body */}
            <div className="flex-1 space-y-5 overflow-y-auto p-5 text-xs">
              {/* Cumulative Net P&L Graph for Selected Position */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                <div className="mb-2 flex items-center justify-between">
                  <h3 className="font-semibold uppercase tracking-wider text-slate-300">
                    Position Cumulative Net P&L
                  </h3>
                  <span className="text-[10px] uppercase text-slate-500">
                    SIMULATED DEMO DATA
                  </span>
                </div>
                <NetPnlChart
                  data={position.netPnlCurve.map((pt) => ({
                    date: pt.step,
                    netPnl: pt.netPnl,
                  }))}
                  strokeColor={
                    position.unrealizedNetPnl >= 0 ? '#9fe870' : '#ef4444'
                  }
                  heightClassName="h-44"
                  tooltipLabel={`${position.id} Net P&L (Demo)`}
                />
              </div>

              {/* Entry Details & Current Valuation */}
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 space-y-2">
                  <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                    Entry Details
                  </h4>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Entry Price</span>
                    <span className="font-mono text-slate-100">
                      {formatCurrency(position.entryPrice)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Quantity</span>
                    <span className="tabular-nums text-slate-100">
                      {position.quantity} {position.quantityUnit}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Open Time</span>
                    <span className="font-mono text-slate-300">
                      {position.openTime}
                    </span>
                  </div>
                </div>

                <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 space-y-2">
                  <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                    Current Simulated Valuation
                  </h4>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Simulated Price</span>
                    <span className="font-mono text-slate-100">
                      {formatCurrency(position.currentSimulatedPrice)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Notional Exposure</span>
                    <span className="font-mono text-slate-100">
                      {formatCurrency(position.notionalExposureUsd)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Initial Margin / Lev.</span>
                    <span className="font-mono text-slate-200">
                      {formatCurrency(position.initialMarginUsd)} ({position.leverage.toFixed(1)}x)
                    </span>
                  </div>
                </div>
              </div>

              {/* Gross & Net P&L + Fees, Funding & Slippage */}
              <div className="grid gap-3 sm:grid-cols-2">
                <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 space-y-2">
                  <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                    Gross & Net P&L Breakdown
                  </h4>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Unrealized Gross P&L</span>
                    <span
                      className={`tabular-nums font-semibold ${
                        position.unrealizedGrossPnl >= 0
                          ? 'text-[#4ade80]'
                          : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(position.unrealizedGrossPnl, true)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Total Costs</span>
                    <span className="tabular-nums text-[#f87171]">
                      -{formatCurrency(position.feesAndFundingUsd)}
                    </span>
                  </div>
                  <div className="flex justify-between border-t border-[#252c38] pt-2">
                    <span className="font-medium text-slate-200">Unrealized Net P&L</span>
                    <span
                      className={`tabular-nums font-semibold ${
                        position.unrealizedNetPnl >= 0
                          ? 'text-[#4ade80]'
                          : 'text-[#f87171]'
                      }`}
                    >
                      {formatCurrency(position.unrealizedNetPnl, true)}
                    </span>
                  </div>
                </div>

                <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 space-y-2">
                  <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                    Fees, Funding & Slippage
                  </h4>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Trading Fees</span>
                    <span className="tabular-nums text-slate-200">
                      -{formatCurrency(position.feesUsd)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Funding Accrual</span>
                    <span className="tabular-nums text-slate-200">
                      {formatCurrency(-position.fundingUsd, true)}
                    </span>
                  </div>
                  <div className="flex justify-between">
                    <span className="text-slate-400">Est. Slippage</span>
                    <span className="tabular-nums text-slate-200">
                      -{formatCurrency(position.slippageUsd)}
                    </span>
                  </div>
                </div>
              </div>

              {/* Risk Allocation, Protective Stop & Strategy Attribution */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5 space-y-2.5">
                <div className="flex items-center gap-2 font-semibold uppercase tracking-wider text-slate-400">
                  <Shield className="h-3.5 w-3.5 text-[#9fe870]" />
                  <span>Protective Stop, Risk & Strategy Attribution</span>
                </div>
                <dl className="grid gap-2.5 sm:grid-cols-2">
                  <div>
                    <dt className="text-[11px] text-slate-500">Protective Stop</dt>
                    <dd className="font-mono font-semibold text-amber-300">
                      {formatCurrency(position.protectiveStop)} (
                      {position.stopDistancePct.toFixed(2)}% away)
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Risk Allocation</dt>
                    <dd className="tabular-nums font-semibold text-slate-100">
                      {position.riskAllocationPct.toFixed(2)}% of demo portfolio
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Strategy Attribution</dt>
                    <dd className="font-semibold text-slate-100">
                      {position.strategyName} ({position.strategyVersion})
                    </dd>
                  </div>
                  <div>
                    <dt className="text-[11px] text-slate-500">Stop Policy</dt>
                    <dd className="text-slate-300">
                      Protective stops are never loosened automatically.
                    </dd>
                  </div>
                </dl>
              </div>

              {/* Position Event History */}
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-3.5">
                <h4 className="font-semibold uppercase tracking-wider text-slate-400">
                  Position Event History
                </h4>
                <ul className="mt-2.5 space-y-2">
                  {position.eventHistory.map((ev) => (
                    <li
                      key={ev.id}
                      className="rounded-lg border border-[#252c38] bg-[#181d26] p-2.5"
                    >
                      <div className="flex items-center justify-between">
                        <span className="font-semibold text-slate-200">
                          {ev.action}
                        </span>
                        <span className="font-mono text-[10px] text-slate-500">
                          {ev.timestamp}
                        </span>
                      </div>
                      <p className="mt-1 text-slate-400">{ev.detail}</p>
                    </li>
                  ))}
                </ul>
              </div>
            </div>

            {/* Footer Actions */}
            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] bg-[#13171e] px-5 py-3 text-xs">
              <button
                type="button"
                onClick={onViewStrategy}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-slate-200 hover:text-white"
              >
                <ExternalLink className="h-3.5 w-3.5 text-[#9fe870]" />
                View Strategy
              </button>

              {position.status !== 'Closed' && (
                <div className="flex flex-wrap items-center gap-2">
                  <button
                    type="button"
                    onClick={() => onRequestUpdateStop(position)}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-slate-200 hover:text-white"
                  >
                    <Sliders className="h-3.5 w-3.5" />
                    Update Stop
                  </button>
                  <button
                    type="button"
                    onClick={() => onRequestReduce(position)}
                    className="inline-flex items-center gap-1 rounded-lg border border-amber-500/35 bg-amber-500/10 px-3 py-1.5 text-amber-200 hover:bg-amber-500/20"
                  >
                    <MinusCircle className="h-3.5 w-3.5" />
                    Reduce
                  </button>
                  <button
                    type="button"
                    onClick={() => onRequestManualExit(position)}
                    className="inline-flex items-center gap-1 rounded-lg bg-[#ef4444] px-3 py-1.5 font-semibold text-white hover:bg-[#dc2626]"
                  >
                    <LogOut className="h-3.5 w-3.5" />
                    Manual Exit
                  </button>
                </div>
              )}
            </div>
          </motion.aside>
        </div>
      )}
    </AnimatePresence>
  )
}
