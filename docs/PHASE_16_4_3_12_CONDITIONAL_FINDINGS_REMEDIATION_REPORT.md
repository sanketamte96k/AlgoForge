# PHASE 16.4.3.12 — FINAL CONDITIONAL FINDINGS REMEDIATION REPORT

**Date:** `2026-12-11T15:25:00+05:30`  
**Repository:** `C:\Study Roadmap\PROJECTS\SignalForge-Crypto\` (`branch main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`)  
**Verdict:** **`REMEDIATION COMPLETE — READY FOR FINAL RE-AUDIT`**

---

## 1. Executive Summary

All conditional findings from the Phase 16.4.3.11 independent audit (**2 Medium** and **4 Low** findings) have been remediated cleanly without altering the platform architecture, weakening safety controls, or touching live trading switches. Every fix is backed by deterministic unit and disposable-MySQL `8.0.46` integration tests alongside full Java, Python, and Frontend verification suites:

- **MEDIUM-1:** [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) no longer trusts client-supplied `exposureReconciled`; reset clearance now strictly verifies server-side persisted `BALANCED` reconciliation runs, `COMPLETED` emergency-close execution trackers, zero remaining open orders/positions/reservations, freshness against emergency stop trigger & close completion, zero post-reconciliation trading/ledger activity, `KILL_SWITCH_RESET` + `AUDIT_READ` / ownership authorization, `REQUIRES_NEW` audit trails on rejected attempts, and lock-serialized concurrent idempotency.
- **MEDIUM-2:** [PaperOperationalReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java) no longer skips cash/margin ledger checks when `PortfolioBalanceEntity` is null; initialized or active `PAPER` portfolios with a missing balance row fail closed as `DISCREPANCY_BLOCKED`, block new entries, preserve open positions untouched, never fabricate balance rows, and keep genuinely uninitialized portfolios deterministic (`BALANCED` with zero balance rows synthesized).
- **LOW-2:** [paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py) and [paper_ops.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py) remove `"BTCUSDT"` and `"ETHUSDT"`, align exclusively to the approved Delta Exchange India registry (`BTCUSD`, `ETHUSD`, `PAXGUSD` and canonical `BTC`, `ETH`, `PAXG`), and enforce strict FastAPI/Pydantic rejection at the Python API boundary.
- **LOW-3:** [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java) (`resolveContractSpec`) now validates `exchangeSymbol` against `MarketDataInstrumentCatalog.findByExchangeSymbol(...)` (`BTCUSD`, `ETHUSD`, `PAXGUSD`), verifies canonical symbol + instrument ID + verified Delta product ID alignment, and rejects expired or non-operational contract specifications (`productState != 'live'` / `tradingStatus != 'operational'`).
- **LOW-4:** [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java) enforces runtime post-restart observation confirmation (`runtimeConfirmedExchangeTsByInstrumentId`, truncated to `ChronoUnit.MICROS` for exact MySQL `DATETIME(6)` parity) so persisted `HEALTHY` DB rows cannot authorize entries across fast restarts until a fresh, valid, non-duplicate, monotonically ordered observation commits for each instrument independently, without forcing position closures.
- **LOW-1:** Direct service-boundary authorization in [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java), [PaperOperationalNotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java), and [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java) was reviewed and hardened so unauthenticated contexts, missing `PAPER_READ`/`AUDIT_READ` grants, `actorUserId` spoofing, `LIVE`-scope evidence lookups, and cross-user notification dispatch reads are blocked directly at the service layer.

---

## 2. Original Audit Findings

| ID | Severity | Original Finding Summary |
|---|---|---|
| **MEDIUM-1** | Medium | `EmergencyStopService.resetEmergencyStop` relied on client-supplied `request.exposureReconciled() == true` instead of verifying persisted `PaperReconciliationRunEntity` (`BALANCED`) and `PaperEmergencyCloseExecutionEntity` (`COMPLETED`) evidence server-side. |
| **MEDIUM-2** | Medium | `PaperOperationalReconciliationService.runOperationalReconciliation` guarded `verifyPortfolioCashAndMarginVsLedger` with `if (balance != null)`, skipping ledger comparison when an initialized/active portfolio lacked `PortfolioBalanceEntity`. |
| **LOW-2** | Low | `python-engine/app/services/paper_operations.py` included unsupported `"BTCUSDT"` and `"ETHUSDT"` in `APPROVED_SYMBOLS`. |
| **LOW-3** | Low | `PortfolioRiskManager.resolveContractSpec` matched `instrument.id` without verifying approved exchange symbol (`BTCUSD`/`ETHUSD`/`PAXGUSD`), canonical registry parity, or non-operational product status. |
| **LOW-4** | Low | `PaperMarketDataHealthService` persisted `HEALTHY` timestamps remained valid across fast restarts (`< staleThresholdSeconds`) without requiring a fresh post-restart market observation. |
| **LOW-1** | Low | Service-boundary read helpers in `PaperEvidenceCollectionService` and `PaperOperationalNotificationService.listRecentDispatches` lacked explicit service-layer authorization checks on direct Java calls. |

---

## 3. Files Inspected

- **Risk & Emergency Stop:** [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java), [RiskController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/risk/RiskController.java), [RiskDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/dto/RiskDtos.java), [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java), [RiskCalculationSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/RiskCalculationSupport.java), [RiskServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java), [riskApi.ts](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/riskApi.ts).
- **Paper Operations, Recon, Health & Auth:** [PaperOperationalReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java), [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java), [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java), [PaperOperationalNotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java), [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java), [PaperOperationalRiskService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalRiskService.java), [PaperTradingService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingService.java), [PaperTradingReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java), [PaperOperationsOrchestrationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationsOrchestrationService.java), [MarketDataInstrumentCatalog.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/marketdata/MarketDataInstrumentCatalog.java).
- **Repositories & Python Engine:** `PaperEmergencyCloseExecutionRepository`, `PaperReconciliationRunRepository`, `PaperOrderRepository`, `PaperPositionRepository`, `PaperTransactionRepository`, `PortfolioTransactionRepository`, `PaperTradingSessionRepository`, `PaperPortfolioSnapshotRepository`, `OutboxEventRepository`, `PortfolioBalanceRepository`, [paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py), [paper_ops.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py), [market_data.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/market_data.py), and [test_paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/tests/test_paper_operations.py).

---

## 4. Files Changed

| Area | File | Purpose |
|---|---|---|
| **Java Services** | [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) | Server-side reconciliation & emergency-close verification, idempotent reset, `REQUIRES_NEW` rejection audit, ownership/RBAC guard (MEDIUM-1). |
| | [RiskController.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/risk/RiskController.java) | Passes verified `AUDIT_READ` authority claim into `resetEmergencyStop`. |
| | [RiskDtos.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/dto/RiskDtos.java) | Documents deprecated/ignored `exposureReconciled` field on `ResetEmergencyStopRequest`. |
| | [PaperOperationalReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java) | Enforces mandatory balance checks for initialized/active PAPER portfolios while keeping uninitialized portfolios clean without fabrication (MEDIUM-2). |
| | [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java) | Validates exchange symbol (`BTCUSD`/`ETHUSD`/`PAXGUSD`), canonical registry parity, product ID, and active operational status in `resolveContractSpec` (LOW-3). |
| | [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java) | Enforces post-restart per-instrument runtime confirmation with `ChronoUnit.MICROS` MySQL `DATETIME(6)` parity and `afterCommit()` registration (LOW-4). |
| | [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java) | Cross-checks authenticated `SecurityContextHolder` user identity in `enforcePortfolioOwner` and `enforcePortfolioReadable` (LOW-1). |
| | [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java) | Adds `@PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")` and `PAPER` scope validation on `listPortfolioEvidence` / `listPortfolioReports` (LOW-1). |
| | [PaperOperationalNotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java) | Enforces authenticated context + target user ownership or `AUDIT_READ` + `@PreAuthorize` on `listRecentDispatches` (LOW-1). |
| **Java Repositories** | [PaperEmergencyCloseExecutionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperEmergencyCloseExecutionRepository.java), [PaperTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperTransactionRepository.java), [PaperOrderRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperOrderRepository.java), [PaperPositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java), [PortfolioTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioTransactionRepository.java), [PaperTradingSessionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperTradingSessionRepository.java), [PaperPortfolioSnapshotRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPortfolioSnapshotRepository.java), [OutboxEventRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OutboxEventRepository.java) | Added scoped query helpers for emergency close completion checks, post-reconciliation activity detection, and initialized-portfolio lifecycle probes. |
| **Python Engine** | [paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py), [paper_ops.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py) | Removed `BTCUSDT`/`ETHUSDT`, reused `resolve_approved_instrument`/`to_canonical_symbol`, enforced API-boundary validation on execution samples (LOW-2). |
| **Frontend API Client** | [riskApi.ts](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/riskApi.ts) | Marked `exposureReconciled?: boolean` optional & `@deprecated` in `resetEmergencyStop`. |
| **Tests** | [Phase16_4_3_12RemediationIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_12RemediationIntegrationTest.java), [PaperMarketDataHealthRestartUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/execution/paper/PaperMarketDataHealthRestartUnitTest.java), [RiskServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java), [NotificationProducerAndOutboxDispatcherIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/NotificationProducerAndOutboxDispatcherIntegrationTest.java), [PaperTradingServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PaperTradingServiceIntegrationTest.java), [Phase16_4_3_8EndToEndLifecycleIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_8EndToEndLifecycleIntegrationTest.java), [test_paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/tests/test_paper_operations.py) | Added comprehensive remediation tests and updated legacy helpers to exercise the authoritative `recordObservation` & `reconcile` gates truthfully. |

---

## 5. MEDIUM-1 Remediation & Test Evidence

- **Server-Side Authority:** [EmergencyStopService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/EmergencyStopService.java) locks `EmergencyStopEventEntity` and scoped `PortfolioEntity` (`FOR UPDATE`), verifies `KILL_SWITCH_RESET` + caller-principal parity + `AUDIT_READ` or ownership, and requires `clearanceConfirmed=true` while ignoring `request.exposureReconciled()`.
- **Checks Enforced Before Unlocking `PAPER` Stops:**
  1. Zero open paper orders, zero `OPEN` positions, and zero `PENDING` `RISK_RESERVATION` outbox events.
  2. Zero `IN_PROGRESS` emergency closes on the portfolio; latest close execution for the stop and portfolio is `COMPLETED` with `completedAtUtc != null`, `failedOperationsCount == 0`, `unresolvedOrdersCount == 0`, and `unresolvedPositionsCount == 0`.
  3. Persisted `PaperReconciliationRunEntity` belongs to the exact target portfolio, has status `BALANCED` (`discrepancyCount == 0`, `ambiguousOrdersCount == 0`), does not predate `stop.triggeredAtUtc` or latest emergency close completion, and is within `algoforge.risk.emergency-reset-max-reconciliation-age-seconds` (`86400s` default).
  4. Zero newer `portfolio_transactions`, `paper_transactions`, `paper_orders`, `paper_positions`, or `paper_emergency_close_executions` updates after `reconciledAtUtc`.
- **Idempotency & Audit:** Failed checks commit `EMERGENCY_STOP_RESET_REJECTED` via `PROPAGATION_REQUIRES_NEW` while preserving `isActive=true`. Verified clearance records `EMERGENCY_STOP_MANUALLY_CLEARED` + `EMERGENCY_STOP_RESET` evidence; subsequent concurrent duplicate calls return `active=false` idempotently with identical `resetAtUtc`.
- **Evidence:** All 11 required scenarios verified passing in `Phase16_4_3_12RemediationIntegrationTest.medium1ServerSideEmergencyStopResetVerificationEnforcesPersistedEvidence` and `RiskServiceIntegrationTest`.

---

## 6. MEDIUM-2 Remediation & Test Evidence

- **Implementation:** [PaperOperationalReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalReconciliationService.java) unconditionally runs `computePortfolioLedgerTotals(portfolioId, currency)`. When `balance == null`, `requiresBalanceRecord` evaluates true if any `portfolio_transactions`, other currency balance rows, `paper_trading_sessions`, `paper_orders`, `paper_fills`, `paper_positions`, `paper_transactions`, `paper_portfolio_snapshots`, or `PENDING` `RISK_RESERVATION` entries exist.
- **Behavior Verified:**
  - Initialized or active `PAPER` portfolios with missing balance fail closed (`DISCREPANCY_BLOCKED`) with explicit discrepancy diagnostics, preserve existing open positions, block new entries (`PAPER_RECONCILIATION_DISCREPANCY_BLOCKED`), and remain deterministic across repeated runs without fabricating balance rows.
  - Legitimately uninitialized portfolios (zero balance/tx/session/order/position/snapshot history) succeed cleanly as `BALANCED` with zero fabricated `portfolio_balances` rows.
  - Cash, locked margin, and available balance mismatches fail closed (`DISCREPANCY_BLOCKED`) and recover cleanly once restored to match the ledger.
- **Evidence:** Verified passing across all 10 required scenarios in `Phase16_4_3_12RemediationIntegrationTest.medium2MissingPortfolioBalanceBlocksInitializedAndActivePaperPortfoliosButAllowsUninitialized`.

---

## 7. LOW-2 Python Allowlist Results

- Removed `"BTCUSDT"` and `"ETHUSDT"` from `APPROVED_SYMBOLS` in [paper_operations.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/services/paper_operations.py); standardized resolution via `resolve_approved_instrument` and `to_canonical_symbol` from [market_data.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/market_data.py) (`BTCUSD`/`BTC`, `ETHUSD`/`ETH`, `PAXGUSD`/`PAXG`).
- Added Pydantic `@field_validator` on `PaperExecutionSampleInput.instrument_symbol` in [paper_ops.py](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/python-engine/app/schemas/paper_ops.py) rejecting unsupported symbols (`422`) at the API boundary, while unsupported observation symbols (`BTCUSDT`, `ETHUSDT`, `SOLUSD`, `DOGEUSD`) fail closed with `status="INVALID"` and `feed_healthy_for_entries=False` without polluting `symbol_breakdown`.
- **Evidence:** Verified in `test_paper_operations.py::test_paper_ops_allows_only_three_delta_products_and_rejects_usdt_and_unsupported` (`20/20` pytest passing).

---

## 8. LOW-3 Contract Specification Results

- Updated [PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java) (`resolveContractSpec`) to require `MarketDataInstrumentCatalog.findByExchangeSymbol(spec.getExchangeSymbol())` (`BTCUSD`, `ETHUSD`, `PAXGUSD`), verify `approvedSpec.canonicalSymbol()` parity against `instrument.getSymbol()`, verify `exchangeProductId` parity when set (`27`, `3136`, `123006`), and reject future `effectiveFromUtc`, non-null `effectiveToUtc`, or non-operational `productState != 'live'` / `tradingStatus != 'operational'` specs. Missing/null `contractSpecUuid` continues failing closed (`CONTRACT_SPEC_UNVERIFIED` / `ResourceNotFoundException`) with zero fallback specs invented.
- **Evidence:** Verified across all 6 scenarios in `Phase16_4_3_12RemediationIntegrationTest.low3ContractSpecValidationRejectsWrongSymbolUnsupportedInactiveAndMissingSpecs` and `RiskServiceIntegrationTest`.

---

## 9. LOW-4 Restart Recovery Results

- Updated [PaperMarketDataHealthService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperMarketDataHealthService.java) with an empty-on-boot `runtimeConfirmedExchangeTsByInstrumentId` map keyed per instrument, updated exclusively inside `afterCommit()` (or directly when non-transactional) only after valid, non-duplicate, monotonically advancing, non-stale `HEALTHY` observations save to DB. All timestamp comparisons truncate to `ChronoUnit.MICROS` to match MySQL `DATETIME(6)` precision cleanly. Existing positions and `findLatestValidMarkPrice` valuation remain unaffected during feed recovery.
- **Evidence:** Verified deterministically across immediate restart, post-stale restart, zero-observation post-restart block, duplicate replay block, out-of-order replay block, fresh recovery, and independent `BTC`/`ETH`/`PAXG` recovery in [PaperMarketDataHealthRestartUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/execution/paper/PaperMarketDataHealthRestartUnitTest.java) (`2/2`) and `Phase16_4_3_12RemediationIntegrationTest` (`low1AndLow4...`).

---

## 10. LOW-1 Authorization Review

- Audit of direct Java invocations identified two hardening improvements implemented alongside ownership checks:
  - Added `@PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")` and `AccountScope.PAPER` scope verification on [PaperEvidenceCollectionService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperEvidenceCollectionService.java), plus caller-principal identity enforcement in [PaperTradingSupport.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingSupport.java) (`enforcePortfolioOwner` & `enforcePortfolioReadable`) preventing `actorUserId` spoofing.
  - Added `@PreAuthorize("hasAnyAuthority('PAPER_READ','AUDIT_READ')")` and authenticated caller vs target `userId` (`|| AUDIT_READ`) enforcement on [PaperOperationalNotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperOperationalNotificationService.java) (`listRecentDispatches`).
- **Evidence:** Verified direct-service rejection (`AuthenticationCredentialsNotFoundException`, `AccessDeniedException`, `UnauthorizedOperationException`) and authorized `RISK_OFFICER` access in `Phase16_4_3_12RemediationIntegrationTest.low1AndLow4ServiceBoundaryAuthorizationAndFastRestartMarketDataIsolation`.

---

## 11. Targeted Test Results

- **Remediation Targeted Batch (`PaperMarketDataHealthRestartUnitTest,Phase16_4_3_12RemediationIntegrationTest,RiskServiceIntegrationTest`):** `7 run, 0 failures, 0 errors, 0 skipped` (`BUILD SUCCESS`).
- **Regression Affected Batch (`ConcurrencyLockingIsolationTest,NotificationProducerAndOutboxDispatcherIntegrationTest,PaperTradingServiceIntegrationTest,Phase16_4_3_12RemediationIntegrationTest,Phase16_4_3_9ForwardOperationsIntegrationTest`):** `13 run, 0 failures, 0 errors, 0 skipped` (`BUILD SUCCESS`, `03:58 min`).

---

## 12. Full Java Test & Build Results

- **Command (from workspace root):** `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` (run using Temurin `21.0.13` & Apache Maven `3.10.1` against isolated ephemeral disposable MySQL `8.0.46` schemas).
- **Result:** **`Tests run: 175, Failures: 0, Errors: 0, Skipped: 0`**, **`BUILD SUCCESS`** (`17:13 min`), executable JAR repackaged cleanly at `backend/target/algoforge-backend-0.1.0-SNAPSHOT.jar`.

---

## 13. Python Test Results

- **Command (in `python-engine`):** `python -m pytest -v` (Python `3.14.3`, `pytest 9.1.1`).
- **Result:** **`20 passed, 0 failed`** (`5.28s`).

---

## 14. Frontend Test & Build Results

- `npx tsc --noEmit`: **`0` errors**.
- `npx tsc -b --noEmit`: **`0` errors**.
- `npx vitest run`: **`11` test files passed, `32` tests passed, `0` failed** (`14.86s`).
- `npx vite build`: **PASS** (`3288` modules transformed and bundled in `4.80s`).

---

## 15. Database Safety Confirmation

- All `V1`–`V19` Flyway migration files remain **100% untouched** (`git status` confirmed); no `V20` migration was required.
- All integration tests ran solely against ephemeral disposable MySQL `8.0.46` instances destroyed on teardown.
- `algoforge_dev` (`127.0.0.1:3306`) remained unreachable (`TcpTestSucceeded: False`) and completely untouched.

---

## 16. Git Preservation Confirmation

- **Pre-Remediation Git Baseline:** Branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `325` uncommitted entries preserved.
- **Post-Remediation Git State:** Branch `main`, HEAD `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `332` uncommitted entries (pre-existing changes preserved intact alongside Phase 16.4.3.12 code/test fixes and this report). Zero commits, zero pushes, and zero destructive Git commands (`reset`, `restore`, `clean`) were run.

---

## 17. Remaining Risks

- All read-only market-data & live-exchange adapters intentionally remain disabled (`algoforge.exchange.delta-india.enabled=false`, `algoforge.market-data.delta-india.enabled=false`) and `LIVE_EXECUTION_CONTROL` holds `0` role grants.
- Because `PaperMarketDataHealthService` now strictly fails closed on restart until fresh observations arrive, operational runbooks must ensure scheduled/streaming market-data observations resume cleanly after any JVM restart before automated paper signal entries trigger (without impacting existing open positions).
- Production 60-calendar-day / 50-trade forward qualification remains **NOT STARTED** and has not accumulated real wall-clock forward evidence.

---

## 18. Final Recommendation

Both **MEDIUM** findings (**MEDIUM-1**, **MEDIUM-2**) and all four **LOW** items (**LOW-1**, **LOW-2**, **LOW-3**, **LOW-4**) identified in Phase 16.4.3.11 are fully remediated and verified with zero test failures (`175/175` Java, `20/20` Python, `32/32` Vitest, `0` TypeScript errors, Vite production build clean).

This report does **not** authorize live trading, private Delta Exchange credentials, migration promotion to `algoforge_dev`, or starting the production 60-day qualification clock without explicit operator review.

**`REMEDIATION COMPLETE — READY FOR FINAL RE-AUDIT`**
