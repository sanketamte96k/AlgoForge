import { beforeEach, describe, expect, it, vi } from 'vitest'
import * as apiClientModule from '../apiClient'
import { marketDataApi } from '../marketDataApi'

describe('marketDataApi client integration regression test', () => {
  beforeEach(() => {
    vi.restoreAllMocks()
  })

  it('fetches market data status and tickers through apiRequest with GET and AbortSignal', async () => {
    const mockStatus = {
      enabled: false,
      liveExecutionEnabled: false,
      exchangeCode: 'DELTA_INDIA',
      overallState: 'DISCONNECTED',
      checkedAtUtc: '2026-12-07T00:00:00Z',
      wsEnabled: false,
      wsRunning: false,
      lastWsHeartbeatUtc: null,
      lastSuccessfulUpdateUtc: null,
      redisEnabled: false,
      redisHealthy: false,
      cacheMode: 'NONE',
      cacheDetail: 'Disabled',
      instruments: [],
    }
    const spy = vi
      .spyOn(apiClientModule, 'apiRequest')
      .mockResolvedValueOnce(mockStatus)
      .mockResolvedValueOnce([])

    const controller = new AbortController()
    const status = await marketDataApi.getStatus(controller.signal)
    const tickers = await marketDataApi.getTickers(controller.signal)

    expect(status).toEqual(mockStatus)
    expect(tickers).toEqual([])
    expect(spy).toHaveBeenNthCalledWith(1, '/api/v1/market-data/status', {
      method: 'GET',
      signal: controller.signal,
    })
    expect(spy).toHaveBeenNthCalledWith(2, '/api/v1/market-data/tickers', {
      method: 'GET',
      signal: controller.signal,
    })
  })
})
