import { fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthContext, type DemoAuthContextValue } from '../../context/demoAuth'
import { BacktestingPage } from '../BacktestingPage'
import { backtestingApi } from '../../services/backtestingApi'
import { strategyApi } from '../../services/strategyApi'
import type { BacktestRunResponse } from '../../types/backendDomain'

function renderWithAuth(authOverrides?: Partial<DemoAuthContextValue>) {
  const defaultValue: DemoAuthContextValue = {
    user: {
      externalUuid: 'u-1',
      username: 'quant_op',
      email: 'quant@algoforge.local',
      displayName: 'Quant Operator',
      preferredTimezone: 'Asia/Kolkata',
      roles: ['OPERATOR'],
      permissions: ['RESEARCH_READ', 'RESEARCH_EXECUTE', 'STRATEGY_READ'],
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
    hasPermission: (p: string) =>
      ['RESEARCH_READ', 'RESEARCH_EXECUTE', 'STRATEGY_READ'].includes(p),
    ...authOverrides,
  }
  return render(
    <MemoryRouter>
      <DemoAuthContext.Provider value={defaultValue}>
        <BacktestingPage />
      </DemoAuthContext.Provider>
    </MemoryRouter>,
  )
}

const SAMPLE_RUN: BacktestRunResponse = {
  runUuid: 'bt-1111-2222-3333-444444444444',
  strategyUuid: 'strat-1',
  strategyVersionUuid: 'ver-1',
  strategyName: 'BTC SMA Cross',
  strategyVersionSemver: '1.0.0',
  strategySpecHash: 'abcdef1234567890abcdef1234567890',
  status: 'COMPLETED',
  degraded: true,
  correlationId: 'corr-1',
  idempotencyKey: null,
  errorMessage: null,
  startedAtUtc: '2026-12-07T09:00:00Z',
  completedAtUtc: '2026-12-07T09:00:02Z',
  createdAtUtc: '2026-12-07T09:00:00Z',
  updatedAtUtc: '2026-12-07T09:00:02Z',
  analyticalOnly: true,
  configuration: {
    timeframe: '1h',
    instruments: ['BTCUSD'],
    startDateUtc: '2026-03-01T00:00:00Z',
    endDateUtc: '2026-03-02T00:00:00Z',
    simulatedStartingEquity: '10000.00',
    settlementCurrency: 'INR',
    runMode: 'FULL',
    executionTiming: 'NEXT_BAR_OPEN',
    sameBarConflictPolicy: 'CONSERVATIVE_STOP_FIRST',
    incompleteDataPolicy: 'MARK_DEGRADED',
    makerFeeBps: '2',
    takerFeeBps: '5',
    slippageBps: '3',
    includeFunding: true,
    riskPerTradePct: '0.5',
    maxDailyLossPct: '2.0',
    emergencyLossPct: '3.0',
    maxDrawdownPct: '8.0',
    maxMarginUtilizationPct: '30.0',
    maxInstrumentExposurePct: '40.0',
    maxBtcEthExposurePct: '60.0',
    maxLeverage: '5',
    strategyVersionSemver: '1.0.0',
    strategySpecHash: 'abcdef1234567890',
  },
  metrics: {
    initialCapital: '10000.00',
    finalEquity: '10420.50',
    grossPnl: '450.00',
    grossProfit: '450.00',
    grossLoss: '0.00',
    totalFees: '18.50',
    totalFunding: '3.00',
    totalSlippage: '8.00',
    netPnl: '420.50',
    netReturnPct: '4.21',
    sharpeRatio: null,
    sortinoRatio: null,
    calmarRatio: null,
    profitFactor: null,
    maxDrawdownPct: '1.15',
    winRatePct: '100.00',
    totalTrades: 1,
    winningTrades: 1,
    losingTrades: 0,
    averageWin: '420.50',
    averageLoss: null,
    payoffRatio: null,
    expectancyPerTrade: '420.50',
    cagrPct: null,
    avgHoldingSeconds: 3600,
    analyticsDetail: {
      warmupBars: 20,
      simulationStartIndex: 19,
      dataQualityFlags: ['MISSING_CANDLE_INTERVALS_SKIPPED'],
      metricNotes: {
        sharpeRatio: 'Requires at least 2 trading days in Asia/Kolkata.',
      },
      dailyPnl: [
        {
          dateIst: '2026-03-01',
          netPnl: '420.50',
          realizedPnl: '450.00',
          fees: '18.50',
          slippage: '8.00',
          funding: '3.00',
          tradesCount: 1,
        },
      ],
      reconciliation: {
        initialCapital: '10000.00',
        finalEquity: '10420.50',
        cashBalance: '10420.50',
        grossPnl: '450.00',
        totalFees: '18.50',
        totalSlippage: '8.00',
        totalFunding: '3.00',
        netPnl: '420.50',
        reconciled: true,
      },
    },
  },
}

describe('BacktestingPage (Phase 16.4.3.6)', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('shows unauthorized banner when RESEARCH_READ is missing', async () => {
    renderWithAuth({ hasPermission: () => false })
    await waitFor(() => {
      expect(screen.getByText(/Research Permission Required/i)).toBeInTheDocument()
    })
  })

  it('renders persisted run metrics, degraded data notice, reconciliation, and trades without candlestick charts', async () => {
    vi.spyOn(backtestingApi, 'listRuns').mockResolvedValue({
      items: [SAMPLE_RUN],
      page: 0,
      size: 25,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(strategyApi, 'listStrategies').mockResolvedValue({
      items: [
        {
          externalUuid: 'strat-1',
          ownerUuid: 'u-1',
          ownerUsername: 'quant_op',
          slug: 'btc-sma',
          name: 'BTC SMA Cross',
          description: 'SMA Cross',
          archived: false,
          archivedAtUtc: null,
          createdAtUtc: '2026-12-01T00:00:00Z',
          updatedAtUtc: '2026-12-01T00:00:00Z',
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
          externalUuid: 'ver-1',
          strategyUuid: 'strat-1',
          parentVersionUuid: null,
          createdByUsername: 'quant_op',
          versionNumber: 1,
          versionSemver: '1.0.0',
          specSha256: 'abcdef',
          dslSpecJson: '{}',
          lifecycleState: 'BACKTESTING',
          immutable: true,
          changeSummary: 'Initial immutable lock',
          parameters: [],
          createdAtUtc: '2026-12-01T00:00:00Z',
          lockedAtUtc: '2026-12-01T00:05:00Z',
          updatedAtUtc: '2026-12-01T00:05:00Z',
        },
      ],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(backtestingApi, 'getTrades').mockResolvedValue({
      items: [
        {
          tradeSeq: 1,
          symbol: 'BTCUSD',
          side: 'LONG',
          contractType: 'PERPETUAL_FUTURES',
          settlementCurrency: 'INR',
          entryTimeUtc: '2026-03-01T02:00:00Z',
          exitTimeUtc: '2026-03-01T03:00:00Z',
          entryPrice: '85000.00',
          exitPrice: '86000.00',
          quantity: '0.45',
          grossPnl: '450.00',
          feeCost: '18.50',
          fundingCost: '3.00',
          slippageCost: '8.00',
          netPnl: '420.50',
          exitReason: 'SIGNAL_EXIT',
        },
      ],
      page: 0,
      size: 200,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(backtestingApi, 'getEquityCurve').mockResolvedValue({
      items: [
        {
          snapshotTimeUtc: '2026-03-01T03:00:00Z',
          equity: '10420.50',
          cashBalance: '10420.50',
          realizedPnl: '420.50',
          unrealizedPnl: '0.00',
          usedMargin: '0.00',
          availableMargin: '10420.50',
          cumulativeNetPnl: '420.50',
          drawdownPct: '0.00',
        },
      ],
      page: 0,
      size: 500,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    vi.spyOn(backtestingApi, 'getRiskEvents').mockResolvedValue({
      items: [],
      page: 0,
      size: 200,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(backtestingApi, 'listWalkForwardRuns').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })

    const createSpy = vi.spyOn(backtestingApi, 'createRun').mockResolvedValue(SAMPLE_RUN)

    renderWithAuth()

    await waitFor(() => {
      expect(screen.getByText(/Persisted Backtest Runs \(1\)/i)).toBeInTheDocument()
    })

    expect(screen.getByText(/Degraded Historical Coverage Notice/i)).toBeInTheDocument()
    expect(screen.getByText(/EXACT MATCH/i)).toBeInTheDocument()
    expect(screen.getByText(/Requires at least 2 trading days in Asia\/Kolkata/i)).toBeInTheDocument()
    expect(screen.getByText(/Cumulative Net P&L Curve/i)).toBeInTheDocument()
    expect(screen.getByText('SIGNAL_EXIT')).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: /Run Hybrid Backtest/i }))
    await waitFor(() => {
      expect(createSpy).toHaveBeenCalledTimes(1)
    })
  })
})
