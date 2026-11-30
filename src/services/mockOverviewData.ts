import type {
  AssetProfitContributionItem,
  AssetProfitSourceRecord,
  CapitalAllocationItem,
  CumulativePnlPoint,
  DailyPnlCell,
  MetricSummary,
  OpenPositionRow,
  ProfitContributionSummary,
  RecentTradeRow,
  StrategyPerformanceRow,
} from '../types/trading'
import {
  INITIAL_CLOSED_POSITIONS,
  INITIAL_MANAGED_POSITIONS,
} from './mockPositionsData'

export const DEMO_OVERVIEW_METRICS: MetricSummary[] = [
  {
    id: 'equity',
    label: 'Total Portfolio Equity',
    value: '$124,850.40',
    delta: '+4.82% (30d)',
    deltaTone: 'profit',
    sublabel: 'DEMO DATA • Simulated balance',
  },
  {
    id: 'daily-pnl',
    label: "Today's Net P&L",
    value: '+$1,284.65',
    delta: '+1.04%',
    deltaTone: 'profit',
    sublabel: 'DEMO DATA • Unrealized + realized',
  },
  {
    id: 'margin',
    label: 'Available Margin',
    value: '$86,420.00',
    delta: '69.2% free',
    deltaTone: 'neutral',
    sublabel: 'DEMO DATA • $38,430.40 deployed',
  },
  {
    id: 'strategies',
    label: 'Active Strategies',
    value: '4 / 5',
    delta: '1 paused',
    deltaTone: 'neutral',
    sublabel: 'DEMO DATA • Paper sandbox',
  },
]

export const DEMO_CUMULATIVE_PNL: CumulativePnlPoint[] = [
  { date: 'Nov 01', cumulativePnl: 420, equity: 119528 },
  { date: 'Nov 03', cumulativePnl: 890, equity: 119998 },
  { date: 'Nov 05', cumulativePnl: 610, equity: 119718 },
  { date: 'Nov 07', cumulativePnl: 1240, equity: 120348 },
  { date: 'Nov 09', cumulativePnl: 1790, equity: 120898 },
  { date: 'Nov 11', cumulativePnl: 1510, equity: 120618 },
  { date: 'Nov 13', cumulativePnl: 2320, equity: 121428 },
  { date: 'Nov 15', cumulativePnl: 2880, equity: 121988 },
  { date: 'Nov 17', cumulativePnl: 2610, equity: 121718 },
  { date: 'Nov 19', cumulativePnl: 3450, equity: 122558 },
  { date: 'Nov 21', cumulativePnl: 3920, equity: 123028 },
  { date: 'Nov 23', cumulativePnl: 3680, equity: 122788 },
  { date: 'Nov 25', cumulativePnl: 4590, equity: 123698 },
  { date: 'Nov 27', cumulativePnl: 5120, equity: 124228 },
  { date: 'Nov 28', cumulativePnl: 5742, equity: 124850 },
]

export const DEMO_CAPITAL_ALLOCATION: CapitalAllocationItem[] = [
  {
    asset: 'BTC',
    name: 'Bitcoin',
    allocationPct: 48,
    allocatedUsd: 59928.19,
    color: '#9fe870',
  },
  {
    asset: 'ETH',
    name: 'Ethereum',
    allocationPct: 34,
    allocatedUsd: 42449.14,
    color: '#60a5fa',
  },
  {
    asset: 'PAXG',
    name: 'PAX Gold',
    allocationPct: 18,
    allocatedUsd: 22473.07,
    color: '#eab308',
  },
]

const ASSET_META_BY_SYMBOL: Record<
  CapitalAllocationItem['asset'],
  { name: string; color: string }
> = {
  BTC: { name: 'Bitcoin', color: '#9fe870' },
  ETH: { name: 'Ethereum', color: '#60a5fa' },
  PAXG: { name: 'PAX Gold', color: '#eab308' },
}

const ORDERED_ASSETS: readonly CapitalAllocationItem['asset'][] = [
  'BTC',
  'ETH',
  'PAXG',
]

export function deriveAssetProfitContribution(
  records: AssetProfitSourceRecord[],
): ProfitContributionSummary {
  if (!Array.isArray(records) || records.length === 0) {
    return {
      viewKind: 'unavailable',
      items: [],
      pieData: [],
      totalGrossPnl: 0,
      totalFeesAndFundingUsd: 0,
      totalNetProfit: 0,
      percentageBasisNote: 'Unavailable',
      unavailableReason: 'No simulated trade or position P&L records found.',
    }
  }

  const buckets = new Map<
    CapitalAllocationItem['asset'],
    { grossPnl: number; feesAndFundingUsd: number; netProfit: number }
  >()

  for (const asset of ORDERED_ASSETS) {
    buckets.set(asset, { grossPnl: 0, feesAndFundingUsd: 0, netProfit: 0 })
  }

  for (const rec of records) {
    const bucket = buckets.get(rec.instrument)
    if (
      !bucket ||
      !Number.isFinite(rec.grossPnl) ||
      !Number.isFinite(rec.feesAndFundingUsd) ||
      !Number.isFinite(rec.netPnl)
    ) {
      return {
        viewKind: 'unavailable',
        items: [],
        pieData: [],
        totalGrossPnl: 0,
        totalFeesAndFundingUsd: 0,
        totalNetProfit: 0,
        percentageBasisNote: 'Unavailable',
        unavailableReason: 'Simulated per-asset P&L records are incomplete or invalid.',
      }
    }

    // Derive net profit explicitly after fees, funding, and slippage costs.
    const computedNet = rec.grossPnl - rec.feesAndFundingUsd
    bucket.grossPnl += rec.grossPnl
    bucket.feesAndFundingUsd += rec.feesAndFundingUsd
    bucket.netProfit += computedNet
  }

  const rawItems = ORDERED_ASSETS.map((asset) => {
    const b = buckets.get(asset)!
    const meta = ASSET_META_BY_SYMBOL[asset]
    return {
      asset,
      name: meta.name,
      grossPnl: round2(b.grossPnl),
      feesAndFundingUsd: round2(b.feesAndFundingUsd),
      netProfit: round2(b.netProfit),
      color: meta.color,
    }
  })

  const totalGrossPnl = round2(rawItems.reduce((s, r) => s + r.grossPnl, 0))
  const totalFeesAndFundingUsd = round2(
    rawItems.reduce((s, r) => s + r.feesAndFundingUsd, 0),
  )
  const totalNetProfit = round2(rawItems.reduce((s, r) => s + r.netProfit, 0))

  const hasLosses = rawItems.some((item) => item.netProfit < 0)
  const allZero = rawItems.every((item) => item.netProfit === 0)

  if (allZero) {
    const items: AssetProfitContributionItem[] = rawItems.map((item) => ({
      ...item,
      contributionPct: 0,
    }))
    return {
      viewKind: 'zero',
      items,
      pieData: [],
      totalGrossPnl,
      totalFeesAndFundingUsd,
      totalNetProfit: 0,
      percentageBasisNote: 'All assets recorded $0.00 net trading profit after fees & funding.',
    }
  }

  if (hasLosses) {
    const sumAbs = rawItems.reduce((s, i) => s + Math.abs(i.netProfit), 0)
    const denominator = totalNetProfit > 0 ? totalNetProfit : sumAbs
    const items: AssetProfitContributionItem[] = rawItems.map((item) => ({
      ...item,
      contributionPct:
        denominator > 0
          ? Number(((item.netProfit / denominator) * 100).toFixed(1))
          : 0,
    }))
    return {
      viewKind: 'signed_bar',
      items,
      pieData: [],
      totalGrossPnl,
      totalFeesAndFundingUsd,
      totalNetProfit,
      percentageBasisNote:
        totalNetProfit > 0
          ? 'Signed contribution % to net profit (bar view used because losses are present).'
          : 'Signed share of |P&L| movement (net portfolio P&L <= $0; bar view used).',
    }
  }

  const items: AssetProfitContributionItem[] = rawItems.map((item) => ({
    ...item,
    contributionPct:
      totalNetProfit > 0
        ? Number(((item.netProfit / totalNetProfit) * 100).toFixed(1))
        : 0,
  }))

  return {
    viewKind: 'pie',
    items,
    pieData: items.filter((item) => item.netProfit > 0),
    totalGrossPnl,
    totalFeesAndFundingUsd,
    totalNetProfit,
    percentageBasisNote: 'Share of net trading profit after simulated fees & funding.',
  }
}

export const DEMO_PROFIT_SOURCE_RECORDS: AssetProfitSourceRecord[] = [
  ...INITIAL_CLOSED_POSITIONS.map((pos) => ({
    instrument: pos.instrument,
    grossPnl: pos.grossPnl,
    feesAndFundingUsd: pos.totalCosts,
    netPnl: pos.finalNetPnl,
  })),
  ...INITIAL_MANAGED_POSITIONS.map((pos) => ({
    instrument: pos.instrument,
    grossPnl: pos.unrealizedGrossPnl,
    feesAndFundingUsd: pos.feesAndFundingUsd,
    netPnl: pos.unrealizedNetPnl,
  })),
]

export const DEMO_PROFIT_CONTRIBUTION: ProfitContributionSummary =
  deriveAssetProfitContribution(DEMO_PROFIT_SOURCE_RECORDS)

const MONTH_SHORT_NAMES = [
  'Jan',
  'Feb',
  'Mar',
  'Apr',
  'May',
  'Jun',
  'Jul',
  'Aug',
  'Sep',
  'Oct',
  'Nov',
  'Dec',
] as const

export const MONTH_FULL_NAMES = [
  'January',
  'February',
  'March',
  'April',
  'May',
  'June',
  'July',
  'August',
  'September',
  'October',
  'November',
  'December',
] as const

function round2(value: number): number {
  return Math.round(value * 100) / 100
}

function hashSeed(year: number, monthIndex: number, day: number): number {
  let h = (year * 374761393 + (monthIndex + 1) * 668265263 + day * 2147483647) >>> 0
  h = ((h ^ (h >>> 13)) * 1274126177) >>> 0
  return (h ^ (h >>> 16)) >>> 0
}

export function formatIsoDate(year: number, monthIndex: number, day: number): string {
  const mm = String(monthIndex + 1).padStart(2, '0')
  const dd = String(day).padStart(2, '0')
  return `${year}-${mm}-${dd}`
}

export function getDaysInMonth(year: number, monthIndex: number): number {
  return new Date(year, monthIndex + 1, 0).getDate()
}

/**
 * Returns 0 for Monday through 6 for Sunday so calendars render Mon -> Sun.
 */
export function getMondayStartOffset(year: number, monthIndex: number): number {
  return (new Date(year, monthIndex, 1).getDay() + 6) % 7
}

export interface MonthlyHeatmapSummary {
  monthlyNetPnl: number
  profitableDays: number
  losingDays: number
  breakevenDays: number
  noTradeDays: number
  totalTrades: number
  bestDay: DailyPnlCell | null
  worstDay: DailyPnlCell | null
}

export function buildMonthlyDailyPnlCells(
  year: number,
  monthIndex: number,
  todayDate: Date = new Date(),
): DailyPnlCell[] {
  const daysCount = getDaysInMonth(year, monthIndex)
  const todayYear = todayDate.getFullYear()
  const todayMonth = todayDate.getMonth()
  const todayDay = todayDate.getDate()

  const cells: DailyPnlCell[] = []

  for (let day = 1; day <= daysCount; day++) {
    const isoDate = formatIsoDate(year, monthIndex, day)
    const dateLabel = `${MONTH_SHORT_NAMES[monthIndex]} ${String(day).padStart(2, '0')}, ${year}`

    const isFuture =
      year > todayYear ||
      (year === todayYear && monthIndex > todayMonth) ||
      (year === todayYear && monthIndex === todayMonth && day > todayDay)

    if (isFuture) {
      cells.push({
        isoDate,
        dateLabel,
        dayOfMonth: day,
        status: 'future',
        grossPnl: 0,
        tradingFees: 0,
        fundingCosts: 0,
        netPnl: 0,
        trades: 0,
        winningTrades: 0,
        losingTrades: 0,
        winRatePct: null,
      })
      continue
    }

    const weekdaySun0 = new Date(year, monthIndex, day).getDay()
    const h1 = hashSeed(year, monthIndex, day)
    const h2 = hashSeed(year + 17, monthIndex + 3, day * 7)
    const h3 = hashSeed(year + 31, monthIndex + 5, day * 13)

    // Deterministic no-trade days (distinct from $0.00 breakeven trading activity)
    const isNoTradeDay = h1 % 11 === 0 || (weekdaySun0 === 0 && h2 % 3 === 0)
    if (isNoTradeDay) {
      cells.push({
        isoDate,
        dateLabel,
        dayOfMonth: day,
        status: 'no_trades',
        grossPnl: 0,
        tradingFees: 0,
        fundingCosts: 0,
        netPnl: 0,
        trades: 0,
        winningTrades: 0,
        losingTrades: 0,
        winRatePct: null,
      })
      continue
    }

    // Deterministic active breakeven day ($0.00 net P&L with non-zero trade count)
    const isBreakevenDay = day === 14 || h1 % 29 === 0
    if (isBreakevenDay) {
      const trades = 2 + (h2 % 3)
      const winningTrades = Math.floor(trades / 2)
      const losingTrades = trades - winningTrades
      const tradingFees = round2(trades * 3.1)
      const fundingCosts = round2(1.45 + (h3 % 4) * 0.45)
      const grossPnl = round2(tradingFees + fundingCosts)
      cells.push({
        isoDate,
        dateLabel,
        dayOfMonth: day,
        status: 'traded',
        grossPnl,
        tradingFees,
        fundingCosts,
        netPnl: 0,
        trades,
        winningTrades,
        losingTrades,
        winRatePct: round2((winningTrades / trades) * 100),
      })
      continue
    }

    const trades = 2 + (h1 % 9)
    const tradingFees = round2(trades * (2.6 + (h2 % 12) * 0.2))
    const fundingCosts = round2(1.25 + (h3 % 8) * 0.75)

    // ~64% profitable bias with distinct small / moderate / strong / large magnitudes
    const isLossDay = h1 % 100 >= 64
    const tierRoll = h2 % 100
    const magnitude =
      tierRoll < 32
        ? 45 + (h3 % 115) // small
        : tierRoll < 74
          ? 185 + (h3 % 235) // moderate
          : 440 + (h3 % 380) // strong / large

    const signedGross = isLossDay ? -magnitude : magnitude
    const grossPnl = round2(signedGross)
    const netPnl = round2(grossPnl - tradingFees - fundingCosts)

    let winningTrades: number
    if (netPnl >= 0) {
      const minWins = Math.max(1, Math.ceil(trades * 0.5))
      winningTrades = Math.min(trades, minWins + (h3 % Math.max(1, trades - minWins + 1)))
    } else {
      const maxWins = Math.max(0, Math.floor(trades * 0.45))
      winningTrades = maxWins > 0 ? h3 % (maxWins + 1) : 0
    }
    const losingTrades = trades - winningTrades
    const winRatePct = round2((winningTrades / trades) * 100)

    cells.push({
      isoDate,
      dateLabel,
      dayOfMonth: day,
      status: 'traded',
      grossPnl,
      tradingFees,
      fundingCosts,
      netPnl,
      trades,
      winningTrades,
      losingTrades,
      winRatePct,
    })
  }

  return cells
}

export function summarizeMonthlyHeatmap(
  cells: DailyPnlCell[],
): MonthlyHeatmapSummary {
  let netSum = 0
  let profitableDays = 0
  let losingDays = 0
  let breakevenDays = 0
  let noTradeDays = 0
  let totalTrades = 0
  let bestDay: DailyPnlCell | null = null
  let worstDay: DailyPnlCell | null = null

  for (const cell of cells) {
    if (cell.status === 'future') continue
    if (cell.status === 'no_trades') {
      noTradeDays += 1
      continue
    }

    netSum += cell.netPnl
    totalTrades += cell.trades

    if (cell.netPnl > 0) profitableDays += 1
    else if (cell.netPnl < 0) losingDays += 1
    else breakevenDays += 1

    if (!bestDay || cell.netPnl > bestDay.netPnl) {
      bestDay = cell
    }
    if (!worstDay || cell.netPnl < worstDay.netPnl) {
      worstDay = cell
    }
  }

  return {
    monthlyNetPnl: round2(netSum),
    profitableDays,
    losingDays,
    breakevenDays,
    noTradeDays,
    totalTrades,
    bestDay,
    worstDay,
  }
}

export const DEMO_STRATEGIES: StrategyPerformanceRow[] = [
  {
    id: 'str-1',
    name: 'BTC Trend Momentum v2',
    pair: 'BTC-PERP',
    timeframe: '1H',
    status: 'Active',
    winRatePct: 61.4,
    sharpe: 2.18,
    maxDrawdownPct: -4.2,
    netPnl: 2840.5,
  },
  {
    id: 'str-2',
    name: 'ETH Mean Reversion',
    pair: 'ETH-PERP',
    timeframe: '15M',
    status: 'Active',
    winRatePct: 58.2,
    sharpe: 1.84,
    maxDrawdownPct: -5.6,
    netPnl: 1620.1,
  },
  {
    id: 'str-3',
    name: 'PAXG Volatility Guard',
    pair: 'PAXG-PERP',
    timeframe: '4H',
    status: 'Active',
    winRatePct: 66.7,
    sharpe: 2.41,
    maxDrawdownPct: -2.1,
    netPnl: 985.4,
  },
  {
    id: 'str-4',
    name: 'BTC-ETH Basis Neutral',
    pair: 'BTC / ETH',
    timeframe: '1H',
    status: 'Active',
    winRatePct: 64.0,
    sharpe: 1.95,
    maxDrawdownPct: -3.0,
    netPnl: 710.8,
  },
  {
    id: 'str-5',
    name: 'ETH Breakout Scalper',
    pair: 'ETH-PERP',
    timeframe: '5M',
    status: 'Paused',
    winRatePct: 47.5,
    sharpe: 0.92,
    maxDrawdownPct: -8.4,
    netPnl: -414.7,
  },
]

export const DEMO_RECENT_TRADES: RecentTradeRow[] = [
  {
    id: 'trd-101',
    timestamp: '14:42:18',
    symbol: 'BTC-PERP',
    side: 'LONG',
    quantity: '0.24 BTC',
    fillPrice: 91420.5,
    realizedPnl: 412.8,
    strategy: 'BTC Trend Momentum v2',
  },
  {
    id: 'trd-102',
    timestamp: '13:58:04',
    symbol: 'ETH-PERP',
    side: 'SHORT',
    quantity: '3.50 ETH',
    fillPrice: 3128.4,
    realizedPnl: 189.25,
    strategy: 'ETH Mean Reversion',
  },
  {
    id: 'trd-103',
    timestamp: '12:15:47',
    symbol: 'PAXG-PERP',
    side: 'LONG',
    quantity: '2.10 PAXG',
    fillPrice: 2684.0,
    realizedPnl: 146.3,
    strategy: 'PAXG Volatility Guard',
  },
  {
    id: 'trd-104',
    timestamp: '10:33:11',
    symbol: 'ETH-PERP',
    side: 'LONG',
    quantity: '2.00 ETH',
    fillPrice: 3145.0,
    realizedPnl: -94.6,
    strategy: 'ETH Breakout Scalper',
  },
  {
    id: 'trd-105',
    timestamp: '09:05:29',
    symbol: 'BTC-PERP',
    side: 'LONG',
    quantity: '0.18 BTC',
    fillPrice: 90850.0,
    realizedPnl: 630.9,
    strategy: 'BTC-ETH Basis Neutral',
  },
]

export const DEMO_OPEN_POSITIONS: OpenPositionRow[] = [
  {
    id: 'pos-1',
    symbol: 'BTC-PERP',
    side: 'LONG',
    size: '0.35 BTC',
    notionalUsd: 32018.0,
    entryPrice: 90480.0,
    markPrice: 91480.0,
    leverage: '2.0x',
    unrealizedPnl: 350.0,
    unrealizedPct: 1.11,
  },
  {
    id: 'pos-2',
    symbol: 'ETH-PERP',
    side: 'SHORT',
    size: '4.20 ETH',
    notionalUsd: 13112.4,
    entryPrice: 3146.5,
    markPrice: 3122.0,
    leverage: '2.0x',
    unrealizedPnl: 102.9,
    unrealizedPct: 0.78,
  },
  {
    id: 'pos-3',
    symbol: 'PAXG-PERP',
    side: 'LONG',
    size: '3.00 PAXG',
    notionalUsd: 8046.0,
    entryPrice: 2690.5,
    markPrice: 2682.0,
    leverage: '1.0x',
    unrealizedPnl: -25.5,
    unrealizedPct: -0.32,
  },
]
