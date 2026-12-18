import { AlertTriangle, CheckCircle2, ReceiptText, RefreshCw } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { useDemoAuth } from '../context/demoAuth'
import { paperTradingApi } from '../services/paperTradingApi'
import { portfolioApi } from '../services/portfolioApi'
import type {
  PaperOrderFillResponse,
  PaperOrderResponse,
  PortfolioResponse,
} from '../types/backendDomain'
import {
  formatDecimalQuantity,
  formatNotificationTimestampIst,
} from '../utils/formatters'

export function OrdersExecutionsPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('PORTFOLIO_READ')
  const canManageOrders = hasBackendSession && hasPermission('PAPER_TRADE_EXECUTE')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [actionError, setActionError] = useState<string | null>(null)
  const [portfolios, setPortfolios] = useState<PortfolioResponse[]>([])
  const [selectedPortfolioUuid, setSelectedPortfolioUuid] = useState<string>('')
  const [orders, setOrders] = useState<PaperOrderResponse[]>([])
  const [selectedOrder, setSelectedOrder] = useState<PaperOrderResponse | null>(null)
  const [fills, setFills] = useState<PaperOrderFillResponse[]>([])
  const [isLoadingFills, setIsLoadingFills] = useState(false)

  const requestSeqRef = useRef(0)

  const loadOrders = useCallback(async (overrideUuid?: string) => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage('Sign in with a backend account to load persisted orders and fills.')
      return
    }
    if (!canRead) {
      setViewState('unauthorized')
      setErrorMessage('Missing PORTFOLIO_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
    setActionError(null)
    try {
      const portfolioPage = await portfolioApi.listPortfolios({ page: 0, size: 20 })
      if (seq !== requestSeqRef.current) return
      setPortfolios(portfolioPage.items)

      const chosen =
        portfolioPage.items.find((p) => p.externalUuid === (overrideUuid || selectedPortfolioUuid)) ??
        portfolioPage.items.find((p) => p.accountScope === 'PAPER' && p.active) ??
        portfolioPage.items[0] ??
        null

      if (!chosen) {
        setOrders([])
        setViewState('empty')
        setErrorMessage('No persisted portfolio found. Initialize a paper portfolio first.')
        return
      }

      setSelectedPortfolioUuid(chosen.externalUuid)
      const orderPage = await paperTradingApi.listOrders(chosen.externalUuid, {
        page: 0,
        size: 50,
      })
      if (seq !== requestSeqRef.current) return
      setOrders(orderPage.items)
      setViewState('ready')
    } catch (error) {
      if (seq !== requestSeqRef.current) return
      const classified = classifyApiError(error)
      setViewState(classified.state)
      setErrorMessage(classified.message)
    }
  }, [hasBackendSession, canRead, selectedPortfolioUuid])

  useEffect(() => {
    let cancelled = false
    void Promise.resolve().then(() => {
      if (!cancelled) {
        void loadOrders()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadOrders])

  const handleInspectFills = async (order: PaperOrderResponse) => {
    setSelectedOrder(order)
    setIsLoadingFills(true)
    try {
      const fillPage = await paperTradingApi.listOrderFills(order.externalUuid)
      setFills(fillPage.items)
    } catch (error) {
      setActionError(classifyApiError(error).message)
    } finally {
      setIsLoadingFills(false)
    }
  }

  const handleCancelOrder = async (orderUuid: string) => {
    if (!canManageOrders) return
    setActionError(null)
    try {
      await paperTradingApi.cancelOrder(orderUuid, 'Cancelled by user from Orders UI')
      await loadOrders()
    } catch (error) {
      setActionError(classifyApiError(error).message)
    }
  }

  const stats = useMemo(() => {
    const filled = orders.filter((o) => o.status === 'FILLED').length
    const unknown = orders.filter((o) => o.status === 'UNKNOWN' || o.ambiguousRecoveryPending).length
    return { total: orders.length, filled, unknown }
  }, [orders])

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Orders & Executions"
        description="Persisted paper execution orders, fill breakdowns, and UNKNOWN-state recovery tracking."
        badge="ORDER BLOTTER"
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {portfolios.length > 0 && (
              <select
                aria-label="Select portfolio for orders"
                value={selectedPortfolioUuid}
                onChange={(e) => {
                  const next = e.target.value
                  setSelectedPortfolioUuid(next)
                  void loadOrders(next)
                }}
                className="rounded-lg border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
              >
                {portfolios.map((p) => (
                  <option key={p.externalUuid} value={p.externalUuid}>
                    {p.portfolioName} ({p.accountScope})
                  </option>
                ))}
              </select>
            )}
            <button
              type="button"
              disabled={!canRead}
              onClick={() => void loadOrders()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:opacity-50"
            >
              <RefreshCw className="h-3.5 w-3.5" />
              Refresh
            </button>
          </div>
        }
      />

      {viewState !== 'ready' && (
        <DataStateBanner
          state={viewState}
          title={
            viewState === 'empty'
              ? 'No Portfolio Persisted'
              : viewState === 'unauthenticated'
                ? 'Backend Session Required'
                : 'Orders Load Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadOrders() : undefined}
        />
      )}

      {actionError && (
        <DataStateBanner state="error" title="Order Action Failed" message={actionError} />
      )}

      <section className="grid gap-3.5 sm:grid-cols-3">
        <MetricCard
          label="Total Orders"
          value={String(stats.total)}
          delta="Persisted ledger"
          deltaTone="neutral"
          icon={<ReceiptText className="h-4 w-4" />}
        />
        <MetricCard
          label="Filled Orders"
          value={String(stats.filled)}
          delta="Simulated execution"
          deltaTone="profit"
          icon={<CheckCircle2 className="h-4 w-4" />}
        />
        <MetricCard
          label="UNKNOWN / Ambiguous"
          value={String(stats.unknown)}
          delta={stats.unknown > 0 ? 'Recovery required' : 'Clear'}
          deltaTone={stats.unknown > 0 ? 'loss' : 'profit'}
          icon={<AlertTriangle className="h-4 w-4" />}
        />
      </section>

      <div className="grid gap-4 xl:grid-cols-12">
        <ChartCard
          title="Order Blotter"
          subtitle="Click any order to inspect persisted fill execution records"
          badge={`${orders.length} ORDERS`}
          className="xl:col-span-7"
        >
          {orders.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              No persisted orders recorded yet.
            </p>
          ) : (
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                  <tr>
                    <th className="py-2 pr-3">Symbol</th>
                    <th className="py-2 pr-3">Type / Side</th>
                    <th className="py-2 pr-3">Status</th>
                    <th className="py-2 pr-3">Filled / Qty</th>
                    <th className="py-2 pr-3">Actions</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-[#252c38]/60">
                  {orders.map((ord) => (
                    <tr
                      key={ord.externalUuid}
                      onClick={() => void handleInspectFills(ord)}
                      className="cursor-pointer hover:bg-[#181d26]"
                    >
                      <td className="py-2.5 pr-3 font-mono font-semibold text-slate-100">
                        {ord.instrumentSymbol}
                      </td>
                      <td className="py-2.5 pr-3 font-mono text-slate-300">
                        {ord.orderType} • {ord.direction}
                      </td>
                      <td className="py-2.5 pr-3 font-mono text-slate-200">{ord.status}</td>
                      <td className="py-2.5 pr-3 font-mono text-slate-300">
                        {formatDecimalQuantity(ord.filledQuantity)} /{' '}
                        {formatDecimalQuantity(ord.quantity)}
                      </td>
                      <td
                        className="py-2.5 pr-3"
                        onClick={(e) => e.stopPropagation()}
                      >
                        {canManageOrders &&
                          (ord.status === 'ACKNOWLEDGED' ||
                            ord.status === 'PARTIALLY_FILLED') && (
                            <button
                              type="button"
                              onClick={() => void handleCancelOrder(ord.externalUuid)}
                              className="rounded border border-[#ef4444]/35 bg-[#ef4444]/10 px-2 py-0.5 text-[11px] text-[#fca5a5]"
                            >
                              Cancel
                            </button>
                          )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </ChartCard>

        <ChartCard
          title="Execution Fill Details"
          subtitle={
            selectedOrder
              ? `Order ${selectedOrder.clientOrderId} (${selectedOrder.instrumentSymbol})`
              : 'Select an order row to load fills'
          }
          badge={`${fills.length} FILLS`}
          className="xl:col-span-5"
        >
          {!selectedOrder ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              Select any persisted order to view individual execution fills and fees.
            </p>
          ) : isLoadingFills ? (
            <p className="p-6 text-center text-xs text-slate-400">Loading fills...</p>
          ) : fills.length === 0 ? (
            <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
              Zero fills recorded for order {selectedOrder.clientOrderId}.
            </p>
          ) : (
            <ul className="space-y-2 text-xs">
              {fills.map((fill) => (
                <li
                  key={fill.externalUuid}
                  className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-3"
                >
                  <div className="flex justify-between font-mono">
                    <span className="font-semibold text-[#9fe870]">
                      Fill #{fill.fillSequence} • Qty {formatDecimalQuantity(fill.fillQty)}
                    </span>
                    <span className="text-slate-300">
                      Price {formatDecimalQuantity(fill.fillPrice, 2)}
                    </span>
                  </div>
                  <div className="mt-1 flex justify-between font-mono text-[11px] text-slate-400">
                    <span>Fee: {formatDecimalQuantity(fill.simulatedFee, 4)}</span>
                    <span>{formatNotificationTimestampIst(fill.filledAtUtc)}</span>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </ChartCard>
      </div>
    </div>
  )
}
