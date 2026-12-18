import { Ban, ShieldOff } from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { useDemoAuth } from '../context/demoAuth'
import { auditMonitoringApi } from '../services/auditMonitoringApi'
import { portfolioApi } from '../services/portfolioApi'
import type { ExchangeConnectionEventResponse, PortfolioResponse } from '../types/backendDomain'
import { formatNotificationTimestampIst } from '../utils/formatters'

export function LiveTradingPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadPortfolio = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canReadAudit = hasBackendSession && hasPermission('AUDIT_READ')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [livePortfolios, setLivePortfolios] = useState<PortfolioResponse[]>([])
  const [exchangeEvents, setExchangeEvents] = useState<ExchangeConnectionEventResponse[]>([])

  const requestSeqRef = useRef(0)

  const loadLiveStatus = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Live broker execution is disabled on the platform. Sign in with a backend account to inspect persisted LIVE portfolio or exchange connection records.',
      )
      return
    }
    if (!canReadPortfolio) {
      setViewState('unauthorized')
      setErrorMessage('Missing PORTFOLIO_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    try {
      const [livePortPage, connEventsPage] = await Promise.all([
        portfolioApi.listPortfolios({ scope: 'LIVE', page: 0, size: 10 }),
        canReadAudit
          ? auditMonitoringApi.queryExchangeConnectionEvents({ page: 0, size: 20 })
          : Promise.resolve({
              items: [],
              page: 0,
              size: 20,
              hasNext: false,
              totalElements: 0,
              totalPages: 0,
            }),
      ])
      if (seq !== requestSeqRef.current) return
      setLivePortfolios(livePortPage.items)
      setExchangeEvents(connEventsPage.items)
      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canReadPortfolio, canReadAudit])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadLiveStatus()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadLiveStatus])

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Live Trading"
        description="Production execution console isolated behind backend exchange safety gates."
        badge="LIVE TRADING DISABLED"
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <StatusIndicator label="Live Execution" value="DISABLED" tone="danger" />
            <StatusIndicator
              label="Delta Exchange India"
              value="NOT CONNECTED"
              tone="danger"
            />
          </div>
        }
      />

      <DataStateBanner
        state="disconnected"
        title="LIVE TRADING DISABLED — DELTA EXCHANGE NOT CONNECTED"
        message="DELTA_EXCHANGE_ENABLED is false on the backend and live broker adapters are not enabled. Real capital deployment, live order routing, and exchange balance queries are disabled."
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title="Live Portfolio & Audit Query Status"
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadLiveStatus() : undefined}
        />
      )}

      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Live Execution Status"
          value="DISABLED"
          delta="Safety Gate Locked"
          deltaTone="loss"
          icon={<ShieldOff className="h-4 w-4" />}
        />
        <MetricCard
          label="Live Portfolios"
          value={String(livePortfolios.length)}
          delta={livePortfolios.length === 0 ? 'None registered' : 'Metadata only'}
          deltaTone="neutral"
          icon={<Ban className="h-4 w-4" />}
        />
        <MetricCard
          label="Open Live Orders"
          value="0"
          delta="Execution Disabled"
          deltaTone="neutral"
        />
        <MetricCard
          label="Open Live Positions"
          value="0"
          delta="No Broker Feed"
          deltaTone="neutral"
        />
      </section>

      <ChartCard
        title="Recorded Exchange Connection Events"
        subtitle="Read-only events from /api/v1/audit/exchange-connection-events"
        badge={`${exchangeEvents.length} EVENTS`}
      >
        {exchangeEvents.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
            No live exchange connection events recorded. Delta Exchange integration remains disabled.
          </p>
        ) : (
          <ul className="space-y-2 text-xs">
            {exchangeEvents.map((ev) => (
              <li
                key={ev.id}
                className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3.5 py-2.5"
              >
                <div>
                  <span className="font-mono font-semibold text-slate-100">
                    {ev.exchangeCode} • {ev.channelType}
                  </span>
                  {ev.reasonDetail && (
                    <p className="mt-0.5 text-slate-400">{ev.reasonDetail}</p>
                  )}
                </div>
                <div className="flex items-center gap-3 font-mono">
                  <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] text-slate-300">
                    {ev.connectionState}
                  </span>
                  <span className="text-[11px] text-slate-500">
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
