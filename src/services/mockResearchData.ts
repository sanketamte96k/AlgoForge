import type {
  HistoricalDataInventoryRow,
  IndicatorAnalysisSpec,
  IndicatorId,
  ResearchExperiment,
  ResearchInstrument,
  ResearchStrategyType,
  ResearchTimeframe,
} from '../types/research'

export const RESEARCH_TIMEFRAMES: ResearchTimeframe[] = [
  '1m',
  '5m',
  '15m',
  '1h',
  '4h',
  '1D',
]

export const RESEARCH_STRATEGY_TYPES: ResearchStrategyType[] = [
  'Trend Following',
  'Mean Reversion',
  'Volatility Breakout',
  'Momentum Rotation',
  'Funding Fade',
]

export const INDICATOR_CATALOG: IndicatorAnalysisSpec[] = [
  {
    id: 'ema_20_50',
    name: 'EMA 20 / 50',
    category: 'Trend',
    description:
      'Exponential Moving Average crossover comparing 20-period short-term momentum against the 50-period medium-term baseline.',
    beginnerTip:
      'Works best in trending markets; tends to produce false crossovers during tight sideways consolidation.',
    color: '#9fe870',
    byInstrument: {
      BTC: {
        currentState: 'Bullish Alignment (+1.8% spread)',
        winRatePct: 58.4,
        profitFactor: 1.88,
        maxDrawdownPct: -4.9,
        netPnl: 4120.5,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 540 },
          { step: 'W3', netPnl: 980 },
          { step: 'W4', netPnl: 1620 },
          { step: 'W5', netPnl: 2490 },
          { step: 'W6', netPnl: 3340 },
          { step: 'W7', netPnl: 4120.5 },
        ],
      },
      ETH: {
        currentState: 'Neutral Convergence (+0.3% spread)',
        winRatePct: 54.2,
        profitFactor: 1.56,
        maxDrawdownPct: -6.2,
        netPnl: 2340.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 290 },
          { step: 'W3', netPnl: 180 },
          { step: 'W4', netPnl: 840 },
          { step: 'W5', netPnl: 1390 },
          { step: 'W6', netPnl: 1870 },
          { step: 'W7', netPnl: 2340.0 },
        ],
      },
      PAXG: {
        currentState: 'Bullish Alignment (+0.9% spread)',
        winRatePct: 61.0,
        profitFactor: 2.04,
        maxDrawdownPct: -2.4,
        netPnl: 1580.2,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 210 },
          { step: 'W3', netPnl: 490 },
          { step: 'W4', netPnl: 780 },
          { step: 'W5', netPnl: 1020 },
          { step: 'W6', netPnl: 1310 },
          { step: 'W7', netPnl: 1580.2 },
        ],
      },
    },
  },
  {
    id: 'sma_200',
    name: 'SMA 200',
    category: 'Trend',
    description:
      'Long-horizon 200-period Simple Moving Average commonly used as a macro trend regime filter to separate bull and bear phases.',
    beginnerTip:
      'Rarely used alone for entries; most effective as a directional filter so strategies trade with the macro tide.',
    color: '#60a5fa',
    byInstrument: {
      BTC: {
        currentState: 'Price +9.4% above SMA 200',
        winRatePct: 62.1,
        profitFactor: 2.05,
        maxDrawdownPct: -3.8,
        netPnl: 3490.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 410 },
          { step: 'W3', netPnl: 940 },
          { step: 'W4', netPnl: 1420 },
          { step: 'W5', netPnl: 2150 },
          { step: 'W6', netPnl: 2810 },
          { step: 'W7', netPnl: 3490.0 },
        ],
      },
      ETH: {
        currentState: 'Price +4.1% above SMA 200',
        winRatePct: 56.8,
        profitFactor: 1.64,
        maxDrawdownPct: -5.5,
        netPnl: 1980.4,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 240 },
          { step: 'W3', netPnl: 510 },
          { step: 'W4', netPnl: 860 },
          { step: 'W5', netPnl: 1180 },
          { step: 'W6', netPnl: 1590 },
          { step: 'W7', netPnl: 1980.4 },
        ],
      },
      PAXG: {
        currentState: 'Price +6.2% above SMA 200',
        winRatePct: 64.5,
        profitFactor: 2.18,
        maxDrawdownPct: -1.9,
        netPnl: 1420.8,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 190 },
          { step: 'W3', netPnl: 420 },
          { step: 'W4', netPnl: 690 },
          { step: 'W5', netPnl: 940 },
          { step: 'W6', netPnl: 1180 },
          { step: 'W7', netPnl: 1420.8 },
        ],
      },
    },
  },
  {
    id: 'rsi_14',
    name: 'RSI 14',
    category: 'Momentum',
    description:
      '14-period Relative Strength Index measuring velocity of recent gains versus losses on a 0–100 scale.',
    beginnerTip:
      'Readings below 30 or above 70 signal stretched conditions, but strong trends can stay overbought longer than expected.',
    color: '#c084fc',
    byInstrument: {
      BTC: {
        currentState: '58.6 (Constructive Momentum)',
        winRatePct: 55.3,
        profitFactor: 1.49,
        maxDrawdownPct: -5.4,
        netPnl: 2180.2,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 310 },
          { step: 'W3', netPnl: 640 },
          { step: 'W4', netPnl: 510 },
          { step: 'W5', netPnl: 1190 },
          { step: 'W6', netPnl: 1690 },
          { step: 'W7', netPnl: 2180.2 },
        ],
      },
      ETH: {
        currentState: '49.2 (Balanced Range)',
        winRatePct: 59.4,
        profitFactor: 1.78,
        maxDrawdownPct: -4.7,
        netPnl: 2890.5,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 420 },
          { step: 'W3', netPnl: 890 },
          { step: 'W4', netPnl: 1340 },
          { step: 'W5', netPnl: 1860 },
          { step: 'W6', netPnl: 2390 },
          { step: 'W7', netPnl: 2890.5 },
        ],
      },
      PAXG: {
        currentState: '54.1 (Steady Bid)',
        winRatePct: 57.0,
        profitFactor: 1.62,
        maxDrawdownPct: -2.8,
        netPnl: 980.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 140 },
          { step: 'W3', netPnl: 280 },
          { step: 'W4', netPnl: 430 },
          { step: 'W5', netPnl: 610 },
          { step: 'W6', netPnl: 800 },
          { step: 'W7', netPnl: 980.0 },
        ],
      },
    },
  },
  {
    id: 'atr_14',
    name: 'ATR 14',
    category: 'Volatility',
    description:
      '14-period Average True Range quantifying typical price range per bar for position sizing, stop placement, and break-even triggers.',
    beginnerTip:
      'Essential for adapting stop-loss distance when crypto volatility expands so normal noise does not stop out good setups.',
    color: '#f59e0b',
    byInstrument: {
      BTC: {
        currentState: '2.18% of price (Moderate)',
        winRatePct: 60.2,
        profitFactor: 1.92,
        maxDrawdownPct: -3.6,
        netPnl: 3120.8,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 480 },
          { step: 'W3', netPnl: 910 },
          { step: 'W4', netPnl: 1450 },
          { step: 'W5', netPnl: 1980 },
          { step: 'W6', netPnl: 2560 },
          { step: 'W7', netPnl: 3120.8 },
        ],
      },
      ETH: {
        currentState: '2.94% of price (Elevated)',
        winRatePct: 57.6,
        profitFactor: 1.71,
        maxDrawdownPct: -4.8,
        netPnl: 2210.4,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 310 },
          { step: 'W3', netPnl: 680 },
          { step: 'W4', netPnl: 990 },
          { step: 'W5', netPnl: 1420 },
          { step: 'W6', netPnl: 1840 },
          { step: 'W7', netPnl: 2210.4 },
        ],
      },
      PAXG: {
        currentState: '0.88% of price (Low)',
        winRatePct: 65.0,
        profitFactor: 2.24,
        maxDrawdownPct: -1.7,
        netPnl: 1510.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 220 },
          { step: 'W3', netPnl: 460 },
          { step: 'W4', netPnl: 720 },
          { step: 'W5', netPnl: 980 },
          { step: 'W6', netPnl: 1240 },
          { step: 'W7', netPnl: 1510.0 },
        ],
      },
    },
  },
  {
    id: 'adx_14',
    name: 'ADX 14',
    category: 'Trend',
    description:
      '14-period Average Directional Index measuring trend strength (regardless of direction), helping filter out choppy markets.',
    beginnerTip:
      'Readings above 22–25 indicate a structured trend; readings below 18 favor range/mean-reversion tactics.',
    color: '#38bdf8',
    byInstrument: {
      BTC: {
        currentState: '26.4 (Trending Regime)',
        winRatePct: 61.5,
        profitFactor: 1.97,
        maxDrawdownPct: -4.1,
        netPnl: 3740.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 510 },
          { step: 'W3', netPnl: 1090 },
          { step: 'W4', netPnl: 1580 },
          { step: 'W5', netPnl: 2260 },
          { step: 'W6', netPnl: 3010 },
          { step: 'W7', netPnl: 3740.0 },
        ],
      },
      ETH: {
        currentState: '18.7 (Transitional Chop)',
        winRatePct: 52.8,
        profitFactor: 1.38,
        maxDrawdownPct: -6.8,
        netPnl: 1460.2,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 190 },
          { step: 'W3', netPnl: 380 },
          { step: 'W4', netPnl: 290 },
          { step: 'W5', netPnl: 740 },
          { step: 'W6', netPnl: 1120 },
          { step: 'W7', netPnl: 1460.2 },
        ],
      },
      PAXG: {
        currentState: '23.9 (Steady Trend)',
        winRatePct: 63.2,
        profitFactor: 2.09,
        maxDrawdownPct: -2.3,
        netPnl: 1390.5,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 210 },
          { step: 'W3', netPnl: 440 },
          { step: 'W4', netPnl: 690 },
          { step: 'W5', netPnl: 930 },
          { step: 'W6', netPnl: 1160 },
          { step: 'W7', netPnl: 1390.5 },
        ],
      },
    },
  },
  {
    id: 'bollinger_bands',
    name: 'Bollinger Bands',
    category: 'Volatility',
    description:
      '20-period moving average surrounded by 2-standard-deviation envelopes to capture volatility squeezes and mean-reversion extremes.',
    beginnerTip:
      'Narrow bands ("squeeze") often precede sharp breakouts; outer-band rejections can signal short-term exhaustion.',
    color: '#fb7185',
    byInstrument: {
      BTC: {
        currentState: 'Upper-Mid Band Expansion',
        winRatePct: 56.0,
        profitFactor: 1.61,
        maxDrawdownPct: -5.1,
        netPnl: 2640.0,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 380 },
          { step: 'W3', netPnl: 710 },
          { step: 'W4', netPnl: 1120 },
          { step: 'W5', netPnl: 1640 },
          { step: 'W6', netPnl: 2140 },
          { step: 'W7', netPnl: 2640.0 },
        ],
      },
      ETH: {
        currentState: 'Lower-Mid Band Bounce',
        winRatePct: 60.4,
        profitFactor: 1.85,
        maxDrawdownPct: -4.4,
        netPnl: 3150.8,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 490 },
          { step: 'W3', netPnl: 940 },
          { step: 'W4', netPnl: 1410 },
          { step: 'W5', netPnl: 1990 },
          { step: 'W6', netPnl: 2580 },
          { step: 'W7', netPnl: 3150.8 },
        ],
      },
      PAXG: {
        currentState: 'Tight Squeeze (Bandwidth 1.4%)',
        winRatePct: 62.5,
        profitFactor: 1.98,
        maxDrawdownPct: -2.2,
        netPnl: 1280.4,
        pnlSeries: [
          { step: 'W1', netPnl: 0 },
          { step: 'W2', netPnl: 170 },
          { step: 'W3', netPnl: 360 },
          { step: 'W4', netPnl: 590 },
          { step: 'W5', netPnl: 810 },
          { step: 'W6', netPnl: 1050 },
          { step: 'W7', netPnl: 1280.4 },
        ],
      },
    },
  },
]

export const DEMO_HISTORICAL_DATA_INVENTORY: HistoricalDataInventoryRow[] = [
  {
    id: 'hd-btc-1m',
    instrument: 'BTC',
    pair: 'BTC-PERP',
    timeframe: '1m',
    coverage: 'Jan 2024 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 1526400,
    missingPct: 0.02,
    qualityStatus: 'Verified (Demo)',
  },
  {
    id: 'hd-btc-1h',
    instrument: 'BTC',
    pair: 'BTC-PERP',
    timeframe: '1h',
    coverage: 'Jan 2022 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 42980,
    missingPct: 0.0,
    qualityStatus: 'Verified (Demo)',
  },
  {
    id: 'hd-eth-15m',
    instrument: 'ETH',
    pair: 'ETH-PERP',
    timeframe: '15m',
    coverage: 'Jan 2023 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 136320,
    missingPct: 0.01,
    qualityStatus: 'Verified (Demo)',
  },
  {
    id: 'hd-eth-4h',
    instrument: 'ETH',
    pair: 'ETH-PERP',
    timeframe: '4h',
    coverage: 'Jan 2022 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 10745,
    missingPct: 0.0,
    qualityStatus: 'Verified (Demo)',
  },
  {
    id: 'hd-paxg-1h',
    instrument: 'PAXG',
    pair: 'PAXG-PERP',
    timeframe: '1h',
    coverage: 'Jun 2023 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 30120,
    missingPct: 0.08,
    qualityStatus: 'Minor Gaps (Demo)',
  },
  {
    id: 'hd-paxg-1d',
    instrument: 'PAXG',
    pair: 'PAXG-PERP',
    timeframe: '1D',
    coverage: 'Jan 2022 – Nov 2026 (Simulated)',
    source: 'DEMO DATA (Synthetic Store)',
    recordCount: 1791,
    missingPct: 0.0,
    qualityStatus: 'Verified (Demo)',
  },
]

export const DEMO_RESEARCH_EXPERIMENTS: ResearchExperiment[] = [
  {
    id: 'exp-btc-ema-adx',
    name: 'BTC EMA-ADX Momentum Filter',
    strategyType: 'Trend Following',
    instrument: 'BTC',
    direction: 'Both',
    timeframe: '1h',
    entryConditions: 'EMA(20) crosses EMA(50) and ADX(14) > 22 with SMA(200) alignment',
    exitConditions: '1.8x ATR(14) trailing stop or opposite EMA crossover',
    indicators: ['ema_20_50', 'sma_200', 'adx_14', 'atr_14'],
    parameters: [
      { key: 'fastEma', label: 'Fast EMA', value: '20' },
      { key: 'slowEma', label: 'Slow EMA', value: '50' },
      { key: 'adxMin', label: 'ADX Minimum', value: '22' },
      { key: 'atrStop', label: 'ATR Stop Mult', value: '1.8' },
    ],
    createdDate: '2026-11-18',
    status: 'Completed',
    version: 'v1.3',
    netPnl: 4820.5,
    profitFactor: 1.94,
    winRatePct: 61.4,
    maxDrawdownPct: -4.2,
    tradesCount: 148,
    sharpeRatio: 2.18,
    netPnlSeries: [
      { step: 'Run 1', netPnl: 0 },
      { step: 'Run 2', netPnl: 720 },
      { step: 'Run 3', netPnl: 1410 },
      { step: 'Run 4', netPnl: 2380 },
      { step: 'Run 5', netPnl: 3190 },
      { step: 'Run 6', netPnl: 4050 },
      { step: 'Run 7', netPnl: 4820.5 },
    ],
    notes: [
      {
        id: 'n-101',
        createdAt: '2026-11-24 16:10',
        author: 'Research Sandbox',
        content: 'Adding ADX > 22 filter cut chop whipsaws by 31% in simulated Q3 replay.',
      },
      {
        id: 'n-102',
        createdAt: '2026-11-26 11:20',
        author: 'Research Sandbox',
        content: 'Promising candidate for Strategy Validation walk-forward queue.',
      },
    ],
    versionHistory: [
      { version: 'v1.0', updatedAt: '2026-11-18', summary: 'Initial EMA 20/50 baseline', netPnl: 2940.0 },
      { version: 'v1.1', updatedAt: '2026-11-21', summary: 'Added SMA 200 macro filter', netPnl: 3680.2 },
      { version: 'v1.2', updatedAt: '2026-11-24', summary: 'Added ADX(14) > 22 regime gate', netPnl: 4410.0 },
      { version: 'v1.3', updatedAt: '2026-11-26', summary: 'Tuned ATR stop to 1.8x', netPnl: 4820.5 },
    ],
  },
  {
    id: 'exp-eth-bb-rsi',
    name: 'ETH Bollinger + RSI Reversion',
    strategyType: 'Mean Reversion',
    instrument: 'ETH',
    direction: 'Both',
    timeframe: '15m',
    entryConditions: 'Close pierces outer Bollinger Band (2.2 std) with RSI(14) < 30 or > 70',
    exitConditions: 'Mid-band mean reversion target or 1.6% fixed stop',
    indicators: ['bollinger_bands', 'rsi_14', 'atr_14'],
    parameters: [
      { key: 'bbLen', label: 'BB Period', value: '20' },
      { key: 'bbStd', label: 'BB StdDev', value: '2.2' },
      { key: 'rsiLow', label: 'RSI Oversold', value: '30' },
      { key: 'rsiHigh', label: 'RSI Overbought', value: '70' },
    ],
    createdDate: '2026-11-20',
    status: 'Completed',
    version: 'v1.2',
    netPnl: 2945.2,
    profitFactor: 1.72,
    winRatePct: 58.6,
    maxDrawdownPct: -5.4,
    tradesCount: 215,
    sharpeRatio: 1.84,
    netPnlSeries: [
      { step: 'Run 1', netPnl: 0 },
      { step: 'Run 2', netPnl: 480 },
      { step: 'Run 3', netPnl: 960 },
      { step: 'Run 4', netPnl: 780 },
      { step: 'Run 5', netPnl: 1640 },
      { step: 'Run 6', netPnl: 2290 },
      { step: 'Run 7', netPnl: 2945.2 },
    ],
    notes: [
      {
        id: 'n-201',
        createdAt: '2026-11-22 09:45',
        author: 'Research Sandbox',
        content: '2.2 std dev bands outperformed 2.0 std dev during high-beta ETH sessions.',
      },
    ],
    versionHistory: [
      { version: 'v1.0', updatedAt: '2026-11-20', summary: 'Initial Bollinger 2.0 SD draft', netPnl: 1840.0 },
      { version: 'v1.1', updatedAt: '2026-11-22', summary: 'Widened bands to 2.2 SD + RSI gate', netPnl: 2610.5 },
      { version: 'v1.2', updatedAt: '2026-11-25', summary: 'Added max 24-bar time exit', netPnl: 2945.2 },
    ],
  },
  {
    id: 'exp-paxg-squeeze',
    name: 'PAXG Volatility Squeeze Breakout',
    strategyType: 'Volatility Breakout',
    instrument: 'PAXG',
    direction: 'Long',
    timeframe: '4h',
    entryConditions: 'Bollinger Bandwidth < 1.8% followed by close above upper band and SMA(200)',
    exitConditions: 'ATR(14) 2.2x chandelier trail',
    indicators: ['bollinger_bands', 'atr_14', 'sma_200'],
    parameters: [
      { key: 'squeezePct', label: 'Bandwidth Threshold', value: '1.8%' },
      { key: 'atrTrail', label: 'ATR Trail Mult', value: '2.2' },
    ],
    createdDate: '2026-11-22',
    status: 'Testing',
    version: 'v1.1',
    netPnl: 1640.8,
    profitFactor: 2.31,
    winRatePct: 66.7,
    maxDrawdownPct: -2.1,
    tradesCount: 54,
    sharpeRatio: 2.41,
    netPnlSeries: [
      { step: 'Run 1', netPnl: 0 },
      { step: 'Run 2', netPnl: 240 },
      { step: 'Run 3', netPnl: 510 },
      { step: 'Run 4', netPnl: 780 },
      { step: 'Run 5', netPnl: 1090 },
      { step: 'Run 6', netPnl: 1380 },
      { step: 'Run 7', netPnl: 1640.8 },
    ],
    notes: [
      {
        id: 'n-301',
        createdAt: '2026-11-25 14:15',
        author: 'Research Sandbox',
        content: 'Low correlation to BTC drawdowns makes PAXG breakout attractive for portfolio diversification.',
      },
    ],
    versionHistory: [
      { version: 'v1.0', updatedAt: '2026-11-22', summary: 'Initial squeeze prototype', netPnl: 1210.0 },
      { version: 'v1.1', updatedAt: '2026-11-25', summary: 'Added SMA(200) macro filter', netPnl: 1640.8 },
    ],
  },
  {
    id: 'exp-btc-funding-fade',
    name: 'BTC Extreme Funding Fade',
    strategyType: 'Funding Fade',
    instrument: 'BTC',
    direction: 'Short',
    timeframe: '1h',
    entryConditions: 'Simulated funding Z-score > +2.2 and RSI(14) bearish divergence',
    exitConditions: 'Funding normalizes < +0.5 Z-score or 1.5x ATR(14) stop',
    indicators: ['rsi_14', 'atr_14', 'ema_20_50'],
    parameters: [
      { key: 'zScore', label: 'Funding Z-Score', value: '2.2' },
      { key: 'rsiDiv', label: 'RSI Divergence Bars', value: '12' },
    ],
    createdDate: '2026-11-26',
    status: 'Testing',
    version: 'v1.0',
    netPnl: 890.4,
    profitFactor: 1.48,
    winRatePct: 53.8,
    maxDrawdownPct: -6.1,
    tradesCount: 65,
    sharpeRatio: 1.42,
    netPnlSeries: [
      { step: 'Run 1', netPnl: 0 },
      { step: 'Run 2', netPnl: -140 },
      { step: 'Run 3', netPnl: 190 },
      { step: 'Run 4', netPnl: 420 },
      { step: 'Run 5', netPnl: 310 },
      { step: 'Run 6', netPnl: 640 },
      { step: 'Run 7', netPnl: 890.4 },
    ],
    notes: [],
    versionHistory: [
      { version: 'v1.0', updatedAt: '2026-11-26', summary: 'Initial short-bias funding hypothesis', netPnl: 890.4 },
    ],
  },
  {
    id: 'exp-eth-chop-scalper',
    name: 'ETH 5m Opening Range Scalp',
    strategyType: 'Momentum Rotation',
    instrument: 'ETH',
    direction: 'Both',
    timeframe: '5m',
    entryConditions: '5m breakout above 6-bar opening range with ADX(14) > 20',
    exitConditions: '0.85% stop or end-of-session flatten',
    indicators: ['adx_14', 'atr_14'],
    parameters: [
      { key: 'rangeBars', label: 'Range Bars', value: '6' },
      { key: 'stopPct', label: 'Stop %', value: '0.85%' },
    ],
    createdDate: '2026-11-28',
    status: 'Draft',
    version: 'v0.9',
    netPnl: -414.7,
    profitFactor: 0.92,
    winRatePct: 47.5,
    maxDrawdownPct: -8.4,
    tradesCount: 312,
    sharpeRatio: 0.68,
    netPnlSeries: [
      { step: 'Run 1', netPnl: 0 },
      { step: 'Run 2', netPnl: 210 },
      { step: 'Run 3', netPnl: -40 },
      { step: 'Run 4', netPnl: -220 },
      { step: 'Run 5', netPnl: -150 },
      { step: 'Run 6', netPnl: -340 },
      { step: 'Run 7', netPnl: -414.7 },
    ],
    notes: [
      {
        id: 'n-501',
        createdAt: '2026-11-28 10:00',
        author: 'Research Sandbox',
        content: 'Fee drag on 5m timeframe hurts expectancy; testing 15m timeframe next.',
      },
    ],
    versionHistory: [
      { version: 'v0.9', updatedAt: '2026-11-28', summary: 'Initial 5m noise benchmark', netPnl: -414.7 },
    ],
  },
]

export function getIndicatorName(id: IndicatorId): string {
  return INDICATOR_CATALOG.find((item) => item.id === id)?.name ?? id
}

export function buildSimulatedExperimentMetrics(
  instrument: ResearchInstrument,
  timeframe: ResearchTimeframe,
  indicators: IndicatorId[],
): Pick<
  ResearchExperiment,
  | 'netPnl'
  | 'profitFactor'
  | 'winRatePct'
  | 'maxDrawdownPct'
  | 'tradesCount'
  | 'sharpeRatio'
  | 'netPnlSeries'
> {
  const indicatorBoost = indicators.length * 240
  const base =
    instrument === 'BTC' ? 1850 : instrument === 'ETH' ? 1420 : 1080
  const tfMult =
    timeframe === '1m'
      ? 0.65
      : timeframe === '5m'
        ? 0.8
        : timeframe === '15m'
          ? 0.95
          : timeframe === '1h'
            ? 1.15
            : timeframe === '4h'
              ? 1.25
              : 1.05
  const netPnl = Number(((base + indicatorBoost) * tfMult).toFixed(2))
  const winRatePct = Number(Math.min(68, 51.5 + indicators.length * 2.1).toFixed(1))
  const profitFactor = Number((1.35 + indicators.length * 0.11).toFixed(2))
  const maxDrawdownPct = Number((-6.4 + Math.min(3, indicators.length * 0.5)).toFixed(1))
  const tradesCount = timeframe === '1m' ? 420 : timeframe === '5m' ? 280 : timeframe === '15m' ? 185 : 96
  const sharpeRatio = Number((1.25 + indicators.length * 0.16).toFixed(2))

  const ratios = [0, 0.16, 0.31, 0.44, 0.63, 0.82, 1]
  const netPnlSeries = ratios.map((r, idx) => ({
    step: `Run ${idx + 1}`,
    netPnl: Number((netPnl * r).toFixed(2)),
  }))

  return {
    netPnl,
    profitFactor,
    winRatePct,
    maxDrawdownPct,
    tradesCount,
    sharpeRatio,
    netPnlSeries,
  }
}
