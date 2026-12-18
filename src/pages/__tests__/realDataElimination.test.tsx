import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthProvider } from '../../context/DemoAuthProvider'
import { NotificationsProvider } from '../../context/NotificationsProvider'
import { Sidebar } from '../../components/Sidebar'
import { Topbar } from '../../components/Topbar'
import { AuditMonitoringPage } from '../../pages/AuditMonitoringPage'
import { BacktestingPage } from '../../pages/BacktestingPage'
import { LiveTradingPage } from '../../pages/LiveTradingPage'
import { MarketWatchPage } from '../../pages/MarketWatchPage'
import { OverviewPage } from '../../pages/OverviewPage'
import { PaperTradingPage } from '../../pages/PaperTradingPage'
import { ResearchLabPage } from '../../pages/ResearchLabPage'
import { RiskCenterPage } from '../../pages/RiskCenterPage'
import { StrategiesPage } from '../../pages/StrategiesPage'
import { ApiClientError } from '../../services/apiClient'
import { auditMonitoringApi } from '../../services/auditMonitoringApi'
import { authSessionStore } from '../../services/authSessionStore'
import { notificationApi } from '../../services/notificationApi'
import { paperTradingApi } from '../../services/paperTradingApi'
import { portfolioApi } from '../../services/portfolioApi'
import { researchApi } from '../../services/researchApi'
import { riskApi } from '../../services/riskApi'
import { strategyApi } from '../../services/strategyApi'
import type { AuthTokensResponse } from '../../types/api'

function createSessionTokens(): AuthTokensResponse {
  return {
    tokenType: 'Bearer',
    accessToken: 'jwt-real-data-test',
    accessExpiresAtUtc: new Date(Date.now() + 300_000).toISOString(),
    refreshToken: 'refresh-real-data-test',
    refreshExpiresAtUtc: new Date(Date.now() + 3_600_000).toISOString(),
    sessionExternalUuid: '11111111-1111-4111-8111-111111111111',
    refreshTokenExternalUuid: '22222222-2222-4222-8222-222222222222',
    user: {
      externalUuid: '33333333-3333-4333-8333-333333333333',
      email: 'trader@algoforge.io',
      username: 'trader',
      displayName: 'AlgoForge Trader',
      preferredTimezone: 'Asia/Kolkata',
      accountStatus: 'ACTIVE',
      roles: ['TRADER'],
      permissions: [
        'PORTFOLIO_READ',
        'PAPER_TRADE_EXECUTE',
        'STRATEGY_READ',
        'STRATEGY_WRITE',
        'RESEARCH_READ',
        'RISK_READ',
        'AUDIT_READ',
        'SYSTEM_MONITOR_READ',
        'NOTIFICATION_READ',
      ],
      lastLoginAtUtc: null,
      createdAtUtc: null,
    },
  }
}

function wrapWithProviders(ui: React.ReactNode) {
  return render(
    <MemoryRouter>
      <DemoAuthProvider>
        <NotificationsProvider createWebSocketClient={() => ({
          connect: vi.fn(),
          disconnect: vi.fn(),
          getStatus: () => 'unavailable',
          subscribeToNotifications: vi.fn(),
          sendAck: vi.fn(() => false),
        }) as never}>
          {ui}
        </NotificationsProvider>
      </DemoAuthProvider>
    </MemoryRouter>,
  )
}

describe('Phase 16.4.2.10 Mock Elimination & Truthful Real Data UI', () => {
  beforeEach(() => {
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(createSessionTokens())
    vi.spyOn(notificationApi, 'getFeed').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(notificationApi, 'getUnreadCount').mockResolvedValue({ unreadCount: 0 })
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([])
  })

  it('does not fabricate Rs 10,000 on Overview before backend init, and supports explicit idempotent initialization', async () => {
    const createPortfolioSpy = vi.spyOn(portfolioApi, 'createPortfolio')
    const listPortfoliosSpy = vi
      .spyOn(portfolioApi, 'listPortfolios')
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 10,
        hasNext: false,
        totalElements: 0,
        totalPages: 0,
      })
      .mockResolvedValue({
        items: [
          {
            externalUuid: 'aaaa1111-1111-4111-8111-111111111111',
            ownerUuid: '33333333-3333-4333-8333-333333333333',
            ownerUsername: 'trader',
            accountScope: 'PAPER',
            exchangeAccountUuid: null,
            portfolioName: 'Primary Paper Portfolio (INR)',
            reportingCurrency: 'INR',
            active: true,
            deletionAllowed: true,
            createdAtUtc: '2026-12-04T10:00:00Z',
            updatedAtUtc: '2026-12-04T10:00:00Z',
          },
        ],
        page: 0,
        size: 10,
        hasNext: false,
        totalElements: 1,
        totalPages: 1,
      })

    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    const initSpy = vi
      .spyOn(portfolioApi, 'initializeStandardPaperPortfolio')
      .mockResolvedValue({
        portfolio: {
          externalUuid: 'aaaa1111-1111-4111-8111-111111111111',
          ownerUuid: '33333333-3333-4333-8333-333333333333',
          ownerUsername: 'trader',
          accountScope: 'PAPER',
          exchangeAccountUuid: null,
          portfolioName: 'Primary Paper Portfolio (INR)',
          reportingCurrency: 'INR',
          active: true,
          deletionAllowed: true,
          createdAtUtc: '2026-12-04T10:00:00Z',
          updatedAtUtc: '2026-12-04T10:00:00Z',
        },
        balance: {
          portfolioUuid: 'aaaa1111-1111-4111-8111-111111111111',
          accountScope: 'PAPER',
          currency: 'INR',
          cashBalance: '10000.00',
          lockedMargin: '0.00',
          availableBalance: '10000.00',
          marginUtilizationPct: '0.00',
          realizedNetPnlCumulative: '0.00',
          unrealizedGrossPnlCurrent: '0.00',
          totalEquityCurrency: '10000.00',
          ledgerDerivedCashBalance: '10000.00',
          ledgerDerivedLockedMargin: '0.00',
          ledgerDerivedAvailableBalance: '10000.00',
          ledgerDerivedRealizedNetPnl: '0.00',
          lastReconciledTxUuid: null,
          reconciledWithLedger: true,
          marginAccuracyNote: null,
          updatedAtUtc: '2026-12-04T10:00:00Z',
        },
      })
    vi.spyOn(portfolioApi, 'getBalanceSummary').mockResolvedValue({
      portfolioUuid: 'aaaa1111-1111-4111-8111-111111111111',
      accountScope: 'PAPER',
      currency: 'INR',
      cashBalance: '10000.00',
      lockedMargin: '0.00',
      availableBalance: '10000.00',
      marginUtilizationPct: '0.00',
      realizedNetPnlCumulative: '0.00',
      unrealizedGrossPnlCurrent: '0.00',
      totalEquityCurrency: '10000.00',
      ledgerDerivedCashBalance: '10000.00',
      ledgerDerivedLockedMargin: '0.00',
      ledgerDerivedAvailableBalance: '10000.00',
      ledgerDerivedRealizedNetPnl: '0.00',
      lastReconciledTxUuid: null,
      reconciledWithLedger: true,
      marginAccuracyNote: null,
      updatedAtUtc: '2026-12-04T10:00:00Z',
    })
    vi.spyOn(portfolioApi, 'listPositions').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(portfolioApi, 'listAllocations').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(portfolioApi, 'listTransactions').mockResolvedValue({
      items: [
        {
          externalUuid: 'tx-seed-1',
          portfolioUuid: 'aaaa1111-1111-4111-8111-111111111111',
          accountScope: 'PAPER',
          reversalOfTxUuid: null,
          idempotencyKey: 'paper-init-inr-10000:aaaa',
          correlationId: null,
          entryType: 'DEPOSIT',
          reversedEntryType: null,
          countsTowardTradingPnl: false,
          settlementCurrency: 'INR',
          signedAmountSettlement: '10000.00',
          marginDeltaSettlement: '0.00',
          cashBalanceAfter: '10000.00',
          lockedMarginAfter: '0.00',
          availableBalanceAfter: '10000.00',
          reportingCurrency: 'INR',
          fxRateToReporting: null,
          amountReportingEquiv: null,
          referenceEntityType: null,
          referenceEntityId: null,
          occurredAtUtc: '2026-12-04T10:00:00Z',
        },
      ],
      page: 0,
      size: 100,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(portfolioApi, 'getDailyPnl').mockResolvedValue({
      portfolioUuid: 'aaaa1111-1111-4111-8111-111111111111',
      accountScope: 'PAPER',
      pnlDateIst: '2026-12-04',
      tradingDayTimezone: 'Asia/Kolkata',
      windowStartUtc: '2026-12-03T18:30:00Z',
      windowEndExclusiveUtc: '2026-12-04T18:30:00Z',
      settlementCurrency: 'INR',
      openingCashBalance: '10000.00',
      closingCashBalance: '10000.00',
      realizedGrossPnl: '0.00',
      unrealizedGrossSod: '0.00',
      unrealizedGrossEod: '0.00',
      unrealizedGrossDelta: '0.00',
      postedTradingFees: '0.00',
      postedFundingSigned: '0.00',
      dailyNetPnl: '0.00',
      netCapitalFlowsExcluded: '10000.00',
      dayStatus: 'NO_TRADES',
    })

    wrapWithProviders(<OverviewPage />)

    await waitFor(() => {
      expect(screen.getByText('Paper Portfolio Not Initialized')).toBeInTheDocument()
    })
    expect(createPortfolioSpy).not.toHaveBeenCalled()
    expect(listPortfoliosSpy).toHaveBeenCalledTimes(1)

    fireEvent.click(screen.getByRole('button', { name: /Initialize Paper Capital/i }))
    await waitFor(() => {
      expect(initSpy).toHaveBeenCalledTimes(1)
      expect(screen.getAllByText(/₹10,000\.00/).length).toBeGreaterThanOrEqual(1)
    })
    expect(screen.getByText(/Insufficient Net P&L history/i)).toBeInTheDocument()
  })

  it('shows truthful disconnected/not-implemented states for Market Watch, Backtesting, and Live Trading without fake prices', async () => {
    vi.spyOn(portfolioApi, 'listPortfolios').mockResolvedValue({
      items: [],
      page: 0,
      size: 10,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'queryExchangeConnectionEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })

    const mw = wrapWithProviders(<MarketWatchPage />)
    expect(screen.getAllByText(/MARKET DATA NOT CONNECTED/i).length).toBeGreaterThanOrEqual(1)
    expect(screen.queryByText(/90,500/)).not.toBeInTheDocument()
    mw.unmount()

    const bt = wrapWithProviders(<BacktestingPage />)
    await waitFor(() => {
      expect(
        screen.getByText(/Backtesting Service Unavailable|Backend Sign-In Required/i),
      ).toBeInTheDocument()
    })
    bt.unmount()

    wrapWithProviders(<LiveTradingPage />)
    await waitFor(() => {
      expect(screen.getByText(/LIVE TRADING DISABLED — DELTA EXCHANGE NOT CONNECTED/i)).toBeInTheDocument()
    })
    expect(screen.queryByText(/75,000/)).not.toBeInTheDocument()
  })

  it('renders backend API unavailability, retry recovery, and responsive desktop + mobile Topbar/Sidebar shells', async () => {
    vi.spyOn(portfolioApi, 'listPortfolios')
      .mockRejectedValueOnce(
        new ApiClientError({
          message: 'Backend offline',
          status: 0,
          code: 'NETWORK_ERROR',
        }),
      )
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 10,
        hasNext: false,
        totalElements: 0,
        totalPages: 0,
      })

    render(
      <MemoryRouter initialEntries={['/paper-trading']}>
        <DemoAuthProvider>
          <NotificationsProvider createWebSocketClient={() => ({
            connect: vi.fn(),
            disconnect: vi.fn(),
            getStatus: () => 'unavailable',
            subscribeToNotifications: vi.fn(),
            sendAck: vi.fn(() => false),
          }) as never}>
            <Topbar tradingMode="paper" onChangeMode={vi.fn()} onOpenMobileMenu={vi.fn()} />
            <Sidebar
              collapsed={false}
              mobileOpen={true}
              onToggleCollapse={vi.fn()}
              onCloseMobile={vi.fn()}
            />
            <Routes>
              <Route path="/paper-trading" element={<PaperTradingPage />} />
            </Routes>
          </NotificationsProvider>
        </DemoAuthProvider>
      </MemoryRouter>,
    )

    await waitFor(() => {
      expect(screen.getByText('Backend offline')).toBeInTheDocument()
    })
    expect(screen.getByText('Live Session')).toBeInTheDocument()

    vi.spyOn(paperTradingApi, 'listSessions').mockResolvedValueOnce({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })

    fireEvent.click(screen.getByRole('button', { name: /Retry/i }))
    await waitFor(() => {
      expect(screen.getByText('Paper Portfolio Not Initialized')).toBeInTheDocument()
    })
  })

  it('connects Strategies, Research, Risk Center, and Audit & Monitoring directly to backend APIs with zero fake data', async () => {
    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [
        {
          externalUuid: 'strat-1',
          ownerUuid: 'user-1',
          ownerUsername: 'trader',
          slug: 'btc-momentum',
          name: 'BTC Momentum Core',
          description: 'Persisted strategy',
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-04T09:00:00Z',
          updatedAtUtc: '2026-12-04T09:00:00Z',
        },
      ],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(researchApi, 'getMyWorkspace').mockResolvedValue({
      workspaceUuid: 'ws-1',
      ownerUsername: 'trader',
      displayName: 'Primary Workspace',
      preferredTimezone: 'Asia/Kolkata',
      totalExperiments: 0,
      queuedCount: 0,
      runningCount: 0,
      completedCount: 0,
      failedCount: 0,
      supportsMultiWorkspace: false,
      createdAtUtc: '2026-12-04T09:00:00Z',
      updatedAtUtc: '2026-12-04T09:00:00Z',
    })
    vi.spyOn(researchApi, 'listExperiments').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(riskApi, 'getActiveConfiguration').mockRejectedValue(
      new ApiClientError({ message: 'No active risk config', status: 404, code: 'NOT_FOUND' }),
    )
    vi.spyOn(riskApi, 'getSimulationDefaults').mockResolvedValue({
      profileCode: 'BALANCED',
      profileName: 'Balanced Defaults',
      riskPerTradePct: '1.00',
      maxLeverage: '3.00',
      dailyLossLimitPct: '3.00',
      emergencyLossLimitPct: '5.00',
      maxPortfolioDrawdownPct: '10.00',
      maxMarginUtilizationPct: '60.00',
      minLiquidationBufferPct: '15.00',
      maxCorrelatedExposurePct: '50.00',
    })
    vi.spyOn(riskApi, 'listEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(riskApi, 'listEmergencyStops').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(portfolioApi, 'listPortfolios').mockResolvedValue({
      items: [],
      page: 0,
      size: 10,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'queryAuditLogs').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'querySecurityEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'getLatestServiceHealth').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'querySystemEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })

    const s = wrapWithProviders(<StrategiesPage />)
    await waitFor(() => {
      expect(screen.getByText('BTC Momentum Core')).toBeInTheDocument()
    })
    s.unmount()

    const res = wrapWithProviders(<ResearchLabPage />)
    await waitFor(() => {
      expect(screen.getByText('No Research Experiments Persisted')).toBeInTheDocument()
    })
    res.unmount()

    const rsk = wrapWithProviders(<RiskCenterPage />)
    await waitFor(() => {
      expect(screen.getByText('UNPERSISTED DEFAULTS')).toBeInTheDocument()
    })
    rsk.unmount()

    wrapWithProviders(<AuditMonitoringPage />)
    await waitFor(() => {
      expect(screen.getByText('No persisted audit logs match this query.')).toBeInTheDocument()
    })
  })
})
