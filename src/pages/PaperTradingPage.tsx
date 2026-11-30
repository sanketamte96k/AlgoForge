import {
  Activity,
  Briefcase,
  DollarSign,
  Info,
  Layers,
  PlaySquare,
  TrendingUp,
  Wallet,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { OpenPaperPositionsTable } from '../components/paper/OpenPaperPositionsTable'
import { PaperConfigAndControls } from '../components/paper/PaperConfigAndControls'
import { PaperOrdersLogPanel } from '../components/paper/PaperOrdersLogPanel'
import { PaperPortfolioAndSafety } from '../components/paper/PaperPortfolioAndSafety'

const PaperPerformanceAnalytics = lazy(() =>
  import('../components/paper/PaperPerformanceAnalytics').then((m) => ({
    default: m.PaperPerformanceAnalytics,
  })),
)
const PaperActivityLogPanel = lazy(() =>
  import('../components/paper/PaperActivityLogPanel').then((m) => ({
    default: m.PaperActivityLogPanel,
  })),
)
import {
  INITIAL_PAPER_ACTIVITY,
  INITIAL_PAPER_CONFIG,
  INITIAL_PAPER_DEPLOYMENTS,
  INITIAL_PAPER_ORDERS,
  INITIAL_PAPER_POSITIONS,
} from '../services/mockPaperTradingData'
import type {
  PaperActivityCategory,
  PaperActivityEvent,
  PaperConfig,
  PaperOrderRecord,
  PaperPosition,
  PaperStrategyDeployment,
} from '../types/paperTrading'
import { formatCurrency } from '../utils/formatters'

type PaperTab = 'positions_orders' | 'analytics' | 'activity'

function nowStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 16)
}

function nowFullStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 19)
}

export function PaperTradingPage() {
  const [config, setConfig] = useState<PaperConfig>(INITIAL_PAPER_CONFIG)
  const [deployments, setDeployments] = useState<PaperStrategyDeployment[]>(
    INITIAL_PAPER_DEPLOYMENTS,
  )
  const [positions, setPositions] = useState<PaperPosition[]>(
    INITIAL_PAPER_POSITIONS,
  )
  const [orders, setOrders] = useState<PaperOrderRecord[]>(INITIAL_PAPER_ORDERS)
  const [activity, setActivity] = useState<PaperActivityEvent[]>(
    INITIAL_PAPER_ACTIVITY,
  )
  const [staleMarketWarning, setStaleMarketWarning] = useState(true)
  const [emergencyStopped, setEmergencyStopped] = useState(false)
  const [activeTab, setActiveTab] = useState<PaperTab>('positions_orders')

  const pushActivity = (
    category: PaperActivityCategory,
    severity: PaperActivityEvent['severity'],
    strategyName: string,
    message: string,
  ) => {
    setActivity((prev) => [
      {
        id: `pact-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
        timestamp: nowStamp(),
        category,
        severity,
        strategyName,
        message,
      },
      ...prev,
    ])
  }

  const portfolioStats = useMemo(() => {
    const initialCapital = config.virtualStartingCapital
    const realizedPnl = deployments.reduce(
      (sum, dep) => sum + dep.realizedNetPnl,
      0,
    )
    const unrealizedPnl = positions.reduce((sum, pos) => sum + pos.netPnl, 0)
    const usedMargin = positions.reduce(
      (sum, pos) => sum + pos.usedMarginUsd,
      0,
    )
    const netPortfolioPnl = realizedPnl + unrealizedPnl
    const virtualEquity = initialCapital + netPortfolioPnl
    const availableBalance = Math.max(0, virtualEquity - usedMargin)
    const todayNetPnl = Number((952.6 + unrealizedPnl * 0.5).toFixed(2))
    const activeStrategies = deployments.filter(
      (d) => d.state === 'Running',
    ).length
    const totalTrades = deployments.reduce((sum, d) => sum + d.tradesCount, 0)

    const btcUsd = positions
      .filter((p) => p.instrument === 'BTC')
      .reduce((s, p) => s + p.usedMarginUsd, 0)
    const ethUsd = positions
      .filter((p) => p.instrument === 'ETH')
      .reduce((s, p) => s + p.usedMarginUsd, 0)
    const paxgUsd = positions
      .filter((p) => p.instrument === 'PAXG')
      .reduce((s, p) => s + p.usedMarginUsd, 0)
    const totalAllocUsd = btcUsd + ethUsd + paxgUsd

    const allocation =
      totalAllocUsd > 0
        ? [
            {
              asset: 'BTC' as const,
              usd: btcUsd,
              pct: Math.round((btcUsd / totalAllocUsd) * 100),
              color: '#9fe870',
            },
            {
              asset: 'ETH' as const,
              usd: ethUsd,
              pct: Math.round((ethUsd / totalAllocUsd) * 100),
              color: '#60a5fa',
            },
            {
              asset: 'PAXG' as const,
              usd: paxgUsd,
              pct: Math.max(
                0,
                100 -
                  Math.round((btcUsd / totalAllocUsd) * 100) -
                  Math.round((ethUsd / totalAllocUsd) * 100),
              ),
              color: '#eab308',
            },
          ]
        : [
            { asset: 'BTC' as const, usd: 0, pct: 0, color: '#9fe870' },
            { asset: 'ETH' as const, usd: 0, pct: 0, color: '#60a5fa' },
            { asset: 'PAXG' as const, usd: 0, pct: 0, color: '#eab308' },
          ]

    return {
      initialCapital,
      virtualEquity,
      availableBalance,
      usedMargin,
      realizedPnl,
      unrealizedPnl,
      netPortfolioPnl,
      todayNetPnl,
      activeStrategies,
      totalTrades,
      allocation,
    }
  }, [config.virtualStartingCapital, deployments, positions])

  const handleStartPaperStrategy = () => {
    if (config.validationResult !== 'PASS' || emergencyStopped) return

    const newDep: PaperStrategyDeployment = {
      id: `pdep-${Date.now()}`,
      strategyId: config.strategyId,
      strategyName: config.strategyName,
      immutableVersion: config.immutableVersion,
      versionHash: config.versionHash,
      instrument: config.instrument,
      direction: config.direction,
      timeframe: config.timeframe,
      riskProfile: config.riskProfile,
      leverage: config.leverage,
      riskPerTradePct: config.riskPerTradePct,
      maxDailyLossPct: config.maxDailyLossPct,
      maxDrawdownPct: config.maxDrawdownPct,
      state: 'Running',
      startedAt: nowStamp(),
      realizedNetPnl: 0,
      winRatePct: 0,
      profitFactor: 1.0,
      tradesCount: 0,
    }

    setDeployments((prev) => [newDep, ...prev])
    pushActivity(
      'Strategy activation',
      'success',
      config.strategyName,
      `Activated PASS-validated snapshot ${config.immutableVersion} on ${config.instrument}-PERP (${config.timeframe}) in Paper Trading UI.`,
    )
  }

  const handlePauseDeployment = (id: string) => {
    const target = deployments.find((d) => d.id === id)
    if (!target) return
    setDeployments((prev) =>
      prev.map((d) => (d.id === id ? { ...d, state: 'Paused' } : d)),
    )
    pushActivity(
      'Strategy pause/resume',
      'warning',
      target.strategyName,
      `Strategy paused in Paper Trading UI (${target.immutableVersion}).`,
    )
  }

  const handleResumeDeployment = (id: string) => {
    if (emergencyStopped) return
    const target = deployments.find((d) => d.id === id)
    if (!target) return
    setDeployments((prev) =>
      prev.map((d) => (d.id === id ? { ...d, state: 'Running' } : d)),
    )
    pushActivity(
      'Strategy pause/resume',
      'info',
      target.strategyName,
      `Strategy resumed in Paper Trading UI (${target.immutableVersion}).`,
    )
  }

  const handleStopDeployment = (id: string) => {
    const target = deployments.find((d) => d.id === id)
    if (!target) return
    setDeployments((prev) =>
      prev.map((d) => (d.id === id ? { ...d, state: 'Stopped' } : d)),
    )
    pushActivity(
      'Strategy termination',
      'danger',
      target.strategyName,
      `Strategy stopped in Paper Trading simulation (${target.immutableVersion}).`,
    )
  }

  const handleAdjustStop = (positionId: string, newStop: number) => {
    const target = positions.find((p) => p.id === positionId)
    if (!target) return
    setPositions((prev) =>
      prev.map((p) =>
        p.id === positionId ? { ...p, protectiveStop: newStop } : p,
      ),
    )
    pushActivity(
      'Protective stop updates',
      'info',
      target.strategyName,
      `Simulated protective stop for ${target.pair} updated to ${formatCurrency(newStop)}.`,
    )
  }

  const handleManualExit = (positionId: string) => {
    const target = positions.find((p) => p.id === positionId)
    if (!target) return

    setPositions((prev) => prev.filter((p) => p.id !== positionId))
    setDeployments((prev) => {
      const targetDep =
        prev.find(
          (dep) =>
            dep.strategyId === target.strategyId && dep.state === 'Running',
        ) ?? prev.find((dep) => dep.strategyId === target.strategyId)
      if (!targetDep) return prev
      return prev.map((dep) =>
        dep.id === targetDep.id
          ? {
              ...dep,
              realizedNetPnl: Number(
                (dep.realizedNetPnl + target.netPnl).toFixed(2),
              ),
              tradesCount: dep.tradesCount + 1,
            }
          : dep,
      )
    })

    const exitOrder: PaperOrderRecord = {
      id: `pord-${Date.now()}`,
      strategyName: target.strategyName,
      instrument: target.instrument,
      pair: target.pair,
      orderKind: 'Exit',
      side: target.direction,
      quantityLabel: `${target.quantity} ${target.quantityUnit}`,
      status: 'Filled',
      stateTransition: 'Manual Exit → Filled (Sim)',
      executionTime: nowFullStamp(),
      simulatedFillPrice: target.currentSimulatedPrice,
      feesUsd: target.feesAndFundingUsd,
      slippageUsd: 3.2,
      note: `Manual simulated exit confirmed by user (Net P&L ${formatCurrency(target.netPnl, true)}).`,
    }

    setOrders((prev) => [exitOrder, ...prev])
    pushActivity(
      'Manual exits',
      target.netPnl >= 0 ? 'success' : 'warning',
      target.strategyName,
      `Manually exited simulated ${target.pair} ${target.direction} position @ ${formatCurrency(target.currentSimulatedPrice)} (Net ${formatCurrency(target.netPnl, true)}).`,
    )
  }

  const handleEmergencyStop = () => {
    setEmergencyStopped(true)
    setDeployments((prev) =>
      prev.map((d) =>
        d.state === 'Running' ? { ...d, state: 'Paused' } : d,
      ),
    )
    pushActivity(
      'Risk limit warnings',
      'danger',
      'Paper Risk Engine',
      'Emergency Paper-Trading Stop activated — all running paper strategies paused.',
    )
  }

  const handleResetEmergencyStop = () => {
    setEmergencyStopped(false)
    pushActivity(
      'Strategy pause/resume',
      'info',
      'Paper Risk Engine',
      'Emergency Paper-Trading safety latch reset in UI sandbox.',
    )
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Paper Trading"
        description="Simulated execution environment for PASS-validated strategies with zero real capital or exchange routing."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Paper Engine"
            value={emergencyStopped ? 'Emergency Stopped' : 'Sandbox Active'}
            tone={emergencyStopped ? 'danger' : 'accent'}
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          All paper balances, fills, and positions are browser-only simulations. No real orders are executed and strategies never auto-progress to live trading.
        </span>
      </div>

      {/* 1. Paper Trading Dashboard (8 KPI Cards) */}
      <section
        aria-label="Paper trading KPI summary"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4"
      >
        <MetricCard
          label="Paper Portfolio Equity"
          value={formatCurrency(portfolioStats.virtualEquity)}
          delta={formatCurrency(portfolioStats.netPortfolioPnl, true)}
          deltaTone={portfolioStats.netPortfolioPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Virtual total"
          icon={<Wallet className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Available Virtual Balance"
          value={formatCurrency(portfolioStats.availableBalance)}
          delta={`${formatCurrency(portfolioStats.usedMargin)} margin`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Free virtual funds"
          icon={<DollarSign className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Realized Net P&L"
          value={formatCurrency(portfolioStats.realizedPnl, true)}
          delta="Closed sims"
          deltaTone={portfolioStats.realizedPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Settled virtual P&L"
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Unrealized Net P&L"
          value={formatCurrency(portfolioStats.unrealizedPnl, true)}
          delta="Open sims"
          deltaTone={portfolioStats.unrealizedPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • After est. fees"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Today's Net P&L"
          value={formatCurrency(portfolioStats.todayNetPnl, true)}
          delta="Session"
          deltaTone={portfolioStats.todayNetPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Paper day P&L"
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Active Paper Positions"
          value={String(positions.length)}
          delta="Simulated"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Open contracts"
          icon={<Briefcase className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Active Paper Strategies"
          value={String(portfolioStats.activeStrategies)}
          delta={`${deployments.length} deployed`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Running in sandbox"
          icon={<PlaySquare className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Paper Trades"
          value={String(portfolioStats.totalTrades)}
          delta={`${orders.length} orders`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Virtual fills"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* 2 & 3. Paper Configuration + Strategy Controls */}
      <PaperConfigAndControls
        config={config}
        deployments={deployments}
        emergencyStopped={emergencyStopped}
        onChangeConfig={setConfig}
        onStartPaperStrategy={handleStartPaperStrategy}
        onPauseDeployment={handlePauseDeployment}
        onResumeDeployment={handleResumeDeployment}
        onStopDeployment={handleStopDeployment}
      />

      {/* 4 & 9. Paper Portfolio, Allocation & Risk/Safety */}
      <PaperPortfolioAndSafety
        initialCapital={portfolioStats.initialCapital}
        virtualEquity={portfolioStats.virtualEquity}
        availableBalance={portfolioStats.availableBalance}
        usedMargin={portfolioStats.usedMargin}
        realizedPnl={portfolioStats.realizedPnl}
        unrealizedPnl={portfolioStats.unrealizedPnl}
        netPortfolioPnl={portfolioStats.netPortfolioPnl}
        allocation={portfolioStats.allocation}
        maxDailyLossPct={config.maxDailyLossPct}
        maxDrawdownPct={config.maxDrawdownPct}
        perTradeRiskPct={config.riskPerTradePct}
        maxLeverage={config.leverage}
        staleMarketWarning={staleMarketWarning}
        emergencyStopped={emergencyStopped}
        onToggleStaleWarning={() => setStaleMarketWarning((prev) => !prev)}
        onEmergencyStop={handleEmergencyStop}
        onResetEmergencyStop={handleResetEmergencyStop}
      />

      {/* Section Tabs for Positions & Orders / Analytics / Activity */}
      <div
        role="tablist"
        aria-label="Paper trading workspace sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'positions_orders'}
          onClick={() => setActiveTab('positions_orders')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'positions_orders'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Positions & Orders ({positions.length} open / {orders.length} orders)
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'analytics'}
          onClick={() => setActiveTab('analytics')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'analytics'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Performance Analytics (Net P&L)
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'activity'}
          onClick={() => setActiveTab('activity')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'activity'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Paper Activity Log ({activity.length})
        </button>
      </div>

      {activeTab === 'positions_orders' && (
        <div className="space-y-6">
          <OpenPaperPositionsTable
            positions={positions}
            onAdjustStop={handleAdjustStop}
            onManualExit={handleManualExit}
          />
          <PaperOrdersLogPanel orders={orders} />
        </div>
      )}

      {activeTab === 'analytics' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Paper Performance Analytics..." />}>
          <PaperPerformanceAnalytics deployments={deployments} />
        </Suspense>
      )}

      {activeTab === 'activity' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Paper Activity Log..." />}>
          <PaperActivityLogPanel events={activity} />
        </Suspense>
      )}
    </div>
  )
}
