import {
  Activity,
  AlertTriangle,
  ClipboardList,
  Info,
  Layers,
  ReceiptText,
  Server,
  ShieldAlert,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { AuditExplorerAndDrawer } from '../components/audit/AuditExplorerAndDrawer'
import { INITIAL_AUDIT_EVENTS } from '../services/mockAuditMonitoringData'

const SystemHealthAndMonitoring = lazy(() =>
  import('../components/audit/SystemHealthAndMonitoring').then((m) => ({
    default: m.SystemHealthAndMonitoring,
  })),
)

type AuditTab = 'explorer' | 'health'

export function AuditMonitoringPage() {
  const [activeTab, setActiveTab] = useState<AuditTab>('explorer')

  const kpis = useMemo(() => {
    const total = INITIAL_AUDIT_EVENTS.length
    const critical = INITIAL_AUDIT_EVENTS.filter(
      (e) => e.severity === 'Critical',
    ).length
    const riskEvents = INITIAL_AUDIT_EVENTS.filter(
      (e) =>
        e.category === 'Risk Events' ||
        e.category === 'Risk Configuration' ||
        e.category === 'Emergency Actions',
    ).length
    const strategyChanges = INITIAL_AUDIT_EVENTS.filter(
      (e) =>
        e.category === 'Strategy Creation and Modification' ||
        e.category === 'Strategy Version Changes',
    ).length
    const executionEvents = INITIAL_AUDIT_EVENTS.filter(
      (e) =>
        e.category === 'Orders and Executions' ||
        e.category === 'Manual Exits',
    ).length
    const systemWarnings = INITIAL_AUDIT_EVENTS.filter(
      (e) => e.severity === 'Warning',
    ).length

    return {
      total,
      critical,
      riskEvents,
      strategyChanges,
      executionEvents,
      systemWarnings,
    }
  }, [])

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Audit & Monitoring"
        description="Immutable audit trail explorer, honest Phase 1 infrastructure connectivity status, and simulated telemetry."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Backend Stack"
            value="Not Connected"
            tone="danger"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          Audit logs and telemetry metrics are local frontend simulations. Backend API, Database, Redis, RabbitMQ, Quant Engine, and Exchange are currently Not Connected.
        </span>
      </div>

      {/* 1. Audit Dashboard (6 KPI Cards) */}
      <section
        aria-label="Audit and monitoring summary"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-3 xl:grid-cols-6"
      >
        <MetricCard
          label="Total Audit Events"
          value={String(kpis.total)}
          delta="Immutable"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA"
          icon={<ClipboardList className="h-4 w-4" />}
        />
        <MetricCard
          label="Critical Events"
          value={String(kpis.critical)}
          delta="Critical"
          deltaTone={kpis.critical > 0 ? 'loss' : 'neutral'}
          sublabel="SIMULATED DEMO DATA"
          icon={<AlertTriangle className="h-4 w-4" />}
        />
        <MetricCard
          label="Risk Events"
          value={String(kpis.riskEvents)}
          delta="Risk & Emerg."
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA"
          icon={<ShieldAlert className="h-4 w-4" />}
        />
        <MetricCard
          label="Strategy Changes"
          value={String(kpis.strategyChanges)}
          delta="Versions"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA"
          icon={<Layers className="h-4 w-4" />}
        />
        <MetricCard
          label="Execution Events"
          value={String(kpis.executionEvents)}
          delta="Orders / Exits"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA"
          icon={<ReceiptText className="h-4 w-4" />}
        />
        <MetricCard
          label="System Warnings"
          value={String(kpis.systemWarnings)}
          delta="Warnings"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA"
          icon={<Activity className="h-4 w-4" />}
        />
      </section>

      {/* Tabs */}
      <div
        role="tablist"
        aria-label="Audit and monitoring views"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'explorer'}
          onClick={() => setActiveTab('explorer')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'explorer'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <ClipboardList className="h-3.5 w-3.5" />
          <span>Audit Event Explorer ({INITIAL_AUDIT_EVENTS.length})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'health'}
          onClick={() => setActiveTab('health')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'health'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Server className="h-3.5 w-3.5" />
          <span>System Health, Telemetry & Incidents</span>
        </button>
      </div>

      {activeTab === 'explorer' && (
        <AuditExplorerAndDrawer events={INITIAL_AUDIT_EVENTS} />
      )}

      {activeTab === 'health' && (
        <Suspense fallback={<LoadingFallback compact label="Loading System Health & Telemetry..." />}>
          <SystemHealthAndMonitoring />
        </Suspense>
      )}
    </div>
  )
}
