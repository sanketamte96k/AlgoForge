import { Server } from 'lucide-react'
import type { ServiceHealthEventResponse, SystemEventResponse } from '../../types/backendDomain'
import { formatNotificationTimestampIst } from '../../utils/formatters'
import { ChartCard } from '../ChartCard'
import { DataStateBanner } from '../DataStateBanner'
import { StatusIndicator } from '../StatusIndicator'

interface SystemHealthAndMonitoringProps {
  canReadMonitoring: boolean
  components: ServiceHealthEventResponse[]
  systemEvents: SystemEventResponse[]
  monitoringError: string | null
}

function mapTone(
  status: ServiceHealthEventResponse['healthStatus'],
): 'success' | 'warning' | 'danger' | 'neutral' {
  switch (status) {
    case 'UP':
      return 'success'
    case 'DEGRADED':
      return 'warning'
    case 'DOWN':
      return 'danger'
    default:
      return 'neutral'
  }
}

export function SystemHealthAndMonitoring({
  canReadMonitoring,
  components,
  systemEvents,
  monitoringError,
}: SystemHealthAndMonitoringProps) {
  if (!canReadMonitoring) {
    return (
      <DataStateBanner
        state="unauthorized"
        title="SYSTEM_MONITOR_READ Permission Required"
        message="System health snapshots and service events are protected behind SYSTEM_MONITOR_READ."
      />
    )
  }

  if (monitoringError) {
    return (
      <DataStateBanner
        state="error"
        title="System Monitoring Unavailable"
        message={monitoringError}
      />
    )
  }

  return (
    <div className="space-y-6">
      <ChartCard
        title="Recorded Component Health Snapshots"
        subtitle="Read-only latest status from /api/v1/monitoring/service-health/latest"
        badge={`${components.length} COMPONENTS`}
      >
        {components.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
            No backend component health snapshots have been recorded yet.
          </p>
        ) : (
          <div className="grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
            {components.map((comp) => (
              <article
                key={comp.id}
                className="flex flex-col justify-between rounded-xl border border-[#252c38] bg-[#0b0d10] p-3.5"
              >
                <div className="flex items-center gap-2">
                  <Server className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  <h3 className="font-semibold text-slate-100">{comp.componentName}</h3>
                </div>
                <p className="mt-2 text-[11px] text-slate-400">
                  {comp.errorMessage ||
                    (comp.latencyMs !== null
                      ? `Latency: ${comp.latencyMs} ms`
                      : 'No latency recorded')}
                </p>
                <p className="mt-1 font-mono text-[10px] text-slate-500">
                  {formatNotificationTimestampIst(comp.checkedAtUtc)}
                </p>
                <div className="mt-3">
                  <StatusIndicator
                    label="Status"
                    value={comp.healthStatus}
                    tone={mapTone(comp.healthStatus)}
                    compact
                  />
                </div>
              </article>
            ))}
          </div>
        )}
      </ChartCard>

      <ChartCard
        title="Recorded System Events"
        subtitle="Read-only events from /api/v1/monitoring/system-events"
        badge={`${systemEvents.length} EVENTS`}
      >
        {systemEvents.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
            No system monitoring events recorded yet.
          </p>
        ) : (
          <ul className="space-y-2 text-xs">
            {systemEvents.map((ev) => (
              <li
                key={ev.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3.5 py-2.5"
              >
                <div>
                  <span className="font-mono font-semibold text-slate-100">
                    {ev.serviceName} • {ev.eventCode}
                  </span>
                  {ev.payloadJson && (
                    <p className="mt-0.5 font-mono text-[11px] text-slate-400">
                      {ev.payloadJson}
                    </p>
                  )}
                </div>
                <div className="flex items-center gap-3 font-mono text-[11px]">
                  <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-slate-300">
                    {ev.severity}
                  </span>
                  <span className="text-slate-500">
                    {formatNotificationTimestampIst(ev.occurredAtUtc)}
                  </span>
                </div>
              </li>
            ))}
          </ul>
        )}
      </ChartCard>
    </div>
  )
}
