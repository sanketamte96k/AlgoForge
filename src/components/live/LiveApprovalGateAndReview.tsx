import { Lock, Send, ShieldCheck } from 'lucide-react'
import { INITIAL_LIVE_ELIGIBILITY_MAP } from '../../services/mockLiveTradingData'
import type { RiskProfileName } from '../../types/backtesting'
import type {
  LiveDeploymentReviewDraft,
  LiveDirection,
  LiveInstrument,
  LiveTimeframe,
} from '../../types/liveTrading'
import { formatCurrency } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { ValidationStatusBadge } from '../validation/ValidationStatusBadge'

interface LiveApprovalGateAndReviewProps {
  draft: LiveDeploymentReviewDraft
  deploymentLocked: boolean
  onChangeDraft: (next: LiveDeploymentReviewDraft, riskChanged?: boolean) => void
  onSubmitForReview: () => void
}

const CANDIDATE_STRATEGIES = [
  {
    strategyId: 'strat-btc-momentum',
    strategyName: 'BTC Trend Momentum',
    immutableVersion: 'v2.4.0',
    versionHash: 'sha256:9f4c21a8',
    instrument: 'BTC' as LiveInstrument,
    direction: 'Both' as LiveDirection,
    timeframe: '1h' as LiveTimeframe,
    paperSummary: {
      daysCompleted: 64,
      tradesCount: 68,
      netPnl: 2840.5,
      winRatePct: 61.8,
      sharpeRatio: 2.18,
    },
  },
  {
    strategyId: 'strat-eth-meanrev',
    strategyName: 'ETH Mean Reversion',
    immutableVersion: 'v1.8.2',
    versionHash: 'sha256:4b81e70d',
    instrument: 'ETH' as LiveInstrument,
    direction: 'Both' as LiveDirection,
    timeframe: '15m' as LiveTimeframe,
    paperSummary: {
      daysCompleted: 62,
      tradesCount: 54,
      netPnl: 1412.8,
      winRatePct: 58.9,
      sharpeRatio: 1.74,
    },
  },
  {
    strategyId: 'strat-paxg-guard',
    strategyName: 'PAXG Volatility Guard',
    immutableVersion: 'v1.3.1',
    versionHash: 'sha256:7c22d19e',
    instrument: 'PAXG' as LiveInstrument,
    direction: 'Long' as LiveDirection,
    timeframe: '4h' as LiveTimeframe,
    paperSummary: {
      daysCompleted: 41,
      tradesCount: 20,
      netPnl: 890.4,
      winRatePct: 65.0,
      sharpeRatio: 2.21,
    },
  },
]

const TIMEFRAMES: LiveTimeframe[] = ['1m', '5m', '15m', '1h', '4h', '1D']

export function LiveApprovalGateAndReview({
  draft,
  deploymentLocked,
  onChangeDraft,
  onSubmitForReview,
}: LiveApprovalGateAndReviewProps) {
  const eligibilityChecks =
    INITIAL_LIVE_ELIGIBILITY_MAP[draft.strategyId] ??
    INITIAL_LIVE_ELIGIBILITY_MAP['strat-btc-momentum']

  const handleCandidateSelect = (strategyId: string) => {
    const found = CANDIDATE_STRATEGIES.find((c) => c.strategyId === strategyId)
    if (!found) return
    onChangeDraft({
      ...draft,
      strategyId: found.strategyId,
      strategyName: found.strategyName,
      immutableVersion: found.immutableVersion,
      versionHash: found.versionHash,
      instrument: found.instrument,
      direction: found.direction,
      timeframe: found.timeframe,
      paperSummary: found.paperSummary,
    })
  }

  return (
    <section className="grid gap-4 xl:grid-cols-12">
      {/* 3. Live Deployment Approval Gate */}
      <ChartCard
        title="Live Deployment Approval Gate"
        subtitle="Strict pre-deployment eligibility checklist (no automatic approval or activation)"
        badge="SIMULATED DEMO DATA"
        className="xl:col-span-5"
        action={
          <span className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-medium text-slate-300">
            <ShieldCheck className="h-3 w-3 text-[#9fe870]" />
            6 Gate Checks
          </span>
        }
      >
        <ul className="space-y-2.5 text-xs">
          {eligibilityChecks.map((check) => (
            <li
              key={check.id}
              className="flex items-start justify-between gap-3 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2.5"
            >
              <div>
                <p className="font-semibold text-slate-100">{check.requirement}</p>
                <p className="mt-0.5 text-[11px] text-slate-400">{check.detail}</p>
              </div>
              <ValidationStatusBadge status={check.status} />
            </li>
          ))}
        </ul>

        <p className="mt-3 text-[11px] text-slate-500">
          Passing simulated paper checks never authorizes live capital automatically; explicit manual administrator approval is mandatory.
        </p>
      </ChartCard>

      {/* 4. Deployment Review Panel */}
      <ChartCard
        title="Deployment Review Submission"
        subtitle="Prepare simulated deployment dossier for manual review (never activates live trading)"
        badge="SIMULATED DEMO DATA"
        className="xl:col-span-7"
      >
        <div className="space-y-4 text-xs">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <label className="space-y-1 sm:col-span-2">
              <span className="font-medium text-slate-300">
                Strategy & Immutable Version
              </span>
              <select
                value={draft.strategyId}
                onChange={(e) => handleCandidateSelect(e.target.value)}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                {CANDIDATE_STRATEGIES.map((c) => (
                  <option key={c.strategyId} value={c.strategyId}>
                    {c.strategyName} ({c.immutableVersion})
                  </option>
                ))}
              </select>
              <div className="flex items-center gap-1.5 pt-0.5 font-mono text-[10px] text-slate-500">
                <Lock className="h-3 w-3 text-[#9fe870]" />
                <span>{draft.versionHash}</span>
              </div>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Instrument</span>
              <select
                value={draft.instrument}
                onChange={(e) =>
                  onChangeDraft({
                    ...draft,
                    instrument: e.target.value as LiveInstrument,
                  })
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="BTC">BTC</option>
                <option value="ETH">ETH</option>
                <option value="PAXG">PAXG</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Direction / TF</span>
              <div className="grid grid-cols-2 gap-1.5">
                <select
                  aria-label="Deployment direction"
                  value={draft.direction}
                  onChange={(e) =>
                    onChangeDraft({
                      ...draft,
                      direction: e.target.value as LiveDirection,
                    })
                  }
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
                >
                  <option value="Both">Both</option>
                  <option value="Long">Long</option>
                  <option value="Short">Short</option>
                </select>
                <select
                  aria-label="Deployment timeframe"
                  value={draft.timeframe}
                  onChange={(e) =>
                    onChangeDraft({
                      ...draft,
                      timeframe: e.target.value as LiveTimeframe,
                    })
                  }
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                >
                  {TIMEFRAMES.map((tf) => (
                    <option key={tf} value={tf}>
                      {tf}
                    </option>
                  ))}
                </select>
              </div>
            </label>
          </div>

          {/* Paper Trading Performance Summary */}
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <div className="flex items-center justify-between text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              <span>Paper Trading Summary (SIMULATED DEMO DATA)</span>
              <span>{draft.paperSummary.daysCompleted} simulated days</span>
            </div>
            <dl className="mt-2 grid grid-cols-2 gap-3 sm:grid-cols-4">
              <div>
                <dt className="text-[11px] text-slate-500">Paper Net P&L</dt>
                <dd className="tabular-nums font-semibold text-[#4ade80]">
                  {formatCurrency(draft.paperSummary.netPnl, true)}
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Paper Trades</dt>
                <dd className="tabular-nums font-semibold text-slate-100">
                  {draft.paperSummary.tradesCount}
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Win Rate</dt>
                <dd className="tabular-nums font-semibold text-slate-100">
                  {draft.paperSummary.winRatePct.toFixed(1)}%
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Sharpe Ratio</dt>
                <dd className="tabular-nums font-semibold text-slate-100">
                  {draft.paperSummary.sharpeRatio.toFixed(2)}
                </dd>
              </div>
            </dl>
          </div>

          {/* Proposed Allocation, Risk Profile & Stop Config */}
          <div className="grid gap-3 sm:grid-cols-3">
            <label className="space-y-1">
              <span className="font-medium text-slate-300">
                Proposed Capital Allocation ($)
              </span>
              <input
                type="number"
                min={1000}
                step={1000}
                value={draft.proposedCapitalUsd}
                onChange={(e) =>
                  onChangeDraft(
                    {
                      ...draft,
                      proposedCapitalUsd: Math.max(0, Number(e.target.value)),
                    },
                    true,
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Risk Profile</span>
              <select
                value={draft.riskProfile}
                onChange={(e) =>
                  onChangeDraft(
                    {
                      ...draft,
                      riskProfile: e.target.value as RiskProfileName,
                    },
                    true,
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="Conservative">Conservative</option>
                <option value="Balanced">Balanced</option>
                <option value="Aggressive">Aggressive</option>
                <option value="Custom">Custom</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">
                Protective Stop Configuration
              </span>
              <input
                type="text"
                value={draft.protectiveStopConfig}
                onChange={(e) =>
                  onChangeDraft(
                    { ...draft, protectiveStopConfig: e.target.value },
                    true,
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
          </div>

          <label className="block space-y-1">
            <span className="font-medium text-slate-300">Approval Notes</span>
            <textarea
              rows={2}
              value={draft.approvalNotes}
              onChange={(e) =>
                onChangeDraft({ ...draft, approvalNotes: e.target.value })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>

          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] pt-3">
            <span className="text-[11px] text-slate-500">
              {deploymentLocked
                ? 'Deployment submissions locked by Emergency Safety Control.'
                : 'Submitting queues a simulated review entry only — never activates trading.'}
            </span>
            <button
              type="button"
              disabled={deploymentLocked}
              onClick={onSubmitForReview}
              className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-4 py-2 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-45"
            >
              <Send className="h-3.5 w-3.5" aria-hidden="true" />
              Submit for Manual Review (Simulated)
            </button>
          </div>
        </div>
      </ChartCard>
    </section>
  )
}
