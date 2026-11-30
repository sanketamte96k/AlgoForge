import { AlertCircle, Check, History, RotateCcw, Sliders, X } from 'lucide-react'
import { useState } from 'react'
import {
  PROPOSED_DEMO_RISK_DEFAULTS,
  RISK_CENTER_PRESETS,
} from '../../services/mockRiskCenterData'
import type { RiskProfileName } from '../../types/backtesting'
import type {
  RiskConfigHistoryEntry,
  RiskPolicyConfig,
} from '../../types/riskCenter'
import { ChartCard } from '../ChartCard'

interface RiskConfigPanelProps {
  activeConfig: RiskPolicyConfig
  history: RiskConfigHistoryEntry[]
  onApplyConfig: (next: RiskPolicyConfig) => void
}

function validatePolicy(cfg: RiskPolicyConfig): string | null {
  const numericFields = [
    cfg.riskPerTradePct,
    cfg.dailyLossLimitPct,
    cfg.emergencyLossThresholdPct,
    cfg.maxDrawdownPct,
    cfg.maxMarginUtilizationPct,
    cfg.maxSingleInstrumentPct,
    cfg.combinedBtcEthPct,
    cfg.maxLeverage,
  ]
  if (numericFields.some((val) => !Number.isFinite(val))) {
    return 'All numeric risk parameters must be valid finite numbers.'
  }
  if (cfg.riskPerTradePct < 0.05 || cfg.riskPerTradePct > 10) {
    return 'Risk per trade must be between 0.05% and 10%.'
  }
  if (cfg.dailyLossLimitPct < 0.2 || cfg.dailyLossLimitPct > 25) {
    return 'Daily loss limit must be between 0.2% and 25%.'
  }
  if (cfg.emergencyLossThresholdPct <= cfg.dailyLossLimitPct) {
    return 'Emergency loss threshold must be strictly greater than Daily loss limit.'
  }
  if (cfg.maxDrawdownPct <= cfg.emergencyLossThresholdPct || cfg.maxDrawdownPct > 50) {
    return 'Maximum drawdown must exceed Emergency loss threshold and be <= 50%.'
  }
  if (cfg.maxMarginUtilizationPct < 1 || cfg.maxMarginUtilizationPct > 90) {
    return 'Maximum margin utilization must be between 1% and 90%.'
  }
  if (cfg.maxSingleInstrumentPct < 1 || cfg.maxSingleInstrumentPct > 100) {
    return 'Maximum single-instrument allocation must be between 1% and 100%.'
  }
  if (cfg.combinedBtcEthPct < cfg.maxSingleInstrumentPct || cfg.combinedBtcEthPct > 100) {
    return 'Combined BTC + ETH allocation must be >= single-instrument limit and <= 100%.'
  }
  if (cfg.maxLeverage < 0.5 || cfg.maxLeverage > 10) {
    return 'Maximum leverage must be between 0.5x and 10x.'
  }
  return null
}

export function RiskConfigPanel({
  activeConfig,
  history,
  onApplyConfig,
}: RiskConfigPanelProps) {
  const [draft, setDraft] = useState<RiskPolicyConfig>(activeConfig)
  const [confirmOpen, setConfirmOpen] = useState(false)

  const validationError = validatePolicy(draft)
  const hasChanges = JSON.stringify(draft) !== JSON.stringify(activeConfig)

  const handleSelectProfile = (profile: RiskProfileName) => {
    if (profile === 'Custom') {
      setDraft((prev) => ({ ...prev, profile: 'Custom' }))
      return
    }
    setDraft({ ...RISK_CENTER_PRESETS[profile] })
  }

  const updateNumeric = (
    field: Exclude<keyof RiskPolicyConfig, 'profile'>,
    val: number,
  ) => {
    setDraft((prev) => ({
      ...prev,
      profile: 'Custom',
      [field]: val,
    }))
  }

  const comparisonRows: {
    label: string
    prev: string
    next: string
    changed: boolean
  }[] = [
    {
      label: 'Profile',
      prev: activeConfig.profile,
      next: draft.profile,
      changed: activeConfig.profile !== draft.profile,
    },
    {
      label: 'Risk per trade',
      prev: `${activeConfig.riskPerTradePct}%`,
      next: `${draft.riskPerTradePct}%`,
      changed: activeConfig.riskPerTradePct !== draft.riskPerTradePct,
    },
    {
      label: 'Daily loss limit',
      prev: `${activeConfig.dailyLossLimitPct}%`,
      next: `${draft.dailyLossLimitPct}%`,
      changed: activeConfig.dailyLossLimitPct !== draft.dailyLossLimitPct,
    },
    {
      label: 'Emergency loss threshold',
      prev: `${activeConfig.emergencyLossThresholdPct}%`,
      next: `${draft.emergencyLossThresholdPct}%`,
      changed:
        activeConfig.emergencyLossThresholdPct !==
        draft.emergencyLossThresholdPct,
    },
    {
      label: 'Maximum drawdown',
      prev: `${activeConfig.maxDrawdownPct}%`,
      next: `${draft.maxDrawdownPct}%`,
      changed: activeConfig.maxDrawdownPct !== draft.maxDrawdownPct,
    },
    {
      label: 'Max margin utilization',
      prev: `${activeConfig.maxMarginUtilizationPct}%`,
      next: `${draft.maxMarginUtilizationPct}%`,
      changed:
        activeConfig.maxMarginUtilizationPct !== draft.maxMarginUtilizationPct,
    },
    {
      label: 'Max single-instrument',
      prev: `${activeConfig.maxSingleInstrumentPct}%`,
      next: `${draft.maxSingleInstrumentPct}%`,
      changed:
        activeConfig.maxSingleInstrumentPct !== draft.maxSingleInstrumentPct,
    },
    {
      label: 'Combined BTC + ETH',
      prev: `${activeConfig.combinedBtcEthPct}%`,
      next: `${draft.combinedBtcEthPct}%`,
      changed: activeConfig.combinedBtcEthPct !== draft.combinedBtcEthPct,
    },
    {
      label: 'Max leverage',
      prev: `${activeConfig.maxLeverage}x`,
      next: `${draft.maxLeverage}x`,
      changed: activeConfig.maxLeverage !== draft.maxLeverage,
    },
  ]

  return (
    <div className="space-y-6">
      <ChartCard
        title="Centralized Risk Configuration"
        subtitle="Proposed demo defaults — illustrative simulation guardrails only, not approved live trading settings"
        badge="SIMULATED DEMO DATA"
        action={
          <div className="flex flex-wrap gap-1.5 text-xs">
            {(
              [
                'Conservative',
                'Balanced',
                'Aggressive',
                'Custom',
              ] as RiskProfileName[]
            ).map((profile) => (
              <button
                key={profile}
                type="button"
                onClick={() => handleSelectProfile(profile)}
                className={`rounded-lg border px-2.5 py-1.5 font-medium transition-colors ${
                  draft.profile === profile
                    ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                    : 'border-[#252c38] bg-[#181d26] text-slate-400 hover:text-slate-200'
                }`}
              >
                {profile}
              </button>
            ))}
          </div>
        }
      >
        <div className="space-y-4 text-xs">
          {validationError && (
            <div className="flex items-center gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]">
              <AlertCircle className="h-4 w-4 shrink-0 text-[#ef4444]" />
              <span>{validationError}</span>
            </div>
          )}

          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
            <label className="space-y-1">
              <span className="text-slate-300">Risk per trade (%)</span>
              <input
                type="number"
                step={0.05}
                min={0.05}
                max={10}
                value={draft.riskPerTradePct}
                onChange={(e) =>
                  updateNumeric('riskPerTradePct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Daily loss limit (%)</span>
              <input
                type="number"
                step={0.1}
                min={0.2}
                max={25}
                value={draft.dailyLossLimitPct}
                onChange={(e) =>
                  updateNumeric('dailyLossLimitPct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Emergency loss threshold (%)</span>
              <input
                type="number"
                step={0.1}
                min={0.5}
                max={30}
                value={draft.emergencyLossThresholdPct}
                onChange={(e) =>
                  updateNumeric(
                    'emergencyLossThresholdPct',
                    Number(e.target.value),
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Maximum drawdown (%)</span>
              <input
                type="number"
                step={0.5}
                min={1}
                max={50}
                value={draft.maxDrawdownPct}
                onChange={(e) =>
                  updateNumeric('maxDrawdownPct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Max margin utilization (%)</span>
              <input
                type="number"
                step={1}
                min={1}
                max={90}
                value={draft.maxMarginUtilizationPct}
                onChange={(e) =>
                  updateNumeric(
                    'maxMarginUtilizationPct',
                    Number(e.target.value),
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Max single-instrument (%)</span>
              <input
                type="number"
                step={1}
                min={5}
                max={100}
                value={draft.maxSingleInstrumentPct}
                onChange={(e) =>
                  updateNumeric(
                    'maxSingleInstrumentPct',
                    Number(e.target.value),
                  )
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Combined BTC + ETH (%)</span>
              <input
                type="number"
                step={1}
                min={10}
                max={100}
                value={draft.combinedBtcEthPct}
                onChange={(e) =>
                  updateNumeric('combinedBtcEthPct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>

            <label className="space-y-1">
              <span className="text-slate-300">Max leverage cap (x)</span>
              <input
                type="number"
                step={0.5}
                min={0.5}
                max={10}
                value={draft.maxLeverage}
                onChange={(e) =>
                  updateNumeric('maxLeverage', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] pt-3">
            <button
              type="button"
              onClick={() => setDraft({ ...PROPOSED_DEMO_RISK_DEFAULTS })}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-slate-300 hover:text-white"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Restore Proposed Demo Defaults
            </button>

            <button
              type="button"
              disabled={!hasChanges || Boolean(validationError)}
              onClick={() => setConfirmOpen(true)}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-4 py-2 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-45"
            >
              <Sliders className="h-3.5 w-3.5" />
              Review & Apply Risk Changes
            </button>
          </div>
        </div>
      </ChartCard>

      {/* Configuration History */}
      <ChartCard
        title="Risk Configuration History"
        subtitle="Audit log of simulated risk profile updates"
        badge="SIMULATED DEMO DATA"
      >
        <ul className="space-y-2 text-xs">
          {history.map((entry) => (
            <li
              key={entry.id}
              className="flex flex-col gap-1 rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div>
                <div className="flex items-center gap-2">
                  <History className="h-3.5 w-3.5 text-[#9fe870]" />
                  <span className="font-semibold text-slate-100">
                    {entry.previousProfile} → {entry.newProfile}
                  </span>
                </div>
                <p className="mt-0.5 text-slate-400">{entry.summary}</p>
              </div>
              <div className="shrink-0 font-mono text-[11px] text-slate-500 sm:text-right">
                <div>{entry.timestamp}</div>
                <div>{entry.actor}</div>
              </div>
            </li>
          ))}
        </ul>
      </ChartCard>

      {/* Previous vs New Confirmation Modal */}
      {confirmOpen && (
        <div
          role="dialog"
          aria-modal="true"
          aria-labelledby="risk-confirm-title"
          className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
        >
          <div className="w-full max-w-lg rounded-2xl border border-[#252c38] bg-[#13171e] p-5 shadow-2xl">
            <div className="flex items-start justify-between gap-3">
              <h3
                id="risk-confirm-title"
                className="text-sm font-semibold text-slate-100"
              >
                Confirm Risk Configuration Update (Demo)
              </h3>
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                aria-label="Close modal"
                className="text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <p className="mt-1 text-xs text-slate-400">
              Review previous vs new illustrative simulation limits before applying locally:
            </p>

            <div className="mt-3 overflow-hidden rounded-xl border border-[#252c38]">
              <table className="w-full text-left text-xs">
                <thead>
                  <tr className="border-b border-[#252c38] bg-[#11151b] text-[10px] uppercase text-slate-500">
                    <th className="px-3 py-2">Parameter</th>
                    <th className="px-3 py-2 text-right">Previous</th>
                    <th className="px-3 py-2 text-right">New</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#202733]">
                  {comparisonRows.map((row) => (
                    <tr
                      key={row.label}
                      className={row.changed ? 'bg-[#9fe870]/8' : ''}
                    >
                      <td className="px-3 py-2 text-slate-300">{row.label}</td>
                      <td className="tabular-nums px-3 py-2 text-right font-mono text-slate-400">
                        {row.prev}
                      </td>
                      <td
                        className={`tabular-nums px-3 py-2 text-right font-mono font-semibold ${
                          row.changed ? 'text-[#9fe870]' : 'text-slate-200'
                        }`}
                      >
                        {row.next}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>

            <div className="mt-4 flex justify-end gap-2 text-xs">
              <button
                type="button"
                onClick={() => setConfirmOpen(false)}
                className="rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2 text-slate-300"
              >
                Cancel
              </button>
              <button
                type="button"
                onClick={() => {
                  onApplyConfig(draft)
                  setConfirmOpen(false)
                }}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3.5 py-2 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                <Check className="h-3.5 w-3.5" />
                Apply Simulation Policy
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
