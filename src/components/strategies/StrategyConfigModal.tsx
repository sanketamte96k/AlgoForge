import { AlertCircle, X } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import type {
  InitialStopLossConfig,
  StrategyDirection,
  StrategyInstrument,
  StrategyLifecycleStatus,
  StrategyRecord,
  StrategyTimeframe,
} from '../../types/strategy'

interface StrategyConfigModalProps {
  mode: 'create' | 'edit'
  initialStrategy?: StrategyRecord
  onClose: () => void
  onSave: (strategy: StrategyRecord) => void
}

const EDITABLE_STATUSES: StrategyLifecycleStatus[] = [
  'Development',
  'Backtesting',
  'Validation',
  'Paper Trading',
  'Paused',
  'Retired',
]

function buildPair(instrument: StrategyInstrument): string {
  return `${instrument}-PERP`
}

export function StrategyConfigModal({
  mode,
  initialStrategy,
  onClose,
  onSave,
}: StrategyConfigModalProps) {
  const isLockedStatus =
    mode === 'edit' &&
    Boolean(initialStrategy) &&
    !EDITABLE_STATUSES.includes(initialStrategy!.status)

  const [name, setName] = useState(initialStrategy?.name ?? '')
  const [version, setVersion] = useState(initialStrategy?.version ?? 'v0.1.0')
  const [instrument, setInstrument] = useState<StrategyInstrument>(
    initialStrategy?.instrument ?? 'BTC',
  )
  const [direction, setDirection] = useState<StrategyDirection>(
    initialStrategy?.direction ?? 'Both',
  )
  const [timeframe, setTimeframe] = useState<StrategyTimeframe>(
    initialStrategy?.timeframe ?? '1H',
  )
  const [status, setStatus] = useState<StrategyLifecycleStatus>(
    initialStrategy?.status ?? 'Development',
  )
  const [overview, setOverview] = useState(
    initialStrategy?.overview ??
      'Simulated strategy blueprint configured in the AlgoForge frontend sandbox.',
  )
  const [maxPositionPct, setMaxPositionPct] = useState(
    initialStrategy?.riskConfig.maxPositionPct ?? 10,
  )
  const [maxDailyLossPct, setMaxDailyLossPct] = useState(
    initialStrategy?.riskConfig.maxDailyLossPct ?? 1.5,
  )
  const [maxLeverage, setMaxLeverage] = useState(
    initialStrategy?.riskConfig.maxLeverage ?? '1.5x',
  )
  const [maxConcurrentTrades, setMaxConcurrentTrades] = useState(
    initialStrategy?.riskConfig.maxConcurrentTrades ?? 2,
  )
  const [stopMethod, setStopMethod] = useState<InitialStopLossConfig['method']>(
    initialStrategy?.stopLossConfig.method ?? 'ATR Multiple',
  )
  const [stopValue, setStopValue] = useState(
    initialStrategy?.stopLossConfig.value ?? '1.5x ATR(14)',
  )
  const [maxSlippageBps, setMaxSlippageBps] = useState(
    initialStrategy?.stopLossConfig.maxSlippageBps ?? 12,
  )
  const [breakEvenEnabled, setBreakEvenEnabled] = useState(
    initialStrategy?.breakEvenConfig.enabled ?? true,
  )
  const [triggerMultiple, setTriggerMultiple] = useState(
    initialStrategy?.breakEvenConfig.triggerMultiple ?? '1.25R',
  )
  const [atrLookback, setAtrLookback] = useState(
    initialStrategy?.breakEvenConfig.atrLookback ?? 14,
  )
  const [lockOffsetBps, setLockOffsetBps] = useState(
    initialStrategy?.breakEvenConfig.lockOffsetBps ?? 8,
  )
  const [paramValues, setParamValues] = useState(
    initialStrategy?.parameters ?? [
      { key: 'fastEma', label: 'Fast EMA Length', value: '21' },
      { key: 'slowEma', label: 'Slow EMA Length', value: '55' },
    ],
  )
  const [error, setError] = useState<string | null>(null)

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault()
    const trimmedName = name.trim()
    const trimmedVersion = version.trim()
    if (!trimmedName || !trimmedVersion) {
      setError('Strategy name and version are required.')
      return
    }
    if (!Number.isFinite(maxPositionPct) || maxPositionPct < 1 || maxPositionPct > 50) {
      setError('Max position size must be between 1% and 50%.')
      return
    }
    if (!Number.isFinite(maxDailyLossPct) || maxDailyLossPct < 0.2 || maxDailyLossPct > 15) {
      setError('Max daily loss must be between 0.2% and 15%.')
      return
    }
    if (
      !Number.isFinite(maxConcurrentTrades) ||
      maxConcurrentTrades < 1 ||
      maxConcurrentTrades > 10
    ) {
      setError('Concurrent trades must be between 1 and 10.')
      return
    }
    if (!Number.isFinite(maxSlippageBps) || maxSlippageBps < 1 || maxSlippageBps > 100) {
      setError('Max slippage must be between 1 and 100 bps.')
      return
    }
    if (!Number.isFinite(atrLookback) || atrLookback < 5 || atrLookback > 100) {
      setError('ATR lookback must be between 5 and 100 bars.')
      return
    }
    if (!Number.isFinite(lockOffsetBps) || lockOffsetBps < 0 || lockOffsetBps > 100) {
      setError('Lock offset must be between 0 and 100 bps.')
      return
    }

    const base: StrategyRecord = initialStrategy
      ? { ...initialStrategy }
      : {
          id: `strat-${Date.now()}`,
          name: trimmedName,
          version: trimmedVersion,
          instrument,
          pair: buildPair(instrument),
          direction,
          timeframe,
          status,
          overview: overview.trim(),
          netPnl: 0,
          winRatePct: 0,
          profitFactor: 0,
          maxDrawdownPct: 0,
          sharpe: 0,
          totalTrades: 0,
          expectancyUsd: 0,
          netPnlCurve: [
            { date: 'W1', netPnl: 0 },
            { date: 'W2', netPnl: 0 },
          ],
          tradeHistory: [],
          parameters: paramValues,
          riskConfig: {
            maxPositionPct,
            maxDailyLossPct,
            maxLeverage,
            maxConcurrentTrades,
          },
          stopLossConfig: {
            method: stopMethod,
            value: stopValue.trim() || '1.5x ATR(14)',
            maxSlippageBps,
          },
          breakEvenConfig: {
            enabled: breakEvenEnabled,
            triggerMultiple: triggerMultiple.trim() || '1.25R',
            atrLookback,
            lockOffsetBps,
          },
          validationHistory: [],
        }

    onSave({
      ...base,
      name: trimmedName,
      version: trimmedVersion,
      instrument,
      pair: buildPair(instrument),
      direction,
      timeframe,
      status: isLockedStatus && initialStrategy ? initialStrategy.status : status,
      overview: overview.trim(),
      parameters: paramValues,
      riskConfig: {
        maxPositionPct,
        maxDailyLossPct,
        maxLeverage,
        maxConcurrentTrades,
      },
      stopLossConfig: {
        method: stopMethod,
        value: stopValue.trim() || '1.5x ATR(14)',
        maxSlippageBps,
      },
      breakEvenConfig: {
        enabled: breakEvenEnabled,
        triggerMultiple: triggerMultiple.trim() || '1.25R',
        atrLookback,
        lockOffsetBps,
      },
    })
  }

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="strategy-modal-title"
      className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
    >
      <div className="flex max-h-[90vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-[#252c38] bg-[#13171e] shadow-2xl">
        <div className="flex items-center justify-between border-b border-[#252c38] px-5 py-4">
          <div>
            <h2
              id="strategy-modal-title"
              className="text-base font-semibold text-slate-100"
            >
              {mode === 'create'
                ? 'Create Strategy Configuration'
                : `Edit Configuration — ${initialStrategy?.name}`}
            </h2>
            <p className="mt-0.5 text-xs text-slate-400">
              UI sandbox configuration only. No live execution or exchange order routing.
            </p>
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close modal"
            className="rounded-lg border border-[#252c38] bg-[#181d26] p-1.5 text-slate-400 hover:text-white"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="flex-1 space-y-5 overflow-y-auto p-5 text-xs">
          {error && (
            <div className="flex items-center gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]">
              <AlertCircle className="h-4 w-4 shrink-0 text-[#ef4444]" />
              <span>{error}</span>
            </div>
          )}

          {/* Core Identity */}
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="space-y-1">
              <span className="font-medium text-slate-300">Strategy Name</span>
              <input
                type="text"
                value={name}
                onChange={(e) => setName(e.target.value)}
                placeholder="e.g. BTC Breakout Adaptive"
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
            <label className="space-y-1">
              <span className="font-medium text-slate-300">Version</span>
              <input
                type="text"
                value={version}
                onChange={(e) => setVersion(e.target.value)}
                placeholder="v0.1.0"
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              />
            </label>
          </div>

          <div className="grid gap-3 sm:grid-cols-4">
            <label className="space-y-1">
              <span className="font-medium text-slate-300">Instrument</span>
              <select
                value={instrument}
                onChange={(e) => setInstrument(e.target.value as StrategyInstrument)}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="BTC">BTC</option>
                <option value="ETH">ETH</option>
                <option value="PAXG">PAXG</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Direction</span>
              <select
                value={direction}
                onChange={(e) => setDirection(e.target.value as StrategyDirection)}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="Both">Both</option>
                <option value="Long">Long</option>
                <option value="Short">Short</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Timeframe</span>
              <select
                value={timeframe}
                onChange={(e) => setTimeframe(e.target.value as StrategyTimeframe)}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="5M">5M</option>
                <option value="15M">15M</option>
                <option value="1H">1H</option>
                <option value="4H">4H</option>
                <option value="1D">1D</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">Lifecycle Status</span>
              <select
                value={status}
                disabled={isLockedStatus}
                onChange={(e) => setStatus(e.target.value as StrategyLifecycleStatus)}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100 outline-none focus:border-[#9fe870] disabled:cursor-not-allowed disabled:opacity-65"
              >
                {isLockedStatus && initialStrategy ? (
                  <option value={initialStrategy.status}>
                    {initialStrategy.status} (Locked in Demo)
                  </option>
                ) : (
                  EDITABLE_STATUSES.map((s) => (
                    <option key={s} value={s}>
                      {s}
                    </option>
                  ))
                )}
              </select>
            </label>
          </div>

          <p className="text-[11px] text-slate-500">
            Note: Live strategy activation and real-trading approval are disabled in this frontend demo.
          </p>

          <label className="block space-y-1">
            <span className="font-medium text-slate-300">Overview</span>
            <textarea
              rows={2}
              value={overview}
              onChange={(e) => setOverview(e.target.value)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>

          {/* Strategy Parameters */}
          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5">
            <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
              Strategy Parameters
            </h3>
            <div className="mt-2.5 grid gap-3 sm:grid-cols-2">
              {paramValues.map((param, idx) => (
                <label key={param.key} className="space-y-1">
                  <span className="text-slate-400">{param.label}</span>
                  <input
                    type="text"
                    value={param.value}
                    onChange={(e) => {
                      const next = [...paramValues]
                      next[idx] = { ...param, value: e.target.value }
                      setParamValues(next)
                    }}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
              ))}
            </div>
          </div>

          {/* Risk & Stop-Loss */}
          <div className="grid gap-3 sm:grid-cols-2">
            <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5 space-y-2.5">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                Risk Configuration
              </h3>
              <div className="grid grid-cols-2 gap-2.5">
                <label className="space-y-1">
                  <span className="text-slate-400">Max Position (%)</span>
                  <input
                    type="number"
                    min={1}
                    max={100}
                    step={0.5}
                    value={maxPositionPct}
                    onChange={(e) => setMaxPositionPct(Number(e.target.value))}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Max Daily Loss (%)</span>
                  <input
                    type="number"
                    min={0.1}
                    max={25}
                    step={0.1}
                    value={maxDailyLossPct}
                    onChange={(e) => setMaxDailyLossPct(Number(e.target.value))}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Leverage Cap</span>
                  <input
                    type="text"
                    value={maxLeverage}
                    onChange={(e) => setMaxLeverage(e.target.value)}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Max Concurrent</span>
                  <input
                    type="number"
                    min={1}
                    max={20}
                    value={maxConcurrentTrades}
                    onChange={(e) => setMaxConcurrentTrades(Number(e.target.value))}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
              </div>
            </div>

            <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5 space-y-2.5">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                Initial Stop-Loss
              </h3>
              <label className="block space-y-1">
                <span className="text-slate-400">Stop Method</span>
                <select
                  value={stopMethod}
                  onChange={(e) =>
                    setStopMethod(e.target.value as InitialStopLossConfig['method'])
                  }
                  className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100 outline-none focus:border-[#9fe870]"
                >
                  <option value="ATR Multiple">ATR Multiple</option>
                  <option value="Fixed Percentage">Fixed Percentage</option>
                  <option value="Swing Structure">Swing Structure</option>
                </select>
              </label>
              <div className="grid grid-cols-2 gap-2.5">
                <label className="space-y-1">
                  <span className="text-slate-400">Stop Value</span>
                  <input
                    type="text"
                    value={stopValue}
                    onChange={(e) => setStopValue(e.target.value)}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
                <label className="space-y-1">
                  <span className="text-slate-400">Max Slippage (bps)</span>
                  <input
                    type="number"
                    min={1}
                    max={200}
                    value={maxSlippageBps}
                    onChange={(e) => setMaxSlippageBps(Number(e.target.value))}
                    className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                  />
                </label>
              </div>
            </div>
          </div>

          {/* Volatility-Adaptive Break-Even Settings */}
          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5 space-y-2.5">
            <div className="flex items-center justify-between">
              <h3 className="text-xs font-semibold uppercase tracking-wider text-slate-300">
                Volatility-Adaptive Break-Even Settings
              </h3>
              <label className="inline-flex cursor-pointer items-center gap-2 text-slate-200">
                <input
                  type="checkbox"
                  checked={breakEvenEnabled}
                  onChange={(e) => setBreakEvenEnabled(e.target.checked)}
                  className="h-3.5 w-3.5 accent-[#9fe870]"
                />
                <span>Enabled</span>
              </label>
            </div>
            <div className="grid gap-2.5 sm:grid-cols-3">
              <label className="space-y-1">
                <span className="text-slate-400">Trigger Multiple</span>
                <input
                  type="text"
                  value={triggerMultiple}
                  onChange={(e) => setTriggerMultiple(e.target.value)}
                  className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                />
              </label>
              <label className="space-y-1">
                <span className="text-slate-400">ATR Lookback (bars)</span>
                <input
                  type="number"
                  min={5}
                  max={100}
                  value={atrLookback}
                  onChange={(e) => setAtrLookback(Number(e.target.value))}
                  className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                />
              </label>
              <label className="space-y-1">
                <span className="text-slate-400">Lock Offset (bps)</span>
                <input
                  type="number"
                  min={0}
                  max={100}
                  value={lockOffsetBps}
                  onChange={(e) => setLockOffsetBps(Number(e.target.value))}
                  className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                />
              </label>
            </div>
          </div>

          <div className="flex items-center justify-end gap-2.5 border-t border-[#252c38] pt-4">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg border border-[#252c38] bg-[#161b23] px-4 py-2 font-medium text-slate-300 hover:text-white"
            >
              Cancel
            </button>
            <button
              type="submit"
              className="rounded-lg bg-[#9fe870] px-4 py-2 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d]"
            >
              {mode === 'create' ? 'Create Demo Strategy' : 'Save Changes'}
            </button>
          </div>
        </form>
      </div>
    </div>
  )
}
