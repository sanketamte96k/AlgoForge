import { Activity, Info, Layers, TrendingUp, Wallet } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { NetPnlChart, type NetPnlPoint } from '../components/NetPnlChart'
import { PageHeader } from '../components/PageHeader'
import { MonthlyPnlHeatmap } from '../components/overview/MonthlyPnlHeatmap'
import { PortfolioBreakdownCard } from '../components/overview/PortfolioBreakdownCard'
import { useDemoAuth } from '../context/demoAuth'
import { portfolioApi, STANDARD_PAPER_INITIAL_CAPITAL_INR } from '../services/portfolioApi'
import { strategyApi } from '../services/strategyApi'
import type {
  AssetAllocationResponse,
  DailyPnlResponse,
  PortfolioBalanceSummaryResponse,
  PortfolioPositionSummaryResponse,
  PortfolioResponse,
  PortfolioTransactionResponse,
  StrategyResponse,
} from '../types/backendDomain'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  formatNotificationTimestampIst,
  isDecimalNegative,
  isDecimalPositive,
  sumDecimalValues,
  toChartNumber,
} from '../utils/formatters'

function getTodayIstIsoDate(): string {
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Kolkata',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(new Date())
}

function toIstDateKey(isoUtc: string): string | null {
  const date = new Date(isoUtc)
  if (Number.isNaN(date.getTime())) {
    return null
  }
  return new Intl.DateTimeFormat('en-CA', {
    timeZone: 'Asia/Kolkata',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
  }).format(date)
}

export function OverviewPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canReadPortfolio = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canReadStrategies = hasBackendSession && hasPermission('STRATEGY_READ')
  const canInitPaper = hasBackendSession && hasPermission('PAPER_TRADE_EXECUTE')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [isInitializingPaper, setIsInitializingPaper] = useState(false)
  const [actionError, setActionError] = useState<string | null>(null)

  const [portfolio, setPortfolio] = useState<PortfolioResponse | null>(null)
  const [balance, setBalance] = useState<PortfolioBalanceSummaryResponse | null>(null)
  const [positions, setPositions] = useState<PortfolioPositionSummaryResponse[]>([])
  const [allocations, setAllocations] = useState<AssetAllocationResponse[]>([])
  const [transactions, setTransactions] = useState<PortfolioTransactionResponse[]>([])
  const [dailyPnlHistory, setDailyPnlHistory] = useState<DailyPnlResponse[]>([])
  const [strategies, setStrategies] = useState<StrategyResponse[]>([])

  const requestSeqRef = useRef(0)

  const loadOverview = useCallback(async () => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage(
        'Sign in with a backend account to view persisted portfolio balances, positions, and daily Net P&L.',
      )
      return
    }
    if (!canReadPortfolio) {
      setViewState('unauthorized')
      setErrorMessage('Missing PORTFOLIO_READ permission required for Overview telemetry.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setActionError(null)

    try {
      const [portfolioPage, strategyPage] = await Promise.all([
        portfolioApi.listPortfolios({ scope: 'PAPER', page: 0, size: 10 }),
        canReadStrategies
          ? strategyApi.listStrategies({ page: 0, size: 50 })
          : Promise.resolve({
              items: [],
              page: 0,
              size: 50,
              hasNext: false,
              totalElements: 0,
              totalPages: 0,
            }),
      ])

      if (seq !== requestSeqRef.current) return

      setStrategies(strategyPage.items)
      const activePortfolio =
        portfolioPage.items.find((p) => p.active) ?? portfolioPage.items[0] ?? null
      setPortfolio(activePortfolio)

      if (!activePortfolio) {
        setBalance(null)
        setPositions([])
        setAllocations([])
        setTransactions([])
        setDailyPnlHistory([])
        setViewState('empty')
        setErrorMessage('No persisted PAPER portfolio exists yet for your account.')
        return
      }

      const [bal, posPage, allocPage, txPage] = await Promise.all([
        portfolioApi.getBalanceSummary(
          activePortfolio.externalUuid,
          activePortfolio.reportingCurrency,
        ),
        portfolioApi.listPositions(activePortfolio.externalUuid, {
          expectedScope: 'PAPER',
          openOnly: true,
          page: 0,
          size: 50,
        }),
        portfolioApi.listAllocations(activePortfolio.externalUuid, { page: 0, size: 20 }),
        portfolioApi.listTransactions(activePortfolio.externalUuid, {
          currency: activePortfolio.reportingCurrency,
          page: 0,
          size: 100,
        }),
      ])

      if (seq !== requestSeqRef.current) return

      setBalance(bal)
      setPositions(posPage.items)
      setAllocations(allocPage.items)
      setTransactions(txPage.items)

      // Fetch real daily P&L only for distinct IST dates with trading activity + today IST
      const tradingDates = new Set<string>([getTodayIstIsoDate()])
      for (const tx of txPage.items) {
        if (tx.countsTowardTradingPnl) {
          const istDay = toIstDateKey(tx.occurredAtUtc)
          if (istDay) tradingDates.add(istDay)
        }
      }
      const sortedDates = Array.from(tradingDates).sort().slice(-31)
      const dailyResults = await Promise.all(
        sortedDates.map((d) =>
          portfolioApi
            .getDailyPnl(activePortfolio.externalUuid, d, activePortfolio.reportingCurrency)
            .catch(() => null),
        ),
      )

      if (seq !== requestSeqRef.current) return

      setDailyPnlHistory(
        dailyResults.filter((item): item is DailyPnlResponse => item !== null),
      )
      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canReadPortfolio, canReadStrategies])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadOverview()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadOverview])

  const handleInitializePaperCapital = async () => {
    if (!canInitPaper || isInitializingPaper) return
    setIsInitializingPaper(true)
    setActionError(null)
    try {
      await portfolioApi.initializeStandardPaperPortfolio()
      await loadOverview()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsInitializingPaper(false)
    }
  }

  const currency = portfolio?.reportingCurrency ?? balance?.currency ?? 'INR'

  const startingCapital = useMemo(() => {
    const depositAmounts = transactions
      .filter((tx) => tx.entryType === 'DEPOSIT')
      .map((tx) => tx.signedAmountSettlement)
    if (depositAmounts.length === 0) return null
    return sumDecimalValues(depositAmounts)
  }, [transactions])

  const todayDailyPnl = useMemo(() => {
    const todayKey = getTodayIstIsoDate()
    return dailyPnlHistory.find((d) => d.pnlDateIst === todayKey) ?? null
  }, [dailyPnlHistory])

  const cumulativeChartData = useMemo<NetPnlPoint[]>(() => {
    const tradedDays = dailyPnlHistory
      .filter((d) => d.dayStatus === 'TRADED')
      .sort((a, b) => a.pnlDateIst.localeCompare(b.pnlDateIst))
    if (tradedDays.length === 0) return []
    const points: NetPnlPoint[] = []
    const runningInputs: Array<string | number> = []
    for (const day of tradedDays) {
      runningInputs.push(day.dailyNetPnl)
      points.push({
        date: day.pnlDateIst,
        netPnl: toChartNumber(sumDecimalValues(runningInputs)),
      })
    }
    return points
  }, [dailyPnlHistory])

  const activeStrategiesCount = strategies.filter((s) => !s.archived).length

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Overview"
        description="Persisted virtual paper portfolio balances, real-time INR settlements, open positions, and daily Net P&L."
        badge={portfolio ? `PAPER • ${currency}` : 'NOT INITIALIZED'}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {canInitPaper &&
              (viewState === 'empty' ||
                (viewState === 'ready' && startingCapital === null)) && (
                <button
                  type="button"
                  disabled={isInitializingPaper}
                  onClick={() => void handleInitializePaperCapital()}
                  className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-1.5 text-xs font-semibold text-[#0b0d10] hover:bg-[#b5f28d] disabled:opacity-60"
                >
                  <span>
                    {isInitializingPaper
                      ? 'Initializing...'
                      : `Initialize Paper Capital (${formatCurrencyAmount(
                          STANDARD_PAPER_INITIAL_CAPITAL_INR,
                          'INR',
                        )})`}
                  </span>
                </button>
              )}
            <div className="inline-flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs text-slate-400">
              <Info className="h-3.5 w-3.5 text-[#9fe870]" aria-hidden="true" />
              <span>Persisted accounting truth • Virtual capital only</span>
            </div>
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
                : viewState === 'unavailable'
                  ? 'Backend Unavailable'
                  : viewState === 'unauthorized'
                    ? 'Insufficient Permissions'
                    : 'Overview Load Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadOverview() : undefined}
        />
      )}

      {actionError && (
        <DataStateBanner
          state="error"
          title="Portfolio Initialization Failed"
          message={actionError}
        />
      )}

      {/* KPI Metrics Row */}
      <section
        aria-label="Portfolio summary metrics"
        className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4"
      >
        <MetricCard
          label="Total Equity"
          value={
            balance
              ? formatCurrencyAmount(balance.totalEquityCurrency, currency)
              : '—'
          }
          delta={
            startingCapital !== null
              ? `Start ${formatCurrencyAmount(startingCapital, currency)}`
              : 'Not seeded'
          }
          deltaTone="neutral"
          sublabel={
            balance
              ? `Available: ${formatCurrencyAmount(balance.availableBalance, currency)}`
              : 'Awaiting persisted PAPER portfolio'
          }
          icon={<Wallet className="h-4 w-4" aria-hidden="true" />}
        />

        <MetricCard
          label="Daily Net P&L (IST)"
          value={
            todayDailyPnl && todayDailyPnl.dayStatus === 'TRADED'
              ? formatCurrencyAmount(todayDailyPnl.dailyNetPnl, currency, true)
              : balance
                ? formatCurrencyAmount('0.00', currency)
                : '—'
          }
          delta={
            balance
              ? `Realized: ${formatCurrencyAmount(balance.realizedNetPnlCumulative, currency, true)}`
              : 'No data'
          }
          deltaTone={
            todayDailyPnl && isDecimalPositive(todayDailyPnl.dailyNetPnl)
              ? 'profit'
              : todayDailyPnl && isDecimalNegative(todayDailyPnl.dailyNetPnl)
                ? 'loss'
                : 'neutral'
          }
          sublabel={
            balance
              ? `Unrealized: ${formatCurrencyAmount(balance.unrealizedGrossPnlCurrent, currency, true)}`
              : 'No settled trades yet'
          }
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />

        <MetricCard
          label="Locked Margin & Positions"
          value={
            balance
              ? formatCurrencyAmount(balance.lockedMargin, currency)
              : '—'
          }
          delta={
            balance
              ? `${formatDecimalQuantity(balance.marginUtilizationPct, 2)}% utilized`
              : '0 open'
          }
          deltaTone="neutral"
          sublabel={`${positions.length} open persisted positions`}
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />

        <MetricCard
          label="Persisted Strategies"
          value={String(activeStrategiesCount)}
          delta={`${strategies.length} total`}
          deltaTone="neutral"
          sublabel={
            canReadStrategies
              ? 'Owned & accessible in registry'
              : 'Requires STRATEGY_READ'
          }
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Primary Charts Row */}
      <section className="grid gap-3.5 sm:gap-4 xl:grid-cols-12">
        <ChartCard
          title="Portfolio Cumulative Net P&L"
          subtitle="Derived solely from persisted daily trading settlements (IST)"
          badge={cumulativeChartData.length > 0 ? currency : 'INSUFFICIENT HISTORY'}
          className="xl:col-span-7"
        >
          <NetPnlChart
            data={cumulativeChartData}
            currency={currency}
            tooltipLabel={`Cumulative Net P&L (${currency})`}
          />
        </ChartCard>

        <PortfolioBreakdownCard
          allocations={allocations}
          positions={positions}
          currency={currency}
        />
      </section>

      {/* Monthly Daily Net P&L Heatmap */}
      <MonthlyPnlHeatmap dailyRecords={dailyPnlHistory} currency={currency} />

      {/* Persisted Open Positions & Ledger Transactions */}
      <section className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Open Positions"
          subtitle="Actual persisted positions from Portfolio Service"
          badge={`${positions.length} OPEN`}
          className="xl:col-span-6"
        >
          {positions.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              No open positions persisted on this portfolio.
            </p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">Instrument</th>
                    <th className="py-2 pr-3">Side</th>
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
          title="Recent Portfolio Ledger Entries"
          subtitle="Immutable double-entry transactions in settlement currency"
          badge={`${transactions.length} ENTRIES`}
          className="xl:col-span-6"
        >
          {transactions.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-6 text-center text-xs text-slate-400">
              No ledger transactions recorded yet.
            </p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">Time (IST)</th>
                    <th className="py-2 pr-3">Type</th>
                    <th className="py-2 pr-3">Amount</th>
                    <th className="py-2 pr-3">Cash After</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#252c38]/60">
                  {transactions.slice(0, 8).map((tx) => (
                    <tr key={tx.externalUuid}>
                      <td className="py-2 pr-3 font-mono text-[11px] text-slate-400">
                        {formatNotificationTimestampIst(tx.occurredAtUtc)}
                      </td>
                      <td className="py-2 pr-3 font-mono text-slate-200">{tx.entryType}</td>
                      <td
                        className={`py-2 pr-3 font-mono font-semibold ${
                          isDecimalNegative(tx.signedAmountSettlement)
                            ? 'text-[#f87171]'
                            : 'text-[#4ade80]'
                        }`}
                      >
                        {formatCurrencyAmount(
                          tx.signedAmountSettlement,
                          tx.settlementCurrency,
                          true,
                        )}
                      </td>
                      <td className="py-2 pr-3 font-mono text-slate-300">
                        {formatCurrencyAmount(tx.cashBalanceAfter, tx.settlementCurrency)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </ChartCard>
      </section>
    </div>
  )
}
