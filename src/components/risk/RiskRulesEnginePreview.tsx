import {
  AlertTriangle,
  Lock,
  Play,
  RotateCcw,
  ShieldAlert,
  Unlock,
  WifiOff,
} from 'lucide-react'
import type {
  RiskPolicyConfig,
  RiskRuleId,
  SimulatedRuleEvent,
} from '../../types/riskCenter'
import { ChartCard } from '../ChartCard'

interface RiskRulesEnginePreviewProps {
  policy: RiskPolicyConfig
  newEntriesBlocked: boolean
  tradingLocked: boolean
  activeRuleTriggers: Record<RiskRuleId, boolean>
  ruleEvents: SimulatedRuleEvent[]
  onSimulateRule: (ruleId: RiskRuleId) => void
  onManualUnlock: () => void
  onResetSimulations: () => void
}

export function RiskRulesEnginePreview({
  policy,
  newEntriesBlocked,
  tradingLocked,
  activeRuleTriggers,
  ruleEvents,
  onSimulateRule,
  onManualUnlock,
  onResetSimulations,
}: RiskRulesEnginePreviewProps) {
  const rules: {
    id: RiskRuleId
    title: string
    thresholdLabel: string
    behaviors: string[]
    severity: 'warning' | 'danger'
  }[] = [
    {
      id: 'daily_loss',
      title: 'Daily Loss Limit',
      thresholdLabel: `-${policy.dailyLossLimitPct}% daily net P&L`,
      behaviors: [
        'Block new strategy entries.',
        'Cancel eligible pending entry orders.',
        'Do NOT automatically close existing positions.',
      ],
      severity: 'warning',
    },
    {
      id: 'emergency_loss',
      title: 'Emergency Loss Threshold',
      thresholdLabel: `-${policy.emergencyLossThresholdPct}% daily net P&L`,
      behaviors: [
        'Block new entries and cancel eligible pending entry orders.',
        'Simulate emergency closure attempts & verify remaining exposure.',
        'Lock trading pending manual intervention.',
      ],
      severity: 'danger',
    },
    {
      id: 'exposure_limit',
      title: 'Exposure Limits',
      thresholdLabel: `${policy.maxSingleInstrumentPct}% single / ${policy.combinedBtcEthPct}% BTC+ETH`,
      behaviors: [
        'Prevent new entries exceeding instrument or portfolio exposure caps.',
        'Allow risk-reducing exits and protective stop updates.',
      ],
      severity: 'warning',
    },
    {
      id: 'leverage_limit',
      title: 'Leverage Limits',
      thresholdLabel: `Max ${policy.maxLeverage.toFixed(1)}x position leverage`,
      behaviors: [
        'Warn on existing positions exceeding configured leverage.',
        'Block new entries requesting leverage above policy cap.',
      ],
      severity: 'warning',
    },
    {
      id: 'market_data_safety',
      title: 'Market Data Safety',
      thresholdLabel: 'Feed Offline / Stale > 15s (Demo)',
      behaviors: [
        'Block new strategy entries when market feed is stale or disconnected.',
        'Warn operator while keeping existing protective stop rules intact.',
      ],
      severity: 'warning',
    },
  ]

  return (
    <div className="space-y-6">
      {/* Live State Banner */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
        <div className="flex flex-wrap items-center gap-2.5">
          <span
            className={`inline-flex items-center gap-1.5 rounded border px-2.5 py-1 font-semibold ${
              tradingLocked
                ? 'border-[#ef4444]/45 bg-[#ef4444]/15 text-[#fca5a5]'
                : 'border-[#22c55e]/30 bg-[#22c55e]/10 text-[#4ade80]'
            }`}
          >
            {tradingLocked ? (
              <Lock className="h-3.5 w-3.5" />
            ) : (
              <ShieldAlert className="h-3.5 w-3.5" />
            )}
            Trading Lock: {tradingLocked ? 'LOCKED (Manual Unlock Req.)' : 'Unlocked (Demo)'}
          </span>

          <span
            className={`inline-flex items-center gap-1.5 rounded border px-2.5 py-1 font-semibold ${
              newEntriesBlocked
                ? 'border-amber-500/40 bg-amber-500/12 text-amber-300'
                : 'border-[#252c38] bg-[#181d26] text-slate-300'
            }`}
          >
            New Entries: {newEntriesBlocked ? 'BLOCKED (Sim)' : 'Allowed in Sim'}
          </span>
        </div>

        <div className="flex flex-wrap items-center gap-2">
          {tradingLocked && (
            <button
              type="button"
              onClick={onManualUnlock}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
            >
              <Unlock className="h-3.5 w-3.5" />
              Manual Unlock (Sim)
            </button>
          )}
          <button
            type="button"
            onClick={onResetSimulations}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-slate-300 hover:text-white"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Reset Rule Sims
          </button>
        </div>
      </div>

      {/* 5 Rule Cards */}
      <section className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
        {rules.map((rule) => {
          const triggered = activeRuleTriggers[rule.id]
          return (
            <article
              key={rule.id}
              className={`flex flex-col justify-between rounded-xl border p-4 text-xs ${
                triggered
                  ? rule.severity === 'danger'
                    ? 'border-[#ef4444]/45 bg-[#191115]'
                    : 'border-amber-500/40 bg-[#1a1712]'
                  : 'border-[#252c38] bg-[#13171e]'
              }`}
            >
              <div>
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <h3 className="text-sm font-semibold text-slate-100">
                      {rule.title}
                    </h3>
                    <p className="mt-0.5 font-mono text-[11px] text-[#9fe870]">
                      {rule.thresholdLabel}
                    </p>
                  </div>
                  <span
                    className={`rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      triggered
                        ? rule.severity === 'danger'
                          ? 'border-[#ef4444]/40 bg-[#ef4444]/15 text-[#f87171]'
                          : 'border-amber-500/40 bg-amber-500/15 text-amber-300'
                        : 'border-[#252c38] bg-[#181d26] text-slate-400'
                    }`}
                  >
                    {triggered ? 'Triggered (Sim)' : 'Armed (Demo)'}
                  </span>
                </div>

                <ul className="mt-3 space-y-1.5 text-slate-300">
                  {rule.behaviors.map((b) => (
                    <li key={b} className="flex items-start gap-1.5">
                      <span className="mt-1.5 h-1.5 w-1.5 shrink-0 rounded-full bg-slate-500" />
                      <span>{b}</span>
                    </li>
                  ))}
                </ul>
              </div>

              <div className="mt-4 border-t border-[#252c38] pt-3 flex items-center justify-between">
                <span className="text-[10px] uppercase text-slate-500">
                  SIMULATED DEMO DATA
                </span>
                <button
                  type="button"
                  onClick={() => onSimulateRule(rule.id)}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 font-medium text-slate-200 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
                >
                  <Play className="h-3 w-3" />
                  Simulate Trigger
                </button>
              </div>
            </article>
          )
        })}
      </section>

      {/* Simulated Rule Execution Log */}
      <ChartCard
        title="Simulated Risk Rule Execution Log"
        subtitle="Chronological trace of frontend-only risk rule previews"
        badge="SIMULATED DEMO DATA"
      >
        <ul className="max-h-72 space-y-2 overflow-y-auto pr-1 text-xs">
          {ruleEvents.map((ev) => (
            <li
              key={ev.id}
              className="rounded-lg border border-[#252c38] bg-[#181d26] p-3"
            >
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div className="flex items-center gap-2">
                  {ev.ruleId === 'market_data_safety' ? (
                    <WifiOff className="h-3.5 w-3.5 text-amber-400" />
                  ) : (
                    <AlertTriangle
                      className={`h-3.5 w-3.5 ${
                        ev.severity === 'danger' ? 'text-[#ef4444]' : 'text-amber-400'
                      }`}
                    />
                  )}
                  <span className="font-semibold text-slate-100">
                    {ev.ruleName}
                  </span>
                </div>
                <span className="font-mono text-[11px] text-slate-500">
                  {ev.timestamp}
                </span>
              </div>
              <ul className="mt-2 space-y-1 pl-5 text-slate-300 list-disc">
                {ev.actionsExecuted.map((act) => (
                  <li key={act}>{act}</li>
                ))}
              </ul>
            </li>
          ))}
        </ul>
      </ChartCard>
    </div>
  )
}
