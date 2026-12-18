import {
  Activity,
  Database,
  FlaskConical,
  RefreshCw,
  XCircle,
} from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { useDemoAuth } from '../context/demoAuth'
import { researchApi } from '../services/researchApi'
import type {
  AsyncJobStatus,
  ResearchExperimentResponse,
  ResearchWorkspaceResponse,
} from '../types/backendDomain'
import { formatNotificationTimestampIst } from '../utils/formatters'

type ResearchTab = 'experiments' | 'data'

const STATUS_BADGE: Record<AsyncJobStatus, string> = {
  QUEUED: 'border-amber-500/35 bg-amber-500/12 text-amber-300',
  RUNNING: 'border-sky-500/35 bg-sky-500/12 text-sky-300',
  COMPLETED: 'border-[#22c55e]/35 bg-[#22c55e]/12 text-[#4ade80]',
  FAILED: 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]',
  CANCELLED: 'border-slate-600 bg-slate-800 text-slate-300',
}

export function ResearchLabPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('RESEARCH_READ')
  const canWrite = hasBackendSession && hasPermission('RESEARCH_WRITE')

  const [activeTab, setActiveTab] = useState<ResearchTab>('experiments')
  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [workspace, setWorkspace] = useState<ResearchWorkspaceResponse | null>(null)
  const [experiments, setExperiments] = useState<ResearchExperimentResponse[]>([])
  const [actionError, setActionError] = useState<string | null>(null)

  const requestSeqRef = useRef(0)

  const loadResearch = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage('Sign in with a backend account to load your research workspace and experiments.')
      return
    }
    if (!canRead) {
      setViewState('unauthorized')
      setErrorMessage('Missing RESEARCH_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setActionError(null)
    try {
      const [ws, expPage] = await Promise.all([
        researchApi.getMyWorkspace(),
        researchApi.listExperiments({ page: 0, size: 50 }),
      ])
      if (seq !== requestSeqRef.current) return
      setWorkspace(ws)
      setExperiments(expPage.items)
      setViewState(expPage.items.length === 0 ? 'empty' : 'ready')
      if (expPage.items.length === 0) {
        setErrorMessage('No persisted research experiments found in your workspace.')
      }
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canRead])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadResearch()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadResearch])

  const handleCancelExperiment = async (experimentUuid: string) => {
    if (!canWrite) return
    setActionError(null)
    try {
      await researchApi.cancelExperiment(experimentUuid, 'Cancelled by user from Research Lab UI')
      await loadResearch()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Research Lab"
        description="Persisted research workspace, quantitative experiments, and async execution statuses."
        badge="RESEARCH SERVICE"
        actions={
          <button
            type="button"
            disabled={!canRead}
            onClick={() => void loadResearch()}
            className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
          >
            <RefreshCw className="h-3.5 w-3.5" />
            Refresh
          </button>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title={
            viewState === 'empty'
              ? 'No Research Experiments Persisted'
              : viewState === 'unauthenticated'
                ? 'Backend Session Required'
                : 'Research Lab Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadResearch() : undefined}
        />
      )}

      {actionError && (
        <DataStateBanner state="error" title="Research Action Error" message={actionError} />
      )}

      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Total Experiments"
          value={String(workspace?.totalExperiments ?? experiments.length)}
          delta={workspace ? `Completed: ${workspace.completedCount}` : '—'}
          deltaTone="neutral"
          icon={<FlaskConical className="h-4 w-4" />}
        />
        <MetricCard
          label="Queued / Running"
          value={String((workspace?.queuedCount ?? 0) + (workspace?.runningCount ?? 0))}
          delta={`Running: ${workspace?.runningCount ?? 0}`}
          deltaTone="neutral"
          icon={<Activity className="h-4 w-4" />}
        />
        <MetricCard
          label="Completed"
          value={String(workspace?.completedCount ?? 0)}
          delta="Verified jobs"
          deltaTone="profit"
          icon={<FlaskConical className="h-4 w-4" />}
        />
        <MetricCard
          label="Failed"
          value={String(workspace?.failedCount ?? 0)}
          delta="Execution errors"
          deltaTone={(workspace?.failedCount ?? 0) > 0 ? 'loss' : 'neutral'}
          icon={<XCircle className="h-4 w-4" />}
        />
      </section>

      <div role="tablist" className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'experiments'}
          onClick={() => setActiveTab('experiments')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium ${
            activeTab === 'experiments'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <FlaskConical className="h-3.5 w-3.5" />
          <span>Persisted Experiments ({experiments.length})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'data'}
          onClick={() => setActiveTab('data')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium ${
            activeTab === 'data'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Database className="h-3.5 w-3.5" />
          <span>Historical Market Data</span>
        </button>
      </div>

      {activeTab === 'experiments' ? (
        <ChartCard
          title="Research Experiments"
          subtitle="Persisted runs without fabricated Sharpe or win-rate metrics"
          badge={`${experiments.length} RUNS`}
        >
          {experiments.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              No research experiments have been saved yet.
            </p>
          ) : (
            <div className="space-y-3">
              {experiments.map((exp) => (
                <article
                  key={exp.externalUuid}
                  className="rounded-xl border border-[#252c38] bg-[#0b0d10] p-4 text-xs"
                >
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="space-y-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span
                          className={`rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${STATUS_BADGE[exp.status]}`}
                        >
                          {exp.status}
                        </span>
                        <span className="font-mono text-slate-300">
                          {exp.instrumentSymbol} • {exp.timeframe}
                        </span>
                        <span className="font-mono text-slate-400">
                          v{exp.strategyVersionSemver}
                        </span>
                      </div>
                      <h3 className="text-sm font-semibold text-slate-100">{exp.title}</h3>
                      <p className="font-mono text-[11px] text-slate-500">
                        Window: {formatNotificationTimestampIst(exp.dateFromUtc)} →{' '}
                        {formatNotificationTimestampIst(exp.dateToUtc)}
                      </p>
                    </div>

                    {canWrite && (exp.status === 'QUEUED' || exp.status === 'RUNNING') && (
                      <button
                        type="button"
                        onClick={() => void handleCancelExperiment(exp.externalUuid)}
                        className="rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-2.5 py-1 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                      >
                        Cancel Job
                      </button>
                    )}
                  </div>

                  {exp.resultSummaryJson && (
                    <pre className="mt-3 overflow-x-auto rounded-lg border border-[#252c38] bg-[#13171e] p-2.5 font-mono text-[11px] text-slate-300">
                      {exp.resultSummaryJson}
                    </pre>
                  )}
                </article>
              ))}
            </div>
          )}
        </ChartCard>
      ) : (
        <DataStateBanner
          state="disconnected"
          title="Historical Market Data Catalog API Not Connected"
          message="No exchange historical bar inventory endpoint is connected yet. Synthetic market datasets have been removed."
        />
      )}
    </div>
  )
}
