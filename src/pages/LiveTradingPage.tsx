import {
  Activity,
  Briefcase,
  DollarSign,
  Layers,
  ShieldAlert,
  TrendingUp,
  Wallet,
  Zap,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { LiveApprovalGateAndReview } from '../components/live/LiveApprovalGateAndReview'
import { LiveEmergencyControls } from '../components/live/LiveEmergencyControls'
import { LivePositionsAndOrdersPanel } from '../components/live/LivePositionsAndOrdersPanel'
import { LiveSafetyHeader } from '../components/live/LiveSafetyHeader'
import { LiveStrategyRegistry } from '../components/live/LiveStrategyRegistry'

const LivePerformanceAnalytics = lazy(() =>
  import('../components/live/LivePerformanceAnalytics').then((m) => ({
    default: m.LivePerformanceAnalytics,
  })),
)
const LiveAuditLogPanel = lazy(() =>
  import('../components/live/LiveAuditLogPanel').then((m) => ({
    default: m.LiveAuditLogPanel,
  })),
)
import {
  INITIAL_DEPLOYMENT_REVIEW,
  INITIAL_LIVE_AUDIT_LOG,
  INITIAL_LIVE_ELIGIBILITY_MAP,
  INITIAL_LIVE_ORDERS,
  INITIAL_LIVE_POSITIONS,
  INITIAL_LIVE_REGISTRY,
} from '../services/mockLiveTradingData'
import type {
  LiveAuditCategory,
  LiveAuditEntry,
  LiveDeploymentReviewDraft,
  LiveOrderRow,
  LivePositionRow,
  LiveStrategyRegistryRow,
} from '../types/liveTrading'
import { formatCurrency } from '../utils/formatters'

type LiveWorkspaceTab = 'positions_orders' | 'analytics' | 'audit'

const SIMULATED_ACCOUNT_BASE_USD = 75000

function nowStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 16)
}

export function LiveTradingPage() {
  const [draft, setDraft] = useState<LiveDeploymentReviewDraft>(
    INITIAL_DEPLOYMENT_REVIEW,
  )
  const [registry, setRegistry] = useState<LiveStrategyRegistryRow[]>(
    INITIAL_LIVE_REGISTRY,
  )
  const [positions, setPositions] = useState<LivePositionRow[]>(
    INITIAL_LIVE_POSITIONS,
  )
  const [orders, setOrders] = useState<LiveOrderRow[]>(INITIAL_LIVE_ORDERS)
  const [auditLog, setAuditLog] = useState<LiveAuditEntry[]>(
    INITIAL_LIVE_AUDIT_LOG,
  )
  const [newEntriesDisabled, setNewEntriesDisabled] = useState(true)
  const [deploymentLocked, setDeploymentLocked] = useState(false)
  const [exposureSummaryText, setExposureSummaryText] = useState<string | null>(
    null,
  )
  const [activeTab, setActiveTab] =
    useState<LiveWorkspaceTab>('positions_orders')

  const appendAudit = (
    category: LiveAuditCategory,
    severity: LiveAuditEntry['severity'],
    actor: string,
    summary: string,
  ) => {
    setAuditLog((prev) => [
      {
        id: `laud-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
        timestamp: nowStamp(),
        category,
        severity,
        actor,
        summary,
      },
      ...prev,
    ])
  }

  const dashboardMetrics = useMemo(() => {
    const realizedNetPnl = registry.reduce((s, r) => s + r.netPnl, 0)
    const unrealizedNetPnl = positions.reduce((s, p) => s + p.netPnl, 0)
    const usedMargin = positions.reduce((s, p) => s + p.usedMarginUsd, 0)
    const equity = SIMULATED_ACCOUNT_BASE_USD + realizedNetPnl + unrealizedNetPnl
    const availableBalance = Math.max(0, equity - usedMargin)
    const todayNetPnl = Number((214.3 + unrealizedNetPnl * 0.25).toFixed(2))
    const approvedSimCount = registry.filter(
      (r) => r.status === 'Approved (Simulated)',
    ).length
    const pendingOrdersCount = orders.filter(
      (o) => o.state === 'Pending (Sim)',
    ).length

    return {
      equity,
      availableBalance,
      usedMargin,
      realizedNetPnl,
      unrealizedNetPnl,
      todayNetPnl,
      approvedSimCount,
      pendingOrdersCount,
    }
  }, [registry, positions, orders])

  const handleChangeDraft = (
    next: LiveDeploymentReviewDraft,
    riskChanged?: boolean,
  ) => {
    setDraft(next)
    if (riskChanged) {
      appendAudit(
        'Risk configuration change',
        'info',
        'Demo Operator',
        `Updated deployment draft for ${next.strategyName}: ${next.riskProfile} profile, ${formatCurrency(next.proposedCapitalUsd)} proposed allocation.`,
      )
    }
  }

  const handleSubmitForReview = () => {
    if (deploymentLocked) return
    const checks =
      INITIAL_LIVE_ELIGIBILITY_MAP[draft.strategyId] ??
      INITIAL_LIVE_ELIGIBILITY_MAP['strat-btc-momentum']
    const nonAdminPassed = checks
      .filter((c) => c.id !== 'el-6')
      .every((c) => c.status === 'PASS')

    const nextStatus = nonAdminPassed ? 'Awaiting Approval' : 'Not Eligible'
    const newRow: LiveStrategyRegistryRow = {
      id: `lreg-${Date.now()}`,
      strategyId: draft.strategyId,
      strategyName: draft.strategyName,
      immutableVersion: draft.immutableVersion,
      versionHash: draft.versionHash,
      instrument: draft.instrument,
      direction: draft.direction,
      timeframe: draft.timeframe,
      status: nextStatus,
      allocatedCapitalUsd: draft.proposedCapitalUsd,
      netPnl: 0,
      drawdownPct: 0,
      lastActivity: nowStamp(),
      eligibleForApproval: nonAdminPassed,
    }

    setRegistry((prev) => [newRow, ...prev])
    appendAudit(
      'Deployment review',
      nonAdminPassed ? 'info' : 'warning',
      'Demo Operator',
      `Submitted ${draft.strategyName} (${draft.immutableVersion}) for manual review — Registry status: ${nextStatus} (never auto-activated).`,
    )
  }

  const handleApproveSimulated = (id: string) => {
    if (deploymentLocked) return
    const target = registry.find((r) => r.id === id)
    if (!target || !target.eligibleForApproval) return
    setRegistry((prev) =>
      prev.map((r) =>
        r.id === id
          ? { ...r, status: 'Approved (Simulated)', lastActivity: nowStamp() }
          : r,
      ),
    )
    appendAudit(
      'Approval decision',
      'success',
      'Sandbox Admin (Demo)',
      `Marked ${target.strategyName} (${target.immutableVersion}) as Approved (Simulated) — execution remains disabled.`,
    )
  }

  const handleRejectSimulated = (id: string) => {
    const target = registry.find((r) => r.id === id)
    if (!target) return
    setRegistry((prev) =>
      prev.map((r) =>
        r.id === id
          ? { ...r, status: 'Not Eligible', lastActivity: nowStamp() }
          : r,
      ),
    )
    appendAudit(
      'Approval decision',
      'danger',
      'Sandbox Admin (Demo)',
      `Denied simulated live approval for ${target.strategyName} (${target.immutableVersion}).`,
    )
  }

  const handleTogglePause = (id: string) => {
    const target = registry.find((r) => r.id === id)
    if (!target) return
    const nextStatus =
      target.status === 'Paused' ? 'Approved (Simulated)' : 'Paused'
    if (nextStatus === 'Approved (Simulated)' && deploymentLocked) return

    setRegistry((prev) =>
      prev.map((r) =>
        r.id === id ? { ...r, status: nextStatus, lastActivity: nowStamp() } : r,
      ),
    )
    appendAudit(
      'Strategy pause/resume',
      nextStatus === 'Paused' ? 'warning' : 'info',
      'Demo Operator',
      `${target.strategyName} (${target.immutableVersion}) transitioned to ${nextStatus} in UI registry.`,
    )
  }

  const handleRetire = (id: string) => {
    const target = registry.find((r) => r.id === id)
    if (!target) return
    setRegistry((prev) =>
      prev.map((r) =>
        r.id === id
          ? {
            ...r,
            status: 'Retired',
            allocatedCapitalUsd: 0,
            lastActivity: nowStamp(),
          }
          : r,
      ),
    )
    appendAudit(
      'Strategy pause/resume',
      'warning',
      'Demo Operator',
      `Retired ${target.strategyName} (${target.immutableVersion}) in simulated registry.`,
    )
  }

  const handleManualExitPosition = (positionId: string) => {
    const target = positions.find((p) => p.id === positionId)
    if (!target) return
    setPositions((prev) => prev.filter((p) => p.id !== positionId))
    setRegistry((prev) => {
      const targetRow =
        prev.find(
          (r) =>
            r.strategyName === target.strategyName && r.status !== 'Retired',
        ) ?? prev.find((r) => r.strategyName === target.strategyName)
      if (!targetRow) return prev
      return prev.map((r) =>
        r.id === targetRow.id
          ? {
              ...r,
              netPnl: Number((r.netPnl + target.netPnl).toFixed(2)),
              lastActivity: nowStamp(),
            }
          : r,
      )
    })
    setOrders((prev) => [
      {
        id: `lord-${Date.now()}`,
        strategyName: target.strategyName,
        instrument: target.instrument,
        pair: target.pair,
        side: target.side,
        orderType: 'Manual Exit (Sim)',
        quantityLabel: target.quantityLabel,
        price: target.simulatedMarkPrice,
        feesUsd: target.feesUsd,
        netPnl: target.netPnl,
        state: 'Completed (Sim)',
        timestamp: nowStamp(),
      },
      ...prev,
    ])
    appendAudit(
      'Manual exit',
      'warning',
      'Demo Operator',
      `Simulated manual exit on ${target.pair} (${target.quantityLabel}) @ ${formatCurrency(target.simulatedMarkPrice)} (Net ${formatCurrency(target.netPnl, true)}).`,
    )
  }

  const handleCancelPendingOrder = (orderId: string) => {
    const target = orders.find((o) => o.id === orderId)
    if (!target) return
    setOrders((prev) =>
      prev.map((o) =>
        o.id === orderId
          ? {
            ...o,
            state: 'Cancelled (Sim)',
            reason: 'Cancelled by user in Live UI prototype.',
          }
          : o,
      ),
    )
    appendAudit(
      'Emergency action',
      'warning',
      'Demo Operator',
      `Cancelled simulated pending order ${target.id} (${target.pair} ${target.side}).`,
    )
  }

  const handleToggleDisableNewEntries = () => {
    const next = !newEntriesDisabled
    setNewEntriesDisabled(next)
    appendAudit(
      'Emergency action',
      next ? 'warning' : 'info',
      'Demo Operator',
      next
        ? 'Disabled simulated new entry orders in Live UI prototype.'
        : 'Re-enabled simulated new entry preview toggle (execution still disabled).',
    )
  }

  const handleCancelPendingEntryOrders = () => {
    const count = orders.filter((o) => o.state === 'Pending (Sim)').length
    if (count === 0) return
    setOrders((prev) =>
      prev.map((o) =>
        o.state === 'Pending (Sim)'
          ? {
            ...o,
            state: 'Cancelled (Sim)',
            reason: 'Cancelled by simulated Emergency Cancel Pending Entries control.',
          }
          : o,
      ),
    )
    appendAudit(
      'Emergency action',
      'danger',
      'Demo Operator',
      `Emergency action cancelled ${count} simulated pending entry order(s) (no real exchange effect).`,
    )
  }

  const handleEmergencyCloseSimulation = () => {
    const count = positions.length
    const closedPositions = [...positions]
    setPositions([])
    if (closedPositions.length > 0) {
      const stamp = nowStamp()
      setOrders((prev) => [
        ...closedPositions.map((pos, idx) => ({
          id: `lord-${Date.now()}-${idx}`,
          strategyName: pos.strategyName,
          instrument: pos.instrument,
          pair: pos.pair,
          side: pos.side,
          orderType: 'Emergency Exit (Sim)',
          quantityLabel: pos.quantityLabel,
          price: pos.simulatedMarkPrice,
          feesUsd: pos.feesUsd,
          netPnl: pos.netPnl,
          state: 'Completed (Sim)' as const,
          timestamp: stamp,
        })),
        ...prev,
      ])
    }
    setRegistry((prev) => {
      const next = prev.map((r) =>
        r.status === 'Approved (Simulated)'
          ? { ...r, status: 'Paused' as const, lastActivity: nowStamp() }
          : r,
      )
      for (const pos of closedPositions) {
        const idx = next.findIndex((r) => r.strategyName === pos.strategyName)
        if (idx !== -1) {
          next[idx] = {
            ...next[idx],
            netPnl: Number((next[idx].netPnl + pos.netPnl).toFixed(2)),
          }
        }
      }
      return next
    })
    setNewEntriesDisabled(true)
    appendAudit(
      'Emergency action',
      'danger',
      'Demo Operator',
      `Emergency Close Simulation executed: cleared ${count} simulated position(s) and paused simulated strategies.`,
    )
  }

  const handleVerifySimulatedExposure = () => {
    const totalMargin = positions.reduce((s, p) => s + p.usedMarginUsd, 0)
    const msg = `Exposure Verified (SIMULATED DEMO DATA): ${positions.length} open simulated positions using ${formatCurrency(totalMargin)} margin (${((totalMargin / Math.max(1, dashboardMetrics.equity)) * 100).toFixed(1)}% of simulated equity).`
    setExposureSummaryText(msg)
    appendAudit(
      'Emergency action',
      'info',
      'Risk Engine (Demo)',
      msg,
    )
  }

  const handleToggleLockDeployment = () => {
    const next = !deploymentLocked
    setDeploymentLocked(next)
    if (next) {
      setRegistry((prev) =>
        prev.map((r) =>
          r.status === 'Approved (Simulated)'
            ? { ...r, status: 'Paused', lastActivity: nowStamp() }
            : r,
        ),
      )
    }
    appendAudit(
      'Emergency action',
      next ? 'danger' : 'info',
      'Sandbox Admin (Demo)',
      next
        ? 'Locked deployment queue pending manual review; paused simulated registry strategies.'
        : 'Unlocked deployment review queue in UI prototype.',
    )
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Live Trading"
        description="Safety-gated live deployment review, registry, and simulated execution monitor."
        badge="SIMULATED DEMO DATA • NOT CONNECTED"
        actions={
          <StatusIndicator
            label="Execution Engine"
            value="DISABLED"
            tone="danger"
          />
        }
      />

      {/* 2. Prominent Live Trading Safety Header */}
      <LiveSafetyHeader />

      {/* 1. Live Trading Dashboard (8 KPI Cards) */}
      <section
        aria-label="Live trading dashboard KPI summary"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4"
      >
        <MetricCard
          label="Live Portfolio Equity"
          value={formatCurrency(dashboardMetrics.equity)}
          delta="SIMULATED"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Not a real account"
          icon={<Wallet className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Available Balance"
          value={formatCurrency(dashboardMetrics.availableBalance)}
          delta="Demo Ledger"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Virtual free funds"
          icon={<DollarSign className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Used Margin"
          value={formatCurrency(dashboardMetrics.usedMargin)}
          delta={`${positions.length} pos`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Simulated margin"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Realized Net P&L"
          value={formatCurrency(dashboardMetrics.realizedNetPnl, true)}
          delta="Sim History"
          deltaTone={dashboardMetrics.realizedNetPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Preview only"
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Unrealized Net P&L"
          value={formatCurrency(dashboardMetrics.unrealizedNetPnl, true)}
          delta="Open Sim"
          deltaTone={dashboardMetrics.unrealizedNetPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Mock mark prices"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Today's Net P&L"
          value={formatCurrency(dashboardMetrics.todayNetPnl, true)}
          delta="Demo Day"
          deltaTone={dashboardMetrics.todayNetPnl >= 0 ? 'profit' : 'loss'}
          sublabel="SIMULATED DEMO DATA • Not real profit"
          icon={<TrendingUp className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Open Positions"
          value={String(positions.length)}
          delta={`${dashboardMetrics.pendingOrdersCount} pending`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • No real exposure"
          icon={<Briefcase className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Active Live Strategies"
          value={`0 Real (${dashboardMetrics.approvedSimCount} Sim)`}
          delta="Disabled"
          deltaTone="loss"
          sublabel="SIMULATED DEMO DATA • Execution disabled"
          icon={<Zap className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* 8. Simulated Emergency Controls */}
      <LiveEmergencyControls
        newEntriesDisabled={newEntriesDisabled}
        deploymentLocked={deploymentLocked}
        pendingOrdersCount={dashboardMetrics.pendingOrdersCount}
        openPositionsCount={positions.length}
        exposureSummaryText={exposureSummaryText}
        onToggleDisableNewEntries={handleToggleDisableNewEntries}
        onCancelPendingEntryOrders={handleCancelPendingEntryOrders}
        onEmergencyCloseSimulation={handleEmergencyCloseSimulation}
        onVerifySimulatedExposure={handleVerifySimulatedExposure}
        onToggleLockDeployment={handleToggleLockDeployment}
      />

      {/* 3 & 4. Live Deployment Approval Gate & Deployment Review */}
      <LiveApprovalGateAndReview
        draft={draft}
        deploymentLocked={deploymentLocked}
        onChangeDraft={handleChangeDraft}
        onSubmitForReview={handleSubmitForReview}
      />

      {/* 5. Live Strategy Registry */}
      <LiveStrategyRegistry
        registry={registry}
        deploymentLocked={deploymentLocked}
        onApproveSimulated={handleApproveSimulated}
        onRejectSimulated={handleRejectSimulated}
        onTogglePause={handleTogglePause}
        onRetire={handleRetire}
      />

      {/* Tabs for Positions & Orders / Analytics / Audit & Safety */}
      <div
        role="tablist"
        aria-label="Live trading inspection tabs"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'positions_orders'}
          onClick={() => setActiveTab('positions_orders')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${activeTab === 'positions_orders'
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
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${activeTab === 'analytics'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
            }`}
        >
          Live Performance Analytics (Net P&L)
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'audit'}
          onClick={() => setActiveTab('audit')}
          className={`inline-flex items-center gap-1.5 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${activeTab === 'audit'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
            }`}
        >
          <ShieldAlert className="h-3.5 w-3.5" aria-hidden="true" />
          <span>Audit & Safety Log ({auditLog.length})</span>
        </button>
      </div>

      {activeTab === 'positions_orders' && (
        <LivePositionsAndOrdersPanel
          positions={positions}
          orders={orders}
          onManualExitPosition={handleManualExitPosition}
          onCancelPendingOrder={handleCancelPendingOrder}
        />
      )}

      {activeTab === 'analytics' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Live Performance Analytics..." />}>
          <LivePerformanceAnalytics registry={registry} />
        </Suspense>
      )}

      {activeTab === 'audit' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Audit & Safety Log..." />}>
          <LiveAuditLogPanel entries={auditLog} />
        </Suspense>
      )}
    </div>
  )
}
