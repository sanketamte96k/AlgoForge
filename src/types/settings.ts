import type { RiskProfileName } from './backtesting'

export type DisplayCurrency = 'INR' | 'USD' | 'USDT'

export type DateTimeFormatOption =
  | 'DD MMM YYYY, HH:mm'
  | 'YYYY-MM-DD HH:mm'
  | 'MM/DD/YYYY hh:mm A'

export type NumberFormatOption =
  | 'Standard (1,234.56)'
  | 'Indian (1,23,456.78)'
  | 'Compact (12.3K)'

export type ThemePreference = 'Obsidian Dark (Default)' | 'Graphite Contrast (UI)'

export interface GeneralSettingsState {
  applicationName: string
  timezone: string
  displayCurrency: DisplayCurrency
  dateTimeFormat: DateTimeFormatOption
  themePreference: ThemePreference
  numberFormatting: NumberFormatOption
}

export interface TradingPreferencesState {
  defaultTradingMode: 'Paper'
  defaultInstruments: ('BTC' | 'ETH' | 'PAXG')[]
  defaultTimeframe: '1m' | '5m' | '15m' | '1h' | '4h' | '1D'
  defaultRiskProfile: Exclude<RiskProfileName, 'Custom'>
  compactPositionRows: boolean
  showNetPnlAfterFees: boolean
}

export interface UiSettingsBundle {
  general: GeneralSettingsState
  trading: TradingPreferencesState
  sessionTimeoutMinutes: number
}
