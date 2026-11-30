export type PositionTradingMode = 'Paper' | 'Live Preview'

export type PositionInstrument = 'BTC' | 'ETH' | 'PAXG'

export type PositionDirection = 'Long' | 'Short'

export type PositionLifecycleStatus = 'Open' | 'Closing' | 'Closed'

export interface PositionEventEntry {
  id: string
  timestamp: string
  action: string
  detail: string
}

export interface ManagedPosition {
  id: string
  tradingMode: PositionTradingMode
  strategyName: string
  strategyVersion: string
  instrument: PositionInstrument
  pair: string
  direction: PositionDirection
  entryPrice: number
  currentSimulatedPrice: number
  quantity: number
  quantityUnit: string
  leverage: number
  notionalExposureUsd: number
  initialMarginUsd: number
  unrealizedGrossPnl: number
  feesUsd: number
  fundingUsd: number
  slippageUsd: number
  feesAndFundingUsd: number
  unrealizedNetPnl: number
  protectiveStop: number
  stopDistancePct: number
  riskAllocationPct: number
  openTime: string
  openDate: string
  status: PositionLifecycleStatus
  netPnlCurve: { step: string; netPnl: number }[]
  eventHistory: PositionEventEntry[]
}

export interface ClosedPositionRecord {
  id: string
  tradingMode: PositionTradingMode
  strategyName: string
  strategyVersion: string
  instrument: PositionInstrument
  pair: string
  direction: PositionDirection
  entryPrice: number
  exitPrice: number
  quantityLabel: string
  holdingDuration: string
  grossPnl: number
  totalCosts: number
  finalNetPnl: number
  exitReason: string
  closedAt: string
}

export interface HoldingDurationBucket {
  bucket: string
  trades: number
  netPnl: number
  winRatePct: number
}
