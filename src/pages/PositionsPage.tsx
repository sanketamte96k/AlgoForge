import {
  Activity,
  AlertTriangle,
  Briefcase,
  DollarSign,
  Info,
  Layers,
  ShieldAlert,
  TrendingUp,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { OpenPositionsTable } from '../components/positions/OpenPositionsTable'
import {
  PositionActionModals,
  type PositionModalState,
} from '../components/positions/PositionActionModals'
import { PositionDetailsDrawer } from '../components/positions/PositionDetailsDrawer'
import {
  PositionFiltersBar,
  type PositionFiltersState,
} from '../components/positions/PositionFiltersBar'

const ClosedPositionsHistory = lazy(() =>
  import('../components/positions/ClosedPositionsHistory').then((m) => ({
    default: m.ClosedPositionsHistory,
  })),
)
const PositionAnalyticsPanel = lazy(() =>
  import('../components/positions/PositionAnalyticsPanel').then((m) => ({
    default: m.PositionAnalyticsPanel,
  })),
)
const PositionRiskMonitor = lazy(() =>
  import('../components/positions/PositionRiskMonitor').then((m) => ({
    default: m.PositionRiskMonitor,
  })),
)
import {
  INITIAL_CLOSED_POSITIONS,
  INITIAL_MANAGED_POSITIONS,
} from '../services/mockPositionsData'
import type {
  ClosedPositionRecord,
  ManagedPosition,
} from '../types/positions'
import { formatCurrency } from '../utils/formatters'

type PositionsTab = 'blotter' | 'analytics' | 'risk' | 'closed'

const INITIAL_FILTERS: PositionFiltersState = {
  search: '',
  mode: 'ALL',
  instrument: 'ALL',
  direction: 'ALL',
  status: 'ALL',
  strategy: 'ALL',
  startDate: '',
  endDate: '',
}

const SIMULATED_PORTFOLIO_EQUITY = 125000

function nowStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 16)
}

export function PositionsPage() {
  const navigate = useNavigate()
  const [positions, setPositions] = useState<ManagedPosition[]>(
    INITIAL_MANAGED_POSITIONS,
  )
  const [closedPositions, setClosedPositions] = useState<
    ClosedPositionRecord[]
  >(INITIAL_CLOSED_POSITIONS)
  const [filters, setFilters] = useState<PositionFiltersState>(INITIAL_FILTERS)
  const [selectedPositionId, setSelectedPositionId] = useState<string | null>(
    null,
  )
  const [modalState, setModalState] = useState<PositionModalState>({
    type: 'none',
  })
  const [activeTab, setActiveTab] = useState<PositionsTab>('blotter')

  const strategyOptions = useMemo(
    () => Array.from(new Set(positions.map((p) => p.strategyName))),
    [positions],
  )

  const filteredPositions = useMemo(() => {
    const q = filters.search.trim().toLowerCase()
    return positions.filter((p) => {
      if (filters.mode !== 'ALL' && p.tradingMode !== filters.mode) return false
      if (filters.instrument !== 'ALL' && p.instrument !== filters.instrument) {
        return false
      }
      if (filters.direction !== 'ALL' && p.direction !== filters.direction) {
        return false
      }
      if (filters.status !== 'ALL' && p.status !== filters.status) return false
      if (filters.strategy !== 'ALL' && p.strategyName !== filters.strategy) {
        return false
      }
      if (filters.startDate && p.openDate < filters.startDate) return false
      if (filters.endDate && p.openDate > filters.endDate) return false
      if (!q) return true
      return (
        p.id.toLowerCase().includes(q) ||
        p.strategyName.toLowerCase().includes(q) ||
        p.pair.toLowerCase().includes(q)
      )
    })
  }, [positions, filters])

  const selectedPosition = useMemo(
    () => positions.find((p) => p.id === selectedPositionId) ?? null,
    [positions, selectedPositionId],
  )

  const kpis = useMemo(() => {
    const active = positions.filter((p) => p.status !== 'Closed')
    const paperCount = active.filter((p) => p.tradingMode === 'Paper').length
    const livePreviewCount = active.filter(
      (p) => p.tradingMode === 'Live Preview',
    ).length
    const totalUnrealized = active.reduce((s, p) => s + p.unrealizedNetPnl, 0)
    const totalRealized = closedPositions.reduce(
      (s, c) => s + c.finalNetPnl,
      0,
    )
    const totalExposure = active.reduce(
      (s, p) => s + p.notionalExposureUsd,
      0,
    )
    const usedMargin = active.reduce((s, p) => s + p.initialMarginUsd, 0)
    const atRisk = active.filter(
      (p) => p.stopDistancePct < 2.0 || p.leverage >= 3.0,
    ).length

    return {
      totalOpen: active.length,
      paperCount,
      livePreviewCount,
      totalUnrealized,
      totalRealized,
      totalExposure,
      usedMargin,
      atRisk,
    }
  }, [positions, closedPositions])

  const handleConfirmStop = (positionId: string, newStop: number) => {
    setPositions((prev) =>
      prev.map((p) => {
        if (p.id !== positionId) return p
        const nextDist = Number(
          (
            (Math.abs(p.currentSimulatedPrice - newStop) /
              p.currentSimulatedPrice) *
            100
          ).toFixed(2),
        )
        return {
          ...p,
          protectiveStop: newStop,
          stopDistancePct: nextDist,
          eventHistory: [
            {
              id: `ev-${Date.now()}`,
              timestamp: nowStamp(),
              action: 'Protective Stop Updated (Sim)',
              detail: `Protective stop tightened from ${formatCurrency(p.protectiveStop)} to ${formatCurrency(newStop)}.`,
            },
            ...p.eventHistory,
          ],
        }
      }),
    )
  }

  const handleConfirmReduce = (positionId: string, pct: 25 | 50 | 75) => {
    const target = positions.find((p) => p.id === positionId)
    if (!target) return

    const frac = pct / 100
    const keepFrac = 1 - frac
    const reducedQty = Number((target.quantity * frac).toFixed(3))
    const realizedGross = Number((target.unrealizedGrossPnl * frac).toFixed(2))
    const realizedCosts = Number((target.feesAndFundingUsd * frac).toFixed(2))
    const realizedNet = Number((target.unrealizedNetPnl * frac).toFixed(2))

    setPositions((prev) =>
      prev.map((p) => {
        if (p.id !== positionId) return p
        return {
          ...p,
          quantity: Number((p.quantity * keepFrac).toFixed(3)),
          notionalExposureUsd: Number(
            (p.notionalExposureUsd * keepFrac).toFixed(2),
          ),
          initialMarginUsd: Number((p.initialMarginUsd * keepFrac).toFixed(2)),
          unrealizedGrossPnl: Number(
            (p.unrealizedGrossPnl * keepFrac).toFixed(2),
          ),
          feesAndFundingUsd: Number(
            (p.feesAndFundingUsd * keepFrac).toFixed(2),
          ),
          feesUsd: Number((p.feesUsd * keepFrac).toFixed(2)),
          fundingUsd: Number((p.fundingUsd * keepFrac).toFixed(2)),
          slippageUsd: Number((p.slippageUsd * keepFrac).toFixed(2)),
          unrealizedNetPnl: Number((p.unrealizedNetPnl * keepFrac).toFixed(2)),
          eventHistory: [
            {
              id: `ev-${Date.now()}`,
              timestamp: nowStamp(),
              action: `Reduced Position by ${pct}% (Sim)`,
              detail: `Trimmed ${reducedQty} ${p.quantityUnit} @ ${formatCurrency(p.currentSimulatedPrice)} (Realized ${formatCurrency(realizedNet, true)}).`,
            },
            ...p.eventHistory,
          ],
        }
      }),
    )

    setClosedPositions((prev) => [
      {
        id: `CPOS-${Date.now().toString().slice(-4)}`,
        tradingMode: target.tradingMode,
        strategyName: target.strategyName,
        strategyVersion: target.strategyVersion,
        instrument: target.instrument,
        pair: target.pair,
        direction: target.direction,
        entryPrice: target.entryPrice,
        exitPrice: target.currentSimulatedPrice,
        quantityLabel: `${reducedQty} ${target.quantityUnit}`,
        holdingDuration: 'Partial (Sim)',
        grossPnl: realizedGross,
        totalCosts: realizedCosts,
        finalNetPnl: realizedNet,
        exitReason: `Partial Reduction ${pct}% (Sim)`,
        closedAt: nowStamp(),
      },
      ...prev,
    ])
  }

  const handleConfirmExit = (positionId: string) => {
    const target = positions.find((p) => p.id === positionId)
    if (!target) return

    setPositions((prev) =>
      prev.map((p) =>
        p.id === positionId
          ? {
              ...p,
              status: 'Closed',
              eventHistory: [
                {
                  id: `ev-${Date.now()}`,
                  timestamp: nowStamp(),
                  action: 'Manual Exit Executed (Sim)',
                  detail: `Closed ${p.quantity} ${p.quantityUnit} @ ${formatCurrency(p.currentSimulatedPrice)} (Net ${formatCurrency(p.unrealizedNetPnl, true)}).`,
                },
                ...p.eventHistory,
              ],
            }
          : p,
      ),
    )

    setClosedPositions((prev) => [
      {
        id: `CPOS-${Date.now().toString().slice(-4)}`,
        tradingMode: target.tradingMode,
        strategyName: target.strategyName,
        strategyVersion: target.strategyVersion,
        instrument: target.instrument,
        pair: target.pair,
        direction: target.direction,
        entryPrice: target.entryPrice,
        exitPrice: target.currentSimulatedPrice,
        quantityLabel: `${target.quantity} ${target.quantityUnit}`,
        holdingDuration: 'Simulated Session',
        grossPnl: target.unrealizedGrossPnl,
        totalCosts: target.feesAndFundingUsd,
        finalNetPnl: target.unrealizedNetPnl,
        exitReason: 'Manual Exit (Sim)',
        closedAt: nowStamp(),
      },
      ...prev,
    ])
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Positions"
        description="Unified management of simulated Paper and Live Preview positions, risk exposure, and closed trade attribution."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Exchange Sync"
            value="Simulated Local State"
            tone="neutral"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          All open and closed positions, protective stops, and risk ratios are client-side simulations with no connection to any exchange.
        </span>
      </div>

      {/* 1. Positions Overview (8 KPI Cards) */}
      <section
        aria-label="Positions overview metrics"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4"
      >
        <MetricCard
          label="Total Open Positions"
          value={String(kpis.totalOpen)}
          delta={`${positions.length} total`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Open & closing"
          icon={<Briefcase className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Paper Positions"
          value={String(kpis.paperCount)}
          delta="Paper Sandbox"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Virtual ledger"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Live Preview Positions"
          value={String(kpis.livePreviewCount)}
          delta="UI Preview"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Disconnected"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Unrealized Net P&L"
          value={formatCurrency(kpis.totalUnrealized, true)}
          delta="After costs"
          deltaTone={kpis.totalUnrealized >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Open exposure"
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Realized Net P&L"
          value={formatCurrency(kpis.totalRealized, true)}
          delta={`${closedPositions.length} closed`}
          deltaTone={kpis.totalRealized >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Closed ledger"
          icon={<DollarSign className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Exposure"
          value={formatCurrency(kpis.totalExposure)}
          delta="Notional"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Gross notional"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Used Margin"
          value={formatCurrency(kpis.usedMargin)}
          delta={`${((kpis.usedMargin / SIMULATED_PORTFOLIO_EQUITY) * 100).toFixed(1)}% util.`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Initial margin"
          icon={<ShieldAlert className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Positions at Risk"
          value={String(kpis.atRisk)}
          delta="Stop < 2% / Lev >= 3x"
          deltaTone={kpis.atRisk > 0 ? 'loss' : 'profit'}
          sublabel="SIMULATED DEMO DATA • Attention queue"
          icon={<AlertTriangle className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Workspace Tabs */}
      <div
        role="tablist"
        aria-label="Positions management sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'blotter'}
          onClick={() => setActiveTab('blotter')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'blotter'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Open Positions ({kpis.totalOpen})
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
          Position Analytics (Net P&L)
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'risk'}
          onClick={() => setActiveTab('risk')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'risk'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Position Risk Monitoring ({kpis.atRisk} alerts)
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'closed'}
          onClick={() => setActiveTab('closed')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'closed'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Closed Positions History ({closedPositions.length})
        </button>
      </div>

      {activeTab === 'blotter' && (
        <div className="space-y-6">
          <PositionFiltersBar
            filters={filters}
            strategyOptions={strategyOptions}
            onChange={setFilters}
            onReset={() => setFilters(INITIAL_FILTERS)}
          />

          <OpenPositionsTable
            positions={filteredPositions}
            selectedPositionId={selectedPositionId}
            onSelectDetails={(pos) => setSelectedPositionId(pos.id)}
            onRequestUpdateStop={(pos) =>
              setModalState({ type: 'stop', position: pos })
            }
            onRequestReduce={(pos) =>
              setModalState({ type: 'reduce', position: pos })
            }
            onRequestManualExit={(pos) =>
              setModalState({ type: 'exit', position: pos })
            }
            onViewStrategy={() => navigate('/strategies')}
          />
        </div>
      )}

      {activeTab === 'analytics' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Position Analytics..." />}>
          <PositionAnalyticsPanel
            positions={positions}
            closedPositions={closedPositions}
          />
        </Suspense>
      )}

      {activeTab === 'risk' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Position Risk Monitor..." />}>
          <PositionRiskMonitor
            positions={positions}
            simulatedPortfolioEquity={SIMULATED_PORTFOLIO_EQUITY}
          />
        </Suspense>
      )}

      {activeTab === 'closed' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Closed Positions..." />}>
          <ClosedPositionsHistory records={closedPositions} />
        </Suspense>
      )}

      {/* 4. Position Details Drawer */}
      <PositionDetailsDrawer
        position={selectedPosition}
        onClose={() => setSelectedPositionId(null)}
        onRequestUpdateStop={(pos) =>
          setModalState({ type: 'stop', position: pos })
        }
        onRequestReduce={(pos) =>
          setModalState({ type: 'reduce', position: pos })
        }
        onRequestManualExit={(pos) =>
          setModalState({ type: 'exit', position: pos })
        }
        onViewStrategy={() => navigate('/strategies')}
      />

      {/* 5. Position Action Modals */}
      <PositionActionModals
        key={
          modalState.type === 'none'
            ? 'none'
            : `${modalState.type}-${modalState.position.id}`
        }
        modal={modalState}
        onClose={() => setModalState({ type: 'none' })}
        onConfirmStop={handleConfirmStop}
        onConfirmReduce={handleConfirmReduce}
        onConfirmExit={handleConfirmExit}
      />
    </div>
  )
}
