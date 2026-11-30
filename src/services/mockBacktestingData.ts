import type {
  BacktestConfig,
  BacktestReport,
  BacktestTimeframe,
  RiskProfileName,
} from '../types/backtesting'
import { DEMO_STRATEGIES_CATALOG } from './mockStrategiesData'

export const BACKTEST_TIMEFRAMES: BacktestTimeframe[] = [
  '1m',
  '5m',
  '15m',
  '1h',
  '4h',
  '1D',
]

export const RISK_PROFILE_PRESETS: Record<
  Exclude<RiskProfileName, 'Custom'>,
  {
    leverage: number
    riskPerTradePct: number
    dailyLossLimitPct: number
    maxDrawdownLimitPct: number
    summary: string
  }
> = {
  Conservative: {
    leverage: 1.0,
    riskPerTradePct: 0.5,
    dailyLossLimitPct: 1.0,
    maxDrawdownLimitPct: 4.0,
    summary: 'Low leverage, strict daily cap, capital preservation focus.',
  },
  Balanced: {
    leverage: 2.0,
    riskPerTradePct: 1.0,
    dailyLossLimitPct: 2.0,
    maxDrawdownLimitPct: 8.0,
    summary: 'Moderate leverage and balanced risk-adjusted sizing.',
  },
  Aggressive: {
    leverage: 3.5,
    riskPerTradePct: 2.0,
    dailyLossLimitPct: 4.0,
    maxDrawdownLimitPct: 15.0,
    summary: 'Higher leverage and wider drawdown tolerance.',
  },
}

export const INITIAL_BACKTEST_CONFIG: BacktestConfig = {
  strategyId: DEMO_STRATEGIES_CATALOG[0].id,
  strategyLabel: DEMO_STRATEGIES_CATALOG[0].name,
  version: DEMO_STRATEGIES_CATALOG[0].version,
  instrument: 'BTC',
  direction: 'Both',
  timeframe: '1h',
  startDate: '2025-06-01',
  endDate: '2026-11-28',
  initialCapital: 50000,
  riskProfile: 'Balanced',
  leverage: 2.0,
  riskPerTradePct: 1.0,
  dailyLossLimitPct: 2.0,
  maxDrawdownLimitPct: 8.0,
  tradingFeeBps: 5,
  slippageBps: 4,
  fundingCostBpsPerDay: 2.5,
}

export function collectConfigWarnings(config: BacktestConfig): string[] {
  const warnings: string[] = [
    'SIMULATED DEMO DATA: Results are deterministically generated in the browser and do not reflect real historical execution.',
  ]

  if (config.leverage > 3) {
    warnings.push(
      `Elevated leverage (${config.leverage}x) increases simulated liquidation sensitivity during volatile spikes.`,
    )
  }
  if (config.riskPerTradePct > 1.5) {
    warnings.push(
      `Risk per trade (${config.riskPerTradePct}%) exceeds recommended 1.5% beginner threshold.`,
    )
  }
  if (config.timeframe === '1m' || config.timeframe === '5m') {
    warnings.push(
      `High-frequency ${config.timeframe} timeframe incurs substantial simulated fee and slippage drag.`,
    )
  }
  if (config.dailyLossLimitPct > config.maxDrawdownLimitPct * 0.5) {
    warnings.push(
      'Daily loss limit is large relative to maximum drawdown limit; consider tightening daily stop.',
    )
  }
  if (config.startDate >= config.endDate) {
    warnings.push('End date must be after start date before running simulation.')
  }
  if (config.initialCapital <= 0) {
    warnings.push('Initial capital must be greater than $0.')
  }

  return warnings
}

export function generateSimulatedBacktestReport(
  config: BacktestConfig,
  status: 'Completed' | 'Failed' | 'Cancelled' = 'Completed',
  failureReason?: string,
): BacktestReport {
  const executedAt = new Date().toISOString().replace('T', ' ').slice(0, 16)
  const warnings = collectConfigWarnings(config)

  if (status !== 'Completed') {
    return {
      id: `bt-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
      config: { ...config },
      executedAt,
      status,
      failureReason:
        failureReason ??
        (status === 'Cancelled'
          ? 'Simulation run cancelled by user in UI.'
          : 'Simulation halted due to invalid configuration parameters.'),
      grossPnl: 0,
      totalFees: 0,
      fundingCosts: 0,
      slippageCosts: 0,
      netPnl: 0,
      netReturnPct: 0,
      profitFactor: 0,
      winRatePct: 0,
      maxDrawdownPct: 0,
      sharpeRatio: 0,
      avgWinUsd: 0,
      avgLossUsd: 0,
      numberOfTrades: 0,
      payoffRatio: 0,
      curve: [
        { date: 'Start', netPnl: 0, drawdownPct: 0 },
        { date: 'End', netPnl: 0, drawdownPct: 0 },
      ],
      monthlyPerformance: [],
      riskProfileComparison: [
        { profile: 'Conservative', netPnl: 0, maxDrawdownPct: 0, sharpe: 0, returnPct: 0 },
        { profile: 'Balanced', netPnl: 0, maxDrawdownPct: 0, sharpe: 0, returnPct: 0 },
        { profile: 'Aggressive', netPnl: 0, maxDrawdownPct: 0, sharpe: 0, returnPct: 0 },
      ],
      trades: [],
      longShortAnalysis: [],
      instrumentPerformance: [],
      winLossStats: {
        winningTrades: 0,
        losingTrades: 0,
        largestWinUsd: 0,
        largestLossUsd: 0,
        avgWinUsd: 0,
        avgLossUsd: 0,
        maxConsecutiveWins: 0,
        maxConsecutiveLosses: 0,
        payoffRatio: 0,
      },
      outOfSample: {
        inSampleNetPnl: 0,
        outOfSampleNetPnl: 0,
        inSampleSharpe: 0,
        outOfSampleSharpe: 0,
        inSampleWinRatePct: 0,
        outOfSampleWinRatePct: 0,
        inSampleDrawdownPct: 0,
        outOfSampleDrawdownPct: 0,
      },
      walkForward: [],
      warnings,
    }
  }

  const startMs = Date.parse(`${config.startDate}T00:00:00Z`)
  const endMs = Date.parse(`${config.endDate}T00:00:00Z`)
  const rangeDays =
    Number.isFinite(startMs) && Number.isFinite(endMs) && endMs > startMs
      ? Math.max(1, Math.min(1825, Math.round((endMs - startMs) / 86400000)))
      : 180
  const rangeFactor = rangeDays / 180

  const assetFactor =
    config.instrument === 'BTC' ? 1.18 : config.instrument === 'ETH' ? 1.04 : 0.78
  const tfTradesBase =
    config.timeframe === '1m'
      ? 520
      : config.timeframe === '5m'
        ? 380
        : config.timeframe === '15m'
          ? 240
          : config.timeframe === '1h'
            ? 165
            : config.timeframe === '4h'
              ? 92
              : 48

  const dirFactor = config.direction === 'Both' ? 1 : 0.62
  const numberOfTrades = Math.max(4, Math.round(tfTradesBase * dirFactor * rangeFactor))
  const scale = (config.initialCapital / 50000) * Math.min(3.5, config.leverage * 0.75) * assetFactor

  const grossPnl = Number((14200 * scale * rangeFactor).toFixed(2))
  const totalFees = Number(
    (numberOfTrades * (config.tradingFeeBps / 10000) * config.initialCapital * 0.32).toFixed(2),
  )
  const slippageCosts = Number(
    (numberOfTrades * (config.slippageBps / 10000) * config.initialCapital * 0.24).toFixed(2),
  )
  const fundingCosts = Number(
    (420 * (config.fundingCostBpsPerDay / 2.5) * Math.max(0.5, scale * 0.6) * rangeFactor).toFixed(2),
  )

  const netPnl = Number(
    (grossPnl - totalFees - slippageCosts - fundingCosts).toFixed(2),
  )
  const netReturnPct = Number(
    ((netPnl / Math.max(1, config.initialCapital)) * 100).toFixed(2),
  )

  const winRatePct = Number(
    Math.min(
      68.5,
      Math.max(46.0, 58.2 + (config.instrument === 'PAXG' ? 4.2 : 0) - (config.timeframe === '1m' ? 6.5 : 0)),
    ).toFixed(1),
  )

  const maxDrawdownPct = Number(
    (-Math.min(
      config.maxDrawdownLimitPct,
      3.8 + config.leverage * 1.35 + (config.instrument === 'ETH' ? 1.2 : 0),
    )).toFixed(2),
  )

  const profitFactor = Number(
    Math.max(0.88, Math.min(2.45, 1.72 + (netPnl > 0 ? 0.24 : -0.45) - config.slippageBps * 0.02)).toFixed(2),
  )
  const sharpeRatio = Number(
    Math.max(0.45, Math.min(2.6, 1.95 - config.leverage * 0.08 + (config.instrument === 'PAXG' ? 0.25 : 0))).toFixed(2),
  )

  const winningTrades = Math.round(numberOfTrades * (winRatePct / 100))
  const losingTrades = Math.max(1, numberOfTrades - winningTrades)
  const avgWinUsd = Number((Math.max(85, (grossPnl * 0.72) / Math.max(1, winningTrades))).toFixed(2))
  const avgLossUsd = Number((-Math.max(55, (grossPnl * 0.28 + totalFees) / Math.max(1, losingTrades))).toFixed(2))
  const payoffRatio = Number((avgWinUsd / Math.abs(avgLossUsd)).toFixed(2))

  const curveWeights =
    netPnl >= 0
      ? [
          { date: 'M1', w: 0.06, dd: -0.9 },
          { date: 'M2', w: 0.14, dd: -1.4 },
          { date: 'M3', w: 0.22, dd: -2.1 },
          { date: 'M4', w: 0.19, dd: maxDrawdownPct * 0.72 },
          { date: 'M5', w: 0.34, dd: -1.8 },
          { date: 'M6', w: 0.46, dd: -2.4 },
          { date: 'M7', w: 0.42, dd: maxDrawdownPct },
          { date: 'M8', w: 0.59, dd: -2.0 },
          { date: 'M9', w: 0.71, dd: -1.5 },
          { date: 'M10', w: 0.84, dd: -1.9 },
          { date: 'M11', w: 0.92, dd: -1.1 },
          { date: 'M12', w: 1.0, dd: -0.6 },
        ]
      : [
          { date: 'M1', w: 0.08, dd: maxDrawdownPct * 0.12 },
          { date: 'M2', w: 0.18, dd: maxDrawdownPct * 0.22 },
          { date: 'M3', w: 0.26, dd: maxDrawdownPct * 0.31 },
          { date: 'M4', w: 0.34, dd: maxDrawdownPct * 0.4 },
          { date: 'M5', w: 0.44, dd: maxDrawdownPct * 0.49 },
          { date: 'M6', w: 0.53, dd: maxDrawdownPct * 0.58 },
          { date: 'M7', w: 0.62, dd: maxDrawdownPct * 0.68 },
          { date: 'M8', w: 0.71, dd: maxDrawdownPct * 0.76 },
          { date: 'M9', w: 0.79, dd: maxDrawdownPct * 0.84 },
          { date: 'M10', w: 0.87, dd: maxDrawdownPct * 0.91 },
          { date: 'M11', w: 0.94, dd: maxDrawdownPct * 0.96 },
          { date: 'M12', w: 1.0, dd: maxDrawdownPct },
        ]

  const curve = curveWeights.map((pt) => ({
    date: pt.date,
    netPnl: Number((netPnl * pt.w).toFixed(2)),
    drawdownPct: Number(pt.dd.toFixed(2)),
  }))

  const monthlyMultipliers =
    netPnl >= 0
      ? [
          { month: '2026-06', mult: 0.12, dd: -1.6 },
          { month: '2026-07', mult: 0.18, dd: -2.1 },
          { month: '2026-08', mult: -0.06, dd: maxDrawdownPct },
          { month: '2026-09', mult: 0.24, dd: -1.9 },
          { month: '2026-10', mult: 0.23, dd: -1.4 },
          { month: '2026-11', mult: 0.29, dd: -0.8 },
        ]
      : [
          { month: '2026-06', mult: 0.14, dd: maxDrawdownPct * 0.35 },
          { month: '2026-07', mult: 0.16, dd: maxDrawdownPct * 0.5 },
          { month: '2026-08', mult: 0.24, dd: maxDrawdownPct },
          { month: '2026-09', mult: 0.12, dd: maxDrawdownPct * 0.7 },
          { month: '2026-10', mult: 0.19, dd: maxDrawdownPct * 0.85 },
          { month: '2026-11', mult: 0.15, dd: maxDrawdownPct * 0.95 },
        ]

  const monthlyPerformance = monthlyMultipliers.map((m) => {
    const mNet = Number((netPnl * m.mult).toFixed(2))
    const mCosts = Number(((totalFees + slippageCosts + fundingCosts) / 6).toFixed(2))
    return {
      month: m.month,
      trades: Math.max(1, Math.round(numberOfTrades / 6)),
      winRatePct: mNet >= 0 ? winRatePct : Number((winRatePct - 9.5).toFixed(1)),
      grossPnl: Number((mNet + mCosts).toFixed(2)),
      costs: mCosts,
      netPnl: mNet,
      maxDrawdownPct: Number(m.dd.toFixed(2)),
    }
  })

  const netMultMap: Record<BacktestConfig['riskProfile'], number> = {
    Conservative: 0.58,
    Balanced: 1.0,
    Aggressive: 1.46,
    Custom: 1.0,
  }
  const ddMultMap: Record<BacktestConfig['riskProfile'], number> = {
    Conservative: 0.48,
    Balanced: 1.0,
    Aggressive: 1.85,
    Custom: 1.0,
  }
  const activeNetMult = netMultMap[config.riskProfile]
  const activeDdMult = ddMultMap[config.riskProfile]
  const baseBalancedNet = netPnl / activeNetMult
  const baseBalancedRet = netReturnPct / activeNetMult
  const baseBalancedDd = maxDrawdownPct / activeDdMult

  const riskProfileComparison: BacktestReport['riskProfileComparison'] = [
    {
      profile: 'Conservative',
      netPnl: Number((baseBalancedNet * 0.58).toFixed(2)),
      maxDrawdownPct: Number((baseBalancedDd * 0.48).toFixed(2)),
      sharpe: Number(
        (
          config.riskProfile === 'Conservative'
            ? sharpeRatio
            : sharpeRatio + 0.22
        ).toFixed(2),
      ),
      returnPct: Number((baseBalancedRet * 0.58).toFixed(2)),
    },
    {
      profile: 'Balanced',
      netPnl: Number(baseBalancedNet.toFixed(2)),
      maxDrawdownPct: Number(baseBalancedDd.toFixed(2)),
      sharpe: sharpeRatio,
      returnPct: Number(baseBalancedRet.toFixed(2)),
    },
    {
      profile: 'Aggressive',
      netPnl: Number((baseBalancedNet * 1.46).toFixed(2)),
      maxDrawdownPct: Number((baseBalancedDd * 1.85).toFixed(2)),
      sharpe: Number(
        Math.max(
          0.6,
          config.riskProfile === 'Aggressive' ? sharpeRatio : sharpeRatio - 0.34,
        ).toFixed(2),
      ),
      returnPct: Number((baseBalancedRet * 1.46).toFixed(2)),
    },
  ]

  const basePrice =
    config.instrument === 'BTC' ? 91200 : config.instrument === 'ETH' ? 3140 : 2680
  const sizeLabel =
    config.instrument === 'BTC'
      ? '0.25 BTC'
      : config.instrument === 'ETH'
        ? '3.40 ETH'
        : '2.20 PAXG'

  const tradeSide1 = config.direction === 'Short' ? ('SHORT' as const) : ('LONG' as const)
  const tradeSide2 = config.direction === 'Long' ? ('LONG' as const) : ('SHORT' as const)
  const perTradeFee = Number((totalFees / Math.max(1, numberOfTrades)).toFixed(2))

  const trades = [
    {
      id: 'bt-trd-1',
      timestamp: '2026-11-28 14:00',
      side: tradeSide1,
      entryPrice: tradeSide1 === 'LONG' ? basePrice - 420 : basePrice + 420,
      exitPrice: tradeSide1 === 'LONG' ? basePrice + 280 : basePrice - 280,
      size: sizeLabel,
      feesUsd: perTradeFee,
      netPnl: Number((avgWinUsd * 1.35).toFixed(2)),
    },
    {
      id: 'bt-trd-2',
      timestamp: '2026-11-26 09:00',
      side: tradeSide2,
      entryPrice: tradeSide2 === 'SHORT' ? basePrice + 310 : basePrice - 310,
      exitPrice: tradeSide2 === 'SHORT' ? basePrice + 45 : basePrice - 45,
      size: sizeLabel,
      feesUsd: perTradeFee,
      netPnl: Number((avgWinUsd * 0.92).toFixed(2)),
    },
    {
      id: 'bt-trd-3',
      timestamp: '2026-11-23 18:00',
      side: tradeSide1,
      entryPrice: tradeSide1 === 'LONG' ? basePrice + 150 : basePrice - 150,
      exitPrice: tradeSide1 === 'LONG' ? basePrice - 180 : basePrice + 180,
      size: sizeLabel,
      feesUsd: perTradeFee,
      netPnl: avgLossUsd,
    },
    {
      id: 'bt-trd-4',
      timestamp: '2026-11-20 04:00',
      side: tradeSide2,
      entryPrice: tradeSide2 === 'SHORT' ? basePrice - 110 : basePrice - 540,
      exitPrice: tradeSide2 === 'SHORT' ? basePrice - 540 : basePrice - 110,
      size: sizeLabel,
      feesUsd: perTradeFee,
      netPnl: Number((avgWinUsd * 1.18).toFixed(2)),
    },
  ]

  const longShare = config.direction === 'Long' ? 1 : config.direction === 'Short' ? 0 : 0.56
  const shortShare = 1 - longShare

  const longShortAnalysis: BacktestReport['longShortAnalysis'] = [
    {
      side: 'Long',
      trades: Math.round(numberOfTrades * longShare),
      winRatePct: longShare > 0 ? Number((winRatePct + 1.8).toFixed(1)) : 0,
      profitFactor: longShare > 0 ? Number((profitFactor + 0.11).toFixed(2)) : 0,
      avgPnlUsd: longShare > 0 ? Number(((netPnl * longShare) / Math.max(1, Math.round(numberOfTrades * longShare))).toFixed(2)) : 0,
      netPnlUsd: Number((netPnl * longShare).toFixed(2)),
    },
    {
      side: 'Short',
      trades: Math.round(numberOfTrades * shortShare),
      winRatePct: shortShare > 0 ? Number((winRatePct - 2.1).toFixed(1)) : 0,
      profitFactor: shortShare > 0 ? Number(Math.max(0.8, profitFactor - 0.14).toFixed(2)) : 0,
      avgPnlUsd: shortShare > 0 ? Number(((netPnl * shortShare) / Math.max(1, Math.round(numberOfTrades * shortShare))).toFixed(2)) : 0,
      netPnlUsd: Number((netPnl * shortShare).toFixed(2)),
    },
  ]

  const instrumentPerformance: BacktestReport['instrumentPerformance'] = [
    {
      instrument: config.instrument,
      pair: `${config.instrument}-PERP`,
      trades: numberOfTrades,
      winRatePct,
      netPnlUsd: netPnl,
      maxDrawdownPct,
    },
  ]

  const winLossStats = {
    winningTrades,
    losingTrades,
    largestWinUsd: Number((avgWinUsd * 2.85).toFixed(2)),
    largestLossUsd: Number((avgLossUsd * 2.15).toFixed(2)),
    avgWinUsd,
    avgLossUsd,
    maxConsecutiveWins: 6,
    maxConsecutiveLosses: 3,
    payoffRatio,
  }

  const outOfSample = {
    inSampleNetPnl: Number((netPnl * 0.68).toFixed(2)),
    outOfSampleNetPnl: Number((netPnl * 0.32).toFixed(2)),
    inSampleSharpe: Number((sharpeRatio + 0.14).toFixed(2)),
    outOfSampleSharpe: Number(Math.max(0.5, sharpeRatio - 0.18).toFixed(2)),
    inSampleWinRatePct: Number((winRatePct + 1.4).toFixed(1)),
    outOfSampleWinRatePct: Number((winRatePct - 1.9).toFixed(1)),
    inSampleDrawdownPct: Number((maxDrawdownPct * 0.85).toFixed(2)),
    outOfSampleDrawdownPct: maxDrawdownPct,
  }

  const walkForward: BacktestReport['walkForward'] = [
    {
      id: 'wf-1',
      windowLabel: 'Window 1 (2025 H2)',
      inSamplePf: Number((profitFactor + 0.12).toFixed(2)),
      outOfSamplePf: Number((profitFactor - 0.08).toFixed(2)),
      oosNetPnl: Number((netPnl * 0.22).toFixed(2)),
      status: 'Consistent (Demo)',
    },
    {
      id: 'wf-2',
      windowLabel: 'Window 2 (2026 Q1)',
      inSamplePf: Number((profitFactor + 0.05).toFixed(2)),
      outOfSamplePf: Number((profitFactor - 0.15).toFixed(2)),
      oosNetPnl: Number((netPnl * 0.25).toFixed(2)),
      status: 'Consistent (Demo)',
    },
    {
      id: 'wf-3',
      windowLabel: 'Window 3 (2026 Q2)',
      inSamplePf: Number((profitFactor + 0.18).toFixed(2)),
      outOfSamplePf: Number(Math.max(0.95, profitFactor - 0.38).toFixed(2)),
      oosNetPnl: Number((netPnl * 0.19).toFixed(2)),
      status: profitFactor > 1.5 ? 'Consistent (Demo)' : 'Degraded (Demo)',
    },
    {
      id: 'wf-4',
      windowLabel: 'Window 4 (2026 Q3-Q4)',
      inSamplePf: profitFactor,
      outOfSamplePf: Number((profitFactor - 0.04).toFixed(2)),
      oosNetPnl: Number((netPnl * 0.34).toFixed(2)),
      status: 'Consistent (Demo)',
    },
  ]

  return {
    id: `bt-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    config: { ...config },
    executedAt,
    status: 'Completed',
    grossPnl,
    totalFees,
    fundingCosts,
    slippageCosts,
    netPnl,
    netReturnPct,
    profitFactor,
    winRatePct,
    maxDrawdownPct,
    sharpeRatio,
    avgWinUsd,
    avgLossUsd,
    numberOfTrades,
    payoffRatio,
    curve,
    monthlyPerformance,
    riskProfileComparison,
    trades,
    longShortAnalysis,
    instrumentPerformance,
    winLossStats,
    outOfSample,
    walkForward,
    warnings,
  }
}

export const INITIAL_BACKTEST_HISTORY: BacktestReport[] = [
  {
    ...generateSimulatedBacktestReport(INITIAL_BACKTEST_CONFIG, 'Completed'),
    id: 'bt-hist-1',
    executedAt: '2026-11-28 19:20',
  },
  {
    ...generateSimulatedBacktestReport(
      {
        ...INITIAL_BACKTEST_CONFIG,
        strategyId: DEMO_STRATEGIES_CATALOG[1].id,
        strategyLabel: DEMO_STRATEGIES_CATALOG[1].name,
        version: DEMO_STRATEGIES_CATALOG[1].version,
        instrument: 'ETH',
        timeframe: '15m',
        riskProfile: 'Aggressive',
        leverage: 3.5,
        riskPerTradePct: 2.0,
        dailyLossLimitPct: 4.0,
        maxDrawdownLimitPct: 15.0,
      },
      'Completed',
    ),
    id: 'bt-hist-2',
    executedAt: '2026-11-27 16:05',
  },
  {
    ...generateSimulatedBacktestReport(
      {
        ...INITIAL_BACKTEST_CONFIG,
        strategyId: DEMO_STRATEGIES_CATALOG[2].id,
        strategyLabel: DEMO_STRATEGIES_CATALOG[2].name,
        version: DEMO_STRATEGIES_CATALOG[2].version,
        instrument: 'PAXG',
        direction: 'Long',
        timeframe: '4h',
        riskProfile: 'Conservative',
        leverage: 1.0,
        riskPerTradePct: 0.5,
        dailyLossLimitPct: 1.0,
        maxDrawdownLimitPct: 4.0,
      },
      'Completed',
    ),
    id: 'bt-hist-3',
    executedAt: '2026-11-25 11:40',
  },
  {
    ...generateSimulatedBacktestReport(
      {
        ...INITIAL_BACKTEST_CONFIG,
        strategyId: DEMO_STRATEGIES_CATALOG[4].id,
        strategyLabel: DEMO_STRATEGIES_CATALOG[4].name,
        version: DEMO_STRATEGIES_CATALOG[4].version,
        instrument: 'ETH',
        timeframe: '5m',
      },
      'Cancelled',
      'Simulation cancelled by user before completion.',
    ),
    id: 'bt-hist-4',
    executedAt: '2026-11-24 09:15',
  },
  {
    ...generateSimulatedBacktestReport(
      {
        ...INITIAL_BACKTEST_CONFIG,
        startDate: '2026-11-28',
        endDate: '2026-11-01',
      },
      'Failed',
      'Invalid date range: end date precedes start date.',
    ),
    id: 'bt-hist-5',
    executedAt: '2026-11-22 14:50',
  },
]
