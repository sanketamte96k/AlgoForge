import { AnimatePresence, motion } from 'framer-motion'
import { AlertTriangle, Bell, Check, ExternalLink, Info, Trash2, X } from 'lucide-react'
import type { NotificationItem } from '../../types/notifications'

interface NotificationDetailDrawerProps {
  notification: NotificationItem | null
  onClose: () => void
  onMarkRead: (id: string) => void
  onDelete: (id: string) => void
  onNavigateRoute: (route: string) => void
}

export function NotificationDetailDrawer({
  notification,
  onClose,
  onMarkRead,
  onDelete,
  onNavigateRoute,
}: NotificationDetailDrawerProps) {
  return (
    <AnimatePresence>
      {notification && (
        <div className="fixed inset-0 z-50 flex justify-end">
          <motion.div
            initial={{ opacity: 0 }}
            animate={{ opacity: 1 }}
            exit={{ opacity: 0 }}
            transition={{ duration: 0.15 }}
            onClick={onClose}
            className="fixed inset-0 bg-black/70"
            aria-hidden="true"
          />

          <motion.aside
            role="dialog"
            aria-modal="true"
            aria-label={`Notification details for ${notification.id}`}
            initial={{ x: 420 }}
            animate={{ x: 0 }}
            exit={{ x: 420 }}
            transition={{ duration: 0.2, ease: 'easeOut' }}
            className="relative z-10 flex h-full w-full max-w-md flex-col border-l border-[#252c38] bg-[#11151b] shadow-2xl"
          >
            <div className="flex items-center justify-between border-b border-[#252c38] px-5 py-4">
              <div className="flex items-center gap-2">
                {notification.category === 'Critical' ? (
                  <AlertTriangle className="h-4 w-4 text-[#ef4444]" />
                ) : notification.category === 'Warning' ? (
                  <AlertTriangle className="h-4 w-4 text-amber-400" />
                ) : (
                  <Bell className="h-4 w-4 text-[#9fe870]" />
                )}
                <span className="font-mono text-xs font-semibold text-slate-200">
                  {notification.id}
                </span>
                <span className="rounded border border-[#252c38] bg-[#181d26] px-1.5 py-0.5 text-[10px] font-semibold uppercase text-slate-400">
                  SIMULATED DEMO DATA
                </span>
              </div>
              <button
                type="button"
                onClick={onClose}
                aria-label="Close notification details"
                className="rounded-lg border border-[#252c38] bg-[#181d26] p-1.5 text-slate-400 hover:text-white"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 space-y-4 overflow-y-auto p-5 text-xs">
              <div>
                <span
                  className={`inline-flex rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                    notification.category === 'Critical'
                      ? 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]'
                      : notification.category === 'Warning'
                        ? 'border-amber-500/35 bg-amber-500/12 text-amber-300'
                        : 'border-sky-500/35 bg-sky-500/12 text-sky-300'
                  }`}
                >
                  {notification.category}
                </span>
                <h3 className="mt-2 text-base font-semibold text-slate-100">
                  {notification.title}
                </h3>
                <p className="mt-2 leading-relaxed text-slate-300">
                  {notification.message}
                </p>
              </div>

              <dl className="space-y-2 rounded-xl border border-[#252c38] bg-[#13171e] p-4">
                <div className="flex justify-between">
                  <dt className="text-slate-400">Source Module</dt>
                  <dd className="font-medium text-slate-200">
                    {notification.source}
                  </dd>
                </div>
                <div className="flex justify-between">
                  <dt className="text-slate-400">Timestamp</dt>
                  <dd className="font-mono text-slate-300">
                    {notification.timestamp}
                  </dd>
                </div>
                <div className="flex justify-between">
                  <dt className="text-slate-400">Status</dt>
                  <dd className="font-medium text-slate-200">
                    {notification.read ? 'Read' : 'Unread'}
                  </dd>
                </div>
                {notification.relatedStrategy && (
                  <div className="flex justify-between gap-2">
                    <dt className="text-slate-400">Related Strategy</dt>
                    <dd className="text-right font-medium text-slate-100">
                      {notification.relatedStrategy}
                    </dd>
                  </div>
                )}
                {notification.relatedOrderId && (
                  <div className="flex justify-between">
                    <dt className="text-slate-400">Related Reference</dt>
                    <dd className="font-mono font-semibold text-[#9fe870]">
                      {notification.relatedOrderId}
                    </dd>
                  </div>
                )}
              </dl>

              <div className="flex items-start gap-2 rounded-lg border border-[#252c38] bg-[#181d26] p-3 text-[11px] text-slate-400">
                <Info className="mt-0.5 h-3.5 w-3.5 shrink-0 text-[#9fe870]" />
                <span>
                  Simulated notification generated from frontend demo state. No external delivery channel (email/push) is connected.
                </span>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] bg-[#13171e] px-5 py-3 text-xs">
              <div className="flex items-center gap-2">
                {!notification.read && (
                  <button
                    type="button"
                    onClick={() => onMarkRead(notification.id)}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/12 px-3 py-1.5 font-medium text-[#9fe870] hover:bg-[#9fe870]/20"
                  >
                    <Check className="h-3.5 w-3.5" />
                    Mark as Read
                  </button>
                )}
                <button
                  type="button"
                  onClick={() => {
                    onDelete(notification.id)
                    onClose()
                  }}
                  className="inline-flex items-center gap-1 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-3 py-1.5 font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                  Delete
                </button>
              </div>

              {notification.relatedRoute && (
                <button
                  type="button"
                  onClick={() => {
                    onNavigateRoute(notification.relatedRoute as string)
                    onClose()
                  }}
                  className="inline-flex items-center gap-1 rounded-lg bg-[#9fe870] px-3 py-1.5 font-semibold text-[#0b0d10] hover:bg-[#b5f28d]"
                >
                  <span>Open Module</span>
                  <ExternalLink className="h-3.5 w-3.5" />
                </button>
              )}
            </div>
          </motion.aside>
        </div>
      )}
    </AnimatePresence>
  )
}
