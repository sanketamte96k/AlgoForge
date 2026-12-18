import {
  Activity,
  Briefcase,
  Pause,
  Play,
  RefreshCw,
  Square,
  TrendingUp,
  Wallet,
} from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { PaperOperationsPanels } from '../components/PaperOperationsPanels'
import { StatusIndicator } from '../components/StatusIndicator'
import { useDemoAuth } from '../context/demoAuth'
import { paperTradingApi } from '../services/paperTradingApi'
import { portfolioApi, STANDARD_PAPER_INITIAL_CAPITAL_INR } from '../services/portfolioApi'
import { riskApi } from '../services/riskApi'
import { strategyApi } from '../services/strategyApi'
import type {
  PaperOperationsOverviewResponse,
  PaperOrderResponse,
  PaperPositionResponse,
  PaperReconciliationReportResponse,
  PaperReportType,
  PaperTradingMetricsResponse,
  PaperTradingSessionResponse,
  PortfolioBalanceSummaryResponse,
  PortfolioResponse,
  PortfolioTransactionResponse,
  RiskConfigurationResponse,
  StrategyResponse,
  StrategyVersionResponse,
} from '../types/backendDomain'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  formatNotificationTimestampIst,
  isDecimalNegative,
  isDecimalPositive,
  sumDecimalValues,
} from '../utils/formatters'

type PaperTab = 'positions_orders' | 'sessions' | 'operations' | 'reconciliation' | 'evidence_alerts'

export function PaperTradingPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canExecutePaper = hasBackendSession && hasPermission('PAPER_TRADE_EXECUTE')
  const canManageSession = hasBackendSession && hasPermission('STRATEGY_DEPLOY_PAPER')
  const canEmergencyClose =
    hasBackendSession &&
    (hasPermission('KILL_SWITCH_TRIGGER') || hasPermission('PAPER_TRADE_EXECUTE'))
  const canGenerateReport =
    hasBackendSession && (hasPermission('PAPER_TRADE_EXECUTE') || hasPermission('AUDIT_READ'))

  const [activeTab, setActiveTab] = useState<PaperTab>('positions_orders')
  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [actionError, setActionError] = useState<string | null>(null)
  const [isInitializing, setIsInitializing] = useState(false)
  const [showStartSessionForm, setShowStartSessionForm] = useState(false)
  const [loadingSessionPrereqs, setLoadingSessionPrereqs] = useState(false)
  const [eligibleVersions, setEligibleVersions] = useState<
    Array<{ strategy: StrategyResponse; version: StrategyVersionResponse }>
  >([])
  const [activePaperRiskConfig, setActivePaperRiskConfig] =
    useState<RiskConfigurationResponse | null>(null)
  const [selectedVersionUuid, setSelectedVersionUuid] = useState('')
  const [sessionLeverage, setSessionLeverage] = useState('2.0000')
  const [sessionRiskPct, setSessionRiskPct] = useState('0.5000')
  const [isStartingSession, setIsStartingSession] = useState(false)

  const [portfolio, setPortfolio] = useState<PortfolioResponse | null>(null)
  const [balance, setBalance] = useState<PortfolioBalanceSummaryResponse | null>(null)
  const [transactions, setTransactions] = useState<PortfolioTransactionResponse[]>([])
  const [sessions, setSessions] = useState<PaperTradingSessionResponse[]>([])
  const [orders, setOrders] = useState<PaperOrderResponse[]>([])
  const [positions, setPositions] = useState<PaperPositionResponse[]>([])
  const [metrics, setMetrics] = useState<PaperTradingMetricsResponse | null>(null)
  const [reconciliation, setReconciliation] =
    useState<PaperReconciliationReportResponse | null>(null)
  const [opsOverview, setOpsOverview] =
    useState<PaperOperationsOverviewResponse | null>(null)
  const [isBusyOpsAction, setIsBusyOpsAction] = useState(false)

  const requestSeqRef = useRef(0)

  const loadPaperWorkspace = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account to load your persisted Paper Trading portfolio, sessions, positions, and orders.',
      )
      return
    }
    if (!canRead) {
      setViewState('unauthorized')
      setErrorMessage('Missing PORTFOLIO_READ permission required for Paper Trading.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setActionError(null)

    try {
      const portfolioPage = await portfolioApi.listPortfolios({
        scope: 'PAPER',
        page: 0,
        size: 10,
      })
      if (seq !== requestSeqRef.current) return

      const activePortfolio =
        portfolioPage.items.find((p) => p.active) ?? portfolioPage.items[0] ?? null
      setPortfolio(activePortfolio)

      if (!activePortfolio) {
        setBalance(null)
        setTransactions([])
        setSessions([])
        setOrders([])
        setPositions([])
        setMetrics(null)
        setReconciliation(null)
        setOpsOverview(null)
        setViewState('empty')
        setErrorMessage(
          'No PAPER portfolio has been initialized on the backend yet. Initialize virtual INR 10,000.00 paper capital to begin.',
        )
        return
      }

      const [bal, txPage, sessPage, orderPage, posPage, met, recon, overview] = await Promise.all([
        portfolioApi.getBalanceSummary(
          activePortfolio.externalUuid,
          activePortfolio.reportingCurrency,
        ),
        portfolioApi.listTransactions(activePortfolio.externalUuid, {
          currency: activePortfolio.reportingCurrency,
          page: 0,
          size: 50,
        }),
        paperTradingApi.listSessions(activePortfolio.externalUuid),
        paperTradingApi.listOrders(activePortfolio.externalUuid),
        paperTradingApi.listPositions(activePortfolio.externalUuid),
        paperTradingApi.getMetrics(activePortfolio.externalUuid),
        paperTradingApi.reconcile(activePortfolio.externalUuid),
        paperTradingApi
          .getOperationsOverview(activePortfolio.externalUuid, activePortfolio.reportingCurrency)
          .catch(() => null),
      ])

      if (seq !== requestSeqRef.current) return

      setBalance(bal)
      setTransactions(txPage.items)
      setSessions(sessPage.items)
      setOrders(orderPage.items)
      setPositions(posPage.items)
      setMetrics(met)
      setReconciliation(recon)
      setOpsOverview(overview)
      setViewState('ready')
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
        void loadPaperWorkspace()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadPaperWorkspace])

  const handleInitializeCapital = async () => {
    if (!canExecutePaper || isInitializing) return
    setIsInitializing(true)
    setActionError(null)
    try {
      await portfolioApi.initializeStandardPaperPortfolio()
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsInitializing(false)
    }
  }

  const handleOpenStartSession = async () => {
    const nextOpen = !showStartSessionForm
    setShowStartSessionForm(nextOpen)
    if (!nextOpen) return
    setLoadingSessionPrereqs(true)
    setActionError(null)
    try {
      const [stratPage, riskCfg] = await Promise.all([
        strategyApi.listStrategies({ includeArchived: false, page: 0, size: 50 }),
        riskApi.getActiveConfiguration('PAPER').catch(() => null),
      ])
      setActivePaperRiskConfig(riskCfg)
      const versionPages = await Promise.all(
        stratPage.items.map(async (strategy) => {
          const vp = await strategyApi.listVersions(strategy.externalUuid, { page: 0, size: 20 })
          return vp.items
            .filter((v) => v.immutable && v.lifecycleState === 'PAPER_TRADING')
            .map((version) => ({ strategy, version }))
        }),
      )
      const flat = versionPages.flat()
      setEligibleVersions(flat)
      setSelectedVersionUuid((prev) => prev || flat[0]?.version.externalUuid || '')
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setLoadingSessionPrereqs(false)
    }
  }

  const handleStartSession = async () => {
    if (!canManageSession || !portfolio || !activePaperRiskConfig || !selectedVersionUuid || isStartingSession) {
      return
    }
    setIsStartingSession(true)
    setActionError(null)
    try {
      await paperTradingApi.startSession({
        portfolioUuid: portfolio.externalUuid,
        strategyVersionUuid: selectedVersionUuid,
        riskConfigurationUuid: activePaperRiskConfig.externalUuid,
        leverage: sessionLeverage.trim() || '2.0000',
        riskPerTradePct: sessionRiskPct.trim() || '0.5000',
      })
      setShowStartSessionForm(false)
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsStartingSession(false)
    }
  }

  const handleSessionAction = async (
    sessionUuid: string,
    action: 'pause' | 'resume' | 'stop',
  ) => {
    if (!canManageSession) return
    setActionError(null)
    try {
      if (action === 'pause') {
        await paperTradingApi.pauseSession(sessionUuid, 'Paused from Paper Trading UI')
      } else if (action === 'resume') {
        await paperTradingApi.resumeSession(sessionUuid, 'Resumed from Paper Trading UI')
      } else {
        await paperTradingApi.stopSession(sessionUuid, 'Stopped from Paper Trading UI')
      }
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  const handleRecoverSessions = async () => {
    if (!canExecutePaper || !portfolio || isBusyOpsAction) return
    setIsBusyOpsAction(true)
    setActionError(null)
    try {
      await paperTradingApi.recoverSessions(portfolio.externalUuid)
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsBusyOpsAction(false)
    }
  }

  const handleRunReconciliation = async () => {
    if (!canExecutePaper || !portfolio || isBusyOpsAction) return
    setIsBusyOpsAction(true)
    setActionError(null)
    try {
      await paperTradingApi.runOperationalReconciliation(portfolio.externalUuid, { currency })
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsBusyOpsAction(false)
    }
  }

  const handleTriggerEmergencyClose = async (reason: string) => {
    if (!canEmergencyClose || !portfolio || isBusyOpsAction) return
    setIsBusyOpsAction(true)
    setActionError(null)
    try {
      await paperTradingApi.triggerPaperEmergencyClose({
        portfolioUuid: portfolio.externalUuid,
        reason: reason.trim() || 'Controlled simulated paper emergency close',
      })
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsBusyOpsAction(false)
    }
  }

  const handleGenerateReport = async (reportType: PaperReportType) => {
    if (!canGenerateReport || !portfolio || isBusyOpsAction) return
    setIsBusyOpsAction(true)
    setActionError(null)
    try {
      await paperTradingApi.generateOperationalReport({
        portfolioUuid: portfolio.externalUuid,
        reportType,
      })
      await loadPaperWorkspace()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsBusyOpsAction(false)
    }
  }

  const currency = portfolio?.reportingCurrency ?? balance?.currency ?? 'INR'

  const persistedStartingCapital = useMemo(() => {
    const deposits = transactions
      .filter((tx) => tx.entryType === 'DEPOSIT')
      .map((tx) => tx.signedAmountSettlement)
    if (deposits.length === 0) return null
    return sumDecimalValues(deposits)
  }, [transactions])

  const openPositions = useMemo(
    () => positions.filter((p) => p.status === 'OPEN'),
    [positions],
  )

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Paper Trading"
        description="Simulated execution engine backed by persisted MySQL paper portfolios, ledger balances, and reconciliation checks."
        badge={portfolio ? `PAPER SANDBOX • ${currency}` : 'UNINITIALIZED'}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <StatusIndicator label="Execution Mode" value="Paper Sandbox" tone="accent" />
            {canExecutePaper &&
              (viewState === 'empty' ||
                (viewState === 'ready' && persistedStartingCapital === null)) && (
                <button
                  type="button"
                  disabled={isInitializing}
                  onClick={() => void handleInitializeCapital()}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d] disabled:opacity-60"
                >
                  {isInitializing
                    ? 'Initializing...'
                    : `Initialize Paper Capital (${formatCurrencyAmount(
                        STANDARD_PAPER_INITIAL_CAPITAL_INR,
                        'INR',
                      )})`}
                </button>
              )}
            <button
              type="button"
              disabled={!canRead}
              onClick={() => void loadPaperWorkspace()}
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
          title={
            viewState === 'empty'
              ? 'Paper Portfolio Not Initialized'
              : viewState === 'unauthenticated'
                ? 'Backend Session Required'
                : 'Paper Trading Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadPaperWorkspace() : undefined}
        />
      )}

      {actionError && (
        <DataStateBanner state="error" title="Paper Action Error" message={actionError} />
      )}

      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Virtual Equity"
          value={
            balance ? formatCurrencyAmount(balance.totalEquityCurrency, currency) : '—'
          }
          delta={
            persistedStartingCapital !== null
              ? `Seeded: ${formatCurrencyAmount(persistedStartingCapital, currency)}`
              : 'Not seeded'
          }
          deltaTone="neutral"
          sublabel={
            balance
              ? `Available: ${formatCurrencyAmount(balance.availableBalance, currency)}`
              : 'Persisted ledger required'
          }
          icon={<Wallet className="h-4 w-4" />}
        />
        <MetricCard
          label="Cumulative Net P&L"
          value={
            metrics
              ? formatCurrencyAmount(metrics.cumulativeNetPnl, currency, true)
              : '—'
          }
          delta={
            metrics
              ? `IST Daily: ${formatCurrencyAmount(metrics.istDailyNetPnl, currency, true)}`
              : 'No metrics'
          }
          deltaTone={
            metrics && isDecimalPositive(metrics.cumulativeNetPnl)
              ? 'profit'
              : metrics && isDecimalNegative(metrics.cumulativeNetPnl)
                ? 'loss'
                : 'neutral'
          }
          sublabel={
            metrics
              ? `Fees: ${formatCurrencyAmount(metrics.cumulativeSimulatedFees, currency)}`
              : 'No simulated fills yet'
          }
          icon={<TrendingUp className="h-4 w-4" />}
        />
        <MetricCard
          label="Open Paper Positions"
          value={String(openPositions.length)}
          delta={`${positions.length} total`}
          deltaTone="neutral"
          sublabel={`Locked Margin: ${balance ? formatCurrencyAmount(balance.lockedMargin, currency) : '—'}`}
          icon={<Briefcase className="h-4 w-4" />}
        />
        <MetricCard
          label="Sessions & Orders"
          value={String(metrics?.runningSessions ?? 0)}
          delta={`${sessions.length} sessions • ${orders.length} orders`}
          deltaTone="neutral"
          sublabel={
            reconciliation
              ? reconciliation.balanced
                ? 'Ledger Reconciled'
                : 'Discrepancy Detected'
              : 'Awaiting reconciliation'
          }
          icon={<Activity className="h-4 w-4" />}
        />
      </section>

      <div role="tablist" className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3">
        {[
          { id: 'positions_orders' as const, label: `Positions & Orders (${openPositions.length} / ${orders.length})` },
          { id: 'sessions' as const, label: `Paper Sessions (${sessions.length})` },
          { id: 'operations' as const, label: 'Operations & Risk Console' },
          { id: 'reconciliation' as const, label: 'Reconciliation Report' },
          { id: 'evidence_alerts' as const, label: 'Evidence, Reports & Alerts' },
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

      {activeTab === 'positions_orders' && (
        <div className="grid gap-4 xl:grid-cols-2">
          <ChartCard
            title="Paper Positions"
            subtitle="Settlement P&L shown in reporting currency; contract prices reflect quote currency"
            badge={`${positions.length} RECORDS`}
          >
            {positions.length === 0 ? (
              <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
                No simulated paper positions recorded yet.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                    <tr>
                      <th className="py-2 pr-3">Symbol</th>
                      <th className="py-2 pr-3">Side</th>
                      <th className="py-2 pr-3">Status</th>
                      <th className="py-2 pr-3">Qty</th>
                      <th className="py-2 pr-3">Net P&amp;L ({currency})</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/60">
                    {positions.map((pos) => (
                      <tr key={pos.externalUuid}>
                        <td className="py-2 pr-3 font-mono font-semibold text-slate-100">
                          {pos.instrumentSymbol}
                        </td>
                        <td className="py-2 pr-3 font-mono text-slate-300">{pos.direction}</td>
                        <td className="py-2 pr-3 font-mono text-slate-300">{pos.status}</td>
                        <td className="py-2 pr-3 font-mono text-slate-300">
                          {formatDecimalQuantity(pos.quantity)}
                        </td>
                        <td
                          className={`py-2 pr-3 font-mono font-semibold ${
                            isDecimalNegative(pos.netPnlCumulative)
                              ? 'text-[#f87171]'
                              : 'text-[#4ade80]'
                          }`}
                        >
                          {formatCurrencyAmount(pos.netPnlCumulative, pos.settlementCurrency, true)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </ChartCard>

          <ChartCard
            title="Paper Orders"
            subtitle="Persisted simulated execution orders"
            badge={`${orders.length} ORDERS`}
          >
            {orders.length === 0 ? (
              <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
                No paper orders persisted yet.
              </p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                    <tr>
                      <th className="py-2 pr-3">Symbol</th>
                      <th className="py-2 pr-3">Type</th>
                      <th className="py-2 pr-3">Status</th>
                      <th className="py-2 pr-3">Filled / Qty</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#252c38]/60">
                    {orders.map((ord) => (
                      <tr key={ord.externalUuid}>
                        <td className="py-2 pr-3 font-mono font-semibold text-slate-100">
                          {ord.instrumentSymbol} ({ord.direction})
                        </td>
                        <td className="py-2 pr-3 font-mono text-slate-300">{ord.orderType}</td>
                        <td className="py-2 pr-3 font-mono text-slate-200">{ord.status}</td>
                        <td className="py-2 pr-3 font-mono text-slate-300">
                          {formatDecimalQuantity(ord.filledQuantity)} /{' '}
                          {formatDecimalQuantity(ord.quantity)}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </ChartCard>
        </div>
      )}

      {activeTab === 'sessions' && (
        <ChartCard
          title="Paper Trading Sessions"
          subtitle="Persisted session states tied to locked strategy versions & risk configurations"
          badge={`${sessions.length} SESSIONS`}
          action={
            portfolio && canManageSession ? (
              <button
                type="button"
                onClick={() => void handleOpenStartSession()}
                className="inline-flex items-center gap-1 rounded-lg bg-[#9fe870] px-2.5 py-1 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                <Play className="h-3 w-3" />
                Start Paper Session
              </button>
            ) : undefined
          }
        >
          {showStartSessionForm && portfolio && canManageSession && (
            <div className="mb-4 space-y-3 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5 text-xs">
              <div className="flex items-center justify-between">
                <p className="font-semibold text-slate-100">
                  Launch Forward Paper-Trading Session
                </p>
                {activePaperRiskConfig && (
                  <span className="font-mono text-[11px] text-slate-400">
                    Risk Config v{activePaperRiskConfig.configVersion} (Max Lev{' '}
                    {formatDecimalQuantity(activePaperRiskConfig.maxLeverage, 2)}x)
                  </span>
                )}
              </div>
              {loadingSessionPrereqs ? (
                <p className="text-slate-400">Loading eligible PAPER_TRADING strategy versions...</p>
              ) : !activePaperRiskConfig ? (
                <p className="text-amber-300">
                  No active PAPER risk configuration found. Initialize PAPER risk defaults in Risk Center first.
                </p>
              ) : eligibleVersions.length === 0 ? (
                <p className="text-slate-400">
                  No immutable strategy versions are currently in PAPER_TRADING state. Pass Stages A-C qualification and advance a version to PAPER_TRADING first.
                </p>
              ) : (
                <div className="grid gap-3 sm:grid-cols-4">
                  <label className="flex flex-col gap-1 sm:col-span-2">
                    <span className="text-slate-400">Strategy Version (PAPER_TRADING)</span>
                    <select
                      value={selectedVersionUuid}
                      onChange={(e) => setSelectedVersionUuid(e.target.value)}
                      className="rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-slate-100"
                    >
                      {eligibleVersions.map(({ strategy, version }) => (
                        <option key={version.externalUuid} value={version.externalUuid}>
                          {strategy.name} v{version.versionSemver}
                        </option>
                      ))}
                    </select>
                  </label>
                  <label className="flex flex-col gap-1">
                    <span className="text-slate-400">Leverage</span>
                    <input
                      type="text"
                      value={sessionLeverage}
                      onChange={(e) => setSessionLeverage(e.target.value)}
                      className="rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 font-mono text-slate-100"
                    />
                  </label>
                  <label className="flex flex-col gap-1">
                    <span className="text-slate-400">Risk / Trade (%)</span>
                    <input
                      type="text"
                      value={sessionRiskPct}
                      onChange={(e) => setSessionRiskPct(e.target.value)}
                      className="rounded border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 font-mono text-slate-100"
                    />
                  </label>
                  <div className="flex items-end sm:col-span-4 justify-end gap-2">
                    <button
                      type="button"
                      onClick={() => setShowStartSessionForm(false)}
                      className="rounded border border-[#252c38] px-3 py-1.5 text-slate-300"
                    >
                      Cancel
                    </button>
                    <button
                      type="button"
                      disabled={isStartingSession || !selectedVersionUuid}
                      onClick={() => void handleStartSession()}
                      className="rounded bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] disabled:opacity-50"
                    >
                      {isStartingSession ? 'Starting...' : 'Confirm Start Session'}
                    </button>
                  </div>
                </div>
              )}
            </div>
          )}
          {sessions.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              No paper trading sessions started yet.
            </p>
          ) : (
            <div className="space-y-2.5 text-xs">
              {sessions.map((sess) => (
                <div
                  key={sess.externalUuid}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5"
                >
                  <div className="space-y-1">
                    <p className="font-mono font-semibold text-slate-100">
                      Session {sess.externalUuid.slice(0, 8)} • Ver {sess.strategyVersionUuid.slice(0, 8)} • {sess.sessionStatus}
                    </p>
                    <p className="text-slate-400">
                      Leverage: {formatDecimalQuantity(sess.leverage, 2)}x • Risk/Trade:{' '}
                      {formatDecimalQuantity(sess.riskPerTradePct, 2)}% • Started:{' '}
                      {formatNotificationTimestampIst(sess.startedAtUtc)}
                    </p>
                  </div>

                  {canManageSession &&
                    sess.sessionStatus !== 'STOPPED' &&
                    sess.sessionStatus !== 'HALTED_BY_RISK' && (
                    <div className="flex items-center gap-2">
                      {sess.sessionStatus === 'RUNNING' ? (
                        <button
                          type="button"
                          onClick={() => void handleSessionAction(sess.externalUuid, 'pause')}
                          className="inline-flex items-center gap-1 rounded border border-amber-500/35 bg-amber-500/10 px-2.5 py-1 text-amber-300"
                        >
                          <Pause className="h-3 w-3" />
                          Pause
                        </button>
                      ) : (
                        <button
                          type="button"
                          onClick={() => void handleSessionAction(sess.externalUuid, 'resume')}
                          className="inline-flex items-center gap-1 rounded border border-[#9fe870]/35 bg-[#9fe870]/10 px-2.5 py-1 text-[#9fe870]"
                        >
                          <Play className="h-3 w-3" />
                          Resume
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={() => void handleSessionAction(sess.externalUuid, 'stop')}
                        className="inline-flex items-center gap-1 rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2.5 py-1 text-[#fca5a5]"
                      >
                        <Square className="h-3 w-3" />
                        Stop
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
          )}
        </ChartCard>
      )}

      {activeTab === 'operations' && (
        <PaperOperationsPanels
          mode="operations"
          overview={opsOverview}
          currency={currency}
          canExecutePaper={canExecutePaper}
          canEmergencyClose={canEmergencyClose}
          canGenerateReport={canGenerateReport}
          isBusyAction={isBusyOpsAction}
          onTriggerEmergencyClose={handleTriggerEmergencyClose}
          onGenerateReport={handleGenerateReport}
          onRunReconciliation={handleRunReconciliation}
          onRecoverSessions={handleRecoverSessions}
        />
      )}

      {activeTab === 'reconciliation' && (
        <ChartCard
          title="Paper Ledger Reconciliation"
          subtitle="Live check comparing persisted paper positions, orders, fills, and ledger balances"
          badge={reconciliation?.balanced ? 'BALANCED' : 'UNAVAILABLE'}
          action={
            canExecutePaper && portfolio ? (
              <button
                type="button"
                disabled={isBusyOpsAction}
                onClick={() => void handleRunReconciliation()}
                className="inline-flex items-center gap-1 rounded border border-[#252c38] bg-[#0b0d10] px-2.5 py-1 text-[11px] font-medium text-slate-200 hover:border-[#9fe870]/50 disabled:opacity-50"
              >
                <RefreshCw className="h-3 w-3 text-[#9fe870]" />
                {isBusyOpsAction ? 'Running...' : 'Run Persisted Reconciliation'}
              </button>
            ) : undefined
          }
        >
          {!reconciliation ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              Initialize a paper portfolio first to run ledger reconciliation.
            </p>
          ) : (
            <dl className="grid gap-3 text-xs sm:grid-cols-2 lg:grid-cols-4">
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Ledger Parity</dt>
                <dd className="mt-1 font-mono font-semibold text-[#9fe870]">
                  {reconciliation.balanced ? 'BALANCED' : 'DISCREPANCY'}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Checked Orders / Positions</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {reconciliation.checkedOrdersCount} / {reconciliation.checkedPositionsCount}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Ambiguous Orders</dt>
                <dd className="mt-1 font-mono font-semibold text-slate-100">
                  {reconciliation.ambiguousOrdersCount}
                </dd>
              </div>
              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3">
                <dt className="text-slate-500">Reconciled (IST)</dt>
                <dd className="mt-1 font-mono text-slate-300">
                  {formatNotificationTimestampIst(reconciliation.reconciledAtUtc)}
                </dd>
              </div>
            </dl>
          )}
        </ChartCard>
      )}

      {activeTab === 'evidence_alerts' && (
        <PaperOperationsPanels
          mode="evidence_alerts"
          overview={opsOverview}
          currency={currency}
          canExecutePaper={canExecutePaper}
          canEmergencyClose={canEmergencyClose}
          canGenerateReport={canGenerateReport}
          isBusyAction={isBusyOpsAction}
          onTriggerEmergencyClose={handleTriggerEmergencyClose}
          onGenerateReport={handleGenerateReport}
          onRunReconciliation={handleRunReconciliation}
          onRecoverSessions={handleRecoverSessions}
        />
      )}
    </div>
  )
}
