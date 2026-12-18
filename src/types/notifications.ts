export type NotificationCategory = 'CRITICAL' | 'WARNING' | 'INFORMATIONAL'

export interface NotificationRecord {
  externalUuid: string
  userExternalUuid: string
  templateCode: string
  category: NotificationCategory
  eventSource: string
  title: string
  message: string
  metadataJson: string | null
  isRead: boolean
  readAtUtc: string | null
  deletedAtUtc: string | null
  idempotencyKey: string | null
  correlationId: string | null
  strategyVersionUuid: string | null
  orderUuid: string | null
  paperTradingSessionUuid: string | null
  paperOrderUuid: string | null
  riskEventUuid: string | null
  createdAtUtc: string
}

export interface NotificationFeedQuery {
  isRead?: boolean
  category?: NotificationCategory
  page?: number
  size?: number
}

export interface NotificationUnreadCountResponse {
  unreadCount: number
}

export interface MarkAllNotificationsReadResponse {
  markedCount: number
}

export interface NotificationPreferenceRecord {
  eventSource: string
  inAppEnabled: boolean
  websocketToastEnabled: boolean
  minSeverity: NotificationCategory
  muteUntilUtc: string | null
  currentlyMuted: boolean
  createdAtUtc: string | null
  updatedAtUtc: string | null
}

export interface UpdateNotificationPreferenceRequest {
  inAppEnabled: boolean
  websocketToastEnabled: boolean
  minSeverity: NotificationCategory
  muteUntilUtc: string | null
}

export interface WebSocketNotificationMessage {
  notificationId: string
  deduplicationKey: string | null
  templateCode: string
  category: NotificationCategory
  eventSource: string
  title: string
  message: string
  correlationId: string | null
  strategyVersionUuid: string | null
  orderUuid: string | null
  paperTradingSessionUuid: string | null
  paperOrderUuid: string | null
  riskEventUuid: string | null
  createdAtUtc: string
}

export type WebSocketConnectionStatus =
  | 'disconnected'
  | 'connecting'
  | 'connected'
  | 'reconnecting'
  | 'auth_error'
  | 'unavailable'
