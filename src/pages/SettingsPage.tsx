import { Check, Info, RotateCcw, Settings } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { PageHeader } from '../components/PageHeader'
import { StatusIndicator } from '../components/StatusIndicator'
import { ExchangeSecurityDataSettings } from '../components/settings/ExchangeSecurityDataSettings'
import { GeneralAndTradingSettings } from '../components/settings/GeneralAndTradingSettings'
import { DEFAULT_UI_SETTINGS, SETTINGS_STORAGE_KEY } from '../config/uiSettings'
import { useDemoAuth } from '../context/demoAuth'
import type { UiSettingsBundle } from '../types/settings'

type SettingsTab = 'general_trading' | 'exchange_security_data'

function loadSettings(): UiSettingsBundle {
  try {
    const raw = window.localStorage.getItem(SETTINGS_STORAGE_KEY)
    if (!raw) return DEFAULT_UI_SETTINGS
    const parsed = JSON.parse(raw) as Partial<UiSettingsBundle> | null
    if (!parsed || typeof parsed !== 'object') return DEFAULT_UI_SETTINGS
    return {
      general: { ...DEFAULT_UI_SETTINGS.general, ...parsed.general },
      trading: { ...DEFAULT_UI_SETTINGS.trading, ...parsed.trading },
      sessionTimeoutMinutes:
        typeof parsed.sessionTimeoutMinutes === 'number'
          ? parsed.sessionTimeoutMinutes
          : DEFAULT_UI_SETTINGS.sessionTimeoutMinutes,
    }
  } catch {
    return DEFAULT_UI_SETTINGS
  }
}

export function SettingsPage() {
  const { hasBackendSession, user } = useDemoAuth()
  const [settings, setSettings] = useState<UiSettingsBundle>(loadSettings)
  const [activeTab, setActiveTab] = useState<SettingsTab>('general_trading')
  const [savedToast, setSavedToast] = useState(false)
  const toastTimerRef = useRef<number | null>(null)

  useEffect(() => {
    return () => {
      if (toastTimerRef.current !== null) {
        window.clearTimeout(toastTimerRef.current)
      }
    }
  }, [])

  useEffect(() => {
    try {
      window.localStorage.setItem(SETTINGS_STORAGE_KEY, JSON.stringify(settings))
    } catch {
      // ignore storage errors in restricted contexts
    }
  }, [settings])

  const handleReset = () => {
    setSettings(DEFAULT_UI_SETTINGS)
    setSavedToast(true)
    if (toastTimerRef.current !== null) {
      window.clearTimeout(toastTimerRef.current)
    }
    toastTimerRef.current = window.setTimeout(() => setSavedToast(false), 2500)
  }

  return (
    <div className="space-y-4 sm:space-y-5">
      <PageHeader
        title="Settings"
        description="Display preferences, session identity details, and Delta Exchange India integration status."
        badge={hasBackendSession ? 'AUTHENTICATED' : 'LOCAL UI SETTINGS'}
        actions={
          <div className="flex items-center gap-2">
            <StatusIndicator
              label="Exchange"
              value="Not Connected"
              tone="danger"
            />
            <button
              type="button"
              onClick={handleReset}
              className="inline-flex items-center gap-1.5 rounded-lg border border-[#252c38] bg-[#13171e] px-3 py-1.5 text-xs font-medium text-slate-300 hover:text-white"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              Restore Defaults
            </button>
          </div>
        }
      />

      <div className="flex items-center gap-2 rounded-lg border border-[#252c38] bg-[#13171e] px-3.5 py-2.5 text-xs text-slate-400">
        <Info className="h-4 w-4 shrink-0 text-[#9fe870]" aria-hidden="true" />
        <span>
          Only harmless UI display preferences (timezone, formatting, view toggles) are stored in browser <code className="text-slate-200">localStorage</code>.{' '}
          {user
            ? `Signed in as ${user.username} (${user.roles.join(', ')}).`
            : 'No exchange API keys or secrets are stored.'}
        </span>
      </div>

      {savedToast && (
        <div className="flex items-center gap-2 rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/10 px-3.5 py-2 text-xs text-[#9fe870]">
          <Check className="h-4 w-4" />
          <span>UI settings restored to default values.</span>
        </div>
      )}

      <div
        role="tablist"
        aria-label="Settings sections"
        className="flex flex-wrap gap-2 border-b border-[#252c38] pb-3"
      >
        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'general_trading'}
          onClick={() => setActiveTab('general_trading')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'general_trading'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <Settings className="h-3.5 w-3.5" />
          <span>General &amp; Display Preferences</span>
        </button>

        <button
          type="button"
          role="tab"
          aria-selected={activeTab === 'exchange_security_data'}
          onClick={() => setActiveTab('exchange_security_data')}
          className={`inline-flex items-center gap-2 rounded-lg border px-3.5 py-2 text-xs font-medium transition-colors ${
            activeTab === 'exchange_security_data'
              ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
              : 'border-[#252c38] bg-[#13171e] text-slate-400 hover:text-slate-200'
          }`}
        >
          <span>Exchange &amp; Security Boundaries</span>
        </button>
      </div>

      {activeTab === 'general_trading' && (
        <GeneralAndTradingSettings
          general={settings.general}
          trading={settings.trading}
          onChangeGeneral={(general) => setSettings((prev) => ({ ...prev, general }))}
          onChangeTrading={(trading) => setSettings((prev) => ({ ...prev, trading }))}
        />
      )}

      {activeTab === 'exchange_security_data' && (
        <ExchangeSecurityDataSettings
          sessionTimeoutMinutes={settings.sessionTimeoutMinutes}
          onChangeSessionTimeout={(sessionTimeoutMinutes) =>
            setSettings((prev) => ({ ...prev, sessionTimeoutMinutes }))
          }
        />
      )}
    </div>
  )
}
