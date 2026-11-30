import {
  Activity,
  AlertCircle,
  CheckCircle2,
  ClipboardList,
  Clock,
  Info,
  ShieldCheck,
  TrendingUp,
  XCircle,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { LifecycleSafetyPanel } from '../components/validation/LifecycleSafetyPanel'
import { ValidationChecksMatrix } from '../components/validation/ValidationChecksMatrix'
import { ValidationConfigPanel } from '../components/validation/ValidationConfigPanel'
import { ValidationReportPanel } from '../components/validation/ValidationReportPanel'
import {
  buildSimulatedValidationReport,
  INITIAL_VALIDATION_CONFIG,
  INITIAL_VALIDATION_REPORTS,
} from '../services/mockValidationData'
import type {
  ReviewStatus,
  ValidationConfig,
  ValidationReport,
} from '../types/validation'
import { scrollMainToTop } from '../utils/scroll'

const RobustnessAnalysisSection = lazy(() =>
  import('../components/validation/RobustnessAnalysisSection').then((m) => ({
    default: m.RobustnessAnalysisSection,
  })),
)
const ValidationHistoryPanel = lazy(() =>
  import('../components/validation/ValidationHistoryPanel').then((m) => ({
    default: m.ValidationHistoryPanel,
  })),
)

type ValidationTab = 'checks' | 'robustness' | 'history'

export function StrategyValidationPage() {
  const [config, setConfig] = useState<ValidationConfig>(INITIAL_VALIDATION_CONFIG)
  const [reports, setReports] = useState<ValidationReport[]>(
    INITIAL_VALIDATION_REPORTS,
  )
  const [activeReportId, setActiveReportId] = useState<string>(
    INITIAL_VALIDATION_REPORTS[0].id,
  )
  const [activeTab, setActiveTab] = useState<ValidationTab>('checks')

  const activeReport = useMemo(
    () => reports.find((r) => r.id === activeReportId) ?? reports[0],
    [reports, activeReportId],
  )

  const summary = useMemo(() => {
    const total = reports.length
    const passed = reports.filter((r) => r.overallResult === 'PASS').length
    const failed = reports.filter((r) => r.overallResult === 'FAIL').length
    const incomplete = reports.filter(
      (r) => r.overallResult === 'INCOMPLETE',
    ).length
    const awaitingReview = reports.filter(
      (r) => r.reviewStatus === 'Awaiting Review',
    ).length

    return { total, passed, failed, incomplete, awaitingReview }
  }, [reports])

  const handleRunValidation = () => {
    const newReport = buildSimulatedValidationReport(config)
    setReports((prev) => [newReport, ...prev])
    setActiveReportId(newReport.id)
    setActiveTab('checks')
  }

  const handleRecordReview = (nextStatus: ReviewStatus, note: string) => {
    if (
      nextStatus === 'Reviewed (Paper Eligible Demo)' &&
      activeReport.overallResult !== 'PASS'
    ) {
      return
    }
    const timestamp = new Date().toISOString().replace('T', ' ').slice(0, 16)
    setReports((prev) =>
      prev.map((rep) => {
        if (rep.id !== activeReport.id) return rep
        return {
          ...rep,
          reviewStatus: nextStatus,
          approvalHistory: [
            {
              id: `ah-${Date.now()}`,
              timestamp,
              actor: 'Manual Reviewer (Demo)',
              action: nextStatus,
              note,
            },
            ...rep.approvalHistory,
          ],
        }
      }),
    )
  }

  const handleViewHistoryReport = (report: ValidationReport) => {
    setActiveReportId(report.id)
    setConfig(report.config)
    setActiveTab('checks')
    scrollMainToTop()
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Strategy Validation"
        description="Evaluate out-of-sample robustness, proposed demo thresholds, and manual paper-trading review gates."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Validation Gate"
            value="Manual Review Required"
            tone="warning"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          All validation checks, thresholds, and robustness graphs are deterministic frontend simulations. Passing validation never auto-activates paper or live trading.
        </span>
      </div>

      {/* 1. Validation Dashboard Summary Cards */}
      <section
        aria-label="Validation dashboard metrics"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-5"
      >
        <MetricCard
          label="Total Evaluated"
          value={String(summary.total)}
          delta="DEMO DATA"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Snapshots"
          icon={<ShieldCheck className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Passed Validations"
          value={String(summary.passed)}
          delta="PASS"
          deltaTone="profit"
          sublabel="SIMULATED DEMO DATA • Paper review eligible"
          icon={<CheckCircle2 className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Failed Validations"
          value={String(summary.failed)}
          delta="FAIL"
          deltaTone="loss"
          sublabel="SIMULATED DEMO DATA • Threshold breach"
          icon={<XCircle className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Incomplete Validations"
          value={String(summary.incomplete)}
          delta="INCOMPLETE"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Missing sample/audit"
          icon={<AlertCircle className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Awaiting Review"
          value={String(summary.awaitingReview)}
          delta="Manual Gate"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Sign-off queue"
          icon={<Clock className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* 2. Validation Configuration */}
      <ValidationConfigPanel
        config={config}
        onChangeConfig={setConfig}
        onRunValidation={handleRunValidation}
      />

      {/* 6. Lifecycle Safety & Manual Review Gate */}
      <LifecycleSafetyPanel
        strategyLabel={`${activeReport.config.strategyName} (${activeReport.config.immutableVersion})`}
        overallResult={activeReport.overallResult}
        reviewStatus={activeReport.reviewStatus}
        onRecordReview={handleRecordReview}
      />

      {/* Section Tabs */}
      <div
        role="tablist"
        aria-label="Strategy validation sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'checks'}
          onClick={() => setActiveTab('checks')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'checks'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <ClipboardList className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Validation Checks & Report ({activeReport.overallResult})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'robustness'}
          onClick={() => setActiveTab('robustness')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'robustness'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <TrendingUp className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Robustness Analysis (Net P&L)</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'history'}
          onClick={() => setActiveTab('history')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'history'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Activity className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Validation History & Compare ({reports.length})</span>
        </button>
      </div>

      {activeTab === 'checks' && (
        <div className="space-y-6">
          <ValidationChecksMatrix checks={activeReport.checks} />
          <ValidationReportPanel report={activeReport} />
        </div>
      )}

      {activeTab === 'robustness' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Robustness Analysis..." />}>
          <RobustnessAnalysisSection report={activeReport} />
        </Suspense>
      )}

      {activeTab === 'history' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Validation History..." />}>
          <ValidationHistoryPanel
            reports={reports}
            activeReportId={activeReport.id}
            onViewReport={handleViewHistoryReport}
          />
        </Suspense>
      )}
    </div>
  )
}
