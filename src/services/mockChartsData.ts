export interface MarketAssetSummary {
  asset: 'BTC' | 'ETH' | 'PAXG'
  pair: string
  name: string
  markPrice: number
  change24hPct: number
  volume24hUsd: string
  fundingRatePct: string
  spreadBps: number
  realizedVolPct: number
  demoNetPnl: number
  activeStrategies: number
  color: string
  pnlSeries: { date: string; netPnl: number }[]
}

export const DEMO_MARKET_ASSETS: MarketAssetSummary[] = [
  {
    asset: 'BTC',
    pair: 'BTC-PERP',
    name: 'Bitcoin Perpetual',
    markPrice: 91480.0,
    change24hPct: 2.14,
    volume24hUsd: '$1.84B (Demo)',
    fundingRatePct: '+0.0102%',
    spreadBps: 1.2,
    realizedVolPct: 42.6,
    demoNetPnl: 5710.9,
    activeStrategies: 2,
    color: '#9fe870',
    pnlSeries: [
      { date: 'Nov 15', netPnl: 640 },
      { date: 'Nov 17', netPnl: 1120 },
      { date: 'Nov 19', netPnl: 1840 },
      { date: 'Nov 21', netPnl: 2390 },
      { date: 'Nov 23', netPnl: 2910 },
      { date: 'Nov 25', netPnl: 4120 },
      { date: 'Nov 27', netPnl: 4980 },
      { date: 'Nov 28', netPnl: 5710.9 },
    ],
  },
  {
    asset: 'ETH',
    pair: 'ETH-PERP',
    name: 'Ethereum Perpetual',
    markPrice: 3122.0,
    change24hPct: -0.68,
    volume24hUsd: '$920M (Demo)',
    fundingRatePct: '+0.0084%',
    spreadBps: 1.8,
    realizedVolPct: 51.4,
    demoNetPnl: 2530.5,
    activeStrategies: 1,
    color: '#60a5fa',
    pnlSeries: [
      { date: 'Nov 15', netPnl: 310 },
      { date: 'Nov 17', netPnl: 780 },
      { date: 'Nov 19', netPnl: 620 },
      { date: 'Nov 21', netPnl: 1140 },
      { date: 'Nov 23', netPnl: 1580 },
      { date: 'Nov 25', netPnl: 1920 },
      { date: 'Nov 27', netPnl: 2210 },
      { date: 'Nov 28', netPnl: 2530.5 },
    ],
  },
  {
    asset: 'PAXG',
    pair: 'PAXG-PERP',
    name: 'PAX Gold Perpetual',
    markPrice: 2682.0,
    change24hPct: 0.42,
    volume24hUsd: '$142M (Demo)',
    fundingRatePct: '+0.0031%',
    spreadBps: 2.5,
    realizedVolPct: 16.8,
    demoNetPnl: 1640.8,
    activeStrategies: 1,
    color: '#eab308',
    pnlSeries: [
      { date: 'Nov 15', netPnl: 180 },
      { date: 'Nov 17', netPnl: 410 },
      { date: 'Nov 19', netPnl: 590 },
      { date: 'Nov 21', netPnl: 740 },
      { date: 'Nov 23', netPnl: 980 },
      { date: 'Nov 25', netPnl: 1210 },
      { date: 'Nov 27', netPnl: 1460 },
      { date: 'Nov 28', netPnl: 1640.8 },
    ],
  },
]
