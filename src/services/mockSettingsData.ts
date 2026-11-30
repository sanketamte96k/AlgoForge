import type { UiSettingsBundle } from '../types/settings'

export const SETTINGS_STORAGE_KEY = 'signalforge_crypto_ui_settings_v1'
export const NOTIF_PREFS_STORAGE_KEY = 'signalforge_crypto_notif_prefs_v1'

export const DEFAULT_UI_SETTINGS: UiSettingsBundle = {
  general: {
    applicationName: 'AlgoForge',
    timezone: 'Asia/Kolkata',
    displayCurrency: 'INR',
    dateTimeFormat: 'DD MMM YYYY, HH:mm',
    themePreference: 'Obsidian Dark (Default)',
    numberFormatting: 'Indian (1,23,456.78)',
  },
  trading: {
    defaultTradingMode: 'Paper',
    defaultInstruments: ['BTC', 'ETH', 'PAXG'],
    defaultTimeframe: '1h',
    defaultRiskProfile: 'Balanced',
    compactPositionRows: false,
    showNetPnlAfterFees: true,
  },
  sessionTimeoutMinutes: 30,
}

export const SUPPORTED_EXCHANGE_INSTRUMENTS = [
  { pair: 'BTC-PERP', asset: 'Bitcoin Perpetual', status: 'Planned (Demo)' },
  { pair: 'ETH-PERP', asset: 'Ethereum Perpetual', status: 'Planned (Demo)' },
  { pair: 'PAXG-PERP', asset: 'PAX Gold Perpetual', status: 'Planned (Demo)' },
]
