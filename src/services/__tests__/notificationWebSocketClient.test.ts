import type { IFrame, IMessage, StompSubscription } from '@stomp/stompjs'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { AuthTokensResponse } from '../../types/api'
import type { WebSocketConnectionStatus, WebSocketNotificationMessage } from '../../types/notifications'
import { authSessionStore } from '../authSessionStore'
import {
  computeReconnectDelayMs,
  NotificationWebSocketClient,
  STOMP_NOTIFICATION_ACK_DESTINATION,
  STOMP_USER_NOTIFICATIONS_DESTINATION,
  type StompClientLike,
} from '../notificationWebSocketClient'

class FakeStompClient implements StompClientLike {
  active = false
  connected = false
  failOnActivate = false
  config: Parameters<StompClientLike['configure']>[0] = {}
  subscriptions: Array<{ destination: string; callback: (message: IMessage) => void }> = []
  published: Array<{ destination: string; body?: string; headers?: Record<string, string> }> = []
  deactivateCount = 0

  configure(config: Parameters<StompClientLike['configure']>[0]): void {
    this.config = { ...this.config, ...config }
  }

  activate(): void {
    this.active = true
    void Promise.resolve(this.config.beforeConnect?.(this)).then(() => {
      if (!this.active) {
        return
      }
      if (this.failOnActivate) {
        this.emitClose(1006)
        return
      }
      this.connected = true
      this.config.onConnect?.({ command: 'CONNECTED', headers: {}, body: '' } as unknown as IFrame)
    })
  }

  deactivate(): void {
    this.active = false
    this.connected = false
    this.deactivateCount += 1
  }

  subscribe(
    destination: string,
    callback: (message: IMessage) => void,
  ): StompSubscription {
    this.subscriptions.push({ destination, callback })
    return {
      id: `sub-${this.subscriptions.length}`,
      unsubscribe: () => {
        this.subscriptions = this.subscriptions.filter((s) => s.callback !== callback)
      },
    }
  }

  publish(params: { destination: string; body?: string; headers?: Record<string, string> }): void {
    this.published.push(params)
  }

  emitNotification(payload: WebSocketNotificationMessage): void {
    const frame = { body: JSON.stringify(payload) } as IMessage
    for (const sub of this.subscriptions) {
      sub.callback(frame)
    }
  }

  emitStompError(message: string): void {
    this.connected = false
    this.config.onStompError?.({
      command: 'ERROR',
      headers: { message },
      body: message,
    } as unknown as IFrame)
  }

  emitClose(code = 1006): void {
    this.connected = false
    this.config.onWebSocketClose?.({ code } as CloseEvent)
  }
}

function createTokens(overrides: Partial<AuthTokensResponse> = {}): AuthTokensResponse {
  return {
    tokenType: 'Bearer',
    accessToken: 'secret-jwt-access-token',
    accessExpiresAtUtc: new Date(Date.now() + 300_000).toISOString(),
    refreshToken: 'secret-refresh-token',
    refreshExpiresAtUtc: new Date(Date.now() + 3_600_000).toISOString(),
    sessionExternalUuid: '11111111-1111-4111-8111-111111111111',
    refreshTokenExternalUuid: '22222222-2222-4222-8222-222222222222',
    user: {
      externalUuid: '33333333-3333-4333-8333-333333333333',
      email: 'trader@algoforge.io',
      username: 'trader',
      displayName: 'Lead Trader',
      preferredTimezone: 'Asia/Kolkata',
      accountStatus: 'ACTIVE',
      roles: ['TRADER'],
      permissions: ['NOTIFICATION_READ', 'NOTIFICATION_MANAGE'],
      lastLoginAtUtc: null,
      createdAtUtc: null,
    },
    ...overrides,
  }
}

describe('NotificationWebSocketClient', () => {
  beforeEach(() => {
    vi.useFakeTimers()
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(createTokens())
  })

  afterEach(() => {
    vi.useRealTimers()
  })

  it('connects with Bearer header, avoids JWT query params or logs, and subscribes only to /user/queue/notifications', async () => {
    const fakeClients: FakeStompClient[] = []
    const statuses: WebSocketConnectionStatus[] = []
    const consoleSpy = vi.spyOn(console, 'log').mockImplementation(() => undefined)
    const warnSpy = vi.spyOn(console, 'warn').mockImplementation(() => undefined)

    const wsClient = new NotificationWebSocketClient({
      brokerUrlResolver: () => 'ws://localhost:5173/ws/notifications',
      clientFactory: () => {
        const c = new FakeStompClient()
        fakeClients.push(c)
        return c
      },
      onNotification: () => true,
      onStatusChange: (status) => statuses.push(status),
    })

    wsClient.connect()
    await vi.runAllTimersAsync()

    expect(fakeClients).toHaveLength(1)
    const active = fakeClients[0]
    expect(active.config.brokerURL).toBe('ws://localhost:5173/ws/notifications')
    expect(active.config.brokerURL).not.toContain('token')
    expect(active.config.connectHeaders?.Authorization).toBe('Bearer secret-jwt-access-token')
    expect(active.subscriptions.map((s) => s.destination)).toEqual([
      STOMP_USER_NOTIFICATIONS_DESTINATION,
    ])
    expect(statuses).toContain('connected')

    expect(() => wsClient.subscribeToNotifications('/user/other-user/queue/notifications')).toThrow()
    expect(consoleSpy).not.toHaveBeenCalled()
    expect(warnSpy).not.toHaveBeenCalled()
  })

  it('sends ACK to /app/notifications/ack strictly after handler processes message and survives ACK errors', async () => {
    const fakeClients: FakeStompClient[] = []
    const onAckFailure = vi.fn()
    let shouldAccept = true

    const wsClient = new NotificationWebSocketClient({
      clientFactory: () => {
        const c = new FakeStompClient()
        fakeClients.push(c)
        return c
      },
      onNotification: () => shouldAccept,
      onAckFailure,
    })

    wsClient.connect()
    await vi.runAllTimersAsync()
    const client = fakeClients[0]

    const samplePayload: WebSocketNotificationMessage = {
      notificationId: 'aaaa1111-1111-4111-8111-111111111111',
      deduplicationKey: 'dedup-1',
      templateCode: 'RISK_KILL_SWITCH',
      category: 'CRITICAL',
      eventSource: 'RISK',
      title: 'Kill Switch',
      message: 'Emergency stop triggered.',
      correlationId: 'corr-risk-1',
      strategyVersionUuid: null,
      orderUuid: null,
      paperTradingSessionUuid: null,
      paperOrderUuid: null,
      riskEventUuid: null,
      createdAtUtc: '2026-12-04T10:00:00Z',
    }

    // Rejected handler does not send ACK
    shouldAccept = false
    client.emitNotification(samplePayload)
    expect(client.published).toHaveLength(0)

    // Accepted handler sends ACK with notificationId only
    shouldAccept = true
    client.emitNotification(samplePayload)
    expect(client.published).toHaveLength(1)
    expect(client.published[0].destination).toBe(STOMP_NOTIFICATION_ACK_DESTINATION)
    expect(JSON.parse(client.published[0].body ?? '{}')).toEqual({
      notificationId: samplePayload.notificationId,
    })

    // ACK failure does not throw or crash caller
    vi.spyOn(client, 'publish').mockImplementation(() => {
      throw new Error('STOMP write failed')
    })
    expect(() => client.emitNotification(samplePayload)).not.toThrow()
    expect(onAckFailure).toHaveBeenCalledWith(samplePayload.notificationId)
  })

  it('stops reconnecting immediately on invalid/expired auth errors', async () => {
    const fakeClients: FakeStompClient[] = []
    const statuses: WebSocketConnectionStatus[] = []
    const onAuthFailure = vi.fn()

    const wsClient = new NotificationWebSocketClient({
      clientFactory: () => {
        const c = new FakeStompClient()
        fakeClients.push(c)
        return c
      },
      onNotification: () => true,
      onStatusChange: (s) => statuses.push(s),
      onAuthFailure,
    })

    wsClient.connect()
    await vi.runAllTimersAsync()

    fakeClients[0].emitStompError('401 Unauthorized: revoked JWT session')
    await vi.advanceTimersByTimeAsync(60_000)

    expect(onAuthFailure).toHaveBeenCalledTimes(1)
    expect(wsClient.getStatus()).toBe('auth_error')
    expect(fakeClients).toHaveLength(1)
  })

  it('uses bounded exponential backoff with jitter and transitions to unavailable after max failures', async () => {
    expect(
      computeReconnectDelayMs(0, {
        minDelayMs: 1000,
        maxDelayMs: 30000,
        factor: 2,
        jitterRatio: 0.25,
        maxConsecutiveFailures: 5,
      }, () => 0.5),
    ).toBe(1000)

    expect(
      computeReconnectDelayMs(10, {
        minDelayMs: 1000,
        maxDelayMs: 30000,
        factor: 2,
        jitterRatio: 0.25,
        maxConsecutiveFailures: 5,
      }, () => 1),
    ).toBe(30000)

    const fakeClients: FakeStompClient[] = []
    const reconnectEvents: boolean[] = []
    let failConnections = false

    const wsClient = new NotificationWebSocketClient({
      backoff: { minDelayMs: 1000, maxDelayMs: 4000, factor: 2, jitterRatio: 0, maxConsecutiveFailures: 2 },
      random: () => 0.5,
      clientFactory: () => {
        const c = new FakeStompClient()
        c.failOnActivate = failConnections
        fakeClients.push(c)
        return c
      },
      onNotification: () => true,
      onConnected: ({ isReconnect }) => reconnectEvents.push(isReconnect),
    })

    wsClient.connect()
    await vi.advanceTimersByTimeAsync(1)
    expect(fakeClients).toHaveLength(1)
    expect(reconnectEvents).toEqual([false])

    // First reconnect succeeds after 1000ms -> resets failure counter
    fakeClients[0].emitClose(1006)
    expect(wsClient.getStatus()).toBe('reconnecting')
    await vi.advanceTimersByTimeAsync(999)
    expect(fakeClients).toHaveLength(1)
    await vi.advanceTimersByTimeAsync(2)
    expect(fakeClients).toHaveLength(2)
    expect(reconnectEvents).toEqual([false, true])

    // Now simulate persistently down server failing every handshake -> stops cleanly after maxConsecutiveFailures=2
    failConnections = true
    fakeClients[1].emitClose(1006) // failure #1 -> schedules 1000ms
    await vi.advanceTimersByTimeAsync(1001) // opens client #3, fails #2 -> schedules 2000ms
    expect(fakeClients).toHaveLength(3)
    expect(wsClient.getStatus()).toBe('reconnecting')
    await vi.advanceTimersByTimeAsync(2001) // opens client #4, hits maxConsecutiveFailures -> unavailable
    expect(fakeClients).toHaveLength(4)
    expect(wsClient.getStatus()).toBe('unavailable')
  })

  it('stops reconnecting cleanly on logout disconnect and respects disabled WS config', async () => {
    const fakeClients: FakeStompClient[] = []

    const disabledClient = new NotificationWebSocketClient({
      wsEnabledResolver: () => false,
      clientFactory: () => {
        const c = new FakeStompClient()
        fakeClients.push(c)
        return c
      },
      onNotification: () => true,
    })
    disabledClient.connect()
    expect(disabledClient.getStatus()).toBe('unavailable')
    expect(fakeClients).toHaveLength(0)

    const liveClient = new NotificationWebSocketClient({
      clientFactory: () => {
        const c = new FakeStompClient()
        fakeClients.push(c)
        return c
      },
      onNotification: () => true,
    })
    liveClient.connect()
    await vi.advanceTimersByTimeAsync(1)
    fakeClients[0].emitClose(1006)
    expect(liveClient.getStatus()).toBe('reconnecting')

    liveClient.disconnect()
    await vi.advanceTimersByTimeAsync(60_000)
    expect(liveClient.getStatus()).toBe('disconnected')
    expect(fakeClients[0].deactivateCount).toBeGreaterThanOrEqual(1)
    expect(fakeClients).toHaveLength(1)
  })
})
