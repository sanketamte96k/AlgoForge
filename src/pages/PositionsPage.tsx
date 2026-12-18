import { Briefcase, Layers, RefreshCw, TrendingUp } from 'lucide-react'
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { classifyApiError, type DataViewState } from '../utils/apiErrors'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { useDemoAuth } from '../context/demoAuth'
import { paperTradingApi } from '../services/paperTradingApi'
import { portfolioApi } from '../services/portfolioApi'
import type { PaperPositionResponse, PortfolioResponse } from '../types/backendDomain'
import {
  formatCurrencyAmount,
  formatDecimalQuantity,
  formatNotificationTimestampIst,
  isDecimalNegative,
  isDecimalPositive,
  sumDecimalValues,
} from '../utils/formatters'

export function PositionsPage() {
  const { hasBackendSession, hasPermission } = useDemoAuth()
  const canRead = hasBackendSession && hasPermission('PORTFOLIO_READ')

  const [viewState, setViewState] = useState<DataViewState>('loading')
  const [errorMessage, setErrorMessage] = useState('')
  const [portfolios, setPortfolios] = useState<PortfolioResponse[]>([])
  const [selectedPortfolioUuid, setSelectedPortfolioUuid] = useState<string>('')
  const [positions, setPositions] = useState<PaperPositionResponse[]>([])
  const [statusFilter, setStatusFilter] = useState<'ALL' | 'OPEN' | 'CLOSED'>('ALL')

  const requestSeqRef = useRef(0)

  const loadPositions = useCallback(async (overrideUuid?: string) => {
    if (!hasBackendSession) {
      setViewState('unauthenticated')
      setErrorMessage('Sign in with a backend account to load persisted positions.')
      return
    }
    if (!canRead) {
      setViewState('unauthorized')
      setErrorMessage('Missing PORTFOLIO_READ permission.')
      return
    }

    const seq = ++requestSeqRef.current
    setViewState('loading')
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
        setPositions([])
        setViewState('empty')
        setErrorMessage('No persisted portfolio found. Initialize a paper portfolio first.')
        return
      }

      setSelectedPortfolioUuid(chosen.externalUuid)
      const posPage = await paperTradingApi.listPositions(chosen.externalUuid, {
        page: 0,
        size: 50,
      })
      if (seq !== requestSeqRef.current) return
      setPositions(posPage.items)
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
        void loadPositions()
      }
    })
    return () => {
      cancelled = true
    }
  }, [loadPositions])

  const filtered = useMemo(() => {
    if (statusFilter === 'ALL') return positions
    return positions.filter((p) => p.status === statusFilter)
  }, [positions, statusFilter])

  const openPositions = useMemo(() => positions.filter((p) => p.status === 'OPEN'), [positions])
  const totalNetPnl = useMemo(
    () => sumDecimalValues(positions.map((p) => p.netPnlCumulative)),
    [positions],
  )
  const settlementCurrency = positions[0]?.settlementCurrency ?? 'INR'

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Positions"
        description="Persisted paper and portfolio positions with exact INR settlement P&L and USD contract price separation."
        badge="POSITION LEDGER"
        actions={
          <div className="flex flex-wrap items-center gap-2">
            {portfolios.length > 0 && (
              <select
                aria-label="Select portfolio for positions"
                value={selectedPortfolioUuid}
                onChange={(e) => {
                  const next = e.target.value
                  setSelectedPortfolioUuid(next)
                  void loadPositions(next)
                }}
                className="rounded-lg border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs text-slate-200 outline-none focus:border-[#9fe870]"
              >
                {portfolios.map((p) => (
                  <option key={p.externalUuid} value={p.externalUuid}>
                    {p.portfolioName} ({p.accountScope} • {p.reportingCurrency})
                  </option>
                ))}
              </select>
            )}
            <button
              type="button"
              disabled={!canRead}
              onClick={() => void loadPositions()}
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
                : 'Positions Load Status'
          }
          message={errorMessage}
          onRetry={viewState !== 'unauthenticated' ? () => void loadPositions() : undefined}
        />
      )}

      <section className="grid gap-3.5 sm:grid-cols-3">
        <MetricCard
          label="Open Positions"
          value={String(openPositions.length)}
          delta={`${positions.length} total`}
          deltaTone="neutral"
          icon={<Briefcase className="h-4 w-4" />}
        />
        <MetricCard
          label={`Cumulative Net P&L (${settlementCurrency})`}
          value={positions.length > 0 ? formatCurrencyAmount(totalNetPnl, settlementCurrency, true) : '—'}
          delta="Persisted settlement"
          deltaTone={
            isDecimalPositive(totalNetPnl)
              ? 'profit'
              : isDecimalNegative(totalNetPnl)
                ? 'loss'
                : 'neutral'
          }
          icon={<TrendingUp className="h-4 w-4" />}
        />
        <MetricCard
          label="Closed Positions"
          value={String(positions.filter((p) => p.status === 'CLOSED').length)}
          delta="Historical records"
          deltaTone="neutral"
          icon={<Layers className="h-4 w-4" />}
        />
      </section>

      <div className="flex items-center gap-2 text-xs">
        {(['ALL', 'OPEN', 'CLOSED'] as const).map((status) => (
          <button
            key={status}
            type="button"
            onClick={() => setStatusFilter(status)}
            className={`rounded-lg border px-3 py-1.5 font-medium ${
              statusFilter === status
                ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
            }`}
          >
            {status}
          </button>
        ))}
      </div>

      <ChartCard
        title="Persisted Position Records"
        subtitle="Entry & mark prices reflect contract quote units; P&L reflects portfolio settlement currency"
        badge={`${filtered.length} ROWS`}
      >
        {filtered.length === 0 ? (
          <p className="rounded-xl border border-dashed border-[#252c38] bg-[#0b0d10]/60 p-8 text-center text-xs text-slate-400">
            No persisted positions match this view.
          </p>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full text-left text-xs">
              <thead className="border-b border-[#252c38] text-[11px] uppercase text-slate-500">
                <tr>
                  <th className="py-2 pr-3">Instrument</th>
                  <th className="py-2 pr-3">Side / Lev</th>
                  <th className="py-2 pr-3">Status</th>
                  <th className="py-2 pr-3">Qty</th>
                  <th className="py-2 pr-3">Entry / Mark (Quote)</th>
                  <th className="py-2 pr-3">Net P&amp;L ({settlementCurrency})</th>
                  <th className="py-2 pr-3">Opened (IST)</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-[#252c38]/60">
                {filtered.map((pos) => (
                  <tr key={pos.externalUuid}>
                    <td className="py-2.5 pr-3 font-mono font-semibold text-slate-100">
                      {pos.instrumentSymbol}
                    </td>
                    <td className="py-2.5 pr-3 font-mono text-slate-300">
                      {pos.direction} • {formatDecimalQuantity(pos.leverage, 2)}x
                    </td>
                    <td className="py-2.5 pr-3 font-mono text-slate-300">{pos.status}</td>
                    <td className="py-2.5 pr-3 font-mono text-slate-300">
                      {formatDecimalQuantity(pos.quantity)}
                    </td>
                    <td className="py-2.5 pr-3 font-mono text-slate-300">
                      {formatDecimalQuantity(pos.entryPrice, 2)} /{' '}
                      {formatDecimalQuantity(pos.markPrice, 2)}
                    </td>
                    <td
                      className={`py-2.5 pr-3 font-mono font-semibold ${
                        isDecimalNegative(pos.netPnlCumulative)
                          ? 'text-[#f87171]'
                          : 'text-[#4ade80]'
                      }`}
                    >
                      {formatCurrencyAmount(pos.netPnlCumulative, pos.settlementCurrency, true)}
                    </td>
                    <td className="py-2.5 pr-3 font-mono text-[11px] text-slate-400">
                      {formatNotificationTimestampIst(pos.openedAtUtc)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </ChartCard>
    </div>
  )
}
