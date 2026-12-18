# AlgoForge — Phase 16.4.3.1: Read-Only Market Data Engine Discovery & Architecture

**Date:** 2026-12-04
**Scope:** Discovery and Architectural Design Only (Zero code, migration, or configuration modifications)
**Target Instruments:** `BTC`, `ETH`, `PAXG` (Delta Exchange India public market data)

---

## 1. Existing Architecture Audit

A full inspection of the repository reveals strong existing domain foundations alongside key missing runtime components that must be staged carefully across subphases:

### 1.1 Reusable Backend Components (Java 21 + Spring Boot 4.1.2)
- **Exchange & Instrument Schema (`V2__exchange_and_instruments.sql`):**
  - `exchanges`: Stores exchange code, REST base URL, WebSocket base URL, and `is_active` toggle.
  - `instruments`: Defines canonical instrument symbols (`symbol`, `asset_name`, `asset_class ENUM('CRYPTO','COMMODITY_TOKEN')`, `is_supported`). Note: `PAXG` naturally maps to `COMMODITY_TOKEN`.
  - `market_data_sources`: Provenance tracking via `source_code`, `source_type ENUM('EXCHANGE_REST','EXCHANGE_WS','PARQUET_LOCAL')`, priority, and active flags.
  - `exchange_contract_specs`: Effective-dated (`effective_from_utc`, `effective_to_utc`) contract metadata (`exchange_symbol`, `contract_type`, `price_denomination`, `settlement_currency`, `contract_multiplier`, `tick_size`, `lot_size`, `initial_margin_rate`, `maintenance_margin_rate`, `max_exchange_leverage`, `spec_verified`).
  - `funding_rate_records`: Stores historical funding snapshots (`DECIMAL(12,8)` funding rate, `DECIMAL(24,8)` mark price, `funding_timestamp_utc`) keyed by `(exchange_id, instrument_id, funding_timestamp_utc)`.
- **Historical Candle & Sync Job Schema (`V4__research_and_backtesting.sql`):**
  - `historical_data_jobs`: Tracks fetch windows (`range_start_utc`, `range_end_utc`), `candles_fetched`, `gap_count`, `data_quality_status ENUM('VERIFIED','GAPS_DETECTED','STALE','FAILED')`, `job_status ENUM('QUEUED','RUNNING','COMPLETED','FAILED')`, and optional Parquet archival SHA-256 metadata.
  - `historical_candles`: `DECIMAL(24,8)` OHLC prices, `DECIMAL(28,12)` volume, `is_closed`, `quality_flag ENUM('CLEAN','INTERPOLATED_DISABLED_GAP','SUSPECT')`, `uq_hc_exch_inst_tf_open`, `chk_hc_ohlcv` (`high_price >= low_price AND volume >= 0`), and `idx_hc_lookup (instrument_id, timeframe, open_time_utc DESC)`.
  - Verified `HistoricalCandleRepository`: Already provides bounded `Slice` queries (`findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc`, `findSliceBeforeCursor`, `findForwardSliceAfterOpenTime`) avoiding unbounded scans.
  - Verified `V11__triggers_and_immutability.sql`: Does **not** block updates on `historical_candles`, allowing idempotent intrabar-to-closed updates until `is_closed = TRUE` while keeping append-only ledgers immutable.
- **Audit, Monitoring, WebSocket & RBAC Infrastructure (`V10`, `V12`, `V13`):**
  - `exchange_connection_events`: Records connection state transitions (`DISCONNECTED`, `CONNECTING`, `CONNECTED`, `DEGRADED`, `RATE_LIMITED`) across `REST`, `WEBSOCKET_PUBLIC`, and `WEBSOCKET_PRIVATE`.
  - `service_health_events` & `system_events` exposed read-only via `MonitoringController` (`/api/v1/monitoring/**`).
  - Existing Spring WebSocket + STOMP + JWT/DB-session authentication (`WebSocketNotificationConfig`, `StompNotificationSecurityInterceptor`) and `NotificationService` for operational alerts.
  - `outbox_events`: Currently enforces isolated `aggregate_type = 'NOTIFICATION_DISPATCH'` dispatching via `NotificationOutboxDispatcher`.

### 1.2 Missing Capabilities & Infrastructure Gaps
- **Python FastAPI Quantitative Engine:** Does **not** exist in the repository (`0` `.py` files present). FastAPI ingestion consumers, indicator computation workers, and signal pipelines remain to be scaffolded.
- **Redis & RabbitMQ:** `backend/pom.xml` currently includes `webmvc`, `websocket`, `data-jpa`, `flyway`, `security`, `validation`, `actuator`, `jjwt`, and `mysql-connector-j`. Neither `spring-boot-starter-data-redis` nor `spring-boot-starter-amqp` is declared in `pom.xml` or configured in `application.yml`.
- **Delta Exchange Adapter:** `application.yml` defines `algoforge.exchange.delta-india.enabled: ${DELTA_EXCHANGE_ENABLED:false}`. Only `DisabledExecutionEmergencyControlAdapter` exists; no public REST or WebSocket market-data client has been implemented.
- **Market Data RBAC Permissions:** `RbacConstants` and `V12__rbac_seed_catalogue.sql` contain `RESEARCH_READ`/`RESEARCH_EXECUTE`, `PAPER_READ`, `PORTFOLIO_READ`, and `SYSTEM_MONITOR_READ`, but no dedicated `MARKET_DATA_READ` / `MARKET_DATA_MANAGE` authorities yet.
- **Frontend Market Watch (`src/pages/MarketWatchPage.tsx`):** Truthfully renders `MARKET DATA NOT CONNECTED` for `BTC-PERP`, `ETH-PERP`, `PAXG-PERP`, and an empty `NetPnlChart`.

---

## 2. Official Delta Exchange India API Findings

Research against official Delta Exchange developer documentation (`docs.delta.exchange`) confirms the following v2 public market-data interfaces:

| Capability | Verified Endpoint / Channel | Key Parameters / Behavior | Verification Status |
| :--- | :--- | :--- | :--- |
| **REST Base URL** | `https://api.india.delta.exchange` | India-specific production REST host | Verified in docs |
| **Public WS URL** | `wss://public-socket.india.delta.exchange` (Testnet: `wss://socket-ind-pub.testnet.deltaex.org`) | `wss://socket.india.delta.exchange` is for private/trading channels only; public channels live on `public-socket` | Verified in docs (2026-12-04) |
| **Instruments** | `GET /v2/products` | Lists all 1,747 active/listed contracts (`total_count=1747`); unpaginated default returns `limit=3000` | Verified live (`200 OK`) |
| **Tickers** | `GET /v2/tickers` & `GET /v2/tickers/{symbol}` | Single-symbol `/v2/tickers/{symbol}` returns `mark_price`, `spot_price`, `close`, `ltp_change_24h`, `mark_change_24h`, `quotes`, `timestamp` (Unix micros) | Verified live (`200 OK`) |
| **L2 Order Book** | `GET /v2/l2orderbook/{symbol}` | Optional `depth` query param; aggregated price levels | Verified in docs; payload schema not fetched live |
| **Recent Trades** | `GET /v2/trades` | Public executed market trades endpoint | Documented; exact param filter not fetched live |
| **Historical OHLC** | `GET /v2/history/candles` | Query: `symbol`, `resolution`, `start`, `end` (**Unix epoch seconds**). Fields: `time`, `open`, `high`, `low`, `close`, `volume`. Max **4,000 candles** per call in **reverse chronological order**; empty range returns `200 {"success":true,"result":[]}`. | Verified live (`200 OK`) |
| **Supported Resolutions** | `1m, 3m, 5m, 15m, 30m, 1h, 2h, 4h, 6h, 12h, 1d, 1w` | Query strings on `/v2/history/candles` (`7d`, `2w`, `30d` deprecated/removed) | Verified in docs |
| **WS Ticker** | `v2/ticker` (on `wss://public-socket.india.delta.exchange`) | Real-time 24h rolling summary, mark price, OI, volume | Verified in docs |
| **WS Candles** | `candlestick_<resolution>` (on `public-socket`) | Streams live bar updates for subscribed symbols | Verified in docs; exact WS frame field names require live WS handshake capture |
| **WS Trades / Orderbook** | `all_trades`, `ob_l1`, `ob_l2`, `ob_updates` | Legacy `l1_orderbook`, `l2_orderbook`, `l2_updates` **deprecated and removed as of Oct 31, 2026** (`ob_l2` supports top 15 levels, max 100 symbols, no options) | Verified in docs |
| **WS Health / Status** | `system_status` + `enable_heartbeat` / `ping` | `{"type":"enable_heartbeat"}` -> server emits `{"type":"heartbeat"}` ~30s (35s watchdog); `system_status` requires no auth/symbols on `public-socket` | Verified in docs |
| **Rate Limits & Errors** | **20,000 weighted units / 5-min window** (REST); **150 WS connections / 5 min per IP** | Public CDN `200 OK` responses (`Cache-Control: public,max-age=5` on `/v2/tickers/{symbol}`, `max-age=10` on `/v2/tickers`) omit `X-Rate-Limit-Remaining` headers; enforce proactive client budgeting + HTTP `429`/`503` backoff | Verified in docs & live headers |

### Timestamp Conventions
- `/v2/history/candles` uses **Unix epoch seconds** for `start`, `end`, and candle `time` fields.
- WebSocket trade/candle frames often use **microseconds** ($10^6$). All exchange timestamps MUST be explicitly parsed with unit validation and normalized immediately to UTC `java.time.Instant` before entering AlgoForge storage or caches.

---

## 3. Supported Instrument & Timeframe Mapping

### 3.1 Instrument Mapping
| AlgoForge Canonical Symbol | Asset Class (`V2`) | Delta India Perpetual Symbol | Price Quotation | Contract Settlement / Currency Boundary |
| :--- | :--- | :--- | :--- | :--- |
| `BTC` | `CRYPTO` | `BTCUSD` (Product ID `27`, `live`, `operational`) | USD per 1 BTC | `contract_value=0.001 BTC`, `tick_size=0.5`, up to 200x leverage; quoted & settled in `USD` |
| `ETH` | `CRYPTO` | `ETHUSD` (Product ID `3136`, `live`, `operational`) | USD per 1 ETH | `contract_value=0.01 ETH`, `tick_size=0.05`, up to 200x leverage; quoted & settled in `USD` |
| `PAXG` | `COMMODITY_TOKEN` | `PAXGUSD` (Product ID `123006`, `live`, `operational`) | USD per 1 PAXG | `contract_value=0.001 PAXG`, `tick_size=0.01`, up to 100x leverage; quoted & settled in `USD` |

> [!IMPORTANT]
> AlgoForge must **never** convert USD-quoted contract prices into `INR` using an invented or hardcoded exchange rate. Frontend Market Watch must explicitly display contract quote prices in USD (`quoteCurrency = "USD"`) while Paper Portfolio equity and realized/unrealized P&L continue settling in persisted `INR`.

### 3.2 Timeframe Mapping
| AlgoForge `StrategyTimeframe` (`V3`/`V4`) | Delta `resolution` | Duration (Seconds) | Ingestion Strategy |
| :--- | :--- | :--- | :--- |
| `M1` (`1m`) | `1m` | `60` | Real-time WS `candlestick_1m` + REST 4,000-bar backfill |
| `M5` (`5m`) | `5m` | `300` | Real-time WS `candlestick_5m` + REST backfill |
| `M15` (`15m`) | `15m` | `900` | Real-time WS `candlestick_15m` + REST backfill |
| `M30` (`30m`) | `30m` | `1800` | Real-time WS `candlestick_30m` + REST backfill |
| `H1` (`1h`) | `1h` | `3600` | Real-time WS `candlestick_1h` + REST backfill |
| `H4` (`4h`) | `4h` | `14400` | Real-time WS `candlestick_4h` + REST backfill |
| `D1` (`1d`) | `1d` | `86400` | Real-time WS `candlestick_1d` + REST backfill |

*Note:* Extra Delta resolutions (`3m`, `2h`, `6h`, `12h`, `1w`) are excluded unless `StrategyTimeframe` ENUM is explicitly extended in a future migration.

---

## 4. Proposed Data-Flow Diagram

```mermaid
flowchart LR
    DeltaREST["Delta India Public REST\n(/v2/products, /v2/tickers, /v2/history/candles)"]
    DeltaWS["Delta India Public WebSocket\n(v2/ticker, candlestick_*, system_status)"]

    subgraph SpringBoot["AlgoForge Core Backend (Java 21 / Spring Boot — Read-Only)"]
        Adapter["DeltaIndiaPublicAdapter\n(No Trading Keys / No Order Routing)"]
        Norm["MarketDataNormalizationService\n(BigDecimal + UTC Instant + OHLC Validation)"]
        Ingest["MarketDataIngestionService\n(Deduplication + Gap Detection + Backfill)"]
        Health["MarketDataHealthMonitor\n(Heartbeat Watchdog + Stale Detection)"]
        RestAPI["MarketDataController\n(/api/v1/market-data/**)"]
        WsPub["MarketDataStompPublisher\n(/topic/market-data/tickers)"]
    end

    Redis[("Redis Cache\nLatest Ticker Snapshots\n& Stream Freshness (TTL)")]
    MySQL[("MySQL 8.0\nhistorical_candles,\nmarket_data_gaps,\nstream_state, health events")]
    MQ[("RabbitMQ (Optional Future)\nClosed-Candle Fan-Out\nNon-Outbox Broker")]
    Python["Python FastAPI Quant Engine\n(Future Service — Indicators & Signals Only)"]
    Frontend["React Frontend\nMarket Watch (Prices, 24h%, Status)\nNet P&L-Only Charts Retained"]

    DeltaREST --> Adapter
    DeltaWS --> Adapter
    Adapter --> Norm
    Norm --> Ingest
    Norm --> Health
    Ingest --> MySQL
    Ingest --> Redis
    Ingest -. optional closed bars .-> MQ
    Health --> MySQL
    Redis --> RestAPI
    MySQL --> RestAPI
    Norm --> WsPub
    RestAPI --> Frontend
    WsPub --> Frontend
    RestAPI --> Python
    Redis --> Python
    MQ -. optional .-> Python
```

---

## 5. Backend Component Design

### 5.1 Java Spring Boot (`com.algoforge.marketdata.*`)
1. **`DeltaIndiaPublicProperties`:** Dedicated `@ConfigurationProperties(prefix = "algoforge.market-data.delta-india")` decoupled from live order execution flags (`DELTA_EXCHANGE_ENABLED=false` stays untouched and disabled):
   - `enabled` (defaults `false`)
   - `restBaseUrl` (`https://api.india.delta.exchange`)
   - `wsBaseUrl` (`wss://public-socket.india.delta.exchange`)
   - `symbols` (`BTCUSD`, `ETHUSD`, `PAXGUSD`)
   - `resolutions` (`1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1d`)
   - `tickerStaleThresholdSeconds` (default `60`), `wsHeartbeatWatchdogSeconds` (default `35`), `maxBackfillCandlesPerRequest` (`4000`).
2. **`DeltaIndiaPublicRestClient`:** Read-only HTTP client (`RestClient`) enforcing connect/read timeouts, strict `X-Rate-Limit-Remaining` header monitoring, zero HMAC credential injection, and zero private endpoint paths.
3. **`DeltaIndiaPublicWebSocketClient`:** Managed WebSocket client subscribing solely to `v2/ticker`, configured `candlestick_<resolution>` channels, and `system_status`. Sends `{"type":"enable_heartbeat"}` on open, enforces a 35-second heartbeat watchdog, pauses aggressive retries on maintenance `system_status` or HTTP `503`, and uses bounded exponential backoff with jitter (`1s..60s`).
4. **`InstrumentRegistryService`:** Periodically (and manually) reconciles `GET /v2/products` into `exchanges`, `instruments`, and `exchange_contract_specs` with `spec_verified` tracking, never mutating historical `backtest_configurations` or open paper positions.
5. **`MarketDataNormalizationService`:** Converts raw payloads into immutable Java records with `BigDecimal` arithmetic (`high >= open/close/low`, `low <= open/close`, `volume >= 0`, `price > 0`) and strict UTC `Instant` timestamps. Rejects negative/NaN/zero prices and records `SUSPECT` diagnostics.
6. **`CandleIngestionAndBackfillService`:** Persists closed candles (and optional intrabar `is_closed=false` live bar updates) idempotently into `historical_candles`, runs interval-continuity sweeps after every WebSocket reconnect or scheduled window, tracks gaps in `market_data_gaps`, and chunks historical REST backfills (`<= 4,000` bars/call, sorted ascending).
7. **`MarketDataHealthMonitor`:** Logs `exchange_connection_events` (`REST`, `WEBSOCKET_PUBLIC`) and `service_health_events` (`DELTA_MARKET_DATA_REST`, `DELTA_MARKET_DATA_WS`), raising `SYSTEM_EVENT` / user notifications cleanly when feeds enter `DEGRADED`, `RATE_LIMITED`, or `DISCONNECTED`.
8. **`MarketDataQueryService` & `MarketDataController`:** Serves normalized read-only snapshots, candles, gap reports, and admin-triggered backfill jobs under `/api/v1/market-data/**`.

### 5.2 Python FastAPI Quantitative Engine (Future Service)
- Lives strictly outside the Java monolith (e.g., `quant-engine/` FastAPI app).
- **Read-Only Data Consumption:** Pulls normalized OHLCV series and latest verified ticker prices from Spring Boot `/api/v1/market-data/**` (or shared Redis ticker cache / closed-candle RabbitMQ stream) authenticated via internal service JWT.
- **Responsibilities:** Deterministic indicator calculations (`RSI`, `EMA`, `ATR`, `VWAP`, etc.), walk-forward/backtest matrix evaluation, and research signal generation persisted back via Spring Boot research APIs.
- **Hard Security Boundary:** Holds zero Delta Exchange API secrets and cannot place live orders.

---

## 6. Database Design Proposal (`V14__market_data_engine_foundation.sql` — Future Migration Only)

Do **not** modify `V1–V13` or apply anything to `algoforge_dev` in this phase. A future additive `V14` migration will reuse `exchanges`, `instruments`, `market_data_sources`, `exchange_contract_specs`, `historical_data_jobs`, and `historical_candles`, while adding:

1. **Seed Reference Data (Idempotent `INSERT ... ON DUPLICATE KEY UPDATE`):**
   - `exchanges`: `DELTA_INDIA` (`https://api.india.delta.exchange`, `wss://public-socket.india.delta.exchange`, `is_active = FALSE` until explicitly enabled).
   - `instruments`: `BTC` (`CRYPTO`), `ETH` (`CRYPTO`), `PAXG` (`COMMODITY_TOKEN`).
   - `market_data_sources`: `DELTA_INDIA_REST` (`EXCHANGE_REST`, priority `1`), `DELTA_INDIA_WS` (`EXCHANGE_WS`, priority `2`).
2. **New Table `market_data_gaps`:**
   - Tracks missing intervals detected between contiguous candle timestamps:
     `id`, `external_uuid BINARY(16) UNIQUE`, `exchange_id`, `instrument_id`, `timeframe ENUM('1m','5m','15m','30m','1h','4h','1d')`, `gap_start_utc DATETIME(6)`, `gap_end_utc DATETIME(6)`, `missing_bars_count INT UNSIGNED`, `gap_status ENUM('OPEN','BACKFILLING','RESOLVED','UNRECOVERABLE')`, `historical_data_job_id NULL`, `detected_at_utc DATETIME(6)`, `resolved_at_utc DATETIME(6) NULL`, unique constraint on `(exchange_id, instrument_id, timeframe, gap_start_utc)`.
3. **New Table `market_data_stream_state`:**
   - Persists durable cursor & health checkpoints per `(exchange_id, instrument_id, channel_type, timeframe)`:
     `last_exchange_event_utc DATETIME(6) NULL`, `last_ingested_utc DATETIME(6) NULL`, `last_closed_candle_utc DATETIME(6) NULL`, `latest_price DECIMAL(24,8) NULL`, `latest_mark_price DECIMAL(24,8) NULL`, `change_24h_pct DECIMAL(10,4) NULL`, `stream_status ENUM('DISCONNECTED','CONNECTING','CONNECTED','STALE','DEGRADED','RATE_LIMITED')`, `last_error_detail VARCHAR(255) NULL`.
4. **RBAC Additive Seed (Extending V12):**
   - `MARKET_DATA_READ` (granted to `VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`).
   - `MARKET_DATA_MANAGE` (granted to `OPERATOR`, `ADMIN` for manual historical backfill / instrument sync).

---

## 7. REST API Contract Proposal (`/api/v1/market-data`)

All responses use existing `ApiResponse<T>` / `PagedData<T>` envelopes with `BigDecimal`-serialized numeric values and UTC ISO-8601 timestamps:

| Method & Path | Permission | Query / Body | Response DTO (`data`) |
| :--- | :--- | :--- | :--- |
| `GET /api/v1/market-data/status` | `MARKET_DATA_READ` (or `RESEARCH_READ`) | — | `MarketDataStatusResponse`: `{ enabled, overallState, wsConnected, maintenanceActive, rateLimitRemaining, lastHeartbeatUtc, channels[] }` |
| `GET /api/v1/market-data/instruments` | `MARKET_DATA_READ` | `supportedOnly=true` | `List<MarketInstrumentResponse>`: `{ instrumentUuid, symbol, assetName, assetClass, exchangeSymbol, quoteCurrency, contractType, tickSize, lotSize, specVerified }` |
| `GET /api/v1/market-data/tickers` | `MARKET_DATA_READ` | — | `List<MarketTickerResponse>` for BTC, ETH, PAXG |
| `GET /api/v1/market-data/tickers/{symbol}` | `MARKET_DATA_READ` | Path `symbol` (`BTC` \| `ETH` \| `PAXG`) | `MarketTickerResponse`: `{ symbol, exchangeSymbol, quoteCurrency, lastPrice, markPrice, spotPrice, high24h, low24h, change24hPct, volume24h, exchangeTimestampUtc, ingestedAtUtc, source, connectionState, stale }` |
| `GET /api/v1/market-data/candles` | `MARKET_DATA_READ` | `symbol`, `timeframe`, `fromUtc`, `toUtc`, `page`, `size<=1000`, `includeUnclosed=false` | `PagedData<MarketCandleResponse>`: `{ openTimeUtc, closeTimeUtc, open, high, low, close, volume, isClosed, qualityFlag }` (consumed by Quant Engine / Research APIs; **no OHLC charts on frontend**) |
| `GET /api/v1/market-data/gaps` | `MARKET_DATA_READ` | `symbol`, `timeframe`, `status`, `page`, `size` | `PagedData<MarketDataGapResponse>` |
| `POST /api/v1/market-data/backfill` | `MARKET_DATA_MANAGE` | `{ symbol, timeframe, rangeStartUtc, rangeEndUtc }` | `202 Accepted` -> `HistoricalDataJobResponse` (bounded range, idempotent) |

---

## 8. WebSocket Event Contract Proposal

- **Transport:** Reuse existing Spring Boot STOMP broker (`WebSocketNotificationConfig` / conditional `algoforge.market-data.websocket.enabled` flag) enforcing the same `JwtTokenService` + active DB-session validation on STOMP `CONNECT` (`Authorization: Bearer <jwt>`).
- **Destination:** `/topic/market-data/tickers` (read-only broadcast restricted to connections holding `MARKET_DATA_READ`; **completely isolated** from `/user/queue/notifications` and `/app/notifications/ack`).
- **Payload (`MarketTickerEvent`):**
  ```json
  {
    "symbol": "BTC",
    "exchangeSymbol": "BTCUSD",
    "quoteCurrency": "USD",
    "lastPrice": "94250.50",
    "markPrice": "94248.10",
    "spotPrice": "94240.00",
    "change24hPct": "1.85",
    "volume24h": "18420.25",
    "exchangeTimestampUtc": "2026-12-04T10:30:00.123456Z",
    "ingestedAtUtc": "2026-12-04T10:30:00.180000Z",
    "source": "EXCHANGE_WS",
    "connectionState": "CONNECTED",
    "stale": false
  }
  ```
- **Frontend Market Watch Boundary:** Displays `symbol`, `exchangeSymbol`, `lastPrice` (in USD), `markPrice`, `change24hPct`, `ingestedAtUtc` converted to `Asia/Kolkata`, connection status pill, and explicit stale warning (`stale === true` or disconnected). Preserves Net P&L-only chart policy with zero candlestick/OHLC charts.

---

## 9. Redis & RabbitMQ Usage Proposal

### 9.1 Redis (Recommended — Hot Snapshot Cache)
- **Keyspace:**
  - `algoforge:md:ticker:DELTA_INDIA:{symbol}` → Serialized `MarketTickerResponse` with `TTL = 120s` (stores exact `exchangeTimestampUtc` so even before TTL expiry, consumers compute `stalenessSeconds` cleanly).
  - `algoforge:md:status:DELTA_INDIA` → Feed connection status + `system_status` maintenance state (`TTL = 90s`).
- **Atomic Monotonic Guard:** Update ticker cache only if `incoming.exchangeTimestampUtc >= cached.exchangeTimestampUtc` (Lua script or serialized single-writer queue per symbol) to prevent out-of-order overwrites.
- **Graceful Degradation:** If Redis is unreachable, log `SERVICE_HEALTH` `DEGRADED`, fall back to MySQL `market_data_stream_state` for read status, and mark live stream staleness truthfully.

### 9.2 RabbitMQ (Optional — Multi-Service Fan-Out)
- **Justification:** Not required for Phase 16.4.3.2–16.4.3.4 while Java serves REST/STOMP snapshots directly. Becomes justified once the external Python FastAPI Quant Engine runs continuous real-time strategy evaluation across closed candles.
- **Exchange & Queues:** Topic exchange `algoforge.market-data.topic` publishing `market.candle.closed.{symbol}.{timeframe}` only after MySQL `historical_candles` commit succeeds (`is_closed = TRUE`).
- **Strict Outbox Separation:** Market-data distribution **must never** insert into `outbox_events` with `NOTIFICATION_DISPATCH` or reuse `NotificationOutboxDispatcher`. MySQL `historical_candles` + `market_data_gaps` provide durable replayability without polluting the transactional notification outbox.

---

## 10. Data-Quality & Recovery Strategy

| Failure / Anomaly | Detection Mechanism | Mitigation & Recovery Control |
| :--- | :--- | :--- |
| **Duplicate Candles** | `uq_hc_exch_inst_tf_open (exchange_id, instrument_id, timeframe, open_time_utc)` | Idempotent upsert; never overwrite a `CLEAN`, `is_closed = TRUE` candle with an unclosed intrabar tick; only explicit reconciliation jobs may repair `SUSPECT` records. |
| **Missing Intervals** | Interval continuity sweep comparing expected timestamps (`step = timeframeSeconds`) against persisted rows | Create `market_data_gaps` record (`OPEN`), compute exact bounded `[gapStart, gapEnd]` chunks `<= 4,000` bars, trigger REST `/v2/history/candles` backfill, mark `RESOLVED`. |
| **Out-of-Order Updates** | Monotonic `exchangeTimestampUtc` check per `(symbol, channel)` | Drop older WS ticker ticks from overwriting newer ticker cache while still passing valid closed historical bars through candle validation. |
| **Invalid / Zero / NaN Prices** | `BigDecimal` parser + `high >= max(open,close)`, `low <= min(open,close)`, `price > 0`, `volume >= 0` | Reject corrupt ticker updates from updating Redis/paper valuation; flag invalid historical bars as `CandleQualityFlag.SUSPECT` and alert `SYSTEM_MONITOR_READ`. |
| **Stale / Disconnected Feed** | Watchdog checks `nowUtc - lastExchangeEventUtc > threshold` (60s ticker / 35s WS heartbeat / 2x timeframe candle) | Set `stale = true`, transition `stream_status` to `STALE` or `DISCONNECTED`, notify frontend/risk consumers cleanly. **Never substitute mock prices or stale close prices silently.** |
| **Timestamp Drift / Units** | Explicit converter helpers: `fromEpochSeconds` (REST) vs `fromEpochMicros` (WS) + server clock drift check | Fail closed on implausible timestamps (`> 5m` in the future or `< 2018-01-01`). Store UTC `Instant`; format `Asia/Kolkata` strictly in UI. |
| **Rate Limits & 503 Maintenance** | Track `X-Rate-Limit-Remaining` / `X-RATE-LIMIT-RESET` + WS `system_status` listener | Pause non-urgent backfill below 20% remaining quota; exponential backoff with jitter on HTTP `429`/`503` and WS disconnects (`1s..60s`). |
| **REST/WS Reconciliation** | Post-reconnect overlap backfill + hourly rolling audit of last `N` bars vs `/v2/history/candles` | Automatically heals missed candles dropped during brief WS network blips without manual intervention. |

---

## 11. Security & Operational Risks

1. **Accidental Live Execution Risk:** Keep public market data adapter structurally separate from private signed exchange clients. Enforce `DELTA_EXCHANGE_ENABLED=false` for execution while introducing a dedicated `algoforge.market-data.delta-india.enabled` property. Public market-data client uses zero API keys or vault credentials.
2. **FX Rate Fabrication Risk:** Delta India BTCUSD / ETHUSD / PAXGUSD contracts quote in USD while AlgoForge Paper portfolios settle in INR. Mixing USD prices into INR calculations without an audited FX feed would corrupt P&L; maintain explicit `quoteCurrency` metadata everywhere.
3. **WebSocket Fan-Out / Broker Exhaustion:** Enforce bounded inbound message queues, Drop-oldest-tick policy for high-frequency `v2/ticker` backpressure (preserving `is_closed=TRUE` candle completion), and max STOMP subscriber limits.
4. **Unbounded Backfill Abuse:** Cap `/api/v1/market-data/backfill` time span per request and limit concurrent `HistoricalDataJobEntity` executions per instrument/timeframe.
5. **External Endpoint Drift / DNS Changes:** Validate TLS certificates strictly and treat `.india.delta.exchange` endpoints as configurable HTTPS/WSS URLs.

---

## 12. Recommended Implementation Sequence for Subsequent Subphases

- **Phase 16.4.3.2 — Database Schema (`V14`), Contract Sync & Delta REST Client (Read-Only):**
  - Create `V14__market_data_engine_foundation.sql` (`market_data_gaps`, `market_data_stream_state`, `DELTA_INDIA` / `BTC` / `ETH` / `PAXG` seeds, `MARKET_DATA_READ` / `MARKET_DATA_MANAGE` permissions).
  - Verify live response schemas of `api.india.delta.exchange` `/v2/products`, `/v2/tickers`, `/v2/history/candles` against staging tests (WireMock/recorded payloads).
  - Implement `DeltaIndiaPublicRestClient`, `InstrumentRegistryService`, and normalization unit tests.
- **Phase 16.4.3.3 — WebSocket Ingestion, Redis Cache, Gap Detection & Reconciliation:**
  - Add Redis support (`spring-boot-starter-data-redis` + fallback), implement `DeltaIndiaPublicWebSocketClient` with heartbeat watchdog, interval gap detector, bounded backfill worker, and REST/WS reconciliation tests.
- **Phase 16.4.3.4 — Market Data REST/STOMP API & Frontend Market Watch Integration:**
  - Implement `MarketDataController` (`/api/v1/market-data/**`), STOMP `/topic/market-data/tickers`, monitoring integration, and replace `MARKET DATA NOT CONNECTED` in [MarketWatchPage.tsx](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/MarketWatchPage.tsx) and [Topbar.tsx](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/components/Topbar.tsx) (keeping Net P&L-only charts).
- **Phase 16.4.3.5 — Python FastAPI Quantitative Engine Foundation & Optional RabbitMQ Fan-Out:**
  - Scaffold `quant-engine/` FastAPI service consuming normalized backend candles/tickers with strict read-only permissions.

---

## 13. Files Planned for Future Subphase Modification

- **Backend Configuration & Build:** `backend/pom.xml` (Redis / HTTP client dependencies), `backend/src/main/resources/application.yml`, `.env.example`.
- **Database Migrations:** New additive `backend/src/main/resources/db/migration/V14__market_data_engine_foundation.sql` (`V1–V13` untouched).
- **Backend Java Packages:**
  - `backend/src/main/java/com/algoforge/service/identity/RbacConstants.java`
  - New `backend/src/main/java/com/algoforge/marketdata/**` (config, Delta REST/WS adapter, normalization, ingestion/backfill, gap/health services, DTOs, STOMP publisher)
  - New `backend/src/main/java/com/algoforge/web/marketdata/MarketDataController.java`
- **Infrastructure / Companion Services:** Local `docker-compose.yml` (Redis / optional RabbitMQ), new `quant-engine/` Python FastAPI directory.
- **Frontend:** `src/services/marketDataApi.ts`, `src/types/backendDomain.ts`, `src/pages/MarketWatchPage.tsx`, `src/components/Topbar.tsx`.

---

## 14. Unresolved Questions & Assumptions

1. **Exact Delta India JSON Field Verification:** Public docs confirm `time, open, high, low, close, volume` on `/v2/history/candles` and `mark_price` on `/v2/tickers`, plus `v2/ticker` / `candlestick_<res>`. Exact field names for 24h percentage change (`mark_change_24h` vs derived `open`/`close`), `PAXGUSD` listing presence on `.india.delta.exchange` vs global `.delta.exchange`, and exact `/v2/trades` query signature must be captured verbatim from live `/v2/products` and `/v2/tickers` responses during Phase 16.4.3.2 before locking DTO mappings.
2. **Infrastructure Availability:** Assumes Redis (and optionally RabbitMQ in 16.4.3.5+) can be provisioned cleanly in local dev/staging via Docker or local services. If Redis is deferred temporarily, the Java architecture can start cleanly in Phase 16.4.3.2 using an in-memory bounded snapshot + MySQL fallback.
3. **USD Contract Prices vs INR Accounting:** Assumes AlgoForge continues computing portfolio equity/P&L in INR while displaying exchange contract quotes in native USD unless an explicit verified INR/USD FX rate adapter is requested later.

---

## 15. Final Verdict

**VERDICT: `APPROVED WITH CONDITIONS`**

**Reasons:**
- Existing V2 (`exchanges`, `instruments`, `market_data_sources`, `exchange_contract_specs`) and V4 (`historical_candles`, `historical_data_jobs`, bounded `HistoricalCandleRepository`) schemas plus V10 monitoring/audit entities already match 85%+ of the relational foundation cleanly.
- Delta Exchange India provides official public unauthenticated REST and WebSocket market-data endpoints, avoiding any dependency on live trading API keys during ingestion.

**Mandatory Conditions Before Coding Phase 16.4.3.2:**
1. Verify live `/v2/products` on `https://api.india.delta.exchange/v2/products` for exact symbol parity (`BTCUSD`, `ETHUSD`, `PAXGUSD`), tick/lot sizes, and `v2/tickers` / `candlestick_<res>` JSON payload shapes (including timestamp units).
2. Keep `DELTA_EXCHANGE_ENABLED=false` (live trading) strictly isolated from `algoforge.market-data.delta-india.enabled`.
3. Provision Redis cleanly before enabling the snapshot cache layer in Phase 16.4.3.3 (or explicitly use the MySQL/in-memory fallback in 16.4.3.2).
4. Treat the Python FastAPI Quant Engine as a new companion module (`16.4.3.5`) since none exists in the repository today.

**Next Recommended Subphase:** **Phase 16.4.3.2 — Flyway `V14` Market Data Seed/State Schema & Read-Only Delta Public REST Adapter + Instrument Registry** (proceeding only after your review and explicit approval).

---

## Phase 16.4.3.1.1 — Verification Evidence

**Verification Timestamp:** `2026-12-04T10:41:23Z` – `2026-12-04T10:45:06Z` UTC (`16:11:23` – `16:15:06` IST)
**Scope:** Strictly read-only verification via official Delta Exchange documentation (`docs.delta.exchange`), unauthenticated live public HTTP GET requests to `https://api.india.delta.exchange`, and workspace migration file audit. Zero source files, migrations, or databases were modified.

### A. Official WebSocket Documentation & Deprecation Evidence (`docs.delta.exchange`)
- **Public vs. Private Endpoint Migration:**
  - Production **Public Market Data** endpoint: `wss://public-socket.india.delta.exchange` (Testnet public: `wss://socket-ind-pub.testnet.deltaex.org`).
  - Production **Private / Authenticated** endpoint: `wss://socket.india.delta.exchange` (used strictly for authenticated user order/position feeds in future trading phases; **not used** for public market data).
- **Removed / Deprecated WebSocket Channels & Auth:**
  - Legacy orderbook channels `l1_orderbook`, `l2_orderbook`, and `l2_updates` were **deprecated and removed as of October 31, 2026**. Current replacements on `public-socket` are **`ob_l1`**, **`ob_l2`** (top 15 levels, max 100 symbols/connection, perpetual/futures only—no options), and **`ob_updates`**.
  - Legacy WebSocket auth payload `{"type": "auth"}` was deprecated and replaced by `{"type": "key-auth"}` (unused in read-only Phase 16.4.3 because public channels require no authentication).
  - Spot index series transitioned from `.DE_USDT` (ceased Oct 2026) to `.DE_USD`.
- **Active Public Channels Confirmed in Docs:**
  - `v2/ticker` (symbol-scoped real-time ticker & 24h rolling stats)
  - `candlestick_<resolution>` (live bar updates per timeframe)
  - `all_trades` (real-time executed trades)
  - `ob_l1`, `ob_l2`, `ob_updates` (current orderbook depth feeds)
  - `system_status` (unauthenticated, symbol-free channel emitting scheduled maintenance warnings ~24h prior, maintenance start/finish, degradation, and fallback notices)
- **Keep-Alive & Connection Quotas:**
  - Send `{"type": "enable_heartbeat"}` on connect; server emits `{"type": "heartbeat"}` approximately every 30s (use 35s client watchdog timer), or send `{"type": "ping"}` expecting `{"type": "pong"}`.
  - WebSocket rate limit: **150 connections per 5 minutes per IP** (HTTP `429` on excess).
- **Unconfirmed Live WS Behavior:** Direct WebSocket TCP/TLS frame capture against `wss://public-socket.india.delta.exchange` (confirming exact `candlestick_<res>` JSON payload field names and `cst`/`time` units) was not executed in this documentation phase and will be validated via integration handshake in Phase 16.4.3.2/16.4.3.3.

### B. Live Unauthenticated REST Evidence (`https://api.india.delta.exchange`)

#### 1. `GET https://api.india.delta.exchange/v2/products`
- **Observed Status:** `200 OK`
- **Observed Meta:** `{"after":null,"limit":3000,"before":null,"total_count":1747}` (single unpaginated payload of `1,747` active/listed products; cursor pagination fields `after`/`before` exist in `meta` when count exceeds `limit`).
- **Confirmed Active Perpetual Products (`contract_type = "perpetual_futures"`, `state = "live"`, `trading_status = "operational"`):**
  - **`BTCUSD`** (`id: 27`): `"Bitcoin Perpetual futures, quoted, settled & margined in US Dollar"`, `tick_size: "0.5"`, `contract_value: "0.001"`, `contract_unit_currency: "BTC"`, `quoting_asset.symbol: "USD"`, `settling_asset.symbol: "USD"`, `max_leverage_notional: "100000"`.
  - **`ETHUSD`** (`id: 3136`): `"Ethereum Perpetual futures, quoted, settled & margined in US Dollar"`, `tick_size: "0.05"`, `contract_value: "0.01"`, `contract_unit_currency: "ETH"`, `quoting_asset.symbol: "USD"`, `settling_asset.symbol: "USD"`, `max_leverage_notional: "100000"`.
  - **`PAXGUSD`** (`id: 123006`): `"PAX Gold Token perpetual future quoted in USD"`, `tick_size: "0.01"`, `contract_value: "0.001"`, `contract_unit_currency: "PAXG"`, `quoting_asset.symbol: "USD"`, `settling_asset.symbol: "USD"`, `max_leverage_notional: "50000"`.

#### 2. `GET https://api.india.delta.exchange/v2/tickers` & `GET /v2/tickers/{symbol}`
- **Filtering Discovery:** Querying `/v2/tickers?symbols=BTCUSD,ETHUSD,PAXGUSD` returned HTTP `200 OK` (`Cache-Control: public,max-age=10`) with **all 1,747 tickers** (ignoring `symbols` query filter on the CDN-cached endpoint). Single-symbol queries `GET /v2/tickers/BTCUSD`, `/v2/tickers/ETHUSD`, and `/v2/tickers/PAXGUSD` returned exact single-object payloads (`200 OK`, `Cache-Control: public,max-age=5`).
- **Representative Sanitized Field Extract (`BTCUSD`, `ETHUSD`, `PAXGUSD` live 2026-12-04T10:45Z):**
  ```json
  {
    "symbol": "BTCUSD",
    "product_id": 27,
    "contract_type": "perpetual_futures",
    "product_trading_status": "operational",
    "underlying_asset_symbol": "BTC",
    "turnover_symbol": "USD",
    "close": 51629.0,
    "open": 53038.0,
    "high": 55029.0,
    "low": 50078.0,
    "mark_price": "51625.4529804",
    "spot_price": "51648.4",
    "mark_change_24h": "-2.6129",
    "ltp_change_24h": "-2.6566",
    "volume": 53542.40100006137,
    "size": 53542401,
    "turnover_usd": 2802466835.0800915,
    "funding_rate": "0.0014784052792166796",
    "oi": "901.5770",
    "leverage": 200,
    "quotes": { "best_bid": "51639", "best_ask": "51639.5", "bid_size": "6077", "ask_size": "951" },
    "timestamp": 1796381102955697,
    "time": "2026-12-03T10:35:32.986803079Z"
  }
  ```
  - **Key Observed Data-Type & Timestamp Anomalies:**
    1. Mixed JSON types: `close`, `open`, `high`, `low`, `volume`, and `turnover_usd` are JSON numbers, while `mark_price`, `spot_price`, `mark_change_24h`, `ltp_change_24h`, `funding_rate`, `tick_size`, `contract_value`, `oi`, and `quotes.best_bid`/`best_ask` are JSON strings. Java DTOs must deserialize **all** price/percentage/size fields directly into `BigDecimal`.
    2. **Critical Timestamp Finding:** `timestamp` (`1796381102955697`, 16 digits) is the live **Unix microsecond** UTC tick timestamp (`2026-12-04T10:45:02.955697Z`), whereas `"time": "2026-12-03T10:35:32.986803079Z"` was identical and static across every single ticker (`BTCUSD`, `ETHUSD`, `PAXGUSD`, `ZROUSD`, `ZORAUSD`). Ingestion MUST use `timestamp` (microseconds) for ticker freshness/staleness and ignore `"time"` on `/v2/tickers`.
    3. Both `mark_change_24h` and `ltp_change_24h` are confirmed 24-hour percentage change strings; display `ltp_change_24h` alongside `close` (LTP) or `mark_change_24h` alongside `mark_price` explicitly.
- **Confirmed Unverified Endpoints:** `GET /v2/l2orderbook/{symbol}` and `GET /v2/trades` live payloads were not queried yet in this pass and remain unverified live.

### C. Historical Candles & Rate-Limit Evidence (`GET /v2/history/candles`)
- **Live Request Verified (`BTCUSD` & `PAXGUSD`, `resolution=1h`, 6-hour span in Unix seconds):**
  - `200 OK`, `Cache-Control: max-age=0, private, must-revalidate`.
  - Exact response sample (`BTCUSD`):
    ```json
    [
      {"close":51560.5,"high":51867.0,"low":50358.0,"open":50474.5,"time":1796378400,"volume":1831007.0},
      {"close":50475.0,"high":51252.0,"low":50390.5,"open":51151.0,"time":1796374800,"volume":1750211.0}
    ]
    ```
  - Verified properties:
    - `start` and `end` parameters and returned `time` field are **Unix epoch seconds**.
    - Array ordering is **reverse chronological** (newest first).
    - Missing / future intervals (`start` +1 day ahead) returned `200 OK` `{"success":true,"result":[]}` with no HTTP error.
    - Max **4,000 candles** per request (per official docs).
    - **Rate-Limit Header Reality:** Live `200 OK` responses on `/v2/products`, `/v2/tickers`, and `/v2/history/candles` exposed `Request-In-Time` / `Request-Out-Time` (microseconds) via CloudFront/Cowboy, **without** `X-Rate-Limit-Remaining` or `X-RATE-LIMIT-RESET` headers on normal non-throttled requests. Client must implement proactive weighted request budgeting (`<= 20,000 units / 5-min`) alongside reactive `429` retry handling.
- **Resolution Comparison vs. `StrategyTimeframe` (`com.algoforge.enums.StrategyTimeframe`):**
  - Delta supported (`docs.delta.exchange`): `1m, 3m, 5m, 15m, 30m, 1h, 2h, 4h, 6h, 12h, 1d, 1w` (`7d`, `2w`, `30d` deprecated/removed).
  - AlgoForge `StrategyTimeframe` ENUM (`V3`/`V4`): `1m, 5m, 15m, 30m, 1h, 4h, 1d`.
  - Result: Every AlgoForge timeframe maps 1:1 to a supported Delta resolution; unsupported Delta resolutions (`3m, 2h, 6h, 12h, 1w`) remain out of scope without modifying `StrategyTimeframe` in this phase.

### D. Security & Isolation Confirmation
- `algoforge.market-data.delta-india.enabled=false` (proposed read-only public market data toggle) remains strictly isolated from `algoforge.exchange.delta-india.enabled=${DELTA_EXCHANGE_ENABLED:false}`.
- Zero exchange API keys, secrets, private sockets, order placement endpoints, withdrawal APIs, or account mutation calls are required or permitted for public market-data ingestion.

### E. Flyway Sequencing Audit (Read-Only)
- Verified `backend/src/main/resources/db/migration/` contains `V1__identity_and_rbac.sql` through `V13__notification_and_audit_hardening.sql` (sequential, valid naming).
- Confirmed runtime settings in `application.yml` enforce `validate-on-migrate: true` and `out-of-order: false`.
- **Safe Migration Sequence Required Before Future Phase `16.4.3.2` Deployment:**
  1. `algoforge_dev` currently has **`V1–V11`** applied; **`V12`** and **`V13`** exist on disk unapplied.
  2. Never modify `V1–V13` or apply migrations out of order.
  3. Any disposable test database (and eventually dev/staging when approved) must run **`V11` → `V12` → `V13` → `V14__market_data_engine_foundation.sql`** strictly in numeric order, validated first on an isolated disposable MySQL schema.

