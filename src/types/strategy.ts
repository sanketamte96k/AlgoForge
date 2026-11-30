export type StrategyInstrument = 'BTC' | 'ETH' | 'PAXG'

export type StrategyDirection = 'Long' | 'Short' | 'Both'

export type StrategyTimeframe = '5M' | '15M' | '1H' | '4H' | '1D'

export type StrategyLifecycleStatus =
  | 'Development'
  | 'Backtesting'
  | 'Validation'
  | 'Paper Trading'
  | 'Approved'
  | 'Live'
  | 'Paused'
  | 'Retired'

export interface StrategyPnlPoint {
  date: string
  netPnl: number
}

export interface StrategyTradeRecord {
  id: string
  timestamp: string
  side: 'LONG' | 'SHORT'
  entryPrice: number
  exitPrice: number
  size: string
  pnl: number
}

export interface StrategyParameter {
  key: string
  label: string
  value: string
}

export interface StrategyRiskConfig {
  maxPositionPct: number
  maxDailyLossPct: number
  maxLeverage: string
  maxConcurrentTrades: number
}

export interface InitialStopLossConfig {
  method: 'ATR Multiple' | 'Fixed Percentage' | 'Swing Structure'
  value: string
  maxSlippageBps: number
}

export interface BreakEvenConfig {
  enabled: boolean
  triggerMultiple: string
  atrLookback: number
  lockOffsetBps: number
}

export interface ValidationRunRecord {
  id: string
  date: string
  stage: 'Backtest' | 'Walk-Forward' | 'Monte Carlo' | 'Paper Trial'
  outcome: 'Passed (Demo)' | 'Review' | 'Pending'
  summary: string
}

export interface StrategyRecord {
  id: string
  name: string
  version: string
  instrument: StrategyInstrument
  pair: string
  direction: StrategyDirection
  timeframe: StrategyTimeframe
  status: StrategyLifecycleStatus
  overview: string
  netPnl: number
  winRatePct: number
  profitFactor: number
  maxDrawdownPct: number
  sharpe: number
  totalTrades: number
  expectancyUsd: number
  netPnlCurve: StrategyPnlPoint[]
  tradeHistory: StrategyTradeRecord[]
  parameters: StrategyParameter[]
  riskConfig: StrategyRiskConfig
  stopLossConfig: InitialStopLossConfig
  breakEvenConfig: BreakEvenConfig
  validationHistory: ValidationRunRecord[]
}
