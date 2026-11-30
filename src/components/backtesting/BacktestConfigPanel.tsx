import {
  AlertTriangle,
  Play,
  RotateCcw,
  Square,
} from 'lucide-react'
import {
  BACKTEST_TIMEFRAMES,
  collectConfigWarnings,
  RISK_PROFILE_PRESETS,
} from '../../services/mockBacktestingData'
import { DEMO_STRATEGIES_CATALOG } from '../../services/mockStrategiesData'
import type {
  BacktestConfig,
  BacktestDirection,
  BacktestExecutionStatus,
  BacktestInstrument,
  BacktestTimeframe,
  RiskProfileName,
} from '../../types/backtesting'
import { StatusIndicator } from '../StatusIndicator'

interface BacktestConfigPanelProps {
  config: BacktestConfig
  executionStatus: BacktestExecutionStatus
  progressPct: number
  onChangeConfig: (next: BacktestConfig) => void
  onRunBacktest: () => void
  onCancelBacktest: () => void
  onResetConfig: () => void
}

const STATUS_TONE: Record<
  BacktestExecutionStatus,
  'neutral' | 'accent' | 'success' | 'danger' | 'warning'
> = {
  Idle: 'neutral',
  Running: 'accent',
  Completed: 'success',
  Failed: 'danger',
  Cancelled: 'warning',
}

export function BacktestConfigPanel({
  config,
  executionStatus,
  progressPct,
  onChangeConfig,
  onRunBacktest,
  onCancelBacktest,
  onResetConfig,
}: BacktestConfigPanelProps) {
  const warnings = collectConfigWarnings(config)
  const isRunning = executionStatus === 'Running'

  const handleStrategyChange = (strategyId: string) => {
    const found = DEMO_STRATEGIES_CATALOG.find((s) => s.id === strategyId)
    if (!found) return
    onChangeConfig({
      ...config,
      strategyId: found.id,
      strategyLabel: found.name,
      version: found.version,
      instrument: found.instrument,
      direction: found.direction,
    })
  }

  const handleProfileSelect = (profile: RiskProfileName) => {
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
      dailyLossLimitPct: preset.dailyLossLimitPct,
      maxDrawdownLimitPct: preset.maxDrawdownLimitPct,
    })
  }

  const updateRiskField = (
    field:
      | 'leverage'
      | 'riskPerTradePct'
      | 'dailyLossLimitPct'
      | 'maxDrawdownLimitPct',
    value: number,
  ) => {
    onChangeConfig({
      ...config,
      riskProfile: 'Custom',
      [field]: value,
    })
  }

  return (
    <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#252c38] pb-3.5">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              Backtest Configuration & Runner
            </h2>
            <span className="rounded border border-[#9fe870]/25 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
              SIMULATED DEMO DATA
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Configure strategy, risk profile, and simulated transaction costs for frontend backtest preview.
          </p>
        </div>

        <div className="flex items-center gap-2">
          <StatusIndicator
            label="Runner"
            value={executionStatus}
            tone={STATUS_TONE[executionStatus]}
            pulse={isRunning}
          />
          <button
            type="button"
            onClick={onResetConfig}
            disabled={isRunning}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 text-xs font-medium text-slate-300 hover:text-white disabled:opacity-50"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Reset
          </button>
        </div>
      </div>

      {/* Strategy, Instrument, Direction, Timeframe, Dates */}
      <div className="mt-4 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4 xl:grid-cols-6">
        <label className="space-y-1 sm:col-span-2">
          <span className="font-medium text-slate-300">Saved Strategy & Version</span>
          <select
            value={config.strategyId}
            onChange={(e) => handleStrategyChange(e.target.value)}
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          >
            {DEMO_STRATEGIES_CATALOG.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name} ({s.version})
              </option>
            ))}
          </select>
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Instrument</span>
          <select
            value={config.instrument}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                instrument: e.target.value as BacktestInstrument,
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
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
                direction: e.target.value as BacktestDirection,
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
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
                timeframe: e.target.value as BacktestTimeframe,
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          >
            {BACKTEST_TIMEFRAMES.map((tf) => (
              <option key={tf} value={tf}>
                {tf}
              </option>
            ))}
          </select>
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Initial Capital ($)</span>
          <input
            type="number"
            min={0}
            step={1000}
            value={config.initialCapital}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                initialCapital: Number(e.target.value),
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>
      </div>

      {/* Dates & Friction Costs */}
      <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-5">
        <label className="space-y-1">
          <span className="font-medium text-slate-300">Start Date</span>
          <input
            type="date"
            value={config.startDate}
            onChange={(e) =>
              onChangeConfig({ ...config, startDate: e.target.value })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">End Date</span>
          <input
            type="date"
            value={config.endDate}
            onChange={(e) =>
              onChangeConfig({ ...config, endDate: e.target.value })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Trading Fees (bps)</span>
          <input
            type="number"
            min={0}
            max={100}
            step={0.5}
            value={config.tradingFeeBps}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                tradingFeeBps: Number(e.target.value),
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Slippage (bps)</span>
          <input
            type="number"
            min={0}
            max={100}
            step={0.5}
            value={config.slippageBps}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                slippageBps: Number(e.target.value),
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Funding (bps / day)</span>
          <input
            type="number"
            min={0}
            max={50}
            step={0.5}
            value={config.fundingCostBpsPerDay}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                fundingCostBpsPerDay: Number(e.target.value),
              })
            }
            disabled={isRunning}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870] disabled:opacity-60"
          />
        </label>
      </div>

      {/* Risk Profiles & Custom Controls */}
      <div className="mt-4 rounded-xl border border-[#252c38] bg-[#181d26] p-4">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
              Risk Profile Comparison Preset
            </h3>
            <p className="mt-0.5 text-[11px] text-slate-400">
              {config.riskProfile === 'Custom'
                ? 'Custom risk parameters active.'
                : RISK_PROFILE_PRESETS[config.riskProfile].summary}
            </p>
          </div>

          <div className="flex flex-wrap gap-1.5 text-xs">
            {(['Conservative', 'Balanced', 'Aggressive', 'Custom'] as RiskProfileName[]).map(
              (profile) => (
                <button
                  key={profile}
                  type="button"
                  disabled={isRunning}
                  onClick={() => handleProfileSelect(profile)}
                  className={`rounded-lg border px-3 py-1.5 font-medium transition-colors ${
                    config.riskProfile === profile
                      ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
                  } disabled:opacity-60`}
                >
                  {profile}
                </button>
              ),
            )}
          </div>
        </div>

        <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
          <label className="space-y-1">
            <span className="text-slate-400">Leverage (x)</span>
            <input
              type="number"
              min={0.5}
              max={10}
              step={0.5}
              value={config.leverage}
              disabled={isRunning}
              onChange={(e) => updateRiskField('leverage', Number(e.target.value))}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Risk per Trade (%)</span>
            <input
              type="number"
              min={0.1}
              max={10}
              step={0.1}
              value={config.riskPerTradePct}
              disabled={isRunning}
              onChange={(e) =>
                updateRiskField('riskPerTradePct', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Daily Loss Limit (%)</span>
            <input
              type="number"
              min={0.2}
              max={25}
              step={0.2}
              value={config.dailyLossLimitPct}
              disabled={isRunning}
              onChange={(e) =>
                updateRiskField('dailyLossLimitPct', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Max Drawdown Limit (%)</span>
            <input
              type="number"
              min={1}
              max={50}
              step={0.5}
              value={config.maxDrawdownLimitPct}
              disabled={isRunning}
              onChange={(e) =>
                updateRiskField('maxDrawdownLimitPct', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
        </div>
      </div>

      {/* Validation Warnings */}
      {warnings.length > 0 && (
        <div className="mt-4 rounded-lg border border-amber-500/25 bg-amber-500/8 px-3.5 py-2.5 text-xs text-amber-200">
          <div className="flex items-center gap-2 font-semibold text-amber-300">
            <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
            <span>Simulation Validation Notices ({warnings.length})</span>
          </div>
          <ul className="mt-1.5 list-disc space-y-0.5 pl-5 text-[11px] text-amber-100/80">
            {warnings.map((w) => (
              <li key={w}>{w}</li>
            ))}
          </ul>
        </div>
      )}

      {/* Progress Bar & Runner Actions */}
      <div className="mt-4 flex flex-col gap-3 border-t border-[#252c38] pt-4 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex-1 space-y-1.5">
          <div className="flex items-center justify-between text-[11px] text-slate-400">
            <span>
              {isRunning
                ? 'Running frontend simulation preview...'
                : `Runner status: ${executionStatus} (SIMULATED DEMO DATA)`}
            </span>
            <span className="tabular-nums font-mono">{progressPct}%</span>
          </div>
          <div className="h-2 w-full overflow-hidden rounded-full border border-[#252c38] bg-[#0b0d10]">
            <div
              className={`h-full transition-all duration-150 ${
                executionStatus === 'Failed'
                  ? 'bg-[#ef4444]'
                  : executionStatus === 'Cancelled'
                    ? 'bg-amber-400'
                    : 'bg-[#9fe870]'
              }`}
              style={{ width: `${progressPct}%` }}
            />
          </div>
        </div>

        <div className="flex items-center gap-2">
          {isRunning && (
            <button
              type="button"
              onClick={onCancelBacktest}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/15 px-3.5 py-2 text-xs font-semibold text-[#fca5a5] hover:bg-[#ef4444]/25"
            >
              <Square className="h-3.5 w-3.5" aria-hidden="true" />
              Cancel
            </button>
          )}
          <button
            type="button"
            disabled={isRunning}
            onClick={onRunBacktest}
            className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-4 py-2 text-xs font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5" aria-hidden="true" />
            {isRunning ? 'Simulating...' : 'Run Backtest'}
          </button>
        </div>
      </div>
    </section>
  )
}
