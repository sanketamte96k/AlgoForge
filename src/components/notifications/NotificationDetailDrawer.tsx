import { AnimatePresence, motion } from 'framer-motion'
import { Check, ExternalLink, Loader2, Trash2, X } from 'lucide-react'
import type { NotificationRecord } from '../../types/notifications'
import {
  deriveRelatedRoute,
  extractBackendInrValues,
  formatNotificationTimestampIst,
  parseNotificationMetadata,
} from '../../utils/formatters'

interface NotificationDetailDrawerProps {
  notification: NotificationRecord | null
  isLoadingDetail?: boolean
  canManage: boolean
  onClose: () => void
  onMarkRead: (externalUuid: string) => void | Promise<unknown>
  onDelete: (externalUuid: string) => void | Promise<unknown>
  onNavigateRoute: (route: string) => void
}

export function NotificationDetailDrawer({
  notification,
  isLoadingDetail = false,
  canManage,
  onClose,
  onMarkRead,
  onDelete,
  onNavigateRoute,
}: NotificationDetailDrawerProps) {
  const metadata = notification ? parseNotificationMetadata(notification.metadataJson) : null
  const inrEntries = extractBackendInrValues(metadata)
  const relatedRoute = notification ? deriveRelatedRoute(notification) : null

  return (
    <AnimatePresence>
      {notification && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/70">
          <motion.aside
            initial={{ x: '100%' }}
            animate={{ x: 0 }}
            exit={{ x: '100%' }}
            transition={{ type: 'spring', stiffness: 320, damping: 32 }}
            aria-label="Notification details"
            className="flex h-full w-full max-w-lg flex-col border-l border-[#252c38] bg-[#13171e] shadow-2xl"
          >
            <div className="flex items-start justify-between gap-3 border-b border-[#252c38] px-5 py-4">
              <div className="space-y-1.5">
                <div className="flex flex-wrap items-center gap-2">
                  <span
                    className={`inline-flex rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      notification.category === 'CRITICAL'
                        ? 'border-[#ef4444]/35 bg-[#ef4444]/15 text-[#f87171]'
                        : notification.category === 'WARNING'
                          ? 'border-amber-500/35 bg-amber-500/12 text-amber-300'
                          : 'border-sky-500/35 bg-sky-500/12 text-sky-300'
                    }`}
                  >
                    {notification.category}
                  </span>
                  <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 text-[10px] font-medium text-slate-300">
                    {notification.eventSource}
                  </span>
                  <span
                    className={`rounded border px-2 py-0.5 text-[10px] font-semibold uppercase ${
                      notification.isRead
                        ? 'border-[#252c38] bg-[#0b0d10] text-slate-400'
                        : 'border-[#9fe870]/35 bg-[#9fe870]/12 text-[#9fe870]'
                    }`}
                  >
                    {notification.isRead ? 'Read' : 'Unread'}
                  </span>
                </div>
                <h2 className="text-base font-semibold text-slate-100">
                  {notification.title}
                </h2>
              </div>

              <button
                type="button"
                onClick={onClose}
                aria-label="Close notification detail"
                className="rounded-md p-1.5 text-slate-400 hover:bg-[#181d26] hover:text-slate-100"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="flex-1 space-y-4 overflow-y-auto p-5 text-xs">
              {isLoadingDetail && (
                <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-400">
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-[#9fe870]" />
                  <span>Syncing latest notification details...</span>
                </div>
              )}

              <div className="rounded-lg border border-[#252c38] bg-[#0b0d10] p-4 leading-relaxed text-slate-200">
                {notification.message}
              </div>

              {inrEntries.length > 0 && (
                <div className="rounded-lg border border-[#9fe870]/25 bg-[#0b0d10] p-3">
                  <p className="mb-1.5 text-[11px] font-semibold uppercase tracking-wide text-[#9fe870]">
                    Backend Monetary Figures (INR)
                  </p>
                  <div className="space-y-1">
                    {inrEntries.map((entry) => (
                      <div key={entry.label} className="flex justify-between gap-2">
                        <span className="font-mono text-slate-400">{entry.label}</span>
                        <span className="font-mono font-semibold text-slate-100">
                          {entry.formatted}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              )}

              <div className="space-y-2 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5">
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Notification ID</span>
                  <span className="break-all text-right font-mono text-slate-200">
                    {notification.externalUuid}
                  </span>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Created (IST)</span>
                  <span className="font-mono text-slate-200">
                    {formatNotificationTimestampIst(notification.createdAtUtc)}
                  </span>
                </div>
                <div className="flex justify-between gap-2">
                  <span className="text-slate-500">Template Code</span>
                  <span className="font-mono text-slate-200">
                    {notification.templateCode || '—'}
                  </span>
                </div>
                {notification.readAtUtc && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Read At (IST)</span>
                    <span className="font-mono text-slate-200">
                      {formatNotificationTimestampIst(notification.readAtUtc)}
                    </span>
                  </div>
                )}
                {notification.correlationId && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Correlation ID</span>
                    <span className="break-all text-right font-mono text-[#9fe870]">
                      {notification.correlationId}
                    </span>
                  </div>
                )}
                {notification.strategyVersionUuid && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Strategy Version</span>
                    <span className="break-all text-right font-mono text-slate-200">
                      {notification.strategyVersionUuid}
                    </span>
                  </div>
                )}
                {notification.paperTradingSessionUuid && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Paper Session</span>
                    <span className="break-all text-right font-mono text-slate-200">
                      {notification.paperTradingSessionUuid}
                    </span>
                  </div>
                )}
                {notification.paperOrderUuid && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Paper Order</span>
                    <span className="break-all text-right font-mono text-[#9fe870]">
                      {notification.paperOrderUuid}
                    </span>
                  </div>
                )}
                {notification.orderUuid && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Order UUID</span>
                    <span className="break-all text-right font-mono text-[#9fe870]">
                      {notification.orderUuid}
                    </span>
                  </div>
                )}
                {notification.riskEventUuid && (
                  <div className="flex justify-between gap-2">
                    <span className="text-slate-500">Risk Event</span>
                    <span className="break-all text-right font-mono text-[#f87171]">
                      {notification.riskEventUuid}
                    </span>
                  </div>
                )}
              </div>

              {metadata && Object.keys(metadata).length > 0 && (
                <div className="space-y-1.5 rounded-lg border border-[#252c38] bg-[#0b0d10] p-3.5">
                  <p className="text-[11px] font-semibold uppercase tracking-wide text-slate-400">
                    Event Metadata
                  </p>
                  <pre className="overflow-x-auto font-mono text-[11px] text-slate-300">
                    {JSON.stringify(metadata, null, 2)}
                  </pre>
                </div>
              )}
            </div>

            <div className="flex flex-wrap items-center justify-between gap-2 border-t border-[#252c38] px-5 py-4 text-xs">
              <div className="flex items-center gap-2">
                {!notification.isRead && canManage && (
                  <button
                    type="button"
                    onClick={() => void onMarkRead(notification.externalUuid)}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-1.5 font-medium text-slate-200 hover:border-[#9fe870]/45 hover:text-[#9fe870]"
                  >
                    <Check className="h-3.5 w-3.5" />
                    Mark Read
                  </button>
                )}

                {canManage && (
                  <button
                    type="button"
                    onClick={() => {
                      void onDelete(notification.externalUuid)
                      onClose()
                    }}
                    className="inline-flex items-center gap-1 rounded-lg border border-[#ef4444]/35 bg-[#ef4444]/10 px-3 py-1.5 font-medium text-[#fca5a5] hover:bg-[#ef4444]/20"
                  >
                    <Trash2 className="h-3.5 w-3.5" />
                    Delete
                  </button>
                )}
              </div>

              {relatedRoute && relatedRoute !== '/notifications' && (
                <button
                  type="button"
                  onClick={() => {
                    onNavigateRoute(relatedRoute)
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
