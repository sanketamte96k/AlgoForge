import { createContext, useContext } from 'react'
import type {
  NotificationCategory,
  NotificationPreferenceRecord,
  NotificationRecord,
  UpdateNotificationPreferenceRequest,
  WebSocketConnectionStatus,
} from '../types/notifications'

export type NotificationReadFilter = 'all' | 'unread' | 'read'
export type NotificationCategoryFilter = 'ALL' | NotificationCategory

export interface NotificationsContextValue {
  items: NotificationRecord[]
  recentItems: NotificationRecord[]
  unreadCount: number
  page: number
  size: number
  hasNext: boolean
  totalElements: number | null
  totalPages: number | null
  pendingLiveWhilePaginated: number
  readFilter: NotificationReadFilter
  categoryFilter: NotificationCategoryFilter
  isLoadingFeed: boolean
  isLoadingPreferences: boolean
  isMutating: boolean
  feedError: string | null
  preferencesError: string | null
  actionError: string | null
  wsStatus: WebSocketConnectionStatus
  wsStatusDetail: string | null
  preferences: NotificationPreferenceRecord[]
  canReadNotifications: boolean
  canManageNotifications: boolean
  setPage: (page: number) => void
  setPageSize: (size: number) => void
  setReadFilter: (filter: NotificationReadFilter) => void
  setCategoryFilter: (category: NotificationCategoryFilter) => void
  refreshFeedAndUnreadCount: () => Promise<void>
  fetchNotificationDetail: (externalUuid: string) => Promise<NotificationRecord>
  markAsRead: (externalUuid: string) => Promise<NotificationRecord>
  markAllAsRead: () => Promise<number>
  deleteNotification: (externalUuid: string) => Promise<void>
  loadPreferences: () => Promise<void>
  updatePreference: (
    eventSource: string,
    payload: UpdateNotificationPreferenceRequest,
  ) => Promise<NotificationPreferenceRecord>
  reconnectWebSocket: () => void
  clearActionError: () => void
}

export const CANONICAL_NOTIFICATION_SOURCES = [
  'RISK',
  'PAPER',
  'STRATEGY',
  'RESEARCH',
  'SECURITY',
] as const

function defaultPreferenceForSource(eventSource: string): NotificationPreferenceRecord {
  return {
    eventSource,
    inAppEnabled: true,
    websocketToastEnabled: true,
    minSeverity: 'INFORMATIONAL',
    muteUntilUtc: null,
    currentlyMuted: false,
    createdAtUtc: null,
    updatedAtUtc: null,
  }
}

export function mergePreferencesWithCanonical(
  serverPreferences: NotificationPreferenceRecord[],
): NotificationPreferenceRecord[] {
  const bySource = new Map<string, NotificationPreferenceRecord>()
  for (const pref of serverPreferences) {
    bySource.set(pref.eventSource, pref)
  }

  const ordered: NotificationPreferenceRecord[] = []
  for (const source of CANONICAL_NOTIFICATION_SOURCES) {
    ordered.push(bySource.get(source) ?? defaultPreferenceForSource(source))
    bySource.delete(source)
  }

  const remaining = Array.from(bySource.values()).sort((a, b) =>
    a.eventSource.localeCompare(b.eventSource),
  )
  return [...ordered, ...remaining]
}

export const NotificationsContext = createContext<NotificationsContextValue | null>(null)

export function useNotifications(): NotificationsContextValue {
  const ctx = useContext(NotificationsContext)
  if (!ctx) {
    throw new Error('useNotifications must be used inside NotificationsProvider')
  }
  return ctx
}
