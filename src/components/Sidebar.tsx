import { AnimatePresence, motion } from 'framer-motion'
import { ChevronLeft, ChevronRight, X } from 'lucide-react'
import { NavLink } from 'react-router-dom'
import { useNotifications } from '../context/notificationsContext'
import { NAVIGATION_ITEMS } from '../services/navigationConfig'
import type { NavSection } from '../types/navigation'

interface SidebarProps {
  collapsed: boolean
  mobileOpen: boolean
  onToggleCollapse: () => void
  onCloseMobile: () => void
}

const SECTIONS: NavSection[] = [
  'Terminal',
  'Research & Testing',
  'Execution',
  'Portfolio & Risk',
  'System',
]

export function Sidebar({
  collapsed,
  mobileOpen,
  onToggleCollapse,
  onCloseMobile,
}: SidebarProps) {
  const { unreadCount } = useNotifications()

  const renderNavList = (isCollapsed: boolean, closeOnSelect: boolean) => (
    <nav
      className="min-h-0 flex-1 space-y-3 overflow-y-auto overflow-x-hidden px-2.5 py-3"
      aria-label="Primary Navigation"
    >
      {SECTIONS.map((section) => {
        const items = NAVIGATION_ITEMS.filter((item) => item.section === section)
        return (
          <div key={section}>
            {!isCollapsed ? (
              <div className="mb-1 px-2.5 text-[10px] font-semibold uppercase tracking-wider text-slate-500">
                {section}
              </div>
            ) : (
              <div className="mx-2 my-1.5 border-t border-[#252c38]" />
            )}

            <ul className="space-y-0.5">
              {items.map((item) => {
                const Icon = item.icon
                return (
                  <li key={item.id}>
                    <NavLink
                      to={item.path}
                      end={item.path === '/'}
                      onClick={closeOnSelect ? onCloseMobile : undefined}
                      title={isCollapsed ? item.label : undefined}
                      className={({ isActive }) =>
                        [
                          'group relative flex h-8.5 items-center gap-2.5 rounded-lg px-2.5 text-[13px] font-medium transition-colors',
                          isCollapsed ? 'justify-center px-0' : '',
                          isActive
                            ? 'border border-[#9fe870]/25 bg-[#9fe870]/10 text-[#9fe870]'
                            : 'border border-transparent text-slate-400 hover:bg-[#181d26] hover:text-slate-100',
                        ].join(' ')
                      }
                    >
                      {({ isActive }) => (
                        <>
                          {isActive && (
                            <span
                              className="absolute left-0 top-1.5 bottom-1.5 w-0.5 rounded-r bg-[#9fe870]"
                              aria-hidden="true"
                            />
                          )}
                          <Icon
                            className={`h-4 w-4 shrink-0 ${
                              isActive
                                ? 'text-[#9fe870]'
                                : 'text-slate-400 group-hover:text-slate-200'
                            }`}
                            aria-hidden="true"
                          />
                          {!isCollapsed && (
                            <span className="truncate leading-none">{item.label}</span>
                          )}
                          {item.id === 'notifications' && unreadCount > 0 && (
                            isCollapsed ? (
                              <span
                                data-testid="sidebar-unread-dot"
                                aria-label={`${unreadCount} unread notifications`}
                                className="absolute right-2 top-1.5 h-2 w-2 rounded-full bg-[#9fe870]"
                              />
                            ) : (
                              <span
                                data-testid="sidebar-unread-badge"
                                aria-label={`${unreadCount} unread notifications`}
                                className="ml-auto rounded-full bg-[#9fe870] px-1.5 py-0.5 font-mono text-[10px] font-bold leading-none text-[#0b0d10]"
                              >
                                {unreadCount > 99 ? '99+' : unreadCount}
                              </span>
                            )
                          )}
                        </>
                      )}
                    </NavLink>
                  </li>
                )
              })}
            </ul>
          </div>
        )
      })}
    </nav>
  )

  return (
    <>
      {/* Desktop Fixed-Height Left Sidebar */}
      <aside
        aria-label="Sidebar Navigation"
        className={`hidden lg:flex lg:h-full lg:shrink-0 lg:flex-col border-r border-[#252c38] bg-[#11151b] transition-[width] duration-200 ease-out select-none ${
          collapsed ? 'w-[64px]' : 'w-[236px]'
        }`}
      >
        {renderNavList(collapsed, false)}

        <div className="shrink-0 border-t border-[#252c38] p-2">
          <button
            type="button"
            onClick={onToggleCollapse}
            aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
            className="flex h-8 w-full items-center justify-center gap-2 rounded-lg border border-[#252c38] bg-[#161b23] px-2 text-xs font-medium text-slate-400 transition-colors hover:border-[#323c4c] hover:text-slate-200"
          >
            {collapsed ? (
              <ChevronRight className="h-4 w-4" aria-hidden="true" />
            ) : (
              <>
                <ChevronLeft className="h-4 w-4" aria-hidden="true" />
                <span>Collapse Sidebar</span>
              </>
            )}
          </button>
        </div>
      </aside>

      {/* Mobile & Tablet Slide-over Drawer */}
      <AnimatePresence>
        {mobileOpen && (
          <div className="fixed inset-0 z-50 flex lg:hidden">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              transition={{ duration: 0.15 }}
              onClick={onCloseMobile}
              className="fixed inset-0 bg-black/70"
              aria-hidden="true"
            />
            <motion.aside
              initial={{ x: -248 }}
              animate={{ x: 0 }}
              exit={{ x: -248 }}
              transition={{ duration: 0.2, ease: 'easeOut' }}
              className="relative z-10 flex h-full w-[248px] max-w-[85vw] flex-col border-r border-[#252c38] bg-[#11151b]"
            >
              <div className="flex h-[52px] shrink-0 items-center justify-between border-b border-[#252c38] px-4">
                <span className="text-sm font-semibold tracking-tight text-slate-100">
                  Navigation
                </span>
                <button
                  type="button"
                  onClick={onCloseMobile}
                  aria-label="Close navigation menu"
                  className="rounded-md p-1.5 text-slate-400 hover:bg-[#181d26] hover:text-slate-100"
                >
                  <X className="h-4 w-4" />
                </button>
              </div>
              {renderNavList(false, true)}
            </motion.aside>
          </div>
        )}
      </AnimatePresence>
    </>
  )
}
