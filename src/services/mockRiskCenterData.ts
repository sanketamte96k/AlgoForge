import type { RiskProfileName } from '../types/backtesting'
import type {
  PositionMarginRow,
  RiskConfigHistoryEntry,
  RiskDailyHistoryPoint,
  RiskPolicyConfig,
  SimulatedRuleEvent,
  StrategyExposureRow,
} from '../types/riskCenter'

export const PROPOSED_DEMO_RISK_DEFAULTS: RiskPolicyConfig = {
  profile: 'Balanced',
  riskPerTradePct: 0.5,
  dailyLossLimitPct: 2.0,
  emergencyLossThresholdPct: 3.0,
  maxDrawdownPct: 8.0,
  maxMarginUtilizationPct: 30.0,
  maxSingleInstrumentPct: 40.0,
  combinedBtcEthPct: 60.0,
  maxLeverage: 2.0,
}

export const RISK_CENTER_PRESETS: Record<
  Exclude<RiskProfileName, 'Custom'>,
  RiskPolicyConfig
> = {
  Conservative: {
    profile: 'Conservative',
    riskPerTradePct: 0.25,
    dailyLossLimitPct: 1.0,
    emergencyLossThresholdPct: 1.5,
    maxDrawdownPct: 4.0,
    maxMarginUtilizationPct: 15.0,
    maxSingleInstrumentPct: 25.0,
    combinedBtcEthPct: 40.0,
    maxLeverage: 1.0,
  },
  Balanced: { ...PROPOSED_DEMO_RISK_DEFAULTS },
  Aggressive: {
    profile: 'Aggressive',
    riskPerTradePct: 1.0,
    dailyLossLimitPct: 3.5,
    emergencyLossThresholdPct: 5.0,
    maxDrawdownPct: 12.0,
    maxMarginUtilizationPct: 45.0,
    maxSingleInstrumentPct: 50.0,
    combinedBtcEthPct: 75.0,
    maxLeverage: 3.0,
  },
}

export const INITIAL_RISK_CONFIG_HISTORY: RiskConfigHistoryEntry[] = [
  {
    id: 'rchg-1',
    timestamp: '2026-11-28 09:30',
    actor: 'Demo Operator',
    previousProfile: 'Conservative',
    newProfile: 'Balanced',
    summary:
      'Applied proposed demo defaults (0.5% risk/trade, 2% daily loss, 3% emergency, 8% max DD, 30% margin, 40% single asset, 60% BTC+ETH).',
  },
  {
    id: 'rchg-2',
    timestamp: '2026-11-24 14:15',
    actor: 'Sandbox Admin (Demo)',
    previousProfile: 'Custom',
    newProfile: 'Conservative',
    summary: 'Locked cross margin disabled and enforced Isolated margin mode (Demo).',
  },
]

export const DEMO_STRATEGY_EXPOSURES: StrategyExposureRow[] = [
  {
    strategyName: 'BTC Trend Momentum v2.4.0',
    pair: 'BTC-PERP',
    mode: 'Paper',
    grossExposureUsd: 38421.6,
    netExposureUsd: 38421.6,
    leverage: 2.0,
    pctOfEquity: 30.7,
  },
  {
    strategyName: 'ETH Mean Reversion v1.8.2',
    pair: 'ETH-PERP',
    mode: 'Paper',
    grossExposureUsd: 20293.0,
    netExposureUsd: -20293.0,
    leverage: 2.0,
    pctOfEquity: 16.2,
  },
  {
    strategyName: 'PAXG Volatility Guard v1.3.1',
    pair: 'PAXG-PERP',
    mode: 'Paper',
    grossExposureUsd: 10728.0,
    netExposureUsd: 10728.0,
    leverage: 1.0,
    pctOfEquity: 8.6,
  },
  {
    strategyName: 'BTC Trend Momentum (Preview)',
    pair: 'BTC-PERP',
    mode: 'Live Preview',
    grossExposureUsd: 16466.4,
    netExposureUsd: 16466.4,
    leverage: 2.0,
    pctOfEquity: 13.2,
  },
]

export const DEMO_POSITION_MARGINS: PositionMarginRow[] = [
  {
    id: 'POS-901',
    pair: 'BTC-PERP',
    direction: 'Long',
    marginMode: 'Isolated (Demo)',
    usedMarginUsd: 19210.8,
    leverage: 2.0,
    simLiquidationDistancePct: 44.2,
    atRisk: false,
  },
  {
    id: 'POS-902',
    pair: 'ETH-PERP',
    direction: 'Short',
    marginMode: 'Isolated (Demo)',
    usedMarginUsd: 10146.5,
    leverage: 2.0,
    simLiquidationDistancePct: 43.8,
    atRisk: false,
  },
  {
    id: 'POS-903',
    pair: 'PAXG-PERP',
    direction: 'Long',
    marginMode: 'Isolated (Demo)',
    usedMarginUsd: 10728.0,
    leverage: 1.0,
    simLiquidationDistancePct: 89.5,
    atRisk: false,
  },
  {
    id: 'POS-906',
    pair: 'BTC-PERP',
    direction: 'Short',
    marginMode: 'Isolated (Demo)',
    usedMarginUsd: 9148.0,
    leverage: 3.5,
    simLiquidationDistancePct: 21.4,
    atRisk: true,
  },
]

export const DEMO_RISK_DAILY_HISTORY: RiskDailyHistoryPoint[] = [
  {
    date: 'Nov 20',
    dailyNetPnl: 640.0,
    dailyNetPnlPct: 0.53,
    cumulativeNetPnl: 640.0,
    portfolioEquity: 120640.0,
    drawdownPct: -0.3,
  },
  {
    date: 'Nov 21',
    dailyNetPnl: -480.0,
    dailyNetPnlPct: -0.4,
    cumulativeNetPnl: 160.0,
    portfolioEquity: 120160.0,
    drawdownPct: -1.1,
  },
  {
    date: 'Nov 22',
    dailyNetPnl: 820.5,
    dailyNetPnlPct: 0.68,
    cumulativeNetPnl: 980.5,
    portfolioEquity: 120980.5,
    drawdownPct: -0.4,
  },
  {
    date: 'Nov 23',
    dailyNetPnl: 510.2,
    dailyNetPnlPct: 0.42,
    cumulativeNetPnl: 1490.7,
    portfolioEquity: 121490.7,
    drawdownPct: -0.2,
  },
  {
    date: 'Nov 24',
    dailyNetPnl: -1120.0,
    dailyNetPnlPct: -0.92,
    cumulativeNetPnl: 370.7,
    portfolioEquity: 120370.7,
    drawdownPct: -1.9,
  },
  {
    date: 'Nov 25',
    dailyNetPnl: 945.0,
    dailyNetPnlPct: 0.78,
    cumulativeNetPnl: 1315.7,
    portfolioEquity: 121315.7,
    drawdownPct: -0.9,
  },
  {
    date: 'Nov 26',
    dailyNetPnl: 625.0,
    dailyNetPnlPct: 0.52,
    cumulativeNetPnl: 1940.7,
    portfolioEquity: 121940.7,
    drawdownPct: -0.5,
  },
  {
    date: 'Nov 27',
    dailyNetPnl: 1180.4,
    dailyNetPnlPct: 0.97,
    cumulativeNetPnl: 3121.1,
    portfolioEquity: 123121.1,
    drawdownPct: -0.2,
  },
  {
    date: 'Nov 28',
    dailyNetPnl: -385.0,
    dailyNetPnlPct: -0.31,
    cumulativeNetPnl: 2736.1,
    portfolioEquity: 124850.4,
    drawdownPct: -0.75,
  },
]

export const INITIAL_RISK_RULE_EVENTS: SimulatedRuleEvent[] = [
  {
    id: 'rrev-1',
    timestamp: '2026-11-28 16:45',
    ruleId: 'market_data_safety',
    ruleName: 'Market Data Safety',
    severity: 'warning',
    actionsExecuted: [
      'Detected offline/stale simulated market data feed.',
      'Blocked automated live entry generation; kept existing simulated stops active.',
    ],
  },
  {
    id: 'rrev-2',
    timestamp: '2026-11-28 15:10',
    ruleId: 'leverage_limit',
    ruleName: 'Leverage Limits',
    severity: 'warning',
    actionsExecuted: [
      'Flagged POS-906 (BTC-PERP @ 3.5x) exceeding configured 2.0x leverage cap.',
      'Warned operator and blocked additional leveraged scaling.',
    ],
  },
]
