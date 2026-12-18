import {
  Activity,
  ChevronDown,
  ChevronRight,
  Layers,
  Lock,
  Plus,
  RefreshCw,
  Search,
} from 'lucide-react'
import { Fragment, useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { useDemoAuth } from '../context/demoAuth'
import { strategyApi } from '../services/strategyApi'
import { strategyValidationApi } from '../services/strategyValidationApi'
import type {
  QualificationRunResponse,
  StrategyLifecycleEventResponse,
  StrategyLifecycleState,
  StrategyResponse,
  StrategyVersionResponse,
} from '../types/backendDomain'
import { formatNotificationTimestampIst } from '../utils/formatters'

export function StrategiesPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('STRATEGY_READ')
  const canWrite = hasBackendSession && hasPermission('STRATEGY_WRITE')
  const canExecuteResearch = hasBackendSession && hasPermission('RESEARCH_EXECUTE')
  const canDeployPaper = hasBackendSession && hasPermission('STRATEGY_DEPLOY_PAPER')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [strategies, setStrategies] = useState<StrategyResponse[]>([])
  const [includeArchived, setIncludeArchived] = useState(false)
  const [searchQuery, setSearchQuery] = useState('')
  const [expandedUuid, setExpandedUuid] = useState<string | null>(null)
  const [versionsByStrategy, setVersionsByStrategy] = useState<
    Record<string, StrategyVersionResponse[]>
  >({})
  const [eventsByStrategy, setEventsByStrategy] = useState<
    Record<string, StrategyLifecycleEventResponse[]>
  >({})
  const [qualificationByStrategy, setQualificationByStrategy] = useState<
    Record<string, QualificationRunResponse[]>
  >({})
  const [loadingDetailsUuid, setLoadingDetailsUuid] = useState<string | null>(null)
  const [transitioningVersionUuid, setTransitioningVersionUuid] = useState<string | null>(null)
  const [lifecycleError, setLifecycleError] = useState<string | null>(null)
  const [lifecycleMessage, setLifecycleMessage] = useState<string | null>(null)

  const [showCreateForm, setShowCreateForm] = useState(false)
  const [newName, setNewName] = useState('')
  const [newSlug, setNewSlug] = useState('')
  const [newDesc, setNewDesc] = useState('')
  const [createError, setCreateError] = useState<string | null>(null)
  const [isCreating, setIsCreating] = useState(false)

  const requestSeqRef = useRef(0)

  const loadStrategies = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage('Sign in with a backend account to load persisted strategies and immutable versions.')
      return
    }
    if (!canRead) {
      setViewState('unauthorized')
      setErrorMessage('Missing STRATEGY_READ authority.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    try {
      const page = await strategyApi.listStrategies({
        includeArchived,
        page: 0,
        size: 50,
      })
      if (seq !== requestSeqRef.current) return
      setStrategies(page.items)
      setViewState(page.items.length === 0 ? 'empty' : 'ready')
      if (page.items.length === 0) {
        setErrorMessage('No strategies persisted yet in Strategy Registry.')
      }
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canRead, includeArchived])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadStrategies()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadStrategies])

  const loadStrategyDetails = async (strategyUuid: string) => {
    setLoadingDetailsUuid(strategyUuid)
    try {
      const [versionsPage, eventsPage, qualStatus] = await Promise.all([
        strategyApi.listVersions(strategyUuid, { page: 0, size: 20 }),
        strategyApi.listLifecycleEvents(strategyUuid, { page: 0, size: 20 }),
        hasPermission('RESEARCH_READ')
          ? strategyValidationApi.getStrategyStatus(strategyUuid).catch(() => null)
          : Promise.resolve(null),
      ])
      setVersionsByStrategy((prev) => ({ ...prev, [strategyUuid]: versionsPage.items }))
      setEventsByStrategy((prev) => ({ ...prev, [strategyUuid]: eventsPage.items }))
      if (qualStatus) {
        setQualificationByStrategy((prev) => ({ ...prev, [strategyUuid]: qualStatus.runs }))
      }
    } finally {
      setLoadingDetailsUuid((prev) => (prev === strategyUuid ? null : prev))
    }
  }

  const handleLifecycleTransition = async (
    strategyUuid: string,
    versionUuid: string,
    targetState: StrategyLifecycleState,
    defaultReason: string,
  ) => {
    if (transitioningVersionUuid) return
    setTransitioningVersionUuid(versionUuid)
    setLifecycleError(null)
    setLifecycleMessage(null)
    try {
      const updated = await strategyApi.transitionLifecycle(strategyUuid, versionUuid, {
        targetState,
        reason: defaultReason,
      })
      setLifecycleMessage(
        `Version v${updated.versionSemver} transitioned to ${updated.lifecycleState}.`,
      )
      await loadStrategyDetails(strategyUuid)
    } catch (error) {
      setLifecycleError(classifyApiError(error).message)
    } finally {
      setTransitioningVersionUuid(null)
    }
  }

  const toggleExpand = (strategyUuid: string) => {
    if (expandedUuid === strategyUuid) {
      setExpandedUuid(null)
      return
    }
    setExpandedUuid(strategyUuid)
    if (!versionsByStrategy[strategyUuid]) {
      void loadStrategyDetails(strategyUuid)
    }
  }

  const handleCreateStrategy = async (e: FormEvent) => {
    e.preventDefault()
    if (!canWrite || !newName.trim()) return
    setIsCreating(true)
    setCreateError(null)
    try {
      await strategyApi.createStrategy({
        name: newName.trim(),
        slug: newSlug.trim() || undefined,
        description: newDesc.trim() || undefined,
      })
      setNewName('')
      setNewSlug('')
      setNewDesc('')
      setShowCreateForm(false)
      await loadStrategies()
    } catch (error) {
      setCreateError(classifyApiError(error).message)
    } finally {
      setIsCreating(false)
    }
  }

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    if (!q) return strategies
    return strategies.filter(
      (s) =>
        s.name.toLowerCase().includes(q) ||
        s.slug.toLowerCase().includes(q) ||
        (s.description?.toLowerCase().includes(q) ?? false),
    )
  }, [strategies, searchQuery])

  const activeCount = strategies.filter((s) => !s.archived).length
  const archivedCount = strategies.filter((s) => s.archived).length

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Strategies"
        description="Persisted Strategy Registry with immutable DSL specifications, SHA-256 digests, and lifecycle transitions."
        badge="STRATEGY REGISTRY"
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <button
              type="button"
              disabled={!canRead}
              onClick={() => void loadStrategies()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Refresh
            </button>
            {canWrite && (
              <button
                type="button"
                onClick={() => setShowCreateForm((prev) => !prev)}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                <Plus className="h-3.5 w-3.5" />
                New Strategy
              </button>
            )}
          </div>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title={
            viewState === 'empty'
              ? 'No Persisted Strategies'
              : viewState === 'unauthenticated'
                ? 'Backend Session Required'
                : 'Strategy Registry Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadStrategies() : undefined}
        />
      )}

      {lifecycleError && (
        <DataStateBanner state="error" title="Lifecycle Transition Blocked" message={lifecycleError} />
      )}

      {lifecycleMessage && (
        <div
          role="status"
          className="rounded-xl border border-[#22c55e]/35 bg-[#22c55e]/10 px-4 py-2.5 text-xs text-[#86efac]"
        >
          {lifecycleMessage}
        </div>
      )}

      {showCreateForm && canWrite && (
        <form
          onSubmit={(e) => void handleCreateStrategy(e)}
          className="space-y-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs"
        >
          <p className="font-semibold text-slate-100">Create Strategy Record</p>
          {createError && (
            <p className="text-[#fca5a5]" role="alert">
              {createError}
            </p>
          )}
          <div className="grid gap-3 md:grid-cols-2">
            <input
              type="text"
              required
              value={newName}
              onChange={(e) => setNewName(e.target.value)}
              placeholder="Strategy Name"
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
            <input
              type="text"
              value={newSlug}
              onChange={(e) => setNewSlug(e.target.value)}
              placeholder="Optional slug (e.g. btc-trend-v1)"
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </div>
          <textarea
            value={newDesc}
            onChange={(e) => setNewDesc(e.target.value)}
            placeholder="Strategy methodology notes"
            rows={2}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
          />
          <div className="flex justify-end gap-2">
            <button
              type="button"
              onClick={() => setShowCreateForm(false)}
              className="rounded-lg border border-[#252c38] px-3 py-1.5 text-slate-300"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isCreating}
              className="rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] hover:bg-[#b5f28d] disabled:opacity-50"
            >
              {isCreating ? 'Creating...' : 'Create Strategy'}
            </button>
          </div>
        </form>
      )}

      <section className="grid gap-3.5 sm:grid-cols-3">
        <MetricCard
          label="Total Persisted Strategies"
          value={String(strategies.length)}
          delta={includeArchived ? 'Including archived' : 'Active view'}
          deltaTone="neutral"
          icon={<Layers className="h-4 w-4" />}
        />
        <MetricCard
          label="Active Registry Records"
          value={String(activeCount)}
          delta="Verified"
          deltaTone="profit"
          icon={<Activity className="h-4 w-4" />}
        />
        <MetricCard
          label="Archived Strategies"
          value={String(archivedCount)}
          delta="Immutable archive"
          deltaTone="neutral"
          icon={<Lock className="h-4 w-4" />}
        />
      </section>

      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs">
        <div className="relative flex-1 sm:max-w-sm">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search strategies by name or slug..."
            aria-label="Search strategies"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>
        <label className="inline-flex cursor-pointer items-center gap-2 text-slate-300">
          <input
            type="checkbox"
            checked={includeArchived}
            onChange={(e) => setIncludeArchived(e.target.checked)}
            className="accent-[#9fe870]"
          />
          <span>Include archived strategies</span>
        </label>
      </div>

      <ChartCard
        title="Strategy Registry"
        subtitle="Persisted metadata & immutable versions (performance figures remain absent until verified trading or backtests exist)"
        badge={`${filtered.length} RECORDS`}
      >
        {filtered.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
            No persisted strategies available for this view.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                <tr>
                  <th className="py-2 pr-3">Strategy</th>
                  <th className="py-2 pr-3">Slug</th>
                  <th className="py-2 pr-3">Owner</th>
                  <th className="py-2 pr-3">Status</th>
                  <th className="py-2 pr-3">Updated (IST)</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#252c38]/60">
                {filtered.map((strat) => {
                  const isExpanded = expandedUuid === strat.externalUuid
                  const versions = versionsByStrategy[strat.externalUuid] ?? []
                  const events = eventsByStrategy[strat.externalUuid] ?? []

                  return (
                    <Fragment key={strat.externalUuid}>
                      <tr
                        onClick={() => toggleExpand(strat.externalUuid)}
                        className="cursor-pointer hover:bg-[#181d26]"
                      >
                        <td className="py-2.5 pr-3 font-semibold text-slate-100">
                          <div className="flex items-center gap-1.5">
                            {isExpanded ? (
                              <ChevronDown className="h-3.5 w-3.5 text-[#9fe870]" />
                            ) : (
                              <ChevronRight className="h-3.5 w-3.5 text-slate-500" />
                            )}
                            <span>{strat.name}</span>
                          </div>
                        </td>
                        <td className="py-2.5 pr-3 font-mono text-slate-300">{strat.slug}</td>
                        <td className="py-2.5 pr-3 text-slate-300">{strat.ownerUsername}</td>
                        <td className="py-2.5 pr-3">
                          <span
                            className={`rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                              strat.archived
                                ? 'border-slate-600 bg-slate-800 text-slate-300'
                                : 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870]'
                            }`}
                          >
                            {strat.archived ? 'Archived' : 'Active'}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-400">
                          {formatNotificationTimestampIst(strat.updatedAtUtc)}
                        </td>
                      </tr>
                      {isExpanded && (
                        <tr>
                          <td colSpan={5} className="bg-[#0b0d10]/80 p-4">
                            {loadingDetailsUuid === strat.externalUuid ? (
                              <p className="text-slate-400">Loading immutable versions...</p>
                            ) : (
                              <div className="space-y-3">
                                <p className="text-slate-300">
                                  {strat.description || 'No description stored.'}
                                </p>
                                <div>
                                  <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                                    Immutable Strategy Versions ({versions.length})
                                  </p>
                                  {versions.length === 0 ? (
                                    <p className="text-slate-500">
                                      No versions created for this strategy yet.
                                    </p>
                                  ) : (
                                    <div className="space-y-2">
                                      {versions.map((ver) => {
                                        const latestRun = (
                                          qualificationByStrategy[strat.externalUuid] ?? []
                                        ).find((r) => r.strategyVersionUuid === ver.externalUuid)
                                        const paperProg = latestRun?.summary?.paperProgress
                                        const nextStep =
                                          ver.lifecycleState === 'DEVELOPMENT' &&
                                          (canWrite || canExecuteResearch)
                                            ? {
                                                target: 'BACKTESTING' as StrategyLifecycleState,
                                                label: 'Advance to BACKTESTING',
                                                reason: 'Ready for historical backtesting',
                                              }
                                            : ver.lifecycleState === 'BACKTESTING' &&
                                                canExecuteResearch
                                              ? {
                                                  target: 'VALIDATION' as StrategyLifecycleState,
                                                  label: 'Enter VALIDATION',
                                                  reason: 'Backtest completed; entering validation',
                                                }
                                              : ver.lifecycleState === 'VALIDATION' &&
                                                  canDeployPaper
                                                ? {
                                                    target: 'PAPER_TRADING' as StrategyLifecycleState,
                                                    label: 'Deploy to PAPER_TRADING',
                                                    reason:
                                                      'Stages A-C qualification gates passed; starting forward paper trading',
                                                  }
                                                : ver.lifecycleState === 'PAPER_TRADING' &&
                                                    canDeployPaper
                                                  ? {
                                                      target:
                                                        'MANUAL_APPROVAL_PENDING' as StrategyLifecycleState,
                                                      label: 'Request MANUAL_APPROVAL_PENDING',
                                                      reason:
                                                        '60d / 50-trade forward paper qualification complete; requesting independent review',
                                                    }
                                                  : ver.lifecycleState === 'PAUSED' &&
                                                      canDeployPaper
                                                    ? {
                                                        target:
                                                          'PAPER_TRADING' as StrategyLifecycleState,
                                                        label: 'Resume PAPER_TRADING',
                                                        reason: 'Cleared to resume paper trading',
                                                      }
                                                    : null

                                        return (
                                          <div
                                            key={ver.externalUuid}
                                            className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-2"
                                          >
                                            <div className="flex flex-wrap items-center gap-2">
                                              <span className="font-mono font-semibold text-[#9fe870]">
                                                v{ver.versionSemver} (#{ver.versionNumber})
                                              </span>
                                              <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase text-slate-200">
                                                {ver.lifecycleState}
                                              </span>
                                              {ver.immutable && (
                                                <span className="inline-flex items-center gap-1 text-[10px] text-amber-300">
                                                  <Lock className="h-3 w-3" />
                                                  Locked
                                                </span>
                                              )}
                                              {latestRun && (
                                                <span className="rounded border border-[#252c38] bg-[#0b0d10] px-1.5 py-0.5 font-mono text-[10px] text-slate-300">
                                                  {latestRun.qualificationStatus}
                                                  {paperProg
                                                    ? ` · ${paperProg.actualDays}/${paperProg.requiredDays}d · ${paperProg.actualCompletedTrades}/${paperProg.requiredTrades} trades`
                                                    : ''}
                                                </span>
                                              )}
                                            </div>
                                            <div className="flex flex-wrap items-center gap-2">
                                              <span className="font-mono text-[11px] text-slate-500">
                                                SHA-256: {ver.specSha256.slice(0, 16)}...
                                              </span>
                                              {nextStep && ver.immutable && (
                                                <button
                                                  type="button"
                                                  disabled={Boolean(transitioningVersionUuid)}
                                                  onClick={() =>
                                                    void handleLifecycleTransition(
                                                      strat.externalUuid,
                                                      ver.externalUuid,
                                                      nextStep.target,
                                                      nextStep.reason,
                                                    )
                                                  }
                                                  className="rounded border border-[#9fe870]/40 bg-[#9fe870]/10 px-2 py-1 text-[11px] font-medium text-[#9fe870] hover:bg-[#9fe870]/20 disabled:cursor-not-allowed disabled:opacity-50"
                                                >
                                                  {transitioningVersionUuid === ver.externalUuid
                                                    ? 'Updating...'
                                                    : nextStep.label}
                                                </button>
                                              )}
                                            </div>
                                          </div>
                                        )
                                      })}
                                    </div>
                                  )}
                                </div>
                                {events.length > 0 && (
                                  <div>
                                    <p className="mb-1 text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                                      Recent Lifecycle Events ({events.length})
                                    </p>
                                    <ul className="space-y-1 text-[11px] text-slate-400">
                                      {events.slice(0, 5).map((ev) => (
                                        <li key={ev.externalUuid}>
                                          <span className="font-mono text-slate-200">
                                            {ev.fromState ?? 'NEW'} → {ev.toState}
                                          </span>{' '}
                                          by {ev.actorUsername} ({ev.reason})
                                        </li>
                                      ))}
                                    </ul>
                                  </div>
                                )}
                              </div>
                            )}
                          </td>
                        </tr>
                      )}
                    </Fragment>
                  )
                })}
              </tbody>
            </table>
          </div>
        )}
      </ChartCard>
    </div>
  )
}
