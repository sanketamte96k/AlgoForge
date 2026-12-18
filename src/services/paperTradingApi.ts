import type { PagedData } from '../types/api'
import type {
  InstrumentFeedHealthItem,
  PaperEmergencyCloseResponse,
  PaperOperationReportResponse,
  PaperOperationalReconciliationRunResponse,
  PaperOperationsOverviewResponse,
  PaperOrderFillResponse,
  PaperOrderResponse,
  PaperPositionResponse,
  PaperReconciliationReportResponse,
  PaperReportType,
  PaperTradingMetricsResponse,
  PaperTradingSessionResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const paperTradingApi = {
  listSessions(
    portfolioUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PaperTradingSessionResponse>> {
    return apiRequest<PagedData<PaperTradingSessionResponse>>(
      `/api/v1/paper/portfolios/${encodeURIComponent(portfolioUuid)}/sessions`,
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },

  startSession(payload: {
    portfolioUuid: string
    strategyVersionUuid: string
    riskConfigurationUuid: string
    leverage: string
    riskPerTradePct: string
  }): Promise<PaperTradingSessionResponse> {
    return apiRequest<PaperTradingSessionResponse>('/api/v1/paper/sessions', {
      method: 'POST',
      body: payload,
    })
  },

  pauseSession(sessionUuid: string, reason: string): Promise<PaperTradingSessionResponse> {
    return apiRequest<PaperTradingSessionResponse>(
      `/api/v1/paper/sessions/${encodeURIComponent(sessionUuid)}/pause`,
      { method: 'POST', body: { reason } },
    )
  },

  resumeSession(sessionUuid: string, reason: string): Promise<PaperTradingSessionResponse> {
    return apiRequest<PaperTradingSessionResponse>(
      `/api/v1/paper/sessions/${encodeURIComponent(sessionUuid)}/resume`,
      { method: 'POST', body: { reason } },
    )
  },

  stopSession(sessionUuid: string, reason: string): Promise<PaperTradingSessionResponse> {
    return apiRequest<PaperTradingSessionResponse>(
      `/api/v1/paper/sessions/${encodeURIComponent(sessionUuid)}/stop`,
      { method: 'POST', body: { reason } },
    )
  },

  listOrders(
    portfolioUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PaperOrderResponse>> {
    return apiRequest<PagedData<PaperOrderResponse>>(
      `/api/v1/paper/portfolios/${encodeURIComponent(portfolioUuid)}/orders`,
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 50 },
      },
    )
  },

  listOrderFills(
    orderUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PaperOrderFillResponse>> {
    return apiRequest<PagedData<PaperOrderFillResponse>>(
      `/api/v1/paper/orders/${encodeURIComponent(orderUuid)}/fills`,
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },

  cancelOrder(orderUuid: string, reason: string): Promise<PaperOrderResponse> {
    return apiRequest<PaperOrderResponse>(
      `/api/v1/paper/orders/${encodeURIComponent(orderUuid)}/cancel`,
      { method: 'POST', body: { reason } },
    )
  },

  recoverUnknownOrder(orderUuid: string, recoveryNote: string): Promise<PaperOrderResponse> {
    return apiRequest<PaperOrderResponse>(
      `/api/v1/paper/orders/${encodeURIComponent(orderUuid)}/recover-unknown`,
      { method: 'POST', body: { recoveryNote } },
    )
  },

  listPositions(
    portfolioUuid: string,
    params: { openOnly?: boolean; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<PaperPositionResponse>> {
    return apiRequest<PagedData<PaperPositionResponse>>(
      `/api/v1/paper/portfolios/${encodeURIComponent(portfolioUuid)}/positions`,
      {
        method: 'GET',
        signal,
        query: {
          openOnly: params.openOnly ?? false,
          page: params.page ?? 0,
          size: params.size ?? 50,
        },
      },
    )
  },

  getMetrics(
    portfolioUuid: string,
    istDate?: string,
    signal?: AbortSignal,
  ): Promise<PaperTradingMetricsResponse> {
    return apiRequest<PaperTradingMetricsResponse>(
      `/api/v1/paper/portfolios/${encodeURIComponent(portfolioUuid)}/metrics`,
      {
        method: 'GET',
        signal,
        query: { istDate },
      },
    )
  },

  reconcile(
    portfolioUuid: string,
    signal?: AbortSignal,
  ): Promise<PaperReconciliationReportResponse> {
    return apiRequest<PaperReconciliationReportResponse>(
      `/api/v1/paper/portfolios/${encodeURIComponent(portfolioUuid)}/reconcile`,
      { method: 'GET', signal },
    )
  },

  // =========================================================================
  // Phase 16.4.3.9 Forward Paper-Trading Operations & Evidence APIs
  // =========================================================================

  getOperationsOverview(
    portfolioUuid: string,
    currency?: string,
    signal?: AbortSignal,
  ): Promise<PaperOperationsOverviewResponse> {
    return apiRequest<PaperOperationsOverviewResponse>(
      `/api/v1/paper/operations/${encodeURIComponent(portfolioUuid)}/overview`,
      { method: 'GET', signal, query: { currency } },
    )
  },

  recordMarketObservation(
    payload: {
      instrumentSymbol: string
      bidPrice: string
      askPrice: string
      markPrice: string
      exchangeTimestampUtc: string
      ingestedAtUtc?: string
      simulateOutage?: boolean
      reason?: string
    },
    portfolioUuid?: string,
  ): Promise<InstrumentFeedHealthItem> {
    return apiRequest<InstrumentFeedHealthItem>('/api/v1/paper/operations/market-data/observations', {
      method: 'POST',
      query: portfolioUuid ? { portfolioUuid } : undefined,
      body: payload,
    })
  },

  recoverSessions(portfolioUuid: string): Promise<PaperTradingSessionResponse[]> {
    return apiRequest<PaperTradingSessionResponse[]>(
      `/api/v1/paper/operations/${encodeURIComponent(portfolioUuid)}/sessions/recover`,
      { method: 'POST' },
    )
  },

  runOperationalReconciliation(
    portfolioUuid: string,
    params: { dateIst?: string; currency?: string } = {},
  ): Promise<PaperOperationalReconciliationRunResponse> {
    return apiRequest<PaperOperationalReconciliationRunResponse>(
      `/api/v1/paper/operations/${encodeURIComponent(portfolioUuid)}/reconcile`,
      { method: 'POST', query: params },
    )
  },

  triggerPaperEmergencyClose(payload: {
    portfolioUuid: string
    reason: string
    fallbackMarkPriceBtc?: string
    fallbackMarkPriceEth?: string
    fallbackMarkPricePaxg?: string
  }): Promise<PaperEmergencyCloseResponse> {
    return apiRequest<PaperEmergencyCloseResponse>('/api/v1/paper/operations/emergency-close', {
      method: 'POST',
      body: payload,
    })
  },

  generateOperationalReport(payload: {
    portfolioUuid: string
    reportType: PaperReportType
    sessionUuid?: string
    reportDateIst?: string
  }): Promise<PaperOperationReportResponse> {
    return apiRequest<PaperOperationReportResponse>('/api/v1/paper/operations/reports', {
      method: 'POST',
      body: payload,
    })
  },
}
