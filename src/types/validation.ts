export type ValidationResultStatus = 'PASS' | 'FAIL' | 'INCOMPLETE'

export type ValidationInstrument = 'BTC' | 'ETH' | 'PAXG'

export type ValidationDirection = 'Long' | 'Short' | 'Both'

export type ValidationTimeframe = '1m' | '5m' | '15m' | '1h' | '4h' | '1D'

export type ValidationProfileName =
  | 'Standard Demo'
  | 'Strict Capital Guard'
  | 'Paper Gate Demo'
  | 'Custom'

export type ReviewStatus =
  | 'Awaiting Review'
  | 'Reviewed (Paper Eligible Demo)'
  | 'Revision Requested'

export interface ValidationThresholds {
  minProfitFactor: number
  maxDrawdownPct: number
  minSharpeRatio: number
  minOosProfitFactor: number
  minTradeCount: number
  minWalkForwardPassPct: number
}

export interface ValidationConfig {
  strategyId: string
  strategyName: string
  immutableVersion: string
  versionHash: string
  instrument: ValidationInstrument
  direction: ValidationDirection
  timeframe: ValidationTimeframe
  backtestReportId: string
  backtestReportLabel: string
  profile: ValidationProfileName
  thresholds: ValidationThresholds
}

export interface ValidationCheckItem {
  id: string
  name: string
  measuredDisplay: string
  thresholdDisplay: string
  status: ValidationResultStatus
  note: string
}

export interface InSampleOutSampleData {
  inSampleNetPnl: number
  outOfSampleNetPnl: number
  inSamplePf: number
  outOfSamplePf: number
  inSampleSharpe: number
  outOfSampleSharpe: number
  inSampleDrawdownPct: number
  outOfSampleDrawdownPct: number
  curve: { period: string; inSampleNetPnl: number; outOfSampleNetPnl: number }[]
}

export interface WalkForwardValidationWindow {
  id: string
  window: string
  inSampleNetPnl: number
  outOfSampleNetPnl: number
  oosProfitFactor: number
  status: ValidationResultStatus
}

export interface MarketRegimePerformanceRow {
  regime: 'Bull' | 'Bear' | 'Sideways'
  trades: number
  winRatePct: number
  netPnl: number
  maxDrawdownPct: number
  profitFactor: number
}

export interface SensitivityPoint {
  label: string
  netPnl: number
  profitFactor: number
}

export interface LongShortComparisonRow {
  side: 'Long' | 'Short'
  trades: number
  winRatePct: number
  netPnl: number
  profitFactor: number
}

export interface ApprovalHistoryEntry {
  id: string
  timestamp: string
  actor: string
  action: string
  note: string
}

export interface ValidationReport {
  id: string
  config: ValidationConfig
  validationDate: string
  overallResult: ValidationResultStatus
  reviewStatus: ReviewStatus
  netPnl: number
  profitFactor: number
  maxDrawdownPct: number
  sharpeRatio: number
  winRatePct: number
  tradeCount: number
  checks: ValidationCheckItem[]
  robustness: {
    isVsOos: InSampleOutSampleData
    walkForwardWindows: WalkForwardValidationWindow[]
    marketRegimes: MarketRegimePerformanceRow[]
    parameterSensitivity: SensitivityPoint[]
    costSensitivity: SensitivityPoint[]
    longVsShort: LongShortComparisonRow[]
  }
  riskObservations: string[]
  robustnessFindings: string[]
  recommendations: string[]
  approvalHistory: ApprovalHistoryEntry[]
  netPnlTrajectory: { step: string; netPnl: number }[]
}
