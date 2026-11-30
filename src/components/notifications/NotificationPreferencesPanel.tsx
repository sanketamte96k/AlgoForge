import { Info, RotateCcw } from 'lucide-react'
import { INITIAL_NOTIFICATION_PREFS } from '../../services/mockNotificationsData'
import type { NotificationPreferences } from '../../types/notifications'
import { ChartCard } from '../ChartCard'

interface NotificationPreferencesPanelProps {
  prefs: NotificationPreferences
  onChange: (next: NotificationPreferences) => void
}

export function NotificationPreferencesPanel({
  prefs,
  onChange,
}: NotificationPreferencesPanelProps) {
  const toggle = (key: keyof NotificationPreferences) => {
    onChange({
      ...prefs,
      [key]: !prefs[key],
    })
  }

  return (
    <ChartCard
      title="Notification Preferences"
      subtitle="Configure local UI alert preferences (saved to browser localStorage only)"
      badge="UI PREFERENCE ONLY"
      action={
        <button
          type="button"
          onClick={() => onChange(INITIAL_NOTIFICATION_PREFS)}
          className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#181d26] px-2.5 py-1 text-xs text-slate-300 hover:text-white"
        >
          <RotateCcw className="h-3 w-3" />
          Reset Defaults
        </button>
      }
    >
      <div className="space-y-4 text-xs">
        <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#181d26] px-3 py-2 text-[11px] text-slate-400">
          <Info className="h-3.5 w-3.5 shrink-0 text-[#9fe870]" />
          <span>
            Email and browser notification toggles are UI preferences only. No backend delivery service is connected.
          </span>
        </div>

        <div className="grid gap-4 md:grid-cols-2">
          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4 space-y-3">
            <h3 className="font-semibold uppercase tracking-wider text-slate-300">
              Delivery Channels (Simulated)
            </h3>

            {[
              {
                key: 'inAppEnabled' as const,
                label: 'In-app notifications',
                sub: 'Display simulated alerts inside the Notification Center.',
              },
              {
                key: 'emailUiEnabled' as const,
                label: 'Email notifications (UI preference only)',
                sub: 'Not connected — backend mailer not implemented.',
              },
              {
                key: 'browserUiEnabled' as const,
                label: 'Browser notifications (UI preference only)',
                sub: 'Frontend preference toggle only; no push service active.',
              },
            ].map((item) => (
              <label
                key={item.key}
                className="flex cursor-pointer items-start justify-between gap-3 rounded-lg border border-[#252c38] bg-[#13171e] p-3"
              >
                <div>
                  <p className="font-medium text-slate-100">{item.label}</p>
                  <p className="mt-0.5 text-[11px] text-slate-400">{item.sub}</p>
                </div>
                <input
                  type="checkbox"
                  checked={prefs[item.key]}
                  onChange={() => toggle(item.key)}
                  className="mt-1 h-4 w-4 accent-[#9fe870]"
                />
              </label>
            ))}
          </div>

          <div className="rounded-xl border border-[#252c38] bg-[#181d26] p-4 space-y-3">
            <h3 className="font-semibold uppercase tracking-wider text-slate-300">
              Alert Severity Subscriptions
            </h3>

            {[
              {
                key: 'criticalAlerts' as const,
                label: 'Critical event alerts',
                sub: 'UNKNOWN order states, emergency locks, and risk breaches.',
              },
              {
                key: 'warningAlerts' as const,
                label: 'Warning alerts',
                sub: 'Partial fills, stale market data, and service disconnects.',
              },
              {
                key: 'informationalAlerts' as const,
                label: 'Informational alerts',
                sub: 'Validation passes, paper fills, and review submissions.',
              },
            ].map((item) => (
              <label
                key={item.key}
                className="flex cursor-pointer items-start justify-between gap-3 rounded-lg border border-[#252c38] bg-[#13171e] p-3"
              >
                <div>
                  <p className="font-medium text-slate-100">{item.label}</p>
                  <p className="mt-0.5 text-[11px] text-slate-400">{item.sub}</p>
                </div>
                <input
                  type="checkbox"
                  checked={prefs[item.key]}
                  onChange={() => toggle(item.key)}
                  className="mt-1 h-4 w-4 accent-[#9fe870]"
                />
              </label>
            ))}
          </div>
        </div>
      </div>
    </ChartCard>
  )
}
