import { useCallback, useEffect, useState } from 'react'
import { Activity, AlertTriangle, RefreshCw, Wifi, WifiOff } from 'lucide-react'
import { ChartCard } from '../components/ChartCard'
import { DataStateBanner } from '../components/DataStateBanner'
import { NetPnlChart } from '../components/NetPnlChart'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { authSessionStore } from '../services/authSessionStore'
import {
  marketDataApi,
  type MarketDataFeedState,
  type MarketDataStatusResponse,
  type MarketTickerResponse,
} from '../services/marketDataApi'
import { classifyApiError } from '../utils/apiErrors'
import {
  formatCurrencyAmount,
  formatNotificationTimestampIst,
  formatSignedPercent,
  isDecimalNegative,
  isDecimalPositive,
} from '../utils/formatters'

const APPROVED_SYMBOLS = ['BTC', 'ETH', 'PAXG'] as const

const SYMBOL_PAIR_LABEL: Record<(typeof APPROVED_SYMBOLS)[number], string> = {
  BTC: 'BTC-PERP',
  ETH: 'ETH-PERP',
  PAXG: 'PAXG-PERP',
}

function feedBadgeStyle(state: MarketDataFeedState): string {
  switch (state) {
    case 'CONNECTED':
      return 'border-[#9fe870]/35 bg-[#9fe870]/10 text-[#9fe870]'
    case 'STALE':
    case 'RECONNECTING':
    case 'DEGRADED':
      return 'border-amber-500/35 bg-amber-500/10 text-amber-200'
    case 'UNAVAILABLE':
    case 'DISCONNECTED':
    default:
      return 'border-[#ef4444]/35 bg-[#ef4444]/10 text-[#fca5a5]'
  }
}

export function MarketWatchPage() {
  const [statusData, setStatusData] = useState<MarketDataStatusResponse | null>(null)
  const [tickers, setTickers] = useState<MarketTickerResponse[]>([])
  const [loading, setLoading] = useState(false)
  const [errorState, setErrorState] = useState<{
    state: 'unauthenticated' | 'unauthorized' | 'unavailable' | 'error'
    message: string
  } | null>(null)

  const loadMarketData = useCallback(async (signal?: AbortSignal) => {
    const authSnapshot = authSessionStore.getSnapshot()
    if (authSnapshot.mode !== 'backend' || !authSnapshot.session?.accessToken) {
      setErrorState({
        state: 'unauthenticated',
        message: 'Sign in to inspect authenticated market-data feed status and snapshots.',
      })
      return
    }
    setLoading(true)
    try {
      const [nextStatus, nextTickers] = await Promise.all([
        marketDataApi.getStatus(signal),
        marketDataApi.getTickers(signal),
      ])
      if (signal?.aborted) {
        return
      }
      setStatusData(nextStatus)
      setTickers(nextTickers)
      setErrorState(null)
    } catch (err) {
      if (signal?.aborted) {
        return
      }
      setErrorState(classifyApiError(err))
    } finally {
      if (!signal?.aborted) {
        setLoading(false)
      }
    }
  }, [])

  useEffect(() => {
    const controller = new AbortController()
    void loadMarketData(controller.signal)
    return () => controller.abort()
  }, [loadMarketData])

  useEffect(() => {
    if (!statusData?.enabled) {
      return
    }
    const timer = window.setInterval(() => {
      void loadMarketData()
    }, 5000)
    return () => window.clearInterval(timer)
  }, [statusData?.enabled, loadMarketData])

  const hasAnySnapshot = tickers.some((t) => t.lastPrice !== null && t.lastPrice !== undefined)
  const hasStaleSnapshot = tickers.some((t) => t.stale || t.feedState === 'STALE')
  const overallState = statusData?.overallState ?? 'DISABLED'
  const isFeedDisabledOrDisconnected =
    !statusData ||
    !statusData.enabled ||
    overallState === 'DISABLED' ||
    (overallState === 'DISCONNECTED' && !hasAnySnapshot)

  const headerBadge =
    errorState !== null || isFeedDisabledOrDisconnected
      ? 'MARKET DATA NOT CONNECTED'
      : hasStaleSnapshot || overallState === 'STALE'
        ? 'MARKET DATA STALE'
        : overallState

  const indicatorTone: 'success' | 'warning' | 'danger' =
    headerBadge === 'CONNECTED'
      ? 'success'
      : headerBadge === 'STALE' ||
          headerBadge === 'MARKET DATA STALE' ||
          headerBadge === 'RECONNECTING' ||
          headerBadge === 'DEGRADED'
        ? 'warning'
        : 'danger'

  const tickerBySymbol = new Map(tickers.map((t) => [t.symbol, t]))

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Market Watch"
        description="Real-time perpetual futures market telemetry and settlement Net P&L monitoring."
        badge={headerBadge}
        actions={
          <div className="flex items-center gap-2">
            <StatusIndicator label="Market Feed" value={headerBadge} tone={indicatorTone} />
            <button
              type="button"
              onClick={() => void loadMarketData()}
              disabled={loading}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs text-slate-200 hover:border-slate-500 disabled:opacity-50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? 'animate-spin' : ''}`} />
              Refresh
            </button>
          </div>
        }
      />

      {errorState ? (
        <DataStateBanner
          state={errorState.state === 'unauthenticated' ? 'unauthenticated' : 'disconnected'}
          title="MARKET DATA NOT CONNECTED"
          message={errorState.message}
          onRetry={() => void loadMarketData()}
        />
      ) : isFeedDisabledOrDisconnected ? (
        <DataStateBanner
          state="disconnected"
          title="MARKET DATA NOT CONNECTED"
          message="Live and historical exchange ticker feeds (Delta Exchange India) are disabled or disconnected on the backend. No synthetic BTC, ETH, or PAXG market prices or returns are generated."
        />
      ) : hasStaleSnapshot ||
        overallState === 'RECONNECTING' ||
        overallState === 'DEGRADED' ||
        overallState === 'UNAVAILABLE' ? (
        <DataStateBanner
          state="disconnected"
          title={`MARKET DATA ${overallState}`}
          message={
            hasStaleSnapshot
              ? 'One or more instrument snapshots exceeded freshness thresholds. Original timestamps are preserved and stale prices are never marked as live.'
              : `Feed state is ${overallState}. Cache mode: ${statusData.cacheMode}.`
          }
          onRetry={() => void loadMarketData()}
        />
      ) : null}

      <section aria-label="Configured instrument market cards" className="grid gap-4 md:grid-cols-3">
        {APPROVED_SYMBOLS.map((sym) => {
          const ticker = tickerBySymbol.get(sym)
          const feedState: MarketDataFeedState = ticker?.feedState ?? 'DISCONNECTED'
          const hasPrice = ticker !== undefined && ticker.lastPrice !== null && ticker.lastPrice !== undefined
          const isStale = Boolean(ticker?.stale || feedState === 'STALE')
          const changePct = ticker?.change24hPct ?? null
          const changeClass = isDecimalPositive(changePct)
            ? 'text-[#9fe870]'
            : isDecimalNegative(changePct)
              ? 'text-[#fca5a5]'
              : 'text-slate-400'

          return (
            <article key={sym} className="rounded-xl border border-[#252c38] bg-[#13171e] p-4">
              <div className="flex items-center justify-between">
                <div>
                  <span className="font-mono text-sm font-semibold text-slate-100">
                    {SYMBOL_PAIR_LABEL[sym]}
                  </span>
                  <span className="ml-2 font-mono text-[11px] text-slate-500">
                    {ticker?.exchangeSymbol ?? `${sym}USD`}
                  </span>
                </div>
                <span
                  className={`inline-flex items-center gap-1 rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${feedBadgeStyle(feedState)}`}
                >
                  {feedState === 'CONNECTED' ? (
                    <Wifi className="h-3 w-3" />
                  ) : isStale || feedState === 'RECONNECTING' || feedState === 'DEGRADED' ? (
                    <AlertTriangle className="h-3 w-3" />
                  ) : (
                    <WifiOff className="h-3 w-3" />
                  )}
                  {feedState}
                </span>
              </div>

              <div className="mt-4 grid grid-cols-2 gap-3 text-xs">
                <div>
                  <p className="text-[11px] text-slate-500">Contract Quote (USD)</p>
                  <p
                    className={`mt-0.5 font-mono text-sm font-semibold ${
                      !hasPrice ? 'text-slate-400' : isStale ? 'text-amber-200' : 'text-slate-100'
                    }`}
                  >
                    {hasPrice ? formatCurrencyAmount(ticker.lastPrice, 'USD', false, 2) : 'Unavailable'}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-slate-500">24h Change</p>
                  <p className={`mt-0.5 font-mono text-sm font-semibold ${changeClass}`}>
                    {hasPrice && changePct !== null && changePct !== undefined
                      ? formatSignedPercent(changePct)
                      : '—'}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-slate-500">Mark Price (USD)</p>
                  <p className="mt-0.5 font-mono text-xs text-slate-300">
                    {hasPrice && ticker.markPrice !== null && ticker.markPrice !== undefined
                      ? formatCurrencyAmount(ticker.markPrice, 'USD', false, 2)
                      : 'Feed disconnected'}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-slate-500">Last Update (IST)</p>
                  <p className="mt-0.5 font-mono text-xs text-slate-300">
                    {ticker?.exchangeTimestampUtc
                      ? formatNotificationTimestampIst(ticker.exchangeTimestampUtc)
                      : '—'}
                  </p>
                </div>
              </div>
            </article>
          )
        })}
      </section>

      {statusData ? (
        <div className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-[#252c38] bg-[#0f1319] px-3 py-2 text-[11px] text-slate-400">
          <span className="inline-flex items-center gap-1.5">
            <Activity className="h-3.5 w-3.5 text-slate-500" />
            Cache Mode: <strong className="font-mono text-slate-200">{statusData.cacheMode}</strong>
          </span>
          <span>
            Last Feed Heartbeat:{' '}
            <strong className="font-mono text-slate-200">
              {formatNotificationTimestampIst(statusData.lastWsHeartbeatUtc)}
            </strong>
          </span>
          <span>
            Live Execution:{' '}
            <strong className="font-mono text-slate-200">
              {statusData.liveExecutionEnabled ? 'ENABLED' : 'DISABLED'}
            </strong>
          </span>
        </div>
      ) : null}

      <ChartCard
        title="Net P&L Contribution (USD Contract vs INR Settlement)"
        subtitle="Cumulative realized and unrealized Net P&L curves load only from persisted trading settlements"
        badge={hasAnySnapshot ? 'NET PNL ONLY' : 'NO MARKET DATA'}
      >
        <NetPnlChart
          data={[]}
          currency="INR"
          emptyMessage="Insufficient Net P&L history. Candlestick/OHLC charts remain disabled by platform policy."
        />
      </ChartCard>
    </div>
  )
}
