import type { RiskProfileName } from './backtesting'
import type { ValidationResultStatus } from './validation'

export type PaperInstrument = 'BTC' | 'ETH' | 'PAXG'

export type PaperDirection = 'Long' | 'Short' | 'Both'

export type PaperTimeframe = '1m' | '5m' | '15m' | '1h' | '4h' | '1D'

export type PaperStrategyRunState = 'Running' | 'Paused' | 'Stopped'

export type PaperOrderKind = 'Entry' | 'Exit'

export type PaperOrderStatus = 'Filled' | 'Rejected' | 'Cancelled'

export type PaperActivityCategory =
  | 'Strategy activation'
  | 'Strategy pause/resume'
  | 'Entry signals'
  | 'Simulated entries'
  | 'Protective stop updates'
  | 'Manual exits'
  | 'Risk limit warnings'
  | 'Strategy termination'

export interface PaperConfig {
  validationReportId: string
  strategyId: string
  strategyName: string
  immutableVersion: string
  versionHash: string
  validationResult: ValidationResultStatus
  instrument: PaperInstrument
  direction: PaperDirection
  timeframe: PaperTimeframe
  virtualStartingCapital: number
  riskProfile: RiskProfileName
  riskPerTradePct: number
  leverage: number
  maxDailyLossPct: number
  maxDrawdownPct: number
}

export interface PaperStrategyDeployment {
  id: string
  strategyId: string
  strategyName: string
  immutableVersion: string
  versionHash: string
  instrument: PaperInstrument
  direction: PaperDirection
  timeframe: PaperTimeframe
  riskProfile: RiskProfileName
  leverage: number
  riskPerTradePct: number
  maxDailyLossPct: number
  maxDrawdownPct: number
  state: PaperStrategyRunState
  startedAt: string
  realizedNetPnl: number
  winRatePct: number
  profitFactor: number
  tradesCount: number
}

export interface PaperPosition {
  id: string
  strategyId: string
  strategyName: string
  instrument: PaperInstrument
  pair: string
  direction: 'LONG' | 'SHORT'
  entryPrice: number
  currentSimulatedPrice: number
  quantity: number
  quantityUnit: string
  leverage: number
  usedMarginUsd: number
  unrealizedGrossPnl: number
  feesAndFundingUsd: number
  netPnl: number
  protectiveStop: number
  entryTime: string
}

export interface PaperOrderRecord {
  id: string
  strategyName: string
  instrument: PaperInstrument
  pair: string
  orderKind: PaperOrderKind
  side: 'LONG' | 'SHORT'
  quantityLabel: string
  status: PaperOrderStatus
  stateTransition: string
  executionTime: string
  simulatedFillPrice: number | null
  feesUsd: number
  slippageUsd: number
  note: string
}

export interface PaperActivityEvent {
  id: string
  timestamp: string
  category: PaperActivityCategory
  severity: 'info' | 'success' | 'warning' | 'danger'
  strategyName: string
  message: string
}

export interface PaperDailyPnlBar {
  date: string
  netPnl: number
  drawdownPct: number
}
