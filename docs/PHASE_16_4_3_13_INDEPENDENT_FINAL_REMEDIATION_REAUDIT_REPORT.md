# PHASE 16.4.3.13 — INDEPENDENT FINAL REMEDIATION RE-AUDIT REPORT

**Date:** `2026-12-11T15:52:00+05:30`  
**Repository:** `C:\Study Roadmap\PROJECTS\SignalForge-Crypto\` (`branch main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`)  
**Audit Mode:** Strictly Read-Only Independent Verification & Fresh Test Execution (zero production, test, or migration modifications)  
**Verdict:** **`APPROVED WITH CONDITIONS`**

---

## 1. Executive Summary

An independent code, transaction, concurrency, authorization, migration, configuration, and fresh test re-audit of Phase 16.4.3.12 was performed without modifying any production source, test, configuration, or Flyway `V1`–`V19` file.

**Verified Test Baselines (Freshly Re-Run):**
- **Java Targeted Remediation Suite (`PaperMarketDataHealthRestartUnitTest`, `Phase16_4_3_12RemediationIntegrationTest`, `RiskServiceIntegrationTest`):** `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `01:46 min`).
- **Java Full Backend Suite & Package (`mvn -f backend/pom.xml -o ... test package`):** `Tests run: 175, Failures: 0, Errors: 0, Skipped: 0` (`BUILD SUCCESS`, `15:47 min`, against ephemeral disposable MySQL `8.0.46` schemas).
- **Python Quantitative Engine (`python -m pytest -v` on Python `3.14.3`):** `20 passed, 0 failed` (`3.70s`).
- **Frontend (`tsc`, `vitest`, `vite build`):** `tsc --noEmit` `0` errors, `tsc -b --noEmit` `0` errors, `11` test files / `32` tests passed (`11.68s`), `3288` Vite modules built cleanly (`3.77s`).

**Independent Audit Conclusions:**
- **0 CRITICAL** and **0 HIGH** unresolved findings remain. Live trading, Delta Exchange India private execution (`algoforge.exchange.delta-india.enabled=false`), market-data ingestion (`algoforge.market-data.delta-india.enabled=false`), and `LIVE_EXECUTION_CONTROL` role grants remain strictly disabled; all core six Phase 16.4.3.11 remediation behaviors are verified active.
- **2 MEDIUM** concurrency/locking gaps were uncovered during Audit A.3 deep transaction analysis of [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java):
  1. **`M-CONC-1`:** `EmergencyStopService.resetEmergencyStop` executes a non-locking `userRepository.findById(actorUserId)` consistent `SELECT` at line 259 **before** locking `stop` (`findByExternalUuidForUpdate`, line 263) and `portfolio` (`findByIdForUpdate`, line 268). Under MySQL `8.0.46` default `REPEATABLE READ`, that fixes the InnoDB MVCC read view prior to lock acquisition, so subsequent non-locking verification queries in `verifyPaperPortfolioResetEvidence` (lines 418–530) read a pre-lock snapshot and can miss a concurrently committed `IN_PROGRESS` emergency close, `DISCREPANCY_BLOCKED` reconciliation, or new activity.
  2. **`M-CONC-2`:** Platform-wide `GLOBAL` / `PAPER_ONLY` emergency stop resets (`stop.getPortfolio() == null`, lines 266–270, 376–405) acquire `FOR UPDATE` only on `emergency_stop_events` and never lock scanned `PAPER` `PortfolioEntity` rows `FOR UPDATE` (and `hasPaperPortfolioExposureOrActivity` omits pending `RISK_RESERVATION` and `portfolio_transactions` checks), creating a concurrent entry/activity race against platform-wide stop resets.
- **4 LOW** residual items / explicit operational limitations were identified (`LOW-3-NULL-PREC`, `LOW-4-DTO-DUP`, `LOW-4-DIST` multi-instance confirmation boundary, and `LOW-1-FALLBACK`).

Because unresolved MEDIUM findings exist under Audit A.3 (though mitigated in single-node portfolio-scoped sequential flows), the final verdict is **`APPROVED WITH CONDITIONS`**.

---

## 2. Baseline and Scope

- **Pre-Audit Git Baseline:** Branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `333` total `git status --short` entries (`113` modified, `64` deleted, `156` untracked — reflecting the `332` Phase 16.4.3.12 baseline plus `docs/PHASE_16_4_3_12_CONDITIONAL_FINDINGS_REMEDIATION_REPORT.md` created at Phase 16.4.3.12 close).
- **Database Environment Check:** Local MySQL port `127.0.0.1:3306` (`algoforge_dev`) verified unreachable (`PORT_3306_OPEN=False`) and completely untouched. All tests executed exclusively against freshly provisioned ephemeral MySQL `8.0.46` instances destroyed on JVM test teardown.
- **Scope Audited:**
  - Java Risk & Emergency Stop (`EmergencyStopService`, `RiskController`, `RiskDtos`, `PortfolioRiskManager`, repositories, `RiskServiceIntegrationTest`).
  - Java Paper Operations (`PaperOperationalReconciliationService`, `PaperTradingReconciliationService`, `PaperOperationalRiskService`, `PaperMarketDataHealthService`, `PaperTradingService`, `PaperOrderService`, `PaperTradingSupport`, `PaperEvidenceCollectionService`, `PaperOperationalNotificationService`, `PaperOperationsController`, `PaperOperationsOrchestrationService`, `Phase16_4_3_12RemediationIntegrationTest`, `PaperMarketDataHealthRestartUnitTest`).
  - Python Quantitative Engine (`python-engine/app/**`, `python-engine/tests/test_paper_operations.py`).
  - Migrations `V1`–`V19` (`application.yml`, `V2`, `V12`, `V14`, `V17`) & Frontend build/test verification.

---

## 3. MEDIUM-1 Emergency-Stop Reset Verification

### A.1 Client Input Is Not Authoritative
- **Source Inspection:** `Select-String` across `backend/src/main` and `src/` confirms `ResetEmergencyStopRequest.exposureReconciled` ([RiskDtos.java:414](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/dto/RiskDtos.java#L414)) has **zero callers** in production backend code; `EmergencyStopService.resetEmergencyStop` ([EmergencyStopService.java:249-352](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java#L249-L352)) relies strictly on `clearanceConfirmed=true` (`line 287`), effective server-side `KILL_SWITCH_RESET` + `AUDIT_READ`/ownership (`lines 259-285, 605-641`), and persisted DB evidence (`lines 312, 354-570`).
- **Test Evidence:**
  - `Phase16_4_3_12RemediationIntegrationTest.medium1ServerSideEmergencyStopResetVerificationEnforcesPersistedEvidence` ([lines 307-313](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_12RemediationIntegrationTest.java#L307-L313)) & `RiskServiceIntegrationTest` ([lines 948-956](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java#L948-L956)): sending `exposureReconciled=true` without persisted reconciliation fails (`422 EMERGENCY_RECONCILIATION_REQUIRED`) and keeps `isActive=true`.
  - Sending omitted/`null` `exposureReconciled` with valid persisted evidence succeeds (`RiskServiceIntegrationTest:965-972`, `Phase16_4_3_12RemediationIntegrationTest:480-514`).
  - *Gap noted (test coverage only, verified safe by source inspection):* No test explicitly sends `exposureReconciled=false` alongside valid persisted evidence; by source inspection of `EmergencyStopService.java` (zero reads of `request.exposureReconciled()`), `false` behaves identically to `null`/`true`.

### A.2 Portfolio & Emergency-Event Scope Verification
- **Verified Behavior & Test Evidence:**
  - Exact portfolio scope: `verifyPaperPortfolioResetEvidence` ([EmergencyStopService.java:476-485](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java#L476-L485)) queries `paperReconciliationRunRepository.findTop1ByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(portfolioId)` and cross-checks `latestRecon.getPortfolio().getId().equals(portfolioId)`; tested against Portfolio B `BALANCED` evidence (`EMERGENCY_RECONCILIATION_REQUIRED`, `Phase16_4_3_12RemediationIntegrationTest:316-325`).
  - `DISCREPANCY_BLOCKED` rejection: enforced at `lines 486-496` (`EMERGENCY_RECONCILIATION_NOT_BALANCED`), tested at `Phase16_4_3_12RemediationIntegrationTest:327-342`.
  - Pre-stop & pre-close & age verification: enforced at `lines 499-522` (`reconAt.isBefore(stop.getTriggeredAtUtc())`, `reconAt.isBefore(latestCloseCompletedAt)`, `Duration.between(reconAt, nowUtc).getSeconds() > maxReconciliationAgeSeconds` with `86400s` default at `line 122`); tested against newer stop (`EMERGENCY_RECONCILIATION_STALE`, `lines 373-381`).
  - Newer-activity invalidation: enforced at `lines 525-537` checking `portfolioTransactionRepository`, `paperTransactionRepository`, `paperOrderRepository`, `paperPositionRepository`, and `paperEmergencyCloseExecutionRepository`; tested with post-recon deposit (`EMERGENCY_RECONCILIATION_SUPERSEDED`, `lines 355-370`).
  - Emergency close completion checks: enforced at `lines 437-473, 546-570` checking `IN_PROGRESS` (`EMERGENCY_CLOSE_PENDING`), both stop-scoped (`stopExecs`) and post-stop portfolio-scoped (`latestPortExec`) `COMPLETED` status, `completedAtUtc != null`, and zero `failedOperationsCount`, `unresolvedOrdersCount`, `unresolvedPositionsCount`; tested for `IN_PROGRESS`, `FAILED`, and multi-record `COMPLETED` followed by `PARTIAL_FAILURE` (`lines 396-456`).
  - Open orders, open positions, and pending `RISK_RESERVATION` check: enforced at `lines 418-435` (`EMERGENCY_EXPOSURE_UNRESOLVED`).
  - RBAC enforcement (`KILL_SWITCH_RESET` + `AUDIT_READ` / ownership): `OPERATOR` and `ADMIN` blocked (`403`, `lines 458-469`), `RiskController.resetEmergencyStop` (`RiskController.java:330-351`) delegates and `EmergencyStopService` re-verifies authorities in `enforceResetCallerAuthority` (`lines 605-628`) and `resolveEffectiveAuditRead` (`lines 636-641`).

---

## 4. MEDIUM-1 Concurrency and Transaction Analysis (Audit A.3 Deep Dive)

| Race / Scenario | Mechanism Observed in Source / DB | Classification & Finding |
|---|---|---|
| **Database Isolation Level** | Verified in Hibernate startup log (`RiskServiceIntegrationTest` on MySQL `8.0.46`): `Isolation level: REPEATABLE_READ [default REPEATABLE_READ]`; zero `@Transactional(isolation = ...)` overrides anywhere in backend. | Context for MVCC analysis below |
| **Concurrent Reset vs. New Entry / Close Phase 1 / Reconciliation (`M-CONC-1`)** | In [EmergencyStopService.java:259-270](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java#L259-L270), line 259 calls `userRepository.findById(actorUserId)` (non-locking consistent `SELECT`) **before** line 263 (`findByExternalUuidForUpdate`) and line 268 (`findByIdForUpdate`). Under InnoDB `REPEATABLE READ`, line 259 pins the transaction's MVCC snapshot **before** locks are acquired. Every check in `verifyPaperPortfolioResetEvidence` (`lines 418-530`) uses non-locking `SELECT`s (`count...`, `exists...`, `findTop1...`). If `PaperOperationalRiskService` Phase 1 (`IN_PROGRESS`), `PaperOperationalReconciliationService` (`DISCREPANCY_BLOCKED`), or another writer commits after line 259 and before line 268, T1 blocks briefly at line 268, acquires `portfolio FOR UPDATE`, then reads its stale `line 259` MVCC snapshot in `verifyPaperPortfolioResetEvidence` and can falsely clear the lock. | **UNRESOLVED MEDIUM (`M-CONC-1`)** |
| **Platform-Wide (`GLOBAL` / `PAPER_ONLY`) Stop Reset vs. Portfolio Writers (`M-CONC-2`)** | When `stop.getPortfolio() == null` ([EmergencyStopService.java:266-270, 376-405](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java#L376-L405)), `resetEmergencyStop` locks `emergency_stop_events` only (`line 263`) and scans `portfolioRepository.findByAccountScopeOrderByUpdatedAtUtcDescIdDesc(...)` without `FOR UPDATE`. Concurrent `PortfolioRiskManager.evaluateEntry` / `PaperTradingService` lock `PortfolioEntity` (not `EmergencyStopEventEntity`), so they do not serialize with `GLOBAL`/`PAPER_ONLY` reset; `hasPaperPortfolioExposureOrActivity` (`lines 399-405`) also omits `PENDING` `RISK_RESERVATION` outbox events and `portfolio_transactions`. | **UNRESOLVED MEDIUM (`M-CONC-2`)** |
| **Lock Acquisition Order & Deadlock Safety (Portfolio-Scoped)** | `EmergencyStopService.resetEmergencyStop` locks `emergency_stop_events` (`line 263`) then `portfolios` (`line 268`). Repo-wide search confirms `EmergencyStopEventRepository.findByExternalUuidForUpdate` is only invoked in `resetEmergencyStop`; `triggerEmergencyStop` locks `portfolios` (`line 162`) and inserts a new stop; `PortfolioRiskManager`, `PaperTradingService`, `PaperOrderService`, `PaperOperationalReconciliationService`, `PaperOperationalRiskService` Phases 1–3 all lock `portfolios` without calling `EmergencyStopEventRepository.*ForUpdate`. No inverted two-row lock cycle observed. | **VERIFIED** (within `PORTFOLIO` scope) |
| **Two Simultaneous Reset Requests** | Serialized by `emergencyStopRepository.findByExternalUuidForUpdate(stopUuid)` (`line 263`) + `portfolioRepository.findByIdForUpdate` (`line 268`); second thread observes `!stop.getIsActive()` (`line 299`) and returns idempotent replay with `EMERGENCY_STOP_RESET_IDEMPOTENT_REPLAY` audit and identical truncated `resetAtUtc`. Verified via 2-thread `CountDownLatch` test (`Phase16_4_3_12RemediationIntegrationTest:471-514`). | **VERIFIED** |
| **Rejected Reset & `REQUIRES_NEW` Audit Persistence** | `recordRejectedResetAudit` (`lines 584-603`) executes inside `requiresNewTxTemplate` (`PROPAGATION_REQUIRES_NEW`, `line 141`) committing `EMERGENCY_STOP_RESET_REJECTED` cleanly before throwing `BusinessRuleViolationException`, rolling back the outer reset tx while leaving `stop.isActive=true`. Verified at `Phase16_4_3_12RemediationIntegrationTest:520-523`. | **VERIFIED** |

---

## 5. MEDIUM-2 Missing-Balance Verification

- **Source Inspection ([PaperOperationalReconciliationService.java:148-329, 412-423, 473-545](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java#L148-L329)):**
  - `runOperationalReconciliation` locks `PortfolioEntity` `FOR UPDATE` (`line 148`) as the very first DB operation (establishing MVCC read view *after* portfolio lock), verifies `AccountScope.PAPER`, sums `portfolio_transactions` via `computePortfolioLedgerTotals` (`lines 289, 473-505`), and looks up `PortfolioBalanceEntity` (`line 290`).
  - `requiresBalanceRecord` (`lines 293-308`) evaluates `true` whenever `hasAnyPortfolioTransactions || hasOtherCurrencyBalances || hasSessions || ordersChecked > 0 || fillsChecked > 0 || positionsChecked > 0 || dualLedgerReport.checkedPaperTxCount() > 0 || snapshotsChecked > 0 || hasPendingReservations`.
  - When `balance == null && requiresBalanceRecord`, explicit discrepancies are added (`lines 311-320`), `finalStatus` becomes `DISCREPANCY_BLOCKED`, no `portfolio_balances` row is fabricated, open positions remain `OPEN` untouched, `PaperOperationEvidence` + `SecurityAudit` + `IN_APP` critical alert are recorded, and `assertPortfolioNotBlocked` (`lines 413-423`) blocks new entries (`PAPER_RECONCILIATION_DISCREPANCY_BLOCKED`).
  - When `balance == null && !requiresBalanceRecord` (legitimately uninitialized), reconciliation records `BALANCED` without fabricating balance rows.
  - When `balance != null`, `verifyPortfolioCashAndMarginVsLedger` (`lines 507-534`) + `unrealizedDiff` (`lines 323-326`) + `dualLedgerReport` (`lines 268-276`) verify cash, locked margin, available balance, realized net P&L, unrealized P&L, and `lastReconciledTxId` cursor.
  - *Minor note (LOW-impact observation, not a failure on normal workflows):* `requiresBalanceRecord` does not inspect orphaned `paper_daily_pnl`, `paper_reconciliation_runs`, or `emergency_stop_events` rows if all primary activity tables (`portfolio_transactions`, `paper_trading_sessions`, orders/fills/positions/snapshots) are empty; on any normally initialized/active portfolio, immutable `portfolio_transactions` or `paper_trading_sessions` rows are always present.
- **Test Evidence:** `Phase16_4_3_12RemediationIntegrationTest.medium2MissingPortfolioBalanceBlocksInitializedAndActivePaperPortfoliosButAllowsUninitialized` ([lines 527-690](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_12RemediationIntegrationTest.java#L527-L690)) verifies legitimately uninitialized (`BALANCED`, 0 rows created), missing balance after deposit (`DISCREPANCY_BLOCKED`), repeated recon determinism, active portfolio with `OPEN` position preserved + entry blocked (`PAPER_RECONCILIATION_DISCREPANCY_BLOCKED`), cash/margin/available mismatches, and full recovery to `BALANCED` upon restoration.
- **Verdict:** **VERIFIED RESOLVED**.

---

## 6. LOW-2 Python Symbol Allowlist Verification

- **Repo-Wide Search (`python-engine/app/**`):** Zero occurrences of `BTCUSDT` or `ETHUSDT` exist anywhere in `python-engine/app`. All `APPROVED_SYMBOLS` / `ApprovedInstrument` checks map strictly via `python-engine/app/schemas/market_data.py` ([lines 13-59](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/market_data.py#L13-L59)):
  - Permitted Delta Exchange India product identifiers: `BTCUSD` (`27`), `ETHUSD` (`3136`), `PAXGUSD` (`123006`).
  - Canonical aliases normalized exclusively to those 3 products: `BTC -> BTCUSD`, `ETH -> ETHUSD`, `PAXG -> PAXGUSD` (`strip().upper()` before lookup so case/whitespace cannot bypass).
- **Module-by-Module Verification:**
  - [paper_operations.py:20-70](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py#L20-L70): removed `BTCUSDT`/`ETHUSDT` (`APPROVED_SYMBOLS = frozenset({"BTC", "BTCUSD", "ETH", "ETHUSD", "PAXG", "PAXGUSD"})`); uses `resolve_approved_instrument` & `to_canonical_symbol`; unsupported observation symbols (`BTCUSDT`, `ETHUSDT`, `SOLUSD`, `DOGEUSD`) fail closed with `status="INVALID"`, `feed_healthy_for_entries=False`, and are excluded from `symbol_breakdown`.
  - [paper_ops.py:30-35](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py#L30-L35): `PaperExecutionSampleInput` applies `@field_validator("instrument_symbol")` rejecting invalid symbols with HTTP `422`.
  - [signal_engine.py:207-212](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/signal_engine.py#L207-L212), `strategy.py:190-201`, `backtest.py:150-154`: all delegate strictly to `resolve_approved_instrument`.
  - [example_ema_rsi_strategy.py:1-41](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/fixtures/example_ema_rsi_strategy.py#L1-L41): uses `["BTCUSD", "ETHUSD", "PAXGUSD"]`, explicitly marked test-fixture only, not wired into production execution.
- **Test Evidence:** Fresh `pytest` `test_paper_operations.py` (`2/2`) + `test_market_data.py` (`4/4`), confirming HTTP `200` with `feed_healthy_for_entries=False` + `INVALID` on unsupported observations and HTTP `422` on `BTCUSDT`/`ETHUSDT`/`SOLUSD`/`XRPUSD` in executions and `/api/v1/quant/signals/evaluate`.
- **Verdict:** **VERIFIED RESOLVED**.

---

## 7. LOW-3 Contract Specification Verification

- **Source Inspection ([PortfolioRiskManager.java:243-247, 485-496, 1178-1260](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java#L1178-L1260)):**
  - `resolveContractSpec` verifies `spec.getInstrument().getId().equals(instrument.getId())` (`CONTRACT_SPEC_INSTRUMENT_MISMATCH`), resolves `MarketDataInstrumentCatalog.findByExchangeSymbol(spec.getExchangeSymbol())` (`UNSUPPORTED_CONTRACT_SYMBOL`, restricted to `BTCUSD`/`27`, `ETHUSD`/`3136`, `PAXGUSD`/`123006`), verifies canonical symbol parity (`CONTRACT_SPEC_SYMBOL_MISMATCH`), checks `exchangeProductId` parity (`CONTRACT_SPEC_PRODUCT_ID_MISMATCH`), rejects future `effectiveFromUtc` (`CONTRACT_SPEC_INACTIVE`), rejects non-null `effectiveToUtc` (`CONTRACT_SPEC_EXPIRED`), checks `productState=='live'` & `tradingStatus=='operational'` (`CONTRACT_SPEC_INACTIVE`), verifies `specVerified` (`CONTRACT_SPEC_UNVERIFIED`, with `PaperTradingService:386` enforcing `allowUnverifiedPaperEstimate=false`), and rejects settlement currency mismatches. Null/unknown `contractSpecUuid` fails closed with zero fabricated fallback specs.
- **Residual LOW Finding (`LOW-3-NULL-PREC`):**
  1. Lines 1211 & 1232–1233 guard `exchangeProductId != null`, `productState != null`, and `tradingStatus != null`; thus a spec row with `null` values in those columns is only blocked by `specVerified=false` (unless a direct `PortfolioRiskManager.evaluateEntry` call sets `allowUnverifiedPaperEstimate=true`), rather than by `resolveContractSpec` directly.
  2. Repo-wide search (`getTickSize|getLotSize|getMinOrderQty`) confirms `tickSize`, `lotSize`, and `minOrderQty` on `ExchangeContractSpecEntity` are constrained positive at schema DDL level (`V2:86`) and enforced in Python backtesting, but are **not** validated against `entryPrice` tick increments or `quantity` lot/minimum increments inside `PortfolioRiskManager` or `PaperOrderService`.
- **Test Evidence:** `Phase16_4_3_12RemediationIntegrationTest.low3ContractSpecValidationRejectsWrongSymbolUnsupportedInactiveAndMissingSpecs` (`lines 693-777`) verifies valid spec, wrong symbol (`CONTRACT_SPEC_SYMBOL_MISMATCH`), unsupported symbol `BTCUSDT` (`UNSUPPORTED_CONTRACT_SYMBOL`), inactive/halted (`CONTRACT_SPEC_INACTIVE`), missing/null spec (`ResourceNotFoundException` / `CONTRACT_SPEC_UNVERIFIED`), and instrument-ID mismatch (`CONTRACT_SPEC_INSTRUMENT_MISMATCH`).
- **Verdict:** **VERIFIED RESOLVED FOR CORE PARITY (1 LOW residual: `LOW-3-NULL-PREC`)**.

---

## 8. LOW-4 Restart and `afterCommit` Verification

- **Source Inspection ([PaperMarketDataHealthService.java:73, 101-275, 318-348, 457-549](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java#L457-L549)):**
  - `runtimeConfirmedExchangeTsByInstrumentId` (`ConcurrentHashMap<Long, Instant>`) starts empty on every bean/JVM boot.
  - Both `recordObservation` (`lines 101-104`) and `isRuntimeConfirmed` (`lines 507-517`) truncate timestamps to `ChronoUnit.MICROS` for exact MySQL `DATETIME(6)` parity.
  - Under Spring `@Transactional`, valid fresh observations register `TransactionSynchronization.afterCommit()` (`lines 519-533`) to write `runtimeConfirmedExchangeTsByInstrumentId`; rolled-back transactions never fire `afterCommit()`. `OUTAGE` and `INVALID` and `STALE` paths register `clearRuntimeConfirmationAfterCommit` (`lines 134, 158, 203, 535-549`).
  - Duplicate (`lines 190-198`), out-of-order (`lines 179-189`), and invalid (`lines 152-172`) paths return before updating `runtimeConfirmedExchangeTsByInstrumentId` or saving `HEALTHY`.
  - Each instrument (`BTC`, `ETH`, `PAXG`) is tracked and confirmed independently (`instrument.getId()`). Existing open positions remain untouched (`findLatestValidMarkPrice` reads valid `HEALTHY` persisted mark prices without deleting positions).
- **`afterCommit` & Edge-Case Analysis:**
  - *Process crash after DB commit / before `afterCommit()`:* Next startup creates an empty `runtimeConfirmedExchangeTsByInstrumentId`; system fails closed safely until a fresh observation arrives.
  - *Duplicate `afterCommit()` execution:* `ConcurrentHashMap.put(id, ts)` and `.remove(id)` are idempotent for a fixed `ts`; concurrent observations on the same instrument serialize on `healthRepository.findByInstrumentIdForUpdate(instrument.getId())` (`line 125`). Even under extreme scheduling preemption between DB commit of Tx1 (`HEALTHY` at `t0`) and Tx2 (`OUTAGE` at `t1`), `assertHealthyForEntry` (`line 339`) checks DB `health.getHealthStatus() != HEALTHY` and `confirmedTs.isBefore(lastExchangeEventUtc)`, so it cannot fail open.
  - *Observation committed concurrently with entry check:* Window between DB commit and `afterCommit()` callback briefly yields `postRestartConfirmed=false` (fail closed safely).
- **Residual LOW Finding (`LOW-4-DTO-DUP`) & Multi-Instance Limitation (`LOW-4-DIST`):**
  1. **`LOW-4-DTO-DUP` (LOW):** In `recordObservation`, `OUT_OF_ORDER` (`line 188`) and `DUPLICATE` (`line 197`) return `toItem(saved, nowUtc, true)` with hardcoded `runtimeConfirmed = true` instead of `isRuntimeConfirmed(saved)`. Immediately after a fast restart when DB holds `HEALTHY` (`!stale`), sending a duplicate/out-of-order observation keeps `assertHealthyForEntry` and `getHealthSummary()` blocked (`UNKNOWN` / fail-closed), **but** the immediate `recordObservation` return payload reports `healthStatus=HEALTHY, entryPermitted=true`.
  2. **`LOW-4-DIST` (LOW / Architectural Limitation):** `runtimeConfirmedExchangeTsByInstrumentId` is a **single-process, JVM-local map**. It does not synchronize confirmation across multiple backend application instances: an observation committed via Instance B does not populate Instance A's map, so Instance A continues failing closed (`postRestartConfirmed=false`) until Instance A itself processes a valid observation. Distributed confirmation propagation would require a persisted boot/epoch token or Redis/DB instance coordination table. (Single-process deployment prevents fail-open bugs.)
- **Test Evidence:** Fresh `PaperMarketDataHealthRestartUnitTest` (`2/2` passed) and `Phase16_4_3_12RemediationIntegrationTest.low1AndLow4ServiceBoundaryAuthorizationAndFastRestartMarketDataIsolation` (`lines 827-873`) verify persisted `HEALTHY` immediate-restart blocking, duplicate replay blocking, out-of-order blocking, invalid blocking, per-instrument independent recovery, and `findLatestValidMarkPrice` position continuity.

---

## 9. LOW-1 Direct Service Authorization Verification

- **Source Inspection:**
  - [EmergencyStopService.java:605-641](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java#L605-L641): `enforceResetCallerAuthority` explicitly rejects `auth == null || !auth.isAuthenticated()` (`EMERGENCY_STOP_RESET_UNAUTHENTICATED`), missing `KILL_SWITCH_RESET` (`KILL_SWITCH_RESET_REQUIRED`), and `AuthenticatedUserPrincipal.userId() != actorUserId` (`ACTOR_MISMATCH`); `resolveEffectiveAuditRead` checks `PERM_AUDIT_READ` strictly and defaults `false` when unauthenticated. Notice `Principal` of type `Long` (as in Spring test tokens) is permitted by `if (auth.getPrincipal() instanceof AuthenticatedUserPrincipal p && ...)` (`line 622`).
  - [PaperTradingSupport.java:148-202](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java#L148-L202): `enforcePortfolioOwner` and `enforcePortfolioReadable` cross-check `resolveAuthenticatedUserId()` against `actorUserId` and `portfolio.getUser().getId()`.
  - [PaperEvidenceCollectionService.java:197-249](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java#L197-L249): enforces `@PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")`, `AccountScope.PAPER`, and `PaperTradingSupport.enforcePortfolioReadable`.
  - [PaperOperationalNotificationService.java:132-153](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java#L132-L153): enforces `@PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")`, throws `UNAUTHENTICATED` when `authUserId == null`, and blocks cross-user reads unless `AUDIT_READ` is held.
  - [PaperOperationsController.java:131-163](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/execution/paper/PaperOperationsController.java#L131-L163) & [PaperMarketDataHealthService.java:107-119](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java#L107-L119): check portfolio `PAPER` scope and ownership on portfolio-scoped market observations at both controller and service boundaries.
- **Residual LOW Finding (`LOW-1-FALLBACK`):**
  1. `PaperTradingSupport.resolveEffectiveAuditRead(true)` ([lines 188-202](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java#L188-L202)) ends with `return true;` whenever `SecurityContextHolder.getContext().getAuthentication()` is `null`, `ROLE_ANONYMOUS`, or has empty authorities. On Spring AOP-proxied beans, `@PreAuthorize` blocks unauthenticated callers first, so impact is restricted to unproxied direct Java instantiations or self-invocations bypassing `@PreAuthorize` with `canAuditRead=true`.
  2. `PaperEvidenceCollectionService.listPortfolioReports` (`line 239`) throws `IllegalArgumentException` on non-`PAPER` scope instead of `BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", ...)` as in `listPortfolioEvidence` (`line 210`).
- **Test Evidence:** `Phase16_4_3_12RemediationIntegrationTest.low1AndLow4ServiceBoundaryAuthorizationAndFastRestartMarketDataIsolation` ([lines 791-826](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_12RemediationIntegrationTest.java#L791-L826)) verifies `AuthenticationCredentialsNotFoundException` when unauthenticated, `AccessDeniedException` on insufficient authority, `UnauthorizedOperationException` on `actorUserId` spoofing and cross-user dispatch reads, and authorized `RISK_OFFICER` (`PAPER_READ` + `AUDIT_READ`) success.

---

## 10. Cross-Component Regression Findings

- **Emergency-stop reset respects missing-balance discrepancies:** Verified. Missing balance causes `PaperOperationalReconciliationService` to persist `DISCREPANCY_BLOCKED`, and `EmergencyStopService.verifyPaperPortfolioResetEvidence` (`lines 486-496`) rejects reset with `EMERGENCY_RECONCILIATION_NOT_BALANCED`.
- **Emergency-stop reset rejects stale/superseded reconciliation evidence:** Verified in code and `Phase16_4_3_12RemediationIntegrationTest:355-381`, subject to single-node `M-CONC-1` race caveat when a concurrent writer commits inside the pre-lock consistent read window.
- **New paper entries blocked during unresolved emergency locks:** Verified (`PaperTradingService.submitEntrySignal` routes unconditionally through `PortfolioRiskManager.evaluateEntry`, which enforces `EMERGENCY_LOCK_ACTIVE` at `line 268` and rejects via `RISK_GATE_REJECTED`).
- **Market-data restart recovery does not bypass risk reservations or missing balance:** Verified in `PaperTradingService.precheckEntry` (`lines 538-539`) -> `marketDataHealthService.assertHealthyForEntry` + `reconciliationService.assertPortfolioNotBlocked` -> `PortfolioRiskManager.evaluateEntry` (`reserveRisk=true`).
- **Contract registry mismatches fail before reservation:** Verified (`PortfolioRiskManager.evaluateEntry` invokes `resolveContractSpec` at `line 243` before `persistReservation` at `line 796`).
- **Python symbol validation and Java instrument validation agreement:** Verified (`BTCUSD`/`27`, `ETHUSD`/`3136`, `PAXGUSD`/`123006`, plus canonical `BTC`/`ETH`/`PAXG` aliases; `USDT` variants blocked in both runtimes).
- **`RISK_OFFICER` emergency close & reset compatibility:** Verified (`PaperOperationalRiskService.executeControlledPaperEmergencyClose` permits `KILL_SWITCH_TRIGGER` and `EmergencyStopService.resetEmergencyStop` permits `KILL_SWITCH_RESET + AUDIT_READ`, verified in integration tests).
- **Existing open positions protected during market-data outages:** Verified (`PaperMarketDataHealthService.findLatestValidMarkPrice` preserves position mark valuation and `assertHealthyForEntry` only gates new `ENTRY` submission in `PaperTradingService`).

---

## 11. Fresh Java Test Results

1. **Targeted Remediation Run:**
   - Command: `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" "-Dtest=PaperMarketDataHealthRestartUnitTest,Phase16_4_3_12RemediationIntegrationTest,RiskServiceIntegrationTest" test` (Temurin JDK `21.0.13`, Maven `3.10.1`)
   - Result: **`Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`**, **`BUILD SUCCESS`**, duration **`01:46 min`**.
   - Environment: `PaperMarketDataHealthRestartUnitTest` (unit/mocked stores, `2` tests), `Phase16_4_3_12RemediationIntegrationTest` (`4` tests, ephemeral MySQL `8.0.46`, Flyway `V1`–`V19` validated), `RiskServiceIntegrationTest` (`1` test, ephemeral MySQL `8.0.46`, Flyway `V1`–`V19` validated).
2. **Full Backend Test & Package Run:**
   - Command: `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package`
   - Result: **`Tests run: 175, Failures: 0, Errors: 0, Skipped: 0`**, **`BUILD SUCCESS`**, duration **`15:47 min`**, repackaged artifact at `backend/target/algoforge-backend-0.1.0-SNAPSHOT.jar`.
   - Database: Fresh ephemeral disposable MySQL `8.0.46` schemas per Spring integration suite (`Isolation level: REPEATABLE_READ`), destroyed on teardown. Zero persistent or `algoforge_dev` access.

---

## 12. Fresh Python Test Results

- **Command (in `python-engine/`):** `"C:\Users\Sanket Amte\AppData\Local\Programs\Python\Python314\python.exe" -m pytest -v` (`Python 3.14.3`, `pytest 9.1.1`)
- **Result:** **`20 passed, 0 failed`** (`1` Starlette `httpx` deprecation warning, duration **`3.70s`**). Pure in-memory/FastAPI `TestClient` execution; zero live DB or exchange calls. (Note: plain `python` on Windows PATH points to the WindowsApps Store alias which fails with OS access denied; explicit interpreter path above runs `Python 3.14.3` directly.)

---

## 13. Fresh Frontend Results

Executed sequentially from repository root:
- `npx tsc --noEmit`: **PASS (`0` errors, exit `0`)**.
- `npx tsc -b --noEmit`: **PASS (`0` errors, exit `0`)**.
- `npx vitest run`: **PASS — `11` test files passed, `32` tests passed, `0` failed** (`11.68s`, exit `0`).
- `npx vite build`: **PASS — `3288` modules transformed and bundled cleanly** (`3.77s`, exit `0`).

---

## 14. Database Verification

- All Flyway migrations `V1`–`V19` remain completely unmodified (`git status --short` confirms zero migration edits and zero `V20+` files created).
- Disposable MySQL `8.0.46` startup logs verified `Successfully validated 19 migrations` and sequential application `V1` through `V19` with `spring.jpa.hibernate.ddl-auto=validate` succeeding cleanly across all integration suites.
- `algoforge_dev` (`127.0.0.1:3306`) verified offline (`PORT_3306_OPEN=False`) and untouched before, during, and after the audit.

---

## 15. Live-Trading Isolation Verification

Verified via direct inspection of [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml), `RbacConstants.java`, `V12`, `V17`, `DeltaIndiaPublicRestClient.java`, `SystemMonitoringService.java`, `StrategyLifecycleService.java`, `PortfolioRiskManager.java`, `PaperOperationsOrchestrationService.java`, and `python-engine`:
- `algoforge.exchange.delta-india.enabled` defaults to `false` (`application.yml:57`).
- `algoforge.market-data.delta-india.enabled` defaults to `false` (`application.yml:60`).
- `LIVE_EXECUTION_CONTROL` (`V12:42, 58`, `V17:78`) has **zero default role grants** and was not assigned anywhere.
- Zero private Delta Exchange order-placement endpoints exist in active Java or Python execution flows (`PaperOperationsOrchestrationService`, `PaperOperationalRiskService`, `PortfolioRiskManager` operate on `AccountScope.PAPER` / disabled execution control port).
- Zero automatic `PAPER`-to-`LIVE` transitions exist.
- Zero production paper-trading sessions were created and the real 60-day qualification clock remains **NOT STARTED**.

---

## 16. Git Preservation Verification

| Metric | Pre-Audit (`15:28+05:30`) | Post-Audit (`15:52+05:30`) | Notes |
|---|---:|---:|---|
| Branch | `main` | `main` | Preserved |
| HEAD Commit | `dbd0886ef3076bfc7c63ad5b11fbff745e955acd` | `dbd0886ef3076bfc7c63ad5b11fbff745e955acd` | Zero commits/pushes |
| Modified | `113` | `113` (`+0`) | Zero existing files modified |
| Deleted | `64` | `64` (`+0`) | Preserved |
| Untracked | `156` | `157` (`+1`: this report) | Report added only |
| Total `git status --short` entries | `333` | `334` | Pre-audit `333` entries (`332` + `PHASE_16_4_3_12_..._REPORT.md`) preserved 100% intact |

---

## 17. All Findings by Severity

| Severity | ID | File / Method / Lines | Verified Finding | Recommendation |
|---|---|---|---|---|
| **MEDIUM** | **`M-CONC-1`** | [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) `resetEmergencyStop` (`L259-L270`), `verifyPaperPortfolioResetEvidence` (`L418-L530`) | Under InnoDB `REPEATABLE READ`, `userRepository.findById(actorUserId)` (`L259`) is a non-locking `SELECT` executed before `findByExternalUuidForUpdate` (`L263`) and `findByIdForUpdate` (`L268`). This pins the transaction's MVCC snapshot pre-lock; non-locking queries in `verifyPaperPortfolioResetEvidence` then read stale pre-lock state and can miss a concurrently committed `IN_PROGRESS` emergency close, `DISCREPANCY_BLOCKED` recon, or new exposure/activity. | Acquire `stop` and `portfolio` `FOR UPDATE` locks **before** any non-locking `SELECT` (or execute `resetEmergencyStop` under `READ_COMMITTED` isolation / locking reads on close & recon records). |
| **MEDIUM** | **`M-CONC-2`** | [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) `verifyServerSideResetEvidence` (`L376-L395`), `hasPaperPortfolioExposureOrActivity` (`L399-L405`) | Platform-wide `GLOBAL` / `PAPER_ONLY` reset (`portfolio == null`) locks `emergency_stop_events` only, scanning `PAPER` portfolios without `FOR UPDATE` so concurrent portfolio activity/entries are not serialized against reset; `hasPaperPortfolioExposureOrActivity` also omits `PENDING` `RISK_RESERVATION` outbox rows and `portfolio_transactions`. | Lock scanned `PAPER` portfolios (`FOR UPDATE` in ID-ascending order to avoid deadlocks) and include `RISK_RESERVATION` + `portfolio_transactions` checks in `hasPaperPortfolioExposureOrActivity`. |
| **LOW** | **`LOW-3-NULL-PREC`** | [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java) `resolveContractSpec` (`L1211-L1239`), `evaluateEntry` | `resolveContractSpec` only checks `exchangeProductId`, `productState`, and `tradingStatus` when non-null (mitigated in `PaperTradingService` by `allowUnverifiedPaperEstimate=false` + `specVerified`); additionally `tickSize`, `lotSize`, and `minOrderQty` increments are not enforced against submitted order prices/quantities. | Require non-null `exchangeProductId`, `productState`, `tradingStatus` and enforce tick/lot/min-qty increments if exchange parity is tightened. |
| **LOW** | **`LOW-4-DTO-DUP`** | [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java) `recordObservation` (`L188, L197`) | `OUT_OF_ORDER` (`L188`) and `DUPLICATE` (`L197`) return `toItem(saved, nowUtc, true)` with hardcoded `runtimeConfirmed=true` instead of `isRuntimeConfirmed(saved)`. While `assertHealthyForEntry()` and `getHealthSummary()` safely stay blocked after restart, the immediate DTO from a duplicate/out-of-order replay reports `entryPermitted=true`. | Pass `isRuntimeConfirmed(saved)` to `toItem(...)` on `OUT_OF_ORDER` and `DUPLICATE` branches. |
| **LOW** | **`LOW-4-DIST`** | [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java) `runtimeConfirmedExchangeTsByInstrumentId` (`L73`) | JVM-local `ConcurrentHashMap` cannot share post-restart runtime confirmation across multiple backend instances (an observation committed on Instance B leaves Instance A failing closed until Instance A receives an observation). Single-process fail-closed behavior holds safely. | Document single-instance requirement in operational runbooks, or replace with distributed boot-epoch table/Redis key if scaling horizontally. |
| **LOW** | **`LOW-1-FALLBACK`** | [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java) (`L188-L202`), [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java) (`L239`) | `PaperTradingSupport.resolveEffectiveAuditRead(true)` falls back to `return true` when `SecurityContextHolder` auth is `null`, anonymous, or authority-empty (mitigated on Spring-proxied beans by `@PreAuthorize`); `listPortfolioReports` throws `IllegalArgumentException` instead of `BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", ...)` on `LIVE` scope. | Change `resolveEffectiveAuditRead` fallback to `false` (require explicit system identity or `AUDIT_READ`) and align `listPortfolioReports` exception type. |

---

## 18. Remaining Risks and Mitigations

- **Concurrency under `REPEATABLE READ` during Emergency Reset (`M-CONC-1` / `M-CONC-2`):** Until resolved, operators must follow sequential operational protocol (wait for all `PaperOperationalRiskService` emergency close operations and final post-close `reconcile` runs to complete before invoking `resetEmergencyStop`), and use portfolio-scoped stops cleanly in single-backend deployments.
- **Single-Node Market-Data Runtime Confirmation (`LOW-4-DIST`):** Controlled forward paper operations must deploy as a single JVM backend instance unless distributed market-data boot-epoch confirmation is added.
- **Public Read-Only Market-Data & Live Flags Disabled:** Real-time market observations for paper operations require explicit feed ingestion or manual observation seeding while `algoforge.market-data.delta-india.enabled=false`.
- **Forward Qualification Evidence:** Zero real 60-day / 50-trade production qualification evidence exists yet (`NOT STARTED`).

---

## 19. Evidence Reference Index

- **Risk / Emergency Stop:** [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java), [RiskController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/risk/RiskController.java), [RiskDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/dto/RiskDtos.java), [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java), [ExchangeContractSpecEntity.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/ExchangeContractSpecEntity.java), [MarketDataInstrumentCatalog.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/MarketDataInstrumentCatalog.java).
- **Paper Execution & Operations:** [PaperOperationalReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java), [PaperTradingReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java), [PaperOperationalRiskService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalRiskService.java), [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java), [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java), [PaperTradingService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingService.java), [PaperOrderService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOrderService.java), [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java), [PaperOperationalNotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java), [PaperOperationsController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/execution/paper/PaperOperationsController.java), [PaperOperationsOrchestrationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationsOrchestrationService.java).
- **Python Engine:** [paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py), [paper_ops.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py), [market_data.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/market_data.py), [paper_ops API](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/api/paper_ops.py), [signal_engine.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/signal_engine.py), [example_ema_rsi_strategy.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/fixtures/example_ema_rsi_strategy.py).
- **Tests:** [Phase16_4_3_12RemediationIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_12RemediationIntegrationTest.java), [PaperMarketDataHealthRestartUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/execution/paper/PaperMarketDataHealthRestartUnitTest.java), [RiskServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java), [test_paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/tests/test_paper_operations.py).

---

**Final Verdict Notice:** This approval is strictly scoped to independent verification and does **not** authorize applying migrations to `algoforge_dev`, creating production paper-trading sessions, starting the 60-day qualification clock, or enabling live exchange trading without explicit operator authorization and resolution or formal acceptance of conditions `M-CONC-1` and `M-CONC-2`.

**`APPROVED WITH CONDITIONS`**
