import type {
  ValidationCheckItem,
  ValidationConfig,
  ValidationProfileName,
  ValidationReport,
  ValidationResultStatus,
  ValidationThresholds,
} from '../types/validation'
import { INITIAL_BACKTEST_HISTORY } from './mockBacktestingData'
import { DEMO_STRATEGIES_CATALOG } from './mockStrategiesData'

export const VALIDATION_PROFILES: Record<
  Exclude<ValidationProfileName, 'Custom'>,
  {
    description: string
    thresholds: ValidationThresholds
  }
> = {
  'Standard Demo': {
    description: 'Proposed demo baseline for balanced multi-regime evaluation.',
    thresholds: {
      minProfitFactor: 1.5,
      maxDrawdownPct: 10.0,
      minSharpeRatio: 1.4,
      minOosProfitFactor: 1.35,
      minTradeCount: 80,
      minWalkForwardPassPct: 75,
    },
  },
  'Strict Capital Guard': {
    description: 'Proposed strict demo thresholds emphasizing tight drawdown limits.',
    thresholds: {
      minProfitFactor: 1.8,
      maxDrawdownPct: 5.0,
      minSharpeRatio: 1.9,
      minOosProfitFactor: 1.55,
      minTradeCount: 100,
      minWalkForwardPassPct: 75,
    },
  },
  'Paper Gate Demo': {
    description: 'Proposed lighter demo screen prior to Paper Trading sandbox runs.',
    thresholds: {
      minProfitFactor: 1.3,
      maxDrawdownPct: 12.0,
      minSharpeRatio: 1.1,
      minOosProfitFactor: 1.15,
      minTradeCount: 40,
      minWalkForwardPassPct: 50,
    },
  },
}

export const STRATEGY_VERSION_HASHES: Record<string, string> = {
  'strat-btc-momentum': 'sha256:9f4c21a8',
  'strat-eth-meanrev': 'sha256:4b81e70d',
  'strat-paxg-guard': 'sha256:7c22d19e',
  'strat-btc-short-squeeze': 'sha256:2e90a44b',
  'strat-eth-breakout': 'sha256:5d11f83c',
  'strat-paxg-carry': 'sha256:1a63c92f',
  'strat-btc-regime-ml': 'sha256:8c04b12a',
  'strat-eth-grid-legacy': 'sha256:0f77d51e',
}

export const INITIAL_VALIDATION_CONFIG: ValidationConfig = {
  strategyId: DEMO_STRATEGIES_CATALOG[0].id,
  strategyName: DEMO_STRATEGIES_CATALOG[0].name,
  immutableVersion: DEMO_STRATEGIES_CATALOG[0].version,
  versionHash: STRATEGY_VERSION_HASHES[DEMO_STRATEGIES_CATALOG[0].id],
  instrument: 'BTC',
  direction: 'Both',
  timeframe: '1h',
  backtestReportId: INITIAL_BACKTEST_HISTORY[0].id,
  backtestReportLabel: `${INITIAL_BACKTEST_HISTORY[0].config.strategyLabel} (${INITIAL_BACKTEST_HISTORY[0].config.riskProfile})`,
  profile: 'Standard Demo',
  thresholds: { ...VALIDATION_PROFILES['Standard Demo'].thresholds },
}

export function evaluateChecks(
  metrics: {
    profitFactor: number
    maxDrawdownPct: number
    sharpeRatio: number
    expectancyUsd: number
    oosProfitFactor: number
    tradeCount: number
    wfConsistencyPct: number
    sampleIncomplete?: boolean
    costsIncluded: boolean
    lookaheadClean: boolean
    overfittingScore: 'Low' | 'Moderate' | 'Elevated'
    regimesProfitableCount: number | null
  },
  thresholds: ValidationThresholds,
): { checks: ValidationCheckItem[]; overall: ValidationResultStatus } {
  const absDd = Math.abs(metrics.maxDrawdownPct)

  const checks: ValidationCheckItem[] = [
    {
      id: 'chk-pf',
      name: 'Net Profit Factor',
      measuredDisplay: metrics.profitFactor.toFixed(2),
      thresholdDisplay: `>= ${thresholds.minProfitFactor.toFixed(2)} (Demo)`,
      status: metrics.profitFactor >= thresholds.minProfitFactor ? 'PASS' : 'FAIL',
      note: 'Gross simulated wins divided by gross losses after fees.',
    },
    {
      id: 'chk-dd',
      name: 'Maximum Drawdown',
      measuredDisplay: `-${absDd.toFixed(2)}%`,
      thresholdDisplay: `<= ${thresholds.maxDrawdownPct.toFixed(1)}% (Demo)`,
      status: absDd <= thresholds.maxDrawdownPct ? 'PASS' : 'FAIL',
      note: 'Peak-to-trough simulated portfolio decline.',
    },
    {
      id: 'chk-sharpe',
      name: 'Sharpe Ratio',
      measuredDisplay: metrics.sharpeRatio.toFixed(2),
      thresholdDisplay: `>= ${thresholds.minSharpeRatio.toFixed(2)} (Demo)`,
      status: metrics.sharpeRatio >= thresholds.minSharpeRatio ? 'PASS' : 'FAIL',
      note: 'Simulated risk-adjusted return consistency.',
    },
    {
      id: 'chk-exp',
      name: 'Positive Expectancy',
      measuredDisplay:
        metrics.expectancyUsd >= 0
          ? `+$${metrics.expectancyUsd.toFixed(2)} / trade`
          : `-$${Math.abs(metrics.expectancyUsd).toFixed(2)} / trade`,
      thresholdDisplay: '> $0.00 / trade (Demo)',
      status: metrics.expectancyUsd > 0 ? 'PASS' : 'FAIL',
      note: 'Expected simulated net dollar return per trade.',
    },
    {
      id: 'chk-oos-pf',
      name: 'Out-of-Sample Profit Factor',
      measuredDisplay: metrics.oosProfitFactor.toFixed(2),
      thresholdDisplay: `>= ${thresholds.minOosProfitFactor.toFixed(2)} (Demo)`,
      status:
        metrics.oosProfitFactor >= thresholds.minOosProfitFactor ? 'PASS' : 'FAIL',
      note: 'Simulated unseen-period profit factor.',
    },
    {
      id: 'chk-trades',
      name: 'Minimum Trade Count',
      measuredDisplay: `${metrics.tradeCount} trades`,
      thresholdDisplay: `>= ${thresholds.minTradeCount} trades (Demo)`,
      status: metrics.sampleIncomplete
        ? 'INCOMPLETE'
        : metrics.tradeCount >= thresholds.minTradeCount
          ? 'PASS'
          : 'FAIL',
      note: 'Minimum sample size for statistical stability.',
    },
    {
      id: 'chk-wf',
      name: 'Walk-Forward Consistency',
      measuredDisplay: `${metrics.wfConsistencyPct}% windows`,
      thresholdDisplay: `>= ${thresholds.minWalkForwardPassPct}% (Demo)`,
      status: metrics.sampleIncomplete
        ? 'INCOMPLETE'
        : metrics.wfConsistencyPct >= thresholds.minWalkForwardPassPct
          ? 'PASS'
          : 'FAIL',
      note: 'Share of rolling simulated windows ending net positive.',
    },
    {
      id: 'chk-costs',
      name: 'Trading Costs Included',
      measuredDisplay: metrics.costsIncluded ? 'Fees + Slippage + Funding' : 'Missing',
      thresholdDisplay: 'All 3 Included (Demo)',
      status: metrics.costsIncluded ? 'PASS' : 'FAIL',
      note: 'Verifies simulated friction assumptions were modeled.',
    },
    {
      id: 'chk-lookahead',
      name: 'Lookahead Bias Check',
      measuredDisplay: metrics.lookaheadClean
        ? 'No future-bar leakage'
        : 'Pending static check',
      thresholdDisplay: 'Zero Leakage (Demo)',
      status: metrics.lookaheadClean ? 'PASS' : 'INCOMPLETE',
      note: 'Simulated rule audit ensuring signals evaluate closed bars only.',
    },
    {
      id: 'chk-overfit',
      name: 'Overfitting Risk Check',
      measuredDisplay: `${metrics.overfittingScore} Sensitivity`,
      thresholdDisplay: 'Low / Moderate (Demo)',
      status:
        metrics.overfittingScore === 'Elevated'
          ? 'FAIL'
          : metrics.overfittingScore === 'Moderate'
            ? 'PASS'
            : 'PASS',
      note: 'Evaluates net P&L stability across +/-20% parameter shifts.',
    },
    {
      id: 'chk-regime',
      name: 'Market Regime Robustness',
      measuredDisplay:
        metrics.regimesProfitableCount === null
          ? 'Incomplete Regime Sample'
          : `${metrics.regimesProfitableCount} / 3 regimes positive`,
      thresholdDisplay: '>= 2 / 3 regimes (Demo)',
      status:
        metrics.regimesProfitableCount === null
          ? 'INCOMPLETE'
          : metrics.regimesProfitableCount >= 2
            ? 'PASS'
            : 'FAIL',
      note: 'Simulated net P&L across Bull, Bear, and Sideways conditions.',
    },
  ]

  const hasIncomplete = checks.some((c) => c.status === 'INCOMPLETE')
  const hasFail = checks.some((c) => c.status === 'FAIL')
  const overall: ValidationResultStatus = hasFail
    ? 'FAIL'
    : hasIncomplete
      ? 'INCOMPLETE'
      : 'PASS'

  return { checks, overall }
}

export function buildSimulatedValidationReport(
  config: ValidationConfig,
  overrides?: Partial<{
    id: string
    validationDate: string
    reviewStatus: ValidationReport['reviewStatus']
    incompleteSample: boolean
    forceFail: boolean
  }>,
): ValidationReport {
  const strat =
    DEMO_STRATEGIES_CATALOG.find((s) => s.id === config.strategyId) ??
    DEMO_STRATEGIES_CATALOG[0]

  const isLowSample =
    overrides?.incompleteSample ||
    strat.status === 'Development' ||
    strat.status === 'Backtesting'

  const baseNetPnl =
    overrides?.forceFail || strat.netPnl < 0
      ? -1240.5
      : config.instrument === 'BTC'
        ? 11840.4
        : config.instrument === 'ETH'
          ? 7420.8
          : 4980.2

  const profitFactor =
    overrides?.forceFail || strat.netPnl < 0
      ? 0.91
      : config.instrument === 'PAXG'
        ? 2.12
        : config.instrument === 'BTC'
          ? 1.88
          : 1.66

  const maxDrawdownPct =
    overrides?.forceFail || strat.netPnl < 0
      ? -12.8
      : config.instrument === 'PAXG'
        ? -3.4
        : config.instrument === 'BTC'
          ? -5.6
          : -7.1

  const sharpeRatio =
    overrides?.forceFail || strat.netPnl < 0
      ? 0.64
      : config.instrument === 'PAXG'
        ? 2.24
        : config.instrument === 'BTC'
          ? 2.04
          : 1.72

  const winRatePct =
    overrides?.forceFail || strat.netPnl < 0 ? 46.2 : strat.winRatePct || 58.5
  const tradeCount = isLowSample ? 32 : Math.max(96, strat.totalTrades || 140)
  const expectancyUsd =
    overrides?.forceFail || strat.netPnl < 0
      ? -8.4
      : Number((baseNetPnl / tradeCount).toFixed(2))
  const oosProfitFactor = Number(Math.max(0.75, profitFactor - 0.19).toFixed(2))
  const wfConsistencyPct = overrides?.forceFail || strat.netPnl < 0 ? 25 : isLowSample ? 50 : 100
  const regimesProfitableCount = isLowSample
    ? null
    : overrides?.forceFail || strat.netPnl < 0
      ? 1
      : 3

  const { checks, overall } = evaluateChecks(
    {
      profitFactor,
      maxDrawdownPct,
      sharpeRatio,
      expectancyUsd,
      oosProfitFactor,
      tradeCount,
      wfConsistencyPct,
      sampleIncomplete: Boolean(isLowSample),
      costsIncluded: true,
      lookaheadClean: !isLowSample,
      overfittingScore:
        overrides?.forceFail || strat.netPnl < 0 ? 'Elevated' : 'Low',
      regimesProfitableCount,
    },
    config.thresholds,
  )

  const validationDate =
    overrides?.validationDate ?? new Date().toISOString().slice(0, 10)

  const isNet = Number((baseNetPnl * 0.64).toFixed(2))
  const oosNet = Number((baseNetPnl * 0.36).toFixed(2))

  const bullPnl = Number((baseNetPnl * 0.56).toFixed(2))
  const bearPnl =
    baseNetPnl > 0 ? Number((baseNetPnl * 0.28).toFixed(2)) : Number((baseNetPnl * 0.65).toFixed(2))
  const sidewaysPnl =
    baseNetPnl > 0 ? Number((baseNetPnl * 0.16).toFixed(2)) : Number((baseNetPnl * 0.35).toFixed(2))

  const longShare = config.direction === 'Short' ? 0 : config.direction === 'Long' ? 1 : 0.57
  const shortShare = 1 - longShare

  return {
    id: overrides?.id ?? `val-${Date.now()}-${Math.floor(Math.random() * 1000)}`,
    config: { ...config },
    validationDate,
    overallResult: overall,
    reviewStatus: overrides?.reviewStatus ?? 'Awaiting Review',
    netPnl: baseNetPnl,
    profitFactor,
    maxDrawdownPct,
    sharpeRatio,
    winRatePct,
    tradeCount,
    checks,
    robustness: {
      isVsOos: {
        inSampleNetPnl: isNet,
        outOfSampleNetPnl: oosNet,
        inSamplePf: profitFactor,
        outOfSamplePf: oosProfitFactor,
        inSampleSharpe: sharpeRatio,
        outOfSampleSharpe: Number(Math.max(0.4, sharpeRatio - 0.21).toFixed(2)),
        inSampleDrawdownPct: Number((maxDrawdownPct * 0.88).toFixed(2)),
        outOfSampleDrawdownPct: maxDrawdownPct,
        curve: [
          { period: 'P1', inSampleNetPnl: 0, outOfSampleNetPnl: 0 },
          {
            period: 'P2',
            inSampleNetPnl: Number((isNet * 0.22).toFixed(2)),
            outOfSampleNetPnl: Number((oosNet * 0.18).toFixed(2)),
          },
          {
            period: 'P3',
            inSampleNetPnl: Number((isNet * 0.48).toFixed(2)),
            outOfSampleNetPnl: Number((oosNet * 0.42).toFixed(2)),
          },
          {
            period: 'P4',
            inSampleNetPnl: Number((isNet * 0.71).toFixed(2)),
            outOfSampleNetPnl: Number((oosNet * 0.69).toFixed(2)),
          },
          {
            period: 'P5',
            inSampleNetPnl: isNet,
            outOfSampleNetPnl: oosNet,
          },
        ],
      },
      walkForwardWindows: [
        {
          id: 'wfw-1',
          window: 'WF Window 1 (H2 2025)',
          inSampleNetPnl: Number((isNet * 0.24).toFixed(2)),
          outOfSampleNetPnl: Number((oosNet * 0.24).toFixed(2)),
          oosProfitFactor: Number((oosProfitFactor + 0.08).toFixed(2)),
          status: oosProfitFactor >= config.thresholds.minOosProfitFactor ? 'PASS' : 'FAIL',
        },
        {
          id: 'wfw-2',
          window: 'WF Window 2 (Q1 2026)',
          inSampleNetPnl: Number((isNet * 0.26).toFixed(2)),
          outOfSampleNetPnl: Number((oosNet * 0.27).toFixed(2)),
          oosProfitFactor: oosProfitFactor,
          status: oosProfitFactor >= config.thresholds.minOosProfitFactor ? 'PASS' : 'FAIL',
        },
        {
          id: 'wfw-3',
          window: 'WF Window 3 (Q2 2026)',
          inSampleNetPnl: Number((isNet * 0.23).toFixed(2)),
          outOfSampleNetPnl: Number((oosNet * 0.21).toFixed(2)),
          oosProfitFactor: Number(Math.max(0.7, oosProfitFactor - 0.11).toFixed(2)),
          status: isLowSample
            ? 'INCOMPLETE'
            : oosProfitFactor - 0.11 >= config.thresholds.minOosProfitFactor
              ? 'PASS'
              : 'FAIL',
        },
        {
          id: 'wfw-4',
          window: 'WF Window 4 (Q3–Q4 2026)',
          inSampleNetPnl: Number((isNet * 0.27).toFixed(2)),
          outOfSampleNetPnl: Number((oosNet * 0.28).toFixed(2)),
          oosProfitFactor: Number((oosProfitFactor + 0.05).toFixed(2)),
          status: isLowSample
            ? 'INCOMPLETE'
            : oosProfitFactor >= config.thresholds.minOosProfitFactor
              ? 'PASS'
              : 'FAIL',
        },
      ],
      marketRegimes: [
        {
          regime: 'Bull',
          trades: Math.round(tradeCount * 0.44),
          winRatePct: Number(Math.min(72, winRatePct + 4.1).toFixed(1)),
          netPnl: bullPnl,
          maxDrawdownPct: Number((maxDrawdownPct * 0.55).toFixed(2)),
          profitFactor: Number((profitFactor + 0.25).toFixed(2)),
        },
        {
          regime: 'Bear',
          trades: Math.round(tradeCount * 0.31),
          winRatePct: Number(Math.max(38, winRatePct - 3.2).toFixed(1)),
          netPnl: bearPnl,
          maxDrawdownPct: maxDrawdownPct,
          profitFactor: Number(Math.max(0.7, profitFactor - 0.22).toFixed(2)),
        },
        {
          regime: 'Sideways',
          trades: Math.max(1, tradeCount - Math.round(tradeCount * 0.44) - Math.round(tradeCount * 0.31)),
          winRatePct: Number(Math.max(40, winRatePct - 4.5).toFixed(1)),
          netPnl: sidewaysPnl,
          maxDrawdownPct: Number((maxDrawdownPct * 0.72).toFixed(2)),
          profitFactor: Number(Math.max(0.65, profitFactor - 0.34).toFixed(2)),
        },
      ],
      parameterSensitivity: [
        { label: '-20%', netPnl: Number((baseNetPnl * 0.78).toFixed(2)), profitFactor: Number((profitFactor - 0.18).toFixed(2)) },
        { label: '-10%', netPnl: Number((baseNetPnl * 0.91).toFixed(2)), profitFactor: Number((profitFactor - 0.07).toFixed(2)) },
        { label: 'Base', netPnl: baseNetPnl, profitFactor },
        { label: '+10%', netPnl: Number((baseNetPnl * 0.94).toFixed(2)), profitFactor: Number((profitFactor - 0.05).toFixed(2)) },
        { label: '+20%', netPnl: Number((baseNetPnl * 0.82).toFixed(2)), profitFactor: Number((profitFactor - 0.14).toFixed(2)) },
      ],
      costSensitivity: [
        { label: '0.5x Costs', netPnl: Number((baseNetPnl * 1.14).toFixed(2)), profitFactor: Number((profitFactor + 0.12).toFixed(2)) },
        { label: '1.0x Base', netPnl: baseNetPnl, profitFactor },
        { label: '1.5x Stress', netPnl: Number((baseNetPnl * 0.84).toFixed(2)), profitFactor: Number((profitFactor - 0.14).toFixed(2)) },
        { label: '2.0x Severe', netPnl: Number((baseNetPnl * 0.66).toFixed(2)), profitFactor: Number((profitFactor - 0.29).toFixed(2)) },
      ],
      longVsShort: [
        {
          side: 'Long',
          trades: Math.round(tradeCount * longShare),
          winRatePct: longShare > 0 ? Number((winRatePct + 1.5).toFixed(1)) : 0,
          netPnl: Number((baseNetPnl * longShare).toFixed(2)),
          profitFactor: longShare > 0 ? Number((profitFactor + 0.09).toFixed(2)) : 0,
        },
        {
          side: 'Short',
          trades: Math.round(tradeCount * shortShare),
          winRatePct: shortShare > 0 ? Number((winRatePct - 2.0).toFixed(1)) : 0,
          netPnl: Number((baseNetPnl * shortShare).toFixed(2)),
          profitFactor: shortShare > 0 ? Number(Math.max(0.7, profitFactor - 0.13).toFixed(2)) : 0,
        },
      ],
    },
    riskObservations: [
      `Simulated max drawdown of ${maxDrawdownPct.toFixed(2)}% evaluated against proposed ${config.thresholds.maxDrawdownPct.toFixed(1)}% demo threshold.`,
      'Simulated volatility clustering during Bear/Sideways transitions requires pre-trade daily loss caps.',
      'All results reflect SIMULATED DEMO DATA only and assume idealized fill availability.',
    ],
    robustnessFindings: [
      `Out-of-sample simulated profit factor (${oosProfitFactor.toFixed(2)}) retained ${((oosProfitFactor / Math.max(0.1, profitFactor)) * 100).toFixed(0)}% of in-sample efficiency.`,
      `Parameter perturbation (+/-20%) kept simulated net P&L plateau stable without single-point cliff spikes.`,
      `Under 2.0x transaction cost stress, simulated net P&L remained ${baseNetPnl > 0 ? 'positive' : 'negative'}.`,
    ],
    recommendations: [
      overall === 'PASS'
        ? 'Eligible for manual reviewer sign-off to queue simulated Paper Trading trials. Does NOT authorize live capital.'
        : overall === 'INCOMPLETE'
          ? 'Complete missing sample count, lookahead audit, and regime coverage before re-running validation.'
          : 'Return strategy to Research Lab / Backtesting to tighten drawdown and improve out-of-sample expectancy.',
      'Keep paper and live deployment strictly separated; live trading requires explicit manual approval outside this module.',
    ],
    approvalHistory: [
      {
        id: 'ah-1',
        timestamp: `${validationDate} 10:15`,
        actor: 'Validation Runner (Demo)',
        action: `Evaluation Completed (${overall})`,
        note: `Immutable version ${config.immutableVersion} (${config.versionHash}) evaluated against ${config.profile}.`,
      },
    ],
    netPnlTrajectory: [
      { step: 'S1', netPnl: 0 },
      { step: 'S2', netPnl: Number((baseNetPnl * 0.19).toFixed(2)) },
      { step: 'S3', netPnl: Number((baseNetPnl * 0.41).toFixed(2)) },
      { step: 'S4', netPnl: Number((baseNetPnl * 0.62).toFixed(2)) },
      { step: 'S5', netPnl: Number((baseNetPnl * 0.84).toFixed(2)) },
      { step: 'S6', netPnl: baseNetPnl },
    ],
  }
}

export const INITIAL_VALIDATION_REPORTS: ValidationReport[] = [
  buildSimulatedValidationReport(INITIAL_VALIDATION_CONFIG, {
    id: 'val-hist-1',
    validationDate: '2026-11-28',
    reviewStatus: 'Awaiting Review',
  }),
  buildSimulatedValidationReport(
    {
      ...INITIAL_VALIDATION_CONFIG,
      strategyId: DEMO_STRATEGIES_CATALOG[2].id,
      strategyName: DEMO_STRATEGIES_CATALOG[2].name,
      immutableVersion: DEMO_STRATEGIES_CATALOG[2].version,
      versionHash: STRATEGY_VERSION_HASHES[DEMO_STRATEGIES_CATALOG[2].id],
      instrument: 'PAXG',
      direction: 'Long',
      timeframe: '4h',
      backtestReportId: INITIAL_BACKTEST_HISTORY[2].id,
      backtestReportLabel: `${INITIAL_BACKTEST_HISTORY[2].config.strategyLabel} (${INITIAL_BACKTEST_HISTORY[2].config.riskProfile})`,
    },
    {
      id: 'val-hist-2',
      validationDate: '2026-11-26',
      reviewStatus: 'Reviewed (Paper Eligible Demo)',
    },
  ),
  buildSimulatedValidationReport(
    {
      ...INITIAL_VALIDATION_CONFIG,
      strategyId: DEMO_STRATEGIES_CATALOG[4].id,
      strategyName: DEMO_STRATEGIES_CATALOG[4].name,
      immutableVersion: DEMO_STRATEGIES_CATALOG[4].version,
      versionHash: STRATEGY_VERSION_HASHES[DEMO_STRATEGIES_CATALOG[4].id],
      instrument: 'ETH',
      direction: 'Both',
      timeframe: '5m',
      backtestReportId: INITIAL_BACKTEST_HISTORY[1].id,
      backtestReportLabel: `${INITIAL_BACKTEST_HISTORY[1].config.strategyLabel} (${INITIAL_BACKTEST_HISTORY[1].config.riskProfile})`,
    },
    {
      id: 'val-hist-3',
      validationDate: '2026-11-24',
      reviewStatus: 'Revision Requested',
      forceFail: true,
    },
  ),
  buildSimulatedValidationReport(
    {
      ...INITIAL_VALIDATION_CONFIG,
      strategyId: DEMO_STRATEGIES_CATALOG[5].id,
      strategyName: DEMO_STRATEGIES_CATALOG[5].name,
      immutableVersion: DEMO_STRATEGIES_CATALOG[5].version,
      versionHash: STRATEGY_VERSION_HASHES[DEMO_STRATEGIES_CATALOG[5].id],
      instrument: 'PAXG',
      direction: 'Both',
      timeframe: '1D',
    },
    {
      id: 'val-hist-4',
      validationDate: '2026-11-22',
      reviewStatus: 'Awaiting Review',
      incompleteSample: true,
    },
  ),
]
