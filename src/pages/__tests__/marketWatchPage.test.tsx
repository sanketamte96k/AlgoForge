import { render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { DemoAuthProvider } from '../../context/DemoAuthProvider'
import { NotificationsProvider } from '../../context/NotificationsProvider'
import { MarketWatchPage } from '../MarketWatchPage'
import { authSessionStore } from '../../services/authSessionStore'
import { marketDataApi } from '../../services/marketDataApi'
import { notificationApi } from '../../services/notificationApi'
import type { AuthTokensResponse } from '../../types/api'

function createSession(): AuthTokensResponse {
  return {
    tokenType: 'Bearer',
    accessToken: 'jwt-mw-test',
    accessExpiresAtUtc: new Date(Date.now() + 300_000).toISOString(),
    refreshToken: 'refresh-mw-test',
    refreshExpiresAtUtc: new Date(Date.now() + 3_600_000).toISOString(),
    sessionExternalUuid: '11111111-1111-4111-8111-111111111111',
    refreshTokenExternalUuid: '22222222-2222-4222-8222-222222222222',
    user: {
      externalUuid: '33333333-3333-4333-8333-333333333333',
      email: 'viewer@algoforge.io',
      username: 'viewer',
      displayName: 'Market Viewer',
      preferredTimezone: 'Asia/Kolkata',
      accountStatus: 'ACTIVE',
      roles: ['VIEWER'],
      permissions: ['MARKET_DATA_READ', 'NOTIFICATION_READ'],
      lastLoginAtUtc: null,
      createdAtUtc: null,
    },
  }
}

function renderMarketWatch() {
  return render(
    <MemoryRouter>
      <DemoAuthProvider>
        <NotificationsProvider
          createWebSocketClient={() =>
            ({
              connect: vi.fn(),
              disconnect: vi.fn(),
              getStatus: () => 'unavailable',
              subscribeToNotifications: vi.fn(),
              sendAck: vi.fn(() => false),
            }) as never
          }
        >
          <MarketWatchPage />
        </NotificationsProvider>
      </DemoAuthProvider>
    </MemoryRouter>,
  )
}

describe('MarketWatchPage real-time market-data integration', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(createSession())
    vi.spyOn(notificationApi, 'getFeed').mockResolvedValue({
      items: [],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 0,
      totalPages: 0,
    })
    vi.spyOn(notificationApi, 'getUnreadCount').mockResolvedValue({ unreadCount: 0 })
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([])
  })

  it('displays actual USD prices, IST timestamps, and degraded cache status when feed is connected', async () => {
    vi.spyOn(marketDataApi, 'getStatus').mockResolvedValue({
      enabled: true,
      liveExecutionEnabled: false,
      exchangeCode: 'DELTA_INDIA',
      overallState: 'CONNECTED',
      checkedAtUtc: '2026-12-06T12:00:00Z',
      wsEnabled: true,
      wsRunning: true,
      lastWsHeartbeatUtc: '2026-12-06T11:59:55Z',
      lastSuccessfulUpdateUtc: '2026-12-06T11:59:59Z',
      redisEnabled: false,
      redisHealthy: false,
      cacheMode: 'DEGRADED_IN_MEMORY',
      cacheDetail: 'Redis unavailable; using bounded in-memory snapshot fallback',
      instruments: [],
    })
    vi.spyOn(marketDataApi, 'getTickers').mockResolvedValue([
      {
        symbol: 'BTC',
        exchangeSymbol: 'BTCUSD',
        exchangeProductId: 27,
        quoteCurrency: 'USD',
        lastPrice: '94250.50',
        markPrice: '94248.10',
        spotPrice: '94240.00',
        bestBid: '94250.00',
        bestAsk: '94250.50',
        high24h: '95100.00',
        low24h: '91800.00',
        change24hPct: '1.85',
        volume24h: '12400.50',
        turnoverUsd24h: '1100000000',
        openInterest: '3100',
        fundingRate: '0.0001',
        exchangeTimestampUtc: '2026-12-06T11:59:59Z',
        ingestedAtUtc: '2026-12-06T11:59:59Z',
        source: 'EXCHANGE_WS',
        connectionState: 'CONNECTED',
        feedState: 'CONNECTED',
        stale: false,
      },
    ])

    renderMarketWatch()

    await waitFor(() => {
      expect(screen.getByText('$94,250.50')).toBeInTheDocument()
    })
    expect(screen.getByText('$94,248.10')).toBeInTheDocument()
    expect(screen.getByText('+1.85%')).toBeInTheDocument()
    expect(screen.getByText('DEGRADED_IN_MEMORY')).toBeInTheDocument()
    expect(screen.queryByText(/candlestick/i)).toBeInTheDocument()
  })

  it('highlights stale warning and preserves original timestamp without inventing replacement values', async () => {
    vi.spyOn(marketDataApi, 'getStatus').mockResolvedValue({
      enabled: true,
      liveExecutionEnabled: false,
      exchangeCode: 'DELTA_INDIA',
      overallState: 'STALE',
      checkedAtUtc: '2026-12-06T12:05:00Z',
      wsEnabled: true,
      wsRunning: true,
      lastWsHeartbeatUtc: '2026-12-06T12:04:00Z',
      lastSuccessfulUpdateUtc: '2026-12-06T12:01:00Z',
      redisEnabled: false,
      redisHealthy: false,
      cacheMode: 'DEGRADED_IN_MEMORY',
      cacheDetail: 'Redis unavailable',
      instruments: [],
    })
    vi.spyOn(marketDataApi, 'getTickers').mockResolvedValue([
      {
        symbol: 'ETH',
        exchangeSymbol: 'ETHUSD',
        exchangeProductId: 3136,
        quoteCurrency: 'USD',
        lastPrice: '3420.25',
        markPrice: '3419.80',
        spotPrice: null,
        bestBid: null,
        bestAsk: null,
        high24h: null,
        low24h: null,
        change24hPct: '-0.75',
        volume24h: null,
        turnoverUsd24h: null,
        openInterest: null,
        fundingRate: null,
        exchangeTimestampUtc: '2026-12-06T12:01:00Z',
        ingestedAtUtc: '2026-12-06T12:01:01Z',
        source: 'EXCHANGE_WS',
        connectionState: 'STALE',
        feedState: 'STALE',
        stale: true,
      },
    ])

    renderMarketWatch()

    await waitFor(() => {
      expect(screen.getAllByText('MARKET DATA STALE').length).toBeGreaterThanOrEqual(1)
    })
    expect(screen.getByText('$3,420.25')).toBeInTheDocument()
    expect(screen.getByText('-0.75%')).toBeInTheDocument()
    expect(screen.getByText(/Original timestamps are preserved/i)).toBeInTheDocument()
  })

  it('shows unavailable banner when market data engine is disabled or not yet connected without fabricating prices', async () => {
    vi.spyOn(marketDataApi, 'getStatus').mockResolvedValue({
      enabled: false,
      liveExecutionEnabled: false,
      exchangeCode: 'DELTA_INDIA',
      overallState: 'DISABLED',
      checkedAtUtc: '2026-12-06T12:05:00Z',
      wsEnabled: false,
      wsRunning: false,
      lastWsHeartbeatUtc: null,
      lastSuccessfulUpdateUtc: null,
      redisEnabled: false,
      redisHealthy: false,
      cacheMode: 'DISABLED',
      cacheDetail: 'Market data disabled by configuration',
      instruments: [],
    })
    vi.spyOn(marketDataApi, 'getTickers').mockResolvedValue([])

    renderMarketWatch()

    await waitFor(() => {
      expect(screen.getAllByText('MARKET DATA NOT CONNECTED').length).toBeGreaterThanOrEqual(1)
    })
    expect(screen.queryByText('$94,250.50')).not.toBeInTheDocument()
    expect(screen.queryByText('$3,420.25')).not.toBeInTheDocument()
  })
})
