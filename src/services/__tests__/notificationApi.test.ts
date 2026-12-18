import { beforeEach, describe, expect, it, vi } from 'vitest'
import { ApiClientError } from '../apiClient'
import { authSessionStore } from '../authSessionStore'
import { notificationApi } from '../notificationApi'
import type { AuthTokensResponse } from '../../types/api'

function createSessionTokens(overrides: Partial<AuthTokensResponse> = {}): AuthTokensResponse {
  return {
    tokenType: 'Bearer',
    accessToken: 'jwt-access-token-1',
    accessExpiresAtUtc: new Date(Date.now() + 300_000).toISOString(),
    refreshToken: 'refresh-token-value-1',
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

function jsonResponse(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json' },
  })
}

describe('notificationApi & authenticated apiClient', () => {
  beforeEach(() => {
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(createSessionTokens())
  })

  it('fetches paginated feed and unread count using backend contracts without actor userId', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(
        jsonResponse({
          success: true,
          data: {
            items: [
              {
                externalUuid: 'aaaa1111-1111-4111-8111-111111111111',
                userExternalUuid: '33333333-3333-4333-8333-333333333333',
                templateCode: 'PAPER_FILL',
                category: 'INFORMATIONAL',
                eventSource: 'PAPER',
                title: 'Paper Order Filled',
                message: 'Filled 0.5 BTC.',
                metadataJson: null,
                isRead: false,
                readAtUtc: null,
                deletedAtUtc: null,
                idempotencyKey: 'paper-fill:1',
                correlationId: 'corr-1',
                strategyVersionUuid: null,
                orderUuid: null,
                paperTradingSessionUuid: null,
                paperOrderUuid: '44444444-4444-4444-8444-444444444444',
                riskEventUuid: null,
                createdAtUtc: '2026-12-04T10:00:00Z',
              },
            ],
            page: 1,
            size: 10,
            hasNext: true,
            totalElements: 25,
            totalPages: 3,
          },
        }),
      )
      .mockResolvedValueOnce(
        jsonResponse({
          success: true,
          data: { unreadCount: 4 },
        }),
      )

    const feed = await notificationApi.getFeed({
      isRead: false,
      category: 'INFORMATIONAL',
      page: 1,
      size: 10,
    })
    const unread = await notificationApi.getUnreadCount()

    expect(feed.items).toHaveLength(1)
    expect(feed.hasNext).toBe(true)
    expect(unread.unreadCount).toBe(4)

    const [feedUrl, feedInit] = fetchSpy.mock.calls[0]
    expect(String(feedUrl)).toContain('/api/v1/notifications')
    expect(String(feedUrl)).toContain('isRead=false')
    expect(String(feedUrl)).toContain('category=INFORMATIONAL')
    expect(String(feedUrl)).toContain('page=1')
    expect(String(feedUrl)).toContain('size=10')
    expect(String(feedUrl)).not.toContain('userId')
    expect((feedInit?.headers as Record<string, string> | undefined)?.Authorization).toBe(
      'Bearer jwt-access-token-1',
    )

    const [unreadUrl] = fetchSpy.mock.calls[1]
    expect(String(unreadUrl)).toBe('/api/v1/notifications/unread-count')
  })

  it('calls detail, markAsRead, markAllAsRead, softDelete, listPreferences and upsertPreference endpoints', async () => {
    const uuid = 'bbbb2222-2222-4222-8222-222222222222'
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(jsonResponse({ success: true, data: { externalUuid: uuid } }))
      .mockResolvedValueOnce(
        jsonResponse({ success: true, data: { externalUuid: uuid, isRead: true } }),
      )
      .mockResolvedValueOnce(jsonResponse({ success: true, data: { markedCount: 3 } }))
      .mockResolvedValueOnce(
        jsonResponse({ success: true, data: { externalUuid: uuid, deletedAtUtc: '2026-12-04T10:05:00Z' } }),
      )
      .mockResolvedValueOnce(jsonResponse({ success: true, data: [] }))
      .mockResolvedValueOnce(
        jsonResponse({
          success: true,
          data: {
            eventSource: 'RISK',
            inAppEnabled: true,
            websocketToastEnabled: false,
            minSeverity: 'CRITICAL',
            muteUntilUtc: null,
            currentlyMuted: false,
            createdAtUtc: null,
            updatedAtUtc: '2026-12-04T10:06:00Z',
          },
        }),
      )

    await notificationApi.getNotification(uuid)
    const readRes = await notificationApi.markAsRead(uuid)
    const readAllRes = await notificationApi.markAllAsRead()
    const delRes = await notificationApi.softDelete(uuid)
    await notificationApi.listPreferences()
    const prefRes = await notificationApi.upsertPreference('RISK', {
      inAppEnabled: true,
      websocketToastEnabled: false,
      minSeverity: 'CRITICAL',
      muteUntilUtc: null,
    })

    expect(readRes.isRead).toBe(true)
    expect(readAllRes.markedCount).toBe(3)
    expect(delRes.deletedAtUtc).toBeTruthy()
    expect(prefRes.minSeverity).toBe('CRITICAL')

    expect(fetchSpy.mock.calls[0][0]).toBe(`/api/v1/notifications/${uuid}`)
    expect(fetchSpy.mock.calls[1][1]?.method).toBe('PATCH')
    expect(fetchSpy.mock.calls[2][0]).toBe('/api/v1/notifications/read-all')
    expect(fetchSpy.mock.calls[3][1]?.method).toBe('DELETE')
    expect(fetchSpy.mock.calls[4][0]).toBe('/api/v1/notifications/preferences')
    expect(fetchSpy.mock.calls[5][0]).toBe('/api/v1/notifications/preferences/RISK')
    expect(fetchSpy.mock.calls[5][1]?.method).toBe('PUT')
    expect(String(fetchSpy.mock.calls[5][1]?.body)).not.toContain('userId')
  })

  it('refreshes access token once on 401 and retries original request', async () => {
    const fetchSpy = vi
      .spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(
        jsonResponse(
          {
            success: false,
            code: 'UNAUTHORIZED',
            message: 'Access token expired',
            status: 401,
          },
          401,
        ),
      )
      .mockResolvedValueOnce(
        jsonResponse({
          success: true,
          data: createSessionTokens({
            accessToken: 'jwt-access-token-2',
            refreshToken: 'refresh-token-value-2',
          }),
        }),
      )
      .mockResolvedValueOnce(
        jsonResponse({
          success: true,
          data: { unreadCount: 7 },
        }),
      )

    const result = await notificationApi.getUnreadCount()
    expect(result.unreadCount).toBe(7)
    expect(fetchSpy).toHaveBeenCalledTimes(3)
    expect(authSessionStore.getSnapshot().session?.accessToken).toBe('jwt-access-token-2')
  })

  it('handles 403, 404, 400 validation fieldErrors, and network failures cleanly', async () => {
    vi.spyOn(globalThis, 'fetch')
      .mockResolvedValueOnce(
        jsonResponse(
          { success: false, code: 'ACCESS_DENIED', message: 'Forbidden', status: 403 },
          403,
        ),
      )
      .mockResolvedValueOnce(
        jsonResponse(
          { success: false, code: 'NOT_FOUND', message: 'Notification not found', status: 404 },
          404,
        ),
      )
      .mockResolvedValueOnce(
        jsonResponse(
          {
            success: false,
            code: 'VALIDATION_FAILED',
            message: 'Validation failed',
            status: 400,
            fieldErrors: [{ field: 'minSeverity', message: 'must not be null' }],
          },
          400,
        ),
      )
      .mockRejectedValueOnce(new TypeError('Failed to fetch'))

    await expect(notificationApi.markAllAsRead()).rejects.toMatchObject({
      name: 'ApiClientError',
      status: 403,
      code: 'ACCESS_DENIED',
    })

    await expect(
      notificationApi.getNotification('99999999-9999-4999-8999-999999999999'),
    ).rejects.toMatchObject({
      status: 404,
      code: 'NOT_FOUND',
    })

    try {
      await notificationApi.upsertPreference('RISK', {
        inAppEnabled: true,
        websocketToastEnabled: true,
        minSeverity: 'CRITICAL',
        muteUntilUtc: null,
      })
      expect.unreachable('Expected validation error')
    } catch (err) {
      expect(err).toBeInstanceOf(ApiClientError)
      const apiErr = err as ApiClientError
      expect(apiErr.status).toBe(400)
      expect(apiErr.fieldErrors[0].field).toBe('minSeverity')
    }

    await expect(notificationApi.getUnreadCount()).rejects.toMatchObject({
      status: 0,
      code: 'NETWORK_ERROR',
    })
  })
})
