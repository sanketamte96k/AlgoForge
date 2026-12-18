# AlgoForge Quantitative Signal Engine (`python-engine`)

Signal-only Python 3.14+ FastAPI microservice responsible for deterministic technical indicator
calculation and declarative strategy rule evaluation on normalized closed market data.

## Architectural & Safety Boundaries

- **Signal-only:** Returns analytical signals (`LONG`, `SHORT`, `NO_SIGNAL`, `INVALID_DATA`,
  `INSUFFICIENT_DATA`, `STRATEGY_INVALID`) and analytical reference stop/target prices.
- **No exchange access:** Connects exclusively to Java Spring Boot (`/api/v1/market-data/**`),
  never directly to Delta Exchange India.
- **No order execution / risk bypass:** Java `PortfolioRiskManager` retains sole authority over
  risk checks, position sizing, leverage, and execution.
- **Supported contracts:** `BTCUSD` (`BTC`), `ETHUSD` (`ETH`), `PAXGUSD` (`PAXG`).
- **Supported timeframes:** `1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1d`.
- **Precision policy:** Inbound/outbound prices and thresholds use exact `Decimal`; internal
  indicator transforms use NumPy/pandas `float64` arrays and quantize deterministically back to
  `Decimal` (`8` fractional digits).

## Windows PowerShell Setup & Commands

Use your verified Python 3.12+ interpreter (on this host Python 3.14.3):

```powershell
Set-Location python-engine

# Optional environment configuration
Copy-Item .env.example .env -ErrorAction SilentlyContinue

# Run automated pytest suite
& "C:\Users\Sanket Amte\AppData\Local\Programs\Python\Python314\python.exe" -m pytest -v

# Start local Uvicorn API server (development)
& "C:\Users\Sanket Amte\AppData\Local\Programs\Python\Python314\python.exe" -m uvicorn app.main:app --host 127.0.0.1 --port 8095
```

## REST Endpoints

- `GET /health` — fast liveness & safety flags probe
- `GET /api/v1/quant/health?checkBackend=true` — readiness check with optional Java backend status probe
- `POST /api/v1/quant/indicators` — compute indicator snapshot over validated closed candles
- `POST /api/v1/quant/signals/evaluate` — evaluate declarative strategy spec & explain conditions

OpenAPI schema is served automatically at `/openapi.json` and `/docs`.

## Example Indicator Request (`POST /api/v1/quant/indicators`)

```json
{
  "correlationId": "corr-ind-001",
  "instrument": "BTCUSD",
  "timeframe": "1h",
  "dataSourceMode": "INLINE",
  "candles": [
    {
      "symbol": "BTC",
      "timeframe": "1h",
      "openTimeUtc": "2026-03-01T00:00:00Z",
      "closeTimeUtc": "2026-03-01T01:00:00Z",
      "open": "85000.00",
      "high": "85500.00",
      "low": "84800.00",
      "close": "85400.00",
      "volume": "120.5",
      "closed": true,
      "qualityFlag": "CLEAN",
      "source": "DELTA_INDIA_REST"
    }
  ],
  "indicators": [
    { "alias": "ema_20", "indicator": "EMA", "period": 20 },
    { "alias": "rsi_14", "indicator": "RSI", "period": 14 }
  ]
}
```

## Example Signal Request (`POST /api/v1/quant/signals/evaluate`)

```json
{
  "correlationId": "corr-sig-001",
  "instrument": "BTCUSD",
  "timeframe": "1h",
  "dataSourceMode": "JAVA_API",
  "limit": 300,
  "strategy": {
    "strategyId": "01938900-test-7000-8000-000000000999",
    "strategyVersion": "0.1.0-test-fixture",
    "strategySpecHash": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef",
    "name": "EXAMPLE_TEST_FIXTURE_EMA_RSI_ATR_NOT_FOR_LIVE",
    "allowedInstruments": ["BTCUSD"],
    "supportedTimeframes": ["1h"],
    "allowedDirections": ["LONG", "SHORT"],
    "allowIncompleteCandles": false,
    "indicators": [
      { "alias": "ema_fast", "indicator": "EMA", "period": 20 },
      { "alias": "ema_slow", "indicator": "EMA", "period": 50 },
      { "alias": "rsi_14", "indicator": "RSI", "period": 14 },
      { "alias": "atr_14", "indicator": "ATR", "period": 14 }
    ],
    "longRules": {
      "allConditions": [
        { "id": "trend", "lhs": "ema_fast", "operator": "GT", "rhsType": "REFERENCE", "rhsReference": "ema_slow" },
        { "id": "mom", "lhs": "rsi_14", "operator": "GTE", "rhsType": "CONSTANT", "rhsConstant": "55" }
      ],
      "stopAtrAlias": "atr_14",
      "stopAtrMultiplier": "1.5",
      "targetRiskRewardRatio": "2.0"
    },
    "isExampleFixture": true
  }
}
```

## Java Integration Contract

1. Spring Boot loads strategy version (`strategyId`, `versionSemver`, `specSha256`) and validated closed candles.
2. Spring Boot invokes `POST /api/v1/quant/signals/evaluate` with `X-Correlation-Id`.
3. Python returns `SignalEvaluationResponse` (`analyticalOnly=true`, `signalId`, `strategySpecHash`, `indicatorSnapshot`, reference price suggestions, condition audit trail, and `dataQuality`).
4. Spring Boot verifies `strategySpecHash`, checks its own data freshness SLA, routes eligible entry/exit candidates through `PortfolioRiskManager`, and retains exclusive control over position sizing, leverage, and execution.
