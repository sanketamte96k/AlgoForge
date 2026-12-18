import {
  Activity,
  AlertTriangle,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  TrendingDown,
} from 'lucide-react'
import { useCallback, useEffect, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { useDemoAuth } from '../context/demoAuth'
import { portfolioApi } from '../services/portfolioApi'
import { riskApi } from '../services/riskApi'
import type {
  EmergencyStopResponse,
  PortfolioResponse,
  PortfolioRiskStateSummaryResponse,
  RiskConfigurationResponse,
  RiskEventResponse,
  SimulationRiskPolicyDefaultsResponse,
} from '../types/backendDomain'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  formatNotificationTimestampIst,
} from '../utils/formatters'

type RiskTab = 'overview' | 'events' | 'stops'

export function RiskCenterPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadRisk = hasBackendSession && hasPermission('RISK_READ')
  const canReadPortfolio = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canEditRisk = hasBackendSession && hasPermission('RISK_EDIT')
  const canEmergencyStop = hasBackendSession && hasPermission('EMERGENCY_STOP')

  const [activeTab, setActiveTab] = useState<RiskTab>('overview')
  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [actionError, setActionError] = useState<string | null>(null)
  const [isMutating, setIsMutating] = useState(false)

  const [activeConfig, setActiveConfig] = useState<RiskConfigurationResponse | null>(null)
  const [policyDefaults, setPolicyDefaults] =
    useState<SimulationRiskPolicyDefaultsResponse | null>(null)
  const [portfolio, setPortfolio] = useState<PortfolioResponse | null>(null)
  const [riskState, setRiskState] = useState<PortfolioRiskStateSummaryResponse | null>(null)
  const [events, setEvents] = useState<RiskEventResponse[]>([])
  const [stops, setStops] = useState<EmergencyStopResponse[]>([])

  const requestSeqRef = useRef(0)

  const loadRiskData = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account to load configured risk limits, exposure metrics, risk events, and emergency stops.',
      )
      return
    }
    if (!canReadRisk) {
      setViewState('unauthorized')
      setErrorMessage('Missing RISK_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setActionError(null)
    try {
      const [configRes, defaultsRes, eventsPage, stopsPage, portfoliosPage] = await Promise.all([
        riskApi.getActiveConfiguration('PAPER').catch(() => null),
        riskApi.getSimulationDefaults(),
        riskApi.listEvents({ page: 0, size: 50 }),
        riskApi.listEmergencyStops({ page: 0, size: 20 }),
        canReadPortfolio
          ? portfolioApi.listPortfolios({ scope: 'PAPER', page: 0, size: 10 })
          : Promise.resolve({
              items: [],
              page: 0,
              size: 10,
              hasNext: false,
              totalElements: 0,
              totalPages: 0,
            }),
      ])

      if (seq !== requestSeqRef.current) return

      setActiveConfig(configRes)
      setPolicyDefaults(defaultsRes)
      setEvents(eventsPage.items)
      setStops(stopsPage.items)

      const activePort =
        portfoliosPage.items.find((p) => p.active) ?? portfoliosPage.items[0] ?? null
      setPortfolio(activePort)

      if (activePort && configRes) {
        const stateRes = await riskApi
          .getPortfolioRiskState(activePort.externalUuid)
          .catch(() => null)
        if (seq !== requestSeqRef.current) return
        setRiskState(stateRes)
      } else {
        setRiskState(null)
      }

      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canReadRisk, canReadPortfolio])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadRiskData()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadRiskData])

  const handleInitPaperDefaults = async () => {
    if (!canEditRisk || isMutating) return
    setIsMutating(true)
    setActionError(null)
    try {
      await riskApi.initializePaperDefaults({
        profileCode: 'BALANCED',
        profileName: 'Balanced Simulation Profile',
        reason: 'Initialized default PAPER risk configuration from Risk Center UI',
      })
      await loadRiskData()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsMutating(false)
    }
  }

  const handleAckEvent = async (eventUuid: string) => {
    if (!canEditRisk || isMutating) return
    setIsMutating(true)
    setActionError(null)
    try {
      await riskApi.acknowledgeEvent(eventUuid, 'Acknowledged by operator in Risk Center')
      await loadRiskData()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsMutating(false)
    }
  }

  const handleTriggerStop = async () => {
    if (!canEmergencyStop || isMutating) return
    setIsMutating(true)
    setActionError(null)
    try {
      await riskApi.triggerEmergencyStop({
        portfolioUuid: portfolio?.externalUuid ?? null,
        scope: portfolio ? 'PORTFOLIO' : 'GLOBAL',
        triggerSource: 'MANUAL',
        reason: 'Manual emergency stop triggered from Risk Center UI',
      })
      await loadRiskData()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsMutating(false)
    }
  }

  const activeStops = stops.filter((s) => s.active)
  const currency = portfolio?.reportingCurrency ?? 'INR'

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Risk Center"
        description="Persisted portfolio risk configurations, drawdown/loss monitors, emergency-stop state, and violation logs."
        badge={activeConfig ? `CONFIG v${activeConfig.configVersion}` : 'UNCONFIGURED'}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <StatusIndicator
              label="Emergency Lock"
              value={activeStops.length > 0 || riskState?.emergencyLockActive ? 'ACTIVE' : 'Clear'}
              tone={activeStops.length > 0 || riskState?.emergencyLockActive ? 'danger' : 'success'}
            />
            {canEditRisk && !activeConfig && (
              <button
                type="button"
                disabled={isMutating}
                onClick={() => void handleInitPaperDefaults()}
                className="rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d] disabled:opacity-50"
              >
                Initialize Paper Risk Defaults
              </button>
            )}
            {canEmergencyStop && (
              <button
                type="button"
                disabled={isMutating}
                onClick={() => void handleTriggerStop()}
                className="rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/15 px-3 py-1.5 text-xs font-semibold text-[#fca5a5] hover:bg-[#ef4444]/25 disabled:opacity-50"
              >
                Trigger Emergency Stop
              </button>
            )}
            <button
              type="button"
              disabled={!canReadRisk}
              onClick={() => void loadRiskData()}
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
          title="Risk Center Status"
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadRiskData() : undefined}
        />
      )}

      {actionError && (
        <DataStateBanner state="error" title="Risk Action Failed" message={actionError} />
      )}

      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Active Risk Equity"
          value={
            riskState ? formatCurrencyAmount(riskState.currentEquity, currency) : '—'
          }
          delta={
            riskState ? `Drawdown: ${formatDecimalQuantity(riskState.drawdownPct, 2)}%` : 'No state'
          }
          deltaTone="neutral"
          icon={<ShieldCheck className="h-4 w-4" />}
        />
        <MetricCard
          label="IST Daily Loss %"
          value={
            riskState ? `${formatDecimalQuantity(riskState.dailyLossPct, 2)}%` : '—'
          }
          delta={
            activeConfig
              ? `Limit: ${formatDecimalQuantity(activeConfig.dailyLossLimitPct, 2)}%`
              : 'Not configured'
          }
          deltaTone={riskState?.dailyBlockActive ? 'loss' : 'neutral'}
          icon={<TrendingDown className="h-4 w-4" />}
        />
        <MetricCard
          label="Max Leverage Cap"
          value={
            activeConfig
              ? `${formatDecimalQuantity(activeConfig.maxLeverage, 2)}x`
              : 'Not configured'
          }
          delta={
            activeConfig
              ? `Risk/Trade: ${formatDecimalQuantity(activeConfig.riskPerTradePct, 2)}%`
              : 'Requires initialization'
          }
          deltaTone="neutral"
          icon={<Activity className="h-4 w-4" />}
        />
        <MetricCard
          label="Emergency Stops & Events"
          value={`${activeStops.length} active`}
          delta={`${events.length} risk events`}
          deltaTone={activeStops.length > 0 ? 'loss' : 'neutral'}
          icon={<ShieldAlert className="h-4 w-4" />}
        />
      </section>

      <div role="tablist" className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3">
        {[
          { id: 'overview' as const, label: 'Configured Limits' },
          { id: 'events' as const, label: `Risk Events (${events.length})` },
          { id: 'stops' as const, label: `Emergency Stops (${stops.length})` },
        ].map((tab) => (
          <button
            key={tab.id}
            type="button"
            role="tab"
            aria-selected={activeTab === tab.id}
            onClick={() => setActiveTab(tab.id)}
            className={`rounded-lg border px-3.5 py-2 text-xs font-medium ${
              activeTab === tab.id
                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
            }`}
          >
            {tab.label}
          </button>
        ))}
      </div>

      {activeTab === 'overview' && (
        <ChartCard
          title={activeConfig ? 'Active Persisted Risk Configuration' : 'No Active Risk Configuration Persisted'}
          subtitle={
            activeConfig
              ? `${activeConfig.profileName} (${activeConfig.profileCode}) • ${activeConfig.tradingDayTimezone}`
              : 'Showing backend default policy blueprint only until a configuration is initialized'
          }
          badge={activeConfig ? 'PERSISTED' : 'UNPERSISTED DEFAULTS'}
        >
          {!activeConfig && !policyDefaults ? (
            <p className="p-6 text-center text-xs text-slate-400">
              No risk policy data loaded.
            </p>
          ) : (
            <dl className="grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
              {[
                {
                  label: 'Risk Per Trade %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.riskPerTradePct, 2)}%`,
                },
                {
                  label: 'Max Leverage',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.maxLeverage, 2)}x`,
                },
                {
                  label: 'Daily Loss Limit %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.dailyLossLimitPct, 2)}%`,
                },
                {
                  label: 'Emergency Loss Limit %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.emergencyLossLimitPct, 2)}%`,
                },
                {
                  label: 'Max Portfolio Drawdown %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.maxPortfolioDrawdownPct, 2)}%`,
                },
                {
                  label: 'Max Margin Utilization %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.maxMarginUtilizationPct, 2)}%`,
                },
                {
                  label: 'Min Liquidation Buffer %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.minLiquidationBufferPct, 2)}%`,
                },
                {
                  label: 'Max Correlated Exposure %',
                  val: `${formatDecimalQuantity((activeConfig ?? policyDefaults)?.maxCorrelatedExposurePct, 2)}%`,
                },
              ].map((row) => (
                <div
                  key={row.label}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                >
                  <dt className="text-slate-500">{row.label}</dt>
                  <dd className="mt-1 font-mono font-semibold text-slate-100">{row.val}</dd>
                </div>
              ))}
            </dl>
          )}
        </ChartCard>
      )}

      {activeTab === 'events' && (
        <ChartCard
          title="Persisted Risk Events"
          subtitle="Policy breaches, circuit breakers, and guardrail blocks"
          badge={`${events.length} EVENTS`}
        >
          {events.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              No risk events recorded.
            </p>
          ) : (
            <div className="space-y-2.5 text-xs">
              {events.map((ev) => (
                <div
                  key={ev.externalUuid}
                  className="flex flex-wrap items-start justify-between gap-3 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5"
                >
                  <div className="space-y-1">
                    <div className="flex items-center gap-2">
                      <AlertTriangle className="h-3.5 w-3.5 text-amber-300" />
                      <span className="font-mono font-semibold text-slate-100">
                        {ev.eventCategory} ({ev.severity})
                      </span>
                      <span className="font-mono text-[11px] text-slate-500">
                        {formatNotificationTimestampIst(ev.occurredAtUtc)}
                      </span>
                    </div>
                    <p className="text-slate-300">{ev.detail}</p>
                    <p className="font-mono text-[11px] text-slate-500">
                      Action: {ev.actionTaken}
                      {ev.acknowledgedByUsername ? ` • Ack by ${ev.acknowledgedByUsername}` : ''}
                    </p>
                  </div>
                  {canEditRisk && !ev.acknowledgedByUsername && (
                    <button
                      type="button"
                      disabled={isMutating}
                      onClick={() => void handleAckEvent(ev.externalUuid)}
                      className="rounded border border-[#9fe870]/40 bg-[#9fe870]/10 px-2.5 py-1 font-medium text-[#9fe870]"
                    >
                      Acknowledge
                    </button>
                  )}
                </div>
              ))}
            </div>
          )}
        </ChartCard>
      )}

      {activeTab === 'stops' && (
        <ChartCard
          title="Emergency Stop Ledger"
          subtitle="Persisted kill-switch activations and clearance history"
          badge={`${stops.length} RECORDS`}
        >
          {stops.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              No emergency stops have been triggered.
            </p>
          ) : (
            <div className="space-y-2.5 text-xs">
              {stops.map((stop) => (
                <div
                  key={stop.externalUuid}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5"
                >
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-mono font-semibold text-slate-100">
                      {stop.scope} • {stop.triggerSource} •{' '}
                      {stop.active ? 'ACTIVE LOCK' : 'RESET'}
                    </span>
                    <span className="font-mono text-[11px] text-slate-500">
                      {formatNotificationTimestampIst(stop.triggeredAtUtc)}
                    </span>
                  </div>
                  <p className="mt-1 text-slate-300">{stop.reason}</p>
                </div>
              ))}
            </div>
          )}
        </ChartCard>
      )}
    </div>
  )
}
