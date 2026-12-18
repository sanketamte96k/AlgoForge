# PHASE 16.4.3.14 — EMERGENCY-STOP CONCURRENCY & REMAINING SAFETY REMEDIATION REPORT

**Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)  
**Phase:** 16.4.3.14 — Emergency-Stop Concurrency & Remaining Safety Remediation  
**Baseline Re-Audit Addressed:** `PHASE_16_4_3_13_INDEPENDENT_FINAL_REMEDIATION_REAUDIT_REPORT.md`  
**Final Verdict:** `REMEDIATION COMPLETE — READY FOR INDEPENDENT RE-AUDIT`

---

## 1. Executive Summary

Phase 16.4.3.14 remediated all six findings reported in `PHASE_16_4_3_13_INDEPENDENT_FINAL_REMEDIATION_REAUDIT_REPORT.md` without modifying existing Flyway migrations `V1`–`V19`, without touching `algoforge_dev`, and without committing or reverting any pre-existing uncommitted work:

- **`M-CONC-1` (MEDIUM — Resolved):** Eliminated premature non-locking consistent reads (`userRepository.findById`) prior to lock acquisition inside `EmergencyStopService.resetEmergencyStop(...)` under MySQL `8.0.46` default `REPEATABLE READ`. Moved immutable target resolution `(portfolioId, scope)` into `readTargetTxTemplate` (`PROPAGATION_REQUIRES_NEW`, `readOnly = true`) and moved the authoritative reset into `resetTxTemplate` (`PROPAGATION_REQUIRED`), where the very first queries acquire `PESSIMISTIC_WRITE` (`FOR UPDATE`) locks in strict canonical **`Portfolio(s) (id ASC) -> EmergencyStop`** order across reset and competing writers (`PortfolioRiskManager`, `PaperOrderService`, `PaperOperationalRiskService`), closing both the MVCC snapshot window and the order/reservation TOCTOU gap cleanly without InnoDB deadlocks.
- **`M-CONC-2` (MEDIUM — Resolved):** Updated `GLOBAL` and `PAPER_ONLY` resets in `EmergencyStopService` to lock all affected portfolios deterministically (`ORDER BY id ASC FOR UPDATE`), expanded `hasPaperPortfolioExposureOrActivity(...)` to check `PENDING` `RISK_RESERVATION` outbox rows (`FOR UPDATE`) and `portfolio_transactions`, and enforced atomic all-or-nothing rejection (zero partial global reset) when any portfolio fails verification.
- **`LOW-3-NULL-PREC` (LOW — Resolved):** Created shared `ContractSpecificationValidator` and wired it into both `PortfolioRiskManager` (before risk reservation) and `PaperOrderService.createApprovedEntryOrder` (execution boundary). Explicitly rejects `null`/blank `exchangeProductId`, `productState`, `tradingStatus`, `effectiveFromUtc`, `tickSize`, `lotSize`, `minOrderQty`, `contractMultiplier`, symbol parity (`BTCUSD=27`, `ETHUSD=3136`, `PAXGUSD=123006`), scale overflows (`price <= 8`, `qty <= 12`), and tick/lot/minimum-quantity mismatches via exact `BigDecimal` arithmetic with zero silent rounding.
- **`LOW-4-DTO-DUP` (LOW — Resolved):** Replaced hardcoded `true` return arguments on the `OUT_OF_ORDER` and `DUPLICATE` branches of `PaperMarketDataHealthService.recordObservation(...)` with actual `isRuntimeConfirmed(saved)` evaluation, ensuring `entryPermitted`, `assertHealthyForEntry`, and `getHealthSummary()` stay strictly consistent and remain `false` after restart or invalid/out-of-order/duplicate sequences.
- **`LOW-4-DIST` (LOW — Resolved via Option A):** Implemented explicit **Single-Active-Instance Enforcement** via `PaperMarketDataInstanceCoordinator` using an exclusive per-schema MySQL session advisory lock (`GET_LOCK`) held on a dedicated lease connection plus fail-closed Redis `PING` gating when `algoforge.market-data.redis.enabled=true`. Standby peer instances are fenced (`MARKET_DATA_MULTI_INSTANCE_STANDBY`), expose visible restriction banners in `MarketDataHealthSummaryResponse.safetyBanner()`, and require fresh post-promotion committed observations after failover takeover. Requires no new schema migration (`V1`–`V19` preserved).
- **`LOW-1-FALLBACK` (LOW — Resolved):** Removed permissive `return true` fallback from `PaperTradingSupport.resolveEffectiveAuditRead`, `enforcePortfolioOwner`, and `enforcePortfolioReadable` so `null`, `AnonymousAuthenticationToken`, `ROLE_ANONYMOUS`, or empty-authorities contexts never authorize access or imply `AUDIT_READ`. Normalized `PaperEvidenceCollectionService.listPortfolioReports(...)` scope rejection to `BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", ...)`.

All verification suites ran fresh after the final source and test edit and passed with zero failures:
- **Java Full Suite & Package (`mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package`):** **182 / 182 passed** (`0` failures, `0` errors, `0` skips; `BUILD SUCCESS` in `16:23 min`).
- **Python Quantitative Engine (`python -m pytest -v`):** **20 / 20 passed** (`1` Starlette deprecation warning; `3.22s`).
- **Frontend (`tsc --noEmit`, `tsc -b --noEmit`, `vitest run`, `vite build`):** **`0` TypeScript errors**, **11 test files / 32 tests passed**, Vite production bundle built in `3.11s`.

---

## 2. Initial Git and Database State

- **Git Branch:** `main`
- **Git HEAD Commit:** `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`
- **Pre-Phase Working-Tree Entries:** `334` total (`113` modified, `64` deleted, `157` untracked)
- **Post-Phase Working-Tree Entries (before adding this report):** `340` total (`115` modified, `64` deleted, `161` untracked); **all prior uncommitted changes preserved**.
- **Migrations `V1`–`V19`:** `git diff -- backend/src/main/resources/db/migration` returned `0` modifications (`V1`–`V19` completely untouched; `V13`–`V19` remain pre-existing untracked files).
- **Development Database (`algoforge_dev` on `127.0.0.1:3306`):** `PORT_3306_OPEN=False` verified both before and after implementation/testing; zero connections made to `algoforge_dev`.

---

## 3. `M-CONC-1` Root Cause and Remediation

### Original Root Cause
1. Under MySQL `8.0.46` default `REPEATABLE READ` isolation, `EmergencyStopService.resetEmergencyStop(...)` executed `userRepository.findById(actorUserId)` (a non-locking consistent `SELECT`) inside the `@Transactional` boundary **before** acquiring row locks on the emergency stop or portfolio. InnoDB established its transaction MVCC read view on that first `SELECT`, causing subsequent non-locking verification queries (`portfolioTransactionRepository`, `paperTransactionRepository`, `paperOrderRepository`, `paperPositionRepository`) to read stale pre-lock data even after acquiring `FOR UPDATE`.
2. In addition, locking `EmergencyStopEventEntity` (`stop`) *before* `PortfolioEntity` (`portfolio`) inverted the lock order relative to writers (`PaperOperationalRiskService`, `EmergencyStopService.triggerEmergencyStop`), which lock `PortfolioEntity` first and then insert `PaperEmergencyCloseExecutionEntity` (acquiring an InnoDB foreign-key `S`-lock on `emergency_stop_events(id)`). Under concurrent execution (`mConc1` initial test run), this inversion triggered an InnoDB deadlock.
3. Furthermore, `PaperOrderService.createApprovedEntryOrder(...)` could lock `session` before `portfolio` or fail to re-check active `PORTFOLIO`/`GLOBAL`/`PAPER_ONLY` emergency stops under the locked portfolio row.

### Exact Behavior Before and After
- **Before:** Non-locking user lookup established an early snapshot; `resetEmergencyStop` locked `stop` then `portfolio`; verification ran unlocked queries and could miss concurrent closes/orders/reconciliations or deadlock against `PaperOperationalRiskService`.
- **After (`EmergencyStopService.java`, `PaperOrderService.java`, `PaperOperationalRiskService.java`, repositories):**
  1. `EmergencyStopService.resetEmergencyStop(...)` validates caller authentication and `KILL_SWITCH_RESET` authority **in-memory** (`enforceResetCallerAuthority(actorUserId)`) via `SecurityContextHolder` before any SQL runs.
  2. `readTargetTxTemplate` (`PROPAGATION_REQUIRES_NEW`, `readOnly = true`) fetches only the immutable routing pair `StopLockTarget(portfolioId, scope)` by `stopUuid` and commits immediately.
  3. `resetTxTemplate` (`PROPAGATION_REQUIRED`) opens the authoritative reset transaction whose **very first SQL statements** acquire `PESSIMISTIC_WRITE` (`FOR UPDATE`) locks on the affected `PortfolioEntity` row(s) (`findByIdForUpdate` or `findAllOrderByIdAscForUpdate` / `findByAccountScopeOrderByIdAscForUpdate`), and **only then** locks `EmergencyStopEventEntity` (`findByExternalUuidForUpdate`). It re-verifies `stop.getPortfolio()` and `stop.getScope()` match `lockTarget`.
  4. Only *after* those `FOR UPDATE` locks are held (establishing the InnoDB `REPEATABLE READ` snapshot post-lock) does the method load `UserEntity actor = userRepository.findById(actorUserId)`, resolve effective `AUDIT_READ` authority, check `clearanceConfirmed`, handle idempotent already-cleared replay, and verify exposure/close/reconciliation evidence using current locking reads (`findByPortfolioAndStatusInForUpdate`, `findByPortfolioAndStopOrderByLatestForUpdate`, `findByPortfolioOrderByLatestForUpdate`, `findByPortfolioIdOrderByLatestForUpdate`, `findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate`).
  5. Failed resets leave `isActive=true`, record a durable `REQUIRES_NEW` audit log (`EMERGENCY_STOP_RESET_REJECTED`) via `requiresNewTxTemplate`, and throw an explicit `BusinessRuleViolationException` without modifying orders, positions, or balances.
  6. `PaperOrderService.createApprovedEntryOrder(...)` acquires `portfolio` `FOR UPDATE` before `session` `FOR UPDATE` and re-checks active `PORTFOLIO`, `GLOBAL`, and `PAPER_ONLY` emergency stops (`existsByPortfolio_IdAndIsActiveTrue`, `existsByIsActiveTrueAndScopeIn`), throwing `EMERGENCY_LOCK_ACTIVE` even if a stale/synthetic `RiskEvaluationDecision` is supplied.

---

## 4. Lock Ordering and Transaction Design

Canonical acyclic lock hierarchy across all concurrent paths:
1. **`portfolios`** (`ORDER BY id ASC FOR UPDATE` for multi-portfolio scopes; `findByIdForUpdate` / `findByExternalUuidForUpdate` for single-portfolio paths)
2. **`emergency_stop_events`** (`findByExternalUuidForUpdate`)
3. **`paper_trading_sessions`** (`findByExternalUuidForUpdate`)
4. **`paper_orders`** (`findByIdempotencyKeyForUpdate` / `findByIdForUpdate`)
5. **Dependent execution / verification rows (`FOR UPDATE`):** `paper_emergency_close_executions` (`findByIdForUpdate`, `findByPortfolioAndStatusInForUpdate`, `findByPortfolioAndStopOrderByLatestForUpdate`, `findByPortfolioOrderByLatestForUpdate`), `paper_reconciliation_runs` (`findByPortfolioIdOrderByLatestForUpdate`), `outbox_events` (`findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate`).

### Why Multi-Step `REQUIRES_NEW` / `REQUIRED` Cannot Weaken Verification
- `readTargetTxTemplate` only resolves immutable structural routing metadata (`portfolio_id`, `scope` of the existing `emergency_stop_events` row).
- The actual verification and clearance decision executes completely inside `resetTxTemplate` (`REPEATABLE READ`), where all row/gap locks are held until commit/rollback.
- Rejection audits run inside `requiresNewTxTemplate` (`PROPAGATION_REQUIRES_NEW`) *only before throwing*, ensuring durable audit persistence (`EMERGENCY_STOP_RESET_REJECTED`) while the reset transaction itself rolls back cleanly and keeps `isActive = true`.

---

## 5. Concurrency Test Results (`Phase16_4_3_14RemediationIntegrationTest`)

Executed on isolated disposable MySQL `8.0.46` (`Isolation level: REPEATABLE_READ [default REPEATABLE_READ]`) using deterministic `CountDownLatch` synchronization barriers (not timing-only waits):

- **`mConc1EmergencyStopResetConcurrencyAndMvccSafetyUnderRepeatableRead` — PASSED:**
  - **Race 1 (`IN_PROGRESS` emergency close):** Concurrent writer holds `port` `FOR UPDATE`, commits `PaperEmergencyCloseExecutionEntity(IN_PROGRESS)`. Blocked `resetEmergencyStop` waits on `port` lock, resumes post-commit, sees the newly committed `IN_PROGRESS` row under `REPEATABLE READ`, and rejects with `EMERGENCY_CLOSE_PENDING`.
  - **Race 2 (`DISCREPANCY_BLOCKED` reconciliation):** Concurrent writer holds `port` `FOR UPDATE`, creates balance mismatch, and commits `DISCREPANCY_BLOCKED` reconciliation. Blocked `resetEmergencyStop` waits on `port` lock, resumes post-commit, and rejects with `EMERGENCY_RECONCILIATION_NOT_BALANCED`.
  - **TOCTOU boundary:** Active emergency stop blocks `paperOrderService.createApprovedEntryOrder(...)` with `EMERGENCY_LOCK_ACTIVE` even when passed an `allowed=true` `RiskEvaluationDecision`.
  - **Authoritative clearance:** Reset succeeds with `exposureReconciled=false` once persisted server-side evidence is `COMPLETED` + post-close `BALANCED` with zero open exposure or newer activity (`EMERGENCY_STOP_RESET_REJECTED` audit records persisted for prior blocked attempts).

---

## 6. `M-CONC-2` Global Reset Remediation

### Original Root Cause
Global resets (`EmergencyStopScope.GLOBAL`, `PAPER_ONLY`, `LIVE_ONLY`) locked only `EmergencyStopEventEntity` and scanned `PortfolioEntity` rows without `FOR UPDATE`, allowing concurrent exposure or missing activity checks across sibling portfolios.

### Remediation (`EmergencyStopService.java`, `PortfolioRepository.java`)
- Added canonical ascending lock queries in `PortfolioRepository`: `findAllOrderByIdAscForUpdate()` and `findByAccountScopeOrderByIdAscForUpdate(AccountScope)`.
- When `lockTarget.portfolioId() == null`:
  - `GLOBAL` locks **all** portfolios (`findAllOrderByIdAscForUpdate()`).
  - `PAPER_ONLY` locks all `PAPER` portfolios (`findByAccountScopeOrderByIdAscForUpdate(AccountScope.PAPER)`).
  - `LIVE_ONLY` locks all `LIVE` portfolios (`findByAccountScopeOrderByIdAscForUpdate(AccountScope.LIVE)`).
- Every `PAPER` portfolio with any exposure/activity is verified sequentially inside the same transaction via `verifyPaperPortfolioResetEvidence(...)`. Any single portfolio failure throws before clearing `stop`, preventing partial global resets and keeping `isActive=true`.

---

## 7. Pending Reservation and Portfolio Transaction Coverage

### Original Root Cause
`EmergencyStopService.hasPaperPortfolioExposureOrActivity(Long portfolioId)` omitted `PENDING` `RISK_RESERVATION` outbox rows and `portfolio_transactions`, allowing a global reset to skip a portfolio that held an unconsumed risk reservation or post-reconciliation ledger deposit/adjustment.

### Remediation & Test Proof
- Updated `hasPaperPortfolioExposureOrActivity(Long portfolioId)` (`EmergencyStopService.java`) to check:
  - Open paper orders (`OPEN_ORDER_STATUSES`)
  - Open paper positions (`PositionStatus.OPEN`)
  - `PENDING` `RISK_RESERVATION` outbox entries (`findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate`)
  - Any `portfolioTransactionRepository.existsByPortfolio_Id(portfolioId)`
  - Any `paperEmergencyCloseExecutionRepository` / `paperTradingSessionRepository` / `paperTransactionRepository` / `paperReconciliationRunRepository` records.
- Verified in `mConc2GlobalResetLocksAllPaperPortfoliosAndDetectsPendingReservationAndPortfolioTransactions` (**PASSED** on disposable MySQL `8.0.46`):
  - Portfolio 2 with a `PENDING` `RISK_RESERVATION` (no orders/positions yet) blocks `GLOBAL` reset with `EMERGENCY_EXPOSURE_UNRESOLVED`.
  - Clearing the reservation and posting a newer `portfolio_transactions` `DEPOSIT` after reconciliation blocks `GLOBAL` reset with `EMERGENCY_RECONCILIATION_SUPERSEDED`.
  - Reconciling Portfolio 2 cleanly and locking Portfolio 2 `FOR UPDATE` in a concurrent thread proves `GLOBAL` reset blocks waiting on Portfolio 2's `FOR UPDATE` lock before evaluating and succeeding atomically once released.

---

## 8. Contract Metadata and Order Precision Validation (`LOW-3-NULL-PREC`)

### Original Root Cause
Null contract metadata fields (`exchangeProductId`, `productState`, `tradingStatus`) and non-conforming tick/lot/quantity precision could bypass pre-reservation checks or defer rejection.

### Remediation
Created `ContractSpecificationValidator.java` (`validateAuthoritativeMetadata`, `validateOrderPrecision`, `toCanonicalApprovedSymbol`) and wired it into both `PortfolioRiskManager` (before creating any risk reservation) and `PaperOrderService.createApprovedEntryOrder` (execution boundary):
- **`validateAuthoritativeMetadata(...)`:** Immediately rejects `null` `spec`, instrument mismatch (`CONTRACT_SPEC_INSTRUMENT_MISMATCH`), blank `exchangeSymbol` (`CONTRACT_SPEC_METADATA_INCOMPLETE`), symbols outside `{BTCUSD, ETHUSD, PAXGUSD}` (`UNSUPPORTED_CONTRACT_SYMBOL`), instrument-symbol mismatch (`CONTRACT_SPEC_SYMBOL_MISMATCH`), `null` `exchangeProductId` (`CONTRACT_SPEC_METADATA_INCOMPLETE`), wrong Delta product ID vs `BTCUSD=27` / `ETHUSD=3136` / `PAXGUSD=123006` (`CONTRACT_SPEC_PRODUCT_ID_MISMATCH`), `null`/blank or non-`live` `productState` (`CONTRACT_SPEC_METADATA_INCOMPLETE` / `CONTRACT_SPEC_INACTIVE`), `null`/blank or non-`operational` `tradingStatus`, `null`/future `effectiveFromUtc`, non-null `effectiveToUtc` (`CONTRACT_SPEC_EXPIRED`), non-positive/null `contractMultiplier` / `tickSize` / `lotSize` / `minOrderQty`, and settlement currency mismatch (`SETTLEMENT_CURRENCY_MISMATCH`).
- **`validateOrderPrecision(...)`:** Enforces exact `BigDecimal` divisibility (`remainder(step) == 0` via `stripTrailingZeros`) for `price` and optional/required `stopLossPrice` against `tickSize`, `quantity` against `lotSize`, `quantity >= minOrderQty`, max scale (`price <= 8`, `quantity <= 12`), and strictly positive bounds — never silently rounding inputs.
- **Note on existing test fixtures:** Existing integration test helpers in `PaperTradingServiceIntegrationTest`, `RiskServiceIntegrationTest`, `Phase16_4_3_12RemediationIntegrationTest`, and `NotificationProducerAndOutboxDispatcherIntegrationTest` were updated to populate valid V14 contract metadata (`exchangeProductId`, `productState="live"`, `tradingStatus="operational"`, non-colliding `effectiveFromUtc`) without weakening production checks.
- **Tests Proving Fix:**
  - `ContractSpecificationValidatorUnitTest` (**2 / 2 passed**)
  - `Phase16_4_3_14RemediationIntegrationTest.low3NullContractMetadataAndOrderPrecisionFailClosedBeforeReservation` (**passed**; verifies `CONTRACT_SPEC_METADATA_INCOMPLETE`, `ORDER_PRICE_TICK_MISMATCH`, `ORDER_QUANTITY_LOT_MISMATCH` and confirms zero `PENDING` `RISK_RESERVATION` outbox rows are created).

---

## 9. Market-Data DTO Consistency (`LOW-4-DTO-DUP`)

### Original Root Cause
In `PaperMarketDataHealthService.recordObservation(...)`, the `OUT_OF_ORDER` and `DUPLICATE` early-return branches passed hardcoded `true` for the `runtimeConfirmed` parameter of `toItem(...)`, allowing `entryPermitted` in the returned `InstrumentFeedHealthItem` DTO to report `true` even before post-restart runtime confirmation existed.

### Remediation & Tests
- Updated both branches (`PaperMarketDataHealthService.java`, lines `218` and `227`) to call `toItem(saved, nowUtc, isRuntimeConfirmed(saved), coordAuthorized)`, and explicitly pass `false` on `OUTAGE`, `INVALID`, and `STALE` branches (`lines 178, 201, 248`).
- Verified in:
  - `PaperMarketDataHealthRestartUnitTest` (**2 / 2 passed** — explicitly asserts `dupItem.entryPermitted() == false`, `oooItem.entryPermitted() == false`, and `getHealthSummary().overallHealthyForEntries() == false` after restart replay before a valid fresh observation).
  - `Phase16_4_3_14RemediationIntegrationTest.low4SingleInstanceEnforcementFailoverRollbackDtoAndRedisFailure` (**passed**).

---

## 10. Single-Instance Enforcement Decision (`LOW-4-DIST`)

### Decision: **Option A — Explicit Single-Active-Instance Enforcement**
Multi-instance horizontal paper entry execution is **explicitly unsupported** in the current deployment topology. Rather than introducing distributed consensus tables or relying on documentation warnings, `PaperMarketDataInstanceCoordinator.java` enforces single-active-instance coordination deterministically:
1. **Exclusive MySQL Session Advisory Lock:** Uses a per-schema SHA-256-derived MySQL advisory lock name (`af:pmd:<32-hex>`) acquired via `SELECT GET_LOCK(?, 0)` on a dedicated JDBC connection outside Hibernate JPA transactions (`IS_USED_LOCK(?) = CONNECTION_ID()` verified on subsequent checks). No schema migration was required (`V1`–`V19` preserved).
2. **Startup / Deployment Guard:** Supports `algoforge.paper.single-instance-enforcement.enabled` (default `true`) and optional `algoforge.paper.single-instance-enforcement.fail-fast-startup` (default `false` so standby nodes remain inspectable while fenced, or `true` to abort boot).
3. **Fail-Closed Fencing on Standby & Redis Outage:** `assertAuthorizedForPaperEntries()` (invoked by `PaperMarketDataHealthService.assertHealthyForEntry`) blocks standby instances with `MARKET_DATA_MULTI_INSTANCE_STANDBY` and blocks Redis-enabled instances when `redisTransport.ping()` fails or throws with `MARKET_DATA_COORDINATION_UNAVAILABLE`.
4. **Health Summary Visibility & Failover Reset:** `MarketDataHealthService.getHealthSummary()` surfaces the restriction in `MarketDataHealthSummaryResponse.safetyBanner()` (`SINGLE-INSTANCE STANDBY (...)` / `REDIS COORDINATION UNAVAILABLE (...)`). On lease release, loss, or acquisition/takeover (`onLeaseTakeoverResetCallback`), the local `runtimeConfirmedExchangeTsByInstrumentId` map is cleared so promoted instances start unconfirmed (`MARKET_DATA_UNSAFE_FOR_ENTRY`) until fresh valid observations commit.
5. **Startup Telemetry Purity:** During normal or standby Spring context startup (`@PostConstruct`), `PaperMarketDataInstanceCoordinator` emits structured SLF4J logs (`log.warn` on standby/Redis failures) rather than writing rows to `service_health_events`, keeping read-only schema-validation tests and monitoring baselines clean.

### Tests Proving Option A
Verified in `Phase16_4_3_14RemediationIntegrationTest.low4SingleInstanceEnforcementFailoverRollbackDtoAndRedisFailure` (**passed**):
- Rolled-back transaction observation does **not** populate `runtimeConfirmedExchangeTsByInstrumentId`.
- Simulated Instance 2 against the same live MySQL `DataSource` fails to acquire `GET_LOCK`, reports `authorizedForEntries() == false`, displays `SINGLE-INSTANCE STANDBY` in `getHealthSummary().safetyBanner()`, and fails `assertHealthyForEntry` with `MARKET_DATA_MULTI_INSTANCE_STANDBY`.
- Releasing Instance 1 allows Instance 2 takeover; pre-existing persisted `HEALTHY` status still rejects with `MARKET_DATA_UNSAFE_FOR_ENTRY` and duplicate/out-of-order replays return `entryPermitted=false` until a new valid observation commits on Instance 2.
- Simulated enabled+unreachable Redis transport rejects with `MARKET_DATA_COORDINATION_UNAVAILABLE`.

---

## 11. Authorization Fallback Remediation (`LOW-1-FALLBACK`)

### Original Root Cause
`PaperTradingSupport` could implicitly treat missing or empty authentication contexts permissively, and `PaperEvidenceCollectionService.listPortfolioReports(...)` used an inconsistent exception type for non-`PAPER` portfolios compared to `listPortfolioEvidence(...)`.

### Remediation & Tests
- Updated `PaperTradingSupport.java` (`enforcePortfolioOwner`, `enforcePortfolioReadable`, `resolveAuthenticatedUserId`, `resolveEffectiveAuditRead`):
  - Enforces `isNonAnonymousAuthenticatedWithAuthorities(auth)` requiring `auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken) && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()` with no `ROLE_ANONYMOUS` grant.
  - `resolveEffectiveAuditRead(boolean requestedCanAuditRead)` returns `false` unless `requestedCanAuditRead == true` **and** a non-anonymous authenticated context explicitly contains `RbacConstants.PERM_AUDIT_READ`. Zero `return true` fallback paths remain.
  - Direct unproxied service invocations fail identically (`UnauthorizedOperationException`).
- Normalized `PaperEvidenceCollectionService.listPortfolioReports(...)` (lines `238-242`) and `listPortfolioEvidence(...)` (`Locale.ROOT` category normalization, lines `219-221`) to throw `BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", ...)` on non-`PAPER` portfolios.
- Verified in `Phase16_4_3_14RemediationIntegrationTest.low1DirectAndProxiedServiceAuthorizationEliminatesFallbackAndNormalizesReportException` (**passed** across `null` SecurityContext, `AnonymousAuthenticationToken`, empty-authorities context, non-owner without `AUDIT_READ`, owner, non-owner with `AUDIT_READ`, direct unproxied target vs Spring AOP proxy, and `LIVE` portfolio `PAPER_SCOPE_REQUIRED`).

---

## 12. Cross-Component Regression Coverage

All 14 mandatory cross-component scenarios from Phase 16.4.3.14 are verified end-to-end across `Phase16_4_3_14RemediationIntegrationTest`, `Phase16_4_3_12RemediationIntegrationTest`, `PaperMarketDataHealthRestartUnitTest`, `ContractSpecificationValidatorUnitTest`, `RiskServiceIntegrationTest`, and `PaperTradingServiceIntegrationTest`:
1. Emergency reset racing with new order creation (`mConc1`, `toctou-key-1` -> `EMERGENCY_LOCK_ACTIVE`).
2. Emergency reset racing with reservation creation (`mConc2` `PENDING RISK_RESERVATION` -> `EMERGENCY_EXPOSURE_UNRESOLVED`).
3. Global reset with one portfolio containing pending reservation (`mConc2` -> `EMERGENCY_EXPOSURE_UNRESOLVED`).
4. Global reset with one portfolio containing post-reconciliation `portfolio_transactions` `DEPOSIT` (`mConc2` -> `EMERGENCY_RECONCILIATION_SUPERSEDED`).
5. Reset with stale reconciliation evidence (`Phase16_4_3_12RemediationIntegrationTest` + `EmergencyStopService` checks).
6. Reset with incomplete emergency close (`mConc1` `IN_PROGRESS` close -> `EMERGENCY_CLOSE_PENDING`).
7. Missing portfolio balance during reconciliation/reset (`Phase16_4_3_12RemediationIntegrationTest`).
8. Invalid contract precision before reservation (`low3` + `ContractSpecificationValidatorUnitTest` -> `ORDER_PRICE_TICK_MISMATCH`, `ORDER_QUANTITY_LOT_MISMATCH` with zero `PENDING` reservation).
9. Null contract metadata before reservation (`low3` + `ContractSpecificationValidatorUnitTest` -> `CONTRACT_SPEC_METADATA_INCOMPLETE`).
10. Market-data restart followed by duplicate observation (`low4` + `PaperMarketDataHealthRestartUnitTest`).
11. Market-data restart followed by out-of-order observation (`low4` + `PaperMarketDataHealthRestartUnitTest`).
12. Two instances with inconsistent runtime confirmation (`low4` `coord2` standby + failover takeover).
13. Anonymous direct service call (`low1` `AnonymousAuthenticationToken` + `SecurityContextHolder.clearContext()` on `unwrapTarget(...)`).
14. Non-owner access with and without `AUDIT_READ` (`low1`).

---

## 13. Java Targeted Test Results

All 7 targeted test classes ran inside the final fresh Maven run after the last edit (`task-9859`):

| Test Class | Tests Run | Failures | Errors | Skipped | Elapsed | Result |
|---|---:|---:|---:|---:|---:|---|
| `ContractSpecificationValidatorUnitTest` | 2 | 0 | 0 | 0 | 0.039 s | PASS |
| `PaperMarketDataHealthRestartUnitTest` | 2 | 0 | 0 | 0 | 0.780 s | PASS |
| `Phase16_4_3_12RemediationIntegrationTest` | 4 | 0 | 0 | 0 | 29.63 s | PASS |
| `Phase16_4_3_14RemediationIntegrationTest` | 5 | 0 | 0 | 0 | 28.45 s | PASS |
| `RiskServiceIntegrationTest` | 1 | 0 | 0 | 0 | 27.55 s | PASS |
| `PaperTradingServiceIntegrationTest` | 1 | 0 | 0 | 0 | 29.49 s | PASS |
| `Phase16_4_3_9ForwardOperationsIntegrationTest` | 1 | 0 | 0 | 0 | 27.75 s | PASS |
| **Targeted Subtotal** | **16** | **0** | **0** | **0** | — | **PASS** |

---

## 14. Full Java Test and Package Results

**Command:**
```powershell
mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package
```
**Observed Output (`steps/9859/output.txt`):**
- **Total Tests Run:** `182`
- **Failures:** `0`
- **Errors:** `0`
- **Skipped:** `0`
- **Build Status:** `BUILD SUCCESS` (`jar` + `spring-boot:repackage` completed; artifact `backend/target/algoforge-backend-0.1.0-SNAPSHOT.jar`)
- **Duration:** `16:23 min` (`Finished at: 2026-12-15T11:23:50+05:30`)

---

## 15. Python Quantitative Engine Test Results

**Command:**
```powershell
Set-Location python-engine; & "C:\Users\Sanket Amte\AppData\Local\Programs\Python\Python314\python.exe" -m pytest -v
```
**Observed Output:**
- **Collected / Passed:** `20 passed, 1 warning in 3.22s` (exit code `0`)
- **Failures / Errors / Skipped:** `0` / `0` / `0`
- **Warning:** Pre-existing `StarletteDeprecationWarning` from `fastapi/testclient.py`.

---

## 16. Frontend Test and Build Results

**Observed Output (`task-9886`):**
- `npx tsc --noEmit`: exit `0` (`0` errors)
- `npx tsc -b --noEmit`: exit `0` (`0` errors)
- `npx vitest run`: `Test Files 11 passed (11)`, `Tests 32 passed (32)`, Duration `10.99s` (exit `0`)
- `npx vite build`: `3288 modules transformed`, `✓ built in 3.11s` (exit `0`)

---

## 17. Disposable Database Verification

- Every integration test class (`Phase16_4_3_14RemediationIntegrationTest`, `RiskServiceIntegrationTest`, `PaperTradingServiceIntegrationTest`, etc.) plus `DisposableSchemaValidationMySqlSupport` booted isolated ephemeral `mysqld.exe` (`MySQL 8.0.46`) processes on random localhost ports, validated all **19** Flyway migrations (`V1`–`V19`), ran Hibernate `ddl-auto=validate`, confirmed `Isolation level: REPEATABLE_READ [default REPEATABLE_READ]`, and shut down & deleted temporary data directories on teardown.
- Port check (`127.0.0.1:3306`) returned `PORT_3306_OPEN=False`; `algoforge_dev` was untouched.

---

## 18. Live-Trading Isolation

Verified active safety invariants across codebase, configuration, and tests:
- `algoforge.exchange.delta-india.enabled=false`
- `algoforge.market-data.delta-india.enabled=false`
- `algoforge.quant-engine.enabled=false`
- `LIVE_EXECUTION_CONTROL` remains unassigned; `PaperOrderService` rejects non-`PAPER` portfolios (`PAPER_SCOPE_REQUIRED`).
- No Delta private trading credentials configured; no 60-day production qualification clock started; no live exchange orders placed.

---

## 19. Git Preservation

- Zero destructive Git commands (`reset`, `restore`, `clean`, `commit`, `push`) executed.
- All pre-existing working-tree modifications (`113`+) and deletions (`64`) preserved cleanly.
- Phase 16.4.3.14 touched/created files:
  - **Main Java Modified/Created:** `EmergencyStopService.java`, `PortfolioRiskManager.java`, `ContractSpecificationValidator.java` (new), `PaperOrderService.java`, `PaperOperationalRiskService.java`, `PaperTradingSupport.java`, `PaperEvidenceCollectionService.java`, `PaperMarketDataHealthService.java`, `PaperMarketDataInstanceCoordinator.java` (new), plus supporting repositories (`PortfolioRepository.java`, `PaperReconciliationRunRepository.java`, `PaperEmergencyCloseExecutionRepository.java`, `EmergencyStopEventRepository.java`, `PaperTradingSessionRepository.java`, `OutboxEventRepository.java`).
  - **Tests Modified/Created:** `Phase16_4_3_14RemediationIntegrationTest.java` (new), `ContractSpecificationValidatorUnitTest.java` (new), `PaperMarketDataHealthRestartUnitTest.java` (extended), plus test contract-spec fixture updates in `Phase16_4_3_12RemediationIntegrationTest.java`, `RiskServiceIntegrationTest.java`, `PaperTradingServiceIntegrationTest.java`, `NotificationProducerAndOutboxDispatcherIntegrationTest.java`, `Phase16_4_3_10HardeningIntegrationTest.java`, `Phase16_4_3_8EndToEndLifecycleIntegrationTest.java`, and `Phase16_4_3_9ForwardOperationsIntegrationTest.java`.
  - **Report Created:** `docs/PHASE_16_4_3_14_EMERGENCY_STOP_AND_SAFETY_REMEDIATION_REPORT.md`.

---

## 20. Remaining Limitations and Risks

- **No Remaining `CRITICAL`, `HIGH`, or `MEDIUM` Findings:** All reported `M-CONC-1`, `M-CONC-2`, `LOW-3-NULL-PREC`, `LOW-4-DTO-DUP`, `LOW-4-DIST`, and `LOW-1-FALLBACK` findings are resolved and verified against real MySQL `8.0.46` `REPEATABLE READ`.
- **Single-Instance Operational Constraint (Expected under Option A — Informational / Low):** Multi-node active-active paper entry execution is intentionally unsupported and fenced via MySQL `GET_LOCK`; scaling horizontally beyond one active paper-entry backend instance in the future would require moving runtime confirmation to a distributed Redis epoch protocol (Option B).
- **Pre-Existing Deprecation Warnings (Informational / Low):** Unchanged compiler/test deprecation notices remain in `PythonQuantEngineClient.java` (Java compilation note) and `fastapi.testclient` (`StarletteDeprecationWarning` in `pytest`).

---

## Final Verdict

**REMEDIATION COMPLETE — READY FOR INDEPENDENT RE-AUDIT**
