import {
  Activity,
  AlertTriangle,
  CheckCircle2,
  Clock,
  DollarSign,
  Info,
  Layers,
  ReceiptText,
  XCircle,
} from 'lucide-react'
import { lazy, Suspense, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { LoadingFallback } from '../components/LoadingFallback'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { OrderDetailsDrawer } from '../components/orders/OrderDetailsDrawer'
import {
  OrdersSafetyAndFilters,
  type OrdersFilterState,
} from '../components/orders/OrdersSafetyAndFilters'
import { OrdersTable } from '../components/orders/OrdersTable'

const ExecutionEventLogPanel = lazy(() =>
  import('../components/orders/ExecutionEventLogPanel').then((m) => ({
    default: m.ExecutionEventLogPanel,
  })),
)
const ExecutionQualityAnalytics = lazy(() =>
  import('../components/orders/ExecutionQualityAnalytics').then((m) => ({
    default: m.ExecutionQualityAnalytics,
  })),
)
const ReconciliationCenterPanel = lazy(() =>
  import('../components/orders/ReconciliationCenterPanel').then((m) => ({
    default: m.ReconciliationCenterPanel,
  })),
)
import {
  getOrderAvgSlippageBps,
  getOrderFillFeesUsd,
  INITIAL_EXECUTION_EVENTS,
  INITIAL_MANAGED_ORDERS,
} from '../services/mockOrdersData'
import type {
  ExecutionEventRecord,
  ExecutionEventType,
  ManagedOrder,
} from '../types/orders'
import { formatCurrency } from '../utils/formatters'

type OrdersTab = 'blotter' | 'reconciliation' | 'analytics' | 'events'

const INITIAL_FILTERS: OrdersFilterState = {
  search: '',
  mode: 'ALL',
  instrument: 'ALL',
  status: 'ALL',
  strategy: 'ALL',
  startDate: '',
  endDate: '',
}

function nowFullStamp(): string {
  return new Date().toISOString().replace('T', ' ').slice(0, 19)
}

function nowShortTime(): string {
  return new Date().toISOString().slice(11, 19)
}

export function OrdersExecutionsPage() {
  const navigate = useNavigate()
  const [orders, setOrders] = useState<ManagedOrder[]>(INITIAL_MANAGED_ORDERS)
  const [events, setEvents] = useState<ExecutionEventRecord[]>(
    INITIAL_EXECUTION_EVENTS,
  )
  const [filters, setFilters] = useState<OrdersFilterState>(INITIAL_FILTERS)
  const [selectedOrderId, setSelectedOrderId] = useState<string | null>(null)
  const [reconcileTarget, setReconcileTarget] = useState<ManagedOrder | null>(
    null,
  )
  const [staleDataWarning, setStaleDataWarning] = useState(true)
  const [activeTab, setActiveTab] = useState<OrdersTab>('blotter')

  const strategyOptions = useMemo(
    () => Array.from(new Set(orders.map((o) => o.strategyName))),
    [orders],
  )

  const filteredOrders = useMemo(() => {
    const q = filters.search.trim().toLowerCase()
    return orders.filter((o) => {
      if (filters.mode !== 'ALL' && o.tradingMode !== filters.mode) return false
      if (filters.instrument !== 'ALL' && o.instrument !== filters.instrument) {
        return false
      }
      if (filters.status !== 'ALL' && o.status !== filters.status) return false
      if (filters.strategy !== 'ALL' && o.strategyName !== filters.strategy) {
        return false
      }
      if (filters.startDate && o.createdDate < filters.startDate) return false
      if (filters.endDate && o.createdDate > filters.endDate) return false
      if (!q) return true
      return (
        o.id.toLowerCase().includes(q) ||
        o.strategyName.toLowerCase().includes(q) ||
        o.pair.toLowerCase().includes(q)
      )
    })
  }, [orders, filters])

  const selectedOrder = useMemo(
    () => orders.find((o) => o.id === selectedOrderId) ?? null,
    [orders, selectedOrderId],
  )

  const kpis = useMemo(() => {
    const total = orders.length
    const filled = orders.filter((o) => o.status === 'FILLED').length
    const partial = orders.filter((o) => o.status === 'PARTIALLY_FILLED').length
    const pending = orders.filter(
      (o) =>
        o.status === 'CREATED' ||
        o.status === 'SUBMITTED' ||
        o.status === 'ACKNOWLEDGED',
    ).length
    const pendingEntries = orders.filter(
      (o) =>
        o.intent === 'Entry' &&
        (o.status === 'CREATED' ||
          o.status === 'SUBMITTED' ||
          o.status === 'ACKNOWLEDGED' ||
          o.status === 'PARTIALLY_FILLED'),
    ).length
    const rejected = orders.filter((o) => o.status === 'REJECTED').length
    const cancelled = orders.filter((o) => o.status === 'CANCELLED').length
    const expired = orders.filter((o) => o.status === 'EXPIRED').length
    const totalFees = orders.reduce((s, o) => s + getOrderFillFeesUsd(o), 0)

    const executedSlippages = orders
      .map((o) => getOrderAvgSlippageBps(o))
      .filter((v): v is number => v !== null)
    const avgSlippageBps =
      executedSlippages.length > 0
        ? executedSlippages.reduce((s, v) => s + v, 0) /
          executedSlippages.length
        : 0

    const duplicateCount = orders.filter((o) => Boolean(o.duplicateWarning)).length
    const unknownCount = orders.filter((o) => o.status === 'UNKNOWN').length
    const reconcileNeededCount = orders.filter(
      (o) =>
        o.status === 'UNKNOWN' ||
        o.reconciliationStatus === 'Awaiting Reconciliation' ||
        o.reconciliationStatus === 'Mismatch Detected',
    ).length

    return {
      total,
      filled,
      partial,
      pending,
      pendingEntries,
      rejected,
      cancelled,
      expired,
      totalFees,
      avgSlippageBps,
      duplicateCount,
      unknownCount,
      reconcileNeededCount,
    }
  }, [orders])

  const pushEvent = (
    orderId: string,
    instrument: ManagedOrder['instrument'],
    eventType: ExecutionEventType,
    severity: ExecutionEventRecord['severity'],
    detail: string,
  ) => {
    setEvents((prev) => [
      {
        id: `eev-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
        timestamp: nowFullStamp(),
        orderId,
        instrument,
        eventType,
        severity,
        detail,
      },
      ...prev,
    ])
  }

  const handleCancelOrder = (orderId: string) => {
    const target = orders.find((o) => o.id === orderId)
    if (!target || target.status === 'UNKNOWN') return
    const stamp = nowFullStamp()
    setOrders((prev) =>
      prev.map((o) =>
        o.id === orderId
          ? {
              ...o,
              status: 'CANCELLED',
              remainingQuantity: 0,
              updatedTime: stamp,
              lifecycle: [
                ...o.lifecycle,
                {
                  state: 'CANCELLED',
                  timestamp: nowShortTime(),
                  detail: 'Cancelled by user in frontend simulation.',
                },
              ],
              auditNotes: [
                'Simulated cancel applied in local UI state.',
                ...o.auditNotes,
              ],
            }
          : o,
      ),
    )
    pushEvent(
      target.id,
      target.instrument,
      'Cancelled',
      'info',
      `${target.id} (${target.pair}) cancelled in frontend simulation.`,
    )
  }

  const handleCancelPendingEntries = () => {
    const targets = orders.filter(
      (o) =>
        o.intent === 'Entry' &&
        (o.status === 'CREATED' ||
          o.status === 'SUBMITTED' ||
          o.status === 'ACKNOWLEDGED' ||
          o.status === 'PARTIALLY_FILLED'),
    )
    if (targets.length === 0) return

    const targetIds = new Set(targets.map((t) => t.id))
    const stamp = nowFullStamp()
    setOrders((prev) =>
      prev.map((o) =>
        targetIds.has(o.id)
          ? {
              ...o,
              status: 'CANCELLED',
              remainingQuantity: 0,
              updatedTime: stamp,
              lifecycle: [
                ...o.lifecycle,
                {
                  state: 'CANCELLED',
                  timestamp: nowShortTime(),
                  detail: 'Cancelled via Cancel Pending Entries safety control.',
                },
              ],
              auditNotes: [
                'Cancelled by simulated Cancel Pending Entries control.',
                ...o.auditNotes,
              ],
            }
          : o,
      ),
    )

    for (const t of targets) {
      pushEvent(
        t.id,
        t.instrument,
        'Cancelled',
        'warning',
        `Pending entry ${t.id} (${t.pair}) cancelled via safety control.`,
      )
    }
  }

  const handleOpenReconcile = (order: ManagedOrder) => {
    setReconcileTarget(order)
    setActiveTab('reconciliation')
  }

  const handleResolveReconciliation = (
    orderId: string,
    resolution: 'FILLED' | 'CANCELLED',
  ) => {
    const target = orders.find((o) => o.id === orderId)
    if (!target) return
    const stamp = nowFullStamp()

    setOrders((prev) =>
      prev.map((o) => {
        if (o.id !== orderId) return o
        const filledQty = resolution === 'FILLED' ? o.quantity : o.filledQuantity
        const avgPrice =
          resolution === 'FILLED'
            ? (o.simulatedAvgFillPrice ?? o.requestedPrice)
            : o.simulatedAvgFillPrice
        const nextFills =
          resolution === 'FILLED' && o.fills.length === 0 && avgPrice !== null
            ? [
                {
                  id: `f-rec-${Date.now()}`,
                  timestamp: nowShortTime(),
                  qty: o.quantity,
                  price: avgPrice,
                  feeUsd: o.feesUsd,
                  slippageBps: o.slippageBps,
                },
              ]
            : o.fills
        return {
          ...o,
          status: resolution,
          filledQuantity: filledQty,
          remainingQuantity: 0,
          simulatedAvgFillPrice: avgPrice,
          fills: nextFills,
          reconciliationStatus: 'Resolved (Demo)',
          duplicateWarning: undefined,
          updatedTime: stamp,
          lifecycle: [
            ...o.lifecycle,
            {
              state: resolution,
              timestamp: nowShortTime(),
              detail: `Reconciled as ${resolution} in simulated demo ledger.`,
            },
          ],
          auditNotes: [
            `Reconciled manually as ${resolution} (DEMO DATA).`,
            ...o.auditNotes,
          ],
        }
      }),
    )

    pushEvent(
      target.id,
      target.instrument,
      'Reconciliation completed',
      'success',
      `Reconciled ${target.id} (${target.pair}) as ${resolution} in simulated demo ledger.`,
    )
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Orders & Executions"
        description="Inspect simulated order lifecycles, execution quality analytics, event logs, and UNKNOWN order reconciliation."
        badge="SIMULATED DEMO DATA"
        actions={
          <StatusIndicator
            label="Order Router"
            value="Simulated / Offline"
            tone="neutral"
          />
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          All orders, fills, slippage, and reconciliation states are client-side simulations. No real exchange orders are sent and automatic retries are disabled.
        </span>
      </div>

      {/* 1. Orders Dashboard (8 KPI Cards) */}
      <section
        aria-label="Orders and executions KPI summary"
        className="grid gap-3.5 sm:grid-cols-2 lg:grid-cols-4"
      >
        <MetricCard
          label="Total Orders"
          value={String(kpis.total)}
          delta={`${kpis.unknownCount} UNKNOWN`}
          deltaTone={kpis.unknownCount > 0 ? 'loss' : 'neutral'}
          sublabel="SIMULATED DEMO DATA • Full blotter"
          icon={<ReceiptText className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Filled Orders"
          value={String(kpis.filled)}
          delta="FILLED"
          deltaTone="profit"
          sublabel="SIMULATED DEMO DATA • Completed fills"
          icon={<CheckCircle2 className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Partially Filled"
          value={String(kpis.partial)}
          delta="PARTIALLY_FILLED"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Open remainder"
          icon={<Layers className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Pending Orders"
          value={String(kpis.pending)}
          delta="CREATED / SUB / ACK"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Pre-fill queue"
          icon={<Clock className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Rejected Orders"
          value={String(kpis.rejected)}
          delta="REJECTED"
          deltaTone={kpis.rejected > 0 ? 'loss' : 'neutral'}
          sublabel="SIMULATED DEMO DATA • Safety blocked"
          icon={<AlertTriangle className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Cancelled / Expired"
          value={String(kpis.cancelled + kpis.expired)}
          delta={`${kpis.cancelled} CAN • ${kpis.expired} EXP`}
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Closed unfilled"
          icon={<XCircle className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Total Execution Fees"
          value={formatCurrency(kpis.totalFees)}
          delta="Simulated"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Across fills"
          icon={<DollarSign className="h-4 w-4" aria-hidden="true" />}
        />
        <MetricCard
          label="Avg Simulated Slippage"
          value={`${kpis.avgSlippageBps.toFixed(2)} bps`}
          delta="Price delta"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Requested vs fill"
          icon={<Activity className="h-4 w-4" aria-hidden="true" />}
        />
      </section>

      {/* Workspace Tabs */}
      <div
        role="tablist"
        aria-label="Orders and executions sections"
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
          Orders Blotter ({filteredOrders.length})
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'reconciliation'}
          onClick={() => setActiveTab('reconciliation')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'reconciliation'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Reconciliation Center ({kpis.reconcileNeededCount} pending)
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
          Execution Quality Analytics
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'events'}
          onClick={() => setActiveTab('events')}
          className={`rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'events'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          Execution Event Log ({events.length})
        </button>
      </div>

      {activeTab === 'blotter' && (
        <div className="space-y-6">
          <OrdersSafetyAndFilters
            filters={filters}
            strategyOptions={strategyOptions}
            pendingEntriesCount={kpis.pendingEntries}
            duplicateCount={kpis.duplicateCount}
            unknownCount={kpis.unknownCount}
            rejectedCount={kpis.rejected}
            staleDataWarning={staleDataWarning}
            onChangeFilters={setFilters}
            onResetFilters={() => setFilters(INITIAL_FILTERS)}
            onToggleStaleData={() => setStaleDataWarning((prev) => !prev)}
            onCancelPendingEntries={handleCancelPendingEntries}
          />

          <OrdersTable
            orders={filteredOrders}
            selectedOrderId={selectedOrderId}
            onSelectOrder={(ord) => setSelectedOrderId(ord.id)}
            onCancelOrder={handleCancelOrder}
            onOpenReconcile={handleOpenReconcile}
          />
        </div>
      )}

      {activeTab === 'reconciliation' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Reconciliation Center..." />}>
          <ReconciliationCenterPanel
            orders={orders}
            reconcileTarget={reconcileTarget}
            onSelectReconcileTarget={setReconcileTarget}
            onResolveReconciliation={handleResolveReconciliation}
          />
        </Suspense>
      )}

      {activeTab === 'analytics' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Execution Quality Analytics..." />}>
          <ExecutionQualityAnalytics orders={orders} />
        </Suspense>
      )}

      {activeTab === 'events' && (
        <Suspense fallback={<LoadingFallback compact label="Loading Execution Event Log..." />}>
          <ExecutionEventLogPanel events={events} />
        </Suspense>
      )}

      {/* 4. Order Details Drawer */}
      <OrderDetailsDrawer
        order={selectedOrder}
        onClose={() => setSelectedOrderId(null)}
        onNavigatePositions={() => navigate('/positions')}
        onOpenReconcile={(ord) => {
          setSelectedOrderId(null)
          handleOpenReconcile(ord)
        }}
      />
    </div>
  )
}
