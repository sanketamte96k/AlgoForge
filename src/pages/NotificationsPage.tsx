import {
  AlertTriangle,
  Bell,
  Check,
  CheckCheck,
  Eye,
  Info,
  Search,
  Settings2,
  Trash2,
} from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { MetricCard } from '../components/MetricCard'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { NotificationDetailDrawer } from '../components/notifications/NotificationDetailDrawer'
import { NotificationPreferencesPanel } from '../components/notifications/NotificationPreferencesPanel'
import {
  INITIAL_NOTIFICATION_PREFS,
  INITIAL_NOTIFICATIONS,
} from '../services/mockNotificationsData'
import { NOTIF_PREFS_STORAGE_KEY } from '../services/mockSettingsData'
import type {
  NotificationItem,
  NotificationPreferences,
  NotificationSeverity,
} from '../types/notifications'

type NotifTab = 'center' | 'preferences'

function loadNotifPrefs(): NotificationPreferences {
  try {
    const raw = window.localStorage.getItem(NOTIF_PREFS_STORAGE_KEY)
    if (!raw) return INITIAL_NOTIFICATION_PREFS
    const parsed = JSON.parse(raw) as Partial<NotificationPreferences> | null
    if (!parsed || typeof parsed !== 'object') return INITIAL_NOTIFICATION_PREFS
    return { ...INITIAL_NOTIFICATION_PREFS, ...parsed }
  } catch {
    return INITIAL_NOTIFICATION_PREFS
  }
}

export function NotificationsPage() {
  const navigate = useNavigate()
  const [notifications, setNotifications] = useState<NotificationItem[]>(
    INITIAL_NOTIFICATIONS,
  )
  const [prefs, setPrefs] = useState<NotificationPreferences>(loadNotifPrefs)
  const [readFilter, setReadFilter] = useState<'all' | 'unread'>('all')
  const [categoryFilter, setCategoryFilter] = useState<'ALL' | NotificationSeverity>('ALL')
  const [searchQuery, setSearchQuery] = useState('')
  const [selectedId, setSelectedId] = useState<string | null>(null)
  const [activeTab, setActiveTab] = useState<NotifTab>('center')

  useEffect(() => {
    try {
      window.localStorage.setItem(NOTIF_PREFS_STORAGE_KEY, JSON.stringify(prefs))
    } catch {
      // ignore storage errors in restricted contexts
    }
  }, [prefs])

  const visibleByPrefs = useMemo(() => {
    if (!prefs.inAppEnabled) return []
    return notifications.filter((n) => {
      if (n.category === 'Critical' && !prefs.criticalAlerts) return false
      if (n.category === 'Warning' && !prefs.warningAlerts) return false
      if (n.category === 'Informational' && !prefs.informationalAlerts) {
        return false
      }
      return true
    })
  }, [notifications, prefs])

  const counts = useMemo(() => {
    const total = visibleByPrefs.length
    const unread = visibleByPrefs.filter((n) => !n.read).length
    const critical = visibleByPrefs.filter((n) => n.category === 'Critical').length
    const warning = visibleByPrefs.filter((n) => n.category === 'Warning').length
    return { total, unread, critical, warning }
  }, [visibleByPrefs])

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase()
    return visibleByPrefs.filter((n) => {
      if (readFilter === 'unread' && n.read) return false
      if (categoryFilter !== 'ALL' && n.category !== categoryFilter) return false
      if (!q) return true
      return (
        n.title.toLowerCase().includes(q) ||
        n.message.toLowerCase().includes(q) ||
        n.source.toLowerCase().includes(q) ||
        (n.relatedOrderId?.toLowerCase().includes(q) ?? false) ||
        (n.relatedStrategy?.toLowerCase().includes(q) ?? false)
      )
    })
  }, [visibleByPrefs, readFilter, categoryFilter, searchQuery])

  const selectedNotification = useMemo(
    () => notifications.find((n) => n.id === selectedId) ?? null,
    [notifications, selectedId],
  )

  const handleMarkRead = (id: string) => {
    setNotifications((prev) =>
      prev.map((n) => (n.id === id ? { ...n, read: true } : n)),
    )
  }

  const handleMarkAllRead = () => {
    setNotifications((prev) => prev.map((n) => ({ ...n, read: true })))
  }

  const handleDelete = (id: string) => {
    setNotifications((prev) => prev.filter((n) => n.id !== id))
    if (selectedId === id) setSelectedId(null)
  }

  const handleOpenDetail = (item: NotificationItem) => {
    setSelectedId(item.id)
    if (!item.read) {
      handleMarkRead(item.id)
    }
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Notifications"
        description="Simulated alert center for validation results, order executions, UNKNOWN states, risk breaches, and system health."
        badge="SIMULATED DEMO DATA"
        actions={
          <div className="flex items-center gap-2">
            <StatusIndicator
              label="Alert Feed"
              value={`${counts.unread} Unread (Sim)`}
              tone={counts.unread > 0 ? 'warning' : 'neutral'}
            />
            {counts.unread > 0 && (
              <button
                type="button"
                onClick={handleMarkAllRead}
                className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-200 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
              >
                <CheckCheck className="h-3.5 w-3.5" />
                Mark All Read
              </button>
            )}
          </div>
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          <strong className="text-slate-200">SIMULATED DEMO DATA:</strong>{' '}
          All alerts below are simulated frontend notifications. No live exchange webhook or external notification delivery service is connected.
        </span>
      </div>

      {/* Summary KPIs */}
      <section className="grid gap-3.5 sm:grid-cols-2 xl:grid-cols-4">
        <MetricCard
          label="Total Notifications"
          value={String(counts.total)}
          delta="Simulated"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Local feed"
          icon={<Bell className="h-4 w-4" />}
        />
        <MetricCard
          label="Unread Alerts"
          value={String(counts.unread)}
          delta={counts.unread > 0 ? 'Needs review' : 'All read'}
          deltaTone={counts.unread > 0 ? 'loss' : 'profit'}
          sublabel="SIMULATED DEMO DATA • In-app queue"
          icon={<Bell className="h-4 w-4" />}
        />
        <MetricCard
          label="Critical Alerts"
          value={String(counts.critical)}
          delta="Critical"
          deltaTone={counts.critical > 0 ? 'loss' : 'neutral'}
          sublabel="SIMULATED DEMO DATA • High severity"
          icon={<AlertTriangle className="h-4 w-4" />}
        />
        <MetricCard
          label="Warning Alerts"
          value={String(counts.warning)}
          delta="Warning"
          deltaTone="neutral"
          sublabel="SIMULATED DEMO DATA • Caution items"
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
          <span>Notification Center ({counts.total})</span>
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
                placeholder="Search notifications, order IDs, or strategies..."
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
                <button
                  type="button"
                  onClick={() => setReadFilter('all')}
                  className={`rounded-md px-2.5 py-1 font-medium ${
                    readFilter === 'all'
                      ? 'bg-[#9fe870]/15 text-[#9fe870]'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  All ({counts.total})
                </button>
                <button
                  type="button"
                  onClick={() => setReadFilter('unread')}
                  className={`rounded-md px-2.5 py-1 font-medium ${
                    readFilter === 'unread'
                      ? 'bg-[#9fe870]/15 text-[#9fe870]'
                      : 'text-slate-400 hover:text-slate-200'
                  }`}
                >
                  Unread ({counts.unread})
                </button>
              </div>

              <select
                aria-label="Filter notifications by category"
                value={categoryFilter}
                onChange={(e) =>
                  setCategoryFilter(
                    e.target.value as 'ALL' | NotificationSeverity,
                  )
                }
                className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-1.5 text-slate-200 outline-none focus:border-[#9fe870]"
              >
                <option value="ALL">All Categories</option>
                <option value="Critical">Critical</option>
                <option value="Warning">Warning</option>
                <option value="Informational">Informational</option>
              </select>
            </div>
          </div>

          {/* Notification List */}
          <div className="space-y-2.5">
            {filtered.length === 0 ? (
              <div className="rounded-xl border border-[#252c38] bg-[#13171e] p-10 text-center text-xs text-slate-400">
                {!prefs.inAppEnabled
                  ? 'In-app Notification Center alerts are disabled in Notification Preferences.'
                  : 'No simulated notifications match your current filters or preference subscriptions.'}
              </div>
            ) : (
              filtered.map((item) => (
                <article
                  key={item.id}
                  onClick={() => handleOpenDetail(item)}
                  className={`cursor-pointer rounded-xl border p-4 transition-colors ${
                    !item.read
                      ? 'border-[#9fe870]/35 bg-[#161c24]'
                      : 'border-[#252c38] bg-[#13171e] hover:border-[#323c4c]'
                  }`}
                >
                  <div className="flex flex-col gap-3 sm:flex-row sm:items-start sm:justify-between">
                    <div className="space-y-1.5">
                      <div className="flex flex-wrap items-center gap-2">
                        {!item.read && (
                          <span
                            className="h-2 w-2 rounded-full bg-[#9fe870]"
                            aria-label="Unread"
                          />
                        )}
                        <span
                          className={`inline-flex rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                            item.category === 'Critical'
                              ? 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]'
                              : item.category === 'Warning'
                                ? 'border-amber-500/35 bg-amber-500/12 text-amber-300'
                                : 'border-sky-500/35 bg-sky-500/12 text-sky-300'
                          }`}
                        >
                          {item.category}
                        </span>
                        <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] text-slate-400">
                          {item.source}
                        </span>
                        <span className="font-mono text-[11px] text-slate-500">
                          {item.timestamp}
                        </span>
                      </div>

                      <h3 className="text-sm font-semibold text-slate-100">
                        {item.title}
                      </h3>
                      <p className="text-xs text-slate-400">{item.message}</p>

                      {(item.relatedStrategy || item.relatedOrderId) && (
                        <div className="flex flex-wrap gap-3 pt-1 text-[11px] text-slate-400">
                          {item.relatedStrategy && (
                            <span>
                              Strategy:{' '}
                              <strong className="text-slate-200">
                                {item.relatedStrategy}
                              </strong>
                            </span>
                          )}
                          {item.relatedOrderId && (
                            <span>
                              Ref:{' '}
                              <strong className="font-mono text-[#9fe870]">
                                {item.relatedOrderId}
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
                        aria-label={`View notification ${item.id}`}
                        className="inline-flex h-7 items-center gap-1 rounded border border-[#252c38] bg-[#181d26] px-2 text-[11px] text-slate-200 hover:border-[#323c4c]"
                      >
                        <Eye className="h-3 w-3 text-[#9fe870]" />
                        View
                      </button>

                      {!item.read && (
                        <button
                          type="button"
                          onClick={() => handleMarkRead(item.id)}
                          title="Mark as read"
                          aria-label={`Mark ${item.id} as read`}
                          className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#181d26] text-[#9fe870] hover:border-[#9fe870]/45"
                        >
                          <Check className="h-3.5 w-3.5" />
                        </button>
                      )}

                      <button
                        type="button"
                        onClick={() => handleDelete(item.id)}
                        title="Delete notification"
                        aria-label={`Delete ${item.id}`}
                        className="inline-flex h-7 w-7 items-center justify-center rounded border border-[#252c38] bg-[#181d26] text-slate-400 hover:border-[#ef4444]/40 hover:text-[#f87171]"
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                      </button>
                    </div>
                  </div>
                </article>
              ))
            )}
          </div>
        </section>
      )}

      {activeTab === 'preferences' && (
        <NotificationPreferencesPanel prefs={prefs} onChange={setPrefs} />
      )}

      <NotificationDetailDrawer
        notification={selectedNotification}
        onClose={() => setSelectedId(null)}
        onMarkRead={handleMarkRead}
        onDelete={handleDelete}
        onNavigateRoute={(route) => navigate(route)}
      />
    </div>
  )
}
