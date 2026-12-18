import type { PagedData } from '../types/api'
import type {
  MarkAllNotificationsReadResponse,
  NotificationFeedQuery,
  NotificationPreferenceRecord,
  NotificationRecord,
  NotificationUnreadCountResponse,
  UpdateNotificationPreferenceRequest,
} from '../types/notifications'
import { apiRequest } from './apiClient'

const DEFAULT_PAGE_SIZE = 20
const MAX_PAGE_SIZE = 100
const EVENT_SOURCE_PATTERN = /^[A-Za-z0-9_.-]{1,64}$/

function encodePathSegment(segment: string, fieldName: string): string {
  const trimmed = segment.trim()
  if (!trimmed) {
    throw new Error(`${fieldName} is required.`)
  }
  return encodeURIComponent(trimmed)
}

export const notificationApi = {
  getFeed(
    query: NotificationFeedQuery = {},
    signal?: AbortSignal,
  ): Promise<PagedData<NotificationRecord>> {
    const safePage = Math.max(0, Math.floor(query.page ?? 0))
    const safeSize = Math.min(
      MAX_PAGE_SIZE,
      Math.max(1, Math.floor(query.size ?? DEFAULT_PAGE_SIZE)),
    )

    return apiRequest<PagedData<NotificationRecord>>('/api/v1/notifications', {
      method: 'GET',
      signal,
      query: {
        isRead: typeof query.isRead === 'boolean' ? query.isRead : undefined,
        category: query.category,
        page: safePage,
        size: safeSize,
      },
    })
  },

  getUnreadCount(signal?: AbortSignal): Promise<NotificationUnreadCountResponse> {
    return apiRequest<NotificationUnreadCountResponse>('/api/v1/notifications/unread-count', {
      method: 'GET',
      signal,
    })
  },

  getNotification(externalUuid: string, signal?: AbortSignal): Promise<NotificationRecord> {
    const encodedUuid = encodePathSegment(externalUuid, 'externalUuid')
    return apiRequest<NotificationRecord>(`/api/v1/notifications/${encodedUuid}`, {
      method: 'GET',
      signal,
    })
  },

  markAsRead(externalUuid: string): Promise<NotificationRecord> {
    const encodedUuid = encodePathSegment(externalUuid, 'externalUuid')
    return apiRequest<NotificationRecord>(`/api/v1/notifications/${encodedUuid}/read`, {
      method: 'PATCH',
    })
  },

  markAllAsRead(): Promise<MarkAllNotificationsReadResponse> {
    return apiRequest<MarkAllNotificationsReadResponse>('/api/v1/notifications/read-all', {
      method: 'PATCH',
    })
  },

  softDelete(externalUuid: string): Promise<NotificationRecord> {
    const encodedUuid = encodePathSegment(externalUuid, 'externalUuid')
    return apiRequest<NotificationRecord>(`/api/v1/notifications/${encodedUuid}`, {
      method: 'DELETE',
    })
  },

  listPreferences(signal?: AbortSignal): Promise<NotificationPreferenceRecord[]> {
    return apiRequest<NotificationPreferenceRecord[]>('/api/v1/notifications/preferences', {
      method: 'GET',
      signal,
    })
  },

  upsertPreference(
    eventSource: string,
    payload: UpdateNotificationPreferenceRequest,
  ): Promise<NotificationPreferenceRecord> {
    const trimmed = eventSource.trim()
    if (!EVENT_SOURCE_PATTERN.test(trimmed)) {
      throw new Error('eventSource must match ^[A-Za-z0-9_.-]{1,64}$.')
    }
    return apiRequest<NotificationPreferenceRecord>(
      `/api/v1/notifications/preferences/${encodeURIComponent(trimmed)}`,
      {
        method: 'PUT',
        body: {
          inAppEnabled: payload.inAppEnabled,
          websocketToastEnabled: payload.websocketToastEnabled,
          minSeverity: payload.minSeverity,
          muteUntilUtc: payload.muteUntilUtc,
        },
      },
    )
  },
}
