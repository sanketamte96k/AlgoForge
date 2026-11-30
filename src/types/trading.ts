export type TradingMode = 'paper' | 'live'

export type IndicatorTone = 'neutral' | 'success' | 'warning' | 'danger' | 'accent'

export interface MetricSummary {
  id: string
  label: string
  value: string
  delta: string
  deltaTone: 'profit' | 'loss' | 'neutral'
  sublabel: string
}

export interface CumulativePnlPoint {
  date: string
  cumulativePnl: number
  equity: number
}

export interface CapitalAllocationItem {
  asset: 'BTC' | 'ETH' | 'PAXG'
  name: string
  allocationPct: number
  allocatedUsd: number
  color: string
}

export type OverviewBreakdownMode = 'allocation' | 'profit'

export interface AssetProfitSourceRecord {
  instrument: 'BTC' | 'ETH' | 'PAXG'
  grossPnl: number
  feesAndFundingUsd: number
  netPnl: number
}

export interface AssetProfitContributionItem {
  asset: 'BTC' | 'ETH' | 'PAXG'
  name: string
  grossPnl: number
  feesAndFundingUsd: number
  netProfit: number
  contributionPct: number
  color: string
}

export type ProfitContributionViewKind =
  | 'pie'
  | 'signed_bar'
  | 'zero'
  | 'unavailable'

export interface ProfitContributionSummary {
  viewKind: ProfitContributionViewKind
  items: AssetProfitContributionItem[]
  pieData: AssetProfitContributionItem[]
  totalGrossPnl: number
  totalFeesAndFundingUsd: number
  totalNetProfit: number
  percentageBasisNote: string
  unavailableReason?: string
}

export type DailyHeatmapDayStatus = 'traded' | 'no_trades' | 'future'

export interface DailyPnlCell {
  isoDate: string
  dateLabel: string
  dayOfMonth: number
  status: DailyHeatmapDayStatus
  grossPnl: number
  tradingFees: number
  fundingCosts: number
  netPnl: number
  trades: number
  winningTrades: number
  losingTrades: number
  winRatePct: number | null
}

export interface StrategyPerformanceRow {
  id: string
  name: string
  pair: string
  timeframe: string
  status: 'Active' | 'Paused'
  winRatePct: number
  sharpe: number
  maxDrawdownPct: number
  netPnl: number
}

export interface RecentTradeRow {
  id: string
  timestamp: string
  symbol: string
  side: 'LONG' | 'SHORT'
  quantity: string
  fillPrice: number
  realizedPnl: number
  strategy: string
}

export interface OpenPositionRow {
  id: string
  symbol: string
  side: 'LONG' | 'SHORT'
  size: string
  notionalUsd: number
  entryPrice: number
  markPrice: number
  leverage: string
  unrealizedPnl: number
  unrealizedPct: number
}
