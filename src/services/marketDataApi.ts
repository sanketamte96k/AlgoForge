import { apiRequest } from './apiClient'

export type MarketDataFeedState =
  | 'CONNECTED'
  | 'DISCONNECTED'
  | 'STALE'
  | 'RECONNECTING'
  | 'DEGRADED'
  | 'UNAVAILABLE'

export interface MarketDataChannelStatusItem {
  symbol: string
  exchangeSymbol: string
  exchangeProductId: number
  channelType: 'REST' | 'WEBSOCKET_PUBLIC'
  streamStatus: string
  feedState: MarketDataFeedState
  specVerified: boolean
  tradingStatus: string | null
  lastExchangeEventUtc: string | null
  lastIngestedUtc: string | null
  latestPrice: string | number | null
  latestMarkPrice: string | number | null
  change24hPct: string | number | null
  consecutiveFailures: number
  lastErrorDetail: string | null
}

export interface MarketDataStatusResponse {
  enabled: boolean
  liveExecutionEnabled: boolean
  exchangeCode: string
  overallState: string
  checkedAtUtc: string
  wsEnabled: boolean
  wsRunning: boolean
  lastWsHeartbeatUtc: string | null
  lastSuccessfulUpdateUtc: string | null
  redisEnabled: boolean
  redisHealthy: boolean
  cacheMode: string
  cacheDetail: string
  instruments: MarketDataChannelStatusItem[]
}

export interface MarketTickerResponse {
  symbol: string
  exchangeSymbol: string
  exchangeProductId: number
  quoteCurrency: string
  lastPrice: string | number | null
  markPrice: string | number | null
  spotPrice: string | number | null
  bestBid: string | number | null
  bestAsk: string | number | null
  high24h: string | number | null
  low24h: string | number | null
  change24hPct: string | number | null
  volume24h: string | number | null
  turnoverUsd24h: string | number | null
  openInterest: string | number | null
  fundingRate: string | number | null
  exchangeTimestampUtc: string | null
  ingestedAtUtc: string | null
  source: string
  connectionState: string
  feedState: MarketDataFeedState
  stale: boolean
}

export const marketDataApi = {
  getStatus: (signal?: AbortSignal) =>
    apiRequest<MarketDataStatusResponse>('/api/v1/market-data/status', {
      method: 'GET',
      signal,
    }),

  getTickers: (signal?: AbortSignal) =>
    apiRequest<MarketTickerResponse[]>('/api/v1/market-data/tickers', {
      method: 'GET',
      signal,
    }),
}
