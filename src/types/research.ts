export type ResearchInstrument = 'BTC' | 'ETH' | 'PAXG'

export type ResearchDirection = 'Long' | 'Short' | 'Both'

export type ResearchTimeframe = '1m' | '5m' | '15m' | '1h' | '4h' | '1D'

export type ResearchStrategyType =
  | 'Trend Following'
  | 'Mean Reversion'
  | 'Volatility Breakout'
  | 'Momentum Rotation'
  | 'Funding Fade'

export type ExperimentStatus = 'Draft' | 'Testing' | 'Completed' | 'Archived'

export type IndicatorId =
  | 'ema_20_50'
  | 'sma_200'
  | 'rsi_14'
  | 'atr_14'
  | 'adx_14'
  | 'bollinger_bands'

export interface ResearchNote {
  id: string
  createdAt: string
  author: string
  content: string
}

export interface ExperimentVersionEntry {
  version: string
  updatedAt: string
  summary: string
  netPnl: number
}

export interface ResearchParameter {
  key: string
  label: string
  value: string
}

export interface ResearchExperiment {
  id: string
  name: string
  strategyType: ResearchStrategyType
  instrument: ResearchInstrument
  direction: ResearchDirection
  timeframe: ResearchTimeframe
  entryConditions: string
  exitConditions: string
  indicators: IndicatorId[]
  parameters: ResearchParameter[]
  createdDate: string
  status: ExperimentStatus
  version: string
  netPnl: number
  profitFactor: number
  winRatePct: number
  maxDrawdownPct: number
  tradesCount: number
  sharpeRatio: number
  netPnlSeries: { step: string; netPnl: number }[]
  notes: ResearchNote[]
  versionHistory: ExperimentVersionEntry[]
}

export interface IndicatorAnalysisSpec {
  id: IndicatorId
  name: string
  category: 'Trend' | 'Momentum' | 'Volatility'
  description: string
  beginnerTip: string
  color: string
  byInstrument: Record<
    ResearchInstrument,
    {
      currentState: string
      winRatePct: number
      profitFactor: number
      maxDrawdownPct: number
      netPnl: number
      pnlSeries: { step: string; netPnl: number }[]
    }
  >
}

export interface HistoricalDataInventoryRow {
  id: string
  instrument: ResearchInstrument
  pair: string
  timeframe: ResearchTimeframe
  coverage: string
  source: string
  recordCount: number
  missingPct: number
  qualityStatus: 'Verified (Demo)' | 'Minor Gaps (Demo)'
}
