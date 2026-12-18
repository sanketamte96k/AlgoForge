import { Ban, GitCompare, Play, RefreshCw, ShieldAlert } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { DataStateBanner } from '../components/DataStateBanner'
import { PageHeader } from '../components/PageHeader'
import {
  BacktestConfigPanel,
  type BacktestStrategyVersionOption,
} from '../components/backtesting/BacktestConfigPanel'
import { BacktestResultsWorkspace } from '../components/backtesting/BacktestResultsWorkspace'
import { useDemoAuth } from '../context/demoAuth'
import { backtestingApi } from '../services/backtestingApi'
import { strategyApi } from '../services/strategyApi'
import type {
  BacktestEquityPointResponse,
  BacktestRiskEventResponse,
  BacktestRunResponse,
  BacktestStatus,
  BacktestTradeResponse,
  BacktestVersionComparisonResponse,
  CreateBacktestRunRequest,
  CreateWalkForwardRequest,
  WalkForwardRunResponse,
} from '../types/backendDomain'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { formatInr, formatNotificationTimestampIst, formatSignedPercent } from '../utils/formatters'

const STATUS_BADGES: Record<BacktestStatus, string> = {
  QUEUED: 'border-sky-400/35 bg-sky-500/10 text-sky-200',
  RUNNING: 'border-amber-400/35 bg-amber-500/10 text-amber-200',
  COMPLETED: 'border-[#22c55e]/35 bg-[#22c55e]/10 text-[#4ade80]',
  FAILED: 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#f87171]',
  CANCELLED: 'border-slate-500/35 bg-slate-500/10 text-slate-300',
}

export function BacktestingPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadResearch = hasBackendSession && hasPermission('RESEARCH_READ')
  const canExecuteResearch = hasBackendSession && hasPermission('RESEARCH_EXECUTE')
  const canReadStrategies = hasBackendSession && hasPermission('STRATEGY_READ')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [actionMessage, setActionMessage] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const [versionOptions, setVersionOptions] = useState<BacktestStrategyVersionOption[]>([])
  const [selectedVersionUuid, setSelectedVersionUuid] = useState('')

  const [runs, setRuns] = useState<BacktestRunResponse[]>([])
  const [selectedRunUuid, setSelectedRunUuid] = useState<string>('')
  const [compareIds, setCompareIds] = useState<string[]>([])
  const [comparison, setComparison] = useState<BacktestVersionComparisonResponse | null>(null)

  const [trades, setTrades] = useState<BacktestTradeResponse[]>([])
  const [equityCurve, setEquityCurve] = useState<BacktestEquityPointResponse[]>([])
  const [riskEvents, setRiskEvents] = useState<BacktestRiskEventResponse[]>([])
  const [walkForwardRuns, setWalkForwardRuns] = useState<WalkForwardRunResponse[]>([])

  const requestSeqRef = useRef(0)

  const loadRunArtifacts = useCallback(async (run: BacktestRunResponse | null) => {
    if (!run) {
      setTrades([])
      setEquityCurve([])
      setRiskEvents([])
      setWalkForwardRuns([])
      return
    }
    const [tradesPage, eqPage, riskPage, wfPage] = await Promise.all([
      backtestingApi.getTrades(run.runUuid, 0, 200).catch(() => null),
      backtestingApi.getEquityCurve(run.runUuid, 0, 500).catch(() => null),
      backtestingApi.getRiskEvents(run.runUuid, 0, 200).catch(() => null),
      backtestingApi.listWalkForwardRuns(run.strategyVersionUuid, 0, 20).catch(() => null),
    ])
    setTrades(tradesPage?.items ?? [])
    setEquityCurve(eqPage?.items ?? [])
    setRiskEvents(riskPage?.items ?? [])
    setWalkForwardRuns(wfPage?.items ?? [])
  }, [])

  const loadBacktestingState = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account to configure, execute, and audit persisted hybrid backtests.',
      )
      return
    }
    if (!canReadResearch) {
      setViewState('unauthorized')
      setErrorMessage('Missing RESEARCH_READ permission for Backtesting.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    try {
      const [runsPage, strategiesPage] = await Promise.all([
        backtestingApi.listRuns({ page: 0, size: 25 }),
        canReadStrategies ? strategyApi.listStrategies({ page: 0, size: 50 }) : Promise.resolve(null),
      ])
      if (seq !== requestSeqRef.current) return

      let options: BacktestStrategyVersionOption[] = []
      if (strategiesPage && strategiesPage.items.length > 0) {
        const versionPages = await Promise.all(
          strategiesPage.items.slice(0, 15).map((s) =>
            strategyApi.listVersions(s.externalUuid, { page: 0, size: 20 }).catch(() => null),
          ),
        )
        if (seq !== requestSeqRef.current) return
        options = strategiesPage.items.flatMap((strategy, idx) => {
          const vp = versionPages[idx]
          return vp ? vp.items.map((version) => ({ strategy, version })) : []
        })
      }
      setVersionOptions(options)
      if (!selectedVersionUuid && options.length > 0) {
        const preferred = options.find((o) => o.version.immutable) ?? options[0]
        setSelectedVersionUuid(preferred.version.externalUuid)
      }

      setRuns(runsPage.items)
      const activeRun =
        runsPage.items.find((r) => r.runUuid === selectedRunUuid) ?? runsPage.items[0] ?? null
      setSelectedRunUuid(activeRun ? activeRun.runUuid : '')
      await loadRunArtifacts(activeRun)
      if (seq !== requestSeqRef.current) return

      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [
    hasBackendSession,
    canReadResearch,
    canReadStrategies,
    selectedRunUuid,
    selectedVersionUuid,
    loadRunArtifacts,
  ])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadBacktestingState()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadBacktestingState])

  const selectedRun = runs.find((r) => r.runUuid === selectedRunUuid) ?? null

  const handleSelectRun = async (run: BacktestRunResponse) => {
    setSelectedRunUuid(run.runUuid)
    await loadRunArtifacts(run)
  }

  const handleRunBacktest = async (request: CreateBacktestRunRequest) => {
    setSubmitting(true)
    setActionError(null)
    setActionMessage(null)
    try {
      const created = await backtestingApi.createRun(request)
      setSelectedRunUuid(created.runUuid)
      setActionMessage(
        `Backtest ${created.runUuid.slice(0, 8)} finished with status ${created.status}.`,
      )
      await loadBacktestingState()
      await loadRunArtifacts(created)
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setSubmitting(false)
    }
  }

  const handleRunWalkForward = async (request: CreateWalkForwardRequest) => {
    setSubmitting(true)
    setActionError(null)
    setActionMessage(null)
    try {
      const wf = await backtestingApi.createWalkForward(request)
      setWalkForwardRuns((prev) => [wf, ...prev])
      setActionMessage(
        `Walk-forward study (${wf.foldCount} folds) completed with stability score ${wf.stabilityScore ?? '—'}.`,
      )
      await loadBacktestingState()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setSubmitting(false)
    }
  }

  const handleCancelRun = async (runId: string) => {
    setActionError(null)
    try {
      await backtestingApi.cancelRun(runId)
      setActionMessage(`Cancelled backtest run ${runId.slice(0, 8)}.`)
      await loadBacktestingState()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  const handleExecuteQueuedRun = async (runId: string) => {
    setActionError(null)
    try {
      await backtestingApi.executeRun(runId)
      setActionMessage(`Executed queued backtest run ${runId.slice(0, 8)}.`)
      await loadBacktestingState()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  const toggleCompareId = (runId: string) => {
    setCompareIds((prev) =>
      prev.includes(runId) ? prev.filter((id) => id !== runId) : [...prev, runId].slice(-5),
    )
  }

  const handleCompareRuns = async () => {
    if (compareIds.length < 2) return
    setActionError(null)
    try {
      const result = await backtestingApi.compareRuns(compareIds)
      setComparison(result)
      setActionMessage(
        `Compared ${result.runs.length} runs. Switch to the Run Comparison tab below.`,
      )
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  return (
    <div className="space-y-4">
      <PageHeader
        title="Hybrid Backtesting & Walk-Forward"
        description="Research & simulation engine over closed Delta Exchange India candles (UTC → IST)"
        badge="SIMULATION ONLY"
        actions={
          <button
            type="button"
            onClick={() => void loadBacktestingState()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-[#323c4c]"
          >
            <RefreshCw className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            Refresh Runs
          </button>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title={
            viewState === 'unauthenticated'
              ? 'Backend Sign-In Required'
              : viewState === 'unauthorized'
                ? 'Research Permission Required'
                : viewState === 'unavailable'
                  ? 'Backtesting Service Unavailable'
                  : 'Backtesting Research Status'
          }
          message={errorMessage}
          onRetry={() => void loadBacktestingState()}
        />
      )}

      {viewState === 'ready' && (
        <>
          {actionError && (
            <div className="flex items-start gap-2 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3 text-xs text-[#fca5a5]">
              <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0" aria-hidden="true" />
              <span>{actionError}</span>
            </div>
          )}

          {actionMessage && (
            <div className="rounded-xl border border-[#22c55e]/35 bg-[#22c55e]/10 p-3 text-xs text-[#86efac]">
              {actionMessage}
            </div>
          )}

          <BacktestConfigPanel
            versionOptions={versionOptions}
            selectedVersionUuid={selectedVersionUuid}
            onSelectVersion={setSelectedVersionUuid}
            canExecute={canExecuteResearch}
            submitting={submitting}
            onRunBacktest={handleRunBacktest}
            onRunWalkForward={handleRunWalkForward}
          />

          <section className="rounded-xl border border-[#252c38] bg-[#13171e]">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-2.5">
              <div>
                <h2 className="text-sm font-semibold text-slate-100">
                  Persisted Backtest Runs ({runs.length})
                </h2>
                <p className="text-[11px] text-slate-400">
                  Completed backtest ledgers and metrics are database-immutable.
                </p>
              </div>
              <button
                type="button"
                disabled={compareIds.length < 2}
                onClick={() => void handleCompareRuns()}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1.5 text-xs font-medium text-slate-200 transition-colors hover:border-[#323c4c] disabled:cursor-not-allowed disabled:opacity-50"
              >
                <GitCompare className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
                Compare Selected Runs ({compareIds.length})
              </button>
            </div>

            {runs.length === 0 ? (
              <div className="p-6 text-xs text-slate-400">
                No backtest runs have been executed yet. Select an immutable strategy version above
                to launch a simulation.
              </div>
            ) : (
              <div className="overflow-x-auto p-4">
                <table className="w-full min-w-[820px] text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[11px] uppercase tracking-wider text-slate-400">
                    <tr>
                      <th className="py-2 pr-2">Cmp</th>
                      <th className="py-2 pr-3">Strategy / Version</th>
                      <th className="py-2 pr-3">Scope</th>
                      <th className="py-2 pr-3">Status</th>
                      <th className="py-2 pr-3">Net P&L</th>
                      <th className="py-2 pr-3">Return</th>
                      <th className="py-2 pr-3">Trades</th>
                      <th className="py-2 pr-3">Created (IST)</th>
                      <th className="py-2">Actions</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/60 text-slate-200">
                    {runs.map((run) => {
                      const isSelected = run.runUuid === selectedRunUuid
                      const checked = compareIds.includes(run.runUuid)
                      return (
                        <tr
                          key={run.runUuid}
                          onClick={() => void handleSelectRun(run)}
                          className={`cursor-pointer transition-colors ${
                            isSelected ? 'bg-[#1b222e]' : 'hover:bg-[#181d26]/60'
                          }`}
                        >
                          <td className="py-2 pr-2" onClick={(e) => e.stopPropagation()}>
                            <input
                              type="checkbox"
                              aria-label={`Select run ${run.runUuid} for comparison`}
                              checked={checked}
                              onChange={() => toggleCompareId(run.runUuid)}
                              className="accent-[#9fe870]"
                            />
                          </td>
                          <td className="py-2 pr-3">
                            <div className="font-medium text-slate-100">{run.strategyName}</div>
                            <div className="text-[11px] text-slate-400">
                              v{run.strategyVersionSemver} · {run.runUuid.slice(0, 8)}
                            </div>
                          </td>
                          <td className="py-2 pr-3 text-slate-300">
                            {run.configuration?.instruments.join(', ') ?? '—'} ·{' '}
                            {run.configuration?.timeframe ?? '—'}
                          </td>
                          <td className="py-2 pr-3">
                            <div className="flex flex-wrap items-center gap-1">
                              <span
                                className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${STATUS_BADGES[run.status]}`}
                              >
                                {run.status}
                              </span>
                              {run.degraded && (
                                <span className="rounded border border-amber-500/35 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-semibold text-amber-200">
                                  DEGRADED
                                </span>
                              )}
                            </div>
                          </td>
                          <td className="py-2 pr-3 tabular-nums">
                            {run.metrics ? formatInr(run.metrics.netPnl, true) : '—'}
                          </td>
                          <td className="py-2 pr-3 tabular-nums">
                            {run.metrics ? formatSignedPercent(run.metrics.netReturnPct) : '—'}
                          </td>
                          <td className="py-2 pr-3 tabular-nums">
                            {run.metrics?.totalTrades ?? 0}
                          </td>
                          <td className="py-2 pr-3 text-slate-400">
                            {formatNotificationTimestampIst(run.createdAtUtc)}
                          </td>
                          <td className="py-2" onClick={(e) => e.stopPropagation()}>
                            {canExecuteResearch && run.status === 'QUEUED' && (
                              <div className="flex items-center gap-1.5">
                                <button
                                  type="button"
                                  onClick={() => void handleExecuteQueuedRun(run.runUuid)}
                                  className="inline-flex items-center gap-1 rounded border border-[#9fe870]/40 bg-[#9fe870]/10 px-2 py-0.5 text-[11px] text-[#9fe870] hover:bg-[#9fe870]/20"
                                >
                                  <Play className="h-3 w-3" aria-hidden="true" />
                                  Execute
                                </button>
                                <button
                                  type="button"
                                  onClick={() => void handleCancelRun(run.runUuid)}
                                  className="inline-flex items-center gap-1 rounded border border-[#ef4444]/40 bg-[#ef4444]/10 px-2 py-0.5 text-[11px] text-[#fca5a5] hover:bg-[#ef4444]/20"
                                >
                                  <Ban className="h-3 w-3" aria-hidden="true" />
                                  Cancel
                                </button>
                              </div>
                            )}
                          </td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          <BacktestResultsWorkspace
            selectedRun={selectedRun}
            trades={trades}
            equityCurve={equityCurve}
            riskEvents={riskEvents}
            walkForwardRuns={walkForwardRuns}
            comparison={comparison}
          />
        </>
      )}
    </div>
  )
}
