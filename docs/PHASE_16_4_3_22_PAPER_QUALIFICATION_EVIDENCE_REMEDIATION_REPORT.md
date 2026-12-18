# PHASE 16.4.3.22 — PAPER QUALIFICATION EVIDENCE ACCURACY & PAGINATION REMEDIATION REPORT

**Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)  
**Branch / Commit:** `main` (`dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, uncommitted workspace state preserved)  
**Target Scope:** Remediate findings `AUDIT-21-01` and `AUDIT-21-02` from the Phase 16.4.3.21 independent audit  
**Remediated Outcome:** **COMPLETE — ALL FULL-STACK REGRESSION & ISOLATED MYSQL 8.0.46 CHECKS PASSED**  
**`QUALIFICATION_CLOCK_STARTED`:** `false` (no production session, order, or real qualification clock started)

---

## 1. Executive Verdict

Both low-severity qualification findings identified in Phase 16.4.3.21 (`AUDIT-21-01` and `AUDIT-21-02`) have been remediated cleanly in Java without schema changes (`V1–V19` unchanged) and without weakening any risk, ledger, accounting, or qualification thresholds:

1. **`AUDIT-21-01` (Fixed):** [`StrategyQualificationService.collectPaperEvidence`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) and [`AcceptanceGateEvaluator`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/AcceptanceGateEvaluator.java) no longer read post-P&L `PortfolioBalanceEntity.cashBalance` or fall back to a silent `DEFAULT_INR_CAPITAL` (`10000.00`). Qualification now resolves starting capital strictly from the verified initial eligible `INR` `PAPER` `DEPOSIT` ledger entry in `portfolio_transactions`, rejects missing, below-minimum (`< ₹10,000.00`), reversed, transfer/unrelated, non-INR, non-PAPER, or duplicate/ambiguous initialization evidence fail-closed (`PAPER_TRADING_FAILED`), and anchors net return and drawdown percentages strictly to the verified original capital.
2. **`AUDIT-21-02` (Fixed):** Fixed `PageRequest.of(0, 1000)` / `PageRequest.of(0, 200)` truncation and post-fetch in-memory filtering in `StrategyQualificationService` have been replaced with deterministic DB-scoped **keyset cursor pagination** (`id > afterId ORDER BY id ASC`, `STREAM_BATCH = 200`) across sessions, positions, portfolio transactions, and strategy risk violations, paired with pre-scan/post-scan watermark verification (`captureWatermarks` / `verifySnapshotConsistency`) that fails closed on snapshot drift or attribution mismatch. [`PaperTradingReconciliationService`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java) was also upgraded from offset pagination (`PageRequest.of(page++, ...)`) to keyset cursor streaming for orders and positions so cross-page dual-ledger reconciliation remains complete and duplicate-free past 1,000+ records.

---

## 2. Root Causes Identified

### `AUDIT-21-01` — Starting-Capital & Silent Fallback Defect
- Previously, `StrategyQualificationService.collectPaperEvidence()` looked up `portfolioBalanceRepository.findByPortfolio_IdAndCurrency(id, "INR").map(PortfolioBalanceEntity::getCashBalance).orElse(DEFAULT_INR_CAPITAL)`.
- Because `cash_balance` reflects cumulative realized P&L, fees, funding, and later deposits, profitable accounts overstated starting capital (diluting drawdown/return ratios), losing accounts understated starting capital, and un-deposited paper portfolios silently fell back to `10000.00000000`.
- `AcceptanceGateEvaluator.computePaperStats()` also contained a silent `10000.00000000` fallback if `startingCapital` was `null` or `<= 0`.

### `AUDIT-21-02` — Fixed 1,000-Record Truncation & Offset-Shift Risk
- `StrategyQualificationService.collectPaperEvidence()` previously called `paperPositionRepository.findByStrategyVersion_IdOrderByOpenedAtUtcAscIdAsc(version.getId(), PageRequest.of(0, 1000))` and `findByStrategyVersion_IdOrderByCreatedAtUtcAscIdAsc(..., PageRequest.of(0, 200))` across *all* portfolios before filtering by `paperPortfolio.getId()` in Java.
- Any strategy version with `> 1,000` positions (or `> 1,000` earlier `OPEN` positions preceding `CLOSED` positions, or positions from another portfolio sharing the strategy version) could truncate valid completed trades or omit positions altogether.
- `PaperTradingReconciliationService` also used offset `PageRequest` loops on orders and positions, risking skipped/duplicated records across multi-page boundaries under concurrent appends.

---

## 3. Changes Made

### Production Files Modified
| File | Summary of Changes |
|---|---|
| [`AcceptanceGateEvaluator.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/AcceptanceGateEvaluator.java) | Added `MIN_PAPER_STARTING_CAPITAL` (`10000.00000000`), expanded `PaperEvidenceInput` (while keeping backward-compatible 7-arg constructor) with `capitalValid`, `capitalValidationCode`, `capitalValidationDetail`, `snapshotConsistent`, and `snapshotDetail`; removed the silent `10000.00` fallback in `computePaperStats`; added `totalNetPnl` & `netReturnPct` (`totalNet * 100 / startingCap`, scale 4) to `PaperComputedStats`; added fail-closed `PAPER_SNAPSHOT_CONSISTENCY` and `PAPER_STARTING_CAPITAL` gates in `evaluatePaperTradingStage` without modifying `MIN_PROFIT_FACTOR` (`1.5000`), `MAX_DRAWDOWN_PCT` (`8.0000`), `MIN_PAPER_DAYS` (`60`), or `MIN_PAPER_TRADES` (`50`). |
| [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) | Replaced `PortfolioBalanceRepository` lookup and `DEFAULT_INR_CAPITAL` fallback with `PortfolioTransactionRepository` ledger resolution (`resolveAuthoritativeInitialInrCapital`); replaced bounded `PageRequest.of(0, 1000)` / `(0, 200)` calls with DB-scoped keyset cursor streaming (`STREAM_BATCH = 200`), strict scope/currency/owner/attribution verification, pre/post scan watermark verification (`captureWatermarks`, `verifySnapshotConsistency`), and enriched `QUALIFICATION_SNAPSHOT` JSON evidence (`paperCapitalValid`, `paperStartingCapitalInr`, `paperNetPnlInr`, `paperNetReturnPct`, `paperSnapshotConsistent`). |
| [`PaperPositionRepository.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java) | Added keyset cursor `Slice` queries (`findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc`, `findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc`, `findByPortfolio_IdAndIdGreaterThanOrderByIdAsc`) and watermark aggregates (`countByPortfolio_IdAndStrategyVersion_Id`, `findMaxIdByPortfolioAndStrategyVersion`, `findMaxUpdatedAtUtcByPortfolioAndStrategyVersion`). |
| [`PaperTradingSessionRepository.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperTradingSessionRepository.java) | Added keyset cursor `Slice` queries (`findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc`, `findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc`) and watermark aggregates (`countByPortfolio_IdAndStrategyVersion_Id`, `findMaxIdByPortfolioAndStrategyVersion`, `findMaxUpdatedAtUtcByPortfolioAndStrategyVersion`). |
| [`PortfolioTransactionRepository.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioTransactionRepository.java) | Added `findByPortfolio_IdAndIdGreaterThanOrderByIdAsc`, `countByPortfolio_Id`, and `findMaxIdByPortfolio`. |
| [`RiskViolationRepository.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/RiskViolationRepository.java) | Added `findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc` for complete keyset traversal of risk violations. |
| [`PaperOrderRepository.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperOrderRepository.java) | Added `findByPaperTradingSession_Portfolio_IdAndIdGreaterThanOrderByIdAsc` for cursor-based reconciliation. |
| [`PaperTradingReconciliationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java) | Upgraded `computeReconcileSnapshot()` order & position iteration from offset `PageRequest` loops to deterministic keyset cursor loops (`id > afterId ORDER BY id ASC`). |

### Test Files Added / Updated
| File | Summary |
|---|---|
| [`AcceptanceGateEvaluatorUnitTest.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/AcceptanceGateEvaluatorUnitTest.java) | Added assertions for `< ₹10,000.00` capital fail-closed behavior (`PAPER_CAPITAL_BELOW_MINIMUM`), snapshot inconsistency fail-closed behavior (`PAPER_SNAPSHOT_INCONSISTENT`), exact `netReturnPct` / `totalNetPnl` calculation vs `10000.00`, and null/zero starting capital never falling back to a default capital constant. |
| [`StrategyQualificationIntegrationTest.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/StrategyQualificationIntegrationTest.java) | Updated `Qual Paper INR` test fixture setup to post a genuine `₹10,000.00` initial `DEPOSIT` via `/api/v1/portfolios/{uuid}/transactions` rather than relying on the removed silent capital fallback. |
| [`Phase16_4_3_22QualificationRemediationIntegrationTest.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_22QualificationRemediationIntegrationTest.java) | New disposable MySQL 8.0.46 (Flyway `V1–V19`) regression suite covering all `AUDIT-21-01` and `AUDIT-21-02` acceptance and adversarial scenarios. |

---

## 4. Authoritative Capital Resolution & Fail-Closed Error Behavior

`resolveAuthoritativeInitialInrCapital()` scans all `portfolio_transactions` rows for the verified `PAPER` + `INR` + owner-matched portfolio in canonical append-only ledger order (`ORDER BY id ASC`) and enforces:
- Excludes all `CORRECTION_REVERSAL` entries and any `DEPOSIT` targeted by a `CORRECTION_REVERSAL.reversalOfTx` (`PAPER_CAPITAL_MISSING` if no valid unreversed deposit remains).
- Rejects non-INR reporting currency portfolios (`PAPER_CURRENCY_INVALID`), `LIVE` portfolios (`422 PAPER_SCOPE_REQUIRED` or `PAPER_SCOPE_REQUIRED`), owner mismatches (`PAPER_OWNERSHIP_MISMATCH`), and non-INR deposits (`PAPER_CAPITAL_CURRENCY_INVALID`).
- Excludes transfer/non-capital deposits (`referenceEntityType` outside `{MANUAL_ADJUSTMENT, PAPER_TRADING_SESSION, INITIAL_CAPITAL}` or transfer-prefixed `idempotencyKey` -> `PAPER_CAPITAL_UNRELATED_ONLY` / `PAPER_CAPITAL_AMBIGUOUS` if preceding initial capital).
- Isolates the unique pre-trading initial eligible `DEPOSIT` prior to the first unreversed trading transaction (`MARGIN_LOCK`, `MARGIN_RELEASE`, `REALIZED_GROSS_PNL`, `FEE`, `FUNDING`) so **later capital additions after trading are never folded into initial starting capital** (and cannot rescue an initial `< ₹10,000.00` deposit).
- Fails closed on duplicate `paper-init-*` deposits, multiple pre-trading INR deposits, pre-trading withdrawals, non-zero prior cash balance, deposits posted only after trading started, or ambiguous multi-portfolio attribution (`PAPER_CAPITAL_AMBIGUOUS`, `PAPER_CAPITAL_AFTER_TRADING`, `PAPER_PORTFOLIO_AMBIGUOUS`).
- Enforces `initialDeposit >= ₹10,000.00` (`PAPER_CAPITAL_BELOW_MINIMUM`).

---

## 5. Cursor Pagination & Snapshot Consistency Design

- All qualification streams (`streamUnscopedSessions`, `streamUnscopedPositions`, `streamScopedSessions`, `streamScopedPositions`, `streamPortfolioTransactions`, `streamStrategyRiskViolations`) advance strictly on monotonically increasing primary-key cursors (`id > afterId ORDER BY id ASC`, `STREAM_BATCH = 200`), deduplicated via `LinkedHashMap<Long, Entity>` keyed by primary key.
- Before and after streaming, `captureWatermarks(portfolioId, strategyVersionId)` records `(count, maxId, maxUpdatedAtUtc)` for sessions & positions plus `(count, maxId)` for `portfolio_transactions`.
- `verifySnapshotConsistency(...)` validates exact equality of pre/post watermarks, exact agreement with streamed collection sizes, and session/position-to-portfolio-and-version ownership invariants. Any mismatch triggers `PAPER_SNAPSHOT_INCONSISTENT` (`QualificationStatus.PAPER_TRADING_FAILED`).

---

## 6. Verification Results (Executed After Final Code Edits)

| Suite / Check | Scope & Environment | Outcome |
|---|---|---|
| **Java Focused Qualification Suite** (`mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" "-Dtest=AcceptanceGateEvaluatorUnitTest,StrategyQualificationIntegrationTest,Phase16_4_3_22QualificationRemediationIntegrationTest" test`) | Disposable MySQL 8.0.46 (`V1–V19`), Mockito/Unit + MockMvc integration (`4` unit + `2` qual + `9` Phase 16.4.3.22 tests) | **PASSED — 15/15** (`0` failures, `0` errors, `0` skipped) |
| **Java Full Test & Package Suite** (`mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package`) | Complete backend unit + integration test suite + Spring Boot JAR repackage (`16:48 min`) | **PASSED — 199/199** (`0` failures, `0` errors, `0` skipped) |
| **Python Quantitative Engine Suite** (`python -m pytest -v` in `python-engine`, Python `3.14.3`) | Indicator, market-data, strategy-evaluator, paper-ops, backtesting & API tests | **PASSED — 20/20** (`0` failures, `0` skipped) |
| **Frontend TypeScript, Test & Build** (`npx tsc --noEmit`, `npx tsc -b --noEmit`, `npx vitest run`, `npx vite build`) | Root Vite + React + TypeScript frontend | **PASSED — 0 TS errors, 35/35 Vitest tests (`11` files), Vite production build succeeded in `4.63s`** |

---

## 7. Safety & Baseline Invariants Verified

- `algoforge.exchange.delta-india.enabled`: `${DELTA_EXCHANGE_ENABLED:false}` (`false`)
- `algoforge.market-data.delta-india.enabled`: `${MARKET_DATA_DELTA_INDIA_ENABLED:false}` (`false`)
- `algoforge.market-data.redis.enabled`: `${MARKET_DATA_REDIS_ENABLED:false}` (`false`)
- `algoforge.quant-engine.enabled`: `${QUANT_ENGINE_ENABLED:false}` (`false`)
- `LIVE_EXECUTION_CONTROL` in `V12__rbac_seed_catalogue.sql`: remains intentionally unassigned.
- Database ports during verification: host MySQL port `3306` (`algoforge_dev`) and Redis port `6379` both inactive (`not listening`); all DB tests ran strictly against ephemeral disposable MySQL 8.0.46 instances cleaned up on shutdown.
- Migrations `V1–V19`: unmodified (`git diff --name-only backend/src/main/resources/db/migration/` empty).
- Git state: no commits or pushes created; no destructive Git commands used; pre-existing uncommitted files preserved (`354` total entries in `git status --short`).
