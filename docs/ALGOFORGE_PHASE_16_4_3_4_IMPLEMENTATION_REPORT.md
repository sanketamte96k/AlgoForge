# ALGOFORGE — PHASE 16.4.3.4 IMPLEMENTATION REPORT
## Historical Market Data Ingestion & Backfill Engine — Backend Implementation

**Completion Verdict:** `COMPLETED — APPROVED FOR NEXT SUBPHASE`

> Research Lab Historical Market Data frontend UI work was explicitly deferred for this subphase. All backend schema (`V15`), read-only Delta Exchange India REST historical backfill, atomic checkpointing, persistent gap tracking, secured REST APIs, and disposable MySQL validation passed with zero failures or skipped tests.

---

## 1. Schema & Flyway `V15` Validation

- **New Migration:** [V15__historical_ingestion_and_gaps.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V15__historical_ingestion_and_gaps.sql)
  - **`historical_data_jobs` (additive `ALTER TABLE`):**
    - Expanded `job_status` `ENUM` to `CREATED`, `QUEUED`, `RUNNING`, `PAUSED`, `COMPLETED`, `COMPLETED_WITH_GAPS`, `FAILED`, `CANCELLED`.
    - Added `last_checkpoint_utc`, `available_range_start_utc`, `available_range_end_utc`, `candles_inserted`, `duplicate_candles_skipped`, `invalid_candles_rejected`, `retry_count`, `started_at_utc`, `completed_at_utc`, `failure_reason`.
    - Added indexes `idx_hdj_status_created` and `idx_hdj_scope_status`.
  - **`market_data_gaps` (new table):**
    - Columns: `id`, `external_uuid` (`BINARY(16)` `uq_mdg_external_uuid`), `exchange_id`, `instrument_id`, `timeframe` (`ENUM('1m','5m','15m','30m','1h','4h','1d')`), `gap_start_utc`, `gap_end_utc`, `missing_bars_count`, `gap_status` (`ENUM('OPEN','BACKFILLING','RESOLVED','UNRECOVERABLE')`), `gap_cause` (`ENUM('UNKNOWN','UPSTREAM_EMPTY','RATE_LIMITED','PARTIAL_FAILURE','MAINTENANCE')`), `historical_data_job_id` (`ON DELETE SET NULL`), `repair_job_id` (`ON DELETE SET NULL`), `detected_at_utc`, `resolved_at_utc`, `detail`, `created_at_utc`, `updated_at_utc`.
    - Constraints & indexes: `uq_mdg_scope_start`, `chk_mdg_range` (`gap_end_utc > gap_start_utc AND missing_bars_count > 0`), `idx_mdg_scope_status`, `idx_mdg_status_detected`, `idx_mdg_origin_job`, `idx_mdg_repair_job`.
- **Sequential & Clean Migration Verification:**
  - Verified clean `V1 -> V15` and explicit incremental `V14 -> V15` migration on disposable MySQL `8.0.46` (`algoforge_disposable_hist` and `algoforge_disposable_hist_inc`).
  - Confirmed all 14 `V1–V14` Flyway checksums remained unchanged (`0` drift).
  - Confirmed zero `FLOAT`/`DOUBLE` columns across `historical_data_jobs`, `market_data_gaps`, and `historical_candles`.
  - Confirmed Hibernate `ddl-auto=validate` passed across all 96 JPA entities and 96 repositories.
  - Verified `git diff --name-only backend/src/main/resources/db/migration/` is empty (all `V1–V14` migrations unmodified).

---

## 2. Domain Entities, Enums & Repositories

- **Enums:**
  - [HistoricalDataJobStatus.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/HistoricalDataJobStatus.java) (`CREATED`, `QUEUED`, `RUNNING`, `PAUSED`, `COMPLETED`, `COMPLETED_WITH_GAPS`, `FAILED`, `CANCELLED` + `activeStatuses()`, `isTerminal()`, `isActiveOrPending()`)
  - [MarketDataGapStatus.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/MarketDataGapStatus.java) (`OPEN`, `BACKFILLING`, `RESOLVED`, `UNRECOVERABLE`)
  - [MarketDataGapCause.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/MarketDataGapCause.java) (`UNKNOWN`, `UPSTREAM_EMPTY`, `RATE_LIMITED`, `PARTIAL_FAILURE`, `MAINTENANCE`)
- **Entities & Repositories:**
  - [HistoricalDataJobEntity.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/HistoricalDataJobEntity.java) & [HistoricalDataJobRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/HistoricalDataJobRepository.java) (pessimistic lock queries `findByExternalUuidForUpdate`, `findByIdForUpdate`, `findOverlappingJobsForScope`, paginated `findFilteredJobs` with `JOIN FETCH` + explicit `countQuery`)
  - [MarketDataGapEntity.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/MarketDataGapEntity.java) & [MarketDataGapRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/MarketDataGapRepository.java) (`findOverlappingOrAdjacentForUpdate`, `findOverlappingGapsInRange`, paginated `findFilteredGaps` with `JOIN FETCH` + explicit `countQuery`)
  - [HistoricalCandleRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/HistoricalCandleRepository.java) (`findStoredCandlesInRange`, bounded `Slice<Instant> findOpenTimesInRange`, `summarizeCoverageInRange`, `countByQualityInRange`)
  - [InstrumentRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/InstrumentRepository.java) (`findByIdForUpdate` for deterministic serialization lock ordering)

---

## 3. Read-Only Delta Exchange India REST Integration

- Updated [DeltaIndiaPublicRestClient.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/delta/DeltaIndiaPublicRestClient.java):
  - Raised `MAX_CANDLES_PER_REST_CALL` to `4000` (matching Delta Exchange India `/v2/history/candles` 4,000-candle window limit).
  - Strictly enforces approved symbol allow-list ONLY: `BTC -> BTCUSD (27)`, `ETH -> ETHUSD (3136)`, `PAXG -> PAXGUSD (123006)`.
  - Uses strictly public read-only `GET /v2/history/candles?symbol=...&resolution=...&start=...&end=...` with zero credentials, zero signing headers, and fail-closed enforcement when `algoforge.market-data.delta-india.enabled=false`.
  - Added `fetchHistoricalCandleBatch(...)` returning [DeltaCandleBatchResult](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/delta/DeltaIndiaApiDtos.java): normalizes Unix seconds timestamps, enforces timeframe boundary alignment and window containment, sorts reverse-chronological bars ascending, handles empty `200 {"success":true,"result":[]}` explicitly (`upstreamEmpty = true`), and isolates invalid rows into `rejectedCount` / `rejectionReasons` instead of corrupting valid rows.
- Extended [MarketDataProperties.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/MarketDataProperties.java) with bounded defaults (`historicalBatchSize = 2000`, `historicalMaxRangeDays = 366`, `historicalMaxJobRetries = 3`, `historicalRateLimitBackoff = 500ms`, `historicalQueryDefaultLimit = 500`, `historicalQueryMaxLimit = 2000`).

---

## 4. Historical Validation, Atomic Checkpointing & Backfill Services

Implemented in `com.algoforge.service.marketdata.historical`:
- **[HistoricalCandleValidationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/historical/HistoricalCandleValidationService.java):**
  - Enforces supported instruments (`BTC`, `ETH`, `PAXG`) and timeframes (`1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1d`).
  - Aligns/validates UTC time ranges (`fromUtc < toUtc`, bounded max days), excludes unfinished in-progress bars via `effectiveClosedEndUtc(...)`, validates exact `BigDecimal` OHLC invariants (`high >= max(open, close)`, `low <= min(open, close)`, positive OHLC, non-negative volume), and checks duplicate vs conflicting OHLCV values (`hasConflictingOhlcv`).
- **[HistoricalDataIngestionJobService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/historical/HistoricalDataIngestionJobService.java):**
  - **Concurrency Guard:** Acquires pessimistic lock on `InstrumentEntity` (`findByIdForUpdate`) before querying `findOverlappingJobsForScope`, rejecting overlapping `CREATED`/`QUEUED`/`RUNNING`/`PAUSED` jobs on the same `(exchange, instrument, timeframe)` with HTTP `409 HISTORICAL_JOB_OVERLAP`.
  - **Lifecycle State Machine:** Supports `createJob` (`QUEUED`), `pauseJob` (`-> PAUSED`), `resumeJob` (`PAUSED -> QUEUED`), `cancelJob` (`-> CANCELLED`), and `executeJob` (`QUEUED -> RUNNING -> COMPLETED / COMPLETED_WITH_GAPS / FAILED`). Terminal states are strictly immutable (`409 INVALID_JOB_STATE_TRANSITION`).
  - **Separated HTTP & Atomic Persistence:** Executes Delta REST fetches outside open database transactions with bounded retries for HTTP `429` / `5xx` / timeouts. Within each batch transaction (`persistBatchInternal`), inserts & flushes valid closed candles first, updates `availableRangeStartUtc` / `availableRangeEndUtc` and batch counters, and advances `lastCheckpointUtc` **only in the same committing transaction**. Rollbacks revert both candles and `lastCheckpointUtc`.
  - **Verified Candle Protection:** Identical existing candles for `(exchange, instrument, timeframe, open_time_utc)` increment `duplicateCandlesSkipped`; conflicting OHLCV payloads never overwrite verified stored candles, increment `invalidCandlesRejected`, and emit a `REQUIRES_NEW` `CONFLICTING_CANDLE_DETECTED` event in `system_events`.
  - **Honest Terminal Outcomes:** Never marks a gapped, upstream-empty, or partial-failure run `COMPLETED`—records `FAILED` on mid-run abort with preserved `lastCheckpointUtc` and failure gap, or `COMPLETED_WITH_GAPS` when any missing closed intervals remain.
- **[HistoricalGapTrackingService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/historical/HistoricalGapTrackingService.java):**
  - Scans `historical_candles` open timestamps in bounded `4,000`-row `Slice`s to compute missing contiguous intervals without loading full datasets in memory.
  - Atomically merges overlapping and adjacent non-resolved gaps under `InstrumentRepository.findByIdForUpdate` locking, preserving earliest `detectedAtUtc` and origin `historicalDataJob`.
  - Enforces same `(exchange, instrument, timeframe)` scope matching before binding a repair job (`GAP_REPAIR_SCOPE_MISMATCH` `422` on mismatch), and resolves gaps to `RESOLVED` only after verified candles exist in `historical_candles`.
- **[HistoricalMonitoringHelper.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/historical/HistoricalMonitoringHelper.java):**
  - Records coarse-grained lifecycle, conflict, rate-limit (`HISTORICAL_RATE_LIMITED`), gap, and completion events via `PROPAGATION_REQUIRES_NEW` `TransactionTemplate` so diagnostics survive caller rollbacks without writing per-candle `audit_logs` or `outbox_events`.
- **[HistoricalDataQueryService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/historical/HistoricalDataQueryService.java):**
  - Serves read-only paginated persisted candles, job metadata & checkpoint progress, filtered gap listings, and honest range coverage metrics (`requestedRange`, `ingestedRange`, `availableExchangeRange`, `expectedClosedCandles`, `totalStoredCandles`, `cleanCandles`, `suspectCandles`, `completenessPct`, `completeForRequestedRange`, and active `missingGaps`) with zero candle synthesis.

---

## 5. Secured Historical REST API

Implemented in [HistoricalMarketDataController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/marketdata/HistoricalMarketDataController.java) under `/api/v1/market-data/historical` with [HistoricalMarketDataDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/dto/HistoricalMarketDataDtos.java):
- **Write / Control (`MARKET_DATA_MANAGE`, authenticated `Principal.userId()` attribution):**
  - `POST /api/v1/market-data/historical/jobs` (`201 Created`)
  - `POST /api/v1/market-data/historical/jobs/{jobUuid}/execute`
  - `POST /api/v1/market-data/historical/jobs/{jobUuid}/pause`
  - `POST /api/v1/market-data/historical/jobs/{jobUuid}/resume`
  - `POST /api/v1/market-data/historical/jobs/{jobUuid}/cancel`
  - `POST /api/v1/market-data/historical/gaps/{gapUuid}/repair` (`201 Created`)
- **Read (`MARKET_DATA_READ`):**
  - `GET /api/v1/market-data/historical/jobs`
  - `GET /api/v1/market-data/historical/jobs/{jobUuid}`
  - `GET /api/v1/market-data/historical/jobs/{jobUuid}/progress`
  - `GET /api/v1/market-data/historical/candles`
  - `GET /api/v1/market-data/historical/coverage`
  - `GET /api/v1/market-data/historical/gaps`

---

## 6. Verification Results

1. **Full Offline Backend Maven Test Suite** (`mvn.cmd -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test`):
   - **Tests run: 156, Failures: 0, Errors: 0, Skipped: 0** (`BUILD SUCCESS`, `11:57 min`) after all final code and test edits.
   - Included Phase 16.4.3.4 & regression suites:
     - [HistoricalIngestionUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/HistoricalIngestionUnitTest.java): **4/4 passed** (`0.021 s`)
     - [HistoricalIngestionIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/HistoricalIngestionIntegrationTest.java): **5/5 passed** (`48.88 s`) on disposable MySQL `8.0.46` (`V1..V15` clean + `V14 -> V15` incremental checksum verification, RBAC, overlap rejection, `4,500`-candle multi-window backfill, duplicate/conflicting OHLCV protection, pause/resume/cancel/terminal immutability, HTTP `429` partial failure + checkpoint preservation, batch rollback atomicity, merged `UPSTREAM_EMPTY` gaps, cross-scope repair rejection, and targeted gap repair resolution)
     - `MarketDataAdapterAndRegistryUnitTest`: **7/7 passed** (`1.055 s`)
     - `MarketDataWsAndRedisUnitTest`: **5/5 passed** (`1.066 s`)
     - `MarketDataIntegrationTest`: **2/2 passed** (`37.76 s`)
     - `PrivilegeSeparationIsolationTest`: **3/3 passed** (`24.24 s`)
     - `RbacSeedAndAuthorizationIntegrationTest`: **2/2 passed** (`27.13 s`)
     - `ResearchBacktestingSchemaValidationTest`: **3/3 passed** (`6.913 s`)
     - `TransactionConventionTest`: **3/3 passed** (`0.174 s`)
2. **Offline Maven Package Build** (`mvn.cmd -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" package -DskipTests`):
   - **`BUILD SUCCESS`** (`15.825 s`).

---

## 7. Safety, Scope & Environment Confirmations

- **Live Trading Disabled:** `algoforge.exchange.delta-india.enabled` remains `false`, `algoforge.market-data.delta-india.enabled` defaults to `false`, `exchanges.is_active` for `DELTA_INDIA` remains `FALSE`, zero API keys/signing logic exist, and zero order/trading endpoints were added.
- **Unmodified Migrations & Database:** `V1–V14` migration files remain untouched (`git diff --name-only backend/src/main/resources/db/migration/` empty), and `algoforge_dev` was never modified or connected to.
- **Deferred Scope:** Frontend Research Lab Historical Market Data panel integration remains deferred per approval; no frontend files were altered for Phase 16.4.3.4.
- **Git Discipline:** Zero `git commit` or `git push` commands were executed.

---

**Final Verdict:** `COMPLETED — APPROVED FOR NEXT SUBPHASE`
