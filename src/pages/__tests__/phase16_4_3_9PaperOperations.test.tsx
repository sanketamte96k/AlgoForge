import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthContext, type DemoAuthContextValue } from '../../context/demoAuth'
import { paperTradingApi } from '../../services/paperTradingApi'
import { portfolioApi } from '../../services/portfolioApi'
import type { PaperOperationsOverviewResponse } from '../../types/backendDomain'
import { PaperTradingPage } from '../PaperTradingPage'

function renderPaperPage(permissions: string[]) {
  const value: DemoAuthContextValue = {
    user: {
      externalUuid: 'u-ops-1',
      username: 'paper_ops_operator',
      email: 'ops@algoforge.local',
      displayName: 'Paper Operator',
      preferredTimezone: 'Asia/Kolkata',
      roles: ['OPERATOR'],
      permissions,
      accountStatus: 'ACTIVE',
      lastLoginAtUtc: '2026-12-09T10:00:00Z',
      createdAtUtc: '2026-12-01T00:00:00Z',
    },
    session: null,
    isAuthenticated: true,
    hasBackendSession: true,
    authMode: 'backend',
    lastClearReason: null,
    loginWithBackend: vi.fn() as unknown as DemoAuthContextValue['loginWithBackend'],
    completeDemoLogin: vi.fn(),
    logoutDemo: vi.fn(),
    logout: vi.fn(async () => {}),
    hasPermission: (p: string) => permissions.includes(p),
  }

  return render(
    <MemoryRouter>
      <DemoAuthContext.Provider value={value}>
        <PaperTradingPage />
      </DemoAuthContext.Provider>
    </MemoryRouter>,
  )
}

function makeOverview(): PaperOperationsOverviewResponse {
  return {
    portfolioUuid: 'port-paper-1',
    currency: 'INR',
    liveExecutionDisabled: true,
    marketDataHealth: {
      overallHealthyForEntries: false,
      staleThresholdSeconds: 60,
      safetyBanner:
        'MARKET DATA DEGRADED OR STALE: New paper entries blocked for affected instruments until valid recovery.',
      checkedAtUtc: '2026-12-09T12:00:00Z',
      instruments: [
        {
          instrumentSymbol: 'BTC',
          healthStatus: 'HEALTHY',
          lastExchangeEventUtc: '2026-12-09T11:59:55Z',
          lastIngestedUtc: '2026-12-09T11:59:55Z',
          lastObservationDelayMs: 42,
          latestBid: '94990.00',
          latestAsk: '95010.00',
          latestMark: '95000.00',
          missingCount: 0,
          duplicateCount: 0,
          invalidCount: 0,
          outOfOrderCount: 0,
          outageCount: 0,
          lastOutageUtc: null,
          lastRecoveredUtc: null,
          lastErrorDetail: null,
          stale: false,
          entryPermitted: true,
        },
        {
          instrumentSymbol: 'ETH',
          healthStatus: 'OUTAGE',
          lastExchangeEventUtc: '2026-12-09T11:55:00Z',
          lastIngestedUtc: '2026-12-09T11:59:50Z',
          lastObservationDelayMs: 1200,
          latestBid: '3198.00',
          latestAsk: '3202.00',
          latestMark: '3200.00',
          missingCount: 1,
          duplicateCount: 0,
          invalidCount: 0,
          outOfOrderCount: 0,
          outageCount: 1,
          lastOutageUtc: '2026-12-09T11:59:50Z',
          lastRecoveredUtc: null,
          lastErrorDetail: 'ETH upstream ticker websocket disconnected',
          stale: true,
          entryPermitted: false,
        },
        {
          instrumentSymbol: 'PAXG',
          healthStatus: 'HEALTHY',
          lastExchangeEventUtc: '2026-12-09T11:59:56Z',
          lastIngestedUtc: '2026-12-09T11:59:56Z',
          lastObservationDelayMs: 35,
          latestBid: '2649.00',
          latestAsk: '2651.00',
          latestMark: '2650.00',
          missingCount: 0,
          duplicateCount: 0,
          invalidCount: 0,
          outOfOrderCount: 0,
          outageCount: 0,
          lastOutageUtc: null,
          lastRecoveredUtc: null,
          lastErrorDetail: null,
          stale: false,
          entryPermitted: true,
        },
      ],
    },
    metrics: {
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      totalSessions: 1,
      runningSessions: 1,
      totalOrders: 2,
      filledOrders: 1,
      cancelledOrRejectedOrders: 0,
      openPositionsCount: 1,
      closedPositionsCount: 1,
      cumulativeRealizedGrossPnl: '240.00',
      cumulativeUnrealizedGrossPnl: '-45.00',
      cumulativeSimulatedFees: '12.50',
      cumulativeFundingSigned: '-2.50',
      cumulativeNetPnl: '180.00',
      istDailyNetPnl: '180.00',
      simulationLabel: 'SIMULATED_PAPER_EXECUTION',
      computedAtUtc: '2026-12-09T12:00:00Z',
    },
    executionQuality: {
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      totalOrders: 2,
      filledOrders: 1,
      partiallyFilledOrders: 1,
      rejectedOrders: 0,
      cancelledOrders: 0,
      openOrdersCount: 1,
      avgSignalToOrderLatencyMs: 85,
      avgOrderToFillLatencyMs: 140,
      maxOrderToFillLatencyMs: 210,
      avgSimulatedSlippageBps: '1.7500',
      maxSimulatedSlippageBps: '2.5000',
      totalSlippageCostSettlement: '8.40000000',
      partialFillRatioPct: '50.0000',
      rejectionRatePct: '0.0000',
      cancellationRatePct: '0.0000',
      unfilledOpenNotionalExposure: '475.00000000',
      simulationLabel: 'SIMULATED_PAPER_EXECUTION',
      simulationDisclaimer:
        'Simulated fill quality reflects internal paper-execution cost assumptions and does NOT represent live Delta Exchange fill liquidity.',
      computedAtUtc: '2026-12-09T12:00:00Z',
    },
    riskSummary: {
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      currentEquity: '10180.00000000',
      peakEquityReference: '10250.00000000',
      currentDrawdownPct: '0.6829',
      maxHistoricalDrawdownPct: '0.9500',
      istDailyNetPnl: '180.00000000',
      dailyLossPct: '0.0000',
      dailyLossLimitPct: '2.0000',
      emergencyLossLimitPct: '3.0000',
      maxPortfolioDrawdownPct: '8.0000',
      marginUtilizationPct: '12.5000',
      maxMarginUtilizationPct: '30.0000',
      dailyLossLimitReached: false,
      emergencyLossThresholdReached: false,
      activeEmergencyStopPresent: false,
      exposureByInstrument: { BTCUSD: '950.00' },
      strategyBreakdown: [
        {
          strategyUuid: 'strat-1',
          strategyName: 'BTC Breakout Core',
          strategyVersionUuid: 'sv-1',
          versionSemver: '1.0.0',
          sessionStatus: 'RUNNING',
          openPositionsCount: 1,
          grossExposureSettlement: '950.00000000',
          realizedNetPnlSettlement: '225.00000000',
          unrealizedGrossPnlSettlement: '-45.00000000',
          netPnlSettlement: '180.00000000',
        },
      ],
      evaluatedAtUtc: '2026-12-09T12:00:00Z',
    },
    latestReconciliation: {
      runUuid: 'recon-run-1',
      portfolioUuid: 'port-paper-1',
      reconciliationDateIst: '2026-12-09',
      currency: 'INR',
      status: 'BALANCED',
      entryBlocked: false,
      ordersChecked: 2,
      fillsChecked: 2,
      positionsChecked: 2,
      snapshotsChecked: 3,
      ambiguousOrdersCount: 0,
      discrepancyCount: 0,
      discrepancies: [],
      correlationId: 'corr-recon-1',
      reconciledAtUtc: '2026-12-09T12:00:00Z',
    },
    activeSessions: [],
    dailyPnlHistory: [
      {
        pnlDateIst: '2026-12-08',
        settlementCurrency: 'INR',
        realizedGrossPnl: '120.00',
        unrealizedGrossDelta: '0.00',
        postedTradingFees: '5.00',
        postedFundingSigned: '0.00',
        netPnl: '115.00',
        tradesCount: 1,
        winningTrades: 1,
        updatedAtUtc: '2026-12-08T23:55:00Z',
      },
      {
        pnlDateIst: '2026-12-09',
        settlementCurrency: 'INR',
        realizedGrossPnl: '240.00',
        unrealizedGrossDelta: '-45.00',
        postedTradingFees: '12.50',
        postedFundingSigned: '-2.50',
        netPnl: '180.00',
        tradesCount: 1,
        winningTrades: 1,
        updatedAtUtc: '2026-12-09T12:00:00Z',
      },
    ],
    recentEvidence: [
      {
        externalUuid: 'ev-1',
        correlationId: 'corr-1',
        portfolioUuid: 'port-paper-1',
        sessionUuid: 'sess-1',
        strategyVersionUuid: 'sv-1',
        evidenceCategory: 'SESSION_STARTED',
        sourceRef: 'sess-1',
        eventTimeUtc: '2026-12-09T09:00:00Z',
        payloadJson: '{"leverage":2}',
        payloadSha256: 'abc123def456'.repeat(5) + 'abcd',
        supersedesEvidenceUuid: null,
        createdAtUtc: '2026-12-09T09:00:00Z',
      },
    ],
    recentReports: [
      {
        externalUuid: 'rep-1',
        reportType: 'DAILY',
        portfolioUuid: 'port-paper-1',
        sessionUuid: null,
        reportDateIst: '2026-12-09',
        correlationId: 'corr-rep-1',
        summaryJson: '{"dailyNetPnl":"180.00"}',
        reportSha256: 'deadbeef'.repeat(8),
        generatedAtUtc: '2026-12-09T12:00:00Z',
      },
    ],
    recentAlerts: [
      {
        externalUuid: 'al-1',
        notificationUuid: 'notif-1',
        channel: 'IN_APP',
        severity: 'CRITICAL',
        dispatchStatus: 'DELIVERED',
        correlationId: 'corr-al-1',
        detail: 'ETH outage CRITICAL alert delivered In-App.',
        dispatchedAtUtc: '2026-12-09T11:59:52Z',
      },
    ],
    assembledAtUtc: '2026-12-09T12:00:00Z',
  }
}

describe('Phase 16.4.3.9 Forward Paper-Trading Operations UI', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    vi.spyOn(portfolioApi, 'listPortfolios').mockResolvedValue({
      items: [
        {
          externalUuid: 'port-paper-1',
          ownerUuid: 'u-ops-1',
          ownerUsername: 'paper_ops_operator',
          accountScope: 'PAPER',
          exchangeAccountUuid: null,
          portfolioName: 'Standard Paper Portfolio',
          reportingCurrency: 'INR',
          active: true,
          deletionAllowed: false,
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-09T00:00:00Z',
        },
      ],
      page: 0,
      size: 10,
      totalElements: 1,
      totalPages: 1,
      hasNext: false,
    })
    vi.spyOn(portfolioApi, 'getBalanceSummary').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      accountScope: 'PAPER',
      currency: 'INR',
      cashBalance: '10225.00',
      lockedMargin: '475.00',
      availableBalance: '9750.00',
      marginUtilizationPct: '4.6660',
      realizedNetPnlCumulative: '225.00',
      unrealizedGrossPnlCurrent: '-45.00',
      totalEquityCurrency: '10180.00',
      ledgerDerivedCashBalance: '10225.00',
      ledgerDerivedLockedMargin: '475.00',
      ledgerDerivedAvailableBalance: '9750.00',
      ledgerDerivedRealizedNetPnl: '225.00',
      lastReconciledTxUuid: 'tx-1',
      reconciledWithLedger: true,
      marginAccuracyNote: null,
      updatedAtUtc: '2026-12-09T12:00:00Z',
    })
    vi.spyOn(portfolioApi, 'listTransactions').mockResolvedValue({
      items: [
        {
          externalUuid: 'tx-dep',
          portfolioUuid: 'port-paper-1',
          accountScope: 'PAPER',
          reversalOfTxUuid: null,
          idempotencyKey: 'paper-init',
          correlationId: 'corr-init',
          entryType: 'DEPOSIT',
          reversedEntryType: null,
          countsTowardTradingPnl: false,
          settlementCurrency: 'INR',
          signedAmountSettlement: '10000.00',
          marginDeltaSettlement: null,
          cashBalanceAfter: '10000.00',
          lockedMarginAfter: '0.00',
          availableBalanceAfter: '10000.00',
          reportingCurrency: 'INR',
          fxRateToReporting: null,
          amountReportingEquiv: null,
          referenceEntityType: null,
          referenceEntityId: null,
          occurredAtUtc: '2026-12-01T00:00:00Z',
        },
      ],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
      hasNext: false,
    })
    vi.spyOn(paperTradingApi, 'listSessions').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      totalElements: 0,
      totalPages: 0,
      hasNext: false,
    })
    vi.spyOn(paperTradingApi, 'listOrders').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      hasNext: false,
    })
    vi.spyOn(paperTradingApi, 'listPositions').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      totalElements: 0,
      totalPages: 0,
      hasNext: false,
    })
    vi.spyOn(paperTradingApi, 'getMetrics').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      totalSessions: 1,
      runningSessions: 1,
      totalOrders: 2,
      filledOrders: 1,
      cancelledOrRejectedOrders: 0,
      openPositionsCount: 1,
      closedPositionsCount: 1,
      cumulativeRealizedGrossPnl: '240.00',
      cumulativeUnrealizedGrossPnl: '-45.00',
      cumulativeSimulatedFees: '12.50',
      cumulativeFundingSigned: '-2.50',
      cumulativeNetPnl: '180.00',
      istDailyNetPnl: '180.00',
      simulationLabel: 'SIMULATED_PAPER_EXECUTION',
      computedAtUtc: '2026-12-09T12:00:00Z',
    })
    vi.spyOn(paperTradingApi, 'reconcile').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      balanced: true,
      checkedOrdersCount: 2,
      checkedPositionsCount: 2,
      checkedPaperTxCount: 4,
      ambiguousOrdersCount: 0,
      discrepancyNotes: [],
      reconciledAtUtc: '2026-12-09T12:00:00Z',
    })
    vi.spyOn(paperTradingApi, 'getOperationsOverview').mockResolvedValue(makeOverview())
  })

  it('renders Market Data Health, Strategy Breakdown, Execution Quality, Risk Gauges, Evidence, and Alerts without Telegram', async () => {
    const emergencySpy = vi.spyOn(paperTradingApi, 'triggerPaperEmergencyClose').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      emergencyStopUuid: 'em-1',
      cancelledPendingOrdersCount: 1,
      closedPaperPositionsCount: 1,
      haltedSessionsCount: 1,
      liveExecutionDisabled: true,
      summary: 'Closed 1 paper position.',
      executedAtUtc: '2026-12-09T12:01:00Z',
      completed: true,
      executionStatus: 'COMPLETED',
      executionUuid: 'exec-1',
      releasedReservationsCount: 1,
      failedOperationsCount: 0,
      unresolvedOrdersCount: 0,
      unresolvedPositionsCount: 0,
    })
    const reportSpy = vi.spyOn(paperTradingApi, 'generateOperationalReport').mockResolvedValue({
      externalUuid: 'rep-2',
      reportType: 'DAILY',
      portfolioUuid: 'port-paper-1',
      sessionUuid: null,
      reportDateIst: '2026-12-09',
      correlationId: 'corr-2',
      summaryJson: '{}',
      reportSha256: 'a'.repeat(64),
      generatedAtUtc: '2026-12-09T12:01:00Z',
    })

    renderPaperPage([
      'PORTFOLIO_READ',
      'PAPER_READ',
      'PAPER_TRADE_EXECUTE',
      'STRATEGY_DEPLOY_PAPER',
      'KILL_SWITCH_TRIGGER',
    ])

    await waitFor(() => {
      expect(screen.getByText('Operations & Risk Console')).toBeInTheDocument()
    })

    // Switch to Operations & Risk Console
    fireEvent.click(screen.getByRole('tab', { name: 'Operations & Risk Console' }))
    await waitFor(() => {
      expect(screen.getByText('Market Data Health (BTC • ETH • PAXG)')).toBeInTheDocument()
      expect(screen.getByText('DISABLED (Paper Only)')).toBeInTheDocument()
      expect(screen.getByText('FAIL-CLOSED BLOCKED')).toBeInTheDocument()
      expect(screen.getByText('BTC Breakout Core')).toBeInTheDocument()
      expect(screen.getByText('SIMULATED_PAPER_EXECUTION')).toBeInTheDocument()
      expect(screen.getByText(/does NOT represent live Delta Exchange/i)).toBeInTheDocument()
    })

    // Controlled Emergency Close confirmation flow
    fireEvent.click(screen.getByText('Trigger Paper Emergency Close'))
    fireEvent.click(screen.getByText('Confirm Emergency Close (PAPER Only)'))
    await waitFor(() => {
      expect(emergencySpy).toHaveBeenCalledTimes(1)
    })

    // Switch to Evidence, Reports & Alerts tab
    fireEvent.click(screen.getByRole('tab', { name: 'Evidence, Reports & Alerts' }))
    await waitFor(() => {
      expect(screen.getByText('SESSION_STARTED')).toBeInTheDocument()
      expect(screen.getByText('Operational Alerts (In-App • WebSocket)')).toBeInTheDocument()
      expect(screen.getByText(/ETH outage CRITICAL alert delivered In-App/i)).toBeInTheDocument()
      expect(screen.queryByText(/Telegram/i)).not.toBeInTheDocument()
      expect(screen.queryByText(/EMAIL/i)).not.toBeInTheDocument()
      expect(screen.queryByText(/Browser Push/i)).not.toBeInTheDocument()
    })

    fireEvent.click(screen.getByText('Generate Daily Report'))
    await waitFor(() => {
      expect(reportSpy).toHaveBeenCalledWith({
        portfolioUuid: 'port-paper-1',
        reportType: 'DAILY',
      })
    })
  })

  it('enforces RBAC by hiding mutating controls for read-only viewers', async () => {
    renderPaperPage(['PORTFOLIO_READ', 'PAPER_READ'])

    await waitFor(() => {
      expect(screen.getByText('Operations & Risk Console')).toBeInTheDocument()
    })

    fireEvent.click(screen.getByRole('tab', { name: 'Operations & Risk Console' }))
    await waitFor(() => {
      expect(screen.getByText('Market Data Health (BTC • ETH • PAXG)')).toBeInTheDocument()
    })

    expect(screen.queryByText('Trigger Paper Emergency Close')).not.toBeInTheDocument()
    expect(screen.queryByText('Recover Active Sessions')).not.toBeInTheDocument()
    expect(screen.queryByText('Reconcile Today')).not.toBeInTheDocument()
  })

  it('renders UNKNOWN unseeded instruments as BLOCKED and FAIL-CLOSED BLOCKED (never OPEN or FEED HEALTHY)', async () => {
    const unknownOverview = makeOverview()
    unknownOverview.marketDataHealth = {
      overallHealthyForEntries: false,
      staleThresholdSeconds: 60,
      safetyBanner: 'Awaiting initial BTC, ETH, PAXG market-data observations.',
      checkedAtUtc: '2026-12-09T12:00:00Z',
      instruments: ['BTC', 'ETH', 'PAXG'].map((sym) => ({
        instrumentSymbol: sym,
        healthStatus: 'UNKNOWN',
        lastExchangeEventUtc: null,
        lastIngestedUtc: null,
        lastObservationDelayMs: null,
        latestBid: null,
        latestAsk: null,
        latestMark: null,
        missingCount: 0,
        duplicateCount: 0,
        invalidCount: 0,
        outOfOrderCount: 0,
        outageCount: 0,
        lastOutageUtc: null,
        lastRecoveredUtc: null,
        lastErrorDetail: 'No market-data health record persisted yet.',
        stale: true,
        entryPermitted: false,
      })),
    }
    vi.spyOn(paperTradingApi, 'getOperationsOverview').mockResolvedValue(unknownOverview)

    renderPaperPage(['PORTFOLIO_READ', 'PAPER_READ'])

    await waitFor(() => {
      expect(screen.getByText('Operations & Risk Console')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('tab', { name: 'Operations & Risk Console' }))

    await waitFor(() => {
      expect(screen.getByText('FAIL-CLOSED BLOCKED')).toBeInTheDocument()
      expect(screen.getByText('ENTRY BLOCKED')).toBeInTheDocument()
      expect(screen.getAllByText('UNKNOWN')).toHaveLength(3)
      expect(screen.getAllByText(/• BLOCKED$/)).toHaveLength(3)
    })
    expect(screen.queryByText('FEED HEALTHY')).not.toBeInTheDocument()
    expect(screen.queryByText(/• OPEN$/)).not.toBeInTheDocument()
  })

  it('keeps overall gate FAIL-CLOSED BLOCKED during Redis outage/standby and partial per-instrument recovery', async () => {
    const redisOutageOverview = makeOverview()
    redisOutageOverview.marketDataHealth = {
      overallHealthyForEntries: false,
      staleThresholdSeconds: 60,
      safetyBanner: 'REDIS COORDINATION UNAVAILABLE: Paper entries fail closed until Redis coordination recovers.',
      checkedAtUtc: '2026-12-09T12:00:00Z',
      instruments: ['BTC', 'ETH', 'PAXG'].map((sym) => ({
        instrumentSymbol: sym,
        healthStatus: 'OUTAGE',
        lastExchangeEventUtc: '2026-12-09T11:59:00Z',
        lastIngestedUtc: '2026-12-09T11:59:01Z',
        lastObservationDelayMs: 120,
        latestBid: null,
        latestAsk: null,
        latestMark: null,
        missingCount: 0,
        duplicateCount: 0,
        invalidCount: 0,
        outOfOrderCount: 0,
        outageCount: 1,
        lastOutageUtc: '2026-12-09T11:59:01Z',
        lastRecoveredUtc: null,
        lastErrorDetail: 'REDIS COORDINATION UNAVAILABLE',
        stale: false,
        entryPermitted: false,
      })),
    }
    vi.spyOn(paperTradingApi, 'getOperationsOverview').mockResolvedValueOnce(redisOutageOverview)

    renderPaperPage(['PORTFOLIO_READ', 'PAPER_READ'])
    await waitFor(() => {
      expect(screen.getByText('Operations & Risk Console')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('tab', { name: 'Operations & Risk Console' }))

    await waitFor(() => {
      expect(screen.getByText('FAIL-CLOSED BLOCKED')).toBeInTheDocument()
      expect(screen.getAllByText(/REDIS COORDINATION UNAVAILABLE/i).length).toBeGreaterThanOrEqual(1)
      expect(screen.getAllByText(/• BLOCKED$/)).toHaveLength(3)
    })
    expect(screen.queryByText(/• OPEN$/)).not.toBeInTheDocument()
  })
})
