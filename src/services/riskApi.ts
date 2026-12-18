import type { PagedData } from '../types/api'
import type {
  EmergencyStopResponse,
  PortfolioRiskStateSummaryResponse,
  RiskConfigurationResponse,
  RiskEventResponse,
  SimulationRiskPolicyDefaultsResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const riskApi = {
  getSimulationDefaults(signal?: AbortSignal): Promise<SimulationRiskPolicyDefaultsResponse> {
    return apiRequest<SimulationRiskPolicyDefaultsResponse>(
      '/api/v1/risk/policies/simulation-defaults',
      { method: 'GET', signal },
    )
  },

  getActiveConfiguration(
    mode: 'PAPER' | 'LIVE' = 'PAPER',
    signal?: AbortSignal,
  ): Promise<RiskConfigurationResponse> {
    return apiRequest<RiskConfigurationResponse>('/api/v1/risk/configurations/active', {
      method: 'GET',
      signal,
      query: { mode },
    })
  },

  initializePaperDefaults(payload: {
    profileCode?: string
    profileName?: string
    reason: string
  }): Promise<RiskConfigurationResponse> {
    return apiRequest<RiskConfigurationResponse>(
      '/api/v1/risk/configurations/initialize-paper-defaults',
      { method: 'POST', body: payload },
    )
  },

  updateConfiguration(payload: {
    riskProfileUuid: string
    riskPerTradePct: number
    maxLeverage: number
    dynamicLeverageEnabled: boolean
    dailyLossLimitPct: number
    emergencyLossLimitPct: number
    maxPortfolioDrawdownPct: number
    maxMarginUtilizationPct: number
    minLiquidationBufferPct: number
    correlationThreshold?: number | null
    maxCorrelatedExposurePct: number
    changeReason: string
  }): Promise<RiskConfigurationResponse> {
    return apiRequest<RiskConfigurationResponse>('/api/v1/risk/configurations', {
      method: 'PUT',
      body: payload,
    })
  },

  getPortfolioRiskState(
    portfolioUuid: string,
    signal?: AbortSignal,
  ): Promise<PortfolioRiskStateSummaryResponse> {
    return apiRequest<PortfolioRiskStateSummaryResponse>(
      `/api/v1/risk/portfolios/${encodeURIComponent(portfolioUuid)}/state`,
      { method: 'GET', signal },
    )
  },

  listEvents(
    params: { portfolioUuid?: string; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<RiskEventResponse>> {
    return apiRequest<PagedData<RiskEventResponse>>('/api/v1/risk/events', {
      method: 'GET',
      signal,
      query: {
        portfolioUuid: params.portfolioUuid,
        page: params.page ?? 0,
        size: params.size ?? 50,
      },
    })
  },

  acknowledgeEvent(eventUuid: string, note: string): Promise<RiskEventResponse> {
    return apiRequest<RiskEventResponse>(
      `/api/v1/risk/events/${encodeURIComponent(eventUuid)}/acknowledge`,
      { method: 'POST', body: { note } },
    )
  },

  listEmergencyStops(
    params: { portfolioUuid?: string; activeOnly?: boolean; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<EmergencyStopResponse>> {
    return apiRequest<PagedData<EmergencyStopResponse>>('/api/v1/risk/emergency-stops', {
      method: 'GET',
      signal,
      query: {
        portfolioUuid: params.portfolioUuid,
        activeOnly: params.activeOnly,
        page: params.page ?? 0,
        size: params.size ?? 20,
      },
    })
  },

  triggerEmergencyStop(payload: {
    portfolioUuid?: string | null
    scope: 'PORTFOLIO' | 'GLOBAL' | 'STRATEGY'
    triggerSource: 'MANUAL' | 'SYSTEM' | 'DAILY_LOSS' | 'DRAWDOWN'
    reason: string
  }): Promise<EmergencyStopResponse> {
    return apiRequest<EmergencyStopResponse>('/api/v1/risk/emergency-stops/trigger', {
      method: 'POST',
      body: payload,
    })
  },

  resetEmergencyStop(
    stopUuid: string,
    payload: {
      clearanceConfirmed: boolean
      /** @deprecated Ignored by server; persisted reconciliation evidence is verified server-side. */
      exposureReconciled?: boolean
      clearanceNote: string
    },
  ): Promise<EmergencyStopResponse> {
    return apiRequest<EmergencyStopResponse>(
      `/api/v1/risk/emergency-stops/${encodeURIComponent(stopUuid)}/reset`,
      { method: 'POST', body: payload },
    )
  },
}
