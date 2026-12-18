import {
  AlertCircle,
  AlertTriangle,
  Bell,
  Check,
  CheckCheck,
  ChevronLeft,
  ChevronRight,
  Eye,
  Info,
  Loader2,
  Radio,
  RefreshCw,
  Search,
  Settings2,
  Trash2,
  WifiOff,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { NotificationDetailDrawer } from '../components/notifications/NotificationDetailDrawer'
import { NotificationPreferencesPanel } from '../components/notifications/NotificationPreferencesPanel'
import { useDemoAuth } from '../context/demoAuth'
import {
  type NotificationCategoryFilter,
  type NotificationReadFilter,
  useNotifications,
} from '../context/notificationsContext'
import type { NotificationRecord, WebSocketConnectionStatus } from '../types/notifications'
import { formatNotificationTimestampIst } from '../utils/formatters'

type NotificationTab = 'center' | 'preferences'

function wsStatusBadge(status: WebSocketConnectionStatus): {
  label: string
  toneClass: string
  live: boolean
} {
  switch (status) {
    case 'connected':
      return {
        label: 'Live WebSocket Connected',
        toneClass: 'border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]',
        live: true,
      }
    case 'connecting':
    case 'reconnecting':
      return {
        label: status === 'reconnecting' ? 'Reconnecting Stream...' : 'Connecting Stream...',
        toneClass: 'border-amber-500/35 bg-amber-500/12 text-amber-300',
        live: false,
      }
    case 'auth_error':
      return {
        label: 'Session Auth Required',
        toneClass: 'border-[#ef4444]/40 bg-[#ef4444]/12 text-[#fca5a5]',
        live: false,
      }
    case 'unavailable':
      return {
        label: 'WebSocket Unavailable (REST Active)',
        toneClass: 'border-slate-600/50 bg-[#181d26] text-slate-300',
        live: false,
      }
    default:
      return {
        label: 'Stream Disconnected',
        toneClass: 'border-[#252c38] bg-[#181d26] text-slate-400',
        live: false,
      }
  }
}

export function NotificationsPage() {
  const navigate = useNavigate()
  const { hasBackendSession } = useDemoAuth()
  const {
    items,
    unreadCount,
    page,
    size,
    hasNext,
    totalElements,
    totalPages,
    pendingLiveWhilePaginated,
    readFilter,
    categoryFilter,
    isLoadingFeed,
    isLoadingPreferences,
    isMutating,
    feedError,
    preferencesError,
    actionError,
    wsStatus,
    wsStatusDetail,
    preferences,
    canReadNotifications,
    canManageNotifications,
    setPage,
    setPageSize,
    setReadFilter,
    setCategoryFilter,
    refreshFeedAndUnreadCount,
    fetchNotificationDetail,
    markAsRead,
    markAllAsRead,
    deleteNotification,
    loadPreferences,
    updatePreference,
    reconnectWebSocket,
    clearActionError,
  } = useNotifications()

  const [activeTab, setActiveTab] = useState<NotificationTab>('center')
  const [searchQuery, setSearchQuery] = useState('')
  const [selectedNotification, setSelectedNotification] =
    useState<NotificationRecord | null>(null)
  const [isLoadingDetail, setIsLoadingDetail] = useState(false)

  const filteredItems = useMemo(() => {
    const query = searchQuery.trim().toLowerCase()
    if (!query) {
      return items
    }
    return items.filter((item) => {
      return (
        item.title.toLowerCase().includes(query) ||
        item.message.toLowerCase().includes(query) ||
        item.eventSource.toLowerCase().includes(query) ||
        item.templateCode.toLowerCase().includes(query) ||
        item.externalUuid.toLowerCase().includes(query) ||
        (item.correlationId?.toLowerCase().includes(query) ?? false) ||
        (item.paperOrderUuid?.toLowerCase().includes(query) ?? false) ||
        (item.orderUuid?.toLowerCase().includes(query) ?? false)
      )
    })
  }, [items, searchQuery])

  const pageCounts = useMemo(() => {
    let critical = 0
    let warning = 0
    for (const item of items) {
      if (item.category === 'CRITICAL') critical += 1
      if (item.category === 'WARNING') warning += 1
    }
    return { critical, warning }
  }, [items])

  const streamStatus = wsStatusBadge(wsStatus)

  const handleOpenDetail = (item: NotificationRecord) => {
    setSelectedNotification(item)
    setIsLoadingDetail(true)
    void fetchNotificationDetail(item.externalUuid)
      .then((fresh) => {
        setSelectedNotification(fresh)
      })
      .catch(() => {
        // Keep current snapshot visible if detail fetch fails transiently
      })
      .finally(() => {
        setIsLoadingDetail(false)
      })
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Notifications"
        description="Persistent backend alert inbox with real-time STOMP delivery, per-user isolation, and per-source notification controls."
        badge={hasBackendSession ? 'LIVE BACKEND' : 'OFFLINE PREVIEW'}
        actions={
          <div className="flex flex-wrap items-center gap-2">
            <div
              data-testid="ws-connection-status"
              className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-xs font-medium ${streamStatus.toneClass}`}
            >
              {streamStatus.live ? (
                <Radio className="h-3.5 w-3.5" aria-hidden="true" />
              ) : (
                <WifiOff className="h-3.5 w-3.5" aria-hidden="true" />
              )}
              <span>{streamStatus.label}</span>
            </div>

            {hasBackendSession &&
              (wsStatus === 'unavailable' || wsStatus === 'disconnected') && (
                <button
                  type="button"
                  onClick={reconnectWebSocket}
                  className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-2.5 py-1.5 text-xs font-medium text-slate-200 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
                >
                  <RefreshCw className="h-3.5 w-3.5" />
                  Reconnect Stream
                </button>
              )}

            <button
              type="button"
              disabled={!canReadNotifications || isLoadingFeed}
              onClick={() => void refreshFeedAndUnreadCount()}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#323c4c] disabled:cursor-not-allowed disabled:opacity-50"
            >
              <RefreshCw
                className={`h-3.5 w-3.5 ${isLoadingFeed ? 'animate-spin' : ''}`}
              />
              Refresh
            </button>

            <button
              type="button"
              onClick={() => void markAllAsRead()}
              disabled={!canManageNotifications || unreadCount === 0 || isMutating}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#9fe870]/40 bg-[#9fe870]/10 px-3 py-1.5 text-xs font-medium text-[#9fe870] transition-colors hover:bg-[#9fe870]/20 disabled:cursor-not-allowed disabled:opacity-45"
            >
              <CheckCheck className="h-3.5 w-3.5" />
              Mark All Read
            </button>
          </div>
        }
      />

      {!hasBackendSession && (
        <div className="flex items-start gap-2.5 rounded-xl border border-amber-500/35 bg-amber-500/10 px-4 py-3 text-xs text-amber-200">
          <Info className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" aria-hidden="true" />
          <div>
            <p className="font-semibold">Backend Authentication Required for Notifications</p>
            <p className="mt-0.5 text-amber-100/85">
              You are currently in Offline Demo Preview mode. Sign out and log in with an AlgoForge backend account to load your persistent inbox and live WebSocket alerts.
            </p>
          </div>
        </div>
      )}

      {hasBackendSession && !canReadNotifications && (
        <div
          role="alert"
          className="flex items-start gap-2.5 rounded-xl border border-[#ef4444]/40 bg-[#ef4444]/10 px-4 py-3 text-xs text-[#fca5a5]"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0 text-[#ef4444]" />
          <span>
            Your account lacks <code className="font-mono">NOTIFICATION_READ</code> permission.
          </span>
        </div>
      )}

      {wsStatusDetail && (wsStatus === 'unavailable' || wsStatus === 'auth_error') && (
        <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2 text-xs text-slate-300">
          <Info className="h-4 w-4 shrink-0 text-amber-300" />
          <span>{wsStatusDetail}</span>
        </div>
      )}

      {actionError && (
        <div
          role="alert"
          className="flex items-center justify-between gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3.5 py-2.5 text-xs text-[#fca5a5]"
        >
          <div className="flex items-center gap-2">
            <AlertCircle className="h-4 w-4 shrink-0 text-[#ef4444]" />
            <span>{actionError}</span>
          </div>
          <button
            type="button"
            onClick={clearActionError}
            className="rounded px-2 py-0.5 text-[11px] font-medium hover:bg-[#ef4444]/20"
          >
            Dismiss
          </button>
        </div>
      )}

      {/* Summary KPIs */}
      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Inbox Total"
          value={String(totalElements ?? items.length)}
          delta={`Page ${page + 1}`}
          deltaTone="neutral"
          sublabel="MySQL persistent notification feed"
          icon={<Bell className="h-4 w-4" />}
        />
        <MetricCard
          label="Unread Alerts"
          value={String(unreadCount)}
          delta={unreadCount > 0 ? 'Needs review' : 'All read'}
          deltaTone={unreadCount > 0 ? 'loss' : 'profit'}
          sublabel="Synchronized unread counter"
          icon={<Bell className="h-4 w-4" />}
        />
        <MetricCard
          label="Critical (Page)"
          value={String(pageCounts.critical)}
          delta="Critical"
          deltaTone={pageCounts.critical > 0 ? 'loss' : 'neutral'}
          sublabel="High-severity alerts in current page"
          icon={<AlertTriangle className="h-4 w-4" />}
        />
        <MetricCard
          label="Warning (Page)"
          value={String(pageCounts.warning)}
          delta="Warning"
          deltaTone="neutral"
          sublabel="Warning-severity alerts in current page"
          icon={<AlertTriangle className="h-4 w-4" />}
        />
      </section>

      {/* Tabs */}
      <div
        role="tablist"
        aria-label="Notification sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'center'}
          onClick={() => setActiveTab('center')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'center'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Bell className="h-3.5 w-3.5" />
          <span>Notification Center ({totalElements ?? items.length})</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'preferences'}
          onClick={() => setActiveTab('preferences')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'preferences'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Settings2 className="h-3.5 w-3.5" />
          <span>Notification Preferences</span>
        </button>
      </div>

      {activeTab === 'center' && (
        <section className="space-y-4">
          {pendingLiveWhilePaginated > 0 && page > 0 && (
            <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-[#9fe870]/35 bg-[#9fe870]/10 px-4 py-2.5 text-xs text-[#9fe870]">
              <span>
                {pendingLiveWhilePaginated} new real-time{' '}
                {pendingLiveWhilePaginated === 1 ? 'notification' : 'notifications'} received while viewing page {page + 1}.
              </span>
              <button
                type="button"
                onClick={() => setPage(0)}
                className="rounded-lg bg-[#9fe870] px-2.5 py-1 text-[11px] font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
              >
                Jump to Page 1
              </button>
            </div>
          )}

          {/* Filter Bar */}
          <div className="flex flex-col gap-3 rounded-xl border border-[#252c38] bg-[#13171e] p-4 lg:flex-row lg:items-center lg:justify-between">
            <div className="relative flex-1 lg:max-w-sm">
              <Search
                className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-slate-500"
                aria-hidden="true"
              />
              <input
                type="search"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Filter current page by title, source, correlation..."
                aria-label="Search notifications"
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] py-2 pl-8 pr-3 text-xs text-slate-100 placeholder:text-slate-500 outline-none focus:border-[#9fe870]"
              />
            </div>

            <div className="flex flex-wrap items-center gap-2 text-xs">
              <div
                role="group"
                aria-label="Filter by read status"
                className="inline-flex rounded-lg border border-[#252c38] bg-[#0b0d10] p-0.5"
              >
                {(['all', 'unread', 'read'] as NotificationReadFilter[]).map((statusOption) => (
                  <button
                    key={statusOption}
                    type="button"
                    onClick={() => setReadFilter(statusOption)}
                    className={`rounded-md px-2.5 py-1 font-medium capitalize ${
                      readFilter === statusOption
                        ? 'bg-[#9fe870]/15 text-[#9fe870]'
                        : 'text-slate-400 hover:text-slate-200'
                    }`}
                  >
                    {statusOption === 'unread' ? `Unread (${unreadCount})` : statusOption}
                  </button>
                ))}
              </div>

              <select
                aria-label="Filter notifications by category"
                value={categoryFilter}
                onChange={(e) =>
                  setCategoryFilter(e.target.value as NotificationCategoryFilter)
                }
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
              >
                <option value="ALL">All Categories</option>
                <option value="CRITICAL">CRITICAL</option>
                <option value="WARNING">WARNING</option>
                <option value="INFORMATIONAL">INFORMATIONAL</option>
              </select>

              <select
                aria-label="Notifications per page"
                value={size}
                onChange={(e) => setPageSize(Number(e.target.value))}
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
              >
                <option value={10}>10 / page</option>
                <option value={20}>20 / page</option>
                <option value={50}>50 / page</option>
              </select>
            </div>
          </div>

          {/* Notification List States */}
          {feedError ? (
            <div
              role="alert"
              className="flex flex-col items-center gap-3 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-8 text-center text-xs text-[#fca5a5]"
            >
              <AlertCircle className="h-5 w-5 text-[#ef4444]" />
              <p>{feedError}</p>
              <button
                type="button"
                onClick={() => void refreshFeedAndUnreadCount()}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#ef4444]/40 bg-[#13171e] px-3 py-1.5 font-medium text-slate-100 hover:bg-[#181d26]"
              >
                <RefreshCw className="h-3.5 w-3.5" />
                Retry Feed
              </button>
            </div>
          ) : isLoadingFeed && items.length === 0 ? (
            <div className="flex items-center justify-center gap-2 rounded-xl border border-[#252c38] bg-[#13171e] p-10 text-xs text-slate-400">
              <Loader2 className="h-4 w-4 animate-spin text-[#9fe870]" />
              <span>Loading persistent notifications...</span>
            </div>
          ) : filteredItems.length === 0 ? (
            <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-10 text-center text-xs text-slate-400">
              {hasBackendSession
                ? 'No notifications match your active filters.'
                : 'Sign in with a backend account to view live persistent notifications.'}
            </div>
          ) : (
            <div className="space-y-2.5">
              {filteredItems.map((item) => (
                <article
                  key={item.externalUuid}
                  onClick={() => handleOpenDetail(item)}
                  className={`cursor-pointer rounded-xl border p-4 transition-colors ${
                    !item.isRead
                      ? 'border-[#9fe870]/35 bg-[#161c24]'
                      : 'border-[#252c38] bg-[#13171e] hover:border-[#323c4c]'
                  }`}
                >
                  <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        {!item.isRead && (
                          <span
                            className="h-2 w-2 rounded-full bg-[#9fe870]"
                            aria-label="Unread"
                          />
                        )}
                        <span
                          className={`inline-flex rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                            item.category === 'CRITICAL'
                              ? 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]'
                              : item.category === 'WARNING'
                                ? 'border-amber-500/35 bg-amber-500/12 text-amber-300'
                                : 'border-sky-500/35 bg-sky-500/12 text-sky-300'
                          }`}
                        >
                          {item.category}
                        </span>
                        <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] text-slate-300">
                          {item.eventSource}
                        </span>
                        <span className="font-mono text-[11px] text-slate-400">
                          {formatNotificationTimestampIst(item.createdAtUtc)}
                        </span>
                      </div>

                      <h3 className="text-sm font-semibold text-slate-100">
                        {item.title}
                      </h3>
                      <p className="text-xs text-slate-400">{item.message}</p>

                      {(item.correlationId || item.paperOrderUuid || item.orderUuid) && (
                        <div className="flex flex-wrap gap-3 pt-1 text-[11px] text-slate-400">
                          {item.correlationId && (
                            <span>
                              Correlation:{' '}
                              <strong className="font-mono text-slate-200">
                                {item.correlationId}
                              </strong>
                            </span>
                          )}
                          {(item.paperOrderUuid || item.orderUuid) && (
                            <span>
                              Order Ref:{' '}
                              <strong className="font-mono text-[#9fe870]">
                                {item.paperOrderUuid ?? item.orderUuid}
                              </strong>
                            </span>
                          )}
                        </div>
                      )}
                    </div>

                    <div
                      className="flex shrink-0 items-center gap-1.5"
                      onClick={(e) => e.stopPropagation()}
                    >
                      <button
                        type="button"
                        onClick={() => handleOpenDetail(item)}
                        title="View Details"
                        aria-label={`View notification ${item.externalUuid}`}
                        className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2 text-[11px] text-slate-200 hover:border-[#323c4c]"
                      >
                        <Eye className="h-3 w-3 text-[#9fe870]" />
                        View
                      </button>

                      {!item.isRead && canManageNotifications && (
                        <button
                          type="button"
                          disabled={isMutating}
                          onClick={() => void markAsRead(item.externalUuid)}
                          title="Mark as read"
                          aria-label={`Mark ${item.externalUuid} as read`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#181d26] text-[#9fe870] hover:border-[#9fe870]/45 disabled:opacity-50"
                        >
                          <Check className="h-3.5 w-3.5" />
                        </button>
                      )}

                      {canManageNotifications && (
                        <button
                          type="button"
                          disabled={isMutating}
                          onClick={() => void deleteNotification(item.externalUuid)}
                          title="Delete notification"
                          aria-label={`Delete ${item.externalUuid}`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#181d26] text-slate-400 hover:border-[#ef4444]/40 hover:text-[#f87171] disabled:opacity-50"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                        </button>
                      )}
                    </div>
                  </div>
                </article>
              ))}
            </div>
          )}

          {/* Server Pagination Footer */}
          {canReadNotifications && (
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#252c38] bg-[#13171e] px-4 py-3 text-xs text-slate-300">
              <span>
                Page <strong>{page + 1}</strong>
                {totalPages ? ` of ${totalPages}` : ''}
                {totalElements !== null ? ` • ${totalElements} total` : ''}
              </span>
              <div className="flex items-center gap-2">
                <button
                  type="button"
                  disabled={page === 0 || isLoadingFeed}
                  onClick={() => setPage(page - 1)}
                  className="inline-flex items-center gap-1 rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-medium text-slate-200 hover:border-[#323c4c] disabled:cursor-not-allowed disabled:opacity-45"
                >
                  <ChevronLeft className="h-3.5 w-3.5" />
                  Previous
                </button>
                <button
                  type="button"
                  disabled={!hasNext || isLoadingFeed}
                  onClick={() => setPage(page + 1)}
                  className="inline-flex items-center gap-1 rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 font-medium text-slate-200 hover:border-[#323c4c] disabled:cursor-not-allowed disabled:opacity-45"
                >
                  Next
                  <ChevronRight className="h-3.5 w-3.5" />
                </button>
              </div>
            </div>
          )}
        </section>
      )}

      {activeTab === 'preferences' && (
        <NotificationPreferencesPanel
          preferences={preferences}
          isLoading={isLoadingPreferences}
          isMutating={isMutating}
          error={preferencesError}
          canManage={canManageNotifications}
          onRetry={() => void loadPreferences()}
          onSavePreference={updatePreference}
        />
      )}

      <NotificationDetailDrawer
        notification={selectedNotification}
        isLoadingDetail={isLoadingDetail}
        canManage={canManageNotifications}
        onClose={() => setSelectedNotification(null)}
        onMarkRead={markAsRead}
        onDelete={deleteNotification}
        onNavigateRoute={(route) => navigate(route)}
      />
    </div>
  )
}
