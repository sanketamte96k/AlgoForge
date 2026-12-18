import { Client, type IFrame, type IMessage, type StompSubscription } from '@stomp/stompjs'
import {
  getNotificationWebSocketUrl,
  isWebSocketFeatureEnabled,
} from '../config/runtimeConfig'
import type {
  WebSocketConnectionStatus,
  WebSocketNotificationMessage,
} from '../types/notifications'
import { refreshAccessToken } from './apiClient'
import { authSessionStore } from './authSessionStore'

export const STOMP_USER_NOTIFICATIONS_DESTINATION = '/user/queue/notifications'
export const STOMP_NOTIFICATION_ACK_DESTINATION = '/app/notifications/ack'

export interface BackoffConfig {
  minDelayMs: number
  maxDelayMs: number
  factor: number
  jitterRatio: number
  maxConsecutiveFailures: number
}

export const DEFAULT_WS_BACKOFF: BackoffConfig = {
  minDelayMs: 1_000,
  maxDelayMs: 30_000,
  factor: 2,
  jitterRatio: 0.25,
  maxConsecutiveFailures: 8,
}

export interface StompClientLike {
  active: boolean
  connected: boolean
  activate: () => void
  deactivate: () => Promise<void> | void
  subscribe: (
    destination: string,
    callback: (message: IMessage) => void,
    headers?: Record<string, string>,
  ) => StompSubscription
  publish: (params: {
    destination: string
    body?: string
    headers?: Record<string, string>
  }) => void
  configure: (config: {
    brokerURL?: string
    reconnectDelay?: number
    heartbeatIncoming?: number
    heartbeatOutgoing?: number
    beforeConnect?: (client: unknown) => void | Promise<void>
    connectHeaders?: Record<string, string>
    onConnect?: (frame: IFrame) => void
    onDisconnect?: (frame: IFrame) => void
    onStompError?: (frame: IFrame) => void
    onWebSocketClose?: (event: CloseEvent) => void
    onWebSocketError?: (event: Event) => void
  }) => void
}

export type StompClientFactory = () => StompClientLike

export interface NotificationWebSocketOptions {
  onNotification: (message: WebSocketNotificationMessage) => boolean
  onStatusChange?: (status: WebSocketConnectionStatus, detail?: string | null) => void
  onConnected?: (info: { isReconnect: boolean }) => void
  onAuthFailure?: (reason: string) => void
  onAckFailure?: (notificationId: string) => void
  brokerUrlResolver?: () => string
  wsEnabledResolver?: () => boolean
  clientFactory?: StompClientFactory
  backoff?: Partial<BackoffConfig>
  random?: () => number
  scheduleTimeout?: (fn: () => void, ms: number) => ReturnType<typeof setTimeout>
  cancelTimeout?: (id: ReturnType<typeof setTimeout>) => void
}

export function computeReconnectDelayMs(
  attempt: number,
  config: BackoffConfig = DEFAULT_WS_BACKOFF,
  randomFn: () => number = Math.random,
): number {
  const safeAttempt = Math.max(0, attempt)
  const exponential = Math.min(
    config.maxDelayMs,
    config.minDelayMs * Math.pow(config.factor, safeAttempt),
  )
  const clampedRandom = Math.max(0, Math.min(1, randomFn()))
  const jitterWindow = exponential * config.jitterRatio
  const jitterOffset = (clampedRandom * 2 - 1) * jitterWindow
  const bounded = Math.round(exponential + jitterOffset)
  return Math.max(config.minDelayMs, Math.min(config.maxDelayMs, bounded))
}

function isAuthErrorFrame(frame: IFrame): boolean {
  const headerMsg = (frame.headers?.message ?? '').toLowerCase()
  const body = (frame.body ?? '').toLowerCase()
  const combined = `${headerMsg} ${body}`
  return (
    combined.includes('401') ||
    combined.includes('403') ||
    combined.includes('unauthorized') ||
    combined.includes('badcredentials') ||
    combined.includes('accessdenied') ||
    combined.includes('access denied') ||
    combined.includes('jwt') ||
    combined.includes('token') ||
    combined.includes('expired') ||
    combined.includes('revoked') ||
    combined.includes('session')
  )
}

function parseWebSocketNotification(rawBody: string): WebSocketNotificationMessage | null {
  if (!rawBody) {
    return null
  }
  try {
    const parsed: unknown = JSON.parse(rawBody)
    if (!parsed || typeof parsed !== 'object') {
      return null
    }
    const candidate = parsed as Partial<WebSocketNotificationMessage>
    if (
      typeof candidate.notificationId !== 'string' ||
      !candidate.notificationId ||
      typeof candidate.title !== 'string' ||
      typeof candidate.category !== 'string' ||
      typeof candidate.eventSource !== 'string' ||
      typeof candidate.createdAtUtc !== 'string'
    ) {
      return null
    }
    return {
      notificationId: candidate.notificationId,
      deduplicationKey: candidate.deduplicationKey ?? null,
      templateCode: candidate.templateCode ?? '',
      category: candidate.category,
      eventSource: candidate.eventSource,
      title: candidate.title,
      message: typeof candidate.message === 'string' ? candidate.message : '',
      correlationId: candidate.correlationId ?? null,
      strategyVersionUuid: candidate.strategyVersionUuid ?? null,
      orderUuid: candidate.orderUuid ?? null,
      paperTradingSessionUuid: candidate.paperTradingSessionUuid ?? null,
      paperOrderUuid: candidate.paperOrderUuid ?? null,
      riskEventUuid: candidate.riskEventUuid ?? null,
      createdAtUtc: candidate.createdAtUtc,
    }
  } catch {
    return null
  }
}

export class NotificationWebSocketClient {
  private readonly options: NotificationWebSocketOptions
  private readonly backoff: BackoffConfig
  private readonly randomFn: () => number
  private readonly scheduleTimeout: (fn: () => void, ms: number) => ReturnType<typeof setTimeout>
  private readonly cancelTimeout: (id: ReturnType<typeof setTimeout>) => void
  private readonly clientFactory: StompClientFactory

  private client: StompClientLike | null = null
  private subscription: StompSubscription | null = null
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null
  private status: WebSocketConnectionStatus = 'disconnected'
  private intentionallyDisconnected = true
  private hasConnectedOnce = false
  private consecutiveFailures = 0
  private receivedAuthFailure = false
  private lastCloseCode: number | null = null

  constructor(options: NotificationWebSocketOptions) {
    this.options = options
    this.backoff = { ...DEFAULT_WS_BACKOFF, ...options.backoff }
    this.randomFn = options.random ?? Math.random
    this.scheduleTimeout =
      options.scheduleTimeout ?? ((fn, ms) => globalThis.setTimeout(fn, ms))
    this.cancelTimeout =
      options.cancelTimeout ?? ((id) => globalThis.clearTimeout(id))
    this.clientFactory =
      options.clientFactory ??
      (() =>
        new Client({
          reconnectDelay: 0,
        }) as unknown as StompClientLike)
  }

  getStatus(): WebSocketConnectionStatus {
    return this.status
  }

  connect(): void {
    const wsEnabled = this.options.wsEnabledResolver
      ? this.options.wsEnabledResolver()
      : isWebSocketFeatureEnabled()

    if (!wsEnabled) {
      this.clearReconnectTimer()
      this.intentionallyDisconnected = true
      this.setStatus('unavailable', 'Real-time WebSocket delivery is disabled by configuration.')
      return
    }

    const snapshot = authSessionStore.getSnapshot()
    if (snapshot.mode !== 'backend' || !snapshot.session?.accessToken) {
      this.disconnect()
      return
    }

    this.intentionallyDisconnected = false
    this.receivedAuthFailure = false
    this.lastCloseCode = null
    this.clearReconnectTimer()
    this.setStatus(this.hasConnectedOnce ? 'reconnecting' : 'connecting')
    this.openStompClient()
  }

  disconnect(): void {
    this.intentionallyDisconnected = true
    this.clearReconnectTimer()
    this.consecutiveFailures = 0
    this.hasConnectedOnce = false
    this.teardownClient()
    this.setStatus('disconnected')
  }

  subscribeToNotifications(destination: string = STOMP_USER_NOTIFICATIONS_DESTINATION): void {
    if (destination !== STOMP_USER_NOTIFICATIONS_DESTINATION) {
      throw new Error(
        `Invalid STOMP subscription destination. Only ${STOMP_USER_NOTIFICATIONS_DESTINATION} is permitted.`,
      )
    }
    if (!this.client) {
      return
    }
    this.subscription?.unsubscribe()
    this.subscription = this.client.subscribe(STOMP_USER_NOTIFICATIONS_DESTINATION, (frame) => {
      const payload = parseWebSocketNotification(frame.body)
      if (!payload) {
        return
      }
      const processed = this.options.onNotification(payload)
      if (processed) {
        this.sendAck(payload.notificationId)
      }
    })
  }

  sendAck(notificationId: string): boolean {
    if (!notificationId || !this.client || !this.client.connected) {
      return false
    }
    try {
      this.client.publish({
        destination: STOMP_NOTIFICATION_ACK_DESTINATION,
        body: JSON.stringify({ notificationId }),
        headers: { 'content-type': 'application/json' },
      })
      return true
    } catch {
      this.options.onAckFailure?.(notificationId)
      return false
    }
  }

  private openStompClient(): void {
    this.teardownClient()

    const brokerUrl = this.options.brokerUrlResolver
      ? this.options.brokerUrlResolver()
      : getNotificationWebSocketUrl()

    // Ensure no query string tokens are ever emitted on the broker URL
    const sanitizedUrl = brokerUrl.split('?')[0]
    const client = this.clientFactory()
    this.client = client

    client.configure({
      brokerURL: sanitizedUrl,
      reconnectDelay: 0,
      heartbeatIncoming: 15_000,
      heartbeatOutgoing: 15_000,
      beforeConnect: async () => {
        if (this.intentionallyDisconnected) {
          return
        }
        let snapshot = authSessionStore.getSnapshot()
        if (snapshot.mode !== 'backend' || !snapshot.session) {
          this.disconnect()
          return
        }
        if (!authSessionStore.isAccessTokenUsable()) {
          const refreshed = await refreshAccessToken()
          if (!refreshed) {
            this.handleAuthStop('Session expired or revoked. Please sign in again.')
            return
          }
          snapshot = authSessionStore.getSnapshot()
        }
        const token = snapshot.session?.accessToken
        if (!token) {
          this.handleAuthStop('Missing authentication token.')
          return
        }
        client.configure({
          connectHeaders: {
            Authorization: `${snapshot.session?.tokenType || 'Bearer'} ${token}`,
          },
        })
      },
      onConnect: () => {
        if (this.intentionallyDisconnected) {
          void client.deactivate()
          return
        }
        const isReconnect = this.hasConnectedOnce || this.consecutiveFailures > 0
        this.hasConnectedOnce = true
        this.consecutiveFailures = 0
        this.receivedAuthFailure = false
        this.subscribeToNotifications(STOMP_USER_NOTIFICATIONS_DESTINATION)
        this.setStatus('connected')
        this.options.onConnected?.({ isReconnect })
      },
      onDisconnect: () => {
        this.subscription = null
        if (this.intentionallyDisconnected) {
          this.setStatus('disconnected')
        }
      },
      onStompError: (frame) => {
        if (isAuthErrorFrame(frame)) {
          this.receivedAuthFailure = true
          this.handleAuthStop(
            frame.headers?.message || 'WebSocket authentication rejected by server.',
          )
          return
        }
        this.scheduleReconnectIfAllowed(frame.headers?.message || 'STOMP broker error.')
      },
      onWebSocketClose: (event) => {
        this.subscription = null
        this.lastCloseCode = typeof event?.code === 'number' ? event.code : null
        if (this.intentionallyDisconnected || this.receivedAuthFailure) {
          return
        }
        if (this.lastCloseCode === 1008 || this.lastCloseCode === 4401 || this.lastCloseCode === 4403) {
          this.handleAuthStop('WebSocket closed due to unauthorized or expired session.')
          return
        }
        this.scheduleReconnectIfAllowed('Real-time connection closed unexpectedly.')
      },
      onWebSocketError: () => {
        if (!this.intentionallyDisconnected && !this.receivedAuthFailure) {
          this.scheduleReconnectIfAllowed('WebSocket endpoint is unavailable.')
        }
      },
    })

    client.activate()
  }

  private scheduleReconnectIfAllowed(detail: string): void {
    if (this.intentionallyDisconnected || this.receivedAuthFailure) {
      return
    }
    const snapshot = authSessionStore.getSnapshot()
    if (snapshot.mode !== 'backend' || !snapshot.session) {
      this.disconnect()
      return
    }
    if (this.reconnectTimer !== null) {
      return
    }

    if (this.consecutiveFailures >= this.backoff.maxConsecutiveFailures) {
      this.teardownClient()
      this.setStatus(
        'unavailable',
        'Real-time WebSocket updates are currently unavailable. REST inbox remains active.',
      )
      return
    }

    const delayMs = computeReconnectDelayMs(
      this.consecutiveFailures,
      this.backoff,
      this.randomFn,
    )
    this.consecutiveFailures += 1
    this.setStatus('reconnecting', detail)

    this.reconnectTimer = this.scheduleTimeout(() => {
      this.reconnectTimer = null
      if (this.intentionallyDisconnected || this.receivedAuthFailure) {
        return
      }
      const activeSnapshot = authSessionStore.getSnapshot()
      if (activeSnapshot.mode !== 'backend' || !activeSnapshot.session) {
        this.disconnect()
        return
      }
      this.openStompClient()
    }, delayMs)
  }

  private handleAuthStop(reason: string): void {
    this.intentionallyDisconnected = true
    this.receivedAuthFailure = true
    this.clearReconnectTimer()
    this.teardownClient()
    this.setStatus('auth_error', reason)
    this.options.onAuthFailure?.(reason)
  }

  private teardownClient(): void {
    const activeClient = this.client
    this.subscription = null
    this.client = null
    if (activeClient) {
      try {
        void activeClient.deactivate()
      } catch {
        // ignore deactivate cleanup failures
      }
    }
  }

  private clearReconnectTimer(): void {
    if (this.reconnectTimer !== null) {
      this.cancelTimeout(this.reconnectTimer)
      this.reconnectTimer = null
    }
  }

  private setStatus(status: WebSocketConnectionStatus, detail: string | null = null): void {
    if (this.status === status && detail === null) {
      return
    }
    this.status = status
    this.options.onStatusChange?.(status, detail)
  }
}
