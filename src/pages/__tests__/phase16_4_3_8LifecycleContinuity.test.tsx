import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthContext, type DemoAuthContextValue } from '../../context/demoAuth'
import { PaperTradingPage } from '../PaperTradingPage'
import { StrategiesPage } from '../StrategiesPage'
import { StrategyValidationPage } from '../StrategyValidationPage'
import { ApiClientError } from '../../services/apiClient'
import { auditMonitoringApi } from '../../services/auditMonitoringApi'
import { backtestingApi } from '../../services/backtestingApi'
import { paperTradingApi } from '../../services/paperTradingApi'
import { portfolioApi } from '../../services/portfolioApi'
import { riskApi } from '../../services/riskApi'
import { strategyApi } from '../../services/strategyApi'
import { strategyValidationApi } from '../../services/strategyValidationApi'
import type { QualificationRunResponse } from '../../types/backendDomain'

function renderPage(ui: React.ReactNode, permissions: string[]) {
  const value: DemoAuthContextValue = {
    user: {
      externalUuid: 'u-e2e-1',
      username: 'quant_trader',
      email: 'quant@algoforge.local',
      displayName: 'Quant Trader',
      preferredTimezone: 'Asia/Kolkata',
      roles: ['OPERATOR'],
      permissions,
      accountStatus: 'ACTIVE',
      lastLoginAtUtc: '2026-12-09T06:00:00Z',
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
      <DemoAuthContext.Provider value={value}>{ui}</DemoAuthContext.Provider>
    </MemoryRouter>,
  )
}

function makeQualificationRun(overrides?: Partial<QualificationRunResponse>): QualificationRunResponse {
  return {
    runUuid: 'val-e2e-1111-2222-3333-444444444444',
    strategyUuid: 'strat-e2e-1',
    strategyVersionUuid: 'ver-e2e-1',
    strategyName: 'BTC Trend Core',
    strategyVersionSemver: '1.0.0',
    strategySpecHash: 'a'.repeat(64),
    validationStage: 'PAPER_QUALIFICATION',
    overallOutcome: 'INCOMPLETE',
    qualificationStatus: 'PAPER_TRADING_IN_PROGRESS',
    engineVersion: '16.4.3.7-v1',
    correlationId: 'corr-e2e-1',
    idempotencyKey: null,
    backtestRunUuid: 'bt-1',
    oosBacktestRunUuid: 'bt-2',
    walkForwardRunUuid: 'wf-1',
    paperPortfolioUuid: 'port-paper-1',
    evidenceStartUtc: '2026-11-01T00:00:00Z',
    evidenceEndUtc: '2026-12-09T00:00:00Z',
    expiresAtUtc: null,
    suspendedAtUtc: null,
    suspensionReason: null,
    summaryDetail: 'Paper qualification requires >= 60 elapsed calendar days and >= 50 completed trades.',
    completedAtUtc: null,
    createdAtUtc: '2026-12-09T06:00:00Z',
    updatedAtUtc: '2026-12-09T06:00:00Z',
    liveExecutionAuthorized: false,
    summary: {
      btProfitFactor: '1.85',
      btMaxDrawdownPct: '4.10',
      btExpectancy: '20.00',
      btTotalTrades: 60,
      oosProfitFactor: '1.70',
      oosMaxDrawdownPct: '3.20',
      oosExpectancy: '14.00',
      oosTotalTrades: 20,
      wfStabilityScore: '0.78',
      wfPassedFolds: 3,
      wfTotalFolds: 3,
      paperProgress: {
        requiredDays: 60,
        actualDays: 22,
        requiredTrades: 50,
        actualCompletedTrades: 19,
        profitFactor: null,
        maxDrawdownPct: '1.50',
        expectancyAfterCosts: '12.50',
        reconciledWithLedger: true,
        unresolvedRiskViolations: 0,
        paperPortfolioUuid: 'port-paper-1',
      },
      eligibleForDeploymentReview: false,
    },
    gates: [],
    failures: [],
    transitions: [],
    approvals: [],
    ...overrides,
  }
}

describe('Phase 16.4.3.8 E2E Lifecycle Continuity UI', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('displays persisted qualification progress and advances VALIDATION -> PAPER_TRADING with double-submit protection', async () => {
    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [
        {
          externalUuid: 'strat-e2e-1',
          ownerUuid: 'u-e2e-1',
          ownerUsername: 'quant_trader',
          slug: 'btc-trend-core',
          name: 'BTC Trend Core',
          description: 'Trend strategy',
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-09T00:00:00Z',
        },
      ],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })

    const listVersionsSpy = vi
      .spyOn(strategyApi, 'listVersions')
      .mockResolvedValueOnce({
        items: [
          {
            externalUuid: 'ver-e2e-1',
            strategyUuid: 'strat-e2e-1',
            parentVersionUuid: null,
            createdByUsername: 'quant_trader',
            versionSemver: '1.0.0',
            versionNumber: 1,
            specSha256: 'a'.repeat(64),
            dslSpecJson: '{"instruments":["BTCUSD"]}',
            lifecycleState: 'VALIDATION',
            immutable: true,
            lockedAtUtc: '2026-12-01T00:05:00Z',
            changeSummary: 'Baseline',
            parameters: [],
            createdAtUtc: '2026-12-01T00:00:00Z',
            updatedAtUtc: '2026-12-09T00:00:00Z',
          },
        ],
        page: 0,
        size: 20,
        hasNext: false,
        totalElements: 1,
        totalPages: 1,
      })
      .mockResolvedValue({
        items: [
          {
            externalUuid: 'ver-e2e-1',
            strategyUuid: 'strat-e2e-1',
            parentVersionUuid: null,
            createdByUsername: 'quant_trader',
            versionSemver: '1.0.0',
            versionNumber: 1,
            specSha256: 'a'.repeat(64),
            dslSpecJson: '{"instruments":["BTCUSD"]}',
            lifecycleState: 'PAPER_TRADING',
            immutable: true,
            lockedAtUtc: '2026-12-01T00:05:00Z',
            changeSummary: 'Baseline',
            parameters: [],
            createdAtUtc: '2026-12-01T00:00:00Z',
            updatedAtUtc: '2026-12-09T01:00:00Z',
          },
        ],
        page: 0,
        size: 20,
        hasNext: false,
        totalElements: 1,
        totalPages: 1,
      })

    vi.spyOn(strategyApi, 'listLifecycleEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })

    vi.spyOn(strategyValidationApi, 'getStrategyStatus').mockResolvedValue({
      strategyUuid: 'strat-e2e-1',
      strategyName: 'BTC Trend Core',
      liveExecutionAuthorized: false,
      runs: [
        makeQualificationRun({
          qualificationStatus: 'PENDING_PAPER_TRADING',
          summary: {
            ...makeQualificationRun().summary!,
            paperProgress: {
              requiredDays: 60,
              actualDays: 0,
              requiredTrades: 50,
              actualCompletedTrades: 0,
              profitFactor: null,
              maxDrawdownPct: '0.00',
              expectancyAfterCosts: null,
              reconciledWithLedger: true,
              unresolvedRiskViolations: 0,
              paperPortfolioUuid: null,
            },
          },
        }),
      ],
    })

    let resolveTransition!: (val: never) => void
    const transitionSpy = vi.spyOn(strategyApi, 'transitionLifecycle').mockImplementation(
      () =>
        new Promise((resolve) => {
          resolveTransition = resolve as (val: never) => void
        }),
    )

    renderPage(<StrategiesPage />, [
      'STRATEGY_READ',
      'STRATEGY_WRITE',
      'RESEARCH_READ',
      'STRATEGY_DEPLOY_PAPER',
    ])

    await waitFor(() => {
      expect(screen.getByText('BTC Trend Core')).toBeInTheDocument()
    })

    fireEvent.click(screen.getByText('BTC Trend Core'))

    await waitFor(() => {
      expect(screen.getByText(/PENDING_PAPER_TRADING · 0\/60d · 0\/50 trades/i)).toBeInTheDocument()
    })

    const deployBtn = screen.getByRole('button', { name: /Deploy to PAPER_TRADING/i })
    fireEvent.click(deployBtn)
    // Duplicate click while request is pending must NOT fire a second API call
    fireEvent.click(deployBtn)
    expect(transitionSpy).toHaveBeenCalledTimes(1)

    resolveTransition({
      externalUuid: 'ver-e2e-1',
      strategyUuid: 'strat-e2e-1',
      parentVersionUuid: null,
      createdByUsername: 'quant_trader',
      versionSemver: '1.0.0',
      versionNumber: 1,
      specSha256: 'a'.repeat(64),
      dslSpecJson: '{"instruments":["BTCUSD"]}',
      lifecycleState: 'PAPER_TRADING',
      immutable: true,
      lockedAtUtc: '2026-12-01T00:05:00Z',
      changeSummary: 'Baseline',
      parameters: [],
      createdAtUtc: '2026-12-01T00:00:00Z',
      updatedAtUtc: '2026-12-09T01:00:00Z',
    } as never)

    await waitFor(() => {
      expect(screen.getByText(/Version v1.0.0 transitioned to PAPER_TRADING/i)).toBeInTheDocument()
    })
    expect(listVersionsSpy).toHaveBeenCalledTimes(2)
  })

  it('launches a paper session in PaperTradingPage from eligible PAPER_TRADING versions and active risk config', async () => {
    vi.spyOn(portfolioApi, 'listPortfolios').mockResolvedValue({
      items: [
        {
          externalUuid: 'port-paper-1',
          ownerUuid: 'u-e2e-1',
          ownerUsername: 'quant_trader',
          portfolioName: 'Standard Paper Vault',
          accountScope: 'PAPER',
          reportingCurrency: 'INR',
          active: true,
          deletionAllowed: false,
          exchangeAccountUuid: null,
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-01T00:00:00Z',
        },
      ],
      page: 0,
      size: 10,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(portfolioApi, 'getBalanceSummary').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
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
      updatedAtUtc: '2026-12-09T06:00:00Z',
    })
    vi.spyOn(portfolioApi, 'listTransactions').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(paperTradingApi, 'listSessions').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(paperTradingApi, 'listOrders').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(paperTradingApi, 'listPositions').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(paperTradingApi, 'getMetrics').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      totalSessions: 0,
      runningSessions: 0,
      totalOrders: 0,
      filledOrders: 0,
      cancelledOrRejectedOrders: 0,
      openPositionsCount: 0,
      closedPositionsCount: 0,
      cumulativeRealizedGrossPnl: '0.00',
      cumulativeUnrealizedGrossPnl: '0.00',
      cumulativeSimulatedFees: '0.00',
      cumulativeFundingSigned: '0.00',
      cumulativeNetPnl: '0.00',
      istDailyNetPnl: '0.00',
      simulationLabel: 'SIMULATED_PAPER_EXECUTION',
      computedAtUtc: '2026-12-09T06:00:00Z',
    })
    vi.spyOn(paperTradingApi, 'reconcile').mockResolvedValue({
      portfolioUuid: 'port-paper-1',
      currency: 'INR',
      balanced: true,
      checkedOrdersCount: 0,
      checkedPositionsCount: 0,
      checkedPaperTxCount: 0,
      ambiguousOrdersCount: 0,
      discrepancyNotes: [],
      reconciledAtUtc: '2026-12-09T06:00:00Z',
    })
    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [
        {
          externalUuid: 'strat-e2e-1',
          ownerUuid: 'u-e2e-1',
          ownerUsername: 'quant_trader',
          slug: 'btc-trend-core',
          name: 'BTC Trend Core',
          description: null,
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-09T00:00:00Z',
        },
      ],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(strategyApi, 'listVersions').mockResolvedValue({
      items: [
        {
          externalUuid: 'ver-e2e-1',
          strategyUuid: 'strat-e2e-1',
          parentVersionUuid: null,
          createdByUsername: 'quant_trader',
          versionSemver: '1.0.0',
          versionNumber: 1,
          specSha256: 'a'.repeat(64),
          dslSpecJson: '{}',
          lifecycleState: 'PAPER_TRADING',
          immutable: true,
          lockedAtUtc: '2026-12-01T00:05:00Z',
          changeSummary: null,
          parameters: [],
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-09T00:00:00Z',
        },
      ],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(riskApi, 'getActiveConfiguration').mockResolvedValue({
      externalUuid: 'rc-paper-1',
      profileUuid: 'rp-paper-1',
      profileCode: 'PAPER_SIM_DEFAULT',
      profileName: 'Paper Sim Defaults',
      ownerUuid: 'u-e2e-1',
      ownerUsername: 'quant_trader',
      tradingMode: 'PAPER',
      configVersion: 1,
      active: true,
      tradingDayTimezone: 'Asia/Kolkata',
      dailyCutoffLocalTime: '00:00:00',
      riskPerTradePct: '0.5000',
      maxLeverage: '5.0000',
      dynamicLeverageEnabled: false,
      dailyLossLimitPct: '2.0000',
      emergencyLossLimitPct: '3.0000',
      maxPortfolioDrawdownPct: '8.0000',
      maxMarginUtilizationPct: '30.0000',
      minLiquidationBufferPct: '15.0000',
      correlationThreshold: null,
      maxCorrelatedExposurePct: '60.0000',
      policyDiscrepancies: [],
      createdAtUtc: '2026-12-01T00:00:00Z',
      updatedAtUtc: '2026-12-01T00:00:00Z',
    })
    const startSessionSpy = vi.spyOn(paperTradingApi, 'startSession').mockResolvedValue({
      externalUuid: 'sess-e2e-1',
      portfolioUuid: 'port-paper-1',
      strategyVersionUuid: 'ver-e2e-1',
      riskConfigurationUuid: 'rc-paper-1',
      sessionStatus: 'RUNNING',
      leverage: '2.0000',
      riskPerTradePct: '0.5000',
      startedAtUtc: '2026-12-09T06:00:00Z',
      stoppedAtUtc: null,
      updatedAtUtc: '2026-12-09T06:00:00Z',
    })

    renderPage(<PaperTradingPage />, [
      'PORTFOLIO_READ',
      'PAPER_TRADE_EXECUTE',
      'STRATEGY_DEPLOY_PAPER',
    ])

    await waitFor(() => {
      expect(screen.getByRole('tab', { name: /Paper Sessions/i })).toBeInTheDocument()
    })

    fireEvent.click(screen.getByRole('tab', { name: /Paper Sessions/i }))
    fireEvent.click(screen.getByRole('button', { name: /Start Paper Session/i }))

    await waitFor(() => {
      expect(screen.getByText(/Launch Forward Paper-Trading Session/i)).toBeInTheDocument()
    })

    fireEvent.click(screen.getByRole('button', { name: /Confirm Start Session/i }))

    await waitFor(() => {
      expect(startSessionSpy).toHaveBeenCalledWith({
        portfolioUuid: 'port-paper-1',
        strategyVersionUuid: 'ver-e2e-1',
        riskConfigurationUuid: 'rc-paper-1',
        leverage: '2.0000',
        riskPerTradePct: '0.5000',
      })
    })
  })

  it('displays exact persisted remaining days/trades and handles backend outage on StrategyValidationPage', async () => {
    const run = makeQualificationRun()
    vi.spyOn(strategyValidationApi, 'listRuns').mockResolvedValue({
      items: [run],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(strategyValidationApi, 'getRun').mockResolvedValue(run)
    vi.spyOn(strategyValidationApi, 'getEvidence').mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [],
      page: 0,
      size: 50,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(portfolioApi, 'listPortfolios').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'queryDeploymentAudits').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(backtestingApi, 'listRuns').mockRejectedValue(
      new ApiClientError({ message: 'Backtesting unreachable', status: 503, code: 'QUANT_ENGINE_UNAVAILABLE' }),
    )

    renderPage(<StrategyValidationPage />, ['RESEARCH_READ', 'STRATEGY_READ'])

    await waitFor(() => {
      expect(screen.getByText('22 / 60 days')).toBeInTheDocument()
    })

    expect(screen.getByText('38 calendar days remaining')).toBeInTheDocument()
    expect(screen.getByText('19 / 50 trades')).toBeInTheDocument()
    expect(screen.getByText('31 completed trades remaining')).toBeInTheDocument()
    expect(screen.getByText('Ledger: BALANCED')).toBeInTheDocument()
    expect(screen.getByText('Critical Risk Violations: 0')).toBeInTheDocument()
  })
})
