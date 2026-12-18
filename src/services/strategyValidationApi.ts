import type { PagedData } from '../types/api'
import type {
  CreateQualificationRunRequest,
  QualificationGateResponse,
  QualificationRunResponse,
  QualificationStatus,
  ReviewQualificationRequest,
  StrategyQualificationStatusResponse,
  SuspendQualificationRequest,
  ValidationEvidenceResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const strategyValidationApi = {
  createRun(request: CreateQualificationRunRequest): Promise<QualificationRunResponse> {
    return apiRequest<QualificationRunResponse>('/api/v1/strategy-validation/runs', {
      method: 'POST',
      body: request,
    })
  },

  listRuns(params?: {
    strategyVersionUuid?: string
    status?: QualificationStatus | ''
    page?: number
    size?: number
  }): Promise<PagedData<QualificationRunResponse>> {
    return apiRequest<PagedData<QualificationRunResponse>>('/api/v1/strategy-validation/runs', {
      method: 'GET',
      query: {
        strategyVersionUuid: params?.strategyVersionUuid,
        status: params?.status || undefined,
        page: params?.page ?? 0,
        size: params?.size ?? 25,
      },
    })
  },

  getRun(runId: string): Promise<QualificationRunResponse> {
    return apiRequest<QualificationRunResponse>(`/api/v1/strategy-validation/runs/${runId}`, {
      method: 'GET',
    })
  },

  getGates(runId: string): Promise<QualificationGateResponse[]> {
    return apiRequest<QualificationGateResponse[]>(
      `/api/v1/strategy-validation/runs/${runId}/gates`,
      { method: 'GET' },
    )
  },

  getEvidence(
    runId: string,
    page = 0,
    size = 25,
  ): Promise<PagedData<ValidationEvidenceResponse>> {
    return apiRequest<PagedData<ValidationEvidenceResponse>>(
      `/api/v1/strategy-validation/runs/${runId}/evidence`,
      {
        method: 'GET',
        query: { page, size },
      },
    )
  },

  getStrategyStatus(strategyId: string): Promise<StrategyQualificationStatusResponse> {
    return apiRequest<StrategyQualificationStatusResponse>(
      `/api/v1/strategy-validation/strategies/${strategyId}/status`,
      { method: 'GET' },
    )
  },

  reviewRun(
    runId: string,
    request: ReviewQualificationRequest,
  ): Promise<QualificationRunResponse> {
    return apiRequest<QualificationRunResponse>(
      `/api/v1/strategy-validation/runs/${runId}/review`,
      {
        method: 'POST',
        body: request,
      },
    )
  },

  suspendRun(
    runId: string,
    request: SuspendQualificationRequest,
  ): Promise<QualificationRunResponse> {
    return apiRequest<QualificationRunResponse>(
      `/api/v1/strategy-validation/runs/${runId}/suspend`,
      {
        method: 'POST',
        body: request,
      },
    )
  },
}
