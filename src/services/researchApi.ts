import type { PagedData } from '../types/api'
import type {
  AsyncJobStatus,
  ResearchExperimentResponse,
  ResearchWorkspaceResponse,
  StrategyIndicatorResponse,
  StrategyTimeframeResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const researchApi = {
  getMyWorkspace(signal?: AbortSignal): Promise<ResearchWorkspaceResponse> {
    return apiRequest<ResearchWorkspaceResponse>('/api/v1/research/workspaces/me', {
      method: 'GET',
      signal,
    })
  },

  listExperiments(
    params: {
      workspaceUuid?: string
      status?: AsyncJobStatus
      includeArchived?: boolean
      page?: number
      size?: number
    } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<ResearchExperimentResponse>> {
    return apiRequest<PagedData<ResearchExperimentResponse>>('/api/v1/research/experiments', {
      method: 'GET',
      signal,
      query: {
        workspaceUuid: params.workspaceUuid,
        status: params.status,
        includeArchived: params.includeArchived ?? false,
        page: params.page ?? 0,
        size: params.size ?? 50,
      },
    })
  },

  cancelExperiment(
    experimentUuid: string,
    reason: string,
  ): Promise<ResearchExperimentResponse> {
    return apiRequest<ResearchExperimentResponse>(
      `/api/v1/research/experiments/${encodeURIComponent(experimentUuid)}/cancel`,
      { method: 'POST', body: { reason } },
    )
  },

  listTimeframes(
    strategyUuid: string,
    versionUuid: string,
    signal?: AbortSignal,
  ): Promise<StrategyTimeframeResponse[]> {
    return apiRequest<StrategyTimeframeResponse[]>(
      `/api/v1/research/strategies/${encodeURIComponent(strategyUuid)}/versions/${encodeURIComponent(versionUuid)}/timeframes`,
      { method: 'GET', signal },
    )
  },

  listIndicators(
    strategyUuid: string,
    versionUuid: string,
    signal?: AbortSignal,
  ): Promise<StrategyIndicatorResponse[]> {
    return apiRequest<StrategyIndicatorResponse[]>(
      `/api/v1/research/strategies/${encodeURIComponent(strategyUuid)}/versions/${encodeURIComponent(versionUuid)}/indicators`,
      { method: 'GET', signal },
    )
  },
}
