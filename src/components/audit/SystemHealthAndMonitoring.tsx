import { AlertTriangle, Info, Server } from 'lucide-react'
import {
  INITIAL_SYSTEM_INCIDENTS,
  SYSTEM_HEALTH_SERVICES,
} from '../../services/mockAuditMonitoringData'
import { ChartCard } from '../ChartCard'
import { StatusIndicator } from '../StatusIndicator'

export function SystemHealthAndMonitoring() {
  return (
    <div className="space-y-6">
      {/* System Health Dashboard (8 Services) */}
      <ChartCard
        title="System Health Dashboard"
        subtitle="Honest Phase 1 connectivity status — unavailable backend services are explicitly reported as Not Connected"
        badge="PHASE 1 STATUS"
      >
        <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-4 text-xs">
          {SYSTEM_HEALTH_SERVICES.map((srv) => (
            <article
              key={srv.id}
              className="flex flex-col justify-between rounded-xl border border-[#252c38] bg-[#181d26] p-3.5"
            >
              <div className="flex items-start justify-between gap-2">
                <div className="flex items-center gap-2">
                  <Server className="h-4 w-4 text-slate-400" aria-hidden="true" />
                  <h3 className="font-semibold text-slate-100">{srv.name}</h3>
                </div>
              </div>
              <p className="mt-2 text-[11px] text-slate-400">{srv.detail}</p>
              <div className="mt-3">
                <StatusIndicator
                  label="Status"
                  value={srv.status}
                  tone={srv.tone}
                  compact
                />
              </div>
            </article>
          ))}
        </div>
      </ChartCard>

      {/* Monitoring Metrics (Clearly DEMO Telemetry) */}
      <ChartCard
        title="Monitoring Telemetry (DEMO Telemetry)"
        subtitle="Simulated UI diagnostics — NOT real infrastructure monitoring"
        badge="DEMO TELEMETRY"
      >
        <div className="mb-3 flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2 text-[11px] text-slate-400">
          <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" />
          <span>
            Metrics below represent simulated DEMO telemetry for UI layout validation, not live server or exchange probes.
          </span>
        </div>

        <dl className="grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Market Data Freshness</dt>
            <dd className="mt-1 font-mono font-semibold text-amber-300">
              Stale / Static Demo
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Order Processing Latency</dt>
            <dd className="mt-1 font-mono font-semibold text-slate-100">
              42 ms (Simulated)
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Signal Processing Latency</dt>
            <dd className="mt-1 font-mono font-semibold text-slate-100">
              18 ms (Simulated)
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Queue Depth</dt>
            <dd className="mt-1 font-mono font-semibold text-slate-100">
              0 live / 3 demo queued
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Application Errors</dt>
            <dd className="mt-1 font-mono font-semibold text-[#4ade80]">
              0 runtime errors (Browser)
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3">
            <dt className="text-[11px] text-slate-500">Risk Engine Status</dt>
            <dd className="mt-1 font-mono font-semibold text-amber-300">
              Demo Guard Standby
            </dd>
          </div>
          <div className="rounded-lg border border-[#252c38] bg-[#181d26] p-3 sm:col-span-2">
            <dt className="text-[11px] text-slate-500">Service Uptime</dt>
            <dd className="mt-1 font-mono font-semibold text-slate-100">
              Frontend Browser Session Active • Backend Services Disconnected
            </dd>
          </div>
        </dl>
      </ChartCard>

      {/* System Events & Incident History */}
      <ChartCard
        title="System Events & Incident History"
        subtitle="Simulated record of disconnections, stale feeds, failed operations, risk locks, UNKNOWN orders, and recoveries"
        badge="SIMULATED DEMO DATA"
      >
        <ul className="space-y-2 text-xs">
          {INITIAL_SYSTEM_INCIDENTS.map((inc) => (
            <li
              key={inc.id}
              className="flex flex-col gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5 sm:flex-row sm:items-center sm:justify-between"
            >
              <div className="space-y-1">
                <div className="flex flex-wrap items-center gap-2">
                  <AlertTriangle
                    className={`h-3.5 w-3.5 ${
                      inc.severity === 'Critical'
                        ? 'text-[#ef4444]'
                        : inc.severity === 'Warning'
                          ? 'text-amber-400'
                          : 'text-sky-400'
                    }`}
                  />
                  <span className="font-mono font-semibold text-slate-200">
                    {inc.id}
                  </span>
                  <span
                    className={`rounded border px-1.5 py-0.5 text-[10px] font-semibold uppercase ${
                      inc.severity === 'Critical'
                        ? 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]'
                        : inc.severity === 'Warning'
                          ? 'border-amber-500/35 bg-amber-500/12 text-amber-300'
                          : 'border-sky-500/35 bg-sky-500/12 text-sky-300'
                    }`}
                  >
                    {inc.type}
                  </span>
                  <span className="text-slate-400">{inc.service}</span>
                </div>
                <p className="text-slate-300">{inc.summary}</p>
              </div>
              <span className="tabular-nums shrink-0 font-mono text-[11px] text-slate-500">
                {inc.timestamp}
              </span>
            </li>
          ))}
        </ul>
      </ChartCard>
    </div>
  )
}
