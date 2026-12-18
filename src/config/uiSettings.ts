import type { UiSettingsBundle } from '../types/settings'

export const SETTINGS_STORAGE_KEY = 'signalforge_crypto_ui_settings_v1'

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

export const PLANNED_EXCHANGE_METADATA = {
  venueName: 'Delta Exchange India',
  executionEnabled: false,
  marketDataConnected: false,
} as const
