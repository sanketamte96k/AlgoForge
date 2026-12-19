export type AccountScope = 'PAPER' | 'LIVE'
export type TradeSide = 'LONG' | 'SHORT'
export type OrderType = 'MARKET' | 'LIMIT' | 'STOP_LIMIT'
export type OrderIntent = 'ENTRY' | 'EXIT' | 'STOP_LOSS' | 'TAKE_PROFIT'
export type OrderStatus =
  | 'CREATED'
  | 'SUBMITTED'
  | 'ACKNOWLEDGED'
  | 'PARTIALLY_FILLED'
  | 'FILLED'
  | 'CANCELLED'
  | 'REJECTED'
  | 'UNKNOWN'
export type PaperSessionStatus = 'RUNNING' | 'PAUSED' | 'STOPPED' | 'HALTED_BY_RISK'
export type PositionStatus = 'OPEN' | 'CLOSED' | 'LIQUIDATED'
export type DailyPnlDayStatus = 'TRADED' | 'NO_TRADES' | 'FUTURE'
export type PortfolioTransactionEntryType =
  | 'DEPOSIT'
  | 'WITHDRAWAL'
  | 'REALIZED_GROSS_PNL'
  | 'FEE'
  | 'FUNDING'
  | 'MARGIN_LOCK'
  | 'MARGIN_RELEASE'
  | 'CORRECTION_REVERSAL'

export interface PortfolioResponse {
  externalUuid: string
  ownerUuid: string
  ownerUsername: string
  accountScope: AccountScope
  exchangeAccountUuid: string | null
  portfolioName: string
  reportingCurrency: string
  active: boolean
  deletionAllowed: boolean
  createdAtUtc: string
  updatedAtUtc: string
}

export interface PortfolioBalanceSummaryResponse {
  portfolioUuid: string
  accountScope: AccountScope
  currency: string
  cashBalance: number | string
  lockedMargin: number | string
  availableBalance: number | string
  marginUtilizationPct: number | string
  realizedNetPnlCumulative: number | string
  unrealizedGrossPnlCurrent: number | string
  totalEquityCurrency: number | string
  ledgerDerivedCashBalance: number | string
  ledgerDerivedLockedMargin: number | string
  ledgerDerivedAvailableBalance: number | string
  ledgerDerivedRealizedNetPnl: number | string
  lastReconciledTxUuid: string | null
  reconciledWithLedger: boolean
  marginAccuracyNote: string | null
  updatedAtUtc: string
}

export interface PortfolioTransactionResponse {
  externalUuid: string
  portfolioUuid: string
  accountScope: AccountScope
  reversalOfTxUuid: string | null
  idempotencyKey: string
  correlationId: string | null
  entryType: PortfolioTransactionEntryType
  reversedEntryType: string | null
  countsTowardTradingPnl: boolean
  settlementCurrency: string
  signedAmountSettlement: number | string
  marginDeltaSettlement: number | string | null
  cashBalanceAfter: number | string
  lockedMarginAfter: number | string
  availableBalanceAfter: number | string
  reportingCurrency: string
  fxRateToReporting: number | string | null
  amountReportingEquiv: number | string | null
  referenceEntityType: string | null
  referenceEntityId: number | null
  occurredAtUtc: string
}

export interface AssetAllocationResponse {
  portfolioUuid: string
  instrumentUuid: string
  instrumentSymbol: string
  reportingCurrency: string
  targetWeightPct: number | string
  allocatedCapitalReporting: number | string
  actualWeightPct: number | string
  computedAtUtc: string
}

export interface PortfolioPositionSummaryResponse {
  externalUuid: string
  accountScope: AccountScope
  instrumentUuid: string
  instrumentSymbol: string
  direction: TradeSide
  status: string
  settlementCurrency: string
  quantity: number | string
  entryPrice: number | string
  markPrice: number | string | null
  leverage: number | string
  grossNotionalExposure: number | string
  realizedGrossPnl: number | string
  unrealizedGrossPnl: number | string
  postedFees: number | string
  postedFundingSigned: number | string
  netPnlCumulative: number | string
  openedAtUtc: string
}

export interface PortfolioExposureSummaryResponse {
  portfolioUuid: string
  accountScope: AccountScope
  positionSource: string
  openPositionCount: number
  totalGrossNotionalExposure: number | string
  totalNetSignedExposure: number | string
  totalRealizedGrossPnl: number | string
  totalUnrealizedGrossPnl: number | string
  totalPostedFees: number | string
  totalPostedFundingSigned: number | string
  marginAccuracyNote: string | null
}

export interface DailyPnlResponse {
  portfolioUuid: string
  accountScope: AccountScope
  pnlDateIst: string
  tradingDayTimezone: string
  windowStartUtc: string
  windowEndExclusiveUtc: string
  settlementCurrency: string
  openingCashBalance: number | string
  closingCashBalance: number | string
  realizedGrossPnl: number | string
  unrealizedGrossSod: number | string
  unrealizedGrossEod: number | string
  unrealizedGrossDelta: number | string
  postedTradingFees: number | string
  postedFundingSigned: number | string
  dailyNetPnl: number | string
  netCapitalFlowsExcluded: number | string
  dayStatus: DailyPnlDayStatus
}

export interface PaperTradingSessionResponse {
  externalUuid: string
  portfolioUuid: string
  strategyVersionUuid: string
  riskConfigurationUuid: string
  sessionStatus: PaperSessionStatus
  leverage: number | string
  riskPerTradePct: number | string
  startedAtUtc: string
  stoppedAtUtc: string | null
  updatedAtUtc: string
}

export interface PaperOrderResponse {
  externalUuid: string
  sessionUuid: string
  portfolioUuid: string
  positionUuid: string | null
  instrumentUuid: string
  instrumentSymbol: string
  clientOrderId: string
  idempotencyKey: string
  correlationId: string | null
  direction: TradeSide
  intent: OrderIntent
  orderType: OrderType
  status: OrderStatus
  ambiguousRecoveryPending: boolean
  quantity: number | string
  filledQuantity: number | string
  remainingQuantity: number | string
  requestedPrice: number | string | null
  simulatedAvgFillPrice: number | string | null
  rejectionReason: string | null
  simulationLabel: string
  createdAtUtc: string
  updatedAtUtc: string
}

export interface PaperOrderFillResponse {
  externalUuid: string
  paperOrderUuid: string
  positionUuid: string | null
  fillSequence: number
  fillQty: number | string
  fillPrice: number | string
  simulatedFee: number | string
  simulatedSlippageBps: number | string | null
  resultingOrderStatus: OrderStatus
  orderRemainingQuantity: number | string
  simulationLabel: string
  filledAtUtc: string
}

export interface PaperPositionResponse {
  externalUuid: string
  sessionUuid: string
  portfolioUuid: string
  strategyVersionUuid: string
  instrumentUuid: string
  instrumentSymbol: string
  direction: TradeSide
  status: PositionStatus
  settlementCurrency: string
  quantity: number | string
  entryPrice: number | string
  markPrice: number | string | null
  exitPrice: number | string | null
  leverage: number | string
  realizedGrossPnl: number | string
  unrealizedGrossPnl: number | string
  postedFees: number | string
  postedFundingSigned: number | string
  analyticalSlippageVsReq: number | string | null
  netPnlCumulative: number | string
  openedAtUtc: string
  closedAtUtc: string | null
}

export interface PaperTradingMetricsResponse {
  portfolioUuid: string
  currency: string
  totalSessions: number
  runningSessions: number
  totalOrders: number
  filledOrders: number
  cancelledOrRejectedOrders: number
  openPositionsCount: number
  closedPositionsCount: number
  cumulativeRealizedGrossPnl: number | string
  cumulativeUnrealizedGrossPnl: number | string
  cumulativeSimulatedFees: number | string
  cumulativeFundingSigned: number | string
  cumulativeNetPnl: number | string
  istDailyNetPnl: number | string
  simulationLabel: string
  computedAtUtc: string
}

export interface PaperReconciliationReportResponse {
  portfolioUuid: string
  currency: string
  balanced: boolean
  checkedOrdersCount: number
  checkedPositionsCount: number
  checkedPaperTxCount: number
  ambiguousOrdersCount: number
  discrepancyNotes: string[]
  reconciledAtUtc: string
}

export type StrategyLifecycleState =
  | 'DEVELOPMENT'
  | 'BACKTESTING'
  | 'VALIDATION'
  | 'PAPER_TRADING'
  | 'MANUAL_APPROVAL_PENDING'
  | 'LIVE_APPROVED'
  | 'LIVE_ACTIVE'
  | 'PAUSED'
  | 'RETIRED'

export type StrategyOrigin = 'NATIVE' | 'EXTERNAL_IMPORT'
export type StrategyCategory =
  | 'TREND_FOLLOWING'
  | 'TREND_PULLBACK'
  | 'BREAKOUT'
  | 'MEAN_REVERSION'
  | 'MOMENTUM'
  | 'CUSTOM'
export type StrategyVerificationStatus =
  | 'UNVERIFIED'
  | 'PENDING_VERIFICATION'
  | 'VERIFIED_REPRODUCED'
  | 'REJECTED'
export type ExternalSourceFormat =
  | 'PINE_SCRIPT'
  | 'PYTHON'
  | 'PSEUDOCODE'
  | 'JSON_SPEC'
  | 'OTHER'
export type StrategyRegistryStage =
  | 'DRAFT'
  | 'REGISTERED'
  | 'BACKTESTING'
  | 'VALIDATION'
  | 'PAPER_TRADING'
  | 'QUALIFICATION_REVIEW'
  | 'QUALIFIED'
  | 'SUSPENDED'
  | 'REJECTED'
  | 'ARCHIVED'

export interface ExternalStrategyMetadataResponse {
  externalUuid: string
  providerName: string
  sourceUrlOrRepo: string
  originalStrategyName: string
  originalVersion: string
  sourceProvenance: string
  rawSourceFormat: ExternalSourceFormat
  rawSourceCode: string | null
  rawSourceSha256: string | null
  claimedReturnPct: number | string | null
  claimedProfitFactor: number | string | null
  claimedMaxDrawdownPct: number | string | null
  claimedWinRatePct: number | string | null
  claimedTimeframe: string | null
  claimedNotes: string | null
  claimedMetadataJson: string | null
  claimTrustLabel: string
  importedAtUtc: string
  updatedAtUtc: string
}

export interface StrategyResponse {
  externalUuid: string
  ownerUuid: string
  ownerUsername: string
  slug: string
  name: string
  description: string | null
  strategyOrigin?: StrategyOrigin
  strategyCategory?: StrategyCategory
  verificationStatus?: StrategyVerificationStatus
  registryStage?: StrategyRegistryStage
  liveExecutionEnabled?: boolean
  currentVersionUuid?: string | null
  currentVersionSemver?: string | null
  currentVersionLifecycleState?: StrategyLifecycleState | null
  proposedInstruments?: string[] | null
  unsupportedProposedInstruments?: string[] | null
  externalMetadata?: ExternalStrategyMetadataResponse | null
  archived: boolean
  archivedAtUtc: string | null
  createdAtUtc: string
  updatedAtUtc: string
}

export interface StrategyParameterResponse {
  paramKey: string
  paramLabel: string
  paramType: string
  paramValue: string
  createdAtUtc: string
  updatedAtUtc: string
}

export interface StrategyVersionResponse {
  externalUuid: string
  strategyUuid: string
  parentVersionUuid: string | null
  createdByUsername: string
  versionSemver: string
  versionNumber: number
  specSha256: string
  dslSpecJson: string
  lifecycleState: StrategyLifecycleState
  registryStage?: StrategyRegistryStage
  liveExecutionEnabled?: boolean
  immutable: boolean
  lockedAtUtc: string | null
  changeSummary: string | null
  parameters: StrategyParameterResponse[]
  createdAtUtc: string
  updatedAtUtc: string
}

export interface NativeStrategyIdentityResponse {
  category: StrategyCategory
  defaultSlug: string
  displayName: string
  description: string
  registered: boolean
  registeredStrategyUuid: string | null
}

export interface VersionHashVerificationResponse {
  strategyUuid: string
  versionUuid: string
  versionSemver: string
  hashVerified: boolean
  storedSpecSha256: string
  recomputedSpecSha256: string
  immutable: boolean
  verifiedAtUtc: string
}

export interface LifecycleTransitionRuleResponse {
  fromState: StrategyLifecycleState
  allowedTargetStates: StrategyLifecycleState[]
  liveExecutionEnabledInState: boolean
}

export interface StrategyLifecycleEventResponse {
  externalUuid: string
  strategyVersionUuid: string
  versionNumber: number
  versionSemver: string
  actorUsername: string
  fromState: string | null
  toState: string
  reason: string
  correlationId: string | null
  occurredAtUtc: string
}

export type AsyncJobStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'

export interface ResearchWorkspaceResponse {
  workspaceUuid: string
  ownerUsername: string
  displayName: string | null
  preferredTimezone: string
  totalExperiments: number
  queuedCount: number
  runningCount: number
  completedCount: number
  failedCount: number
  supportsMultiWorkspace: boolean
  createdAtUtc: string
  updatedAtUtc: string
}

export interface ResearchExperimentResponse {
  externalUuid: string
  workspaceUuid: string
  ownerUsername: string
  instrumentUuid: string
  instrumentSymbol: string
  marketDataSourceUuid: string
  marketDataSourceCode: string
  strategyUuid: string
  strategyVersionUuid: string
  strategyVersionNumber: number
  strategyVersionSemver: string
  strategyVersionSpecSha256: string
  title: string
  timeframe: string
  dateFromUtc: string
  dateToUtc: string
  featureConfigJson: string
  featureConfigSha256: string
  status: AsyncJobStatus
  resultSummaryJson: string | null
  createdAtUtc: string
  updatedAtUtc: string
}

export interface StrategyTimeframeResponse {
  timeframe: string
  tfRole: string
  lookbackBars: number
  createdAtUtc: string
  updatedAtUtc: string
}

export interface StrategyIndicatorResponse {
  indicatorAlias: string
  indicatorCode: string
  timeframe: string
  tfRole: string
  paramsJson: string
  createdAtUtc: string
  updatedAtUtc: string
}

export interface RiskConfigurationResponse {
  externalUuid: string
  profileUuid: string
  profileCode: string
  profileName: string
  ownerUuid: string
  ownerUsername: string
  tradingMode: 'PAPER' | 'LIVE'
  configVersion: number
  active: boolean
  tradingDayTimezone: string
  dailyCutoffLocalTime: string
  riskPerTradePct: number | string
  maxLeverage: number | string
  dynamicLeverageEnabled: boolean
  dailyLossLimitPct: number | string
  emergencyLossLimitPct: number | string
  maxPortfolioDrawdownPct: number | string
  maxMarginUtilizationPct: number | string
  minLiquidationBufferPct: number | string
  correlationThreshold: number | string | null
  maxCorrelatedExposurePct: number | string
  policyDiscrepancies: string[]
  createdAtUtc: string
  updatedAtUtc: string
}

export interface PortfolioRiskStateSummaryResponse {
  portfolioUuid: string
  accountScope: AccountScope
  activeRiskConfigurationUuid: string
  currentEquity: number | string
  peakEquityReference: number | string
  peakEquitySource: string
  drawdownPct: number | string
  dailyNetPnlIst: number | string
  dailyLossPct: number | string
  currentMarginUtilizationPct: number | string
  activeReservedMargin: number | string
  activeReservedNotional: number | string
  activeReservationCount: number
  dailyBlockActive: boolean
  emergencyLockActive: boolean
  correlationCapabilityStatus: string
  correlationCapabilityNote: string | null
  policyDiscrepancies: string[]
  evaluatedAtUtc: string
}

export interface EmergencyStopResponse {
  externalUuid: string
  portfolioUuid: string | null
  scope: 'PORTFOLIO' | 'GLOBAL' | 'STRATEGY'
  triggerSource: 'MANUAL' | 'SYSTEM' | 'DAILY_LOSS' | 'DRAWDOWN'
  active: boolean
  cancelledOrdersCount: number
  reason: string
  triggeredByUsername: string
  resetByUsername: string | null
  triggeredAtUtc: string
  resetAtUtc: string | null
}

export interface RiskEventResponse {
  externalUuid: string
  portfolioUuid: string | null
  riskConfigurationUuid: string | null
  eventCategory: string
  severity: 'INFO' | 'WARNING' | 'CRITICAL'
  actionTaken: string
  correlationId: string | null
  detail: string
  acknowledgedByUsername: string | null
  occurredAtUtc: string
  resolvedAtUtc: string | null
  violations: Array<{
    ruleCode: string
    configuredLimit: string
    observedValue: string
    breachDelta: string
    strategyVersionUuid: string | null
    createdAtUtc: string
  }>
}

export interface SimulationRiskPolicyDefaultsResponse {
  profileCode: string
  profileName: string
  riskPerTradePct: number | string
  maxLeverage: number | string
  dailyLossLimitPct: number | string
  emergencyLossLimitPct: number | string
  maxPortfolioDrawdownPct: number | string
  maxMarginUtilizationPct: number | string
  minLiquidationBufferPct: number | string
  maxCorrelatedExposurePct: number | string
  note?: string
}

export interface AuditLogResponse {
  externalUuid: string
  actorUserExternalUuid: string | null
  actorUsername: string | null
  actorType: string
  eventType: string
  entityType: string
  entityId: string | null
  actionSummary: string
  beforeStateJson: string | null
  afterStateJson: string | null
  correlationId: string | null
  ipAddress: string | null
  occurredAtUtc: string
}

export interface SecurityEventResponse {
  externalUuid: string
  userExternalUuid: string | null
  username: string | null
  sessionExternalUuid: string | null
  securityEventType: string
  severity: string
  outcome: string
  sourceIp: string | null
  detail: string | null
  occurredAtUtc: string
}

export interface ConfigurationChangeLogResponse {
  externalUuid: string
  changedByUserExternalUuid: string | null
  changedByUsername: string | null
  configDomain: string
  targetTable: string
  targetRecordId: number | null
  previousJson: string | null
  newJson: string | null
  changeReason: string
  twoFactorVerified: boolean
  changedAtUtc: string
}

export interface StrategyDeploymentAuditResponse {
  externalUuid: string
  strategyVersionUuid: string
  deploymentRecordUuid: string | null
  actorUserExternalUuid: string | null
  actorUsername: string | null
  auditAction: string
  twoFactorVerified: boolean
  comment: string | null
  occurredAtUtc: string
}

export interface ExchangeConnectionEventResponse {
  id: number
  exchangeExternalUuid: string | null
  exchangeCode: string
  exchangeAccountExternalUuid: string | null
  channelType: string
  connectionState: string
  reasonDetail: string | null
  occurredAtUtc: string
}

export interface SystemEventResponse {
  id: number
  serviceName: string
  eventCode: string
  severity: string
  correlationId: string | null
  payloadJson: string | null
  occurredAtUtc: string
}

export interface ServiceHealthEventResponse {
  id: number
  componentName: string
  healthStatus: 'UP' | 'DEGRADED' | 'DOWN' | 'UNKNOWN'
  latencyMs: number | null
  errorMessage: string | null
  checkedAtUtc: string
}

export type BacktestStatus = 'QUEUED' | 'RUNNING' | 'COMPLETED' | 'FAILED' | 'CANCELLED'
export type BacktestRunMode = 'FULL' | 'IN_SAMPLE' | 'OUT_OF_SAMPLE' | 'WALK_FORWARD'
export type BacktestExecutionTiming = 'NEXT_BAR_OPEN' | 'SIGNAL_BAR_CLOSE'
export type BacktestConflictPolicy = 'CONSERVATIVE_STOP_FIRST'
export type BacktestIncompleteDataPolicy = 'REJECT' | 'MARK_DEGRADED'

export interface FundingRateInput {
  instrument: string
  fundingTimeUtc: string
  fundingRate: number | string
}

export interface CreateBacktestRunRequest {
  strategyVersionUuid: string
  instruments: string[]
  timeframe: string
  startDateUtc: string
  endDateUtc: string
  initialCapital?: number | string
  settlementCurrency?: string
  runMode?: BacktestRunMode
  executionTiming?: BacktestExecutionTiming
  sameBarConflictPolicy?: BacktestConflictPolicy
  incompleteDataPolicy?: BacktestIncompleteDataPolicy
  makerFeeBps?: number | string
  takerFeeBps?: number | string
  slippageBps?: number | string
  includeFunding?: boolean
  feeScheduleAvailable?: boolean
  useMakerEntry?: boolean
  useMakerExit?: boolean
  riskPerTradePct?: number | string
  maxDailyLossPct?: number | string
  emergencyLossPct?: number | string
  maxDrawdownPct?: number | string
  maxMarginUtilizationPct?: number | string
  maxInstrumentExposurePct?: number | string
  maxBtcEthExposurePct?: number | string
  maxLeverage?: number | string
  defaultStopPct?: number | string
  allowPartialFills?: boolean
  idempotencyKey?: string
  autoExecute?: boolean
  fundingRates?: FundingRateInput[]
}

export interface BacktestConfigurationSummary {
  timeframe: string
  instruments: string[]
  startDateUtc: string
  endDateUtc: string
  simulatedStartingEquity: number | string
  settlementCurrency: string
  runMode: BacktestRunMode
  executionTiming: BacktestExecutionTiming
  sameBarConflictPolicy: BacktestConflictPolicy
  incompleteDataPolicy: BacktestIncompleteDataPolicy
  makerFeeBps: number | string
  takerFeeBps: number | string
  slippageBps: number | string
  includeFunding: boolean
  riskPerTradePct: number | string
  maxDailyLossPct: number | string
  emergencyLossPct: number | string
  maxDrawdownPct: number | string
  maxMarginUtilizationPct: number | string
  maxInstrumentExposurePct: number | string
  maxBtcEthExposurePct: number | string
  maxLeverage: number | string
  strategyVersionSemver: string
  strategySpecHash: string
}

export interface BacktestAnalyticsDetail {
  warmupBars?: number | null
  simulationStartIndex?: number | null
  dataQualityFlags?: string[]
  metricNotes?: Record<string, string>
  dailyPnl?: Array<{
    dateIst: string
    netPnl: string | number
    realizedPnl: string | number
    fees: string | number
    slippage: string | number
    funding: string | number
    tradesCount: number
  }>
  reconciliation?: {
    initialCapital: string | number
    finalEquity: string | number
    cashBalance: string | number
    grossPnl: string | number
    totalFees: string | number
    totalSlippage: string | number
    totalFunding: string | number
    netPnl: string | number
    reconciled: boolean
  }
}

export interface BacktestMetricsResponse {
  initialCapital: number | string
  finalEquity: number | string
  grossPnl: number | string
  grossProfit: number | string
  grossLoss: number | string
  totalFees: number | string
  totalFunding: number | string
  totalSlippage: number | string
  netPnl: number | string
  netReturnPct: number | string
  sharpeRatio: number | string | null
  sortinoRatio: number | string | null
  calmarRatio: number | string | null
  profitFactor: number | string | null
  maxDrawdownPct: number | string
  winRatePct: number | string | null
  totalTrades: number
  winningTrades: number
  losingTrades: number
  averageWin: number | string | null
  averageLoss: number | string | null
  payoffRatio: number | string | null
  expectancyPerTrade: number | string | null
  cagrPct: number | string | null
  avgHoldingSeconds: number | null
  analyticsDetail: BacktestAnalyticsDetail | null
}

export interface BacktestRunResponse {
  runUuid: string
  strategyUuid: string
  strategyVersionUuid: string
  strategyName: string
  strategyVersionSemver: string
  strategySpecHash: string
  status: BacktestStatus
  degraded: boolean
  correlationId: string | null
  idempotencyKey: string | null
  errorMessage: string | null
  startedAtUtc: string | null
  completedAtUtc: string | null
  createdAtUtc: string
  updatedAtUtc: string
  configuration: BacktestConfigurationSummary | null
  metrics: BacktestMetricsResponse | null
  analyticalOnly: boolean
}

export interface BacktestTradeResponse {
  tradeSeq: number
  symbol: string
  side: TradeSide
  contractType: string
  settlementCurrency: string
  entryTimeUtc: string
  exitTimeUtc: string
  entryPrice: number | string
  exitPrice: number | string
  quantity: number | string
  grossPnl: number | string
  feeCost: number | string
  fundingCost: number | string
  slippageCost: number | string
  netPnl: number | string
  exitReason: string
}

export interface BacktestEquityPointResponse {
  snapshotTimeUtc: string
  equity: number | string
  cashBalance: number | string
  realizedPnl: number | string
  unrealizedPnl: number | string
  usedMargin: number | string
  availableMargin: number | string
  cumulativeNetPnl: number | string
  drawdownPct: number | string
}

export interface BacktestRiskEventResponse {
  eventTimeUtc: string
  symbol: string | null
  eventType: string
  reasonCode: string
  detail: string
  equityAtEvent: number | string
  dailyLossPct: number | string | null
  drawdownPct: number | string | null
  marginUtilizationPct: number | string | null
}

export interface CreateWalkForwardRequest {
  strategyVersionUuid: string
  instruments: string[]
  timeframe: string
  splitMethod: string
  foldCount: number
  inSampleDays: number
  outOfSampleDays: number
  startDateUtc: string
  initialCapital?: number | string
  makerFeeBps?: number | string
  takerFeeBps?: number | string
  slippageBps?: number | string
  riskPerTradePct?: number | string
  maxLeverage?: number | string
}

export interface WalkForwardFoldResponse {
  foldIndex: number
  backtestRunUuid: string | null
  oosStartUtc: string
  oosEndUtc: string
  oosNetPnl: number | string | null
  oosSharpe: number | string | null
  oosProfitFactor: number | string | null
  oosMaxDrawdownPct: number | string | null
  oosTradesCount: number
  passedFold: boolean
}

export interface WalkForwardRunResponse {
  walkForwardUuid: string
  strategyVersionUuid: string
  splitMethod: string
  foldCount: number
  inSampleDays: number
  outOfSampleDays: number
  stabilityScore: number | string | null
  status: string
  createdAtUtc: string
  folds: WalkForwardFoldResponse[]
}

export interface BacktestVersionComparisonResponse {
  runs: BacktestRunResponse[]
  comparisonNote: string
}

export type QualificationStatus =
  | 'NOT_SUBMITTED'
  | 'PENDING_BACKTEST'
  | 'BACKTEST_FAILED'
  | 'PENDING_OUT_OF_SAMPLE'
  | 'OUT_OF_SAMPLE_FAILED'
  | 'PENDING_WALK_FORWARD'
  | 'WALK_FORWARD_FAILED'
  | 'PENDING_PAPER_TRADING'
  | 'PAPER_TRADING_IN_PROGRESS'
  | 'PAPER_TRADING_FAILED'
  | 'READY_FOR_INDEPENDENT_REVIEW'
  | 'APPROVED_FOR_DEPLOYMENT_REVIEW'
  | 'REJECTED'
  | 'SUSPENDED'
  | 'EXPIRED'

export type QualificationGateStage =
  | 'HISTORICAL_BACKTEST'
  | 'OUT_OF_SAMPLE'
  | 'WALK_FORWARD'
  | 'PAPER_TRADING'
  | 'INDEPENDENT_REVIEW'

export type ApprovalDecision = 'APPROVED' | 'REJECTED' | 'REVOKED'

export interface CreateQualificationRunRequest {
  strategyVersionUuid: string
  backtestRunUuid?: string | null
  oosBacktestRunUuid?: string | null
  walkForwardRunUuid?: string | null
  paperPortfolioUuid?: string | null
  expiresInDays?: number | null
  idempotencyKey?: string | null
}

export interface ReviewQualificationRequest {
  decision: ApprovalDecision
  twoFactorVerified: boolean
  reason: string
}

export interface SuspendQualificationRequest {
  reason: string
}

export interface QualificationGateResponse {
  gateCode: string
  gateName: string
  gateStage: QualificationGateStage
  status: 'PASS' | 'FAIL' | 'PENDING'
  observedValue: string | null
  requiredThreshold: string
  evidenceSource: string | null
  evaluatedAtUtc: string
  detail: string | null
}

export interface ValidationFailureResponse {
  failureCode: string
  severity: 'BLOCKER' | 'WARNING'
  reasonDetail: string
  createdAtUtc: string
}

export interface ValidationEvidenceResponse {
  evidenceType: string
  payloadJson: string
  payloadSha256: string
  createdAtUtc: string
}

export interface ValidationTransitionResponse {
  transitionUuid: string
  fromStatus: QualificationStatus
  toStatus: QualificationStatus
  actorUsername: string
  reason: string
  evidenceHash: string | null
  correlationId: string | null
  transitionedAtUtc: string
}

export interface ValidationApprovalResponse {
  approvalUuid: string
  decision: ApprovalDecision
  twoFactorVerified: boolean
  reviewerUsername: string
  justification: string
  decidedAtUtc: string
}

export interface PaperQualificationProgressResponse {
  requiredDays: number
  actualDays: number
  requiredTrades: number
  actualCompletedTrades: number
  profitFactor: number | string | null
  maxDrawdownPct: number | string | null
  expectancyAfterCosts: number | string | null
  reconciledWithLedger: boolean
  unresolvedRiskViolations: number
  paperPortfolioUuid: string | null
}

export interface StageResultSummaryResponse {
  btProfitFactor: number | string | null
  btMaxDrawdownPct: number | string | null
  btExpectancy: number | string | null
  btTotalTrades: number | null
  oosProfitFactor: number | string | null
  oosMaxDrawdownPct: number | string | null
  oosExpectancy: number | string | null
  oosTotalTrades: number | null
  wfStabilityScore: number | string | null
  wfPassedFolds: number | null
  wfTotalFolds: number | null
  paperProgress: PaperQualificationProgressResponse | null
  eligibleForDeploymentReview: boolean
}

export interface QualificationRunResponse {
  runUuid: string
  strategyUuid: string
  strategyVersionUuid: string
  strategyName: string
  strategyVersionSemver: string
  strategySpecHash: string
  validationStage: 'QUANT_GATE' | 'PAPER_QUALIFICATION' | 'PRE_LIVE_REVIEW'
  overallOutcome: 'PASS' | 'FAIL' | 'INCOMPLETE'
  qualificationStatus: QualificationStatus
  engineVersion: string
  correlationId: string | null
  idempotencyKey: string | null
  backtestRunUuid: string | null
  oosBacktestRunUuid: string | null
  walkForwardRunUuid: string | null
  paperPortfolioUuid: string | null
  evidenceStartUtc: string | null
  evidenceEndUtc: string | null
  expiresAtUtc: string | null
  suspendedAtUtc: string | null
  suspensionReason: string | null
  summaryDetail: string | null
  completedAtUtc: string | null
  createdAtUtc: string
  updatedAtUtc: string
  liveExecutionAuthorized: boolean
  summary: StageResultSummaryResponse | null
  gates: QualificationGateResponse[]
  failures: ValidationFailureResponse[]
  transitions: ValidationTransitionResponse[]
  approvals: ValidationApprovalResponse[]
}

export interface StrategyQualificationStatusResponse {
  strategyUuid: string
  strategyName: string
  liveExecutionAuthorized: boolean
  runs: QualificationRunResponse[]
}

// =========================================================================
// Phase 16.4.3.9 Forward Paper-Trading Operations & Evidence Contracts
// =========================================================================

export type PaperFeedHealthStatus = 'UNKNOWN' | 'HEALTHY' | 'STALE' | 'OUTAGE' | 'INVALID'
export type PaperReconciliationStatus = 'BALANCED' | 'WARNING' | 'DISCREPANCY_BLOCKED'
export type PaperReportType = 'DAILY' | 'SESSION_END'
export type OperationalAlertSeverity = 'INFO' | 'WARNING' | 'HIGH' | 'CRITICAL'
export type OperationalNotificationChannel = 'IN_APP'
export type OperationalDispatchStatus = 'PENDING' | 'DELIVERED' | 'SKIPPED_OPT_OUT' | 'FAILED'

export interface InstrumentFeedHealthItem {
  instrumentSymbol: string
  healthStatus: PaperFeedHealthStatus
  lastExchangeEventUtc: string | null
  lastIngestedUtc: string | null
  lastObservationDelayMs: number | null
  latestBid: number | string | null
  latestAsk: number | string | null
  latestMark: number | string | null
  missingCount: number
  duplicateCount: number
  invalidCount: number
  outOfOrderCount: number
  outageCount: number
  lastOutageUtc: string | null
  lastRecoveredUtc: string | null
  lastErrorDetail: string | null
  stale: boolean
  entryPermitted: boolean
}

export interface MarketDataHealthSummaryResponse {
  overallHealthyForEntries: boolean
  staleThresholdSeconds: number
  safetyBanner: string
  checkedAtUtc: string
  instruments: InstrumentFeedHealthItem[]
}

export interface ExecutionQualityMetricsResponse {
  portfolioUuid: string
  currency: string
  totalOrders: number
  filledOrders: number
  partiallyFilledOrders: number
  rejectedOrders: number
  cancelledOrders: number
  openOrdersCount: number
  avgSignalToOrderLatencyMs: number | null
  avgOrderToFillLatencyMs: number | null
  maxOrderToFillLatencyMs: number | null
  avgSimulatedSlippageBps: number | string
  maxSimulatedSlippageBps: number | string
  totalSlippageCostSettlement: number | string
  partialFillRatioPct: number | string
  rejectionRatePct: number | string
  cancellationRatePct: number | string
  unfilledOpenNotionalExposure: number | string
  simulationLabel: string
  simulationDisclaimer: string
  computedAtUtc: string
}

export interface PaperStrategyRiskSummaryItem {
  strategyUuid: string
  strategyName: string
  strategyVersionUuid: string
  versionSemver: string
  sessionStatus: PaperSessionStatus
  openPositionsCount: number
  grossExposureSettlement: number | string
  realizedNetPnlSettlement: number | string
  unrealizedGrossPnlSettlement: number | string
  netPnlSettlement: number | string
}

export interface PaperPortfolioRiskSummaryResponse {
  portfolioUuid: string
  currency: string
  currentEquity: number | string
  peakEquityReference: number | string
  currentDrawdownPct: number | string
  maxHistoricalDrawdownPct: number | string
  istDailyNetPnl: number | string
  dailyLossPct: number | string
  dailyLossLimitPct: number | string
  emergencyLossLimitPct: number | string
  maxPortfolioDrawdownPct: number | string
  marginUtilizationPct: number | string
  maxMarginUtilizationPct: number | string
  dailyLossLimitReached: boolean
  emergencyLossThresholdReached: boolean
  activeEmergencyStopPresent: boolean
  exposureByInstrument: Record<string, number | string>
  strategyBreakdown: PaperStrategyRiskSummaryItem[]
  evaluatedAtUtc: string
}

export interface PaperOperationalReconciliationRunResponse {
  runUuid: string
  portfolioUuid: string
  reconciliationDateIst: string
  currency: string
  status: PaperReconciliationStatus
  entryBlocked: boolean
  ordersChecked: number
  fillsChecked: number
  positionsChecked: number
  snapshotsChecked: number
  ambiguousOrdersCount: number
  discrepancyCount: number
  discrepancies: string[]
  correlationId: string
  reconciledAtUtc: string
}

export interface PaperDailyPnlRecordResponse {
  pnlDateIst: string
  settlementCurrency: string
  realizedGrossPnl: number | string
  unrealizedGrossDelta: number | string
  postedTradingFees: number | string
  postedFundingSigned: number | string
  netPnl: number | string
  tradesCount: number
  winningTrades: number
  updatedAtUtc: string
}

export interface PaperOperationEvidenceResponse {
  externalUuid: string
  correlationId: string
  portfolioUuid: string | null
  sessionUuid: string | null
  strategyVersionUuid: string | null
  evidenceCategory: string
  sourceRef: string
  eventTimeUtc: string
  payloadJson: string
  payloadSha256: string
  supersedesEvidenceUuid: string | null
  createdAtUtc: string
}

export interface PaperOperationReportResponse {
  externalUuid: string
  reportType: PaperReportType
  portfolioUuid: string
  sessionUuid: string | null
  reportDateIst: string
  correlationId: string
  summaryJson: string
  reportSha256: string
  generatedAtUtc: string
}

export interface PaperEmergencyCloseResponse {
  portfolioUuid: string
  emergencyStopUuid: string
  cancelledPendingOrdersCount: number
  closedPaperPositionsCount: number
  haltedSessionsCount: number
  liveExecutionDisabled: boolean
  summary: string
  executedAtUtc: string
  completed?: boolean
  executionStatus?: string
  executionUuid?: string
  releasedReservationsCount?: number
  failedOperationsCount?: number
  unresolvedOrdersCount?: number
  unresolvedPositionsCount?: number
}

export interface PaperOperationalAlertDispatchResponse {
  externalUuid: string
  notificationUuid: string
  channel: OperationalNotificationChannel
  severity: OperationalAlertSeverity
  dispatchStatus: OperationalDispatchStatus
  correlationId: string
  detail: string
  dispatchedAtUtc: string
}

export interface PaperOperationsOverviewResponse {
  portfolioUuid: string
  currency: string
  liveExecutionDisabled: boolean
  marketDataHealth: MarketDataHealthSummaryResponse
  metrics: PaperTradingMetricsResponse
  executionQuality: ExecutionQualityMetricsResponse
  riskSummary: PaperPortfolioRiskSummaryResponse
  latestReconciliation: PaperOperationalReconciliationRunResponse | null
  activeSessions: PaperTradingSessionResponse[]
  dailyPnlHistory: PaperDailyPnlRecordResponse[]
  recentEvidence: PaperOperationEvidenceResponse[]
  recentReports: PaperOperationReportResponse[]
  recentAlerts: PaperOperationalAlertDispatchResponse[]
  assembledAtUtc: string
}
