import {
  AlertTriangle,
  Ban,
  CheckCircle2,
  ClipboardList,
  Clock,
  FileCheck2,
  Play,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  XCircle,
} from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { QualificationGateChecklist } from '../components/validation/QualificationGateChecklist'
import { useDemoAuth } from '../context/demoAuth'
import { auditMonitoringApi } from '../services/auditMonitoringApi'
import { backtestingApi } from '../services/backtestingApi'
import { portfolioApi } from '../services/portfolioApi'
import { strategyApi } from '../services/strategyApi'
import { strategyValidationApi } from '../services/strategyValidationApi'
import type {
  BacktestRunResponse,
  PortfolioResponse,
  QualificationRunResponse,
  QualificationStatus,
  StrategyDeploymentAuditResponse,
  StrategyResponse,
  StrategyVersionResponse,
  ValidationEvidenceResponse,
  WalkForwardRunResponse,
} from '../types/backendDomain'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import {
  formatInr,
  formatNotificationTimestampIst,
} from '../utils/formatters'

interface VersionOption {
  strategy: StrategyResponse
  version: StrategyVersionResponse
}

type DetailTab = 'gates' | 'transitions' | 'evidence' | 'audits'

function statusBadgeStyle(status: QualificationStatus): string {
  if (status === 'APPROVED_FOR_DEPLOYMENT_REVIEW' || status === 'READY_FOR_INDEPENDENT_REVIEW') {
    return 'border-[#22c55e]/35 bg-[#22c55e]/10 text-[#4ade80]'
  }
  if (
    status === 'BACKTEST_FAILED' ||
    status === 'OUT_OF_SAMPLE_FAILED' ||
    status === 'WALK_FORWARD_FAILED' ||
    status === 'PAPER_TRADING_FAILED' ||
    status === 'REJECTED' ||
    status === 'SUSPENDED' ||
    status === 'EXPIRED'
  ) {
    return 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#f87171]'
  }
  return 'border-amber-500/35 bg-amber-500/10 text-amber-200'
}

function fmtRatio(value: number | string | null | undefined): string {
  if (value === null || value === undefined || value === '') return '—'
  const num = Number(value)
  return Number.isFinite(num) ? num.toFixed(2) : '—'
}

export function StrategyValidationPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadResearch = hasBackendSession && hasPermission('RESEARCH_READ')
  const canExecuteResearch = hasBackendSession && hasPermission('RESEARCH_EXECUTE')
  const canReviewValidation = hasBackendSession && hasPermission('STRATEGY_VALIDATION_REVIEW')
  const canSuspendValidation =
    hasBackendSession &&
    (hasPermission('STRATEGY_VALIDATION_REVIEW') || hasPermission('KILL_SWITCH_TRIGGER'))
  const canReadStrategies = hasBackendSession && hasPermission('STRATEGY_READ')
  const canReadPortfolios = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canReadAudit = hasBackendSession && hasPermission('AUDIT_READ')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [actionMessage, setActionMessage] = useState<string | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const [versionOptions, setVersionOptions] = useState<VersionOption[]>([])
  const [selectedVersionUuid, setSelectedVersionUuid] = useState('')
  const [backtestRuns, setBacktestRuns] = useState<BacktestRunResponse[]>([])
  const [selectedBtUuid, setSelectedBtUuid] = useState('')
  const [selectedOosUuid, setSelectedOosUuid] = useState('')
  const [wfRuns, setWfRuns] = useState<WalkForwardRunResponse[]>([])
  const [selectedWfUuid, setSelectedWfUuid] = useState('')
  const [paperPortfolios, setPaperPortfolios] = useState<PortfolioResponse[]>([])
  const [selectedPortfolioUuid, setSelectedPortfolioUuid] = useState('')

  const [runs, setRuns] = useState<QualificationRunResponse[]>([])
  const [selectedRun, setSelectedRun] = useState<QualificationRunResponse | null>(null)
  const [evidenceItems, setEvidenceItems] = useState<ValidationEvidenceResponse[]>([])
  const [deploymentAudits, setDeploymentAudits] = useState<StrategyDeploymentAuditResponse[]>([])
  const [activeTab, setActiveTab] = useState<DetailTab>('gates')

  const [reviewReason, setReviewReason] = useState('')
  const [twoFactorConfirmed, setTwoFactorConfirmed] = useState(true)
  const [suspendReason, setSuspendReason] = useState('')

  const requestSeqRef = useRef(0)

  const loadRunDetail = useCallback(async (runUuid: string) => {
    const [detail, evidence] = await Promise.all([
      strategyValidationApi.getRun(runUuid),
      strategyValidationApi.getEvidence(runUuid, 0, 25).catch(() => null),
    ])
    setSelectedRun(detail)
    setEvidenceItems(evidence?.items ?? [])
  }, [])

  const loadVersionEvidenceSelectors = useCallback(async (versionUuid: string) => {
    if (!versionUuid) {
      setBacktestRuns([])
      setWfRuns([])
      return
    }
    const [btPage, wfPage] = await Promise.all([
      backtestingApi.listRuns({ strategyVersionUuid: versionUuid, status: 'COMPLETED', page: 0, size: 25 }).catch(() => null),
      backtestingApi.listWalkForwardRuns(versionUuid, 0, 20).catch(() => null),
    ])
    setBacktestRuns(btPage?.items ?? [])
    setWfRuns(wfPage?.items ?? [])
    setSelectedBtUuid('')
    setSelectedOosUuid('')
    setSelectedWfUuid('')
  }, [])

  const loadValidationState = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account to inspect strategy qualification gates, forward paper progress, and independent reviewer decisions.',
      )
      return
    }
    if (!canReadResearch) {
      setViewState('unauthorized')
      setErrorMessage('Missing RESEARCH_READ permission for Strategy Validation.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    try {
      const [runsPage, strategiesPage, portfoliosPage, auditPage] = await Promise.all([
        strategyValidationApi.listRuns({ page: 0, size: 25 }),
        canReadStrategies ? strategyApi.listStrategies({ page: 0, size: 50 }).catch(() => null) : Promise.resolve(null),
        canReadPortfolios ? portfolioApi.listPortfolios({ page: 0, size: 25 }).catch(() => null) : Promise.resolve(null),
        canReadAudit ? auditMonitoringApi.queryDeploymentAudits({ page: 0, size: 25 }).catch(() => null) : Promise.resolve(null),
      ])
      if (seq !== requestSeqRef.current) return

      setRuns(runsPage.items)
      setDeploymentAudits(auditPage?.items ?? [])
      setPaperPortfolios((portfoliosPage?.items ?? []).filter((p) => p.accountScope === 'PAPER'))

      let options: VersionOption[] = []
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

      const initialVer = selectedVersionUuid || (options.find((o) => o.version.immutable) ?? options[0])?.version.externalUuid || ''
      if (initialVer && initialVer !== selectedVersionUuid) {
        setSelectedVersionUuid(initialVer)
        await loadVersionEvidenceSelectors(initialVer)
      }

      const targetRunUuid =
        selectedRun && runsPage.items.some((r) => r.runUuid === selectedRun.runUuid)
          ? selectedRun.runUuid
          : runsPage.items[0]?.runUuid
      if (targetRunUuid) {
        await loadRunDetail(targetRunUuid)
      } else {
        setSelectedRun(null)
        setEvidenceItems([])
      }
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
    canReadPortfolios,
    canReadAudit,
    selectedVersionUuid,
    selectedRun,
    loadRunDetail,
    loadVersionEvidenceSelectors,
  ])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadValidationState()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadValidationState])

  const handleVersionChange = async (uuid: string) => {
    setSelectedVersionUuid(uuid)
    await loadVersionEvidenceSelectors(uuid)
  }

  const handleEvaluateQualification = async (event: React.FormEvent) => {
    event.preventDefault()
    if (!selectedVersionUuid) return
    setSubmitting(true)
    setActionError(null)
    setActionMessage(null)
    try {
      const created = await strategyValidationApi.createRun({
        strategyVersionUuid: selectedVersionUuid,
        backtestRunUuid: selectedBtUuid || null,
        oosBacktestRunUuid: selectedOosUuid || null,
        walkForwardRunUuid: selectedWfUuid || null,
        paperPortfolioUuid: selectedPortfolioUuid || null,
      })
      setSelectedRun(created)
      setActionMessage(
        `Qualification run ${created.runUuid.slice(0, 8)} evaluated -> ${created.qualificationStatus}`,
      )
      await loadValidationState()
      await loadRunDetail(created.runUuid)
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setSubmitting(false)
    }
  }

  const handleReviewDecision = async (decision: 'APPROVED' | 'REJECTED') => {
    if (!selectedRun) return
    if (!reviewReason.trim()) {
      setActionError('Reviewer justification reason is mandatory.')
      return
    }
    setSubmitting(true)
    setActionError(null)
    setActionMessage(null)
    try {
      const updated = await strategyValidationApi.reviewRun(selectedRun.runUuid, {
        decision,
        twoFactorVerified: decision === 'APPROVED' ? twoFactorConfirmed : false,
        reason: reviewReason.trim(),
      })
      setSelectedRun(updated)
      setReviewReason('')
      setActionMessage(`Reviewer recorded ${decision} -> ${updated.qualificationStatus}. Live trading remains disabled.`)
      await loadValidationState()
      await loadRunDetail(updated.runUuid)
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setSubmitting(false)
    }
  }

  const handleSuspend = async () => {
    if (!selectedRun) return
    if (!suspendReason.trim()) {
      setActionError('Suspension reason is required.')
      return
    }
    setSubmitting(true)
    setActionError(null)
    setActionMessage(null)
    try {
      const updated = await strategyValidationApi.suspendRun(selectedRun.runUuid, {
        reason: suspendReason.trim(),
      })
      setSelectedRun(updated)
      setSuspendReason('')
      setActionMessage(`Qualification run suspended cleanly -> ${updated.qualificationStatus}.`)
      await loadValidationState()
      await loadRunDetail(updated.runUuid)
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setSubmitting(false)
    }
  }

  const counts = useMemo(() => {
    let approved = 0
    let pending = 0
    let failed = 0
    for (const r of runs) {
      if (r.qualificationStatus === 'APPROVED_FOR_DEPLOYMENT_REVIEW' || r.qualificationStatus === 'READY_FOR_INDEPENDENT_REVIEW') {
        approved++
      } else if (
        r.qualificationStatus.endsWith('_FAILED') ||
        r.qualificationStatus === 'REJECTED' ||
        r.qualificationStatus === 'SUSPENDED' ||
        r.qualificationStatus === 'EXPIRED'
      ) {
        failed++
      } else {
        pending++
      }
    }
    return { total: runs.length, approved, pending, failed }
  }, [runs])

  const selectedPaper = selectedRun?.summary?.paperProgress ?? null

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Strategy Validation & Qualification"
        description="Four-stage acceptance gates across historical backtesting, out-of-sample, walk-forward, and 60-day forward paper trading."
        badge="LIVE TRADING DISABLED"
        actions={
          <button
            type="button"
            disabled={!canReadResearch}
            onClick={() => void loadValidationState()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
          >
            <RefreshCw className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
            Refresh
          </button>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title={
            viewState === 'unauthenticated'
              ? 'Backend Session Required'
              : viewState === 'unauthorized'
                ? 'Research Permission Required'
                : viewState === 'unavailable'
                  ? 'Validation Service Unavailable'
                  : 'Strategy Validation Status'
          }
          message={errorMessage}
          onRetry={
            viewState !== 'unauthenticated' ? () => void loadValidationState() : undefined
          }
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

          <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
            <MetricCard
              label="Qualification Runs"
              value={String(counts.total)}
              delta="Audited evaluations"
              icon={<ShieldCheck className="h-4 w-4 text-[#9fe870]" aria-hidden="true" />}
            />
            <MetricCard
              label="Ready / Approved Review"
              value={String(counts.approved)}
              delta="Eligible for deploy review"
              deltaTone="profit"
              icon={<CheckCircle2 className="h-4 w-4" aria-hidden="true" />}
            />
            <MetricCard
              label="In Progress / Pending"
              value={String(counts.pending)}
              delta="Awaiting evidence"
              icon={<Clock className="h-4 w-4" aria-hidden="true" />}
            />
            <MetricCard
              label="Failed / Rejected / Halted"
              value={String(counts.failed)}
              deltaTone={counts.failed > 0 ? 'loss' : 'neutral'}
              delta="Blocked from promotion"
              icon={<XCircle className="h-4 w-4" aria-hidden="true" />}
            />
          </section>

          <form
            onSubmit={handleEvaluateQualification}
            className="rounded-xl border border-[#252c38] bg-[#13171e] p-4"
          >
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-2.5">
              <div>
                <h2 className="text-sm font-semibold text-slate-100">
                  Run Qualification Evaluation
                </h2>
                <p className="text-[11px] text-slate-400">
                  Evaluates an immutable strategy version against persisted backtest, OOS,
                  walk-forward, and paper trading records.
                </p>
              </div>
              <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-medium text-slate-300">
                Author Self-Approval Blocked
              </span>
            </div>

            <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-5">
              <label className="flex flex-col gap-1 text-xs">
                <span className="text-slate-300">Strategy Version</span>
                <select
                  value={selectedVersionUuid}
                  onChange={(e) => void handleVersionChange(e.target.value)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                >
                  {versionOptions.length === 0 ? (
                    <option value="">No strategy versions</option>
                  ) : (
                    versionOptions.map(({ strategy, version }) => (
                      <option key={version.externalUuid} value={version.externalUuid}>
                        {strategy.name} v{version.versionSemver} (
                        {version.immutable ? version.lifecycleState : 'MUTABLE DRAFT'})
                      </option>
                    ))
                  )}
                </select>
              </label>

              <label className="flex flex-col gap-1 text-xs">
                <span className="text-slate-300">Stage A Backtest Run</span>
                <select
                  value={selectedBtUuid}
                  onChange={(e) => setSelectedBtUuid(e.target.value)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                >
                  <option value="">Auto-resolve latest completed</option>
                  {backtestRuns.map((bt) => (
                    <option key={bt.runUuid} value={bt.runUuid}>
                      {bt.runUuid.slice(0, 8)} · {bt.configuration?.runMode} · PF{' '}
                      {fmtRatio(bt.metrics?.profitFactor)}
                    </option>
                  ))}
                </select>
              </label>

              <label className="flex flex-col gap-1 text-xs">
                <span className="text-slate-300">Stage B Out-of-Sample Run</span>
                <select
                  value={selectedOosUuid}
                  onChange={(e) => setSelectedOosUuid(e.target.value)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                >
                  <option value="">Auto-resolve latest OUT_OF_SAMPLE</option>
                  {backtestRuns.map((bt) => (
                    <option key={bt.runUuid} value={bt.runUuid}>
                      {bt.runUuid.slice(0, 8)} · {bt.configuration?.runMode}
                    </option>
                  ))}
                </select>
              </label>

              <label className="flex flex-col gap-1 text-xs">
                <span className="text-slate-300">Stage C Walk-Forward Run</span>
                <select
                  value={selectedWfUuid}
                  onChange={(e) => setSelectedWfUuid(e.target.value)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                >
                  <option value="">Auto-resolve latest WF</option>
                  {wfRuns.map((wf) => (
                    <option key={wf.walkForwardUuid} value={wf.walkForwardUuid}>
                      {wf.walkForwardUuid.slice(0, 8)} · {wf.foldCount} folds · Stab{' '}
                      {fmtRatio(wf.stabilityScore)}
                    </option>
                  ))}
                </select>
              </label>

              <label className="flex flex-col gap-1 text-xs">
                <span className="text-slate-300">Stage D Paper Portfolio</span>
                <select
                  value={selectedPortfolioUuid}
                  onChange={(e) => setSelectedPortfolioUuid(e.target.value)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d12] px-2.5 py-2 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                >
                  <option value="">Auto-detect attributed sessions</option>
                  {paperPortfolios.map((p) => (
                    <option key={p.externalUuid} value={p.externalUuid}>
                      {p.portfolioName} ({p.reportingCurrency})
                    </option>
                  ))}
                </select>
              </label>
            </div>

            <div className="mt-3 flex justify-end">
              <button
                type="submit"
                disabled={!canExecuteResearch || submitting || !selectedVersionUuid}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3.5 py-1.5 text-xs font-semibold text-[#0b0d12] transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
              >
                <Play className="h-3.5 w-3.5" aria-hidden="true" />
                {submitting ? 'Evaluating Gates...' : 'Evaluate Qualification'}
              </button>
            </div>
          </form>

          <section className="rounded-xl border border-[#252c38] bg-[#13171e]">
            <div className="border-b border-[#252c38] px-4 py-2.5">
              <h2 className="text-sm font-semibold text-slate-100">
                Persisted Qualification History ({runs.length})
              </h2>
            </div>
            {runs.length === 0 ? (
              <div className="p-6 text-xs text-slate-400">
                No qualification evaluations persisted yet. Select an immutable strategy version
                above to run all four acceptance stages.
              </div>
            ) : (
              <div className="overflow-x-auto p-4">
                <table className="w-full min-w-[780px] text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[11px] uppercase tracking-wider text-slate-400">
                    <tr>
                      <th className="py-2 pr-3">Strategy / Version</th>
                      <th className="py-2 pr-3">Qualification Status</th>
                      <th className="py-2 pr-3">Outcome</th>
                      <th className="py-2 pr-3">Paper Days</th>
                      <th className="py-2 pr-3">Paper Trades</th>
                      <th className="py-2 pr-3">Evaluated (IST)</th>
                      <th className="py-2">Summary</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/60 text-slate-200">
                    {runs.map((run) => {
                      const active = selectedRun?.runUuid === run.runUuid
                      return (
                        <tr
                          key={run.runUuid}
                          onClick={() => void loadRunDetail(run.runUuid)}
                          className={`cursor-pointer transition-colors ${
                            active ? 'bg-[#1b222e]' : 'hover:bg-[#181d26]/60'
                          }`}
                        >
                          <td className="py-2 pr-3">
                            <div className="font-medium text-slate-100">{run.strategyName}</div>
                            <div className="font-mono text-[11px] text-slate-400">
                              v{run.strategyVersionSemver} · {run.strategySpecHash.slice(0, 10)}
                            </div>
                          </td>
                          <td className="py-2 pr-3">
                            <span
                              className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${statusBadgeStyle(run.qualificationStatus)}`}
                            >
                              {run.qualificationStatus}
                            </span>
                          </td>
                          <td className="py-2 pr-3 font-mono text-[11px]">{run.overallOutcome}</td>
                          <td className="py-2 pr-3 tabular-nums">
                            {run.summary?.paperProgress
                              ? `${run.summary.paperProgress.actualDays}/${run.summary.paperProgress.requiredDays}`
                              : '0/60'}
                          </td>
                          <td className="py-2 pr-3 tabular-nums">
                            {run.summary?.paperProgress
                              ? `${run.summary.paperProgress.actualCompletedTrades}/${run.summary.paperProgress.requiredTrades}`
                              : '0/50'}
                          </td>
                          <td className="py-2 pr-3 text-slate-400">
                            {formatNotificationTimestampIst(run.createdAtUtc)}
                          </td>
                          <td className="py-2 text-slate-300">{run.summaryDetail ?? '—'}</td>
                        </tr>
                      )
                    })}
                  </tbody>
                </table>
              </div>
            )}
          </section>

          {selectedRun && (
            <div className="space-y-4">
              {selectedRun.failures.length > 0 && (
                <div className="rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-3.5 text-xs text-[#fca5a5]">
                  <div className="flex items-center gap-2 font-semibold text-[#fecaca]">
                    <AlertTriangle className="h-4 w-4 shrink-0" aria-hidden="true" />
                    Failed Acceptance Gates & Blockers ({selectedRun.failures.length})
                  </div>
                  <ul className="mt-1.5 list-disc space-y-1 pl-5">
                    {selectedRun.failures.map((f, idx) => (
                      <li key={`${f.failureCode}-${idx}`}>
                        <span className="font-mono font-semibold">{f.failureCode}</span>:{' '}
                        {f.reasonDetail}
                      </li>
                    ))}
                  </ul>
                </div>
              )}

              <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
                <MetricCard
                  label="Stage A — Historical Backtest"
                  value={`PF ${fmtRatio(selectedRun.summary?.btProfitFactor)}`}
                  delta={`DD ${fmtRatio(selectedRun.summary?.btMaxDrawdownPct)}%`}
                  sublabel={`Trades: ${selectedRun.summary?.btTotalTrades ?? 0} · Exp: ${selectedRun.summary?.btExpectancy != null ? formatInr(selectedRun.summary.btExpectancy, true) : '—'}`}
                />
                <MetricCard
                  label="Stage B — Out-of-Sample"
                  value={`PF ${fmtRatio(selectedRun.summary?.oosProfitFactor)}`}
                  delta={`DD ${fmtRatio(selectedRun.summary?.oosMaxDrawdownPct)}%`}
                  sublabel={`Trades: ${selectedRun.summary?.oosTotalTrades ?? 0} · Exp: ${selectedRun.summary?.oosExpectancy != null ? formatInr(selectedRun.summary.oosExpectancy, true) : '—'}`}
                />
                <MetricCard
                  label="Stage C — Walk-Forward"
                  value={`Stab ${fmtRatio(selectedRun.summary?.wfStabilityScore)}`}
                  delta={`${selectedRun.summary?.wfPassedFolds ?? 0}/${selectedRun.summary?.wfTotalFolds ?? 0} folds`}
                  sublabel=">= 60% folds profitable, no outlier skew"
                />
                <MetricCard
                  label="Stage D — Paper Evidence"
                  value={`${selectedPaper?.actualDays ?? 0}d · ${selectedPaper?.actualCompletedTrades ?? 0} trades`}
                  delta={
                    selectedPaper?.reconciledWithLedger ? 'LEDGER BALANCED' : 'PENDING / CHECK'
                  }
                  deltaTone={selectedPaper?.reconciledWithLedger ? 'profit' : 'neutral'}
                  sublabel={`Min: 60 calendar days & 50 trades · Violations: ${selectedPaper?.unresolvedRiskViolations ?? 0}`}
                />
              </section>

              {selectedPaper && (
                <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <h3 className="font-semibold text-slate-100">
                      Forward Paper-Trading Qualification Progress (Real Calendar Time Only)
                    </h3>
                    <div className="flex flex-wrap items-center gap-2">
                      <span
                        className={`rounded border px-2 py-0.5 font-mono text-[10px] font-semibold uppercase ${
                          selectedPaper.reconciledWithLedger
                            ? 'border-[#22c55e]/35 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        Ledger: {selectedPaper.reconciledWithLedger ? 'BALANCED' : 'DISCREPANCY'}
                      </span>
                      <span
                        className={`rounded border px-2 py-0.5 font-mono text-[10px] font-semibold uppercase ${
                          selectedPaper.unresolvedRiskViolations === 0
                            ? 'border-[#22c55e]/35 bg-[#22c55e]/10 text-[#4ade80]'
                            : 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#f87171]'
                        }`}
                      >
                        Critical Risk Violations: {selectedPaper.unresolvedRiskViolations}
                      </span>
                    </div>
                  </div>
                  <div className="mt-3 grid gap-4 sm:grid-cols-2">
                    <div>
                      <div className="flex justify-between text-slate-300">
                        <span>Elapsed Calendar Days</span>
                        <span className="font-mono">
                          {selectedPaper.actualDays} / {selectedPaper.requiredDays} days
                        </span>
                      </div>
                      <div className="mt-1 h-2 overflow-hidden rounded bg-[#0b0d12]">
                        <div
                          className="h-full bg-[#9fe870]"
                          style={{
                            width: `${Math.min(100, Math.round((selectedPaper.actualDays / selectedPaper.requiredDays) * 100))}%`,
                          }}
                        />
                      </div>
                      <p className="mt-1 text-[11px] text-slate-400">
                        {Math.max(0, selectedPaper.requiredDays - selectedPaper.actualDays)} calendar days remaining
                      </p>
                    </div>
                    <div>
                      <div className="flex justify-between text-slate-300">
                        <span>Completed Attributed Paper Trades</span>
                        <span className="font-mono">
                          {selectedPaper.actualCompletedTrades} / {selectedPaper.requiredTrades} trades
                        </span>
                      </div>
                      <div className="mt-1 h-2 overflow-hidden rounded bg-[#0b0d12]">
                        <div
                          className="h-full bg-[#9fe870]"
                          style={{
                            width: `${Math.min(100, Math.round((selectedPaper.actualCompletedTrades / selectedPaper.requiredTrades) * 100))}%`,
                          }}
                        />
                      </div>
                      <p className="mt-1 text-[11px] text-slate-400">
                        {Math.max(0, selectedPaper.requiredTrades - selectedPaper.actualCompletedTrades)} completed trades remaining
                      </p>
                    </div>
                  </div>
                </section>
              )}

              {(canReviewValidation || canSuspendValidation) && (
                <section className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
                  <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] pb-2.5">
                    <div>
                      <h3 className="text-sm font-semibold text-slate-100">
                        Independent Governance & Reviewer Action
                      </h3>
                      <p className="text-[11px] text-slate-400">
                        Approving advances to <code>APPROVED_FOR_DEPLOYMENT_REVIEW</code> only — live
                        exchange execution remains disabled.
                      </p>
                    </div>
                    <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-mono text-slate-300">
                      STATUS: {selectedRun.qualificationStatus}
                    </span>
                  </div>

                  <div className="mt-3 grid gap-4 lg:grid-cols-2">
                    {canReviewValidation && (
                      <div className="space-y-2 rounded-lg border border-[#252c38] bg-[#0b0d12]/60 p-3">
                        <div className="font-medium text-slate-200">
                          Independent Reviewer Decision (`STRATEGY_VALIDATION_REVIEW`)
                        </div>
                        <input
                          type="text"
                          placeholder="Mandatory review justification..."
                          value={reviewReason}
                          onChange={(e) => setReviewReason(e.target.value)}
                          className="w-full rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                        />
                        <label className="flex items-center gap-2 text-[11px] text-slate-300">
                          <input
                            type="checkbox"
                            checked={twoFactorConfirmed}
                            onChange={(e) => setTwoFactorConfirmed(e.target.checked)}
                            className="accent-[#9fe870]"
                          />
                          Two-factor reviewer verification confirmed
                        </label>
                        <div className="flex flex-wrap gap-2 pt-1">
                          <button
                            type="button"
                            disabled={
                              submitting ||
                              selectedRun.qualificationStatus !== 'READY_FOR_INDEPENDENT_REVIEW'
                            }
                            onClick={() => void handleReviewDecision('APPROVED')}
                            className="inline-flex items-center gap-1 rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d12] disabled:cursor-not-allowed disabled:opacity-50"
                          >
                            <FileCheck2 className="h-3.5 w-3.5" aria-hidden="true" />
                            Approve for Deployment Review
                          </button>
                          <button
                            type="button"
                            disabled={
                              submitting ||
                              selectedRun.qualificationStatus !== 'READY_FOR_INDEPENDENT_REVIEW'
                            }
                            onClick={() => void handleReviewDecision('REJECTED')}
                            className="inline-flex items-center gap-1 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-1.5 font-medium text-[#fca5a5] disabled:cursor-not-allowed disabled:opacity-50"
                          >
                            <XCircle className="h-3.5 w-3.5" aria-hidden="true" />
                            Reject Qualification
                          </button>
                        </div>
                      </div>
                    )}

                    {canSuspendValidation && (
                      <div className="space-y-2 rounded-lg border border-[#252c38] bg-[#0b0d12]/60 p-3">
                        <div className="font-medium text-slate-200">
                          Suspend Qualification (Evidence Preserved)
                        </div>
                        <input
                          type="text"
                          placeholder="Suspension / incident reason..."
                          value={suspendReason}
                          onChange={(e) => setSuspendReason(e.target.value)}
                          className="w-full rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs text-slate-100 focus:border-[#9fe870] focus:outline-none"
                        />
                        <button
                          type="button"
                          disabled={
                            submitting ||
                            ['REJECTED', 'SUSPENDED', 'EXPIRED'].includes(
                              selectedRun.qualificationStatus,
                            )
                          }
                          onClick={() => void handleSuspend()}
                          className="inline-flex items-center gap-1 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3 py-1.5 font-medium text-[#fca5a5] disabled:cursor-not-allowed disabled:opacity-50"
                        >
                          <Ban className="h-3.5 w-3.5" aria-hidden="true" />
                          Suspend Strategy Qualification
                        </button>
                      </div>
                    )}
                  </div>
                </section>
              )}

              <section className="rounded-xl border border-[#252c38] bg-[#13171e]">
                <div className="flex flex-wrap items-center justify-between gap-2 border-b border-[#252c38] px-4 py-2.5">
                  <div className="flex flex-wrap gap-1.5">
                    {(
                      [
                        ['gates', `Acceptance Gates (${selectedRun.gates.length})`],
                        ['transitions', `Lifecycle Transitions (${selectedRun.transitions.length})`],
                        ['evidence', `Immutable Evidence (${evidenceItems.length})`],
                        ['audits', `Deployment & Review Audits (${selectedRun.approvals.length + deploymentAudits.length})`],
                      ] as const
                    ).map(([key, label]) => (
                      <button
                        key={key}
                        type="button"
                        onClick={() => setActiveTab(key)}
                        className={`rounded-lg px-2.5 py-1 text-xs font-medium ${
                          activeTab === key
                            ? 'bg-[#9fe870] text-[#0b0d12]'
                            : 'bg-[#181d26] text-slate-300 hover:text-slate-100'
                        }`}
                      >
                        {label}
                      </button>
                    ))}
                  </div>
                  <span className="font-mono text-[11px] text-slate-400">
                    Engine {selectedRun.engineVersion}
                  </span>
                </div>

                <div className="p-4">
                  {activeTab === 'gates' && (
                    <QualificationGateChecklist gates={selectedRun.gates} />
                  )}

                  {activeTab === 'transitions' && (
                    <ul className="space-y-2 text-xs">
                      {selectedRun.transitions.map((t) => (
                        <li
                          key={t.transitionUuid}
                          className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                        >
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <span className="font-mono font-semibold text-[#9fe870]">
                              {t.fromStatus} → {t.toStatus}
                            </span>
                            <span className="font-mono text-[10px] text-slate-400">
                              {formatNotificationTimestampIst(t.transitionedAtUtc)}
                            </span>
                          </div>
                          <p className="mt-1 text-slate-300">
                            Actor: {t.actorUsername} · Reason: {t.reason}
                          </p>
                        </li>
                      ))}
                    </ul>
                  )}

                  {activeTab === 'evidence' && (
                    <div className="space-y-2 text-xs">
                      {evidenceItems.length === 0 ? (
                        <p className="text-slate-400">No evidence snapshots persisted.</p>
                      ) : (
                        evidenceItems.map((ev, i) => (
                          <div
                            key={`${ev.payloadSha256}-${i}`}
                            className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                          >
                            <div className="flex flex-wrap justify-between gap-2">
                              <span className="font-mono font-semibold text-[#9fe870]">
                                {ev.evidenceType}
                              </span>
                              <span className="font-mono text-[10px] text-slate-400">
                                SHA-256: {ev.payloadSha256}
                              </span>
                            </div>
                            <pre className="mt-1.5 overflow-x-auto text-[11px] text-slate-300">
                              {ev.payloadJson}
                            </pre>
                          </div>
                        ))
                      )}
                    </div>
                  )}

                  {activeTab === 'audits' && (
                    <div className="grid gap-4 lg:grid-cols-2">
                      <ChartCard
                        title="Qualification Reviewer Decisions"
                        badge={`${selectedRun.approvals.length} RECORDS`}
                      >
                        {selectedRun.approvals.length === 0 ? (
                          <p className="text-xs text-slate-400">
                            No independent reviewer decisions recorded on this run yet.
                          </p>
                        ) : (
                          <ul className="space-y-2 text-xs">
                            {selectedRun.approvals.map((app) => (
                              <li
                                key={app.approvalUuid}
                                className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                              >
                                <div className="flex justify-between">
                                  <span className="font-mono font-semibold text-[#9fe870]">
                                    {app.decision}
                                  </span>
                                  <span className="font-mono text-[10px] text-slate-400">
                                    {formatNotificationTimestampIst(app.decidedAtUtc)}
                                  </span>
                                </div>
                                <p className="mt-1 text-slate-300">
                                  Reviewer: {app.reviewerUsername} · 2FA:{' '}
                                  {app.twoFactorVerified ? 'VERIFIED' : 'NO'} ·{' '}
                                  {app.justification}
                                </p>
                              </li>
                            ))}
                          </ul>
                        )}
                      </ChartCard>

                      <ChartCard
                        title="Deployment & Promotion Audit Trail"
                        badge={canReadAudit ? `${deploymentAudits.length} RECORDS` : 'AUDIT_READ'}
                      >
                        {deploymentAudits.length === 0 ? (
                          <div className="flex h-32 flex-col items-center justify-center gap-2 text-xs text-slate-400">
                            <ClipboardList className="h-4 w-4 text-slate-500" aria-hidden="true" />
                            <span>No strategy deployment audit records recorded yet.</span>
                          </div>
                        ) : (
                          <ul className="space-y-2 text-xs">
                            {deploymentAudits.slice(0, 10).map((audit) => (
                              <li
                                key={audit.externalUuid}
                                className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                              >
                                <div className="flex justify-between">
                                  <span className="font-mono font-semibold text-[#9fe870]">
                                    {audit.auditAction}
                                  </span>
                                  <span className="font-mono text-[10px] text-slate-400">
                                    {formatNotificationTimestampIst(audit.occurredAtUtc)}
                                  </span>
                                </div>
                                <p className="mt-1 text-slate-300">
                                  Actor: {audit.actorUsername ?? 'system'}
                                  {audit.comment ? ` — ${audit.comment}` : ''}
                                </p>
                              </li>
                            ))}
                          </ul>
                        )}
                      </ChartCard>
                    </div>
                  )}
                </div>
              </section>
            </div>
          )}
        </>
      )}
    </div>
  )
}
