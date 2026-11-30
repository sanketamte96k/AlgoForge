import { ArrowRight, CheckCircle2, Lock, ShieldAlert } from 'lucide-react'
import { useState } from 'react'
import type { ReviewStatus, ValidationResultStatus } from '../../types/validation'

interface LifecycleSafetyPanelProps {
  strategyLabel: string
  overallResult: ValidationResultStatus
  reviewStatus: ReviewStatus
  onRecordReview: (nextStatus: ReviewStatus, note: string) => void
}

const LIFECYCLE_STAGES = [
  'Development',
  'Backtesting',
  'Validation',
  'Paper Trading',
  'Manual Live Approval',
  'Live Deployment',
] as const

export function LifecycleSafetyPanel({
  strategyLabel,
  overallResult,
  reviewStatus,
  onRecordReview,
}: LifecycleSafetyPanelProps) {
  const [reviewNote, setReviewNote] = useState('')

  const handleAction = (status: ReviewStatus) => {
    const trimmed = reviewNote.trim()
    onRecordReview(
      status,
      trimmed || `Reviewer set status to "${status}" in demo sandbox.`,
    )
    setReviewNote('')
  }

  return (
    <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#252c38] pb-3.5">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              Strategy Lifecycle & Manual Approval Safety Gate
            </h2>
            <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              {reviewStatus}
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Validation does not automatically activate Paper Trading or Live Trading. Live deployment always requires separate manual approval.
          </p>
        </div>
      </div>

      {/* 6-Stage Pipeline */}
      <div className="mt-4 flex flex-wrap items-center gap-2">
        {LIFECYCLE_STAGES.map((stage, idx) => {
          const isCurrent = stage === 'Validation'
          const isLiveGate =
            stage === 'Manual Live Approval' || stage === 'Live Deployment'

          return (
            <div key={stage} className="flex items-center gap-2">
              <div
                className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium ${
                  isCurrent
                    ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                    : isLiveGate
                      ? 'border-[#ef4444]/30 bg-[#1a1316] text-slate-300'
                      : 'border-[#252c38] bg-[#181d26] text-slate-300'
                }`}
              >
                {isLiveGate && (
                  <Lock className="h-3 w-3 text-[#f87171]" aria-hidden="true" />
                )}
                {isCurrent && (
                  <CheckCircle2 className="h-3 w-3 text-[#9fe870]" aria-hidden="true" />
                )}
                <span>{stage}</span>
              </div>
              {idx < LIFECYCLE_STAGES.length - 1 && (
                <ArrowRight className="h-3.5 w-3.5 text-slate-600" aria-hidden="true" />
              )}
            </div>
          )
        })}
      </div>

      {/* Safety Notice + Manual Review Action */}
      <div className="mt-4 grid gap-4 lg:grid-cols-12">
        <div className="flex items-start gap-2.5 rounded-lg border border-amber-500/30 bg-amber-500/8 p-3 text-xs text-amber-100/90 lg:col-span-6">
          <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0 text-amber-400" aria-hidden="true" />
          <div className="space-y-1">
            <p className="font-semibold text-amber-300">
              Strict Non-Auto-Activation Policy
            </p>
            <p className="text-[11px] leading-relaxed text-amber-100/80">
              A passing validation ({strategyLabel}) never activates paper or live trading automatically. Paper sandbox queuing requires reviewer sign-off, and live deployment requires separate manual approval outside this simulated UI.
            </p>
          </div>
        </div>

        <div className="flex flex-col gap-2.5 rounded-lg border border-[#252c38] bg-[#181d26] p-3 text-xs lg:col-span-6">
          <div className="flex items-center justify-between">
            <span className="font-semibold text-slate-200">
              Manual Review Action (UI Sandbox)
            </span>
            <span className="text-[11px] text-slate-400">
              Result: <strong className="text-slate-200">{overallResult}</strong>
            </span>
          </div>

          <input
            type="text"
            value={reviewNote}
            onChange={(e) => setReviewNote(e.target.value)}
            placeholder="Optional reviewer note for audit log..."
            aria-label="Reviewer note"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />

          <div className="flex flex-wrap gap-2">
            <button
              type="button"
              disabled={overallResult !== 'PASS'}
              onClick={() => handleAction('Reviewed (Paper Eligible Demo)')}
              title={
                overallResult !== 'PASS'
                  ? 'All checks must PASS before marking Paper Eligible (Demo)'
                  : 'Record manual review for Paper Sandbox'
              }
              className="rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-45"
            >
              Approve for Paper Review (Demo)
            </button>
            <button
              type="button"
              onClick={() => handleAction('Revision Requested')}
              className="rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-3 py-1.5 font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
            >
              Request Revision
            </button>
            <button
              type="button"
              onClick={() => handleAction('Awaiting Review')}
              className="rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 font-medium text-slate-300 hover:text-white"
            >
              Hold / Reset
            </button>
          </div>
        </div>
      </div>
    </section>
  )
}
