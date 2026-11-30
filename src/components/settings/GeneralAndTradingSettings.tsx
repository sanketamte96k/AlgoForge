import { Info, Sliders } from 'lucide-react'
import type {
  DateTimeFormatOption,
  DisplayCurrency,
  GeneralSettingsState,
  NumberFormatOption,
  ThemePreference,
  TradingPreferencesState,
} from '../../types/settings'
import { ChartCard } from '../ChartCard'

interface GeneralAndTradingSettingsProps {
  general: GeneralSettingsState
  trading: TradingPreferencesState
  onChangeGeneral: (next: GeneralSettingsState) => void
  onChangeTrading: (next: TradingPreferencesState) => void
}

export function GeneralAndTradingSettings({
  general,
  trading,
  onChangeGeneral,
  onChangeTrading,
}: GeneralAndTradingSettingsProps) {
  const toggleInstrument = (inst: 'BTC' | 'ETH' | 'PAXG') => {
    const exists = trading.defaultInstruments.includes(inst)
    const next = exists
      ? trading.defaultInstruments.filter((i) => i !== inst)
      : [...trading.defaultInstruments, inst]
    if (next.length === 0) return
    onChangeTrading({ ...trading, defaultInstruments: next })
  }

  return (
    <div className="space-y-6">
      {/* 1. General Settings */}
      <ChartCard
        title="General Settings"
        subtitle="Workspace display preferences (persisted locally in browser localStorage)"
        badge="LOCAL UI PREFS"
      >
        <div className="grid gap-4 text-xs sm:grid-cols-2 lg:grid-cols-3">
          <label className="space-y-1">
            <span className="font-medium text-slate-300">Application Name</span>
            <input
              type="text"
              value={general.applicationName}
              onChange={(e) =>
                onChangeGeneral({ ...general, applicationName: e.target.value })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            />
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Timezone</span>
            <select
              value={general.timezone}
              onChange={(e) =>
                onChangeGeneral({ ...general, timezone: e.target.value })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="Asia/Kolkata">Asia/Kolkata (IST, Default)</option>
              <option value="UTC">UTC</option>
              <option value="America/New_York">America/New_York</option>
              <option value="Europe/London">Europe/London</option>
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Display Currency</span>
            <select
              value={general.displayCurrency}
              onChange={(e) =>
                onChangeGeneral({
                  ...general,
                  displayCurrency: e.target.value as DisplayCurrency,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="INR">INR (Default)</option>
              <option value="USD">USD</option>
              <option value="USDT">USDT</option>
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Date / Time Format</span>
            <select
              value={general.dateTimeFormat}
              onChange={(e) =>
                onChangeGeneral({
                  ...general,
                  dateTimeFormat: e.target.value as DateTimeFormatOption,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="DD MMM YYYY, HH:mm">DD MMM YYYY, HH:mm</option>
              <option value="YYYY-MM-DD HH:mm">YYYY-MM-DD HH:mm</option>
              <option value="MM/DD/YYYY hh:mm A">MM/DD/YYYY hh:mm A</option>
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Theme Preference</span>
            <select
              value={general.themePreference}
              onChange={(e) =>
                onChangeGeneral({
                  ...general,
                  themePreference: e.target.value as ThemePreference,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="Obsidian Dark (Default)">
                Obsidian Dark (Default)
              </option>
              <option value="Graphite Contrast (UI)">
                Graphite Contrast (UI)
              </option>
            </select>
          </label>

          <label className="space-y-1">
            <span className="font-medium text-slate-300">Number Formatting</span>
            <select
              value={general.numberFormatting}
              onChange={(e) =>
                onChangeGeneral({
                  ...general,
                  numberFormatting: e.target.value as NumberFormatOption,
                })
              }
              className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
            >
              <option value="Indian (1,23,456.78)">Indian (1,23,456.78)</option>
              <option value="Standard (1,234.56)">Standard (1,234.56)</option>
              <option value="Compact (12.3K)">Compact (12.3K)</option>
            </select>
          </label>
        </div>
      </ChartCard>

      {/* 3. Trading Preferences */}
      <ChartCard
        title="Trading Preferences"
        subtitle="Default simulation workspace parameters (Paper mode enforced as default)"
        badge="LOCAL UI PREFS"
      >
        <div className="space-y-4 text-xs">
          <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            <div className="space-y-1">
              <span className="font-medium text-slate-300">
                Default Trading Mode
              </span>
              <div className="flex items-center justify-between rounded-lg border border-[#9fe870]/35 bg-[#9fe870]/10 px-3 py-2 font-semibold text-[#9fe870]">
                <span>{trading.defaultTradingMode}</span>
                <span className="text-[10px] uppercase">Enforced Safe Default</span>
              </div>
            </div>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">
                Default Timeframe
              </span>
              <select
                value={trading.defaultTimeframe}
                onChange={(e) =>
                  onChangeTrading({
                    ...trading,
                    defaultTimeframe: e.target.value as TradingPreferencesState['defaultTimeframe'],
                  })
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 font-mono text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="1m">1m</option>
                <option value="5m">5m</option>
                <option value="15m">15m</option>
                <option value="1h">1h</option>
                <option value="4h">4h</option>
                <option value="1D">1D</option>
              </select>
            </label>

            <label className="space-y-1">
              <span className="font-medium text-slate-300">
                Default Risk Profile
              </span>
              <select
                value={trading.defaultRiskProfile}
                onChange={(e) =>
                  onChangeTrading({
                    ...trading,
                    defaultRiskProfile: e.target.value as TradingPreferencesState['defaultRiskProfile'],
                  })
                }
                className="w-full rounded-lg border border-[#252c38] bg-[#0b0d10] px-3 py-2 text-slate-100 outline-none focus:border-[#9fe870]"
              >
                <option value="Conservative">Conservative</option>
                <option value="Balanced">Balanced</option>
                <option value="Aggressive">Aggressive</option>
              </select>
            </label>

            <div className="space-y-1">
              <span className="font-medium text-slate-300">
                Default Instruments
              </span>
              <div className="flex gap-1.5">
                {(['BTC', 'ETH', 'PAXG'] as const).map((inst) => {
                  const active = trading.defaultInstruments.includes(inst)
                  return (
                    <button
                      key={inst}
                      type="button"
                      onClick={() => toggleInstrument(inst)}
                      className={`flex-1 rounded-lg border py-2 font-mono font-semibold transition-colors ${
                        active
                          ? 'border-[#9fe870]/45 bg-[#9fe870]/12 text-[#9fe870]'
                          : 'border-[#252c38] bg-[#0b0d10] text-slate-400'
                      }`}
                    >
                      {inst}
                    </button>
                  )
                })}
              </div>
            </div>
          </div>

          <div className="grid gap-3 border-t border-[#252c38] pt-3 sm:grid-cols-2">
            <label className="flex cursor-pointer items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5">
              <div>
                <p className="font-medium text-slate-200">
                  Compact Position Table Rows
                </p>
                <p className="text-[11px] text-slate-400">
                  Prefer denser vertical spacing in position blotters.
                </p>
              </div>
              <input
                type="checkbox"
                checked={trading.compactPositionRows}
                onChange={(e) =>
                  onChangeTrading({
                    ...trading,
                    compactPositionRows: e.target.checked,
                  })
                }
                className="h-4 w-4 accent-[#9fe870]"
              />
            </label>

            <label className="flex cursor-pointer items-center justify-between rounded-lg border border-[#252c38] bg-[#181d26] px-3.5 py-2.5">
              <div>
                <p className="font-medium text-slate-200">
                  Display Net P&L After Fees
                </p>
                <p className="text-[11px] text-slate-400">
                  Prioritize net P&L (after simulated fees & funding) across tables.
                </p>
              </div>
              <input
                type="checkbox"
                checked={trading.showNetPnlAfterFees}
                onChange={(e) =>
                  onChangeTrading({
                    ...trading,
                    showNetPnlAfterFees: e.target.checked,
                  })
                }
                className="h-4 w-4 accent-[#9fe870]"
              />
            </label>
          </div>

          <div className="flex items-center gap-2 text-[11px] text-slate-500">
            <Sliders className="h-3.5 w-3.5 text-[#9fe870]" />
            <Info className="h-3.5 w-3.5 text-slate-500" />
            <span>
              Only harmless UI display preferences are stored in localStorage.
            </span>
          </div>
        </div>
      </ChartCard>
    </div>
  )
}
