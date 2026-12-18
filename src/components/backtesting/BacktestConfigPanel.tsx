import { Play, ShieldAlert, SlidersHorizontal, Workflow } from 'lucide-react'
import { useState } from 'react'
import type {
  BacktestExecutionTiming,
  BacktestIncompleteDataPolicy,
  BacktestRunMode,
  CreateBacktestRunRequest,
  CreateWalkForwardRequest,
  StrategyResponse,
  StrategyVersionResponse,
} from '../../types/backendDomain'

export interface BacktestStrategyVersionOption {
  strategy: StrategyResponse
  version: StrategyVersionResponse
}

const SUPPORTED_INSTRUMENTS = [
  { symbol: 'BTCUSD', label: 'BTC / BTCUSD' },
  { symbol: 'ETHUSD', label: 'ETH / ETHUSD' },
  { symbol: 'PAXGUSD', label: 'PAXG / PAXGUSD' },
] as const

const SUPPORTED_TIMEFRAMES = ['1m', '5m', '15m', '30m', '1h', '4h', '1d'] as const

interface BacktestConfigPanelProps {
  versionOptions: BacktestStrategyVersionOption[]
  selectedVersionUuid: string
  onSelectVersion: (uuid: string) => void
  canExecute: boolean
  submitting: boolean
  onRunBacktest: (request: CreateBacktestRunRequest) => Promise<void>
  onRunWalkForward: (request: CreateWalkForwardRequest) => Promise<void>
}

function defaultDateRange(): { startDate: string; endDate: string } {
  const end = new Date()
  const start = new Date(end.getTime() - 30 * 24 * 60 * 60 * 1000)
  return {
    startDate: start.toISOString().slice(0, 10),
    endDate: end.toISOString().slice(0, 10),
  }
}

export function BacktestConfigPanel({
  versionOptions,
  selectedVersionUuid,
  onSelectVersion,
  canExecute,
  submitting,
  onRunBacktest,
  onRunWalkForward,
}: BacktestConfigPanelProps) {
  const defaults = defaultDateRange()
  const [instruments, setInstruments] = useState<string[]>(['BTCUSD'])
  const [timeframe, setTimeframe] = useState<string>('1h')
  const [startDate, setStartDate] = useState<string>(defaults.startDate)
  const [endDate, setEndDate] = useState<string>(defaults.endDate)
  const [initialCapital, setInitialCapital] = useState<string>('10000')
  const [runMode, setRunMode] = useState<BacktestRunMode>('FULL')
  const [executionTiming, setExecutionTiming] = useState<BacktestExecutionTiming>('NEXT_BAR_OPEN')
  const [incompleteDataPolicy, setIncompleteDataPolicy] =
    useState<BacktestIncompleteDataPolicy>('MARK_DEGRADED')
  const [showAdvanced, setShowAdvanced] = useState(false)

  // Cost & risk controls matching Python simulator + backend caps
  const [makerFeeBps, setMakerFeeBps] = useState<string>('2')
  const [takerFeeBps, setTakerFeeBps] = useState<string>('5')
  const [slippageBps, setSlippageBps] = useState<string>('3')
  const [includeFunding, setIncludeFunding] = useState<boolean>(true)
  const [riskPerTradePct, setRiskPerTradePct] = useState<string>('0.5')
  const [maxDailyLossPct, setMaxDailyLossPct] = useState<string>('2.0')
  const [emergencyLossPct, setEmergencyLossPct] = useState<string>('3.0')
  const [maxDrawdownPct, setMaxDrawdownPct] = useState<string>('8.0')
  const [maxLeverage, setMaxLeverage] = useState<string>('5')

  // Walk-forward controls
  const [foldCount, setFoldCount] = useState<string>('3')
  const [inSampleDays, setInSampleDays] = useState<string>('20')
  const [outOfSampleDays, setOutOfSampleDays] = useState<string>('10')
  const [splitMethod, setSplitMethod] = useState<'ROLLING' | 'ANCHORED'>('ROLLING')
  const [validationNote, setValidationNote] = useState<string | null>(null)

  const selectedOption = versionOptions.find(
    (opt) => opt.version.externalUuid === selectedVersionUuid,
  )
  const selectedIsImmutable = Boolean(selectedOption?.version.immutable)

  const toggleInstrument = (symbol: string) => {
    setInstruments((prev) => {
      if (prev.includes(symbol)) {
        return prev.length > 1 ? prev.filter((item) => item !== symbol) : prev
      }
      return [...prev, symbol]
    })
  }

  const handleSubmitBacktest = async (event: React.FormEvent) => {
    event.preventDefault()
    setValidationNote(null)
    if (!selectedVersionUuid) {
      setValidationNote('Select an immutable strategy version first.')
      return
    }
    if (!selectedIsImmutable) {
      setValidationNote(
        'Selected strategy version is still mutable. Lock an immutable version in Strategies before running backtests.',
      )
      return
    }
    if (!startDate || !endDate || startDate >= endDate) {
      setValidationNote('End date must be strictly after start date.')
      return
    }

    await onRunBacktest({
      strategyVersionUuid: selectedVersionUuid,
      instruments,
      timeframe,
      startDateUtc: `${startDate}T00:00:00Z`,
      endDateUtc: `${endDate}T23:59:59Z`,
      initialCapital: Number(initialCapital) || 10000,
      settlementCurrency: 'INR',
      runMode,
      executionTiming,
      sameBarConflictPolicy: 'CONSERVATIVE_STOP_FIRST',
      incompleteDataPolicy,
      makerFeeBps: Number(makerFeeBps) || 0,
      takerFeeBps: Number(takerFeeBps) || 0,
      slippageBps: Number(slippageBps) || 0,
      includeFunding,
      feeScheduleAvailable: true,
      riskPerTradePct: Number(riskPerTradePct) || 0.5,
      maxDailyLossPct: Number(maxDailyLossPct) || 2.0,
      emergencyLossPct: Number(emergencyLossPct) || 3.0,
      maxDrawdownPct: Number(maxDrawdownPct) || 8.0,
      maxLeverage: Number(maxLeverage) || 5,
      autoExecute: true,
    })
  }

  const handleSubmitWalkForward = async () => {
    setValidationNote(null)
    if (!selectedVersionUuid || !selectedIsImmutable) {
      setValidationNote(
        'Walk-forward validation requires a locked immutable strategy version.',
      )
      return
    }
    if (!startDate) {
      setValidationNote('Provide a start date for walk-forward evaluation.')
      return
    }
    await onRunWalkForward({
      strategyVersionUuid: selectedVersionUuid,
      instruments,
      timeframe,
      splitMethod,
      foldCount: Math.max(2, Math.min(12, Number(foldCount) || 3)),
      inSampleDays: Math.max(1, Number(inSampleDays) || 20),
      outOfSampleDays: Math.max(1, Number(outOfSampleDays) || 10),
      startDateUtc: `${startDate}T00:00:00Z`,
      initialCapital: Number(initialCapital) || 10000,
      makerFeeBps: Number(makerFeeBps) || 0,
      takerFeeBps: Number(takerFeeBps) || 0,
      slippageBps: Number(slippageBps) || 0,
      riskPerTradePct: Number(riskPerTradePct) || 0.5,
      maxLeverage: Number(maxLeverage) || 5,
    })
  }

  return (
    <form
      onSubmit={handleSubmitBacktest}
      noValidate
      className="rounded-xl border border-[#252c38] bg-[#13171e] p-4"
    >
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3">
        <div>
          <h2 className="text-sm font-semibold text-slate-100">
            Hybrid Backtest & Walk-Forward Configuration
          </h2>
          <p className="mt-0.5 text-xs text-slate-400">
            Research &amp; simulation only · Closed historical candles (UTC → IST) · Delta India
            contract specs · Zero live/paper side effects
          </p>
        </div>
        <button
          type="button"
          onClick={() => setShowAdvanced((prev) => !prev)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 text-xs font-medium text-slate-300 transition-colors hover:border-[#323c4c] hover:text-slate-100"
        >
          <SlidersHorizontal className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
          {showAdvanced ? 'Hide Costs, Risk & WF' : 'Costs, Risk & Walk-Forward'}
        </button>
      </div>

      <div className="mt-4 grid gap-3 sm:grid-cols-2 lg:grid-cols-4">
        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Strategy Version (Immutable)</span>
          <select
            value={selectedVersionUuid}
            onChange={(e) => onSelectVersion(e.target.value)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          >
            {versionOptions.length === 0 ? (
              <option value="">No strategy versions found</option>
            ) : (
              versionOptions.map(({ strategy, version }) => (
                <option key={version.externalUuid} value={version.externalUuid}>
                  {strategy.name} · v{version.versionSemver} (
                  {version.immutable ? version.lifecycleState : 'MUTABLE DRAFT'})
                </option>
              ))
            )}
          </select>
        </label>

        <div className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Instruments (Approved Set)</span>
          <div className="flex flex-wrap gap-1.5">
            {SUPPORTED_INSTRUMENTS.map((inst) => {
              const active = instruments.includes(inst.symbol)
              return (
                <button
                  key={inst.symbol}
                  type="button"
                  onClick={() => toggleInstrument(inst.symbol)}
                  aria-pressed={active}
                  className={`rounded-lg border px-2.5 py-1.5 text-[11px] font-medium transition-colors ${
                    active
                      ? 'border-[#9fe870]/60 bg-[#9fe870]/15 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#0b0d12] text-slate-400 hover:text-slate-200'
                  }`}
                >
                  {inst.symbol}
                </button>
              )
            })}
          </div>
        </div>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Timeframe</span>
          <select
            value={timeframe}
            onChange={(e) => setTimeframe(e.target.value)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          >
            {SUPPORTED_TIMEFRAMES.map((tf) => (
              <option key={tf} value={tf}>
                {tf}
              </option>
            ))}
          </select>
        </label>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Virtual Capital (INR)</span>
          <input
            type="number"
            min={1}
            step="100"
            value={initialCapital}
            onChange={(e) => setInitialCapital(e.target.value)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          />
        </label>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Start Date (UTC)</span>
          <input
            type="date"
            value={startDate}
            onChange={(e) => setStartDate(e.target.value)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          />
        </label>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">End Date (UTC)</span>
          <input
            type="date"
            value={endDate}
            onChange={(e) => setEndDate(e.target.value)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          />
        </label>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Fill Timing Assumption</span>
          <select
            value={executionTiming}
            onChange={(e) => setExecutionTiming(e.target.value as BacktestExecutionTiming)}
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          >
            <option value="NEXT_BAR_OPEN">NEXT_BAR_OPEN (Leakage-Free Default)</option>
            <option value="SIGNAL_BAR_CLOSE">SIGNAL_BAR_CLOSE</option>
          </select>
        </label>

        <label className="flex flex-col gap-1 text-xs">
          <span className="font-medium text-slate-300">Incomplete Candle Policy</span>
          <select
            value={incompleteDataPolicy}
            onChange={(e) =>
              setIncompleteDataPolicy(e.target.value as BacktestIncompleteDataPolicy)
            }
            className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
          >
            <option value="MARK_DEGRADED">MARK_DEGRADED (Flag Missing Intervals)</option>
            <option value="REJECT">REJECT (Fail Closed on Gaps)</option>
          </select>
        </label>
      </div>

      {showAdvanced && (
        <div className="mt-4 space-y-3 rounded-lg border border-[#252c38] bg-[#0b0d12]/70 p-3">
          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Run Mode</span>
              <select
                value={runMode}
                onChange={(e) => setRunMode(e.target.value as BacktestRunMode)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              >
                <option value="FULL">FULL</option>
                <option value="IN_SAMPLE">IN_SAMPLE</option>
                <option value="OUT_OF_SAMPLE">OUT_OF_SAMPLE</option>
              </select>
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Maker Fee (bps)</span>
              <input
                type="number"
                step="0.5"
                min={0}
                value={makerFeeBps}
                onChange={(e) => setMakerFeeBps(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Taker Fee (bps)</span>
              <input
                type="number"
                step="0.5"
                min={0}
                value={takerFeeBps}
                onChange={(e) => setTakerFeeBps(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Slippage (bps)</span>
              <input
                type="number"
                step="0.5"
                min={0}
                value={slippageBps}
                onChange={(e) => setSlippageBps(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex items-center gap-2 pt-4 text-xs text-slate-300">
              <input
                type="checkbox"
                checked={includeFunding}
                onChange={(e) => setIncludeFunding(e.target.checked)}
                className="accent-[#9fe870]"
              />
              Apply 8h Funding Schedule
            </label>
          </div>

          <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Risk / Trade (%)</span>
              <input
                type="number"
                step="0.1"
                min={0.01}
                value={riskPerTradePct}
                onChange={(e) => setRiskPerTradePct(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">IST Daily Loss Lock (%)</span>
              <input
                type="number"
                step="0.1"
                min={0.1}
                value={maxDailyLossPct}
                onChange={(e) => setMaxDailyLossPct(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Emergency Loss Halt (%)</span>
              <input
                type="number"
                step="0.1"
                min={0.1}
                value={emergencyLossPct}
                onChange={(e) => setEmergencyLossPct(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Max Drawdown Halt (%)</span>
              <input
                type="number"
                step="0.1"
                min={0.1}
                value={maxDrawdownPct}
                onChange={(e) => setMaxDrawdownPct(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Max Leverage (x)</span>
              <input
                type="number"
                step="1"
                min={1}
                max={50}
                value={maxLeverage}
                onChange={(e) => setMaxLeverage(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
          </div>

          <div className="grid gap-3 border-t border-[#252c38] pt-3 sm:grid-cols-2 lg:grid-cols-4">
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">WF Split Method</span>
              <select
                value={splitMethod}
                onChange={(e) => setSplitMethod(e.target.value as 'ROLLING' | 'ANCHORED')}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              >
                <option value="ROLLING">ROLLING</option>
                <option value="ANCHORED">ANCHORED</option>
              </select>
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">WF Folds (2–12)</span>
              <input
                type="number"
                min={2}
                max={12}
                value={foldCount}
                onChange={(e) => setFoldCount(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">In-Sample Days / Fold</span>
              <input
                type="number"
                min={1}
                value={inSampleDays}
                onChange={(e) => setInSampleDays(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
            <label className="flex flex-col gap-1 text-xs">
              <span className="text-slate-400">Out-of-Sample Days / Fold</span>
              <input
                type="number"
                min={1}
                value={outOfSampleDays}
                onChange={(e) => setOutOfSampleDays(e.target.value)}
                className="rounded border border-[#252c38] bg-[#13171e] px-2 py-1.5 text-xs text-slate-100"
              />
            </label>
          </div>
        </div>
      )}

      {!selectedIsImmutable && selectedVersionUuid && (
        <div className="mt-3 flex items-center gap-2 rounded-lg border border-amber-500/35 bg-amber-500/10 px-3 py-2 text-xs text-amber-200">
          <ShieldAlert className="h-4 w-4 shrink-0" aria-hidden="true" />
          <span>
            This version is currently a mutable draft (`isImmutable=false`). Only locked
            immutable strategy versions can be backtested for reproducibility.
          </span>
        </div>
      )}

      {validationNote && (
        <div className="mt-3 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-3 py-2 text-xs text-[#fca5a5]">
          {validationNote}
        </div>
      )}

      <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] pt-3">
        <span className="text-[11px] text-slate-400">
          Conflict policy: <span className="text-slate-200">CONSERVATIVE_STOP_FIRST</span> · Same-bar
          SL wins over TP
        </span>
        <div className="flex flex-wrap items-center gap-2">
          <button
            type="button"
            disabled={!canExecute || submitting || !selectedIsImmutable}
            onClick={() => void handleSubmitWalkForward()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-[#323c4c] disabled:cursor-not-allowed disabled:opacity-50"
          >
            <Workflow className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            Run Walk-Forward
          </button>
          <button
            type="submit"
            disabled={!canExecute || submitting || !selectedIsImmutable}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3.5 py-1.5 text-xs font-semibold text-[#0b0d12] transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
          >
            <Play className="h-3.5 w-3.5" aria-hidden="true" />
            {submitting ? 'Running Simulation...' : 'Run Hybrid Backtest'}
          </button>
        </div>
      </div>
    </form>
  )
}
