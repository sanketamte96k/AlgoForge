export type BacktestInstrument = 'BTC' | 'ETH' | 'PAXG'

export type BacktestDirection = 'Long' | 'Short' | 'Both'

export type BacktestTimeframe = '1m' | '5m' | '15m' | '1h' | '4h' | '1D'

export type RiskProfileName = 'Conservative' | 'Balanced' | 'Aggressive' | 'Custom'

export type BacktestExecutionStatus =
  | 'Idle'
  | 'Running'
  | 'Completed'
  | 'Failed'
  | 'Cancelled'

export interface BacktestConfig {
  strategyId: string
  strategyLabel: string
  version: string
  instrument: BacktestInstrument
  direction: BacktestDirection
  timeframe: BacktestTimeframe
  startDate: string
  endDate: string
  initialCapital: number
  riskProfile: RiskProfileName
  leverage: number
  riskPerTradePct: number
  dailyLossLimitPct: number
  maxDrawdownLimitPct: number
  tradingFeeBps: number
  slippageBps: number
  fundingCostBpsPerDay: number
}

export interface BacktestCurvePoint {
  date: string
  netPnl: number
  drawdownPct: number
}

export interface MonthlyBacktestRow {
  month: string
  trades: number
  winRatePct: number
  grossPnl: number
  costs: number
  netPnl: number
  maxDrawdownPct: number
}

export interface RiskProfileComparisonPoint {
  profile: 'Conservative' | 'Balanced' | 'Aggressive'
  netPnl: number
  maxDrawdownPct: number
  sharpe: number
  returnPct: number
}

export interface BacktestTradeRow {
  id: string
  timestamp: string
  side: 'LONG' | 'SHORT'
  entryPrice: number
  exitPrice: number
  size: string
  feesUsd: number
  netPnl: number
}

export interface DirectionBreakdown {
  side: 'Long' | 'Short'
  trades: number
  winRatePct: number
  profitFactor: number
  avgPnlUsd: number
  netPnlUsd: number
}

export interface InstrumentAttributionRow {
  instrument: BacktestInstrument
  pair: string
  trades: number
  winRatePct: number
  netPnlUsd: number
  maxDrawdownPct: number
}

export interface WinLossStats {
  winningTrades: number
  losingTrades: number
  largestWinUsd: number
  largestLossUsd: number
  avgWinUsd: number
  avgLossUsd: number
  maxConsecutiveWins: number
  maxConsecutiveLosses: number
  payoffRatio: number
}

export interface OutOfSampleSummary {
  inSampleNetPnl: number
  outOfSampleNetPnl: number
  inSampleSharpe: number
  outOfSampleSharpe: number
  inSampleWinRatePct: number
  outOfSampleWinRatePct: number
  inSampleDrawdownPct: number
  outOfSampleDrawdownPct: number
}

export interface WalkForwardWindowRow {
  id: string
  windowLabel: string
  inSamplePf: number
  outOfSamplePf: number
  oosNetPnl: number
  status: 'Consistent (Demo)' | 'Degraded (Demo)'
}

export interface BacktestReport {
  id: string
  config: BacktestConfig
  executedAt: string
  status: 'Completed' | 'Failed' | 'Cancelled'
  failureReason?: string
  grossPnl: number
  totalFees: number
  fundingCosts: number
  slippageCosts: number
  netPnl: number
  netReturnPct: number
  profitFactor: number
  winRatePct: number
  maxDrawdownPct: number
  sharpeRatio: number
  avgWinUsd: number
  avgLossUsd: number
  numberOfTrades: number
  payoffRatio: number
  curve: BacktestCurvePoint[]
  monthlyPerformance: MonthlyBacktestRow[]
  riskProfileComparison: RiskProfileComparisonPoint[]
  trades: BacktestTradeRow[]
  longShortAnalysis: DirectionBreakdown[]
  instrumentPerformance: InstrumentAttributionRow[]
  winLossStats: WinLossStats
  outOfSample: OutOfSampleSummary
  walkForward: WalkForwardWindowRow[]
  warnings: string[]
}
