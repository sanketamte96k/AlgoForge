import {
  Activity,
  AlertTriangle,
  Bell,
  ChevronDown,
  LogOut,
  Menu,
  Shield,
  User,
} from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useDemoAuth } from '../context/demoAuth'
import { useNotifications } from '../context/notificationsContext'
import type { TradingMode } from '../types/trading'
import { formatNotificationTimestampIst } from '../utils/formatters'
import { StatusIndicator } from './StatusIndicator'

interface TopbarProps {
  tradingMode: TradingMode
  onChangeMode: (mode: TradingMode) => void
  onOpenMobileMenu: () => void
}

export function Topbar({
  tradingMode,
  onChangeMode,
  onOpenMobileMenu,
}: TopbarProps) {
  const [openMenu, setOpenMenu] = useState<'none' | 'notif' | 'profile'>('none')
  const [openAtPath, setOpenAtPath] = useState('')
  const controlsRef = useRef<HTMLDivElement>(null)
  const location = useLocation()
  const navigate = useNavigate()
  const { logout, hasBackendSession, user } = useDemoAuth()
  const {
    recentItems,
    unreadCount,
    wsStatus,
    canManageNotifications,
    markAsRead,
  } = useNotifications()

  const notifOpen = openMenu === 'notif' && openAtPath === location.pathname
  const profileOpen = openMenu === 'profile' && openAtPath === location.pathname

  useEffect(() => {
    const handlePointerDown = (event: MouseEvent) => {
      if (
        controlsRef.current &&
        !controlsRef.current.contains(event.target as Node)
      ) {
        setOpenMenu('none')
      }
    }
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpenMenu('none')
      }
    }
    document.addEventListener('mousedown', handlePointerDown)
    document.addEventListener('keydown', handleKeyDown)
    return () => {
      document.removeEventListener('mousedown', handlePointerDown)
      document.removeEventListener('keydown', handleKeyDown)
    }
  }, [])

  const isLiveMode = tradingMode === 'live'

  return (
    <header
      className={`z-40 shrink-0 border-b transition-colors ${isLiveMode
          ? 'border-[#ef4444]/40 bg-[#141114]'
          : 'border-[#252c38] bg-[#11151b]'
        }`}
    >
      <div className="flex h-[52px] items-center justify-between gap-3 px-3 sm:px-4">
        {/* Left: Mobile menu toggle + Brand */}
        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={onOpenMobileMenu}
            aria-label="Open navigation menu"
            className="inline-flex h-8 w-8 items-center justify-center rounded-lg border border-[#252c38] bg-[#161b23] text-slate-300 hover:border-[#323c4c] hover:text-white lg:hidden"
          >
            <Menu className="h-4 w-4" />
          </button>

          <Link to="/" className="flex items-center gap-2.5">
            <div className="flex h-7 w-7 items-center justify-center rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]">
              <Activity className="h-3.5 w-3.5" aria-hidden="true" />
            </div>
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold tracking-tight text-slate-100 sm:text-[15px]">
                Algo<span className="text-[#9fe870]">Forge</span>
              </span>
              <span className="hidden rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-slate-400 sm:inline-flex">
                {hasBackendSession ? 'Live Session' : 'Demo Sandbox'}
              </span>
            </div>
          </Link>
        </div>

        {/* Center/Right: Status indicators & controls */}
        <div ref={controlsRef} className="flex items-center gap-2 sm:gap-2.5">
          {/* Truthful Infrastructure Telemetry */}
          <div className="hidden xl:flex items-center gap-2">
            <StatusIndicator
              label="Exchange"
              value="Disconnected"
              tone="danger"
            />
            <StatusIndicator
              label="Market Data"
              value="Not Connected"
              tone="neutral"
            />
            <StatusIndicator
              label="Backend"
              value={hasBackendSession ? 'Authenticated' : 'Not Signed In'}
              tone={hasBackendSession ? 'success' : 'neutral'}
            />
          </div>

          {/* Compact telemetry pill on medium screens */}
          <div className="hidden md:flex xl:hidden items-center gap-1.5">
            <StatusIndicator
              label="Exchange"
              value="Disconnected"
              tone="danger"
            />
            <StatusIndicator
              label="Backend"
              value={hasBackendSession ? 'Auth' : 'Offline'}
              tone={hasBackendSession ? 'success' : 'neutral'}
              compact
            />
          </div>

          {/* Trading Mode Selector (Paper / Live) */}
          <div
            role="group"
            aria-label="Trading mode selector"
            className={`inline-flex items-center rounded-lg border p-0.5 ${isLiveMode
                ? 'border-[#ef4444]/40 bg-[#1c1215]'
                : 'border-[#252c38] bg-[#0b0d10]'
              }`}
          >
            <button
              type="button"
              onClick={() => onChangeMode('paper')}
              className={`rounded-md px-2.5 py-1 text-xs font-medium transition-colors ${tradingMode === 'paper'
                  ? 'bg-[#9fe870]/15 text-[#9fe870]'
                  : 'text-slate-400 hover:text-slate-200'
                }`}
            >
              Paper
            </button>
            <button
              type="button"
              onClick={() => onChangeMode('live')}
              className={`inline-flex items-center gap-1 rounded-md px-2.5 py-1 text-xs font-semibold transition-colors ${isLiveMode
                  ? 'bg-[#ef4444] text-white'
                  : 'text-slate-400 hover:text-slate-200'
                }`}
            >
              {isLiveMode && (
                <AlertTriangle className="h-3 w-3" aria-hidden="true" />
              )}
              <span>Live</span>
            </button>
          </div>

          {/* Notifications Dropdown */}
          <div className="relative">
            <button
              type="button"
              onClick={() => {
                setOpenAtPath(location.pathname)
                setOpenMenu(notifOpen ? 'none' : 'notif')
              }}
              aria-label="Notifications"
              aria-expanded={notifOpen}
              className="relative inline-flex h-8 w-8 items-center justify-center rounded-lg border border-[#252c38] bg-[#161b23] text-slate-300 transition-colors hover:border-[#323c4c] hover:text-white"
            >
              <Bell className="h-4 w-4" />
              {unreadCount > 0 && (
                <span
                  data-testid="topbar-unread-badge"
                  aria-label={`${unreadCount} unread notifications`}
                  className="absolute -right-1 -top-1 inline-flex min-w-[16px] items-center justify-center rounded-full bg-[#9fe870] px-1 py-0.2 font-mono text-[10px] font-bold leading-tight text-[#0b0d10]"
                >
                  {unreadCount > 99 ? '99+' : unreadCount}
                </span>
              )}
            </button>

            {notifOpen && (
              <div className="absolute right-0 mt-2 w-80 max-w-[90vw] rounded-xl border border-[#252c38] bg-[#13171e] p-3 shadow-2xl">
                <div className="flex items-center justify-between border-b border-[#252c38] pb-2">
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-slate-100">
                      Notifications
                    </span>
                    <span
                      className={`rounded px-1.5 py-0.5 text-[10px] font-semibold uppercase ${
                        wsStatus === 'connected'
                          ? 'bg-[#9fe870]/15 text-[#9fe870]'
                          : wsStatus === 'reconnecting' || wsStatus === 'connecting'
                            ? 'bg-amber-500/15 text-amber-300'
                            : 'bg-[#181d26] text-slate-400'
                      }`}
                    >
                      {wsStatus === 'connected'
                        ? 'Live'
                        : wsStatus === 'reconnecting'
                          ? 'Syncing'
                          : wsStatus === 'unavailable'
                            ? 'REST'
                            : 'Offline'}
                    </span>
                  </div>
                  <Link
                    to="/notifications"
                    onClick={() => setOpenMenu('none')}
                    className="text-xs font-medium text-[#9fe870] hover:underline"
                  >
                    View all
                  </Link>
                </div>

                {!hasBackendSession ? (
                  <p className="mt-2 rounded-lg border border-[#252c38] bg-[#181d26] p-2.5 text-xs text-slate-400">
                    Sign in with a backend account to view persistent alerts and real-time updates.
                  </p>
                ) : recentItems.length === 0 ? (
                  <p className="mt-2 rounded-lg border border-[#252c38] bg-[#181d26] p-2.5 text-xs text-slate-400">
                    No notifications received yet.
                  </p>
                ) : (
                  <ul className="mt-2 max-h-72 space-y-2 overflow-y-auto text-xs">
                    {recentItems.slice(0, 5).map((item) => (
                      <li
                        key={item.externalUuid}
                        className={`rounded-lg border p-2.5 ${
                          !item.isRead
                            ? 'border-[#9fe870]/35 bg-[#161c24]'
                            : 'border-[#252c38] bg-[#181d26]'
                        }`}
                      >
                        <div className="flex items-start justify-between gap-2">
                          <Link
                            to="/notifications"
                            onClick={() => setOpenMenu('none')}
                            className="font-medium text-slate-100 hover:text-[#9fe870]"
                          >
                            {item.title}
                          </Link>
                          <span
                            className={`shrink-0 rounded px-1 py-0.5 text-[9px] font-semibold uppercase ${
                              item.category === 'CRITICAL'
                                ? 'bg-[#ef4444]/15 text-[#f87171]'
                                : item.category === 'WARNING'
                                  ? 'bg-amber-500/15 text-amber-300'
                                  : 'bg-sky-500/15 text-sky-300'
                            }`}
                          >
                            {item.category}
                          </span>
                        </div>
                        <p className="mt-0.5 line-clamp-2 text-[11px] text-slate-400">
                          {item.message}
                        </p>
                        <div className="mt-1.5 flex items-center justify-between gap-2 text-[10px] text-slate-500">
                          <span className="font-mono">
                            {formatNotificationTimestampIst(item.createdAtUtc)}
                          </span>
                          {!item.isRead && canManageNotifications && (
                            <button
                              type="button"
                              onClick={() => void markAsRead(item.externalUuid)}
                              className="font-medium text-[#9fe870] hover:underline"
                            >
                              Mark read
                            </button>
                          )}
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </div>
            )}
          </div>

          {/* User Profile Menu */}
          <div className="relative">
            <button
              type="button"
              onClick={() => {
                setOpenAtPath(location.pathname)
                setOpenMenu(profileOpen ? 'none' : 'profile')
              }}
              aria-label="User profile menu"
              aria-expanded={profileOpen}
              className="inline-flex h-8 items-center gap-2 rounded-lg border border-[#252c38] bg-[#161b23] px-2.5 text-xs font-medium text-slate-200 transition-colors hover:border-[#323c4c] hover:text-white"
            >
              <span className="flex h-5 w-5 items-center justify-center rounded-full bg-[#202733] text-[#9fe870]">
                <User className="h-3.5 w-3.5" />
              </span>
              <span className="hidden sm:inline">
                {user?.displayName || user?.username || 'Demo User'}
              </span>
              <ChevronDown className="h-3.5 w-3.5 text-slate-400" />
            </button>

            {profileOpen && (
              <div className="absolute right-0 mt-2 w-56 rounded-xl border border-[#252c38] bg-[#13171e] p-2 shadow-2xl">
                <div className="border-b border-[#252c38] px-2.5 py-2">
                  <p className="text-xs font-semibold text-slate-100">
                    {hasBackendSession
                      ? user?.displayName || user?.username || 'AlgoForge Operator'
                      : 'Demo Workspace'}
                  </p>
                  <p className="truncate text-[11px] text-slate-400">
                    {hasBackendSession
                      ? user?.email || 'Authenticated JWT Session'
                      : 'Offline UI Sandbox • No Backend JWT'}
                  </p>
                </div>
                <div className="mt-1 space-y-0.5 text-xs">
                  <Link
                    to="/risk-center"
                    onClick={() => setOpenMenu('none')}
                    className="flex items-center gap-2 rounded-lg px-2.5 py-2 text-slate-300 hover:bg-[#181d26] hover:text-white"
                  >
                    <Shield className="h-3.5 w-3.5 text-slate-400" />
                    Risk Center
                  </Link>
                  <Link
                    to="/settings"
                    onClick={() => setOpenMenu('none')}
                    className="flex items-center gap-2 rounded-lg px-2.5 py-2 text-slate-300 hover:bg-[#181d26] hover:text-white"
                  >
                    <User className="h-3.5 w-3.5 text-slate-400" />
                    Workspace Settings
                  </Link>
                  <div className="my-1 border-t border-[#252c38]" />
                  <button
                    type="button"
                    onClick={() => {
                      setOpenMenu('none')
                      void logout().finally(() => {
                        navigate('/login', { replace: true })
                      })
                    }}
                    className="flex w-full items-center gap-2 rounded-lg px-2.5 py-2 text-left text-[#f87171] hover:bg-[#ef4444]/10"
                  >
                    <LogOut className="h-3.5 w-3.5" aria-hidden="true" />
                    Sign Out
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Distinct Live Mode Visual Warning Strip */}
      {isLiveMode && (
        <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#ef4444]/35 bg-[#ef4444]/12 px-4 py-1.5 text-xs text-[#fca5a5]">
          <div className="flex items-center gap-2">
            <AlertTriangle className="h-3.5 w-3.5 shrink-0 text-[#ef4444]" />
            <span className="font-semibold uppercase tracking-wide text-[#f87171]">
              Live Mode Selected (UI Preview)
            </span>
            <span className="text-slate-300">
              No exchange connected. Order execution and real capital deployment are disabled.
            </span>
          </div>
          <button
            type="button"
            onClick={() => onChangeMode('paper')}
            className="rounded border border-[#ef4444]/40 bg-[#1c1215] px-2 py-0.5 text-[11px] font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
          >
            Return to Paper Mode
          </button>
        </div>
      )}
    </header>
  )
}
