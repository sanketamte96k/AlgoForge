# ALGOFORGE — PHASE 16.4.3.2 IMPLEMENTATION REPORT
## V14 Market Data Schema + Read-Only Delta REST Adapter & Instrument Registry

**Completion Verdict:** `COMPLETED — APPROVED FOR NEXT SUBPHASE`

---

## 1. Files Created and Modified

### Created (Main Backend & Migration)
- `backend/src/main/resources/db/migration/V14__market_data_engine_foundation.sql`
- `backend/src/main/java/com/algoforge/enums/MarketDataChannelType.java`
- `backend/src/main/java/com/algoforge/enums/MarketDataStreamStatus.java`
- `backend/src/main/java/com/algoforge/entity/MarketDataStreamStateEntity.java`
- `backend/src/main/java/com/algoforge/repository/MarketDataStreamStateRepository.java`
- `backend/src/main/java/com/algoforge/common/exception/MarketDataUnavailableException.java`
- `backend/src/main/java/com/algoforge/config/MarketDataProperties.java`
- `backend/src/main/java/com/algoforge/config/MarketDataHttpClientConfig.java`
- `backend/src/main/java/com/algoforge/service/marketdata/MarketDataInstrumentCatalog.java`
- `backend/src/main/java/com/algoforge/service/marketdata/delta/DeltaJsonParsers.java`
- `backend/src/main/java/com/algoforge/service/marketdata/delta/DeltaIndiaApiDtos.java`
- `backend/src/main/java/com/algoforge/service/marketdata/delta/DeltaIndiaPublicRestClient.java`
- `backend/src/main/java/com/algoforge/service/marketdata/dto/MarketDataDtos.java`
- `backend/src/main/java/com/algoforge/service/marketdata/MarketDataInstrumentRegistryService.java`
- `backend/src/main/java/com/algoforge/service/marketdata/MarketDataQueryService.java`
- `backend/src/main/java/com/algoforge/web/marketdata/MarketDataController.java`

### Modified (Main Backend & Config)
- `backend/src/main/resources/application.yml` — added isolated `algoforge.market-data.delta-india.*` config with `enabled: ${MARKET_DATA_DELTA_INDIA_ENABLED:false}`, leaving `algoforge.exchange.delta-india.enabled: ${DELTA_EXCHANGE_ENABLED:false}` unchanged.
- `backend/src/main/java/com/algoforge/entity/ExchangeContractSpecEntity.java` — mapped `exchangeProductId`, `productState`, `tradingStatus`, and `lastSyncedAtUtc`.
- `backend/src/main/java/com/algoforge/repository/ExchangeContractSpecRepository.java` — added bounded `JOIN FETCH` lookup queries scoped to `exchangeCode`, supported `symbols`, and `effectiveToUtc IS NULL`.
- `backend/src/main/java/com/algoforge/service/identity/RbacConstants.java` — added `PERM_MARKET_DATA_READ` and `PERM_MARKET_DATA_MANAGE` to `APPROVED_PERMISSIONS`.
- `backend/src/main/java/com/algoforge/config/SecurityConfig.java` — enforced `MARKET_DATA_READ` for `GET /api/v1/market-data/**` and `MARKET_DATA_MANAGE` for non-GET `/api/v1/market-data/**`.

### Created & Updated (Tests & Report)
- `backend/src/test/java/com/algoforge/MarketDataAdapterAndRegistryUnitTest.java` (new, 7 tests)
- `backend/src/test/java/com/algoforge/MarketDataIntegrationTest.java` (new, 2 integration tests on disposable MySQL 8.0.46)
- `backend/src/test/java/com/algoforge/ExchangeInstrumentsSchemaValidationTest.java` — updated assertions for V14 seeded `DELTA_INDIA` (`is_active = FALSE`), 3 supported instruments (`BTC`, `ETH`, `PAXG`), 1 active data source (`DELTA_INDIA_REST`), 3 contract specs, and 3 `instrument_metadata` rows.
- `backend/src/test/java/com/algoforge/IdentityRbacSchemaValidationTest.java` — updated `permissionRepository.count()` expectation from `26L` to `28L`.
- `backend/src/test/java/com/algoforge/NotificationsAuditAndOutboxSchemaValidationTest.java` — updated metamodel count check to `>= 94` (95 entities total).
- `backend/src/test/java/com/algoforge/PrivilegeSeparationIsolationTest.java` — updated entity count (`95`) and applied migration count (`14`).
- `backend/src/test/java/com/algoforge/RbacSeedAndAuthorizationIntegrationTest.java` — updated V14 permission count (`28`), role-permission count (`58`), Flyway migration count (`14`), and role permission sets (`MARKET_DATA_READ` / `MARKET_DATA_MANAGE`).
- `backend/src/test/java/com/algoforge/NotificationAndAuditHardeningMigrationTest.java` — changed V12→V13 upgrade count check to `>= 13` on the pre-migrated schema and explicitly set `.target("13")` on the V12→V13 upgrade test `Flyway` runner.
- `backend/src/test/java/com/algoforge/TransactionConventionTest.java` — updated repository class count from `94` to `95` for `MarketDataStreamStateRepository`.
- `docs/ALGOFORGE_PHASE_16_4_3_2_IMPLEMENTATION_REPORT.md`

---

## 2. V14 Migration Details

`V14__market_data_engine_foundation.sql` is strictly additive and leaves `V1–V13` untouched:
1. **Alters `exchange_contract_specs`:**
   - Adds `exchange_product_id BIGINT UNSIGNED NULL`, `product_state VARCHAR(32) NULL`, `trading_status VARCHAR(32) NULL`, and `last_synced_at_utc DATETIME(6) NULL`.
   - Adds unique constraint `uq_ecs_exch_prod_eff (exchange_id, exchange_product_id, effective_from_utc)` and index `idx_ecs_exch_prod_active (exchange_id, exchange_product_id, effective_to_utc)`.
   - Preserves all existing `DECIMAL(28,12)`, `DECIMAL(24,8)`, and `DECIMAL(10,6)/(10,4)` columns and introduces zero `FLOAT` or `DOUBLE` types.
2. **Creates `market_data_stream_state`:**
   - Tracks per-instrument REST/WS stream state (`stream_status ENUM('DISCONNECTED','CONNECTING','CONNECTED','STALE','DEGRADED','RATE_LIMITED')`), `last_exchange_event_utc DATETIME(6)`, `last_ingested_utc DATETIME(6)`, `last_closed_candle_utc DATETIME(6)`, `latest_price DECIMAL(24,8)`, `latest_mark_price DECIMAL(24,8)`, `change_24h_pct DECIMAL(10,4)`, `consecutive_failures INT`, and `last_error_detail VARCHAR(255)`.
   - Uses `timeframe_code VARCHAR(16) NOT NULL DEFAULT 'ALL'` with `CHECK` constraint so `uq_mdss_scope (exchange_id, instrument_id, channel_type, timeframe_code)` guarantees uniqueness without MySQL nullable-unique pitfalls.
3. **Idempotent Reference Seeds:**
   - `exchanges`: `DELTA_INDIA` (`https://api.india.delta.exchange`, `wss://public-socket.india.delta.exchange`, `is_active = FALSE`).
   - `instruments`: strictly `BTC` (`CRYPTO`), `ETH` (`CRYPTO`), `PAXG` (`COMMODITY_TOKEN`), `is_supported = TRUE`.
   - `market_data_sources`: `DELTA_INDIA_REST` (`EXCHANGE_REST`, priority `1`, `is_active = TRUE`).
   - `exchange_contract_specs`: `BTCUSD` (product ID `27`, `tick_size = 0.50000000`, `contract_multiplier = 0.001000000000`), `ETHUSD` (product ID `3136`, `tick_size = 0.05000000`, `contract_multiplier = 0.010000000000`), `PAXGUSD` (product ID `123006`, `tick_size = 0.01000000`, `contract_multiplier = 0.001000000000`), all quoted/settled in `USD` with `spec_verified = FALSE` until live `/v2/products` verification runs.
   - `instrument_metadata`: `BTC/USD`, `ETH/USD`, `PAXG/USD`.
   - `market_data_stream_state`: initial `(REST, ALL, DISCONNECTED)` baseline with zero fabricated prices.
   - `permissions` & `role_permissions`: idempotently adds `MARKET_DATA_READ` and `MARKET_DATA_MANAGE`.

---

## 3. Existing Schema Reuse

- Reuses V2 `exchanges`, `instruments`, `market_data_sources`, `exchange_contract_specs`, and `instrument_metadata` instead of creating duplicate exchange/instrument/spec tables.
- Reuses V4 `historical_candles` / `historical_data_jobs` (no duplicate candle tables created).
- Reuses V10 `exchange_connection_events` (`ExchangeChannelType.REST`) for append-only sync health event auditing.
- Deferred `market_data_gaps` table creation to the backfill/WebSocket ingestion subphase because Phase 16.4.3.2 performs no background candle backfill or gap sweeping.

---

## 4. Instrument Registry Design

- `MarketDataInstrumentCatalog` defines an immutable compile-time allow-list strictly for `BTC -> BTCUSD (27)`, `ETH -> ETHUSD (3136)`, and `PAXG -> PAXGUSD (123006)`. Any other symbol is rejected immediately with `BusinessRuleViolationException("UNSUPPORTED_INSTRUMENT")` (`422`).
- `MarketDataInstrumentRegistryService`:
  - Serves only approved symbols in deterministic order (`BTC`, `ETH`, `PAXG`).
  - `syncAllInstruments()` fails closed when `algoforge.market-data.delta-india.enabled=false` without making network calls.
  - Fetches `/v2/products` outside DB write transactions (`TransactionTemplate` commits metadata afterward).
  - Validates `productId`, `exchangeSymbol`, `contract_type = perpetual_futures`, `quoting_asset = USD`, `settling_asset = USD`, `state = live`, and `trading_status = operational`.
  - If a product is omitted, mismatched, halted, or non-operational, marks `specVerified = false` and `stream_status = DEGRADED` without overwriting existing verified decimal `tick_size` or `contract_multiplier` fields.
  - Safe to repeat (`syncAllInstruments()` updates existing active contract spec and stream-state rows idempotently and never activates `exchanges.is_active`).

---

## 5. REST Adapter Design

- `MarketDataHttpClientConfig` creates an unauthenticated `RestClient` using `java.net.http.HttpClient` with explicit connect timeout (`3s`), read timeout (`8s`), and `Redirect.NEVER`.
- `DeltaIndiaPublicRestClient` permits **only** three public `GET` endpoints against validated `https://` base URLs (`localhost`/`127.0.0.1` permitted only for local HTTP test harnesses):
  - `GET /v2/products`
  - `GET /v2/tickers/{symbol}` (only `BTCUSD`, `ETHUSD`, `PAXGUSD`)
  - `GET /v2/history/candles` (bounded to `<= 2000` bars per request, rejecting invalid ranges)
- Safety & resilience:
  - Fails closed with `MarketDataUnavailableException` (`503`, `MARKET_DATA_DISABLED`) when disabled.
  - Proactive inter-request pacing via `minRequestIntervalMs` (`150ms`).
  - Bounded retries (`maxRetries = 2`) exclusively for HTTP `5xx` and `ResourceAccessException` (I/O/timeouts).
  - Immediate non-retried failure on `429` (`MARKET_DATA_RATE_LIMITED`), `4xx` (`MARKET_DATA_UPSTREAM_REJECTED`), and malformed JSON/envelope/OHLC (`MARKET_DATA_INVALID_PAYLOAD`).
  - Emits zero authentication headers and logs sanitized failure codes/endpoint labels only.

---

## 6. API Contracts

All endpoints under `/api/v1/market-data` wrap payloads in `ApiResponse<T>` / `ApiErrorResponse`:
- `GET /api/v1/market-data/status` (`MARKET_DATA_READ`): returns enabled toggle, `liveExecutionEnabled` (`false`), exchange status, and per-instrument REST stream state (`DISABLED`, `DISCONNECTED`, `CONNECTED`, `STALE`, `DEGRADED`, `RATE_LIMITED`).
- `GET /api/v1/market-data/instruments` (`MARKET_DATA_READ`): lists registered `BTC`, `ETH`, `PAXG` specs including `exchangeProductId`, `quoteCurrency`, `settlementCurrency`, `tickSize`, `contractValue`, `specVerified`, `lastSyncedAtUtc`, and `executionEnabled`.
- `GET /api/v1/market-data/instruments/{symbol}` (`MARKET_DATA_READ`): returns metadata for one approved symbol (`422 UNSUPPORTED_INSTRUMENT` otherwise).
- `GET /api/v1/market-data/tickers/{symbol}` (`MARKET_DATA_READ`): fetches normalized live ticker directly from Delta (`503 MARKET_DATA_DISABLED` when disabled; never returns fabricated fallback quotes).
- `GET /api/v1/market-data/candles` (`MARKET_DATA_READ`): params `symbol`, `timeframe` (`1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1d`), optional `fromUtc`/`toUtc`, bounded `limit` (`1..2000`); returns ascending UTC `openTimeUtc`/`closeTimeUtc` OHLCV bars.
- `POST /api/v1/market-data/instruments/sync` (`MARKET_DATA_MANAGE`): runs idempotent `/v2/products` verification sync (`503 MARKET_DATA_DISABLED` when disabled).

---

## 7. RBAC Changes

- Added `MARKET_DATA_READ` (granted to `VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`) and `MARKET_DATA_MANAGE` (granted only to `OPERATOR`, `ADMIN`).
- `LIVE_EXECUTION_CONTROL` remains ungranted to all default system roles (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`).
- Both URL filter rules in `SecurityConfig` and `@PreAuthorize` guards on `MarketDataController` enforce `401` when unauthenticated and `403` when unauthorized.

---

## 8. Timestamp and BigDecimal Handling

- Every numeric price, tick, contract size, 24h change, funding rate, volume, turnover, and open interest field uses `BigDecimal` parsed via `DeltaJsonParsers` safely from either JSON numbers (`node.decimalValue()`) or numeric strings (`new BigDecimal(node.asString().trim())`).
- **Tickers:** parses live `timestamp` strictly in Unix **microseconds** (`MIN_EPOCH_MICROS..MAX_EPOCH_MICROS`), converting to UTC `Instant` with nanosecond precision while ignoring the static `time` field. Seconds or millisecond values fail cleanly with `MARKET_DATA_INVALID_TIMESTAMP`.
- **Candles:** parses `time`, `start`, and `end` strictly in Unix **seconds** (`MIN_EPOCH_SECONDS..MAX_EPOCH_SECONDS`), rejecting microseconds/milliseconds, and sorts Delta's reverse-chronological bars into strictly ascending UTC `openTimeUtc`.

---

## 9. Test Results

1. **Targeted Phase 16.4.3.2 Tests** (`mvn.cmd -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test "-Dtest=MarketDataAdapterAndRegistryUnitTest,MarketDataIntegrationTest"`):
   - `MarketDataAdapterAndRegistryUnitTest`: **Tests run: 7, Failures: 0, Errors: 0, Skipped: 0**
   - `MarketDataIntegrationTest`: **Tests run: 2, Failures: 0, Errors: 0, Skipped: 0**
   - Total: **Tests run: 9, Failures: 0, Errors: 0, Skipped: 0** (`BUILD SUCCESS`, `01:03 min`).
2. **Full Offline Backend Test Suite** (`mvn.cmd -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test`):
   - **Tests run: 142, Failures: 0, Errors: 0, Skipped: 0** (`BUILD SUCCESS`, `07:59 min`), executed after the final code/test edits.
3. **Maven Offline Package Verification** (`mvn.cmd -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" package -DskipTests`):
   - **BUILD SUCCESS** (`11.141 s`), built repackaged `backend/target/algoforge-backend-0.1.0-SNAPSHOT.jar`.

---

## 10. Disposable MySQL Migration Results

Validated inside `MarketDataIntegrationTest` against ephemeral MySQL `8.0.46` (`algoforge_disposable_md` and `algoforge_disposable_md_inc`, plus `algoforge_disposable_schema_val`):
- Incremental migration sequence `V11 → V13 → V14` succeeded cleanly with `cleanDisabled = true` and `ddl-auto = validate` across all 95 JPA entities.
- `flyway_schema_history` verified all 14 migrations (`success = 1`) and confirmed all 13 `V1–V13` checksums remained identical before and after applying `V14`.
- `INFORMATION_SCHEMA.COLUMNS` check verified zero `FLOAT` or `DOUBLE` columns in `market_data_stream_state` and `exchange_contract_specs`.
- Seed verification confirmed `DELTA_INDIA` (`is_active = false`), `BTC` (`27`), `ETH` (`3136`), and `PAXG` (`123006`).

---

## 11. Security Verification

Verified via `MarketDataIntegrationTest` (`MockMvc` + JWT DB session validation) and `RbacSeedAndAuthorizationIntegrationTest`:
- Unauthenticated requests to `/api/v1/market-data/**` return `401`.
- `VIEWER` and `RISK_OFFICER` succeed (`200`) on read endpoints `/status` and `/instruments` and receive `403 ACCESS_DENIED` on `POST /api/v1/market-data/instruments/sync`.
- `OPERATOR` and `ADMIN` pass RBAC on `POST /instruments/sync` and receive fail-closed `503 MARKET_DATA_DISABLED` when `enabled=false`.
- Unsupported symbols (`SOL`, `DOGE`) and bad timeframes (`7m`) fail closed (`422`); out-of-range candle `limit=5000` fails bean validation (`400`); non-existent order endpoints return `404`; outbound `MockRestServiceServer` assertions verify zero `api-key`, `signature`, or `Authorization` headers.

---

## 12. Known Limitations

- All Phase 16.4.3.2 automated tests use `MockRestServiceServer` mocked JSON payloads rather than live `api.india.delta.exchange` network traffic (keeping offline test runs deterministic and sandbox-safe).
- Continuous WebSocket ingestion, Redis ticker caching, RabbitMQ event distribution, historical candle persistence/backfill jobs (`historical_candles` / `market_data_gaps`), and Market Watch frontend wiring remain intentionally excluded until Phases 16.4.3.3+.
- In MySQL `8.0.46`, Flyway logs harmless deprecation warnings (`SQL State: HY000 - Error Code: 1287`) on `VALUES(col)` inside idempotent `INSERT ... ON DUPLICATE KEY UPDATE` clauses (consistent with `V12`).

---

## 13. Git Status

- `git diff --name-only` across `V1__*` through `V13__*` returned empty — **no V1–V13 migration files were modified**.
- Phase 16.4.3.2 additions and modifications remain uncommitted in the working tree alongside prior un-committed Phase 16.4.2.9–16.4.2.10 changes; no Git commits or pushes were executed.

---

## 14. Confirmation That `algoforge_dev` Was Not Modified

Confirmed. `application.yml` configures `spring.datasource` dynamically from environment placeholders (`DB_NAME`, `DB_USER`, `DB_PASSWORD`), and zero application runs or Flyway migrations were executed against `algoforge_dev`. Every migration and Hibernate validation test ran strictly against ephemeral disposable MySQL `8.0.46` schemas initialized per test JVM (`algoforge_disposable_schema_val`, `algoforge_disposable_test`, `algoforge_disposable_md`, `algoforge_disposable_md_inc`).

---

## 15. Confirmation That Delta Trading Remains Disabled

Confirmed:
- `algoforge.exchange.delta-india.enabled` defaults to `${DELTA_EXCHANGE_ENABLED:false}` in `backend/src/main/resources/application.yml`.
- `algoforge.market-data.delta-india.enabled` defaults to `${MARKET_DATA_DELTA_INDIA_ENABLED:false}` in `application.yml` and `MarketDataProperties.java`.
- `exchanges.is_active` for `DELTA_INDIA` is seeded as `FALSE` in `V14` and never toggled by market-data synchronization.
- `DeltaIndiaPublicRestClient` implements read-only `GET` requests exclusively against `/v2/products`, `/v2/tickers/{symbol}`, and `/v2/history/candles`, with zero exchange API keys, signing logic, or order/account/withdrawal endpoints.

---

**Final Verdict:** `COMPLETED — APPROVED FOR NEXT SUBPHASE`
