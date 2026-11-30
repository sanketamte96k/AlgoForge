import { Lock, Play, Sliders } from 'lucide-react'
import { INITIAL_BACKTEST_HISTORY } from '../../services/mockBacktestingData'
import { DEMO_STRATEGIES_CATALOG } from '../../services/mockStrategiesData'
import {
  STRATEGY_VERSION_HASHES,
  VALIDATION_PROFILES,
} from '../../services/mockValidationData'
import type {
  ValidationConfig,
  ValidationDirection,
  ValidationInstrument,
  ValidationProfileName,
  ValidationThresholds,
  ValidationTimeframe,
} from '../../types/validation'

interface ValidationConfigPanelProps {
  config: ValidationConfig
  onChangeConfig: (next: ValidationConfig) => void
  onRunValidation: () => void
}

const TIMEFRAMES: ValidationTimeframe[] = ['1m', '5m', '15m', '1h', '4h', '1D']

export function ValidationConfigPanel({
  config,
  onChangeConfig,
  onRunValidation,
}: ValidationConfigPanelProps) {
  const handleStrategyChange = (strategyId: string) => {
    const found = DEMO_STRATEGIES_CATALOG.find((s) => s.id === strategyId)
    if (!found) return
    onChangeConfig({
      ...config,
      strategyId: found.id,
      strategyName: found.name,
      immutableVersion: found.version,
      versionHash: STRATEGY_VERSION_HASHES[found.id] ?? 'sha256:demo0000',
      instrument: found.instrument,
      direction: found.direction,
    })
  }

  const handleBacktestChange = (backtestId: string) => {
    const bt = INITIAL_BACKTEST_HISTORY.find((b) => b.id === backtestId)
    if (!bt) return
    onChangeConfig({
      ...config,
      backtestReportId: bt.id,
      backtestReportLabel: `${bt.config.strategyLabel} (${bt.config.riskProfile})`,
    })
  }

  const handleProfileChange = (profile: ValidationProfileName) => {
    if (profile === 'Custom') {
      onChangeConfig({ ...config, profile: 'Custom' })
      return
    }
    onChangeConfig({
      ...config,
      profile,
      thresholds: { ...VALIDATION_PROFILES[profile].thresholds },
    })
  }

  const updateThreshold = (
    key: keyof ValidationThresholds,
    value: number,
  ) => {
    onChangeConfig({
      ...config,
      profile: 'Custom',
      thresholds: {
        ...config.thresholds,
        [key]: value,
      },
    })
  }

  return (
    <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-5">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#252c38] pb-3.5">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              Validation Configuration
            </h2>
            <span className="rounded border border-[#9fe870]/25 bg-[#9fe870]/10 px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#9fe870]">
              SIMULATED DEMO DATA
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Select an immutable strategy snapshot, backtest artifact, and proposed demo thresholds.
          </p>
        </div>

        <button
          type="button"
          onClick={onRunValidation}
          className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-4 py-2 text-xs font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d]"
        >
          <Play className="h-3.5 w-3.5" aria-hidden="true" />
          Run Validation Evaluation
        </button>
      </div>

      {/* Strategy, Immutable Version, Instrument, Direction, Timeframe, Backtest Report */}
      <div className="mt-4 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6">
        <label className="space-y-1 sm:col-span-2">
          <span className="font-medium text-slate-300">
            Strategy & Immutable Version
          </span>
          <select
            value={config.strategyId}
            onChange={(e) => handleStrategyChange(e.target.value)}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
          >
            {DEMO_STRATEGIES_CATALOG.map((s) => (
              <option key={s.id} value={s.id}>
                {s.name} — {s.version}
              </option>
            ))}
          </select>
          <div className="flex items-center gap-1.5 pt-0.5 font-mono text-[10px] text-slate-500">
            <Lock className="h-3 w-3 text-[#9fe870]" aria-hidden="true" />
            <span>Immutable Snapshot: {config.versionHash}</span>
          </div>
        </label>

        <label className="space-y-1">
          <span className="font-medium text-slate-300">Instrument</span>
          <select
            value={config.instrument}
            onChange={(e) =>
              onChangeConfig({
                ...config,
                instrument: e.target.value as ValidationInstrument,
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
                direction: e.target.value as ValidationDirection,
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
                timeframe: e.target.value as ValidationTimeframe,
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
          <span className="font-medium text-slate-300">Backtest Report</span>
          <select
            value={config.backtestReportId}
            onChange={(e) => handleBacktestChange(e.target.value)}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
          >
            {INITIAL_BACKTEST_HISTORY.map((bt) => (
              <option key={bt.id} value={bt.id}>
                {bt.config.strategyLabel} ({bt.config.riskProfile} • {bt.status})
              </option>
            ))}
          </select>
        </label>
      </div>

      {/* Validation Profile & Proposed Demo Thresholds */}
      <div className="mt-4 rounded-xl border border-[#252c38] bg-[#181d26] p-4">
        <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
          <div className="flex items-start gap-2">
            <Sliders className="mt-0.5 h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
            <div>
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-200">
                Validation Profile & Proposed Demo Thresholds
              </h3>
              <p className="mt-0.5 text-[11px] text-slate-400">
                {config.profile === 'Custom'
                  ? 'Custom illustrative thresholds active — demo guardrails only, not universally proven trading rules.'
                  : `${VALIDATION_PROFILES[config.profile].description} Illustrative demo thresholds only, not universally proven trading rules.`}
              </p>
            </div>
          </div>

          <div className="flex flex-wrap gap-1.5 text-xs">
            {(
              [
                'Standard Demo',
                'Strict Capital Guard',
                'Paper Gate Demo',
                'Custom',
              ] as ValidationProfileName[]
            ).map((profile) => (
              <button
                key={profile}
                type="button"
                onClick={() => handleProfileChange(profile)}
                className={`rounded-lg border px-2.5 py-1.5 font-medium transition-colors ${
                  config.profile === profile
                    ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                    : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
                }`}
              >
                {profile}
              </button>
            ))}
          </div>
        </div>

        <div className="mt-3 grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-6">
          <label className="space-y-1">
            <span className="text-slate-400">Min Profit Factor</span>
            <input
              type="number"
              min={0.5}
              max={5}
              step={0.05}
              value={config.thresholds.minProfitFactor}
              onChange={(e) =>
                updateThreshold('minProfitFactor', Number(e.target.value))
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
              value={config.thresholds.maxDrawdownPct}
              onChange={(e) =>
                updateThreshold('maxDrawdownPct', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Min Sharpe Ratio</span>
            <input
              type="number"
              min={0}
              max={5}
              step={0.1}
              value={config.thresholds.minSharpeRatio}
              onChange={(e) =>
                updateThreshold('minSharpeRatio', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Min OOS PF</span>
            <input
              type="number"
              min={0.5}
              max={5}
              step={0.05}
              value={config.thresholds.minOosProfitFactor}
              onChange={(e) =>
                updateThreshold('minOosProfitFactor', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Min Trade Count</span>
            <input
              type="number"
              min={10}
              max={1000}
              step={10}
              value={config.thresholds.minTradeCount}
              onChange={(e) =>
                updateThreshold('minTradeCount', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
          <label className="space-y-1">
            <span className="text-slate-400">Min Walk-Forward (%)</span>
            <input
              type="number"
              min={25}
              max={100}
              step={5}
              value={config.thresholds.minWalkForwardPassPct}
              onChange={(e) =>
                updateThreshold('minWalkForwardPassPct', Number(e.target.value))
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
        </div>
      </div>
    </section>
  )
}
