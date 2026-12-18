import {
  Activity,
  AlertTriangle,
  Bell,
  FileCheck2,
  HeartPulse,
  ShieldAlert,
  SlidersHorizontal,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import type {
  OperationalAlertSeverity,
  PaperOperationsOverviewResponse,
  PaperReportType,
} from '../types/backendDomain'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  formatNotificationTimestampIst,
  isDecimalNegative,
} from '../utils/formatters'
import { ChartCard } from './ChartCard'
import { NetPnlChart, type NetPnlPoint } from './NetPnlChart'
import { StatusIndicator } from './StatusIndicator'

interface PaperOperationsPanelsProps {
  mode: 'operations' | 'evidence_alerts'
  overview: PaperOperationsOverviewResponse | null
  currency: string
  canExecutePaper: boolean
  canEmergencyClose: boolean
  canGenerateReport: boolean
  isBusyAction: boolean
  onTriggerEmergencyClose: (reason: string) => Promise<void>
  onGenerateReport: (reportType: PaperReportType) => Promise<void>
  onRunReconciliation: () => Promise<void>
  onRecoverSessions: () => Promise<void>
}

export function PaperOperationsPanels({
  mode,
  overview,
  currency,
  canExecutePaper,
  canEmergencyClose,
  canGenerateReport,
  isBusyAction,
  onTriggerEmergencyClose,
  onGenerateReport,
  onRunReconciliation,
  onRecoverSessions,
}: PaperOperationsPanelsProps) {
  const [severityFilter, setSeverityFilter] = useState<'ALL' | OperationalAlertSeverity>('ALL')
  const [emergencyReason, setEmergencyReason] = useState('Controlled forward paper emergency close')
  const [confirmEmergency, setConfirmEmergency] = useState(false)

  const netPnlChartPoints: NetPnlPoint[] = useMemo(() => {
    if (!overview || overview.dailyPnlHistory.length === 0) return []
    return [...overview.dailyPnlHistory]
      .sort((a, b) => a.pnlDateIst.localeCompare(b.pnlDateIst))
      .map((row) => ({
        date: row.pnlDateIst,
        netPnl: Number(row.netPnl) || 0,
      }))
  }, [overview])

  const filteredAlerts = useMemo(() => {
    if (!overview) return []
    if (severityFilter === 'ALL') return overview.recentAlerts
    return overview.recentAlerts.filter((a) => a.severity === severityFilter)
  }, [overview, severityFilter])

  if (!overview) {
    return (
      <ChartCard
        title="Forward Paper Operations"
        subtitle="Real-time feed health, execution quality, risk monitoring, daily P&L, and immutable evidence"
        badge="AWAITING OVERVIEW"
      >
        <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
          Initialize a PAPER portfolio to load forward paper operations telemetry. Live Delta Exchange execution remains disabled.
        </p>
      </ChartCard>
    )
  }

  if (mode === 'operations') {
    const md = overview.marketDataHealth
    const eq = overview.executionQuality
    const risk = overview.riskSummary
    const recon = overview.latestReconciliation

    return (
      <div className="space-y-4">
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#252c38] bg-[#13171e] px-4 py-3 text-xs">
          <div className="flex flex-wrap items-center gap-2">
            <StatusIndicator
              label="Exchange Live Trading"
              value={overview.liveExecutionDisabled ? 'DISABLED (Paper Only)' : 'CHECK CONFIG'}
              tone={overview.liveExecutionDisabled ? 'accent' : 'danger'}
            />
            <StatusIndicator
              label="Market Data Gate"
              value={md.overallHealthyForEntries ? 'HEALTHY FOR ENTRIES' : 'FAIL-CLOSED BLOCKED'}
              tone={md.overallHealthyForEntries ? 'success' : 'danger'}
            />
            <StatusIndicator
              label="Reconciliation Gate"
              value={recon ? recon.status : 'NOT RUN'}
              tone={recon?.entryBlocked ? 'danger' : recon ? 'success' : 'neutral'}
            />
          </div>
          {canExecutePaper && (
            <button
              type="button"
              disabled={isBusyAction}
              onClick={() => void onRecoverSessions()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-1.5 font-medium text-slate-200 hover:border-[#9fe870]/50 disabled:opacity-50"
            >
              <Activity className="h-3.5 w-3.5 text-[#9fe870]" />
              Recover Active Sessions
            </button>
          )}
        </div>

        {/* Section 3: Market Data Health (BTC, ETH, PAXG) */}
        <ChartCard
          title="Market Data Health (BTC • ETH • PAXG)"
          subtitle={md.safetyBanner}
          badge={md.overallHealthyForEntries ? 'FEED HEALTHY' : 'ENTRY BLOCKED'}
        >
          <div className="grid gap-3 md:grid-cols-3">
            {md.instruments.map((inst) => (
              <div
                key={inst.instrumentSymbol}
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5 text-xs"
              >
                <div className="flex items-center justify-between">
                  <span className="font-mono font-semibold text-slate-100">{inst.instrumentSymbol}</span>
                  <span
                    className={`rounded px-2 py-0.5 font-mono text-[11px] font-semibold ${
                      inst.healthStatus === 'HEALTHY'
                        ? 'bg-[#4ade80]/15 text-[#4ade80]'
                        : inst.healthStatus === 'UNKNOWN'
                          ? 'bg-slate-700/40 text-slate-300'
                          : 'bg-[#ef4444]/15 text-[#fca5a5]'
                    }`}
                  >
                    {inst.healthStatus}
                  </span>
                </div>
                <dl className="mt-2.5 grid grid-cols-2 gap-1.5 text-[11px] text-slate-400">
                  <div>
                    <dt>Latest Mark</dt>
                    <dd className="font-mono text-slate-200">
                      {inst.latestMark != null ? formatDecimalQuantity(inst.latestMark, 2) : '—'}
                    </dd>
                  </div>
                  <div>
                    <dt>Feed Delay</dt>
                    <dd className="font-mono text-slate-200">
                      {inst.lastObservationDelayMs != null ? `${inst.lastObservationDelayMs} ms` : '—'}
                    </dd>
                  </div>
                  <div>
                    <dt>Invalid / Out-of-Order</dt>
                    <dd className="font-mono text-slate-200">
                      {inst.invalidCount} / {inst.outOfOrderCount}
                    </dd>
                  </div>
                  <div>
                    <dt>Outages / Entry Gate</dt>
                    <dd className="font-mono text-slate-200">
                      {inst.outageCount} • {inst.entryPermitted ? 'OPEN' : 'BLOCKED'}
                    </dd>
                  </div>
                </dl>
                {inst.lastErrorDetail && (
                  <p className="mt-2 truncate text-[11px] text-amber-300" title={inst.lastErrorDetail}>
                    {inst.lastErrorDetail}
                  </p>
                )}
              </div>
            ))}
          </div>
        </ChartCard>

        {/* Section 5 & 4: Risk Gauges, Controlled PAPER Emergency Close & Strategy Performance */}
        <div className="grid gap-4 xl:grid-cols-2">
          <ChartCard
            title="Portfolio Risk & Threshold Controls"
            subtitle="Hybrid 2% daily loss entry stop and 3% hard emergency loss trigger (PAPER scope only)"
            badge={risk.activeEmergencyStopPresent ? 'EMERGENCY STOP ACTIVE' : 'MONITORED'}
          >
            <div className="space-y-3 text-xs">
              <div className="grid gap-2.5 sm:grid-cols-2">
                <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                  <span className="text-slate-500">Current / Peak Equity ({currency})</span>
                  <p className="mt-1 font-mono font-semibold text-slate-100">
                    {formatCurrencyAmount(risk.currentEquity, currency)} /{' '}
                    {formatCurrencyAmount(risk.peakEquityReference, currency)}
                  </p>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                  <span className="text-slate-500">Drawdown (Current / Max / Limit)</span>
                  <p className="mt-1 font-mono font-semibold text-slate-100">
                    {formatDecimalQuantity(risk.currentDrawdownPct, 2)}% /{' '}
                    {formatDecimalQuantity(risk.maxHistoricalDrawdownPct, 2)}% /{' '}
                    {formatDecimalQuantity(risk.maxPortfolioDrawdownPct, 2)}%
                  </p>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                  <span className="text-slate-500">IST Daily Loss vs 2% / 3% Limits</span>
                  <p
                    className={`mt-1 font-mono font-semibold ${
                      risk.emergencyLossThresholdReached || risk.dailyLossLimitReached
                        ? 'text-[#f87171]'
                        : 'text-[#9fe870]'
                    }`}
                  >
                    {formatDecimalQuantity(risk.dailyLossPct, 2)}% (Limit{' '}
                    {formatDecimalQuantity(risk.dailyLossLimitPct, 1)}% / Emg{' '}
                    {formatDecimalQuantity(risk.emergencyLossLimitPct, 1)}%)
                  </p>
                </div>
                <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                  <span className="text-slate-500">Margin Utilization / Limit</span>
                  <p className="mt-1 font-mono font-semibold text-slate-100">
                    {formatDecimalQuantity(risk.marginUtilizationPct, 2)}% /{' '}
                    {formatDecimalQuantity(risk.maxMarginUtilizationPct, 2)}%
                  </p>
                </div>
              </div>

              {canEmergencyClose && (
                <div className="rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/5 p-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-1.5 text-[#fca5a5]">
                      <ShieldAlert className="h-4 w-4" />
                      <span className="font-semibold">Controlled Simulated PAPER Emergency Close</span>
                    </div>
                    <button
                      type="button"
                      disabled={isBusyAction}
                      onClick={() => {
                        if (!confirmEmergency) {
                          setConfirmEmergency(true)
                          return
                        }
                        void onTriggerEmergencyClose(emergencyReason)
                        setConfirmEmergency(false)
                      }}
                      className="rounded border border-[#ef4444]/50 bg-[#ef4444]/20 px-3 py-1 font-semibold text-[#fca5a5] hover:bg-[#ef4444]/30 disabled:opacity-50"
                    >
                      {confirmEmergency ? 'Confirm Emergency Close (PAPER Only)' : 'Trigger Paper Emergency Close'}
                    </button>
                  </div>
                  {confirmEmergency && (
                    <input
                      type="text"
                      value={emergencyReason}
                      onChange={(e) => setEmergencyReason(e.target.value)}
                      placeholder="Reason for controlled paper emergency close"
                      className="mt-2 w-full rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-xs text-slate-200"
                    />
                  )}
                </div>
              )}
            </div>
          </ChartCard>

          <ChartCard
            title="Strategy Performance Breakdown"
            subtitle="Per-strategy-version simulated paper attribution (zero cross-strategy mixing)"
            badge={`${risk.strategyBreakdown.length} STRATEGIES`}
          >
            {risk.strategyBreakdown.length === 0 ? (
              <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
                No strategy sessions attached to this paper portfolio yet.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                    <tr>
                      <th className="py-2 pr-3">Strategy</th>
                      <th className="py-2 pr-3">Session</th>
                      <th className="py-2 pr-3">Open Pos</th>
                      <th className="py-2 pr-3">Gross Exp</th>
                      <th className="py-2 pr-3">Net P&amp;L ({currency})</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/60">
                    {risk.strategyBreakdown.map((sb) => (
                      <tr key={sb.strategyVersionUuid}>
                        <td className="py-2 pr-3 font-medium text-slate-100">
                          {sb.strategyName} <span className="font-mono text-slate-500">v{sb.versionSemver}</span>
                        </td>
                        <td className="py-2 pr-3 font-mono text-slate-300">{sb.sessionStatus}</td>
                        <td className="py-2 pr-3 font-mono text-slate-300">{sb.openPositionsCount}</td>
                        <td className="py-2 pr-3 font-mono text-slate-300">
                          {formatCurrencyAmount(sb.grossExposureSettlement, currency)}
                        </td>
                        <td
                          className={`py-2 pr-3 font-mono font-semibold ${
                            isDecimalNegative(sb.netPnlSettlement) ? 'text-[#f87171]' : 'text-[#4ade80]'
                          }`}
                        >
                          {formatCurrencyAmount(sb.netPnlSettlement, currency, true)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </ChartCard>
        </div>

        {/* Section 6 & 7: Simulated Execution Quality & Daily P&L Net Chart */}
        <div className="grid gap-4 xl:grid-cols-2">
          <ChartCard
            title="Simulated Execution Quality"
            subtitle={eq.simulationDisclaimer}
            badge={eq.simulationLabel}
          >
            <dl className="grid gap-2.5 text-xs sm:grid-cols-3">
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Signal -&gt; Order Latency</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {eq.avgSignalToOrderLatencyMs != null ? `${eq.avgSignalToOrderLatencyMs} ms` : '—'}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Order -&gt; Fill Avg / Max</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {eq.avgOrderToFillLatencyMs != null ? `${eq.avgOrderToFillLatencyMs} / ${eq.maxOrderToFillLatencyMs} ms` : '—'}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Simulated Slippage (Avg / Max)</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {formatDecimalQuantity(eq.avgSimulatedSlippageBps, 2)} /{' '}
                  {formatDecimalQuantity(eq.maxSimulatedSlippageBps, 2)} bps
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Partial Fill / Reject Rate</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {formatDecimalQuantity(eq.partialFillRatioPct, 1)}% /{' '}
                  {formatDecimalQuantity(eq.rejectionRatePct, 1)}%
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Cancel Rate / Open Orders</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {formatDecimalQuantity(eq.cancellationRatePct, 1)}% • {eq.openOrdersCount} open
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Unfilled Exposure</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {formatCurrencyAmount(eq.unfilledOpenNotionalExposure, currency)}
                </dd>
              </div>
            </dl>
          </ChartCard>

          <ChartCard
            title="Daily Net P&L (IST • INR)"
            subtitle="Persisted daily settlements aligned to 00:00:00 Asia/Kolkata (Net P&L-only chart policy)"
            badge={`${overview.dailyPnlHistory.length} DAYS`}
            action={
              canExecutePaper ? (
                <button
                  type="button"
                  disabled={isBusyAction}
                  onClick={() => void onRunReconciliation()}
                  className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 text-[11px] font-medium text-slate-200 hover:border-[#9fe870]/50 disabled:opacity-50"
                >
                  <SlidersHorizontal className="h-3 w-3 text-[#9fe870]" />
                  Reconcile Today
                </button>
              ) : undefined
            }
          >
            <NetPnlChart
              data={netPnlChartPoints}
              currency={currency}
              heightClassName="h-52"
              tooltipLabel="IST Daily Net P&L"
              emptyMessage="No persisted daily paper P&L history yet. Run operational reconciliation after paper activity."
            />
          </ChartCard>
        </div>
      </div>
    )
  }

  // mode === 'evidence_alerts': Sections 9 & 10
  return (
    <div className="space-y-4">
      <ChartCard
        title="Daily & Session-End Operational Reports"
        subtitle="Reproducible SHA-256 checksummed operational evidence bundles"
        badge={`${overview.recentReports.length} REPORTS`}
        action={
          canGenerateReport ? (
            <div className="flex flex-wrap items-center gap-2">
              <button
                type="button"
                disabled={isBusyAction}
                onClick={() => void onGenerateReport('DAILY')}
                className="inline-flex items-center gap-1 rounded bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d] disabled:opacity-50"
              >
                <FileCheck2 className="h-3.5 w-3.5" />
                Generate Daily Report
              </button>
              <button
                type="button"
                disabled={isBusyAction}
                onClick={() => void onGenerateReport('SESSION_END')}
                className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#0b0d10] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#9fe870]/50 disabled:opacity-50"
              >
                <HeartPulse className="h-3.5 w-3.5 text-[#9fe870]" />
                Generate Session-End Report
              </button>
            </div>
          ) : undefined
        }
      >
        {overview.recentReports.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
            No operational reports generated yet.
          </p>
        ) : (
          <div className="space-y-2 text-xs">
            {overview.recentReports.map((rep) => (
              <div
                key={rep.externalUuid}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
              >
                <div>
                  <p className="font-mono font-semibold text-slate-100">
                    {rep.reportType} • Date (IST): {rep.reportDateIst}
                  </p>
                  <p className="mt-0.5 font-mono text-[11px] text-slate-400">
                    SHA-256: {rep.reportSha256.slice(0, 24)}...
                  </p>
                </div>
                <span className="font-mono text-[11px] text-slate-400">
                  {formatNotificationTimestampIst(rep.generatedAtUtc)}
                </span>
              </div>
            ))}
          </div>
        )}
      </ChartCard>

      <div className="grid gap-4 xl:grid-cols-2">
        <ChartCard
          title="Immutable Operational Evidence Feed"
          subtitle="Append-only evidence chain with SHA-256 integrity hashes"
          badge={`${overview.recentEvidence.length} EVENTS`}
        >
          {overview.recentEvidence.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              No immutable evidence records captured yet.
            </p>
          ) : (
            <div className="max-h-72 space-y-2 overflow-y-auto pr-1 text-xs">
              {overview.recentEvidence.map((ev) => (
                <div
                  key={ev.externalUuid}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-2.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <span className="font-mono font-semibold text-[#9fe870]">{ev.evidenceCategory}</span>
                    <span className="font-mono text-[11px] text-slate-400">
                      {formatNotificationTimestampIst(ev.eventTimeUtc)}
                    </span>
                  </div>
                  <p className="mt-1 font-mono text-[11px] text-slate-400">
                    Ref: {ev.sourceRef} • SHA-256: {ev.payloadSha256.slice(0, 16)}...
                  </p>
                </div>
              ))}
            </div>
          )}
        </ChartCard>

        <ChartCard
          title="Operational Alerts (In-App • WebSocket)"
          subtitle="Supported delivery channels: Persisted In-App & authenticated WebSocket delivery only"
          badge={`${filteredAlerts.length} ALERTS`}
          action={
            <div className="flex flex-wrap gap-1">
              {(['ALL', 'CRITICAL', 'HIGH', 'WARNING', 'INFO'] as const).map((sev) => (
                <button
                  key={sev}
                  type="button"
                  onClick={() => setSeverityFilter(sev)}
                  className={`rounded border px-2 py-0.5 text-[11px] font-medium ${
                    severityFilter === sev
                      ? 'border-[#9fe870]/45 bg-[#9fe870]/15 text-[#9fe870]'
                      : 'border-[#252c38] bg-[#0b0d10] text-slate-400'
                  }`}
                >
                  {sev}
                </button>
              ))}
            </div>
          }
        >
          {filteredAlerts.length === 0 ? (
            <div className="flex flex-col items-center justify-center gap-2 rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              <Bell className="h-4 w-4 text-slate-500" />
              <span>No operational alerts match the selected filter.</span>
            </div>
          ) : (
            <div className="max-h-72 space-y-2 overflow-y-auto pr-1 text-xs">
              {filteredAlerts.map((al) => (
                <div
                  key={al.externalUuid}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-2.5"
                >
                  <div className="flex items-center justify-between gap-2">
                    <div className="flex items-center gap-1.5">
                      <AlertTriangle
                        className={`h-3.5 w-3.5 ${
                          al.severity === 'CRITICAL'
                            ? 'text-[#f87171]'
                            : al.severity === 'HIGH' || al.severity === 'WARNING'
                              ? 'text-amber-300'
                              : 'text-[#9fe870]'
                        }`}
                      />
                      <span className="font-mono font-semibold text-slate-100">
                        {al.severity} • {al.channel}
                      </span>
                    </div>
                    <span className="font-mono text-[11px] text-slate-400">
                      {formatNotificationTimestampIst(al.dispatchedAtUtc)}
                    </span>
                  </div>
                  <p className="mt-1 text-[11px] text-slate-300">{al.detail}</p>
                </div>
              ))}
            </div>
          )}
        </ChartCard>
      </div>
    </div>
  )
}
