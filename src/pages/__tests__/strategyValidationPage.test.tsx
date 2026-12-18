import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthContext, type DemoAuthContextValue } from '../../context/demoAuth'
import { StrategyValidationPage } from '../StrategyValidationPage'
import { auditMonitoringApi } from '../../services/auditMonitoringApi'
import { backtestingApi } from '../../services/backtestingApi'
import { portfolioApi } from '../../services/portfolioApi'
import { strategyApi } from '../../services/strategyApi'
import { strategyValidationApi } from '../../services/strategyValidationApi'
import { ApiClientError } from '../../services/apiClient'
import type { QualificationRunResponse } from '../../types/backendDomain'

function renderWithAuth(permissions: string[]) {
  const value: DemoAuthContextValue = {
    user: {
      externalUuid: 'u-val-1',
      username: 'risk_reviewer',
      email: 'reviewer@algoforge.local',
      displayName: 'Risk Reviewer',
      preferredTimezone: 'Asia/Kolkata',
      roles: ['RISK_OFFICER'],
      permissions,
      accountStatus: 'ACTIVE',
      lastLoginAtUtc: '2026-12-07T08:00:00Z',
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
        <StrategyValidationPage />
      </DemoAuthContext.Provider>
    </MemoryRouter>,
  )
}

function makeRun(overrides?: Partial<QualificationRunResponse>): QualificationRunResponse {
  return {
    runUuid: 'val-1111-2222-3333-444444444444',
    strategyUuid: 'strat-1',
    strategyVersionUuid: 'ver-1',
    strategyName: 'BTC Core Momentum',
    strategyVersionSemver: '1.0.0',
    strategySpecHash: 'abcdef1234567890abcdef1234567890abcdef1234567890abcdef1234567890',
    validationStage: 'PAPER_QUALIFICATION',
    overallOutcome: 'INCOMPLETE',
    qualificationStatus: 'PAPER_TRADING_IN_PROGRESS',
    engineVersion: '16.4.3.7-v1',
    correlationId: 'val-corr-1',
    idempotencyKey: null,
    backtestRunUuid: 'bt-1',
    oosBacktestRunUuid: 'bt-2',
    walkForwardRunUuid: 'wf-1',
    paperPortfolioUuid: 'port-1',
    evidenceStartUtc: '2026-10-01T00:00:00Z',
    evidenceEndUtc: '2026-12-07T00:00:00Z',
    expiresAtUtc: null,
    suspendedAtUtc: null,
    suspensionReason: null,
    summaryDetail: 'Paper qualification requires >= 60 calendar days and >= 50 trades.',
    completedAtUtc: null,
    createdAtUtc: '2026-12-07T10:00:00Z',
    updatedAtUtc: '2026-12-07T10:00:00Z',
    liveExecutionAuthorized: false,
    summary: {
      btProfitFactor: '1.85',
      btMaxDrawdownPct: '4.10',
      btExpectancy: '22.50',
      btTotalTrades: 68,
      oosProfitFactor: '1.62',
      oosMaxDrawdownPct: '3.90',
      oosExpectancy: '16.00',
      oosTotalTrades: 24,
      wfStabilityScore: '0.78',
      wfPassedFolds: 3,
      wfTotalFolds: 3,
      paperProgress: {
        requiredDays: 60,
        actualDays: 35,
        requiredTrades: 50,
        actualCompletedTrades: 42,
        profitFactor: '1.70',
        maxDrawdownPct: '2.40',
        expectancyAfterCosts: '18.20',
        reconciledWithLedger: true,
        unresolvedRiskViolations: 0,
        paperPortfolioUuid: 'port-1',
      },
      eligibleForDeploymentReview: false,
    },
    gates: [
      {
        gateCode: 'BT_PROFIT_FACTOR',
        gateName: 'Backtest Profit Factor',
        gateStage: 'HISTORICAL_BACKTEST',
        status: 'PASS',
        observedValue: '1.8500',
        requiredThreshold: '>= 1.5000',
        evidenceSource: 'backtest_runs:bt-1',
        evaluatedAtUtc: '2026-12-07T10:00:00Z',
        detail: 'Profit factor meets minimum threshold.',
      },
      {
        gateCode: 'PAPER_CALENDAR_DAYS',
        gateName: 'Paper Trading Elapsed Calendar Days',
        gateStage: 'PAPER_TRADING',
        status: 'PENDING',
        observedValue: '35 days',
        requiredThreshold: '>= 60 days',
        evidenceSource: 'paper_trading_evidence',
        evaluatedAtUtc: '2026-12-07T10:00:00Z',
        detail: 'Elapsed calendar duration < 60 days.',
      },
    ],
    failures: [],
    transitions: [
      {
        transitionUuid: 'tr-1',
        fromStatus: 'NOT_SUBMITTED',
        toStatus: 'PAPER_TRADING_IN_PROGRESS',
        actorUsername: 'operator_1',
        reason: 'Paper qualification requires >= 60 days',
        evidenceHash: 'deadbeef',
        correlationId: 'val-corr-1',
        transitionedAtUtc: '2026-12-07T10:00:00Z',
      },
    ],
    approvals: [],
    ...overrides,
  }
}

describe('StrategyValidationPage (Phase 16.4.3.7)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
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
      size: 25,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(auditMonitoringApi, 'queryDeploymentAudits').mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(backtestingApi, 'listRuns').mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
  })

  it('shows empty state cleanly when no qualification runs exist and reports API outage honestly', async () => {
    vi.spyOn(strategyValidationApi, 'listRuns')
      .mockResolvedValueOnce({
        items: [],
        page: 0,
        size: 25,
        hasNext: false,
        totalElements: 0,
        totalPages: 0,
      })
      .mockRejectedValueOnce(
        new ApiClientError({ message: 'Backend down', status: 503, code: 'UNAVAILABLE' }),
      )

    renderWithAuth(['RESEARCH_READ'])
    await waitFor(() => {
      expect(screen.getByText(/No qualification evaluations persisted yet/i)).toBeInTheDocument()
    })

    fireEvent.click(screen.getByRole('button', { name: /Refresh/i }))
    await waitFor(() => {
      expect(screen.getByText('Backend down')).toBeInTheDocument()
    })
  })

  it('renders pending 60-day paper gates, failed blockers, and allows independent reviewer approval/rejection', async () => {
    const readyRun = makeRun({
      overallOutcome: 'PASS',
      qualificationStatus: 'READY_FOR_INDEPENDENT_REVIEW',
      summaryDetail: 'All four qualification stages passed.',
      gates: [
        {
          gateCode: 'PAPER_CALENDAR_DAYS',
          gateName: 'Paper Trading Elapsed Calendar Days',
          gateStage: 'PAPER_TRADING',
          status: 'PASS',
          observedValue: '62 days',
          requiredThreshold: '>= 60 days',
          evidenceSource: 'paper_trading_evidence',
          evaluatedAtUtc: '2026-12-07T10:00:00Z',
          detail: '60+ days met.',
        },
        {
          gateCode: 'SAMPLE_FAIL',
          gateName: 'Sample Failed Check',
          gateStage: 'HISTORICAL_BACKTEST',
          status: 'FAIL',
          observedValue: '1.10',
          requiredThreshold: '>= 1.50',
          evidenceSource: 'backtest_runs:bt-1',
          evaluatedAtUtc: '2026-12-07T10:00:00Z',
          detail: 'Example failed gate display.',
        },
      ],
      failures: [
        {
          failureCode: 'BT_PROFIT_FACTOR_LOW',
          severity: 'BLOCKER',
          reasonDetail: 'Profit factor below 1.50.',
          createdAtUtc: '2026-12-07T10:00:00Z',
        },
      ],
    })
    const rejectedRun = makeRun({
      overallOutcome: 'FAIL',
      qualificationStatus: 'REJECTED',
    })

    vi.spyOn(strategyValidationApi, 'listRuns').mockResolvedValue({
      items: [readyRun],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(strategyValidationApi, 'getRun').mockResolvedValue(readyRun)
    vi.spyOn(strategyValidationApi, 'getEvidence').mockResolvedValue({
      items: [],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    const reviewSpy = vi
      .spyOn(strategyValidationApi, 'reviewRun')
      .mockResolvedValue(rejectedRun)

    renderWithAuth(['RESEARCH_READ', 'STRATEGY_VALIDATION_REVIEW'])

    await waitFor(() => {
      expect(screen.getByText(/Forward Paper-Trading Qualification Progress/i)).toBeInTheDocument()
    })

    expect(screen.getByText('35 / 60 days')).toBeInTheDocument()
    expect(screen.getByText('42 / 50 trades')).toBeInTheDocument()
    expect(screen.getByText('BT_PROFIT_FACTOR_LOW')).toBeInTheDocument()
    expect(screen.getByText('FAIL')).toBeInTheDocument()
    expect(screen.getByText(/LIVE TRADING DISABLED/i)).toBeInTheDocument()

    fireEvent.change(screen.getByPlaceholderText(/Mandatory review justification/i), {
      target: { value: 'Drawdown variance unacceptable for allocation' },
    })
    fireEvent.click(screen.getByRole('button', { name: /Reject Qualification/i }))

    await waitFor(() => {
      expect(reviewSpy).toHaveBeenCalledWith(readyRun.runUuid, {
        decision: 'REJECTED',
        twoFactorVerified: false,
        reason: 'Drawdown variance unacceptable for allocation',
      })
    })
  })
})
