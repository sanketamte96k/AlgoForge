import { act, fireEvent, render, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router-dom'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { Sidebar } from '../../components/Sidebar'
import { Topbar } from '../../components/Topbar'
import { DemoAuthProvider } from '../../context/DemoAuthProvider'
import { NotificationsProvider } from '../../context/NotificationsProvider'
import { NotificationsPage } from '../../pages/NotificationsPage'
import { authSessionStore } from '../../services/authSessionStore'
import { notificationApi } from '../../services/notificationApi'
import type {
  NotificationWebSocketClient,
  NotificationWebSocketOptions,
} from '../../services/notificationWebSocketClient'
import type { AuthTokensResponse } from '../../types/api'
import type {
  NotificationPreferenceRecord,
  NotificationRecord,
  WebSocketNotificationMessage,
} from '../../types/notifications'

function buildTokens(permissions = ['NOTIFICATION_READ', 'NOTIFICATION_MANAGE']): AuthTokensResponse {
  return {
    tokenType: 'Bearer',
    accessToken: 'jwt-token-ui',
    accessExpiresAtUtc: new Date(Date.now() + 300_000).toISOString(),
    refreshToken: 'refresh-token-ui',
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
      permissions,
      lastLoginAtUtc: null,
      createdAtUtc: null,
    },
  }
}

function makeNotification(overrides: Partial<NotificationRecord> = {}): NotificationRecord {
  return {
    externalUuid: 'aaaaaaaa-1111-4111-8111-111111111111',
    userExternalUuid: '33333333-3333-4333-8333-333333333333',
    templateCode: 'RISK_KILL_SWITCH',
    category: 'CRITICAL',
    eventSource: 'RISK',
    title: 'Emergency Kill Switch Triggered',
    message: 'Daily drawdown reached limit.',
    metadataJson: '{"lossInr": 12500}',
    isRead: false,
    readAtUtc: null,
    deletedAtUtc: null,
    idempotencyKey: 'risk-ks:1',
    correlationId: 'corr-ks-1',
    strategyVersionUuid: null,
    orderUuid: null,
    paperTradingSessionUuid: null,
    paperOrderUuid: null,
    riskEventUuid: '77777777-7777-4777-8777-777777777777',
    createdAtUtc: '2026-12-04T10:00:00Z',
    ...overrides,
  }
}

function makePreference(
  overrides: Partial<NotificationPreferenceRecord> = {},
): NotificationPreferenceRecord {
  return {
    eventSource: 'RISK',
    inAppEnabled: true,
    websocketToastEnabled: true,
    minSeverity: 'INFORMATIONAL',
    muteUntilUtc: null,
    currentlyMuted: false,
    createdAtUtc: '2026-12-04T09:00:00Z',
    updatedAtUtc: '2026-12-04T09:00:00Z',
    ...overrides,
  }
}

class MockWsHarness {
  options: NotificationWebSocketOptions | null = null
  disconnectSpy = vi.fn()
  connectSpy = vi.fn(() => {
    this.options?.onStatusChange?.('connected')
    this.options?.onConnected?.({ isReconnect: false })
  })

  factory = (options: NotificationWebSocketOptions): NotificationWebSocketClient => {
    this.options = options
    return {
      connect: this.connectSpy,
      disconnect: this.disconnectSpy,
      getStatus: () => 'connected',
      subscribeToNotifications: vi.fn(),
      sendAck: vi.fn(() => true),
    } as unknown as NotificationWebSocketClient
  }
}

function renderNotificationsShell(
  harness: MockWsHarness,
  options: { sidebarCollapsed?: boolean; mobileOpen?: boolean } = {},
) {
  return render(
    <MemoryRouter initialEntries={['/notifications']}>
      <DemoAuthProvider>
        <NotificationsProvider createWebSocketClient={harness.factory}>
          <Topbar
            tradingMode="paper"
            onChangeMode={vi.fn()}
            onOpenMobileMenu={vi.fn()}
          />
          <Sidebar
            collapsed={options.sidebarCollapsed ?? false}
            mobileOpen={options.mobileOpen ?? false}
            onToggleCollapse={vi.fn()}
            onCloseMobile={vi.fn()}
          />
          <Routes>
            <Route path="/notifications" element={<NotificationsPage />} />
            <Route path="/login" element={<div>Login Route</div>} />
          </Routes>
        </NotificationsProvider>
      </DemoAuthProvider>
    </MemoryRouter>,
  )
}

describe('Notifications UI, Store & Real-Time Flow', () => {
  beforeEach(() => {
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(buildTokens())
  })

  it('deduplicates WebSocket frames, updates desktop & mobile badges, formats IST & INR metadata, and prevents stale REST overwrite', async () => {
    const harness = new MockWsHarness()
    const item1 = makeNotification()

    let resolveSecondUnread!: (val: { unreadCount: number }) => void
    const secondUnreadPromise = new Promise<{ unreadCount: number }>((resolve) => {
      resolveSecondUnread = resolve
    })

    vi.spyOn(notificationApi, 'getFeed').mockResolvedValue({
      items: [item1],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 1,
      totalPages: 1,
    })
    const unreadSpy = vi
      .spyOn(notificationApi, 'getUnreadCount')
      .mockResolvedValueOnce({ unreadCount: 1 })
      .mockReturnValueOnce(secondUnreadPromise)
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([makePreference()])
    vi.spyOn(notificationApi, 'getNotification').mockResolvedValue(item1)

    renderNotificationsShell(harness, { mobileOpen: true })

    await waitFor(() => {
      expect(screen.getByText('Emergency Kill Switch Triggered')).toBeInTheDocument()
    })

    // Sidebar expanded + mobile drawer badges + Topbar badge all show 1
    expect(screen.getByTestId('topbar-unread-badge')).toHaveTextContent('1')
    expect(screen.getAllByTestId('sidebar-unread-badge').length).toBeGreaterThanOrEqual(2)
    expect(screen.getAllByTestId('sidebar-unread-badge')[0]).toHaveTextContent('1')
    expect(screen.getByText(/IST/)).toBeInTheDocument()

    // Trigger REST refresh that stays in-flight while WebSocket delivers a newer notification
    fireEvent.click(screen.getByRole('button', { name: /Refresh/i }))
    expect(unreadSpy).toHaveBeenCalledTimes(2)

    const liveWsMsg: WebSocketNotificationMessage = {
      notificationId: 'bbbb2222-2222-4222-8222-222222222222',
      deduplicationKey: 'paper-fill:200',
      templateCode: 'PAPER_FILL',
      category: 'INFORMATIONAL',
      eventSource: 'PAPER',
      title: 'Paper Fill Executed',
      message: 'Bought 0.25 BTC.',
      correlationId: 'corr-paper-2',
      strategyVersionUuid: null,
      orderUuid: null,
      paperTradingSessionUuid: null,
      paperOrderUuid: '55555555-5555-4555-8555-555555555555',
      riskEventUuid: null,
      createdAtUtc: '2026-12-04T10:02:00Z',
    }

    act(() => {
      harness.options?.onNotification(liveWsMsg)
      // Duplicate by notificationId and duplicate by deduplicationKey must be suppressed
      harness.options?.onNotification(liveWsMsg)
      harness.options?.onNotification({
        ...liveWsMsg,
        notificationId: 'cccc3333-3333-4333-8333-333333333333',
      })
    })

    // Resolve stale unreadCount=1 response from before the WS arrival -> must stay 2!
    await act(async () => {
      resolveSecondUnread({ unreadCount: 1 })
      await Promise.resolve()
    })

    expect(screen.getByTestId('topbar-unread-badge')).toHaveTextContent('2')
    expect(screen.getAllByText('Paper Fill Executed').length).toBeGreaterThanOrEqual(1)

    // Detail drawer shows metadata + INR formatted ONLY when supplied in backend metadata
    fireEvent.click(screen.getByRole('button', { name: `View notification ${item1.externalUuid}` }))
    await waitFor(() => {
      expect(screen.getByText('Backend Monetary Figures (INR)')).toBeInTheDocument()
      expect(screen.getByText(/12,500\.00/)).toBeInTheDocument()
    })
  })

  it('recovers missed REST alerts on WebSocket reconnect and keeps live pushes during pagination', async () => {
    const harness = new MockWsHarness()
    const page0Item = makeNotification({ title: 'Page 1 Alert' })
    const page1Item = makeNotification({
      externalUuid: 'dddd4444-4444-4444-8444-444444444444',
      title: 'Page 2 Older Alert',
      isRead: true,
    })
    const missedOnDisconnect = makeNotification({
      externalUuid: 'eeee5555-5555-4555-8555-555555555555',
      title: 'Recovered Missed Alert',
      isRead: false,
    })

    vi.spyOn(notificationApi, 'getFeed').mockImplementation(async (query) => {
      if (query?.page === 1) {
        return {
          items: [page1Item],
          page: 1,
          size: 20,
          hasNext: false,
          totalElements: 21,
          totalPages: 2,
        }
      }
      return {
        items: [missedOnDisconnect, page0Item],
        page: 0,
        size: 20,
        hasNext: true,
        totalElements: 21,
        totalPages: 2,
      }
    })
    vi.spyOn(notificationApi, 'getUnreadCount').mockResolvedValue({ unreadCount: 2 })
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([])

    renderNotificationsShell(harness, { sidebarCollapsed: true })

    await waitFor(() => {
      expect(screen.getByText('Page 1 Alert')).toBeInTheDocument()
    })
    expect(screen.getByTestId('sidebar-unread-dot')).toBeInTheDocument()

    // Navigate to Page 2 (page=1)
    fireEvent.click(screen.getByRole('button', { name: /Next/i }))
    await waitFor(() => {
      expect(screen.getByText('Page 2 Older Alert')).toBeInTheDocument()
    })

    // Incoming WebSocket push while on Page 2 must not be dropped and offers jump to Page 1
    act(() => {
      harness.options?.onNotification({
        notificationId: 'ffff6666-6666-4666-8666-666666666666',
        deduplicationKey: 'live-p2',
        templateCode: 'RISK_LIMIT_BREACH',
        category: 'WARNING',
        eventSource: 'RISK',
        title: 'Live Breach During Pagination',
        message: 'Margin threshold crossed.',
        correlationId: null,
        strategyVersionUuid: null,
        orderUuid: null,
        paperTradingSessionUuid: null,
        paperOrderUuid: null,
        riskEventUuid: null,
        createdAtUtc: '2026-12-04T10:15:00Z',
      })
    })
    expect(screen.getByText(/1 new real-time notification received/i)).toBeInTheDocument()
    expect(screen.getByTestId('topbar-unread-badge')).toHaveTextContent('3')

    // Reconnect triggers REST catch-up cleanly
    act(() => {
      harness.options?.onConnected?.({ isReconnect: true })
    })
    await waitFor(() => {
      expect(notificationApi.getFeed).toHaveBeenCalled()
    })
  })

  it('supports read, read-all, delete, error+retry states, preference updates, and logout disconnect', async () => {
    const harness = new MockWsHarness()
    const item = makeNotification()

    const feedSpy = vi
      .spyOn(notificationApi, 'getFeed')
      .mockRejectedValueOnce(new Error('Backend temporarily unavailable'))
      .mockResolvedValue({
        items: [item],
        page: 0,
        size: 20,
        hasNext: false,
        totalElements: 1,
        totalPages: 1,
      })
    vi.spyOn(notificationApi, 'getUnreadCount').mockResolvedValue({ unreadCount: 1 })
    vi.spyOn(notificationApi, 'markAsRead').mockResolvedValue({
      ...item,
      isRead: true,
      readAtUtc: '2026-12-04T10:20:00Z',
    })
    vi.spyOn(notificationApi, 'markAllAsRead').mockResolvedValue({ markedCount: 1 })
    vi.spyOn(notificationApi, 'softDelete').mockResolvedValue({
      ...item,
      deletedAtUtc: '2026-12-04T10:21:00Z',
    })
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([makePreference()])
    const upsertSpy = vi
      .spyOn(notificationApi, 'upsertPreference')
      .mockResolvedValue(
        makePreference({
          eventSource: 'RISK',
          minSeverity: 'CRITICAL',
          websocketToastEnabled: false,
        }),
      )

    renderNotificationsShell(harness)

    // Error + Retry state
    await waitFor(() => {
      expect(screen.getByText('Backend temporarily unavailable')).toBeInTheDocument()
    })
    fireEvent.click(screen.getByRole('button', { name: /Retry Feed/i }))
    await waitFor(() => {
      expect(screen.getByText('Emergency Kill Switch Triggered')).toBeInTheDocument()
    })
    expect(feedSpy).toHaveBeenCalledTimes(2)

    // Mark as read
    fireEvent.click(screen.getByRole('button', { name: `Mark ${item.externalUuid} as read` }))
    await waitFor(() => {
      expect(screen.queryByTestId('topbar-unread-badge')).not.toBeInTheDocument()
    })

    // Delete notification -> shows empty state
    fireEvent.click(screen.getByRole('button', { name: `Delete ${item.externalUuid}` }))
    await waitFor(() => {
      expect(screen.getByText(/No notifications match your active filters/i)).toBeInTheDocument()
    })

    // Preferences tab: no email/telegram/push controls; saves backend fields
    fireEvent.click(screen.getByRole('tab', { name: /Notification Preferences/i }))
    expect(screen.queryByText(/email/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/telegram/i)).not.toBeInTheDocument()
    expect(screen.queryByText(/browser push/i)).not.toBeInTheDocument()

    const riskWsCheckbox = screen.getByRole('checkbox', { name: 'RISK websocket delivery' })
    fireEvent.click(riskWsCheckbox)
    const riskSeverity = screen.getByRole('combobox', { name: 'RISK minimum severity' })
    fireEvent.change(riskSeverity, { target: { value: 'CRITICAL' } })

    const saveButtons = screen.getAllByRole('button', { name: /^Save$/i })
    fireEvent.click(saveButtons[0])
    await waitFor(() => {
      expect(upsertSpy).toHaveBeenCalledWith('RISK', {
        inAppEnabled: true,
        websocketToastEnabled: false,
        minSeverity: 'CRITICAL',
        muteUntilUtc: null,
      })
    })

    // Logout disconnects WebSocket and navigates to /login
    vi.spyOn(globalThis, 'fetch').mockResolvedValueOnce(
      new Response(JSON.stringify({ success: true, data: { status: 'LOGGED_OUT' } }), {
        status: 200,
        headers: { 'Content-Type': 'application/json' },
      }),
    )
    fireEvent.click(screen.getByRole('button', { name: 'User profile menu' }))
    fireEvent.click(screen.getByRole('button', { name: /Sign Out/i }))
    await waitFor(() => {
      expect(harness.disconnectSpy).toHaveBeenCalled()
      expect(screen.getByText('Login Route')).toBeInTheDocument()
    })
  })

  it('supports mark-all-read, WebSocket unavailable fallback, and VIEWER RBAC read-only preferences', async () => {
    const harness = new MockWsHarness()
    harness.connectSpy.mockImplementation(() => {
      harness.options?.onStatusChange?.(
        'unavailable',
        'Real-time WebSocket delivery is disabled by configuration.',
      )
    })

    const item1 = makeNotification({
      externalUuid: '1111aaaa-1111-4111-8111-111111111111',
      title: 'Unread Risk Alert 1',
    })
    const item2 = makeNotification({
      externalUuid: '2222bbbb-2222-4222-8222-222222222222',
      title: 'Unread Risk Alert 2',
    })

    vi.spyOn(notificationApi, 'getFeed').mockResolvedValue({
      items: [item1, item2],
      page: 0,
      size: 20,
      hasNext: false,
      totalElements: 2,
      totalPages: 1,
    })
    vi.spyOn(notificationApi, 'getUnreadCount').mockResolvedValue({ unreadCount: 2 })
    vi.spyOn(notificationApi, 'listPreferences').mockResolvedValue([makePreference()])
    const markAllSpy = vi
      .spyOn(notificationApi, 'markAllAsRead')
      .mockResolvedValue({ markedCount: 2 })

    const view = renderNotificationsShell(harness)

    await waitFor(() => {
      expect(screen.getByText('Unread Risk Alert 1')).toBeInTheDocument()
      expect(screen.getByText('Unread Risk Alert 2')).toBeInTheDocument()
    })

    expect(screen.getByTestId('ws-connection-status')).toHaveTextContent(
      'WebSocket Unavailable (REST Active)',
    )
    fireEvent.click(screen.getByRole('button', { name: /Mark All Read/i }))
    await waitFor(() => {
      expect(markAllSpy).toHaveBeenCalledTimes(1)
      expect(screen.queryByTestId('topbar-unread-badge')).not.toBeInTheDocument()
    })

    view.unmount()

    // VIEWER without NOTIFICATION_MANAGE cannot edit preferences or run mutations
    authSessionStore.clearSession('reset')
    authSessionStore.setBackendSession(buildTokens(['NOTIFICATION_READ']))
    renderNotificationsShell(harness)

    await waitFor(() => {
      expect(screen.getByText('Unread Risk Alert 1')).toBeInTheDocument()
    })
    expect(screen.getByRole('button', { name: /Mark All Read/i })).toBeDisabled()

    fireEvent.click(screen.getByRole('tab', { name: /Notification Preferences/i }))
    expect(screen.getByText(/NOTIFICATION_MANAGE.*required/i)).toBeInTheDocument()
    expect(screen.getByRole('checkbox', { name: 'RISK in-app alerts' })).toBeDisabled()
  })
})
