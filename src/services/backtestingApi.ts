import type { PagedData } from '../types/api'
import type {
  BacktestEquityPointResponse,
  BacktestMetricsResponse,
  BacktestRiskEventResponse,
  BacktestRunResponse,
  BacktestStatus,
  BacktestTradeResponse,
  BacktestVersionComparisonResponse,
  CreateBacktestRunRequest,
  CreateWalkForwardRequest,
  WalkForwardRunResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const backtestingApi = {
  createRun(request: CreateBacktestRunRequest): Promise<BacktestRunResponse> {
    return apiRequest<BacktestRunResponse>('/api/v1/backtesting/runs', {
      method: 'POST',
      body: request,
    })
  },

  listRuns(params?: {
    strategyVersionUuid?: string
    status?: BacktestStatus | ''
    page?: number
    size?: number
  }): Promise<PagedData<BacktestRunResponse>> {
    return apiRequest<PagedData<BacktestRunResponse>>('/api/v1/backtesting/runs', {
      method: 'GET',
      query: {
        strategyVersionUuid: params?.strategyVersionUuid,
        status: params?.status || undefined,
        page: params?.page ?? 0,
        size: params?.size ?? 25,
      },
    })
  },

  getRun(runId: string): Promise<BacktestRunResponse> {
    return apiRequest<BacktestRunResponse>(`/api/v1/backtesting/runs/${runId}`, {
      method: 'GET',
    })
  },

  getMetrics(runId: string): Promise<BacktestMetricsResponse> {
    return apiRequest<BacktestMetricsResponse>(`/api/v1/backtesting/runs/${runId}/metrics`, {
      method: 'GET',
    })
  },

  getTrades(
    runId: string,
    page = 0,
    size = 200,
  ): Promise<PagedData<BacktestTradeResponse>> {
    return apiRequest<PagedData<BacktestTradeResponse>>(
      `/api/v1/backtesting/runs/${runId}/trades`,
      {
        method: 'GET',
        query: { page, size },
      },
    )
  },

  getEquityCurve(
    runId: string,
    page = 0,
    size = 500,
  ): Promise<PagedData<BacktestEquityPointResponse>> {
    return apiRequest<PagedData<BacktestEquityPointResponse>>(
      `/api/v1/backtesting/runs/${runId}/equity-curve`,
      {
        method: 'GET',
        query: { page, size },
      },
    )
  },

  getRiskEvents(
    runId: string,
    page = 0,
    size = 200,
  ): Promise<PagedData<BacktestRiskEventResponse>> {
    return apiRequest<PagedData<BacktestRiskEventResponse>>(
      `/api/v1/backtesting/runs/${runId}/risk-events`,
      {
        method: 'GET',
        query: { page, size },
      },
    )
  },

  executeRun(runId: string): Promise<BacktestRunResponse> {
    return apiRequest<BacktestRunResponse>(`/api/v1/backtesting/runs/${runId}/execute`, {
      method: 'POST',
    })
  },

  cancelRun(runId: string): Promise<BacktestRunResponse> {
    return apiRequest<BacktestRunResponse>(`/api/v1/backtesting/runs/${runId}/cancel`, {
      method: 'POST',
    })
  },

  compareRuns(runIds: string[]): Promise<BacktestVersionComparisonResponse> {
    return apiRequest<BacktestVersionComparisonResponse>('/api/v1/backtesting/runs/compare', {
      method: 'GET',
      query: { runIds: runIds.join(',') },
    })
  },

  createWalkForward(request: CreateWalkForwardRequest): Promise<WalkForwardRunResponse> {
    return apiRequest<WalkForwardRunResponse>('/api/v1/backtesting/walk-forward', {
      method: 'POST',
      body: request,
    })
  },

  listWalkForwardRuns(
    strategyVersionUuid: string,
    page = 0,
    size = 25,
  ): Promise<PagedData<WalkForwardRunResponse>> {
    return apiRequest<PagedData<WalkForwardRunResponse>>('/api/v1/backtesting/walk-forward', {
      method: 'GET',
      query: { strategyVersionUuid, page, size },
    })
  },

  getWalkForwardRun(walkForwardUuid: string): Promise<WalkForwardRunResponse> {
    return apiRequest<WalkForwardRunResponse>(
      `/api/v1/backtesting/walk-forward/${walkForwardUuid}`,
      {
        method: 'GET',
      },
    )
  },
}
