import type { PagedData } from '../types/api'
import type {
  StrategyLifecycleEventResponse,
  StrategyLifecycleState,
  StrategyResponse,
  StrategyVersionResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const strategyApi = {
  listStrategies(
    params: { includeArchived?: boolean; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<StrategyResponse>> {
    return apiRequest<PagedData<StrategyResponse>>('/api/v1/strategies', {
      method: 'GET',
      signal,
      query: {
        includeArchived: params.includeArchived ?? false,
        page: params.page ?? 0,
        size: params.size ?? 50,
      },
    })
  },

  createStrategy(payload: {
    name: string
    slug?: string
    description?: string
  }): Promise<StrategyResponse> {
    return apiRequest<StrategyResponse>('/api/v1/strategies', {
      method: 'POST',
      body: payload,
    })
  },

  archiveStrategy(strategyUuid: string, reason: string): Promise<StrategyResponse> {
    return apiRequest<StrategyResponse>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/archive`,
      { method: 'POST', body: { reason } },
    )
  },

  listVersions(
    strategyUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<StrategyVersionResponse>> {
    return apiRequest<PagedData<StrategyVersionResponse>>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/versions`,
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },

  listLifecycleEvents(
    strategyUuid: string,
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<StrategyLifecycleEventResponse>> {
    return apiRequest<PagedData<StrategyLifecycleEventResponse>>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/lifecycle-events`,
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },

  transitionLifecycle(
    strategyUuid: string,
    versionUuid: string,
    payload: {
      targetState: StrategyLifecycleState
      reason: string
      twoFactorVerified?: boolean
    },
  ): Promise<StrategyVersionResponse> {
    return apiRequest<StrategyVersionResponse>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/versions/${encodeURIComponent(versionUuid)}/lifecycle`,
      { method: 'POST', body: payload },
    )
  },
}
