import type { RiskProfileName } from './backtesting'

export interface RiskPolicyConfig {
  profile: RiskProfileName
  riskPerTradePct: number
  dailyLossLimitPct: number
  emergencyLossThresholdPct: number
  maxDrawdownPct: number
  maxMarginUtilizationPct: number
  maxSingleInstrumentPct: number
  combinedBtcEthPct: number
  maxLeverage: number
}

export interface RiskConfigHistoryEntry {
  id: string
  timestamp: string
  actor: string
  previousProfile: RiskProfileName
  newProfile: RiskProfileName
  summary: string
}

export interface StrategyExposureRow {
  strategyName: string
  pair: string
  mode: 'Paper' | 'Live Preview'
  grossExposureUsd: number
  netExposureUsd: number
  leverage: number
  pctOfEquity: number
}

export interface PositionMarginRow {
  id: string
  pair: string
  direction: 'Long' | 'Short'
  marginMode: 'Isolated (Demo)'
  usedMarginUsd: number
  leverage: number
  simLiquidationDistancePct: number
  atRisk: boolean
}

export interface RiskDailyHistoryPoint {
  date: string
  dailyNetPnl: number
  dailyNetPnlPct: number
  cumulativeNetPnl: number
  portfolioEquity: number
  drawdownPct: number
}

export type RiskRuleId =
  | 'daily_loss'
  | 'emergency_loss'
  | 'exposure_limit'
  | 'leverage_limit'
  | 'market_data_safety'

export interface SimulatedRuleEvent {
  id: string
  timestamp: string
  ruleId: RiskRuleId
  ruleName: string
  severity: 'warning' | 'danger' | 'info'
  actionsExecuted: string[]
}
