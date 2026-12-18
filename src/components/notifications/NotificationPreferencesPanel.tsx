import { AlertCircle, BellRing, Check, Loader2, RefreshCw, ShieldAlert } from 'lucide-react'
import { useState } from 'react'
import type {
  NotificationCategory,
  NotificationPreferenceRecord,
  UpdateNotificationPreferenceRequest,
} from '../../types/notifications'
import { formatNotificationTimestampIst } from '../../utils/formatters'

interface NotificationPreferencesPanelProps {
  preferences: NotificationPreferenceRecord[]
  isLoading: boolean
  isMutating: boolean
  error: string | null
  canManage: boolean
  onRetry: () => void
  onSavePreference: (
    eventSource: string,
    payload: UpdateNotificationPreferenceRequest,
  ) => Promise<unknown>
}

interface PreferenceDraft {
  inAppEnabled: boolean
  websocketToastEnabled: boolean
  minSeverity: NotificationCategory
  muteUntilUtc: string | null
}

const SOURCE_DESCRIPTIONS: Record<string, string> = {
  RISK: 'Emergency kill switch activations, daily loss limits, and portfolio risk limit breaches.',
  PAPER: 'Simulated paper order fills, closed paper positions, and UNKNOWN recovery states.',
  STRATEGY: 'Strategy lifecycle and deployment failure alerts.',
  RESEARCH: 'Strategy validation and research pipeline failures.',
  SECURITY: 'High-severity account authentication, session revocation, and RBAC security events.',
}

function toDraft(pref: NotificationPreferenceRecord): PreferenceDraft {
  return {
    inAppEnabled: pref.inAppEnabled,
    websocketToastEnabled: pref.websocketToastEnabled,
    minSeverity: pref.minSeverity,
    muteUntilUtc: pref.muteUntilUtc,
  }
}

function computeMuteUntilIso(hoursFromNow: number): string {
  return new Date(Date.now() + hoursFromNow * 60 * 60 * 1000).toISOString()
}

export function NotificationPreferencesPanel({
  preferences,
  isLoading,
  isMutating,
  error,
  canManage,
  onRetry,
  onSavePreference,
}: NotificationPreferencesPanelProps) {
  const [draftOverrides, setDraftOverrides] = useState<
    Record<string, PreferenceDraft>
  >({})
  const [savingSource, setSavingSource] = useState<string | null>(null)
  const [savedSource, setSavedSource] = useState<string | null>(null)
  const [rowError, setRowError] = useState<string | null>(null)

  const handleFieldChange = (
    pref: NotificationPreferenceRecord,
    patch: Partial<PreferenceDraft>,
  ) => {
    setSavedSource(null)
    setRowError(null)
    setDraftOverrides((prev) => ({
      ...prev,
      [pref.eventSource]: {
        ...(prev[pref.eventSource] ?? toDraft(pref)),
        ...patch,
      },
    }))
  }

  const handleSave = async (pref: NotificationPreferenceRecord) => {
    const draft = draftOverrides[pref.eventSource] ?? toDraft(pref)
    if (!canManage) {
      return
    }
    setSavingSource(pref.eventSource)
    setSavedSource(null)
    setRowError(null)
    try {
      await onSavePreference(pref.eventSource, {
        inAppEnabled: draft.inAppEnabled,
        websocketToastEnabled: draft.websocketToastEnabled,
        minSeverity: draft.minSeverity,
        muteUntilUtc: draft.muteUntilUtc,
      })
      setDraftOverrides((prev) => {
        const next = { ...prev }
        delete next[pref.eventSource]
        return next
      })
      setSavedSource(pref.eventSource)
    } catch (err) {
      setRowError(
        err instanceof Error && err.message
          ? err.message
          : `Failed to save ${pref.eventSource} preference.`,
      )
    } finally {
      setSavingSource(null)
    }
  }

  if (isLoading && preferences.length === 0) {
    return (
      <div className="flex items-center justify-center gap-2 rounded-xl border border-[#252c38] bg-[#13171e] p-10 text-xs text-slate-400">
        <Loader2 className="h-4 w-4 animate-spin text-[#9fe870]" />
        <span>Loading backend notification preferences...</span>
      </div>
    )
  }

  if (error && preferences.length === 0) {
    return (
      <div className="flex flex-col items-center gap-3 rounded-xl border border-[#ef4444]/35 bg-[#ef4444]/10 p-6 text-center text-xs text-[#fca5a5]">
        <AlertCircle className="h-5 w-5 text-[#ef4444]" />
        <p>{error}</p>
        <button
          type="button"
          onClick={onRetry}
          className="inline-flex items-center gap-1.5 rounded-lg border border-[#ef4444]/40 bg-[#13171e] px-3 py-1.5 font-medium text-slate-100 hover:bg-[#181d26]"
        >
          <RefreshCw className="h-3.5 w-3.5" />
          Retry Preferences
        </button>
      </div>
    )
  }

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-[#252c38] bg-[#13171e] px-4 py-3 text-xs">
        <div className="flex items-center gap-2 text-slate-300">
          <BellRing className="h-4 w-4 text-[#9fe870]" />
          <span>
            Configure per-source in-app persistence, WebSocket delivery, severity thresholds, and mute windows.
          </span>
        </div>
        {!canManage && (
          <span className="inline-flex items-center gap-1.5 rounded border border-amber-500/35 bg-amber-500/10 px-2.5 py-1 text-[11px] font-medium text-amber-300">
            <ShieldAlert className="h-3.5 w-3.5" />
            Read-only (`NOTIFICATION_MANAGE` required)
          </span>
        )}
      </div>

      {rowError && (
        <div
          role="alert"
          className="flex items-center gap-2 rounded-lg border border-[#ef4444]/40 bg-[#ef4444]/10 px-3.5 py-2.5 text-xs text-[#fca5a5]"
        >
          <AlertCircle className="h-4 w-4 shrink-0 text-[#ef4444]" />
          <span>{rowError}</span>
        </div>
      )}

      <div className="grid gap-3.5">
        {preferences.map((pref) => {
          const draft = draftOverrides[pref.eventSource] ?? toDraft(pref)
          const isDirty =
            draft.inAppEnabled !== pref.inAppEnabled ||
            draft.websocketToastEnabled !== pref.websocketToastEnabled ||
            draft.minSeverity !== pref.minSeverity ||
            (draft.muteUntilUtc ?? null) !== (pref.muteUntilUtc ?? null)
          const isSavingRow = savingSource === pref.eventSource

          return (
            <section
              key={pref.eventSource}
              aria-label={`${pref.eventSource} notification preference`}
              className="rounded-xl border border-[#252c38] bg-[#13171e] p-4 sm:p-5"
            >
              <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
                <div className="space-y-1">
                  <div className="flex flex-wrap items-center gap-2">
                    <span className="rounded border border-[#252c38] bg-[#181d26] px-2 py-0.5 font-mono text-xs font-semibold text-slate-100">
                      {pref.eventSource}
                    </span>
                    {pref.currentlyMuted && (
                      <span className="rounded border border-amber-500/35 bg-amber-500/12 px-2 py-0.5 text-[10px] font-semibold uppercase text-amber-300">
                        Muted
                      </span>
                    )}
                    {savedSource === pref.eventSource && (
                      <span className="inline-flex items-center gap-1 rounded border border-[#9fe870]/35 bg-[#9fe870]/10 px-2 py-0.5 text-[10px] font-semibold text-[#9fe870]">
                        <Check className="h-3 w-3" />
                        Saved
                      </span>
                    )}
                  </div>
                  <p className="text-xs text-slate-400">
                    {SOURCE_DESCRIPTIONS[pref.eventSource] ??
                      `Notifications originating from ${pref.eventSource}.`}
                  </p>
                  {draft.muteUntilUtc && (
                    <p className="font-mono text-[11px] text-amber-300">
                      Muted until: {formatNotificationTimestampIst(draft.muteUntilUtc)}
                    </p>
                  )}
                </div>

                <div className="flex flex-wrap items-center gap-3 text-xs">
                  <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-200">
                    <input
                      type="checkbox"
                      aria-label={`${pref.eventSource} in-app alerts`}
                      disabled={!canManage || isSavingRow}
                      checked={draft.inAppEnabled}
                      onChange={(e) =>
                        handleFieldChange(pref, {
                          inAppEnabled: e.target.checked,
                        })
                      }
                      className="h-3.5 w-3.5 accent-[#9fe870]"
                    />
                    <span>In-App</span>
                  </label>

                  <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-200">
                    <input
                      type="checkbox"
                      aria-label={`${pref.eventSource} websocket delivery`}
                      disabled={!canManage || isSavingRow}
                      checked={draft.websocketToastEnabled}
                      onChange={(e) =>
                        handleFieldChange(pref, {
                          websocketToastEnabled: e.target.checked,
                        })
                      }
                      className="h-3.5 w-3.5 accent-[#9fe870]"
                    />
                    <span>WebSocket</span>
                  </label>

                  <select
                    aria-label={`${pref.eventSource} minimum severity`}
                    disabled={!canManage || isSavingRow}
                    value={draft.minSeverity}
                    onChange={(e) =>
                      handleFieldChange(pref, {
                        minSeverity: e.target.value as NotificationCategory,
                      })
                    }
                    className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-200 outline-none focus:border-[#9fe870] disabled:opacity-60"
                  >
                    <option value="INFORMATIONAL">Min: INFORMATIONAL</option>
                    <option value="WARNING">Min: WARNING</option>
                    <option value="CRITICAL">Min: CRITICAL</option>
                  </select>

                  <select
                    aria-label={`${pref.eventSource} mute window`}
                    disabled={!canManage || isSavingRow}
                    value={draft.muteUntilUtc ? 'custom' : 'unmuted'}
                    onChange={(e) => {
                      const choice = e.target.value
                      if (choice === 'unmuted') {
                        handleFieldChange(pref, { muteUntilUtc: null })
                      } else if (choice === '1h') {
                        handleFieldChange(pref, {
                          muteUntilUtc: computeMuteUntilIso(1),
                        })
                      } else if (choice === '4h') {
                        handleFieldChange(pref, {
                          muteUntilUtc: computeMuteUntilIso(4),
                        })
                      } else if (choice === '24h') {
                        handleFieldChange(pref, {
                          muteUntilUtc: computeMuteUntilIso(24),
                        })
                      }
                    }}
                    className="rounded-lg border border-[#252c38] bg-[#0b0d10] px-2.5 py-2 text-slate-200 outline-none focus:border-[#9fe870] disabled:opacity-60"
                  >
                    <option value="unmuted">Not Muted</option>
                    {draft.muteUntilUtc && (
                      <option value="custom">Muted (Active)</option>
                    )}
                    <option value="1h">Mute 1 Hour</option>
                    <option value="4h">Mute 4 Hours</option>
                    <option value="24h">Mute 24 Hours</option>
                  </select>

                  <button
                    type="button"
                    disabled={!canManage || !isDirty || isSavingRow || isMutating}
                    onClick={() => void handleSave(pref)}
                    className="inline-flex items-center gap-1.5 rounded-lg bg-[#9fe870] px-3 py-2 font-semibold text-[#0b0d10] transition-colors hover:bg-[#b5f28d] disabled:cursor-not-allowed disabled:opacity-45"
                  >
                    {isSavingRow && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                    <span>Save</span>
                  </button>
                </div>
              </div>
            </section>
          )
        })}
      </div>
    </div>
  )
}
