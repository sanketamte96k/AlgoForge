import {
  AlertTriangle,
  Eye,
  Lock,
  Pause,
  Play,
  Square,
} from 'lucide-react'
import { useState } from 'react'
import { RISK_PROFILE_PRESETS } from '../../services/mockBacktestingData'
import { INITIAL_VALIDATION_REPORTS } from '../../services/mockValidationData'
import type { RiskProfileName } from '../../types/backtesting'
import type {
  PaperConfig,
  PaperDirection,
  PaperInstrument,
  PaperStrategyDeployment,
  PaperTimeframe,
} from '../../types/paperTrading'
import { formatCurrency } from '../../utils/formatters'
import { ValidationStatusBadge } from '../validation/ValidationStatusBadge'

interface PaperConfigAndControlsProps {
  config: PaperConfig
  deployments: PaperStrategyDeployment[]
  emergencyStopped: boolean
  onChangeConfig: (next: PaperConfig) => void
  onStartPaperStrategy: () => void
  onPauseDeployment: (id: string) => void
  onResumeDeployment: (id: string) => void
  onStopDeployment: (id: string) => void
}

const TIMEFRAMES: PaperTimeframe[] = ['1m', '5m', '15m', '1h', '4h', '1D']

export function PaperConfigAndControls({
  config,
  deployments,
  emergencyStopped,
  onChangeConfig,
  onStartPaperStrategy,
  onPauseDeployment,
  onResumeDeployment,
  onStopDeployment,
}: PaperConfigAndControlsProps) {
  const [inspectId, setInspectId] = useState<string | null>(null)

  const canActivate =
    config.validationResult === 'PASS' &&
    !emergencyStopped &&
    config.virtualStartingCapital > 0

  const handleValidationReportChange = (reportId: string) => {
    const found = INITIAL_VALIDATION_REPORTS.find((r) => r.id === reportId)
    if (!found) return
    onChangeConfig({
      ...config,
      validationReportId: found.id,
      strategyId: found.config.strategyId,
      strategyName: found.config.strategyName,
      immutableVersion: found.config.immutableVersion,
      versionHash: found.config.versionHash,
      validationResult: found.overallResult,
      instrument: found.config.instrument,
      direction: found.config.direction,
      timeframe: found.config.timeframe,
    })
  }

  const handleProfileChange = (profile: RiskProfileName) => {
    if (profile === 'Custom') {
      onChangeConfig({ ...config, riskProfile: 'Custom' })
      return
    }
    const preset = RISK_PROFILE_PRESETS[profile]
    onChangeConfig({
      ...config,
      riskProfile: profile,
      leverage: preset.leverage,
      riskPerTradePct: preset.riskPerTradePct,
      maxDailyLossPct: preset.dailyLossLimitPct,
      maxDrawdownPct: preset.maxDrawdownLimitPct,
    })
  }

  const updateRiskField = (
    field:
      | 'leverage'
      | 'riskPerTradePct'
      | 'maxDailyLossPct'
      | 'maxDrawdownPct',
    value: number,
  ) => {
    onChangeConfig({
      ...config,
      riskProfile: 'Custom',
      [field]: value,
    })
  }

  const inspectedDeployment =
    deployments.find((d) => d.id === inspectId) ?? null

  return (
    <div className="space-y-6">
      {/* Paper Trading Configuration Panel */}
      <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-5">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#252c38] pb-3.5">
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-sm font-semibold text-slate-100">
                Paper Trading Controls & Strategy Activation
              </h2>
              <span className="rounded border border-[#9fe870]/25 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
                SIMULATED DEMO DATA
              </span>
            </div>
            <p className="mt-0.5 text-xs text-slate-400">
              Only strategies with a simulated PASS validation status may be activated in Paper Trading.
            </p>
          </div>

          <button
            type="button"
            disabled={!canActivate}
            onClick={onStartPaperStrategy}
            className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-4 py-2 text-xs font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-45"
          >
            <Play className="h-3.5 w-3.5" aria-hidden="true" />
            Start Paper Trading
          </button>
        </div>

        {/* Non-PASS Warning */}
        {config.validationResult !== 'PASS' && (
          <div className="mt-3 flex items-center gap-2 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-3.5 py-2 text-xs text-[#fca5a5]">
            <AlertTriangle className="h-4 w-4 shrink-0 text-[#ef4444]" />
            <span>
              Activation blocked: selected snapshot has validation status{' '}
              <strong>{config.validationResult}</strong>. Only{' '}
              <strong>PASS</strong>-validated strategies may be started in Paper Trading.
            </span>
          </div>
        )}

        {/* Strategy & Core Params */}
        <div className="mt-4 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
          <label className="space-y-1 sm:col-span-2">
            <span className="font-medium text-slate-300">
              Validated Strategy & Immutable Version
            </span>
            <select
              value={config.validationReportId}
              onChange={(e) => handleValidationReportChange(e.target.value)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              {INITIAL_VALIDATION_REPORTS.map((rep) => (
                <option key={rep.id} value={rep.id}>
                  {rep.config.strategyName} ({rep.config.immutableVersion}) — {rep.overallResult}
                </option>
              ))}
            </select>
            <div className="flex items-center gap-2 pt-0.5 font-mono text-[10px] text-slate-500">
              <Lock className="h-3 w-3 text-[#9fe870]" aria-hidden="true" />
              <span>{config.versionHash}</span>
              <ValidationStatusBadge status={config.validationResult} />
            </div>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Instrument</span>
            <select
              value={config.instrument}
              onChange={(e) =>
                onChangeConfig({
                  ...config,
                  instrument: e.target.value as PaperInstrument,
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
            <span className="font-medium text-slate-300">Direction</span>
            <select
              value={config.direction}
              onChange={(e) =>
                onChangeConfig({
                  ...config,
                  direction: e.target.value as PaperDirection,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="Both">Both</option>
              <option value="Long">Long</option>
              <option value="Short">Short</option>
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Timeframe</span>
            <select
              value={config.timeframe}
              onChange={(e) =>
                onChangeConfig({
                  ...config,
                  timeframe: e.target.value as PaperTimeframe,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            >
              {TIMEFRAMES.map((tf) => (
                <option key={tf} value={tf}>
                  {tf}
                </option>
              ))}
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">
              Virtual Starting Capital ($)
            </span>
            <input
              type="number"
              min={1000}
              step={5000}
              value={config.virtualStartingCapital}
              onChange={(e) =>
                onChangeConfig({
                  ...config,
                  virtualStartingCapital: Math.max(1000, Number(e.target.value)),
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
        </div>

        {/* Risk Profile & Guardrail Inputs */}
        <div className="mt-4 rounded-xl border border-[#252c38] bg-[#181d26] p-4">
          <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-200">
                Paper Risk Profile
              </h3>
              <p className="mt-0.5 text-[11px] text-slate-400">
                {config.riskProfile === 'Custom'
                  ? 'Custom simulated risk limits active.'
                  : RISK_PROFILE_PRESETS[config.riskProfile].summary}
              </p>
            </div>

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
                  onClick={() => handleProfileChange(profile)}
                  className={`rounded-lg border px-2.5 py-1.5 font-medium transition-colors ${
                    config.riskProfile === profile
                      ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
                  }`}
                >
                  {profile}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
            <label className="space-y-1">
              <span className="text-slate-400">Risk per Trade (%)</span>
              <input
                type="number"
                min={0.1}
                max={10}
                step={0.1}
                value={config.riskPerTradePct}
                onChange={(e) =>
                  updateRiskField('riskPerTradePct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
            <label className="space-y-1">
              <span className="text-slate-400">Leverage (x)</span>
              <input
                type="number"
                min={0.5}
                max={10}
                step={0.5}
                value={config.leverage}
                onChange={(e) =>
                  updateRiskField('leverage', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
            <label className="space-y-1">
              <span className="text-slate-400">Max Daily Loss (%)</span>
              <input
                type="number"
                min={0.2}
                max={25}
                step={0.2}
                value={config.maxDailyLossPct}
                onChange={(e) =>
                  updateRiskField('maxDailyLossPct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
            <label className="space-y-1">
              <span className="text-slate-400">Max Drawdown (%)</span>
              <input
                type="number"
                min={1}
                max={50}
                step={0.5}
                value={config.maxDrawdownPct}
                onChange={(e) =>
                  updateRiskField('maxDrawdownPct', Number(e.target.value))
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
          </div>
        </div>
      </section>

      {/* Active Paper Strategy Controls Table */}
      <section className="overflow-hidden rounded-xl border border-[#252c38] bg-[#13171e]">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-3">
          <div>
            <h2 className="text-sm font-semibold text-slate-100">
              Deployed Paper Strategies
            </h2>
            <p className="text-xs text-slate-400">
              Local simulation controls only — never places real orders or promotes to live trading.
            </p>
          </div>
          <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
            SIMULATED DEMO DATA
          </span>
        </div>

        <div className="overflow-x-auto">
          <table className="w-full min-w-[880px] text-left text-xs">
            <thead>
              <tr className="border-b border-[#252c38] bg-[#11151b] text-[11px] font-semibold uppercase tracking-wider text-slate-500">
                <th className="py-3 pl-4 pr-3">Strategy & Immutable Version</th>
                <th className="px-3 py-3">Pair / TF</th>
                <th className="px-3 py-3">Risk Profile</th>
                <th className="px-3 py-3">State</th>
                <th className="px-3 py-3 text-right">Realized Net P&L</th>
                <th className="px-3 py-3 text-right">Win Rate / PF</th>
                <th className="py-3 pl-3 pr-4 text-right">Strategy Controls</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-[#202733]">
              {deployments.map((dep) => (
                <tr key={dep.id} className="hover:bg-[#181d26]/60">
                  <td className="py-3 pl-4 pr-3">
                    <div className="font-semibold text-slate-100">
                      {dep.strategyName}
                    </div>
                    <div className="font-mono text-[11px] text-slate-500">
                      {dep.immutableVersion} • {dep.versionHash}
                    </div>
                  </td>
                  <td className="px-3 font-mono text-slate-200">
                    {dep.instrument}-PERP ({dep.timeframe})
                  </td>
                  <td className="px-3 text-slate-300">
                    {dep.riskProfile} ({dep.leverage}x)
                  </td>
                  <td className="px-3">
                    <span
                      className={`inline-flex items-center gap-1.5 rounded border px-2 py-0.5 text-[11px] font-medium ${
                        dep.state === 'Running'
                          ? 'border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]'
                          : dep.state === 'Paused'
                            ? 'border-amber-500/30 bg-amber-500/10 text-amber-300'
                            : 'border-[#252c38] bg-[#181d26] text-slate-400'
                      }`}
                    >
                      {dep.state}
                    </span>
                  </td>
                  <td
                    className={`tabular-nums px-3 text-right font-semibold ${
                      dep.realizedNetPnl >= 0 ? 'text-[#4ade80]' : 'text-[#f87171]'
                    }`}
                  >
                    {formatCurrency(dep.realizedNetPnl, true)}
                  </td>
                  <td className="tabular-nums px-3 text-right text-slate-200">
                    {dep.winRatePct.toFixed(1)}% / {dep.profitFactor.toFixed(2)}
                  </td>
                  <td className="py-3 pl-3 pr-4 text-right">
                    <div className="inline-flex items-center justify-end gap-1.5">
                      {dep.state === 'Running' && (
                        <button
                          type="button"
                          onClick={() => onPauseDeployment(dep.id)}
                          className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 py-1 text-[11px] font-medium text-slate-200 hover:border-[#323c4c]"
                        >
                          <Pause className="h-3 w-3" />
                          Pause
                        </button>
                      )}
                      {dep.state === 'Paused' && (
                        <button
                          type="button"
                          disabled={emergencyStopped}
                          onClick={() => onResumeDeployment(dep.id)}
                          className="inline-flex items-center gap-1 rounded border border-[#9fe870]/35 bg-[#9fe870]/12 px-2 py-1 text-[11px] font-medium text-[#9fe870] hover:bg-[#9fe870]/20 disabled:opacity-45"
                        >
                          <Play className="h-3 w-3" />
                          Resume
                        </button>
                      )}
                      {dep.state !== 'Stopped' && (
                        <button
                          type="button"
                          onClick={() => onStopDeployment(dep.id)}
                          className="inline-flex items-center gap-1 rounded border border-[#ef4444]/30 bg-[#ef4444]/10 px-2 py-1 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                        >
                          <Square className="h-3 w-3" />
                          Stop
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() =>
                          setInspectId((prev) => (prev === dep.id ? null : dep.id))
                        }
                        className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#161b23] px-2 py-1 text-[11px] font-medium text-slate-300 hover:text-white"
                      >
                        <Eye className="h-3 w-3 text-[#9fe870]" />
                        Details
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>

        {inspectedDeployment && (
          <div className="border-t border-[#252c38] bg-[#0f1319] p-4 text-xs">
            <div className="flex items-center justify-between">
              <span className="font-semibold text-slate-100">
                Strategy Details — {inspectedDeployment.strategyName} ({inspectedDeployment.immutableVersion})
              </span>
              <button
                type="button"
                onClick={() => setInspectId(null)}
                className="text-slate-400 hover:text-white"
              >
                Close
              </button>
            </div>
            <dl className="mt-3 grid gap-3 sm:grid-cols-3 lg:grid-cols-6">
              <div>
                <dt className="text-[11px] text-slate-500">Version Hash</dt>
                <dd className="font-mono text-slate-200">{inspectedDeployment.versionHash}</dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Direction / TF</dt>
                <dd className="text-slate-200">
                  {inspectedDeployment.direction} • {inspectedDeployment.timeframe}
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Risk / Trade</dt>
                <dd className="tabular-nums text-slate-200">
                  {inspectedDeployment.riskPerTradePct}%
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Daily Loss Cap</dt>
                <dd className="tabular-nums text-[#f87171]">
                  -{inspectedDeployment.maxDailyLossPct}%
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Max DD Cap</dt>
                <dd className="tabular-nums text-[#f87171]">
                  -{inspectedDeployment.maxDrawdownPct}%
                </dd>
              </div>
              <div>
                <dt className="text-[11px] text-slate-500">Started (Demo)</dt>
                <dd className="font-mono text-slate-300">
                  {inspectedDeployment.startedAt}
                </dd>
              </div>
            </dl>
          </div>
        )}
      </section>
    </div>
  )
}
