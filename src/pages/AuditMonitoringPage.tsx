import { ClipboardList, RefreshCw, Server, ShieldAlert } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { AuditExplorerAndDrawer } from '../components/audit/AuditExplorerAndDrawer'
import { SystemHealthAndMonitoring } from '../components/audit/SystemHealthAndMonitoring'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { useDemoAuth } from '../context/demoAuth'
import { auditMonitoringApi } from '../services/auditMonitoringApi'
import type {
  AuditLogResponse,
  SecurityEventResponse,
  ServiceHealthEventResponse,
  SystemEventResponse,
} from '../types/backendDomain'

type AuditTab = 'explorer' | 'health'

export function AuditMonitoringPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadAudit = hasBackendSession && hasPermission('AUDIT_READ')
  const canReadMonitoring = hasBackendSession && hasPermission('SYSTEM_MONITOR_READ')

  const [activeTab, setActiveTab] = useState<AuditTab>('explorer')
  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [monitoringError, setMonitoringError] = useState<string | null>(null)

  const [auditLogs, setAuditLogs] = useState<AuditLogResponse[]>([])
  const [securityEvents, setSecurityEvents] = useState<SecurityEventResponse[]>([])
  const [healthComponents, setHealthComponents] = useState<ServiceHealthEventResponse[]>([])
  const [systemEvents, setSystemEvents] = useState<SystemEventResponse[]>([])

  const requestSeqRef = useRef(0)

  const loadAuditAndMonitoring = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account carrying AUDIT_READ or SYSTEM_MONITOR_READ to inspect audit logs and infrastructure health.',
      )
      return
    }
    if (!canReadAudit && !canReadMonitoring) {
      setViewState('unauthorized')
      setErrorMessage('Missing AUDIT_READ or SYSTEM_MONITOR_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setMonitoringError(null)

    try {
      const [logsRes, secRes] = canReadAudit
        ? await Promise.all([
            auditMonitoringApi.queryAuditLogs({ page: 0, size: 50 }),
            auditMonitoringApi.querySecurityEvents({ page: 0, size: 20 }),
          ])
        : [
            { items: [], page: 0, size: 50, hasNext: false, totalElements: 0, totalPages: 0 },
            { items: [], page: 0, size: 20, hasNext: false, totalElements: 0, totalPages: 0 },
          ]

      if (seq !== requestSeqRef.current) return
      setAuditLogs(logsRes.items)
      setSecurityEvents(secRes.items)

      if (canReadMonitoring) {
        try {
          const [healthRes, sysEventsRes] = await Promise.all([
            auditMonitoringApi.getLatestServiceHealth({ page: 0, size: 20 }),
            auditMonitoringApi.querySystemEvents({ page: 0, size: 20 }),
          ])
          if (seq !== requestSeqRef.current) return
          setHealthComponents(healthRes.items)
          setSystemEvents(sysEventsRes.items)
        } catch (err) {
          if (seq !== requestSeqRef.current) return
          setMonitoringError(classifyApiError(err).message)
        }
      }

      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canReadAudit, canReadMonitoring])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadAuditAndMonitoring()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadAuditAndMonitoring])

  const downOrDegraded = healthComponents.filter(
    (c) => c.healthStatus === 'DOWN' || c.healthStatus === 'DEGRADED',
  ).length

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Audit & Monitoring"
        description="Read-only immutable audit logs, security events, and recorded backend component health snapshots."
        badge="IMMUTABLE AUDIT"
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <StatusIndicator
              label="Backend API"
              value={hasBackendSession ? 'Authenticated' : 'Not Signed In'}
              tone={hasBackendSession ? 'success' : 'neutral'}
            />
            <button
              type="button"
              disabled={!canReadAudit && !canReadMonitoring}
              onClick={() => void loadAuditAndMonitoring()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Refresh
            </button>
          </div>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title="Audit & Monitoring Status"
          message={errorMessage}
          onRetry={
            viewState !== 'unauthenticated' ? () => void loadAuditAndMonitoring() : undefined
          }
        />
      )}

      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Audit Log Records"
          value={String(auditLogs.length)}
          delta={canReadAudit ? 'Loaded' : 'AUDIT_READ required'}
          deltaTone="neutral"
          icon={<ClipboardList className="h-4 w-4" />}
        />
        <MetricCard
          label="Security Events"
          value={String(securityEvents.length)}
          delta="Identity & RBAC"
          deltaTone="neutral"
          icon={<ShieldAlert className="h-4 w-4" />}
        />
        <MetricCard
          label="Health Snapshots"
          value={String(healthComponents.length)}
          delta={
            downOrDegraded > 0
              ? `${downOrDegraded} degraded/down`
              : healthComponents.length > 0
                ? 'All reported UP'
                : 'None reported'
          }
          deltaTone={downOrDegraded > 0 ? 'loss' : 'neutral'}
          icon={<Server className="h-4 w-4" />}
        />
        <MetricCard
          label="System Events"
          value={String(systemEvents.length)}
          delta={canReadMonitoring ? 'Monitoring active' : 'SYSTEM_MONITOR_READ required'}
          deltaTone="neutral"
        />
      </section>

      <div role="tablist" className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3">
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'explorer'}
          onClick={() => setActiveTab('explorer')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium ${
            activeTab === 'explorer'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <ClipboardList className="h-3.5 w-3.5" />
          <span>Audit Log Explorer</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'health'}
          onClick={() => setActiveTab('health')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium ${
            activeTab === 'health'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Server className="h-3.5 w-3.5" />
          <span>System Health &amp; Telemetry</span>
        </button>
      </div>

      {activeTab === 'explorer' &&
        (canReadAudit ? (
          <AuditExplorerAndDrawer logs={auditLogs} />
        ) : (
          <DataStateBanner
            state="unauthorized"
            title="AUDIT_READ Permission Required"
            message="Audit logs require AUDIT_READ authority."
          />
        ))}

      {activeTab === 'health' && (
        <SystemHealthAndMonitoring
          canReadMonitoring={canReadMonitoring}
          components={healthComponents}
          systemEvents={systemEvents}
          monitoringError={monitoringError}
        />
      )}
    </div>
  )
}
