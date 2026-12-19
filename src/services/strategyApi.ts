import type { PagedData } from '../types/api'
import type {
  ExternalSourceFormat,
  LifecycleTransitionRuleResponse,
  NativeStrategyIdentityResponse,
  StrategyCategory,
  StrategyLifecycleEventResponse,
  StrategyLifecycleState,
  StrategyOrigin,
  StrategyResponse,
  StrategyVerificationStatus,
  StrategyVersionResponse,
  VersionHashVerificationResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export interface ExternalStrategyMetadataPayload {
  providerName: string
  sourceUrlOrRepo: string
  originalStrategyName: string
  originalVersion: string
  sourceProvenance: string
  rawSourceFormat?: ExternalSourceFormat
  rawSourceCode?: string
  claimedReturnPct?: number | string
  claimedProfitFactor?: number | string
  claimedMaxDrawdownPct?: number | string
  claimedWinRatePct?: number | string
  claimedTimeframe?: string
  claimedNotes?: string
  claimedMetadataJson?: string
}

export const strategyApi = {
  listStrategies(
    params: {
      includeArchived?: boolean
      origin?: StrategyOrigin
      category?: StrategyCategory
      verificationStatus?: StrategyVerificationStatus
      lifecycleState?: StrategyLifecycleState
      search?: string
      page?: number
      size?: number
    } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<StrategyResponse>> {
    const query: Record<string, string | number | boolean> = {
      includeArchived: params.includeArchived ?? false,
      page: params.page ?? 0,
      size: params.size ?? 50,
    }
    if (params.origin) query.origin = params.origin
    if (params.category) query.category = params.category
    if (params.verificationStatus) query.verificationStatus = params.verificationStatus
    if (params.lifecycleState) query.lifecycleState = params.lifecycleState
    if (params.search && params.search.trim()) query.search = params.search.trim()

    return apiRequest<PagedData<StrategyResponse>>('/api/v1/strategies', {
      method: 'GET',
      signal,
      query,
    })
  },

  listNativeIdentities(signal?: AbortSignal): Promise<NativeStrategyIdentityResponse[]> {
    return apiRequest<NativeStrategyIdentityResponse[]>('/api/v1/strategies/native-identities', {
      method: 'GET',
      signal,
    })
  },

  bootstrapNativeIdentities(): Promise<StrategyResponse[]> {
    return apiRequest<StrategyResponse[]>('/api/v1/strategies/native-identities/bootstrap', {
      method: 'POST',
    })
  },

  createStrategy(payload: {
    name: string
    slug?: string
    description?: string
    strategyOrigin?: StrategyOrigin
    strategyCategory?: StrategyCategory
    proposedInstruments?: string[]
    externalMetadata?: ExternalStrategyMetadataPayload
  }): Promise<StrategyResponse> {
    return apiRequest<StrategyResponse>('/api/v1/strategies', {
      method: 'POST',
      body: payload,
    })
  },

  updateStrategyMetadata(
    strategyUuid: string,
    payload: {
      name: string
      description?: string
      strategyCategory?: StrategyCategory
      proposedInstruments?: string[]
    },
  ): Promise<StrategyResponse> {
    return apiRequest<StrategyResponse>(`/api/v1/strategies/${encodeURIComponent(strategyUuid)}`, {
      method: 'PUT',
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

  createVersion(
    strategyUuid: string,
    payload: {
      versionSemver?: string
      changeSummary?: string
      dslSpecJson: string
      parentVersionUuid?: string
      immutable?: boolean
    },
  ): Promise<StrategyVersionResponse> {
    return apiRequest<StrategyVersionResponse>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/versions`,
      {
        method: 'POST',
        body: payload,
      },
    )
  },

  verifyVersionHash(
    strategyUuid: string,
    versionUuid: string,
  ): Promise<VersionHashVerificationResponse> {
    return apiRequest<VersionHashVerificationResponse>(
      `/api/v1/strategies/${encodeURIComponent(strategyUuid)}/versions/${encodeURIComponent(versionUuid)}/verify-hash`,
      {
        method: 'POST',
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

  listLifecycleTransitionRules(signal?: AbortSignal): Promise<LifecycleTransitionRuleResponse[]> {
    return apiRequest<LifecycleTransitionRuleResponse[]>('/api/v1/strategies/lifecycle/transitions', {
      method: 'GET',
      signal,
    })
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
