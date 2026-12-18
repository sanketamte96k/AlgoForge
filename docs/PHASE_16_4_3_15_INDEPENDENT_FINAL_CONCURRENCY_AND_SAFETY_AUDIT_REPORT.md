# PHASE 16.4.3.15 — INDEPENDENT FINAL CONCURRENCY & SAFETY RE-AUDIT REPORT

**Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)  
**Phase:** 16.4.3.15 — Independent Final Concurrency & Operational Safety Re-Audit  
**Audited Implementation:** Phase 16.4.3.14 Remediation (`PHASE_16_4_3_14_EMERGENCY_STOP_AND_SAFETY_REMEDIATION_REPORT.md`)  
**Audit Date:** 2026-12-15  
**Final Verdict:** `APPROVED WITH CONDITIONS`

---

## 1. Executive Summary

An independent, strictly read-only source, database, concurrency, authorization, and full-suite regression audit of AlgoForge was executed after Phase 16.4.3.14. All Phase 16.4.3.14 fixes for `M-CONC-1`, `M-CONC-2`, `LOW-3-NULL-PREC`, `LOW-4-DTO-DUP`, `LOW-4-DIST` (Option A), and `LOW-1-FALLBACK` were confirmed present in source code and verified with freshly executed test suites:

- **Zero `CRITICAL`, `HIGH`, or `MEDIUM` findings** remain on emergency-stop MVCC/concurrency, global reset synchronization, contract specification metadata/precision before reservation, market-data DTO consistency, or authentication/audit fallback.
- **Fresh Independent Verification Passed Across All Stacks (no Phase 14 reuse):**
  - **Java (`mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package`):** **182 / 182 passed** (`0` failures, `0` errors, `0` skips; `BUILD SUCCESS` in `16:19 min`), executed against disposable `MySQL 8.0.46` under actual `REPEATABLE_READ` isolation.
  - **Python (`python -m pytest -v`):** **20 / 20 passed** (`1` pre-existing `StarletteDeprecationWarning`; `2.67s`).
  - **Frontend (`tsc --noEmit`, `tsc -b --noEmit`, `vitest run`, `vite build`):** **`0` TypeScript errors**, **11 test files / 32 tests passed** (`11.98s`), Vite production build succeeded (`2.95s`).
- **Three `LOW` findings were newly observed during independent source inspection** (`LOW-15-ENTRY-GATE`, `LOW-15-CANCEL-LOCK-ORDER`, `LOW-15-ADVISORY-TEST-SCOPE`). None create an active emergency-stop reset bypass or dual-instance split-brain under standard controller-mediated single-instance operation, so the platform is **`APPROVED WITH CONDITIONS`** for controlled forward `PAPER` operations subject to explicit deployment conditions below.
- **No authorization is granted by this audit** to apply migrations to `algoforge_dev`, create production paper sessions, start the 60-day qualification clock, or enable live trading.

---

## 2. Audit Scope and Baseline

- **Audit Mode:** Strictly read-only inspection + disposable MySQL test execution; zero production source, test, migration (`V1`–`V19`), or configuration files were modified.
- **Git Baseline (Before Audit):** Branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `341` working-tree entries (`115` modified, `64` deleted, `162` untracked).
- **Development Database Check:** `127.0.0.1:3306` unreachable (`PORT_3306_OPEN=False`) before and after audit; `algoforge_dev` untouched.

---

## 3. Emergency-Stop Reset Transaction Sequence

Inspected `EmergencyStopService.java` (`lines 233-373`), `RiskController.java` (`lines 330-356`), `RiskDtos.java`, and repositories:
1. Controller `RiskController.resetEmergencyStop` derives `canAuditRead` solely from `principal.authorities()` (`hasAuditRead(principal)`), ignoring any client belief, and passes the parsed `stopUuid` and request to `EmergencyStopService.resetEmergencyStop(...)`.
2. **No outer `@Transactional`:** Both `resetEmergencyStop` overloads carry `@PreAuthorize("hasAuthority('KILL_SWITCH_RESET')")` without `@Transactional`.
3. **In-memory security validation first (`enforceResetCallerAuthority`):** Rejects null/unauthenticated contexts, missing `KILL_SWITCH_RESET`, or `AuthenticatedUserPrincipal.userId() != actorUserId` before any database connection or transaction opens.
4. **Separate routing lookup (`readTargetTxTemplate` — `PROPAGATION_REQUIRES_NEW`, `readOnly = true`):** Reads `emergency_stop_events` by `externalUuid` solely to obtain `StopLockTarget(portfolioId, scope)`, then commits immediately. No data from `readTargetTxTemplate` is trusted as clearance evidence.
5. **Authoritative reset transaction (`resetTxTemplate` — `PROPAGATION_REQUIRED`):**
   - Query 1: Acquires `PESSIMISTIC_WRITE` (`FOR UPDATE`) locks on affected `portfolios` row(s) (`findByIdForUpdate`, `findAllOrderByIdAscForUpdate`, `findByAccountScopeOrderByIdAscForUpdate`).
   - Query 2: Acquires `PESSIMISTIC_WRITE` (`FOR UPDATE`) lock on `emergency_stop_events` (`findByExternalUuidForUpdate`) and re-verifies immutable structural parity: `actualPortfolioId` equals `lockTarget.portfolioId()` and `stop.getScope() == lockTarget.scope()`, throwing `EMERGENCY_STOP_TARGET_CHANGED` otherwise.
   - Query 3+: Loads `UserEntity actor` (`userRepository.findById`), checks ownership/`effectiveAuditRead`, checks `clearanceConfirmed`, handles idempotent replay (`!stop.getIsActive()`), and executes verification (`verifyServerSideResetEvidence` / `verifyPaperPortfolioResetEvidence`).
6. **Durable rejection audit:** Every business-rule rejection invokes `rejectReset(...) -> recordRejectedResetAudit(...)` inside `requiresNewTxTemplate` (`PROPAGATION_REQUIRES_NEW`) before throwing, committing `EMERGENCY_STOP_RESET_REJECTED` independently while rolling back `resetTxTemplate` and leaving `isActive = true`.

### Challenge Check A.1 Verdict
- Target cannot be confused or substituted between `readTargetTxTemplate` and `resetTxTemplate` because `actualPortfolioId` and `scope` are re-verified under `stop` `FOR UPDATE`, `ResetEmergencyStopRequest.exposureReconciled` is ignored, and ownership + `KILL_SWITCH_RESET` + `AUDIT_READ` are enforced strictly after locking. **Source inspection: VERIFIED.**

---

## 4. MySQL MVCC Verification

- **Verified via live disposable `MySQL 8.0.46` logs (`steps/9972/output.txt`):** Hibernate/Hikari reported `Isolation level: REPEATABLE_READ [default REPEATABLE_READ]`.
- Because `resetTxTemplate` runs zero non-locking `SELECT`s ahead of `FOR UPDATE` locks on `portfolios` and `emergency_stop_events`, InnoDB creates its consistent-read snapshot only after blocking and acquiring all portfolio and stop locks.
- Dependent verification reads in `verifyPaperPortfolioResetEvidence`:
  - `findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate("RISK_RESERVATION", ...)` -> `FOR UPDATE` current read.
  - `findByPortfolioAndStatusInForUpdate` / `findByPortfolioAndStopOrderByLatestForUpdate` / `findByPortfolioOrderByLatestForUpdate` -> `FOR UPDATE` current reads.
  - `findByPortfolioIdOrderByLatestForUpdate` -> `FOR UPDATE` current read.
  - Consistent-read queries (`countBy...` open orders/positions and `existsBy...After` newer activity) execute *under* the portfolio `FOR UPDATE` lock; because all entry/session/balance/reservation/close/reconciliation writers also lock `portfolios` (`FOR UPDATE`) first (except cancel/fill/exit child-first paths analyzed in Section 5), concurrent writers commit before the portfolio lock transfers to reset, so reset's post-lock `REPEATABLE READ` snapshot sees every committed change.
- **Executable test proof (`Phase16_4_3_14RemediationIntegrationTest.mConc1EmergencyStopResetConcurrencyAndMvccSafetyUnderRepeatableRead` — PASSED):** Barrier-synchronized (`CountDownLatch`) concurrency races confirmed reset waits on `portfolios` `FOR UPDATE` and immediately sees both a concurrently committed `IN_PROGRESS` emergency close (`EMERGENCY_CLOSE_PENDING`) and a concurrently committed `DISCREPANCY_BLOCKED` reconciliation (`EMERGENCY_RECONCILIATION_NOT_BALANCED`).

---

## 5. Lock Ordering and Deadlock Analysis

Inspected lock acquisition sequences across all relevant services:

| Flow / Method | Lock Acquisition Order Observed |
|---|---|
| `EmergencyStopService.resetEmergencyStop` | `portfolios (id ASC)` -> `emergency_stop_events` -> (`outbox_events` / `paper_emergency_close_executions` / `paper_reconciliation_runs`) |
| `EmergencyStopService.triggerEmergencyStop` | `portfolios` -> insert `emergency_stop_events` (new row) |
| `PaperOrderService.createApprovedEntryOrder` | `portfolios` -> `paper_trading_sessions` -> `paper_orders` |
| `PortfolioRiskManager.evaluateEntry` | `portfolios` -> `portfolio_balances` -> `outbox_events` (`risk-res:...`) |
| `PortfolioRiskManager.releaseReservation` | `portfolios` -> `outbox_events` (`risk-res:...`) |
| `PaperOperationalRiskService` (Phases 1–4) | `portfolios` -> `paper_orders` / `paper_positions` -> `outbox_events` / `paper_emergency_close_executions` |
| `PaperOperationalReconciliationService.runOperationalReconciliation` | `portfolios` (`findByExternalUuidForUpdate`) |
| `PaperOperationsOrchestrationService.recoverSessionsAfterRestart` | `portfolios` (`findByExternalUuidForUpdate`) |
| `PaperOrderService.cancelOrder` *(Observed Exception)* | `paper_orders` (`findByExternalUuidForUpdate`) -> `portfolios` (`findByIdForUpdate`) |
| `PaperOrderService.createExitOrder` *(Observed Exception)* | `paper_positions` (`findByExternalUuidForUpdate`) -> `portfolios` (`findByIdForUpdate`) |
| `PaperExecutionSimulator.simulateExecution` -> `PaperFillService.applySimulatedFill` *(Observed Exception)* | `paper_orders` (`findByExternalUuidForUpdate`) -> `portfolios` (`findByIdForUpdate`) -> `paper_trading_sessions` -> `outbox_events` |

**Analysis:**
- `resetEmergencyStop` is **acyclic (`Portfolio -> Stop`)** relative to `triggerEmergencyStop`, `PaperOperationalRiskService`, `PortfolioRiskManager`, `PaperOrderService.createApprovedEntryOrder`, and `PaperOperationalReconciliationService` — eliminating the InnoDB FK `S`-lock deadlock between `reset` and `PaperOperationalRiskService`.
- **Observed Minor Inversion (`LOW-15-CANCEL-LOCK-ORDER`):** `cancelOrder`, `createExitOrder`, and `simulateExecution` lock `paper_orders`/`paper_positions` *before* `portfolios`, whereas `PaperOperationalRiskService` emergency close locks `portfolios` *before* `paper_orders`/`paper_positions`. Racing those two paths concurrently can cause a retryable InnoDB deadlock exception on cancel/fill/exit (never clearing an emergency lock, and safely handled without ledger corruption).

---

## 6. Entry/Reset Concurrency Results

Verified across `PaperTradingService.submitEntrySignal`, `PortfolioRiskManager.evaluateEntry`, and `PaperOrderService.createApprovedEntryOrder`:
1. Inside `PaperOrderService.createApprovedEntryOrder`, after locking `portfolios` `FOR UPDATE` and `paper_trading_sessions` `FOR UPDATE`, lines `165-172` explicitly re-check `emergencyStopRepository.existsByPortfolio_IdAndIsActiveTrue(portfolio.getId())` and `emergencyStopRepository.existsByIsActiveTrueAndScopeIn(List.of(GLOBAL, PAPER_ONLY))`, throwing `EMERGENCY_LOCK_ACTIVE`.
2. Thus, even if an operator invokes `createApprovedEntryOrder` with a previously issued or synthetic `allowed=true` `RiskEvaluationDecision` while an emergency stop holds, order persistence fails closed under the portfolio lock. Existing open positions are untouched (`verifyPaperPortfolioResetEvidence` blocks reset if any `OPEN` position remains).
3. **Executable Test Status:**
   - Entry order creation vs active emergency stop + synthetic `RiskEvaluationDecision`: **Reproduced & PASSED** (`mConc1` `toctou-key-1`).
   - Concurrent `IN_PROGRESS` emergency close vs reset & `DISCREPANCY_BLOCKED` recon vs reset: **Reproduced & PASSED** (`mConc1`).
   - Concurrent `GLOBAL` reset waiting on `Port2` `FOR UPDATE` lock + `PENDING RISK_RESERVATION` + post-recon `portfolio_transactions`: **Reproduced & PASSED** (`mConc2`).
   - Dual entries competing against reset / concurrent reservation release vs reset / fill processing vs reset: **Verified by source inspection** (all acquire `portfolio` `FOR UPDATE` first except `simulateExecution` `paper_orders -> portfolios` which cannot insert new entry orders or clear emergency stops).

---

## 7. Global Reset Synchronization Results

Inspected `EmergencyStopService.java` (`lines 269-280`, `398-428`) and `PortfolioRepository.java`:
- `GLOBAL`: locks **all** portfolios via `findAllOrderByIdAscForUpdate()`.
- `PAPER_ONLY`: locks all `PAPER` portfolios via `findByAccountScopeOrderByIdAscForUpdate(AccountScope.PAPER)`.
- `LIVE_ONLY`: locks all `LIVE` portfolios via `findByAccountScopeOrderByIdAscForUpdate(AccountScope.LIVE)`. Under InnoDB `REPEATABLE READ`, locking scans acquire next-key/supremum locks blocking new portfolio inserts into matching scope/all rows until commit.
- Loops sequentially over every `PAPER` portfolio with `hasPaperPortfolioExposureOrActivity(p.getId()) == true`; any single portfolio rejection throws `BusinessRuleViolationException`, rolling back the entire reset transaction atomically (`isActive` remains `true`, zero partial resets).
- `LIVE_ONLY` checks `PENDING` `RISK_RESERVATION` on `LIVE` portfolios (`findAll`/`LIVE` loop) without misclassifying or exposing `PAPER` accounting.

---

## 8. Complete Exposure and Activity Detection

Inspected `EmergencyStopService.hasPaperPortfolioExposureOrActivity(Long portfolioId)` (`lines 430-442`):
- Checks all 8 persistence sources:
  1. `paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(portfolioId, OPEN_ORDER_STATUSES)`
  2. `paperPositionRepository.countByPortfolio_IdAndStatusIn(portfolioId, List.of(PositionStatus.OPEN))`
  3. `!outboxEventRepository.findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate("RISK_RESERVATION", portfolioId, OutboxPublishStatus.PENDING).isEmpty()`
  4. `portfolioTransactionRepository.existsByPortfolio_Id(portfolioId)`
  5. `!paperEmergencyCloseExecutionRepository.findByPortfolioOrderByLatestForUpdate(portfolioId, PageRequest.of(0, 1)).isEmpty()`
  6. `paperTradingSessionRepository.existsByPortfolio_Id(portfolioId)`
  7. `paperTransactionRepository.existsByPortfolio_Id(portfolioId)`
  8. `!paperReconciliationRunRepository.findByPortfolioIdOrderByLatestForUpdate(portfolioId, PageRequest.of(0, 1)).isEmpty()`
- Note on outbox states: Released reservations transition `PENDING -> PUBLISHED` (`PortfolioRiskManager.releaseReservation` line `918`, `releasePaperReservationIfActive` line `997`), so released reservations no longer appear as `PENDING` blockers, while active unconsumed reservations block reset cleanly (`EMERGENCY_EXPOSURE_UNRESOLVED`).
- Note on `portfolio_transactions`: Post-reconciliation `DEPOSIT`/ledger entries trigger `portfolioTransactionRepository.existsByPortfolio_IdAndOccurredAtUtcAfter(portfolioId, reconAt)` -> `EMERGENCY_RECONCILIATION_SUPERSEDED` (verified executable in `mConc2`).

---

## 9. Advisory-Lock Connection Ownership (`PaperMarketDataInstanceCoordinator`)

Inspected `PaperMarketDataInstanceCoordinator.java` (`lines 1-383`) & `application.yml`:
1. **Dedicated JDBC Connection Retention:** `tryAcquireOrVerifyLeaseInternal()` borrows `Connection candidate = dataSource.getConnection()`, executes `SELECT GET_LOCK(?, 0)`, and if `1`, retains `candidate` directly in `this.leaseConnection` without calling `.close()`, so HikariCP never returns that physical connection to general pool borrowers while the lease is active (consuming 1 connection of `maximum-pool-size`, default `10`).
2. **Continuous Ownership Verification:** On subsequent `assertAuthorizedForPaperEntries()` and `inspectCoordinationStatus()` calls, verifies `!leaseConnection.isClosed() && leaseConnection.isValid(1)` AND executes `SELECT IS_USED_LOCK(?) = CONNECTION_ID()` on `leaseConnection` itself (`isCurrentConnectionLockOwner`). A different connection cannot falsely appear to own or release the lock.
3. **Lock Name Length & Determinism:** `deriveSchemaAdvisoryLockName` computes `"af:pmd:" + sha256(schemaName)[0..32]` (total length `39 <= 64` chars, within MySQL `8.0` metadata lock limit).
4. **Timeout / Failure Mode:** `GET_LOCK(?, 0)` uses zero wait (`0s` immediate return) and fails closed (`leaseHeld = false`, throws `MARKET_DATA_MULTI_INSTANCE_STANDBY` on entry / returns `STANDBY` status).

---

## 10. Startup, Shutdown, and Failover Behavior

- **Startup (`@PostConstruct onStartupAcquireLease`):** If `singleInstanceEnforcementEnabled && dataSource != null`, attempts immediate acquisition. If `failFastStartup == true` (`algoforge.paper.single-instance-enforcement.fail-fast-startup`), startup aborts cleanly with `IllegalStateException`. When `false` (default), standby boots in fenced mode (`MARKET_DATA_MULTI_INSTANCE_STANDBY`), unable to authorize any PAPER entries.
- **Shutdown (`@PreDestroy releaseLease`):** Synchronizes on `leaseMonitor`, clears `leaseHeld = false` and invokes `onLeaseTakeoverResetCallback.run()` (wiping `runtimeConfirmedExchangeTsByInstrumentId`) *before* executing `SELECT RELEASE_LOCK(?)` and closing `leaseConnection`.
- **Failover & Cache Reset:** Both lease loss detection (`lines 253-256`) and new acquisition/takeover (`line 268`) execute `onLeaseTakeoverResetCallback.run()`, guaranteeing a newly promoted instance or reconnected former primary has an empty runtime confirmation map and blocks entries (`MARKET_DATA_UNSAFE_FOR_ENTRY`) until fresh valid observations commit.
- **Limitation Observed (`LOW-15-ADVISORY-TEST-SCOPE`):** While `releaseLease()` + re-acquisition failover was executed in `Phase16_4_3_14RemediationIntegrationTest`, abrupt MySQL socket termination (`KILL CONNECTION_ID()`) was verified by source inspection only.

---

## 11. Redis Failure Behavior

- **When Redis Enabled (`algoforge.market-data.redis.enabled=true`):** `isRedisEnabledAndUnavailable()` invokes `redisTransport.ping()` synchronously inside both `assertAuthorizedForPaperEntries()` and `inspectCoordinationStatus()`. Missing transport bean, `ping() == false`, or `IOException` causes immediate fail-closed rejection (`MARKET_DATA_COORDINATION_UNAVAILABLE`) and visible banner (`REDIS COORDINATION UNAVAILABLE`), **reproduced in `low4` with a simulated `IOException` transport**.
- **When Redis Disabled (`MARKET_DATA_REDIS_ENABLED:false` default in `application.yml`):** Redis is bypassed cleanly and MySQL `GET_LOCK` + `PaperMarketDataHealthRepository` remain authoritative. Redis is never treated as financial ledger authority.

---

## 12. Two-Instance Verification

| Step (Requirement D.4) | Verification Evidence & Status |
|---|---|
| 1–3. Instance A acquires lock; B stays STANDBY and cannot authorize entries | **Reproduced (executable, single-JVM two-coordinator shared MySQL 8.0.46):** `springInstanceCoordinator` holds lock; `coord2` reports `authorizedForEntries() == false`, `SINGLE-INSTANCE STANDBY` banner, throws `MARKET_DATA_MULTI_INSTANCE_STANDBY`. |
| 4–5. A loses MySQL connection abruptly; A's lease invalidates | **Source inspection only** (`isClosed()` / `isValid(1)` / `IS_USED_LOCK(?) = CONNECTION_ID()` resets `leaseHeld=false` & clears local map). Not executed with two OS processes or `KILL CONNECTION_ID()`. |
| 6–8. B promotes, clears stale runtime confirmations, requires fresh committed observation | **Reproduced via `releaseLease()` failover (`low4` lines 693-708, 728-738):** `svc2` blocks with `MARKET_DATA_UNSAFE_FOR_ENTRY`, rejects duplicate/out-of-order replays (`entryPermitted=false`), and only unlocks after fresh committed observation. |
| 9–12. A reconnects, cannot act on cached state, cannot both hold authority | **Reproduced via `onStartupAcquireLease()` (`low4` lines 722-725):** `springInstanceCoordinator` becomes `STANDBY` and throws `MARKET_DATA_MULTI_INSTANCE_STANDBY`. True separate-OS-process testing was not performed (`LOW-15-ADVISORY-TEST-SCOPE`). |

---

## 13. Contract Metadata and Precision Enforcement

Inspected `ContractSpecificationValidator.java`, `PortfolioRiskManager.java`, `PaperOrderService.java`:
- **Permitted Registry Parity:** Enforces `BTCUSD=27`, `ETHUSD=3136`, `PAXGUSD=123006` (`MarketDataInstrumentCatalog.findByExchangeSymbol`), rejecting unsupported symbols (`BTCUSDT` -> `UNSUPPORTED_CONTRACT_SYMBOL`), symbol/instrument mismatches, and wrong product IDs (`CONTRACT_SPEC_PRODUCT_ID_MISMATCH`).
- **Fail-Closed Null & Status Checks:** Null `spec`, `exchangeProductId`, blank/non-`live` `productState`, blank/non-`operational` `tradingStatus`, null/future `effectiveFromUtc`, non-null `effectiveToUtc`, and non-positive multiplier/tick/lot/minQty all throw immediately (`validateAuthoritativeMetadata`).
- **Exact `BigDecimal` Precision Without Silent Rounding:** `validateOrderPrecision` validates `price` & `stopLossPrice` scale `<= 8` (via `stripTrailingZeros()`, catching `ArithmeticException` overflows), `quantity` scale `<= 12`, `remainder(step) == 0`, and `quantity >= minOrderQty`.
- **Both Boundaries Covered:** `PortfolioRiskManager.evaluateEntry` invokes validation *before* risk evaluation/reservation creation (`lines 242-251`), and `PaperOrderService.createApprovedEntryOrder` re-validates under the portfolio lock (`lines 219-228`). `createExitOrder` validates scale (`<= 12` / `<= 8`) and `<= open position qty` (exit orders close existing positions safely). Verified by `ContractSpecificationValidatorUnitTest` (2/2 passed) and `Phase16_4_3_14RemediationIntegrationTest.low3` (passed, zero pending `RISK_RESERVATION` rows left on rejection).

---

## 14. Market-Data DTO Consistency

Inspected `PaperMarketDataHealthService.java` (`lines 170-370`):
- `OUTAGE`, `INVALID`, and `STALE` branches clear runtime confirmation after commit and return `entryPermitted=false` (passing `false` to `toItem`).
- `OUT_OF_ORDER` (`line 218`) and `DUPLICATE` (`line 227`) branches pass `isRuntimeConfirmed(saved)` and `coordAuthorized` rather than hardcoded `true`.
- `getHealthSummary()` computes `entryPermitted = isRuntimeConfirmed(row) && coordAuthorized && ...`, keeping DTO items, `overallHealthyForEntries`, and `assertHealthyForEntry` aligned.
- Verified executable in `PaperMarketDataHealthRestartUnitTest` (2/2 passed) and `Phase16_4_3_14RemediationIntegrationTest.low4` (passed).

---

## 15. Authorization and Scope Verification

Inspected `PaperTradingSupport.java`, `PaperEvidenceCollectionService.java`, `PaperOperationalNotificationService.java`, `PaperOperationsOrchestrationService.java`, and `PaperOperationsController.java`:
- **No Permissive Auth Fallbacks:** `PaperTradingSupport.isNonAnonymousAuthenticatedWithAuthorities(auth)` requires `auth != null && auth.isAuthenticated() && !(auth instanceof AnonymousAuthenticationToken) && auth.getAuthorities() != null && !auth.getAuthorities().isEmpty()` with zero `ROLE_ANONYMOUS` authority. `resolveEffectiveAuditRead(boolean)` returns `false` unless explicitly authenticated with `PERM_AUDIT_READ`.
- **Direct & Proxied Enforcement:** Ownership checks (`enforcePortfolioOwner`, `enforcePortfolioReadable`) and `listRecentDispatches` run inside service methods using `SecurityContextHolder`, preventing bypass via direct bean references (`unwrapTarget(...)`).
- **Exception Normalization:** `PaperEvidenceCollectionService.listPortfolioReports` (`lines 238-242`) and `listPortfolioEvidence` (`lines 209-214`) both reject non-`PAPER` portfolios with `BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", ...)`.
- **Internal Background Operations:** `recordEvidence` and `emitOperationalAlert` take explicit entity/user IDs and remain IN-APP + authenticated WebSocket only (zero Email, Browser Push, or Telegram transports).
- **Executable Proof:** `Phase16_4_3_14RemediationIntegrationTest.low1DirectAndProxiedServiceAuthorizationEliminatesFallbackAndNormalizesReportException` (**PASSED**).

---

## 16. Cross-Component Adversarial Tests

| Adversarial Scenario | Verification Basis |
|---|---|
| 1. Global reset while PAPER entry waits on portfolio lock | **Reproduced (`mConc2`):** Port2 `FOR UPDATE` blocks `GLOBAL` reset until released; `mConc1` proves `createApprovedEntryOrder` locks portfolio and fails `EMERGENCY_LOCK_ACTIVE`. |
| 2. Global reset while pending reservation exists / being released | **Reproduced (`mConc2`):** Pending `RISK_RESERVATION` blocks `GLOBAL` reset (`EMERGENCY_EXPOSURE_UNRESOLVED`), succeeds after release (`PUBLISHED`) and clean recon. |
| 3. Reset while emergency close partially complete (`IN_PROGRESS`) | **Reproduced (`mConc1`):** Writer commits `IN_PROGRESS` while reset waits on `port` `FOR UPDATE`; reset throws `EMERGENCY_CLOSE_PENDING`. |
| 4. Instance A loses advisory lock while Instance B acquires it | **Reproduced for graceful release (`low4`); Source inspection for abrupt socket drop.** |
| 5. Former primary attempts entry after reconnecting | **Reproduced (`low4` `onStartupAcquireLease` + `assertHealthyForEntry`):** Blocked with `MARKET_DATA_MULTI_INSTANCE_STANDBY`. |
| 6. Redis fails after active-instance lease acquired | **Reproduced (`low4`):** Dead `RedisRespTransport` fails closed with `MARKET_DATA_COORDINATION_UNAVAILABLE`. |
| 7. Contract spec changes / missing metadata before reservation | **Reproduced (`low3` & `ContractSpecificationValidatorUnitTest`):** `CONTRACT_SPEC_METADATA_INCOMPLETE` / `ORDER_PRICE_TICK_MISMATCH` / `ORDER_QUANTITY_LOT_MISMATCH` block before reservation. |
| 8. Alternate order API bypasses precision or market-data gate | **Partially mitigated / Observed (`LOW-15-ENTRY-GATE`):** Precision & emergency stops are enforced in `createApprovedEntryOrder`; market-data health & recon block are only in `PaperTradingService.precheckEntry`. |
| 9. Market-data DTO says permitted while backend blocks entry | **Reproduced (`low4` + `PaperMarketDataHealthRestartUnitTest`):** `OUT_OF_ORDER`/`DUPLICATE` DTO `entryPermitted` matches `assertHealthyForEntry`. |
| 10. Anonymous direct service call attempts cross-user evidence read | **Reproduced (`low1`):** `unwrapTarget(...)` with null / `AnonymousAuthenticationToken` / empty-authorities throws `UnauthorizedOperationException`. |
| 11. Portfolio transaction commits after recon during global reset | **Reproduced (`mConc2`):** Post-recon `DEPOSIT` blocks `GLOBAL` reset (`EMERGENCY_RECONCILIATION_SUPERSEDED`). |
| 12. New portfolio created during global enumeration | **Source inspection only:** `findAllOrderByIdAscForUpdate()` acquires InnoDB `REPEATABLE READ` gap/next-key locks across `portfolios` including supremum gap; separate concurrent `CREATE PORTFOLIO` + `GLOBAL` reset test was not run. |

---

## 17. Java Full Test Results

**Command:** `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` (`task-9972`)
- **Tests Run:** `182` | **Failures:** `0` | **Errors:** `0` | **Skipped:** `0`
- **Targeted Suites Inside Run:**
  - `Phase16_4_3_14RemediationIntegrationTest`: `5 / 5` passed (`28.30 s`)
  - `Phase16_4_3_12RemediationIntegrationTest`: `4 / 4` passed (`28.53 s`)
  - `Phase16_4_3_9ForwardOperationsIntegrationTest`: `1 / 1` passed (`27.44 s`)
  - `PaperTradingServiceIntegrationTest`: `1 / 1` passed (`28.72 s`)
  - `RiskServiceIntegrationTest`: `1 / 1` passed (`27.58 s`)
  - `PaperMarketDataHealthRestartUnitTest`: `2 / 2` passed (`0.883 s`)
  - `ContractSpecificationValidatorUnitTest`: `2 / 2` passed (`0.046 s`)
- **Build:** `BUILD SUCCESS` (`jar` + `spring-boot:repackage`), Total time `16:19 min` (`Finished at: 2026-12-15T13:17:37+05:30`).
- **Database Engine & Isolation Observed:** Real `MySQL 8.0.46` (`mysqld.exe`), InnoDB `Isolation level: REPEATABLE_READ [default REPEATABLE_READ]`.
- **Two-Instance Mode in Tests:** Single-JVM dual-coordinator instances sharing one MySQL `DataSource`.

---

## 18. Python Test Results

**Command:** `Set-Location python-engine; & "C:\Users\Sanket Amte\AppData\Local\Programs\Python\Python314\python.exe" -m pytest -v`
- **Collected / Passed:** `20 passed, 1 warning in 2.67s` (exit code `0`; `0` failures/errors/skips).

---

## 19. Frontend Test and Build Results

**Observed (`task-9967`):**
- `npx tsc --noEmit`: exit `0` (`0` errors)
- `npx tsc -b --noEmit`: exit `0` (`0` errors)
- `npx vitest run`: `Test Files 11 passed (11)`, `Tests 32 passed (32)`, Duration `11.98s` (exit `0`)
- `npx vite build`: `3288 modules transformed`, `✓ built in 2.95s` (exit `0`)

---

## 20. Database Verification

- Ephemeral disposable MySQL `8.0.46` instances migrated cleanly across `V1`–`V19` with Hibernate `ddl-auto=validate` enabled across schema validation suites (`0` errors).
- `algoforge_dev` (`127.0.0.1:3306`) remained unreachable (`PORT_3306_OPEN=False`) and unmodified throughout the audit.

---

## 21. Live-Trading and Qualification Isolation

Verified directly from source and configuration:
- `algoforge.exchange.delta-india.enabled` defaults to `false` (`application.yml`).
- `algoforge.market-data.delta-india.enabled` defaults to `false` (`application.yml`).
- `algoforge.quant-engine.enabled` defaults to `false` (`application.yml`).
- `LIVE_EXECUTION_CONTROL` is defined in `V12__rbac_seed_catalogue.sql` (`line 42`) with zero default assignments to `VIEWER`, `OPERATOR`, `RISK_OFFICER`, or `ADMIN` (`lines 58-136`).
- `StrategyLifecycleService.transitionLifecycle` blocks `LIVE_APPROVED -> LIVE_ACTIVE` when `deltaExchangeEnabled == false` (`LIVE_EXCHANGE_DISABLED`, `lines 344-349`) and requires `MANUAL_APPROVAL_REQUIRED` + `PERM_LIVE_EXECUTION_CONTROL`; no PAPER-to-LIVE automatic transition exists.
- `com.algoforge.web` contains zero live order-placement controllers (`PaperTradingController` and `PaperOperationsController` only).
- No production paper session or 60-day qualification clock was started.

---

## 22. Git Preservation

- **Before Audit:** `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `341` entries (`115` modified, `64` deleted, `162` untracked).
- **Zero source, test, or migration modifications made during Phase 16.4.3.15.** Only `docs/PHASE_16_4_3_15_INDEPENDENT_FINAL_CONCURRENCY_AND_SAFETY_AUDIT_REPORT.md` was created; zero commits or pushes performed.

---

## 23. Findings by Severity

### CRITICAL: `0` | HIGH: `0` | MEDIUM: `0`

### LOW Findings (`3`)

#### 1. `LOW-15-ENTRY-GATE`
- **Severity:** `LOW`
- **Exact File & Method:** `PaperOrderService.createApprovedEntryOrder` (`backend/src/main/java/com/algoforge/service/execution/paper/PaperOrderService.java#L120-L232`) and `PaperTradingService.submitEntrySignal` / `precheckEntry` (`PaperTradingService.java#L355-L410, L537-L540`).
- **Root Cause:** `marketDataHealthService.assertHealthyForEntry(instrument)` and `reconciliationService.assertPortfolioNotBlocked(portfolio.getId())` execute inside `precheckEntry` (`readOnlyTxTemplate`, Transaction 1), before `PortfolioRiskManager.evaluateEntry` (Transaction 2) and `PaperOrderService.createApprovedEntryOrder` (Transaction 3 under `portfolio` `FOR UPDATE`). `createApprovedEntryOrder` does not re-check market-data health or blocked reconciliation under the portfolio lock.
- **Evidence:** Inspected `PaperOrderService.java` lines `120-232` and `PaperTradingService.java` lines `366-410`.
- **Reproduced:** Verified by source inspection (not reproduced via separate multi-transaction fault injection).
- **Operational Impact:** If a direct Spring caller invokes `PaperOrderService.createApprovedEntryOrder` bypassing `PaperTradingService`, or if market-data becomes `OUTAGE`/`STALE`/`STANDBY` between Transaction 1 and Transaction 3, the order can still be persisted (though `simulateExecution` later requires fresh `marketObservation`, and emergency stops/precision remain locked/validated).
- **Recommended Action:** Re-invoke `marketDataHealthService.assertHealthyForEntry(instrument)` and `reconciliationService.assertPortfolioNotBlocked(portfolio.getId())` inside `PaperOrderService.createApprovedEntryOrder` after locking `portfolio` `FOR UPDATE`.

#### 2. `LOW-15-CANCEL-LOCK-ORDER`
- **Severity:** `LOW`
- **Exact File & Method:** `PaperOrderService.cancelOrder` (`#L374-L378`), `PaperOrderService.createExitOrder` (`#L283-L286`), and `PaperExecutionSimulator.simulateExecution` (`#L70-L74`) vs `PaperFillService.applySimulatedFill` (`#L133-L139`) and `PaperOperationalRiskService.executeControlledPaperEmergencyClose` (Phases 2–3).
- **Root Cause:** `cancelOrder`, `createExitOrder`, and `simulateExecution` lock child rows (`paper_orders` or `paper_positions` `FOR UPDATE`) *before* acquiring `portfolioRepository.findByIdForUpdate`, whereas `PaperOperationalRiskService` locks `portfolios` *before* child `paper_orders` / `paper_positions`.
- **Evidence:** Direct source inspection of `PaperOrderService.java`, `PaperExecutionSimulator.java`, `PaperFillService.java`, and `PaperOperationalRiskService.java`.
- **Reproduced:** Verified by source inspection (does not affect `EmergencyStopService.resetEmergencyStop`, which does not lock `paper_orders` or `paper_positions`).
- **Operational Impact:** Concurrent manual order cancellation/fill/exit racing an active emergency close on the same portfolio can fail with a retryable InnoDB deadlock exception rather than clean queueing; safe failure preserves ledger integrity and emergency locks.
- **Recommended Action:** Standardize `cancelOrder`, `createExitOrder`, and `simulateExecution` to acquire `portfolios` `FOR UPDATE` first (canonical lock order) before locking `paper_orders` or `paper_positions`.

#### 3. `LOW-15-ADVISORY-TEST-SCOPE`
- **Severity:** `LOW`
- **Exact File & Method:** `Phase16_4_3_14RemediationIntegrationTest.low4SingleInstanceEnforcementFailoverRollbackDtoAndRedisFailure` (`#L624-L758`) and `PaperMarketDataInstanceCoordinator.java`.
- **Root Cause:** Two-instance fencing and failover testing ran two coordinator instances inside one JVM sharing a `HikariDataSource`, testing graceful `releaseLease()` and `onStartupAcquireLease()`, rather than two separate OS JVM processes or abrupt MySQL connection kill (`KILL CONNECTION_ID()`). Also, multi-instance concurrent portfolio creation during `GLOBAL` reset gap locking (`portfolios`) was verified via source inspection only.
- **Evidence:** Direct inspection of `Phase16_4_3_14RemediationIntegrationTest.java` and `PaperMarketDataInstanceCoordinator.java#L243-L299`.
- **Reproduced:** Single-JVM dual-coordinator tests ran & passed; abrupt `KILL CONNECTION_ID()` & multi-process execution not tested.
- **Operational Impact:** Option A single-active-instance logic and connection-drop invalidation are sound by inspection, provided operators strictly enforce single-writer deployment and monitor MySQL/Hikari connection health.
- **Recommended Action:** Keep `algoforge.paper.single-instance-enforcement.enabled=true`, consider setting `fail-fast-startup=true` in production deployment manifests if warm standby pods are not used, and optionally add a multi-process / `KILL CONNECTION_ID()` test in CI hardening.

---

## 24. Remaining Limitations

1. **Single Active Paper Instance Invariant (By Design — Option A):** Horizontal scale-out of multiple active paper-entry backend instances is unsupported without switching `PaperMarketDataHealthService` runtime confirmation to a distributed Redis boot-epoch model.
2. **Hikari Connection Slot Consumption:** Holding `leaseConnection` consumes `1` persistent connection out of `maximum-pool-size` (`10` default). Pool sizing should not be reduced below `6`.
3. **Unchanged Framework Deprecation Notices:** Pre-existing deprecation notices remain in `PythonQuantEngineClient.java` and `fastapi.testclient`.

---

## 25. Final Recommendation

- **Verdict:** **`APPROVED WITH CONDITIONS`**
- **Binding Operational Conditions Before Starting Controlled Forward `PAPER` Operations:**
  1. Deploy **strictly single-instance** for paper execution (`algoforge.paper.single-instance-enforcement.enabled=true`; recommended `fail-fast-startup=true` unless operating a fenced warm standby) with Hikari `maximum-pool-size >= 10`.
  2. Route all paper order entries exclusively through `PaperTradingService.submitEntrySignal` until `LOW-15-ENTRY-GATE` and `LOW-15-CANCEL-LOCK-ORDER` are closed in a follow-up patch.
  3. Keep `algoforge.exchange.delta-india.enabled=false`, `algoforge.market-data.delta-india.enabled=false` (unless explicitly approved for read-only market data), `LIVE_EXECUTION_CONTROL` unassigned, and `algoforge_dev` migrations unpromoted until explicit authorization is given.
