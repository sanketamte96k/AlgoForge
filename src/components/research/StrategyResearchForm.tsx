import { AlertCircle, Check, Plus, RotateCcw, Save } from 'lucide-react'
import { useState } from 'react'
import type { FormEvent } from 'react'
import {
  INDICATOR_CATALOG,
  RESEARCH_STRATEGY_TYPES,
  RESEARCH_TIMEFRAMES,
} from '../../services/mockResearchData'
import type {
  IndicatorId,
  ResearchDirection,
  ResearchExperiment,
  ResearchInstrument,
  ResearchParameter,
  ResearchStrategyType,
  ResearchTimeframe,
} from '../../types/research'

export interface ResearchFormPayload {
  name: string
  instrument: ResearchInstrument
  direction: ResearchDirection
  timeframe: ResearchTimeframe
  strategyType: ResearchStrategyType
  entryConditions: string
  exitConditions: string
  indicators: IndicatorId[]
  parameters: ResearchParameter[]
}

interface StrategyResearchFormProps {
  editingExperiment: ResearchExperiment | null
  savedNotice: string | null
  onCancelEdit: () => void
  onSaveExperiment: (payload: ResearchFormPayload) => void
}

const DEFAULT_PARAMETERS: ResearchParameter[] = [
  { key: 'fastPeriod', label: 'Fast Period', value: '20' },
  { key: 'slowPeriod', label: 'Slow Period', value: '50' },
  { key: 'rsiThreshold', label: 'RSI Filter', value: '55' },
  { key: 'atrStopMult', label: 'ATR Stop Mult', value: '1.8' },
]

export function StrategyResearchForm({
  editingExperiment,
  savedNotice,
  onCancelEdit,
  onSaveExperiment,
}: StrategyResearchFormProps) {
  const [name, setName] = useState(editingExperiment?.name ?? '')
  const [instrument, setInstrument] = useState<ResearchInstrument>(
    editingExperiment?.instrument ?? 'BTC',
  )
  const [direction, setDirection] = useState<ResearchDirection>(
    editingExperiment?.direction ?? 'Both',
  )
  const [timeframe, setTimeframe] = useState<ResearchTimeframe>(
    editingExperiment?.timeframe ?? '1h',
  )
  const [strategyType, setStrategyType] = useState<ResearchStrategyType>(
    editingExperiment?.strategyType ?? 'Trend Following',
  )
  const [entryConditions, setEntryConditions] = useState(
    editingExperiment?.entryConditions ??
      'EMA(20) crosses above EMA(50) while ADX(14) > 22',
  )
  const [exitConditions, setExitConditions] = useState(
    editingExperiment?.exitConditions ??
      'Trailing 1.8x ATR(14) stop or opposite EMA crossover',
  )
  const [indicators, setIndicators] = useState<IndicatorId[]>(
    editingExperiment?.indicators ?? ['ema_20_50', 'adx_14', 'atr_14'],
  )
  const [parameters, setParameters] = useState<ResearchParameter[]>(
    editingExperiment && editingExperiment.parameters.length > 0
      ? editingExperiment.parameters
      : DEFAULT_PARAMETERS,
  )
  const [error, setError] = useState<string | null>(null)

  const resetForm = () => {
    setName('')
    setInstrument('BTC')
    setDirection('Both')
    setTimeframe('1h')
    setStrategyType('Trend Following')
    setEntryConditions('EMA(20) crosses above EMA(50) while ADX(14) > 22')
    setExitConditions('Trailing 1.8x ATR(14) stop or opposite EMA crossover')
    setIndicators(['ema_20_50', 'adx_14', 'atr_14'])
    setParameters(DEFAULT_PARAMETERS)
    setError(null)
    onCancelEdit()
  }

  const toggleIndicator = (id: IndicatorId) => {
    setIndicators((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    )
  }

  const handleAddParameter = () => {
    setParameters((prev) => [
      ...prev,
      {
        key: `param_${prev.length + 1}`,
        label: `Custom Param ${prev.length + 1}`,
        value: '14',
      },
    ])
  }

  const handleSubmit = (e: FormEvent) => {
    e.preventDefault()
    if (!name.trim()) {
      setError('Please enter a research experiment name.')
      return
    }
    if (indicators.length === 0) {
      setError('Select at least one indicator for the research blueprint.')
      return
    }

    setError(null)
    onSaveExperiment({
      name: name.trim(),
      instrument,
      direction,
      timeframe,
      strategyType,
      entryConditions: entryConditions.trim(),
      exitConditions: exitConditions.trim(),
      indicators,
      parameters,
    })

    if (!editingExperiment) {
      setName('')
    } else {
      onCancelEdit()
      setName('')
    }
  }

  return (
    <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-5">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-3.5">
        <div>
          <div className="flex items-center gap-2">
            <h2 className="text-sm font-semibold text-slate-100">
              {editingExperiment
                ? `Editing Experiment: ${editingExperiment.name} (${editingExperiment.version})`
                : 'Strategy Research Configuration'}
            </h2>
            <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400">
              DEMO DATA
            </span>
          </div>
          <p className="mt-0.5 text-xs text-slate-400">
            Configure hypothesis parameters and save simulated experiments to local browser state.
          </p>
        </div>

        {editingExperiment && (
          <button
            type="button"
            onClick={resetForm}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-white"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            New Experiment
          </button>
        )}
      </div>

      <form onSubmit={handleSubmit} className="mt-4 space-y-4 text-xs">
        {error && (
          <div className="flex items-center gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-2 text-[#fca5a5]">
            <AlertCircle className="h-4 w-4 shrink-0 text-[#ef4444]" />
            <span>{error}</span>
          </div>
        )}

        {savedNotice && (
          <div className="flex items-center gap-2 rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/10 px-3 py-2 text-[#9fe870]">
            <Check className="h-4 w-4 shrink-0" />
            <span>{savedNotice}</span>
          </div>
        )}

        {/* Row 1: Identity & Core Selection */}
        <div className="grid gap-3 md:grid-cols-2 xl:grid-cols-5">
          <label className="space-y-1 xl:col-span-2">
            <span className="font-medium text-slate-300">Research Name</span>
            <input
              type="text"
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. BTC Volatility Squeeze v1"
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
            />
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Instrument</span>
            <select
              value={instrument}
              onChange={(e) => setInstrument(e.target.value as ResearchInstrument)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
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
              onChange={(e) => setDirection(e.target.value as ResearchDirection)}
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
              value={timeframe}
              onChange={(e) => setTimeframe(e.target.value as ResearchTimeframe)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            >
              {RESEARCH_TIMEFRAMES.map((tf) => (
                <option key={tf} value={tf}>
                  {tf}
                </option>
              ))}
            </select>
          </label>
        </div>

        {/* Row 2: Strategy Type + Conditions */}
        <div className="grid gap-3 lg:grid-cols-3">
          <label className="space-y-1">
            <span className="font-medium text-slate-300">Strategy Type</span>
            <select
              value={strategyType}
              onChange={(e) =>
                setStrategyType(e.target.value as ResearchStrategyType)
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              {RESEARCH_STRATEGY_TYPES.map((st) => (
                <option key={st} value={st}>
                  {st}
                </option>
              ))}
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Entry Conditions</span>
            <input
              type="text"
              value={entryConditions}
              onChange={(e) => setEntryConditions(e.target.value)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Exit Conditions</span>
            <input
              type="text"
              value={exitConditions}
              onChange={(e) => setExitConditions(e.target.value)}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>
        </div>

        {/* Row 3: Indicator Selection */}
        <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5">
          <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
            Indicator Selection
          </span>
          <div className="mt-2.5 flex flex-wrap gap-2">
            {INDICATOR_CATALOG.map((ind) => {
              const selected = indicators.includes(ind.id)
              return (
                <button
                  key={ind.id}
                  type="button"
                  onClick={() => toggleIndicator(ind.id)}
                  className={`inline-flex items-center gap-1.5 rounded-lg border px-3 py-1.5 text-xs font-medium transition-colors ${
                    selected
                      ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
                  }`}
                >
                  <span
                    className={`h-2 w-2 rounded-full ${
                      selected ? 'bg-[#9fe870]' : 'bg-slate-600'
                    }`}
                  />
                  {ind.name}
                </button>
              )
            })}
          </div>
        </div>

        {/* Row 4: Parameter Configuration */}
        <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-3.5">
          <div className="flex items-center justify-between">
            <span className="text-[11px] font-semibold uppercase tracking-wider text-slate-400">
              Parameter Configuration
            </span>
            <button
              type="button"
              onClick={handleAddParameter}
              className="inline-flex items-center gap-1 text-[11px] font-medium text-[#9fe870] hover:underline"
            >
              <Plus className="h-3 w-3" />
              Add Parameter
            </button>
          </div>
          <div className="mt-2.5 grid gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
            {parameters.map((param, idx) => (
              <div
                key={param.key}
                className="rounded-lg border border-[#252c38] bg-[#13171e] p-2.5 space-y-1.5"
              >
                <input
                  type="text"
                  aria-label="Parameter label"
                  value={param.label}
                  onChange={(e) => {
                    const next = [...parameters]
                    next[idx] = { ...param, label: e.target.value }
                    setParameters(next)
                  }}
                  className="w-full bg-transparent text-[11px] font-medium text-slate-400 outline-none focus:text-slate-200"
                />
                <input
                  type="text"
                  aria-label={`${param.label} value`}
                  value={param.value}
                  onChange={(e) => {
                    const next = [...parameters]
                    next[idx] = { ...param, value: e.target.value }
                    setParameters(next)
                  }}
                  className="w-full rounded border border-[#252c38] bg-[#0b0d10] px-2 py-1 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
                />
              </div>
            ))}
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3 pt-1">
          <span className="text-[11px] text-slate-500">
            Simulated research configuration only — generates deterministic DEMO metrics on save.
          </span>
          <button
            type="submit"
            className="inline-flex items-center gap-2 rounded-lg bg-[#9fe870] px-4 py-2 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d]"
          >
            <Save className="h-4 w-4" aria-hidden="true" />
            {editingExperiment ? 'Save New Version' : 'Save Experiment'}
          </button>
        </div>
      </form>
    </section>
  )
}
