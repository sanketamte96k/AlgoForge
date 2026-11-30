import type { RiskProfileName } from './backtesting'
import type { ValidationResultStatus } from './validation'

export type LiveInstrument = 'BTC' | 'ETH' | 'PAXG'

export type LiveDirection = 'Long' | 'Short' | 'Both'

export type LiveTimeframe = '1m' | '5m' | '15m' | '1h' | '4h' | '1D'

export type LiveDeploymentStatus =
  | 'Not Eligible'
  | 'Awaiting Approval'
  | 'Approved (Simulated)'
  | 'Paused'
  | 'Retired'

export type LiveAuditCategory =
  | 'Deployment review'
  | 'Approval decision'
  | 'Strategy pause/resume'
  | 'Manual exit'
  | 'Emergency action'
  | 'Risk configuration change'

export interface LiveEligibilityCheck {
  id: string
  requirement: string
  detail: string
  status: ValidationResultStatus
}

export interface LiveDeploymentReviewDraft {
  strategyId: string
  strategyName: string
  immutableVersion: string
  versionHash: string
  instrument: LiveInstrument
  direction: LiveDirection
  timeframe: LiveTimeframe
  paperSummary: {
    daysCompleted: number
    tradesCount: number
    netPnl: number
    winRatePct: number
    sharpeRatio: number
  }
  proposedCapitalUsd: number
  riskProfile: RiskProfileName
  protectiveStopConfig: string
  approvalNotes: string
}

export interface LiveStrategyRegistryRow {
  id: string
  strategyId: string
  strategyName: string
  immutableVersion: string
  versionHash: string
  instrument: LiveInstrument
  direction: LiveDirection
  timeframe: LiveTimeframe
  status: LiveDeploymentStatus
  allocatedCapitalUsd: number
  netPnl: number
  drawdownPct: number
  lastActivity: string
  eligibleForApproval: boolean
}

export interface LivePositionRow {
  id: string
  strategyName: string
  instrument: LiveInstrument
  pair: string
  side: 'LONG' | 'SHORT'
  quantityLabel: string
  entryPrice: number
  simulatedMarkPrice: number
  usedMarginUsd: number
  feesUsd: number
  netPnl: number
  timestamp: string
}

export interface LiveOrderRow {
  id: string
  strategyName: string
  instrument: LiveInstrument
  pair: string
  side: 'LONG' | 'SHORT'
  orderType: string
  quantityLabel: string
  price: number
  feesUsd: number
  netPnl: number | null
  state: 'Pending (Sim)' | 'Completed (Sim)' | 'Rejected (Sim)' | 'Cancelled (Sim)'
  timestamp: string
  reason?: string
}

export interface LiveAuditEntry {
  id: string
  timestamp: string
  category: LiveAuditCategory
  severity: 'info' | 'success' | 'warning' | 'danger'
  actor: string
  summary: string
}

export interface LiveAnalyticsPoint {
  date: string
  dailyNetPnl: number
  cumulativeNetPnl: number
  drawdownPct: number
}
