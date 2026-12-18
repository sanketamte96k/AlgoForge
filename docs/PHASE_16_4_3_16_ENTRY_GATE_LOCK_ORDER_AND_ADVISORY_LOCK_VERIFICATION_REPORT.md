# PHASE 16.4.3.16 — FINAL PAPER ENTRY GATE, LOCK-ORDER & ADVISORY-LOCK VERIFICATION REPORT

**Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)  
**Branch / HEAD:** `main` @ `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`  
**Verification Verdict:** `REMEDIATION COMPLETE — READY FOR INDEPENDENT FINAL RE-AUDIT`

---

## 1. Executive Summary

Phase 16.4.3.16 remediated and verified all three findings raised by the Phase 16.4.3.15 audit (`LOW-15-ENTRY-GATE`, `LOW-15-CANCEL-LOCK-ORDER`, and `LOW-15-ADVISORY-TEST-SCOPE`) using real isolated disposable MySQL `8.0.46` schemas (Flyway `V1`–`V19`), live multi-thread InnoDB contention tests, and genuinely separate OS JVM processes:

1. **`LOW-15-ENTRY-GATE` (Closed):** `PaperOrderService.createApprovedEntryOrder(...)` now revalidates all 13 authoritative PAPER entry gates inside the order-persistence locking transaction (`Portfolio` -> `PaperTradingSession` -> `EmergencyStop` -> `PaperReconciliationRun` -> `PaperOrder` -> `Instrument` allowlist -> `RISK_RESERVATION` -> `ExchangeContractSpec` / `ContractSpecificationValidator` -> observation freshness -> `PaperMarketDataHealth` locked `FOR UPDATE` + runtime confirmation + single-instance/Redis coordinator). Post-reservation rejections in `PaperTradingService.submitEntrySignal(...)` atomically trigger `releaseProvisionalReservationOnRejection(...)` (`REQUIRES_NEW`), guaranteeing zero leaked `PENDING RISK_RESERVATION` rows.
2. **`LOW-15-CANCEL-LOCK-ORDER` (Closed):** Standardized canonical lock order (`Portfolio -> PaperTradingSession -> EmergencyStop -> PaperOrder -> PaperPosition -> OutboxEvent -> PaperMarketDataHealth`) across `PaperOrderService`, `PaperTradingService`, `PaperExecutionSimulator`, `PaperTradingReconciliationService`, and `PaperPositionService`, with bounded `MAX_TRANSIENT_LOCK_RETRIES = 3` in `PaperOperationalRiskService`. Live 5-thread InnoDB contention testing uncovered and eliminated a secondary-index vs primary-key `portfolios` lock-order inversion (`PRIMARY(id)` -> `uq_port_external_uuid`) across `PortfolioLedgerService.postTransactionForLockedPortfolio(...)`, `PortfolioLedgerService.postPaperEmergencySettlementTransactionForLockedPortfolio(...)`, and `PortfolioRiskManager.releaseReservationForLockedPortfolio(...)` without sacrificing atomic `PESSIMISTIC_WRITE` MVCC snapshot ordering.
3. **`LOW-15-ADVISORY-TEST-SCOPE` (Closed):** Executed a real separate-OS-process harness (`PaperAdvisoryLockWorkerProcess` spawned via `ProcessBuilder` against shared disposable MySQL `8.0.46`), verifying two distinct OS PIDs (`pidA=34944`, `pidB=30240`), MySQL `IS_USED_LOCK` and `CONNECTION_ID()` inspection (`connIdA=11`, `connIdB=13`), abrupt `KILL CONNECTION 11` failover, confirmation reset blocking entries with `MARKET_DATA_UNSAFE_FOR_ENTRY` until fresh observation, fenced reconnect (`MARKET_DATA_MULTI_INSTANCE_STANDBY`), Hikari pool retention (`total=2`, `active=0/1`), and fail-closed Redis outage gating (`MARKET_DATA_COORDINATION_UNAVAILABLE`).

---

## 2. Baseline & Working-Tree Preservation

- **Pre-change baseline:** `PORT_3306_OPEN=False`, branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `342` uncommitted entries (`115` modified, `64` deleted, `163` untracked).
- **Post-phase state (before writing this report):** `PORT_3306_OPEN=False`, branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `346` uncommitted entries (`116` modified, `64` deleted, `166` untracked).
- **Historical migrations `V1`–`V19`:** Completely untouched. No migrations applied to `algoforge_dev`. No destructive Git commands (`reset`, `restore`, `clean`), commits, or pushes executed.

---

## 3. Finding 1 — `LOW-15-ENTRY-GATE`: Authoritative Entry Revalidation

### 3.1 Root Cause
`PaperTradingService.precheckEntry()` ran initial market-data health and reconciliation checks inside a separate read-only transaction before `PortfolioRiskManager.evaluateEntry()` and `PaperOrderService.createApprovedEntryOrder()`, leaving a TOCTOU window in direct or concurrent entry calls.

### 3.2 Implemented Architecture & Gates
`PaperOrderService.createApprovedEntryOrder(...)` enforces all 13 authoritative checks inside its `@Transactional` boundary:
1. Locks `PortfolioEntity` `FOR UPDATE` (`accountScope == PAPER`, owner verification, `isActive == true`).
2. Locks `PaperTradingSessionEntity` `FOR UPDATE` (belongs to locked portfolio, `sessionStatus == RUNNING`, `enforceStrategyEligibleForPaper(...)`).
3. Revalidates inactive `PORTFOLIO`, `GLOBAL`, and `PAPER_ONLY` `EmergencyStopEventEntity` locks.
4. Calls `PaperOperationalReconciliationService.assertPortfolioNotBlockedAuthoritative(portfolioId)` using `PaperReconciliationRunRepository.findByPortfolioIdOrderByLatestForUpdate(...)` (rejects `DISCREPANCY_BLOCKED`).
5. Locks `PaperOrderEntity` by idempotency key (`findByIdempotencyKeyForUpdate`).
6. Enforces exact PAPER instrument allowlist (`BTC`, `ETH`, `PAXG`).
7. Calls `PortfolioRiskManager.assertDecisionPermitsEntry(...)` (`@Transactional`, `outboxEventRepository.findByIdempotencyKeyForUpdate(reservationKey)`).
8. Resolves and validates `ExchangeContractSpecEntity` metadata (`ContractSpecificationValidator`) and tick/lot precision.
9. Validates observation positivity, non-future timestamp, and age (`PaperTradingSupport.validateMarketObservation`).
10. Calls `PaperMarketDataHealthService.assertHealthyForEntryAuthoritative(instrument)` using `PaperMarketDataHealthRepository.findByInstrumentIdForUpdate(instrument.getId())` (leaf lock), verifying persisted `HEALTHY` status, clock freshness (`algoforge.paper.max-market-data-age-seconds`), runtime instance confirmation, MySQL advisory-lock leadership (`PaperMarketDataInstanceCoordinator`), and Redis coordination reachability when enabled.
11. `PaperTradingService.precheckEntry()` remains a fast fail-early optimization only and is never treated as final authorization.
12. On post-reservation rejection inside `PaperTradingService.submitEntrySignal(...)`, `releaseProvisionalReservationOnRejection(...)` (`REQUIRES_NEW`) verifies no order persisted for the idempotency key, locks the portfolio `FOR UPDATE`, and releases the provisional `RISK_RESERVATION` atomically.

---

## 4. Finding 2 — `LOW-15-CANCEL-LOCK-ORDER`: Canonical Lock Order & InnoDB Deadlock Elimination

### 4.1 Canonical Lock Order
All PAPER order, session, fill, position, reconciliation, and emergency-close write paths now acquire InnoDB locks strictly along:
`Portfolio -> PaperTradingSession -> EmergencyStop -> PaperOrder -> PaperPosition -> OutboxEvent -> PaperMarketDataHealth`

- **Repositories updated with scalar routing (`PaperOrderRepository`, `PaperPositionRepository`):** Added `findPortfolioIdByExternalUuid` and `findSessionIdByExternalUuid` scalar queries used by `lockPortfolioAndSessionForOrder(...)`, `PaperExecutionSimulator.simulateExecution(...)`, `PaperTradingReconciliationService.resolveAmbiguousOrder(...)`, and `PaperPositionService` (`applyFundingSettlement`, `captureMarkToMarket`).
- **Session lifecycle paths (`PaperTradingService`):** `pauseSession`, `resumeSession`, and `stopSession` acquire `Portfolio -> PaperTradingSession -> PaperOrder`.
- **Bounded retry (`PaperOperationalRiskService`):** `executeWithTransientLockRetry(...)` (`MAX_TRANSIENT_LOCK_RETRIES = 3`) wraps `REQUIRES_NEW` units in Phases 2 and 3, catches `TransientDataAccessException`, sleeps bounded backoff (`15ms * attempt`), increments `transientLockRetries` (persisted in audit and evidence JSON), and rethrows once exhausted.

### 4.2 Real InnoDB Deadlock & MVCC Findings Caught During Testing
1. **Secondary-Index vs Primary-Key Lock Inversion on `portfolios`:** 5-thread MySQL `8.0.46` contention testing (`Phase16_4_3_16EntryGateAndLockOrderIntegrationTest`) captured an InnoDB deadlock between `executeControlledPaperEmergencyClose` Phase 1 (`WHERE external_uuid = ? FOR UPDATE`, holding `uq_port_external_uuid` waiting for `PRIMARY(id)`) and `cancelOrder`/`simulateExecution` (`findByIdForUpdate(id)` holding `PRIMARY(id)`, then re-locking `findByExternalUuidForUpdate(uuid)` inside `PortfolioLedgerService` / `PortfolioRiskManager.releaseReservation`).
2. **MVCC Snapshot Regression Guard:** Moving `findIdByExternalUuid` before `findByIdForUpdate` inside `findByExternalUuidForUpdate` caused `RiskServiceIntegrationTest` line 685 (`expected <1> but was <2>`) because the non-locking ID read pinned the `REPEATABLE READ` snapshot before waiting on the row lock.
3. **Final Fix:** Retained atomic single-query `PESSIMISTIC_WRITE` for all `findByExternalUuidForUpdate(...)` repository methods (preserving late MVCC snapshots), while adding `PortfolioLedgerService.postTransactionForLockedPortfolio(...)`, `PortfolioLedgerService.postPaperEmergencySettlementTransactionForLockedPortfolio(...)`, and `PortfolioRiskManager.releaseReservationForLockedPortfolio(...)` for internal callers that already hold `PRIMARY(id)` on `PortfolioEntity` (`PaperFillService`, `PaperPositionService`, `PaperOrderService`). Subsequent verification passed both `RiskServiceIntegrationTest` (`1/1`) and `Phase16_4_3_16EntryGateAndLockOrderIntegrationTest` (`3/3`) with zero deadlocks.

---

## 5. Finding 3 — `LOW-15-ADVISORY-TEST-SCOPE`: Separate OS Process & `KILL CONNECTION` Verification

Executed via `Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest` spawning independent JVM processes (`PaperAdvisoryLockWorkerProcess`) against one shared disposable MySQL `8.0.46` server:

| Step | Observed Runtime Evidence | Result |
|---|---|---|
| Two distinct OS processes | `pidA=34944`, `pidB=30240`, parent JUnit PID distinct | Verified |
| Schema advisory lock ownership | `lockName=af:pmd:9c933cd799a4caac2f099ac7e32e3ff3`, `IS_USED_LOCK == connIdA (11)` | Verified |
| Standby Process B fencing | `authorizedForEntries=false`, `singleInstanceActiveLeader=false`, `MARKET_DATA_MULTI_INSTANCE_STANDBY` | Verified |
| Committed BTC observation on A | A permits BTC entry (`OK`); B remains fenced (`MARKET_DATA_MULTI_INSTANCE_STANDBY`) | Verified |
| Abrupt `KILL CONNECTION 11` | Executed at `2026-12-15T12:31:44.445326700Z`; `IS_USED_LOCK` cleared, `processlist` row gone | Verified |
| Failover & confirmation reset on B | B promoted on `connIdB=13`; persisted `HEALTHY` row still blocked (`MARKET_DATA_UNSAFE_FOR_ENTRY`) until fresh BTC obs on B | Verified |
| Fenced Process A reconnect | Process A detected closed session, cleared runtime map, stayed `MARKET_DATA_MULTI_INSTANCE_STANDBY` | Verified |
| Hikari pool retention | `hikariA=(total=2,active=0)`, `hikariB=(total=2,active=1)` under max pool size `4` | Verified |
| Redis coordination failure (Process C) | Loopback RESP `+PONG` authorized entry (`OK`); closing Redis socket blocked with `MARKET_DATA_COORDINATION_UNAVAILABLE` | Verified |

---

## 6. Files Added or Updated in Phase 16.4.3.16

- **Backend Production Code:**
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperOrderService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperExecutionSimulator.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalRiskService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperPositionService.java`
  - `backend/src/main/java/com/algoforge/service/execution/paper/PaperFillService.java`
  - `backend/src/main/java/com/algoforge/service/portfolio/PortfolioLedgerService.java`
  - `backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java`
  - `backend/src/main/java/com/algoforge/repository/PaperOrderRepository.java`
  - `backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java`
- **Tests & Process Harness:**
  - `backend/src/test/java/com/algoforge/Phase16_4_3_16EntryGateAndLockOrderIntegrationTest.java`
  - `backend/src/test/java/com/algoforge/PaperAdvisoryLockWorkerProcess.java`
  - `backend/src/test/java/com/algoforge/Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest.java`
- **Documentation:**
  - `docs/PHASE_16_4_3_16_ENTRY_GATE_LOCK_ORDER_AND_ADVISORY_LOCK_VERIFICATION_REPORT.md`

---

## 7. Fresh Verification Results (After Final Code & Test Edit)

| Layer | Command Executed | Observed Result |
|---|---|---|
| Java Backend Full Suite | `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` | `Tests run: 186, Failures: 0, Errors: 0, Skipped: 0`; `BUILD SUCCESS` (`19:29 min`) |
| Phase 16.4.3.16 Entry Gate & Lock Order | Included in full run (`Phase16_4_3_16EntryGateAndLockOrderIntegrationTest`) | `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0` (`30.32 s`) |
| Phase 16.4.3.16 Multi-Process Advisory Lock | Included in full run (`Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest`) | `Tests run: 1, Failures: 0, Errors: 0, Skipped: 0` (`138.5 s`) |
| Python Quantitative Engine | `python -m pytest -v` (in `python-engine/`) | `20 passed, 1 warning in 3.71s` |
| Frontend TypeScript Check | `npx tsc --noEmit` and `npx tsc -b --noEmit` | Exit code `0` (`0` errors) |
| Frontend Unit & UI Tests | `npx vitest run` | `11` test files passed, `32` tests passed |
| Frontend Production Build | `npx vite build` | `3288` modules transformed; built in `3.49s` |
| Safety & DB Checks | TCP probe `127.0.0.1:3306`, `git status` on migrations | `PORT_3306_OPEN=False`; `V1`–`V19` untouched; live trading & Delta private APIs remain disabled |

---

## 8. Safety Controls Confirmation

- Delta Exchange India private APIs and live order execution remain disabled (`algoforge.exchange.delta-india.enabled=false`).
- Market-data integration remains disabled by default (`algoforge.market-data.delta-india.enabled=false`).
- `LIVE_EXECUTION_CONTROL` remains unassigned; no live portfolios or production paper-trading sessions were started; the 60-day forward qualification clock was not initiated.
- All database tests ran strictly on isolated ephemeral disposable MySQL `8.0.46` schemas; `algoforge_dev` was untouched.

---

## 9. Final Verdict

All three findings (`LOW-15-ENTRY-GATE`, `LOW-15-CANCEL-LOCK-ORDER`, `LOW-15-ADVISORY-TEST-SCOPE`) are remediated, verified against real InnoDB `8.0.46` concurrency and independent OS processes, and regression-free across the entire Java, Python, and frontend test suites.

**Status: `REMEDIATION COMPLETE — READY FOR INDEPENDENT FINAL RE-AUDIT`**
