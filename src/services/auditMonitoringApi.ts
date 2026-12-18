import type { PagedData } from '../types/api'
import type {
  AuditLogResponse,
  ConfigurationChangeLogResponse,
  ExchangeConnectionEventResponse,
  SecurityEventResponse,
  ServiceHealthEventResponse,
  StrategyDeploymentAuditResponse,
  SystemEventResponse,
} from '../types/backendDomain'
import { apiRequest } from './apiClient'

export const auditMonitoringApi = {
  queryAuditLogs(
    params: {
      eventType?: string
      entityType?: string
      correlationId?: string
      page?: number
      size?: number
    } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<AuditLogResponse>> {
    return apiRequest<PagedData<AuditLogResponse>>('/api/v1/audit/logs', {
      method: 'GET',
      signal,
      query: {
        eventType: params.eventType,
        entityType: params.entityType,
        correlationId: params.correlationId,
        page: params.page ?? 0,
        size: params.size ?? 50,
      },
    })
  },

  querySecurityEvents(
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<SecurityEventResponse>> {
    return apiRequest<PagedData<SecurityEventResponse>>('/api/v1/audit/security-events', {
      method: 'GET',
      signal,
      query: { page: params.page ?? 0, size: params.size ?? 20 },
    })
  },

  queryConfigChanges(
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<ConfigurationChangeLogResponse>> {
    return apiRequest<PagedData<ConfigurationChangeLogResponse>>('/api/v1/audit/config-changes', {
      method: 'GET',
      signal,
      query: { page: params.page ?? 0, size: params.size ?? 20 },
    })
  },

  queryDeploymentAudits(
    params: { strategyVersionUuid?: string; page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<StrategyDeploymentAuditResponse>> {
    return apiRequest<PagedData<StrategyDeploymentAuditResponse>>(
      '/api/v1/audit/deployment-audits',
      {
        method: 'GET',
        signal,
        query: {
          strategyVersionUuid: params.strategyVersionUuid,
          page: params.page ?? 0,
          size: params.size ?? 50,
        },
      },
    )
  },

  queryExchangeConnectionEvents(
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<ExchangeConnectionEventResponse>> {
    return apiRequest<PagedData<ExchangeConnectionEventResponse>>(
      '/api/v1/audit/exchange-connection-events',
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },

  querySystemEvents(
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<SystemEventResponse>> {
    return apiRequest<PagedData<SystemEventResponse>>('/api/v1/monitoring/system-events', {
      method: 'GET',
      signal,
      query: { page: params.page ?? 0, size: params.size ?? 20 },
    })
  },

  getLatestServiceHealth(
    params: { page?: number; size?: number } = {},
    signal?: AbortSignal,
  ): Promise<PagedData<ServiceHealthEventResponse>> {
    return apiRequest<PagedData<ServiceHealthEventResponse>>(
      '/api/v1/monitoring/service-health/latest',
      {
        method: 'GET',
        signal,
        query: { page: params.page ?? 0, size: params.size ?? 20 },
      },
    )
  },
}
