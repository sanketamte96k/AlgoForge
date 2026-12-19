import {
  Activity,
  AlertTriangle,
  Archive,
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Edit3,
  ExternalLink,
  Layers,
  Lock,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
} from 'lucide-react'
import { Fragment, useCallback, useEffect, useMemo, useRef, useState, type FormEvent } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { useDemoAuth } from '../context/demoAuth'
import { strategyApi } from '../services/strategyApi'
import { strategyValidationApi } from '../services/strategyValidationApi'
import type {
  ExternalSourceFormat,
  NativeStrategyIdentityResponse,
  QualificationRunResponse,
  StrategyCategory,
  StrategyLifecycleEventResponse,
  StrategyLifecycleState,
  StrategyOrigin,
  StrategyResponse,
  StrategyVerificationStatus,
  StrategyVersionResponse,
  VersionHashVerificationResponse,
} from '../types/backendDomain'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { formatNotificationTimestampIst } from '../utils/formatters'

const STRATEGY_CATEGORIES: StrategyCategory[] = [
  'TREND_FOLLOWING',
  'TREND_PULLBACK',
  'BREAKOUT',
  'MEAN_REVERSION',
  'MOMENTUM',
  'CUSTOM',
]

const VERIFICATION_STATUSES: StrategyVerificationStatus[] = [
  'UNVERIFIED',
  'PENDING_VERIFICATION',
  'VERIFIED_REPRODUCED',
  'REJECTED',
]

const LIFECYCLE_STATES: StrategyLifecycleState[] = [
  'DEVELOPMENT',
  'BACKTESTING',
  'VALIDATION',
  'PAPER_TRADING',
  'MANUAL_APPROVAL_PENDING',
  'LIVE_APPROVED',
  'LIVE_ACTIVE',
  'PAUSED',
  'RETIRED',
]

function verificationBadgeClass(status: StrategyVerificationStatus): string {
  switch (status) {
    case 'VERIFIED_REPRODUCED':
      return 'border-[#22c55e]/40 bg-[#22c55e]/10 text-[#86efac]'
    case 'PENDING_VERIFICATION':
      return 'border-sky-500/40 bg-sky-500/10 text-sky-300'
    case 'REJECTED':
      return 'border-rose-500/40 bg-rose-500/10 text-rose-300'
    default:
      return 'border-amber-500/40 bg-amber-500/10 text-amber-300'
  }
}

function originBadgeClass(origin: StrategyOrigin): string {
  return origin === 'EXTERNAL_IMPORT'
    ? 'border-purple-500/40 bg-purple-500/10 text-purple-300'
    : 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870]'
}

export function StrategiesPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('STRATEGY_READ')
  const canWrite = hasBackendSession && hasPermission('STRATEGY_WRITE')
  const canExecuteResearch = hasBackendSession && hasPermission('RESEARCH_EXECUTE')
  const canDeployPaper = hasBackendSession && hasPermission('STRATEGY_DEPLOY_PAPER')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [strategies, setStrategies] = useState<StrategyResponse[]>([])
  const [nativeIdentities, setNativeIdentities] = useState<NativeStrategyIdentityResponse[]>([])
  const [isBootstrappingNative, setIsBootstrappingNative] = useState(false)

  // Server-backed filters
  const [includeArchived, setIncludeArchived] = useState(false)
  const [originFilter, setOriginFilter] = useState<'ALL' | StrategyOrigin>('ALL')
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | StrategyCategory>('ALL')
  const [verificationFilter, setVerificationFilter] = useState<'ALL' | StrategyVerificationStatus>('ALL')
  const [lifecycleFilter, setLifecycleFilter] = useState<'ALL' | StrategyLifecycleState>('ALL')
  const [searchQuery, setSearchQuery] = useState('')

  const [expandedUuid, setExpandedUuid] = useState<string | null>(null)
  const [versionsByStrategy, setVersionsByStrategy] = useState<Record<string, StrategyVersionResponse[]>>({})
  const [eventsByStrategy, setEventsByStrategy] = useState<Record<string, StrategyLifecycleEventResponse[]>>({})
  const [qualificationByStrategy, setQualificationByStrategy] = useState<
    Record<string, QualificationRunResponse[]>
  >({})
  const [loadingDetailsUuid, setLoadingDetailsUuid] = useState<string | null>(null)
  const [transitioningVersionUuid, setTransitioningVersionUuid] = useState<string | null>(null)
  const [hashResults, setHashResults] = useState<Record<string, VersionHashVerificationResponse>>({})
  const [hashErrors, setHashErrors] = useState<Record<string, string>>({})
  const [verifyingVersionUuid, setVerifyingVersionUuid] = useState<string | null>(null)
  const [lifecycleError, setLifecycleError] = useState<string | null>(null)
  const [lifecycleMessage, setLifecycleMessage] = useState<string | null>(null)

  // Create Strategy form state
  const [showCreateForm, setShowCreateForm] = useState(false)
  const [createOrigin, setCreateOrigin] = useState<StrategyOrigin>('NATIVE')
  const [createCategory, setCreateCategory] = useState<StrategyCategory>('TREND_FOLLOWING')
  const [newName, setNewName] = useState('')
  const [newSlug, setNewSlug] = useState('')
  const [newDesc, setNewDesc] = useState('')
  const [newProposedInstruments, setNewProposedInstruments] = useState('BTCUSD, ETHUSD')
  const [extProvider, setExtProvider] = useState('')
  const [extUrl, setExtUrl] = useState('')
  const [extOrigName, setExtOrigName] = useState('')
  const [extOrigVersion, setExtOrigVersion] = useState('')
  const [extProvenance, setExtProvenance] = useState('')
  const [extFormat, setExtFormat] = useState<ExternalSourceFormat>('PSEUDOCODE')
  const [extRawCode, setExtRawCode] = useState('')
  const [extClaimedReturn, setExtClaimedReturn] = useState('')
  const [extClaimedPf, setExtClaimedPf] = useState('')
  const [extClaimedDd, setExtClaimedDd] = useState('')
  const [extClaimedTf, setExtClaimedTf] = useState('')
  const [createError, setCreateError] = useState<string | null>(null)
  const [isCreating, setIsCreating] = useState(false)

  // Inline Edit Metadata, New Version, and Archive states (keyed to expanded strategy)
  const [editingUuid, setEditingUuid] = useState<string | null>(null)
  const [editName, setEditName] = useState('')
  const [editDesc, setEditDesc] = useState('')
  const [editCategory, setEditCategory] = useState<StrategyCategory>('CUSTOM')
  const [editProposed, setEditProposed] = useState('')
  const [isSavingEdit, setIsSavingEdit] = useState(false)

  const [newVersionStrategyUuid, setNewVersionStrategyUuid] = useState<string | null>(null)
  const [verSemver, setVerSemver] = useState('')
  const [verSummary, setVerSummary] = useState('')
  const [verParentUuid, setVerParentUuid] = useState('')
  const [verDslJson, setVerDslJson] = useState('{"schemaVersion":"1.0","registryOnly":true,"instruments":["BTCUSD"]}')
  const [verImmutable, setVerImmutable] = useState(true)
  const [verError, setVerError] = useState<string | null>(null)
  const [isCreatingVersion, setIsCreatingVersion] = useState(false)

  const [archivingUuid, setArchivingUuid] = useState<string | null>(null)
  const [archiveReason, setArchiveReason] = useState('')
  const [isArchiving, setIsArchiving] = useState(false)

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
      const [page, identities] = await Promise.all([
        strategyApi.listStrategies({
          includeArchived,
          origin: originFilter === 'ALL' ? undefined : originFilter,
          category: categoryFilter === 'ALL' ? undefined : categoryFilter,
          verificationStatus: verificationFilter === 'ALL' ? undefined : verificationFilter,
          lifecycleState: lifecycleFilter === 'ALL' ? undefined : lifecycleFilter,
          search: searchQuery.trim() || undefined,
          page: 0,
          size: 50,
        }),
        strategyApi.listNativeIdentities().catch(() => [] as NativeStrategyIdentityResponse[]),
      ])
      if (seq !== requestSeqRef.current) return
      setStrategies(page.items)
      setNativeIdentities(identities)
      setViewState(page.items.length === 0 ? 'empty' : 'ready')
      if (page.items.length === 0) {
        setErrorMessage('No persisted strategies match the active filters.')
      }
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [
    hasBackendSession,
    canRead,
    includeArchived,
    originFilter,
    categoryFilter,
    verificationFilter,
    lifecycleFilter,
    searchQuery,
  ])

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

  const handleBootstrapNative = async () => {
    if (!canWrite || isBootstrappingNative) return
    setIsBootstrappingNative(true)
    setLifecycleError(null)
    setLifecycleMessage(null)
    try {
      await strategyApi.bootstrapNativeIdentities()
      setLifecycleMessage(
        'Registered the five initial native logical strategy identities (rules deferred to Phase 17.3/17.4).',
      )
      await loadStrategies()
    } catch (error) {
      setLifecycleError(classifyApiError(error).message)
    } finally {
      setIsBootstrappingNative(false)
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
      setLifecycleMessage(`Version v${updated.versionSemver} transitioned to ${updated.lifecycleState}.`)
      await Promise.all([loadStrategyDetails(strategyUuid), loadStrategies()])
    } catch (error) {
      setLifecycleError(classifyApiError(error).message)
    } finally {
      setTransitioningVersionUuid(null)
    }
  }

  const handleVerifyHash = async (strategyUuid: string, versionUuid: string) => {
    if (verifyingVersionUuid) return
    setVerifyingVersionUuid(versionUuid)
    setHashErrors((prev) => {
      const next = { ...prev }
      delete next[versionUuid]
      return next
    })
    try {
      const res = await strategyApi.verifyVersionHash(strategyUuid, versionUuid)
      setHashResults((prev) => ({ ...prev, [versionUuid]: res }))
    } catch (error) {
      setHashErrors((prev) => ({ ...prev, [versionUuid]: classifyApiError(error).message }))
    } finally {
      setVerifyingVersionUuid(null)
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

  const parseProposedList = (raw: string): string[] | undefined => {
    const items = raw
      .split(',')
      .map((s) => s.trim().toUpperCase())
      .filter(Boolean)
    return items.length > 0 ? items : undefined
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
        strategyOrigin: createOrigin,
        strategyCategory: createCategory,
        proposedInstruments: parseProposedList(newProposedInstruments),
        externalMetadata:
          createOrigin === 'EXTERNAL_IMPORT'
            ? {
                providerName: extProvider.trim(),
                sourceUrlOrRepo: extUrl.trim(),
                originalStrategyName: extOrigName.trim(),
                originalVersion: extOrigVersion.trim(),
                sourceProvenance: extProvenance.trim(),
                rawSourceFormat: extFormat,
                rawSourceCode: extRawCode.trim() || undefined,
                claimedReturnPct: extClaimedReturn.trim() || undefined,
                claimedProfitFactor: extClaimedPf.trim() || undefined,
                claimedMaxDrawdownPct: extClaimedDd.trim() || undefined,
                claimedTimeframe: extClaimedTf.trim() || undefined,
              }
            : undefined,
      })
      setNewName('')
      setNewSlug('')
      setNewDesc('')
      setExtProvider('')
      setExtUrl('')
      setExtOrigName('')
      setExtOrigVersion('')
      setExtProvenance('')
      setExtRawCode('')
      setExtClaimedReturn('')
      setExtClaimedPf('')
      setExtClaimedDd('')
      setExtClaimedTf('')
      setShowCreateForm(false)
      await loadStrategies()
    } catch (error) {
      setCreateError(classifyApiError(error).message)
    } finally {
      setIsCreating(false)
    }
  }

  const startEditMetadata = (strat: StrategyResponse) => {
    setEditingUuid(strat.externalUuid)
    setEditName(strat.name)
    setEditDesc(strat.description ?? '')
    setEditCategory(strat.strategyCategory ?? 'CUSTOM')
    setEditProposed((strat.proposedInstruments ?? []).join(', '))
  }

  const handleSaveMetadata = async (e: FormEvent, strategyUuid: string) => {
    e.preventDefault()
    if (!canWrite || isSavingEdit) return
    setIsSavingEdit(true)
    setLifecycleError(null)
    try {
      await strategyApi.updateStrategyMetadata(strategyUuid, {
        name: editName.trim(),
        description: editDesc.trim() || undefined,
        strategyCategory: editCategory,
        proposedInstruments: parseProposedList(editProposed),
      })
      setEditingUuid(null)
      setLifecycleMessage('Updated strategy registry metadata.')
      await loadStrategies()
    } catch (error) {
      setLifecycleError(classifyApiError(error).message)
    } finally {
      setIsSavingEdit(false)
    }
  }

  const handleCreateVersion = async (e: FormEvent, strategyUuid: string) => {
    e.preventDefault()
    if (!canWrite || isCreatingVersion) return
    setIsCreatingVersion(true)
    setVerError(null)
    try {
      const created = await strategyApi.createVersion(strategyUuid, {
        versionSemver: verSemver.trim() || undefined,
        changeSummary: verSummary.trim() || undefined,
        parentVersionUuid: verParentUuid.trim() || undefined,
        dslSpecJson: verDslJson,
        immutable: verImmutable,
      })
      setNewVersionStrategyUuid(null)
      setVerSemver('')
      setVerSummary('')
      setVerParentUuid('')
      setLifecycleMessage(
        `Created version v${created.versionSemver} (SHA-256: ${created.specSha256.slice(0, 12)}...).`,
      )
      await Promise.all([loadStrategyDetails(strategyUuid), loadStrategies()])
    } catch (error) {
      setVerError(classifyApiError(error).message)
    } finally {
      setIsCreatingVersion(false)
    }
  }

  const handleArchiveStrategy = async (e: FormEvent, strategyUuid: string) => {
    e.preventDefault()
    if (!canWrite || isArchiving || archiveReason.trim().length < 3) return
    setIsArchiving(true)
    setLifecycleError(null)
    try {
      const archived = await strategyApi.archiveStrategy(strategyUuid, archiveReason.trim())
      setArchivingUuid(null)
      setArchiveReason('')
      setLifecycleMessage(`Strategy '${archived.slug}' archived and versions retired.`)
      await Promise.all([loadStrategyDetails(strategyUuid), loadStrategies()])
    } catch (error) {
      setLifecycleError(classifyApiError(error).message)
    } finally {
      setIsArchiving(false)
    }
  }

  const filtered = useMemo(() => strategies, [strategies])
  const activeCount = strategies.filter((s) => !s.archived).length
  const externalUnverifiedCount = strategies.filter(
    (s) =>
      (s.strategyOrigin ?? 'NATIVE') === 'EXTERNAL_IMPORT' &&
      (s.verificationStatus ?? 'UNVERIFIED') === 'UNVERIFIED',
  ).length
  const missingNativeCount = nativeIdentities.filter((n) => !n.registered).length

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Strategies"
        description="Persisted Strategy Registry with native archetypes, quarantined external candidates, immutable versions, and SHA-256 verification."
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
            {canWrite && missingNativeCount > 0 && (
              <button
                type="button"
                disabled={isBootstrappingNative}
                onClick={() => void handleBootstrapNative()}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#9fe870]/40 bg-[#9fe870]/10 px-3 py-1.5 text-xs font-medium text-[#9fe870] hover:bg-[#9fe870]/20 disabled:opacity-50"
              >
                <Layers className="h-3.5 w-3.5" />
                {isBootstrappingNative ? 'Registering...' : `Bootstrap ${missingNativeCount} Native`}
              </button>
            )}
            {canWrite && (
              <button
                type="button"
                onClick={() => setShowCreateForm((prev) => !prev)}
                className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                <Plus className="h-3.5 w-3.5" />
                Register Strategy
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
              ? 'No Matching Strategies'
              : viewState === 'unauthenticated'
                ? 'Backend Session Required'
                : 'Strategy Registry Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadStrategies() : undefined}
        />
      )}

      {lifecycleError && (
        <DataStateBanner state="error" title="Registry Action Blocked" message={lifecycleError} />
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
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="font-semibold text-slate-100">Register Strategy in Registry</p>
            <div className="flex items-center gap-2">
              <button
                type="button"
                onClick={() => setCreateOrigin('NATIVE')}
                className={`rounded-md border px-2.5 py-1 text-[11px] font-semibold ${
                  createOrigin === 'NATIVE'
                    ? 'border-[#9fe870] bg-[#9fe870]/15 text-[#9fe870]'
                    : 'border-[#252c38] bg-[#0b0d10] text-slate-400'
                }`}
              >
                Native Strategy
              </button>
              <button
                type="button"
                onClick={() => setCreateOrigin('EXTERNAL_IMPORT')}
                className={`rounded-md border px-2.5 py-1 text-[11px] font-semibold ${
                  createOrigin === 'EXTERNAL_IMPORT'
                    ? 'border-amber-400 bg-amber-500/15 text-amber-300'
                    : 'border-[#252c38] bg-[#0b0d10] text-slate-400'
                }`}
              >
                External Candidate (Quarantined UNVERIFIED)
              </button>
            </div>
          </div>

          {createError && (
            <p className="text-[#fca5a5]" role="alert">
              {createError}
            </p>
          )}

          <div className="grid gap-3 md:grid-cols-3">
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
            <select
              aria-label="Strategy Category"
              value={createCategory}
              onChange={(e) => setCreateCategory(e.target.value as StrategyCategory)}
              className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              {STRATEGY_CATEGORIES.map((cat) => (
                <option key={cat} value={cat}>
                  {cat}
                </option>
              ))}
            </select>
          </div>

          <div className="grid gap-3 md:grid-cols-2">
            <textarea
              value={newDesc}
              onChange={(e) => setNewDesc(e.target.value)}
              placeholder="Strategy description / hypothesis (registry metadata only)"
              rows={2}
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
            <input
              type="text"
              value={newProposedInstruments}
              onChange={(e) => setNewProposedInstruments(e.target.value)}
              placeholder="Proposed instruments (comma-separated, e.g. BTCUSD, ETHUSD, XRPUSD)"
              className="h-fit rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </div>

          {createOrigin === 'EXTERNAL_IMPORT' && (
            <div className="space-y-3 rounded-lg border border-amber-500/35 bg-amber-500/5 p-3">
              <div className="flex items-center gap-2 text-amber-300">
                <AlertTriangle className="h-3.5 w-3.5" />
                <span className="font-semibold uppercase tracking-wide">
                  External Strategy Quarantine — Always Stored as UNVERIFIED (Code Never Executed)
                </span>
              </div>
              <div className="grid gap-3 md:grid-cols-3">
                <input
                  type="text"
                  required
                  value={extProvider}
                  onChange={(e) => setExtProvider(e.target.value)}
                  placeholder="Provider / Author Name *"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  required
                  value={extUrl}
                  onChange={(e) => setExtUrl(e.target.value)}
                  placeholder="Source URL or Repository *"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  required
                  value={extOrigName}
                  onChange={(e) => setExtOrigName(e.target.value)}
                  placeholder="Original Strategy Name *"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  required
                  value={extOrigVersion}
                  onChange={(e) => setExtOrigVersion(e.target.value)}
                  placeholder="Original Version (e.g. 2.1.0) *"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  required
                  value={extProvenance}
                  onChange={(e) => setExtProvenance(e.target.value)}
                  placeholder="Source Provenance Note *"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <select
                  aria-label="External Source Format"
                  value={extFormat}
                  onChange={(e) => setExtFormat(e.target.value as ExternalSourceFormat)}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                >
                  <option value="PSEUDOCODE">PSEUDOCODE</option>
                  <option value="PINE_SCRIPT">PINE_SCRIPT</option>
                  <option value="PYTHON">PYTHON (Inert Text Only)</option>
                  <option value="JSON_SPEC">JSON_SPEC</option>
                  <option value="OTHER">OTHER</option>
                </select>
              </div>
              <textarea
                value={extRawCode}
                onChange={(e) => setExtRawCode(e.target.value)}
                placeholder="Optional inert source rules / code text (stored with SHA-256; never executed)"
                rows={2}
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100"
              />
              <div className="grid gap-3 md:grid-cols-4">
                <input
                  type="text"
                  value={extClaimedReturn}
                  onChange={(e) => setExtClaimedReturn(e.target.value)}
                  placeholder="Claimed Return % (UNVERIFIED)"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  value={extClaimedPf}
                  onChange={(e) => setExtClaimedPf(e.target.value)}
                  placeholder="Claimed Profit Factor"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  value={extClaimedDd}
                  onChange={(e) => setExtClaimedDd(e.target.value)}
                  placeholder="Claimed Max DD %"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
                <input
                  type="text"
                  value={extClaimedTf}
                  onChange={(e) => setExtClaimedTf(e.target.value)}
                  placeholder="Claimed Timeframe (e.g. 1h)"
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100"
                />
              </div>
            </div>
          )}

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
              {isCreating ? 'Registering...' : 'Save Registry Record'}
            </button>
          </div>
        </form>
      )}

      <section className="grid gap-3.5 sm:grid-cols-3">
        <MetricCard
          label="Matching Strategies"
          value={String(strategies.length)}
          delta={includeArchived ? 'Including archived' : 'Active registry'}
          deltaTone="neutral"
          icon={<Layers className="h-4 w-4" />}
        />
        <MetricCard
          label="Active Registry Records"
          value={String(activeCount)}
          delta="Persisted"
          deltaTone="profit"
          icon={<Activity className="h-4 w-4" />}
        />
        <MetricCard
          label="External UNVERIFIED"
          value={String(externalUnverifiedCount)}
          delta="Quarantined claims"
          deltaTone={externalUnverifiedCount > 0 ? 'loss' : 'neutral'}
          icon={<AlertTriangle className="h-4 w-4" />}
        />
      </section>

      <div className="grid gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 text-xs md:grid-cols-6">
        <div className="relative md:col-span-2">
          <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500" />
          <input
            type="search"
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            placeholder="Search name, slug, or description..."
            aria-label="Search strategies"
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
          />
        </div>
        <select
          aria-label="Filter by origin"
          value={originFilter}
          onChange={(e) => setOriginFilter(e.target.value as 'ALL' | StrategyOrigin)}
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100"
        >
          <option value="ALL">All Origins</option>
          <option value="NATIVE">NATIVE</option>
          <option value="EXTERNAL_IMPORT">EXTERNAL_IMPORT</option>
        </select>
        <select
          aria-label="Filter by category"
          value={categoryFilter}
          onChange={(e) => setCategoryFilter(e.target.value as 'ALL' | StrategyCategory)}
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100"
        >
          <option value="ALL">All Categories</option>
          {STRATEGY_CATEGORIES.map((c) => (
            <option key={c} value={c}>
              {c}
            </option>
          ))}
        </select>
        <select
          aria-label="Filter by verification status"
          value={verificationFilter}
          onChange={(e) => setVerificationFilter(e.target.value as 'ALL' | StrategyVerificationStatus)}
          className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-100"
        >
          <option value="ALL">All Verification</option>
          {VERIFICATION_STATUSES.map((v) => (
            <option key={v} value={v}>
              {v}
            </option>
          ))}
        </select>
        <div className="flex items-center justify-between gap-2">
          <select
            aria-label="Filter by lifecycle state"
            value={lifecycleFilter}
            onChange={(e) => setLifecycleFilter(e.target.value as 'ALL' | StrategyLifecycleState)}
            className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-2 py-2 text-slate-100"
          >
            <option value="ALL">All States</option>
            {LIFECYCLE_STATES.map((st) => (
              <option key={st} value={st}>
                {st}
              </option>
            ))}
          </select>
        </div>
        <label className="inline-flex cursor-pointer items-center gap-2 text-slate-300 md:col-span-6">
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
        subtitle="Truthful persisted metadata, immutable versions, and SHA-256 verification (QUALIFIED never enables LIVE execution)"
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
                  <th className="py-2 pr-3">Origin</th>
                  <th className="py-2 pr-3">Category</th>
                  <th className="py-2 pr-3">Current Version</th>
                  <th className="py-2 pr-3">Lifecycle</th>
                  <th className="py-2 pr-3">Verification</th>
                  <th className="py-2 pr-3">Updated (IST)</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#252c38]/60">
                {filtered.map((strat) => {
                  const isExpanded = expandedUuid === strat.externalUuid
                  const versions = versionsByStrategy[strat.externalUuid] ?? []
                  const events = eventsByStrategy[strat.externalUuid] ?? []
                  const origin = strat.strategyOrigin ?? 'NATIVE'
                  const category = strat.strategyCategory ?? 'CUSTOM'
                  const verification = strat.verificationStatus ?? 'UNVERIFIED'
                  const stage = strat.registryStage ?? (strat.archived ? 'ARCHIVED' : 'DRAFT')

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
                            <div>
                              <p>{strat.name}</p>
                              <p className="font-mono text-[10px] font-normal text-slate-400">
                                {strat.slug} · {strat.ownerUsername}
                              </p>
                            </div>
                          </div>
                        </td>
                        <td className="py-2.5 pr-3">
                          <span
                            className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${originBadgeClass(origin)}`}
                          >
                            {origin === 'EXTERNAL_IMPORT' ? 'EXTERNAL' : 'NATIVE'}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-300">{category}</td>
                        <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-200">
                          {strat.currentVersionSemver ? `v${strat.currentVersionSemver}` : 'No versions'}
                        </td>
                        <td className="py-2.5 pr-3">
                          <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase text-slate-200">
                            {stage}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3">
                          <span
                            className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${verificationBadgeClass(verification)}`}
                          >
                            {verification}
                          </span>
                        </td>
                        <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-400">
                          {formatNotificationTimestampIst(strat.updatedAtUtc)}
                        </td>
                      </tr>
                      {isExpanded && (
                        <tr>
                          <td colSpan={7} className="bg-[#0b0d10]/80 p-4">
                            {loadingDetailsUuid === strat.externalUuid ? (
                              <p className="text-slate-400">Loading immutable versions...</p>
                            ) : (
                              <div className="space-y-4">
                                <div className="flex flex-wrap items-start justify-between gap-3">
                                  <div className="space-y-1">
                                    <p className="text-slate-200">
                                      {strat.description || 'No description stored.'}
                                    </p>
                                    {strat.proposedInstruments && strat.proposedInstruments.length > 0 && (
                                      <p className="font-mono text-[11px] text-slate-400">
                                        Proposed instruments: {strat.proposedInstruments.join(', ')}
                                      </p>
                                    )}
                                    {strat.unsupportedProposedInstruments &&
                                      strat.unsupportedProposedInstruments.length > 0 && (
                                        <p className="inline-flex items-center gap-1 rounded border border-amber-500/40 bg-amber-500/10 px-2 py-0.5 text-[11px] text-amber-300">
                                          <AlertTriangle className="h-3 w-3" />
                                          Blocked from research/backtesting until instrument onboarding:{' '}
                                          {strat.unsupportedProposedInstruments.join(', ')}
                                        </p>
                                      )}
                                  </div>
                                  {canWrite && !strat.archived && (
                                    <div className="flex flex-wrap items-center gap-2">
                                      <button
                                        type="button"
                                        onClick={() => startEditMetadata(strat)}
                                        className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1 text-[11px] text-slate-200 hover:border-[#323c4c]"
                                      >
                                        <Edit3 className="h-3 w-3" />
                                        Edit Metadata
                                      </button>
                                      <button
                                        type="button"
                                        onClick={() => {
                                          setNewVersionStrategyUuid((prev) =>
                                            prev === strat.externalUuid ? null : strat.externalUuid,
                                          )
                                          setVerParentUuid(versions[0]?.externalUuid ?? '')
                                        }}
                                        className="inline-flex items-center gap-1 rounded border border-[#9fe870]/40 bg-[#9fe870]/10 px-2.5 py-1 text-[11px] text-[#9fe870]"
                                      >
                                        <Plus className="h-3 w-3" />
                                        New Version
                                      </button>
                                      <button
                                        type="button"
                                        onClick={() => setArchivingUuid(strat.externalUuid)}
                                        className="inline-flex items-center gap-1 rounded border border-rose-500/40 bg-rose-500/10 px-2.5 py-1 text-[11px] text-rose-300"
                                      >
                                        <Archive className="h-3 w-3" />
                                        Archive
                                      </button>
                                    </div>
                                  )}
                                </div>

                                {strat.externalMetadata && (
                                  <div className="space-y-2 rounded-lg border border-amber-500/35 bg-amber-500/5 p-3">
                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                      <span className="font-semibold text-amber-300">
                                        External Provenance &amp; Claimed Metrics (
                                        {strat.externalMetadata.claimTrustLabel})
                                      </span>
                                      <span className="inline-flex items-center gap-1 font-mono text-[10px] text-slate-400">
                                        <ExternalLink className="h-3 w-3" />
                                        {strat.externalMetadata.sourceUrlOrRepo}
                                      </span>
                                    </div>
                                    <p className="text-[11px] text-slate-300">
                                      Provider: <strong className="text-slate-100">{strat.externalMetadata.providerName}</strong>{' '}
                                      · Original: <span className="font-mono">{strat.externalMetadata.originalStrategyName}</span> v
                                      {strat.externalMetadata.originalVersion} · Provenance:{' '}
                                      {strat.externalMetadata.sourceProvenance}
                                    </p>
                                    <p className="font-mono text-[11px] text-amber-200/90">
                                      UNVERIFIED Claimed Metrics — Return:{' '}
                                      {strat.externalMetadata.claimedReturnPct ?? 'N/A'}% · PF:{' '}
                                      {strat.externalMetadata.claimedProfitFactor ?? 'N/A'} · MaxDD:{' '}
                                      {strat.externalMetadata.claimedMaxDrawdownPct ?? 'N/A'}% · TF:{' '}
                                      {strat.externalMetadata.claimedTimeframe ?? 'N/A'}
                                    </p>
                                  </div>
                                )}

                                {editingUuid === strat.externalUuid && (
                                  <form
                                    onSubmit={(e) => void handleSaveMetadata(e, strat.externalUuid)}
                                    className="space-y-2 rounded-lg border border-[#252c38] bg-[#13171e] p-3"
                                  >
                                    <p className="font-semibold text-slate-200">Update Strategy Metadata</p>
                                    <div className="grid gap-2 md:grid-cols-3">
                                      <input
                                        type="text"
                                        required
                                        value={editName}
                                        onChange={(e) => setEditName(e.target.value)}
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100"
                                      />
                                      <select
                                        value={editCategory}
                                        onChange={(e) => setEditCategory(e.target.value as StrategyCategory)}
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100"
                                      >
                                        {STRATEGY_CATEGORIES.map((c) => (
                                          <option key={c} value={c}>
                                            {c}
                                          </option>
                                        ))}
                                      </select>
                                      <input
                                        type="text"
                                        value={editProposed}
                                        onChange={(e) => setEditProposed(e.target.value)}
                                        placeholder="Proposed instruments (BTCUSD, ETHUSD)"
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100"
                                      />
                                    </div>
                                    <textarea
                                      rows={2}
                                      value={editDesc}
                                      onChange={(e) => setEditDesc(e.target.value)}
                                      className="w-full rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100"
                                    />
                                    <div className="flex justify-end gap-2">
                                      <button
                                        type="button"
                                        onClick={() => setEditingUuid(null)}
                                        className="rounded border border-[#252c38] px-2.5 py-1 text-slate-300"
                                      >
                                        Cancel
                                      </button>
                                      <button
                                        type="submit"
                                        disabled={isSavingEdit}
                                        className="rounded bg-[#9fe870] px-2.5 py-1 font-semibold text-[#0b0d10]"
                                      >
                                        {isSavingEdit ? 'Saving...' : 'Save Metadata'}
                                      </button>
                                    </div>
                                  </form>
                                )}

                                {archivingUuid === strat.externalUuid && (
                                  <form
                                    onSubmit={(e) => void handleArchiveStrategy(e, strat.externalUuid)}
                                    className="space-y-2 rounded-lg border border-rose-500/40 bg-rose-500/5 p-3"
                                  >
                                    <p className="font-semibold text-rose-300">
                                      Confirm Strategy Archival (irreversible; retires all versions)
                                    </p>
                                    <input
                                      type="text"
                                      required
                                      minLength={3}
                                      value={archiveReason}
                                      onChange={(e) => setArchiveReason(e.target.value)}
                                      placeholder="Reason for archiving (min 3 characters)"
                                      className="w-full rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100"
                                    />
                                    <div className="flex justify-end gap-2">
                                      <button
                                        type="button"
                                        onClick={() => setArchivingUuid(null)}
                                        className="rounded border border-[#252c38] px-2.5 py-1 text-slate-300"
                                      >
                                        Cancel
                                      </button>
                                      <button
                                        type="submit"
                                        disabled={isArchiving}
                                        className="rounded bg-rose-500 px-2.5 py-1 font-semibold text-white"
                                      >
                                        {isArchiving ? 'Archiving...' : 'Confirm Archive'}
                                      </button>
                                    </div>
                                  </form>
                                )}

                                {newVersionStrategyUuid === strat.externalUuid && (
                                  <form
                                    onSubmit={(e) => void handleCreateVersion(e, strat.externalUuid)}
                                    className="space-y-2 rounded-lg border border-[#252c38] bg-[#13171e] p-3"
                                  >
                                    <p className="font-semibold text-slate-200">
                                      Create Immutable Version Specification
                                    </p>
                                    {verError && (
                                      <p className="text-[#fca5a5]" role="alert">
                                        {verError}
                                      </p>
                                    )}
                                    <div className="grid gap-2 md:grid-cols-3">
                                      <input
                                        type="text"
                                        value={verSemver}
                                        onChange={(e) => setVerSemver(e.target.value)}
                                        placeholder="Semver (optional, e.g. 1.0.0)"
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100"
                                      />
                                      <input
                                        type="text"
                                        value={verSummary}
                                        onChange={(e) => setVerSummary(e.target.value)}
                                        placeholder="Change summary"
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-100"
                                      />
                                      <input
                                        type="text"
                                        value={verParentUuid}
                                        onChange={(e) => setVerParentUuid(e.target.value)}
                                        placeholder="Parent version UUID (optional)"
                                        className="rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-slate-100"
                                      />
                                    </div>
                                    <textarea
                                      rows={3}
                                      required
                                      value={verDslJson}
                                      onChange={(e) => setVerDslJson(e.target.value)}
                                      className="w-full rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-mono text-[11px] text-slate-100"
                                    />
                                    <div className="flex flex-wrap items-center justify-between gap-2">
                                      <label className="inline-flex items-center gap-2 text-slate-300">
                                        <input
                                          type="checkbox"
                                          checked={verImmutable}
                                          onChange={(e) => setVerImmutable(e.target.checked)}
                                          className="accent-[#9fe870]"
                                        />
                                        <span>Lock immediately as immutable SHA-256 version</span>
                                      </label>
                                      <div className="flex gap-2">
                                        <button
                                          type="button"
                                          onClick={() => setNewVersionStrategyUuid(null)}
                                          className="rounded border border-[#252c38] px-2.5 py-1 text-slate-300"
                                        >
                                          Cancel
                                        </button>
                                        <button
                                          type="submit"
                                          disabled={isCreatingVersion}
                                          className="rounded bg-[#9fe870] px-2.5 py-1 font-semibold text-[#0b0d10]"
                                        >
                                          {isCreatingVersion ? 'Saving...' : 'Create Version'}
                                        </button>
                                      </div>
                                    </div>
                                  </form>
                                )}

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
                                        const hashCheck = hashResults[ver.externalUuid]
                                        const hashErr = hashErrors[ver.externalUuid]
                                        const nextStep =
                                          ver.lifecycleState === 'DEVELOPMENT' &&
                                          (canWrite || canExecuteResearch)
                                            ? {
                                                target: 'BACKTESTING' as StrategyLifecycleState,
                                                label: 'Advance to BACKTESTING',
                                                reason: 'Ready for historical backtesting',
                                              }
                                            : ver.lifecycleState === 'BACKTESTING' && canExecuteResearch
                                              ? {
                                                  target: 'VALIDATION' as StrategyLifecycleState,
                                                  label: 'Enter VALIDATION',
                                                  reason: 'Backtest completed; entering validation',
                                                }
                                              : ver.lifecycleState === 'VALIDATION' && canDeployPaper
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
                                                  : ver.lifecycleState === 'PAUSED' && canDeployPaper
                                                    ? {
                                                        target: 'PAPER_TRADING' as StrategyLifecycleState,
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
                                              {ver.parentVersionUuid && (
                                                <span className="font-mono text-[10px] text-slate-500">
                                                  Parent: {ver.parentVersionUuid.slice(0, 8)}...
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
                                              <button
                                                type="button"
                                                disabled={verifyingVersionUuid === ver.externalUuid}
                                                onClick={() =>
                                                  void handleVerifyHash(strat.externalUuid, ver.externalUuid)
                                                }
                                                className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#0b0d10] px-2 py-1 text-[11px] text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
                                              >
                                                <ShieldCheck className="h-3 w-3 text-[#9fe870]" />
                                                {verifyingVersionUuid === ver.externalUuid
                                                  ? 'Verifying...'
                                                  : 'Verify Hash'}
                                              </button>
                                              {hashCheck && (
                                                <span className="inline-flex items-center gap-1 text-[10px] text-[#86efac]">
                                                  <CheckCircle2 className="h-3 w-3" />
                                                  SHA-256 Verified
                                                </span>
                                              )}
                                              {hashErr && (
                                                <span className="text-[10px] text-rose-300">{hashErr}</span>
                                              )}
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
