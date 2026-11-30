import {
  Activity,
  BookmarkCheck,
  Database,
  FlaskConical,
  GitCompare,
  Info,
  Layers,
  LineChart,
} from 'lucide-react'
import { lazy, Suspense, useEffect, useMemo, useRef, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { SavedExperimentsPanel } from '../components/research/SavedExperimentsPanel'
import {
  StrategyResearchForm,
  type ResearchFormPayload,
} from '../components/research/StrategyResearchForm'
import {
  buildSimulatedExperimentMetrics,
  DEMO_RESEARCH_EXPERIMENTS,
} from '../services/mockResearchData'
import type { ResearchExperiment } from '../types/research'
import { scrollMainToTop } from '../utils/scroll'

const IndicatorAnalysisPanel = lazy(() =>
  import('../components/research/IndicatorAnalysisPanel').then((m) => ({
    default: m.IndicatorAnalysisPanel,
  })),
)
const ExperimentComparisonPanel = lazy(() =>
  import('../components/research/ExperimentComparisonPanel').then((m) => ({
    default: m.ExperimentComparisonPanel,
  })),
)
const HistoricalDataPanel = lazy(() =>
  import('../components/research/HistoricalDataPanel').then((m) => ({
    default: m.HistoricalDataPanel,
  })),
)

type ResearchTab = 'research' | 'indicators' | 'compare' | 'data'

function bumpMinorVersion(version: string): string {
  const match = /^v(\d+)\.(\d+)$/.exec(version.trim())
  if (!match) return `${version}.1`
  const major = Number(match[1])
  const minor = Number(match[2]) + 1
  return `v${major}.${minor}`
}

function getTodayDateString(): string {
  return new Date().toISOString().slice(0, 10)
}

export function ResearchLabPage() {
  const [activeTab, setActiveTab] = useState<ResearchTab>('research')
  const [experiments, setExperiments] = useState<ResearchExperiment[]>(
    DEMO_RESEARCH_EXPERIMENTS,
  )
  const [editingExperiment, setEditingExperiment] =
    useState<ResearchExperiment | null>(null)
  const [compareIds, setCompareIds] = useState<string[]>([
    DEMO_RESEARCH_EXPERIMENTS[0].id,
    DEMO_RESEARCH_EXPERIMENTS[1].id,
    DEMO_RESEARCH_EXPERIMENTS[2].id,
  ])
  const [savedNotice, setSavedNotice] = useState<string | null>(null)
  const noticeTimerRef = useRef<number | null>(null)

  useEffect(() => {
    return () => {
      if (noticeTimerRef.current !== null) {
        window.clearTimeout(noticeTimerRef.current)
      }
    }
  }, [])

  const showNotice = (msg: string) => {
    setSavedNotice(msg)
    if (noticeTimerRef.current !== null) {
      window.clearTimeout(noticeTimerRef.current)
    }
    noticeTimerRef.current = window.setTimeout(() => setSavedNotice(null), 3500)
  }

  const summary = useMemo(() => {
    const total = experiments.length
    const saved = experiments.filter((e) => e.status !== 'Archived').length
    const strategiesUnderResearch = new Set(
      experiments.map((e) => e.strategyType),
    ).size
    const latest = experiments[0]
    return {
      total,
      saved,
      strategiesUnderResearch,
      latestStatus: latest ? `${latest.status} (Demo)` : 'None',
      latestName: latest ? `${latest.name} • ${latest.version}` : 'No runs',
    }
  }, [experiments])

  const handleSaveExperiment = (payload: ResearchFormPayload) => {
    const sim = buildSimulatedExperimentMetrics(
      payload.instrument,
      payload.timeframe,
      payload.indicators,
    )
    const today = getTodayDateString()

    if (editingExperiment) {
      const nextVersion = bumpMinorVersion(editingExperiment.version)
      setExperiments((prev) =>
        prev.map((exp) => {
          if (exp.id !== editingExperiment.id) return exp
          return {
            ...exp,
            name: payload.name,
            instrument: payload.instrument,
            direction: payload.direction,
            timeframe: payload.timeframe,
            strategyType: payload.strategyType,
            entryConditions: payload.entryConditions,
            exitConditions: payload.exitConditions,
            indicators: payload.indicators,
            parameters: payload.parameters,
            status: 'Testing',
            version: nextVersion,
            ...sim,
            versionHistory: [
              {
                version: nextVersion,
                updatedAt: today,
                summary: `Updated ${payload.strategyType} (${payload.instrument} ${payload.timeframe})`,
                netPnl: sim.netPnl,
              },
              ...exp.versionHistory,
            ],
          }
        }),
      )
      setEditingExperiment(null)
      showNotice(`Updated "${payload.name}" to ${nextVersion} in local DEMO state.`)
      return
    }

    const newExp: ResearchExperiment = {
      id: `exp-${Date.now()}`,
      name: payload.name,
      strategyType: payload.strategyType,
      instrument: payload.instrument,
      direction: payload.direction,
      timeframe: payload.timeframe,
      entryConditions: payload.entryConditions,
      exitConditions: payload.exitConditions,
      indicators: payload.indicators,
      parameters: payload.parameters,
      createdDate: today,
      status: 'Testing',
      version: 'v1.0',
      ...sim,
      notes: [],
      versionHistory: [
        {
          version: 'v1.0',
          updatedAt: today,
          summary: `Initial simulated research configuration (${payload.instrument} ${payload.timeframe})`,
          netPnl: sim.netPnl,
        },
      ],
    }

    setExperiments((prev) => [newExp, ...prev])
    setCompareIds((prev) => [newExp.id, ...prev.slice(0, 3)])
    showNotice(`Saved "${payload.name}" to Saved Research Experiments (DEMO DATA).`)
  }

  const handleDeleteExperiment = (id: string) => {
    setExperiments((prev) => prev.filter((exp) => exp.id !== id))
    setCompareIds((prev) => prev.filter((item) => item !== id))
    if (editingExperiment?.id === id) {
      setEditingExperiment(null)
    }
  }

  const handleEditExperiment = (experiment: ResearchExperiment) => {
    setEditingExperiment(experiment)
    setActiveTab('research')
    scrollMainToTop()
  }

  const handleToggleCompare = (id: string) => {
    setCompareIds((prev) =>
      prev.includes(id) ? prev.filter((item) => item !== id) : [...prev, id],
    )
  }

  const handleAddNote = (experimentId: string, content: string) => {
    const timestamp = new Date().toISOString().replace('T', ' ').slice(0, 16)
    setExperiments((prev) =>
      prev.map((exp) => {
        if (exp.id !== experimentId) return exp
        return {
          ...exp,
          notes: [
            {
              id: `note-${Date.now()}`,
              createdAt: timestamp,
              author: 'Research Sandbox',
              content,
            },
            ...exp.notes,
          ],
        }
      }),
    )
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Research Lab"
        description="Design strategy hypotheses, analyze technical indicators, inspect simulated data inventory, and compare experiments."
        badge="DEMO DATA"
        actions={
          <StatusIndicator
            label="Research Engine"
            value="Local Sandbox"
            tone="accent"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2 text-xs text-slate-400">
        <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          Simulated DEMO DATA only. No external APIs, exchange connections, real historical downloads, or live execution are active.
        </span>
      </div>

      {/* Research Lab Dashboard Summary Cards */}
      <section
        aria-label="Research Lab summary metrics"
        className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4"
      >
        <MetricCard
          label="Total Experiments"
          value={String(summary.total)}
          delta="DEMO DATA"
          deltaTone="neutral"
          sublabel="DEMO DATA • Local research runs"
          icon={<FlaskConical className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Saved Experiments"
          value={String(summary.saved)}
          delta="Active catalog"
          deltaTone="profit"
          sublabel="DEMO DATA • Non-archived blueprints"
          icon={<BookmarkCheck className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Strategies Under Research"
          value={String(summary.strategiesUnderResearch)}
          delta="BTC / ETH / PAXG"
          deltaTone="neutral"
          sublabel="DEMO DATA • Distinct strategy archetypes"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Latest Experiment Status"
          value={summary.latestStatus}
          delta="Simulated"
          deltaTone="neutral"
          sublabel={`DEMO DATA • ${summary.latestName}`}
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Workspace Navigation Tabs */}
      <div
        role="tablist"
        aria-label="Research Lab sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'research'}
          onClick={() => setActiveTab('research')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'research'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <FlaskConical className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Strategy Research & Saved ({experiments.length})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'indicators'}
          onClick={() => setActiveTab('indicators')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'indicators'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <LineChart className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Indicator Analysis</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'compare'}
          onClick={() => setActiveTab('compare')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'compare'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <GitCompare className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Experiment Comparison ({compareIds.length})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'data'}
          onClick={() => setActiveTab('data')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'data'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Database className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Historical Data Inventory</span>
        </button>
      </div>

      {/* Active Workspace Tab Content */}
      {activeTab === 'research' && (
        <div className="space-y-6">
          <StrategyResearchForm
            key={editingExperiment?.id ?? 'new-draft'}
            editingExperiment={editingExperiment}
            savedNotice={savedNotice}
            onCancelEdit={() => setEditingExperiment(null)}
            onSaveExperiment={handleSaveExperiment}
          />

          <SavedExperimentsPanel
            experiments={experiments}
            compareIds={compareIds}
            onToggleCompare={handleToggleCompare}
            onEditExperiment={handleEditExperiment}
            onDeleteExperiment={handleDeleteExperiment}
            onAddNote={handleAddNote}
          />
        </div>
      )}

      {activeTab === 'indicators' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Indicator Analysis..." />}>
          <IndicatorAnalysisPanel />
        </Suspense>
      )}

      {activeTab === 'compare' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Experiment Comparison..." />}>
          <ExperimentComparisonPanel
            experiments={experiments}
            selectedIds={compareIds}
            onToggleCompare={handleToggleCompare}
          />
        </Suspense>
      )}

      {activeTab === 'data' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Historical Data Inventory..." />}>
          <HistoricalDataPanel />
        </Suspense>
      )}
    </div>
  )
}
