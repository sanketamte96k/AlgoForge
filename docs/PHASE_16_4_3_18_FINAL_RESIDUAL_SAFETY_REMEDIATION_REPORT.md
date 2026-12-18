# ALGOFORGE — PHASE 16.4.3.18 FINAL RESIDUAL LOCK INVERSION, MARKET-DATA STATUS & OPERATIONAL SAFETY REMEDIATION REPORT

**Verdict:** `REMEDIATION COMPLETE WITH CONDITIONS`

> **Why `REMEDIATION COMPLETE WITH CONDITIONS`:** All code fixes, disposable MySQL 8.0.46 concurrency/multi-process tests, Hikari leak-detection verification, Java full suite (`190/190`), Python full suite (`20/20`), Frontend full checks (`35/35`, `tsc` / `tsc -b` 0 errors, `vite build`), and clean safety/Git invariants are verified. However, **no real Redis daemon (`redis-server`, Memurai, Docker, or WSL Redis) is installed or running on the host OS**, so Redis outage and recovery scenarios were tested against a loopback TCP RESP2 server double (`ControllableLoopbackRespServer` / `LoopbackRespMockServer` via `TcpRespRedisTransport`). Per Phase 16.4.3.18 Section 6.4 and Section 13 rules, live Redis daemon recovery remains **NOT VERIFIED**.

---

## 1. Executive Summary

Phase 16.4.3.18 remediated both residual LOW findings from the Phase 16.4.3.17 independent audit (`LOW-17-01` and `LOW-17-02`) and both operational safety concerns (Concern A: Redis coordination outage/recovery runtime confirmation invalidation; Concern B: Hikari connection-pool leak exposure and shutdown fencing on the MySQL advisory-lock lifecycle):

1. **`LOW-17-01` (Ambiguous-Order Resolution Lock Sequence):** Replaced `portfolioRiskManager.releaseReservation(...)` (secondary-index `external_uuid FOR UPDATE`) inside `PaperTradingReconciliationService.resolveAmbiguousOrder()` with `portfolioRiskManager.releaseReservationForLockedPortfolio(portfolio, ...)` because `resolveAmbiguousOrder()` already holds the canonical `PRIMARY(id)` lock on `PortfolioEntity`. Audited every remaining `releaseReservation(` call site (`RiskController.java:131`, which holds no prior portfolio lock and preserves the normal path).
2. **`LOW-17-02` (UNKNOWN/Unseeded Market-Data Summary):** Fixed `PaperMarketDataHealthService.getHealthSummary()` so unseeded `BTC`, `ETH`, and `PAXG` instruments report `healthStatus = UNKNOWN`, `entryPermitted = false`, and `overallHealthyForEntries = false` even when the instance is an active advisory-lock leader. Verified all feed health states, `MarketWatchPage`, `PaperOperationsPanels`, `DataStateBanner`, and `Topbar`, and added both backend and frontend regression tests.
3. **Concern A (Redis Coordination Outage & Recovery Without Lease Takeover):** Added monotonic `authorizationEpoch` tracking and `redisPreviouslyUnavailable` state transitions to `PaperMarketDataInstanceCoordinator`, plus commit-time epoch revalidation inside `PaperMarketDataHealthService.recordObservation()` (`isAuthorizedAndUnchangedEpoch`). Outage transitions, outage-era observations, and recovery without MySQL lease takeover all invalidate prior runtime confirmations fail-closed (`MARKET_DATA_COORDINATION_UNAVAILABLE` during outage; `MARKET_DATA_UNSAFE_FOR_ENTRY` post-recovery until fresh per-instrument committed observations). Verified against real disposable MySQL 8.0.46 + `TcpRespRedisTransport` loopback mock (`ControllableLoopbackRespServer`); **real Redis daemon verification remains NOT VERIFIED**.
4. **Concern B (Hikari Dedicated Advisory-Lock Session & Shutdown Fencing):** Updated `PaperMarketDataInstanceCoordinator.openDedicatedLeaseConnection()` to open an unpooled `DriverManager` session when backed by `HikariDataSource`, keeping the shared Hikari pool at `activeConnections == 0` when holding the advisory lock and preventing false `leak-detection-threshold` warnings while preserving strict leak detection for application connections. Added `shuttingDown` fencing inside `releaseLease()`, `tryAcquireOrVerifyLeaseInternal()`, `inspectCoordinationStatus()`, and `assertAuthorizedForPaperEntries()` so shutdown disables local entry authority before `RELEASE_LOCK(?)` and prevents post-`@PreDestroy` passive lock reacquisition. Verified with `leak-detection-threshold=1200ms` (in-JVM `Phase16_4_3_18RemediationIntegrationTest`) and `leak-detection-threshold=1500ms` across separate OS PIDs (`Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest`).

---

## 2. Initial Git and Environment Baseline

### Baseline Before Phase 16.4.3.18 Edits (Recorded at Phase Start)
- **Branch:** `main`
- **HEAD Commit:** `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`
- **Working-Tree Status:** `347` total entries (`116` modified, `64` deleted, `167` untracked)
- **Host Ports Before / After Phase:** `127.0.0.1:3306` (`PORT_3306=False`, `algoforge_dev` untouched), `127.0.0.1:6379` (`PORT_6379=False`)
- **MySQL Binary:** `mysqld.exe Ver 8.0.46 for Win64 on x86_64 (MySQL Community Server - GPL)`
- **Redis Binary/Daemon Availability:** `redis-server`, `memurai`, `docker`, and WSL `redis-server` all unavailable on host (`Windows Subsystem for Linux is not installed`).
- **Default Configuration Safety (`backend/src/main/resources/application.yml`, `python-engine/app/config.py`, `V12` RBAC):**
  - `algoforge.exchange.delta-india.enabled=${DELTA_EXCHANGE_ENABLED:false}`
  - `algoforge.market-data.delta-india.enabled=${MARKET_DATA_DELTA_INDIA_ENABLED:false}`
  - `algoforge.market-data.redis.enabled=${MARKET_DATA_REDIS_ENABLED:false}`
  - Python `Settings.live_trading_enabled = False` (rejects `True` with `ValueError`)
  - `LIVE_EXECUTION_CONTROL` unassigned in `V12`; zero `FLOAT` / `DOUBLE` columns in `V1`–`V19`.

### Post-Remediation Environment Verification (Fresh After All Code/Test Edits)
- **MySQL Binary Verified:** `C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqld.exe Ver 8.0.46 for Win64 on x86_64`
- **Host Sockets:** `PORT_3306=False`, `PORT_6379=False`
- **V1–V19 Migrations:** Untouched (only pre-existing untracked `V13`–`V19` migration scripts present; zero modifications)

---

## 3. LOW-17-01 Root Cause and Remediation

- **File:** `backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java`
- **Method:** `resolveAmbiguousOrder()` (`lines 277–356`)
- **Root Cause:** `resolveAmbiguousOrder()` acquired `PortfolioEntity` via `portfolioRepository.findByIdForUpdate(portfolioId)` (`PRIMARY(id)` lock) at line 293, then locked `PaperTradingSessionEntity`, `PaperOrderEntity`, and `OutboxEventEntity`, and at line 346 invoked `portfolioRiskManager.releaseReservation(...)`. `releaseReservation(...)` locks `PortfolioEntity` again through `portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)` (secondary unique index `uq_port_external_uuid`), creating a potential InnoDB index-lock inversion cycle (`PRIMARY -> uq_port_external_uuid` vs concurrent `evaluateEntry` acquiring `uq_port_external_uuid -> PRIMARY`).
- **Fix Applied (`PaperTradingReconciliationService.java:342–356`):**
  Replaced `portfolioRiskManager.releaseReservation(...)` with `portfolioRiskManager.releaseReservationForLockedPortfolio(portfolio, new ReleaseRiskReservationRequest(...), actorUserId, authorities, sourceIp, corrId)` after verifying portfolio ownership, `OrderIntent.ENTRY`, `OrderStatus.FILLED`, and `PENDING` `risk-res:<portfolioId>:<idempotencyKey>` status.

---

## 4. Complete Lock Sequence for Ambiguous-Order Resolution

Inside `@Transactional` (`PaperTradingReconciliationService.resolveAmbiguousOrder`):

1. Resolve `portfolioId` and `sessionId` via non-locking projection lookups (`findPortfolioIdByExternalUuid`, `findSessionIdByExternalUuid`).
2. **Step 1 — Portfolio (`PRIMARY`):** `portfolioRepository.findByIdForUpdate(portfolioId)`
3. **Step 2 — Session (`PRIMARY`):** `sessionRepository.findByIdForUpdate(sessionId)`
4. **Step 3 — Order:** `paperOrderRepository.findByExternalUuidForUpdate(orderUuid)`
5. Validate portfolio ownership (`enforcePortfolioOwner`).
6. **Step 4 — Ambiguous Outbox Marker:** `outboxEventRepository.findByIdempotencyKeyForUpdate("paper-unknown:" + order.getId())` (must exist and be `PENDING`).
7. Aggregate persisted `PaperOrderFillEntity` rows, update order quantities/status (`FILLED` / `PARTIALLY_FILLED` / `ACKNOWLEDGED`), flush order, and mark `paper-unknown:<id>` `PUBLISHED`.
8. **Step 5 — Risk Reservation Outbox & Locked-Portfolio Release:** If `OrderIntent.ENTRY` and `OrderStatus.FILLED`, lock `"risk-res:" + portfolio.getId() + ":" + saved.getIdempotencyKey()` via `findByIdempotencyKeyForUpdate` and, if `PENDING`, invoke `portfolioRiskManager.releaseReservationForLockedPortfolio(portfolio, ...)` — which joins the active transaction, re-checks owner/scope/authority, and releases the reservation **without re-acquiring `uq_port_external_uuid`**.

---

## 5. Related Reservation-Release Call-Site Audit

Exhaustive search across `backend/src/main/java` for `releaseReservation(` returned:

| Call Site | Portfolio Lock Already Held? | Method Retained / Used | Rationale |
|---|---|---|---|
| `PaperTradingReconciliationService.java:346` | **Yes** (`findByIdForUpdate(portfolioId)`) | **Changed** to `releaseReservationForLockedPortfolio(...)` | Prevents `PRIMARY -> uq_port_external_uuid` lock inversion cycle |
| `RiskController.java:131` | **No** (HTTP boundary `POST /api/v1/risk/reservations/release`) | **Preserved** `releaseReservation(...)` | Standalone risk release endpoint does not pre-lock `PortfolioEntity` |
| `PortfolioRiskManager.java:877` | Definition (`findByExternalUuidForUpdate`) | Preserved alongside `releaseReservationForLockedPortfolio` (lines 896–908) | Standalone entry point when no `Portfolio` row lock is held |

All `PaperOrderService` / `PaperExecutionSimulator` callers already invoke internal/locked-aware paths (`PaperOrderService` locks `Portfolio` first). No other `releaseReservation(` caller holds a prior `Portfolio` lock.

---

## 6. LOW-17-02 Root Cause and Remediation

- **File:** `backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java`
- **Method:** `getHealthSummary()` (`lines 312–353`)
- **Root Cause:** When no persisted `paper_market_data_health` row existed for an approved canonical instrument (`BTC`, `ETH`, or `PAXG`), line 333 previously passed `coord.authorizedForEntries()` as `entryPermitted`, returning `entryPermitted = true` on `UNKNOWN` unseeded instruments whenever the instance held the advisory lock.
- **Fix Applied (`PaperMarketDataHealthService.java:328–335`):** Hardcoded `entryPermitted = false` on synthesized `UNKNOWN` items (`item == null`), keeping `anyUnsafe = true` and `overallHealthyForEntries = false` until fresh, valid, runtime-confirmed observations exist for BTC, ETH, and PAXG.

---

## 7. Market-Data Status DTO Behavior

Inspecting `PaperMarketDataHealthService.toItem(...)` (`lines 515–564`) and `getHealthSummary()` (`lines 312–353`):

- **Unseeded Instrument (`row == null`):** `healthStatus = UNKNOWN`, `stale = false`, `entryPermitted = false`, `overallHealthyForEntries = false`, detail = `"No persisted live/simulated market observation recorded yet."`.
- **Persisted `UNKNOWN` Row:** `entryPermitted = false` (`effectiveStatus != HEALTHY`).
- **Persisted `HEALTHY` Without Runtime Confirmation (`awaitingRestartRecovery = !isRuntimeConfirmed(e)`):** Overridden to `effectiveStatus = UNKNOWN`, `entryPermitted = false`, detail = `"Persisted HEALTHY state awaiting fresh post-restart market observation before allowing entries."`.
- **`HEALTHY` With Stale Timestamp:** Overridden to `effectiveStatus = STALE`, `stale = true`, `entryPermitted = false`.
- **`STALE` / `INVALID` / `OUTAGE`:** Exact persisted status preserved, `entryPermitted = false`.
- **Redis Unavailable (`!coord.authorizedForEntries() && coord.redisCoordinationBlocked()`):** `entryPermitted = false` on every instrument; `safetyBanner` reports `"REDIS COORDINATION UNAVAILABLE: Paper entries blocked fail-closed until Redis recovers."`.
- **Advisory-Lock Standby (`!coord.authorizedForEntries()`):** `entryPermitted = false` on every instrument; `safetyBanner` reports `"SINGLE-INSTANCE STANDBY (...): Another instance holds the active paper market-data lock; PAPER entries are blocked on this instance."`.
- **Permitted (`entryPermitted = true`):** Occurs **only** when `coordinatorAuthorized && effectiveStatus == HEALTHY && !stale && runtimeConfirmed`. Authoritative entry creation still separately checks portfolio scope/ownership, active session, emergency stops, reconciliation state, contract specs, and `PortfolioRiskManager`.

---

## 8. Frontend Status Rendering

- **`src/components/PaperOperationsPanels.tsx`:** Displays overall `Market Data Gate` (`overallHealthyForEntries ? 'HEALTHY FOR ENTRIES' : 'FAIL-CLOSED BLOCKED'`), `ChartCard` badge (`overallHealthyForEntries ? 'FEED HEALTHY' : 'ENTRY BLOCKED'`), per-instrument `healthStatus` badge (`UNKNOWN` styled muted neutral; `HEALTHY` green; degraded/outage red), and `{inst.outageCount} • {inst.entryPermitted ? 'OPEN' : 'BLOCKED'}`. `UNKNOWN` and unseeded rows render `UNKNOWN` and `• BLOCKED` with `FAIL-CLOSED BLOCKED` / `ENTRY BLOCKED`.
- **`src/pages/MarketWatchPage.tsx` + `src/components/DataStateBanner.tsx`:** When `statusData` is null, `enabled === false`, `overallState === 'DISABLED'`, or disconnected with no snapshots, `MarketWatchPage` renders `MARKET DATA NOT CONNECTED` in `PageHeader`, `StatusIndicator`, and `DataStateBanner`, and never invents synthetic BTC/ETH/PAXG prices. `RECONNECTING`, `DEGRADED`, `UNAVAILABLE`, and `STALE` states render explicit amber/red warning banners.
- **`src/components/Topbar.tsx`:** Renders live/paper safety badge and notification WebSocket status without fabricating market-data feed readiness.
- **Updated Frontend Tests (`src/pages/__tests__/phase16_4_3_9PaperOperations.test.tsx`, `src/pages/__tests__/marketWatchPage.test.tsx`):** Verified unseeded `UNKNOWN` rendering (`UNKNOWN`, `• BLOCKED`, `FAIL-CLOSED BLOCKED`, `ENTRY BLOCKED`, never `FEED HEALTHY` or `• OPEN`), Redis coordination outage rendering, and `DISABLED` / `NOT CONNECTED` Market Watch rendering without fabricated prices.

---

## 9. Redis Outage and Recovery Analysis

- **Files:** `PaperMarketDataInstanceCoordinator.java`, `PaperMarketDataHealthService.java`, `ResilientMarketDataSnapshotStore.java`, `TcpRespRedisTransport.java`
- **Previous Gap:** When `algoforge.market-data.redis.enabled=true`, Redis outage triggered `MARKET_DATA_COORDINATION_UNAVAILABLE`, **without** clearing `runtimeConfirmedExchangeTsByInstrumentId` or incrementing a coordination epoch. When Redis later resumed returning `PONG` without a MySQL advisory-lock takeover, old in-memory runtime confirmations remained intact, permitting stale pre-outage observations to look runtime-confirmed. Additionally, `recordObservation()` scheduled `markRuntimeConfirmedAfterCommit` even if `coordAuthorized` was `false`.
- **Remediation Applied:**
  1. `PaperMarketDataInstanceCoordinator` maintains `AtomicLong authorizationEpoch` and `AtomicBoolean redisPreviouslyUnavailable`.
  2. `invokeTakeoverReset()` increments `authorizationEpoch` and invokes the registered reset callback (`runtimeConfirmedExchangeTsByInstrumentId::clear`).
  3. Inside `isRedisEnabledAndUnavailable()`:
     - When Redis fails (`ping()` false/throws or transport missing), sets `redisPreviouslyUnavailable.set(true)` and calls `invokeTakeoverReset()`.
     - On the first subsequent healthy `PONG` (`redisPreviouslyUnavailable.compareAndSet(true, false)`), calls `invokeTakeoverReset()` again so runtime confirmations remain wiped across the outage-to-recovery boundary even when no MySQL lease takeover occurred.
  4. Existing paper positions are untouched during Redis outages (`assertAuthorizedForPaperEntries()` blocks **new entries** only, not open position valuation or emergency exits).

---

## 10. Runtime Confirmation Invalidation

Inside `PaperMarketDataHealthService.recordObservation()` (`lines 157–309`, `578–597`):

1. Evaluates `coordAuthorized = instanceCoordinator.inspectCoordinationStatus().authorizedForEntries()` and `startEpoch = instanceCoordinator.getAuthorizationEpoch()` **before** computing `awaitingPostRestartConfirmation` or persisting observation transitions.
2. Only calls `markRuntimeConfirmedAfterCommit(instrument.getId(), exchangeEventUtc, startEpoch)` when `coordAuthorized == true`. Thus outage-era or standby observations never arm `runtimeConfirmedExchangeTsByInstrumentId`.
3. Inside `markRuntimeConfirmedAfterCommit(...)` (`afterCommit` callback when transaction synchronization is active), re-verifies `instanceCoordinator.isAuthorizedAndUnchangedEpoch(expectedEpoch)` before putting `(instrumentId -> exchangeTimestampUtc)` into `runtimeConfirmedExchangeTsByInstrumentId`. If an outage, recovery transition, shutdown, or lease loss occurred between SQL start and commit, the confirmation is discarded fail-closed.
4. Per-instrument isolation is preserved: after Redis recovery clears `runtimeConfirmedExchangeTsByInstrumentId`, a fresh committed `BTCUSD` observation unlocks `BTC` only, while `ETH` and `PAXG` remain `BLOCKED` (`MARKET_DATA_UNSAFE_FOR_ENTRY`) until each receives a fresh committed observation.

---

## 11. Hikari Connection Ownership and Leak-Detection Analysis

- **Root Cause (Concern B):** `PaperMarketDataInstanceCoordinator.tryAcquireOrVerifyLeaseInternal()` previously called `dataSource.getConnection()`, borrowing a long-lived session from `HikariDataSource` indefinitely to hold MySQL session-scoped `GET_LOCK(lockName, 0)`. Enabling Hikari's `leak-detection-threshold` would emit false `Apparent connection leak` warnings and consume a pooled slot.
- **Remediation Applied (`PaperMarketDataInstanceCoordinator.java`):**
  1. **Dedicated Unpooled Advisory-Lock Session (`openDedicatedLeaseConnection()`, lines 331–342):** When `dataSource instanceof HikariDataSource hikari` with non-blank `jdbcUrl`, opens a dedicated JDBC connection via `DriverManager.getConnection(...)` with `autoCommit = true` directly against MySQL, leaving shared `HikariPool` connections exclusively for bounded request/transaction queries (`HikariPoolMXBean.getActiveConnections() == 0` while idle holding the lock).
  2. **Strict Hikari Leak Monitoring Preserved:** Application query monitoring via `spring.datasource.hikari.leak-detection-threshold` remains completely enabled and unweakened (`application.yml` retains `maximum-pool-size`, `minimum-idle`, `connection-timeout`; tests verify `leak-detection-threshold=1200` and `1500` with zero false leak warnings).
  3. **Shutdown Fencing (`releaseLease()`, lines 141–165):** Sets `shuttingDown = true`, `leaseHeld = false`, and `invokeTakeoverReset()` **before** executing `SELECT RELEASE_LOCK(?)` and closing the dedicated `leaseConnection`, and blocks passive re-acquisition in `tryAcquireOrVerifyLeaseInternal()`, `inspectCoordinationStatus()`, and `assertAuthorizedForPaperEntries()` until an explicit startup (`onStartupAcquireLease()`).
  4. **Operational Hikari Configuration Recommendation:** Production/staging deployments can safely enable `spring.datasource.hikari.leak-detection-threshold=5000` (or `2000`–`10000`) to catch genuine application transaction leaks without triggering false positives from the single-instance coordinator. Because `PaperMarketDataInstanceCoordinator` opens one dedicated JDBC session per backend process outside `maximum-pool-size`, database `max_connections` must accommodate `(application instances * (DB_POOL_MAX + 1))`.

---

## 12. Multi-Process Regression Results

Executed **`Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest`** (real separate JVM OS processes `Process A`, `Process B`, `Process C` + disposable MySQL `8.0.46` + `Flyway V1–V19` + `--spring.datasource.hikari.leak-detection-threshold=1500`):

| Assertion / Verification | Evidence Type | Result |
|---|---|---|
| Real separate OS PIDs (`pid != ProcessHandle.current().pid()`) | Separate OS processes + real MySQL 8.0.46 | **VERIFIED** |
| Process A holds `GET_LOCK` (`IS_USED_LOCK == connIdA`), Process B starts fenced in `STANDBY` | Separate OS processes + real MySQL 8.0.46 | **VERIFIED** |
| Abrupt `KILL CONNECTION connIdA` promotes Process B cleanly and fences reconnecting Process A into `STANDBY` with cleared confirmations | Separate OS processes + real MySQL 8.0.46 | **VERIFIED** |
| After holding advisory lock `>2000ms` with `leak-detection-threshold=1500`, `bActive == 0`, `aActive == 0`, **0** `"Apparent connection leak"` log lines across Process A & B | Separate OS processes + real MySQL 8.0.46 | **VERIFIED** |
| Process C with `TcpRespRedisTransport` against loopback RESP (`LoopbackRespMockServer`) transitions fail-closed on close (`MARKET_DATA_COORDINATION_UNAVAILABLE`) | Separate OS process + loopback RESP mock (`NOT` real Redis daemon) | **VERIFIED (Mock RESP) / Real Redis NOT VERIFIED** |

---

## 13. Concurrency and Adversarial Test Results

Executed **`Phase16_4_3_18RemediationIntegrationTest`** (`4/4` passed in `43.18s` on disposable MySQL `8.0.46`, Flyway `V1–V19`, `spring.datasource.hikari.leak-detection-threshold=1200`) and **`Phase16_4_3_16EntryGateAndLockOrderIntegrationTest`** (`3/3` passed):

| Scenario | Source Inspected | Executable Test | Real MySQL | Real Redis | Verdict |
|---|---|---|---|---|---|
| `LOW-17-01`: `resolveAmbiguousOrder` with active reservation releases `RISK_RESERVATION` via `releaseReservationForLockedPortfolio` + `reconcilePortfolio` `balanced=true` | Yes | Yes (`@Order(4)`) | Yes | N/A | **VERIFIED** |
| `LOW-17-01`: Wrong-owner attempt rolls back cleanly (`UnauthorizedOperationException`), preserving `PENDING` outbox markers, then owner retry succeeds | Yes | Yes (`@Order(4)`) | Yes | N/A | **VERIFIED** |
| `LOW-17-01`: Duplicate replay (`ORDER_NOT_AMBIGUOUS`) & 2-thread `CountDownLatch` concurrent `resolveAmbiguousOrder` (1 wins, 1 rejects, 0 deadlocks) | Yes | Yes (`@Order(4)`) | Yes | N/A | **VERIFIED** |
| `LOW-17-01`: 3-thread `CountDownLatch` contention (`resolveAmbiguousOrder` vs `evaluateEntry` vs `executeControlledPaperEmergencyClose`) — 0 deadlocks, clean reconciliation | Yes | Yes (`@Order(4)`) | Yes | N/A | **VERIFIED** |
| `LOW-17-02`: Unseeded BTC/ETH/PAXG `getHealthSummary()` -> `UNKNOWN`, `entryPermitted=false`, `overallHealthyForEntries=false` even for active leader | Yes | Yes (`@Order(1)`) | Yes | N/A | **VERIFIED** |
| `LOW-17-02`: Persisted `UNKNOWN`, unconfirmed `HEALTHY` after lease reacquire, stale `HEALTHY`, `OUTAGE`, standby, and recovered states | Yes | Yes (`@Order(1),(2)`) | Yes | N/A | **VERIFIED** |
| Concern B: Active dedicated lease connection `>1600ms` under `leak-detection-threshold=1200ms` (`activeConnections=0`, 0 `ProxyLeakTask` leak logs via `ListAppender`) | Yes | Yes (`@Order(2)`) | Yes | N/A | **VERIFIED** |
| Concern B: Abrupt `KILL CONNECTION`, standby promotion, leader fencing, `@PreDestroy` `releaseLease()` disabling authority before `RELEASE_LOCK`, and `failFastStartup=true` failure | Yes | Yes (`@Order(2)`) | Yes | N/A | **VERIFIED** |
| Concern A: Redis outage after healthy observations + outage-era observation rejected from runtime confirm + existing open position untouched + recovery **without MySQL lease takeover** blocks until fresh per-instrument observations + peer-held lock stays standby | Yes | Yes (`@Order(3)`) | Yes | **NO (`ControllableLoopbackRespServer`)** | **NOT VERIFIED AGAINST REAL REDIS** (Mock TCP RESP logic verified) |

> **Note on Transient Race Test Fix During Verification:** An initial full Maven run encountered a timing-dependent cleanup assertion in `@Order(4)` (`low1701`) solely because the test's concurrent `portfolioRiskManager.evaluateEntry(..., reserveRisk=true)` thread occasionally acquired the portfolio lock ahead of `fEmergency`, legitimately persisting an unattached standalone `"race-eval-18"` reservation. The test was updated to release `"race-eval-18"` explicitly via `portfolioRiskManager.releaseReservation(...)` whenever `evalRes.allowed()` is true, and both focused and full regression suites ran fresh after that final edit.

---

## 14. Full Java, Python and Frontend Results

All suites below were executed **fresh after the final code/test edit**:

| Suite | Command Executed | Scope / Environment | Exact Result | Duration |
|---|---|---|---|---|
| **Java Backend** | `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` | Disposable `mysqld.exe Ver 8.0.46`, Flyway `V1–V19`, Hibernate `validate`, Java `26.0.1` (target release `21`) | **`Tests run: 190, Failures: 0, Errors: 0, Skipped: 0`** + **`BUILD SUCCESS`** (`algoforge-backend-0.1.0-SNAPSHOT.jar` packaged) | `13:26 min` |
| **Python Engine** | `python -m pytest -v` (`Python 3.14.3`, `pytest 9.1.1`) in `python-engine/` | Unit + API + backtest + paper ops validation suite | **`20 passed, 1 warning`** (Starlette `httpx` deprecation warning only; 0 failed, 0 skipped) | `3.39s` |
| **Frontend Typecheck** | `npx tsc --noEmit` & `npx tsc -b --noEmit` | Full TypeScript project | **0 errors** | Included in `36s` |
| **Frontend Tests** | `npx vitest run` | React Testing Library / Vitest across 11 test files | **`Test Files 11 passed (11), Tests 35 passed (35)`** (0 failed, 0 skipped) | `14.19s` |
| **Frontend Build** | `npx vite build` | `vite v8.4.0`, `3288` modules transformed | **BUILD SUCCESS (`dist/` emitted)** | `3.54s` |

- **Separate OS Processes Tested:** Yes (`Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest`).
- **Actual MySQL Connection Termination Tested:** Yes (`KILL CONNECTION` in both single-JVM and multi-process suites).
- **Real MySQL Used:** Yes (`8.0.46`).
- **Real Redis Used:** No (unavailable on host; loopback TCP RESP mock only).

---

## 15. Database and Migration Preservation

- Migrations `V1` through `V19` are completely unmodified (`git status --short backend/src/main/resources/db/migration` shows only the pre-existing untracked `V13`–`V19` files).
- No `V20` migration was created (all Phase 16.4.3.18 fixes use existing schema and JDBC/application controls).
- `algoforge_dev` was never accessed or modified (`PORT_3306=False` throughout).
- All database tests executed exclusively on ephemeral, disposable MySQL `8.0.46` data directories cleaned up on shutdown.

---

## 16. Live-Trading Isolation

- `algoforge.exchange.delta-india.enabled` remains `false` by default.
- `algoforge.market-data.delta-india.enabled` remains `false` by default.
- `algoforge.market-data.redis.enabled` remains `false` by default.
- Python `Settings.live_trading_enabled` remains `False`.
- `LIVE_EXECUTION_CONTROL` remains unassigned.
- Zero production paper sessions created; 60-day qualification clock not started; zero exchange orders placed.

---

## 17. Git Preservation

- **Initial Baseline:** `branch=main`, `HEAD=dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `347` working-tree entries (`116` modified, `64` deleted, `167` untracked).
- Zero commits, zero pushes, zero `git reset` / `git restore` / `git clean`.
- **Files Modified in Phase 16.4.3.18 (within existing uncommitted working tree):**
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataInstanceCoordinator.java`
  - `backend/src/test/java/com/algoforge/PaperAdvisoryLockWorkerProcess.java`
  - `backend/src/test/java/com/algoforge/Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest.java`
  - `src/pages/__tests__/phase16_4_3_9PaperOperations.test.tsx`
  - `src/pages/__tests__/marketWatchPage.test.tsx`
- **Files Created in Phase 16.4.3.18 (+2 untracked files beyond initial `347`):**
  - `backend/src/test/java/com/algoforge/Phase16_4_3_18RemediationIntegrationTest.java`
  - `docs/PHASE_16_4_3_18_FINAL_RESIDUAL_SAFETY_REMEDIATION_REPORT.md`

---

## 18. Remaining Findings and Limitations

1. **Real Redis Daemon Outage/Recovery Not Verified on Host:** Because neither Redis nor Memurai/Docker/WSL Redis is installed on this Windows machine, Concern A was executed using `TcpRespRedisTransport` against an in-process loopback TCP RESP2 server (`ControllableLoopbackRespServer` / `LoopbackRespMockServer`). Before enabling `algoforge.market-data.redis.enabled=true` in staging or forward paper operations, run a real Redis 7.x outage/restart verification test against the running Spring Boot coordinator and observe fail-closed block (`MARKET_DATA_COORDINATION_UNAVAILABLE`) + post-recovery confirmation wipe (`MARKET_DATA_UNSAFE_FOR_ENTRY`) + fresh per-instrument unlock.
2. **Pre-Existing Uncommitted Repository State:** Consistent with Phase 16.4.3.18 rules, all prior uncommitted changes and migrations (`V13`–`V19`) remain unpromoted to `algoforge_dev` and uncommitted in Git awaiting explicit authorization.

---

**Phase Status:** Stopped cleanly after remediation and isolated verification per Section 14. No further implementation, independent audit, migration promotion, or paper-session startup has been performed. Awaiting explicit authorization.
