# PHASE 16.4.3.23 — INDEPENDENT PAPER QUALIFICATION EVIDENCE REMEDIATION RE-AUDIT REPORT

**Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)  
**Audit Mode:** Strictly Read-Only Independent Re-Audit of Phase 16.4.3.22 (`AUDIT-21-01`, `AUDIT-21-02`)  
**Prior Report Audited:** [`PHASE_16_4_3_22_PAPER_QUALIFICATION_EVIDENCE_REMEDIATION_REPORT.md`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/PHASE_16_4_3_22_PAPER_QUALIFICATION_EVIDENCE_REMEDIATION_REPORT.md)  
**Branch / HEAD:** `main` @ `dbd0886ef3076bfc7c63ad5b11fbff745e955acd`  
**Final Verdict:** **`PASS WITH CONDITIONS`**

---

## 1. Executive Verdict

Independent inspection of production source code, SQL migrations/triggers, transaction isolation semantics, keyset cursor queries, unit/integration tests, and fresh full-stack test runs confirms that **Phase 16.4.3.22 resolved the core defects in `AUDIT-21-01` and `AUDIT-21-02`**, without altering any qualification thresholds, enabling live trading, modifying `V1–V19`, or touching `algoforge_dev`:

- **`AUDIT-21-01` (Core Resolved, Conditional Edge Cases Noted):** `PortfolioBalanceRepository` current cash-balance reads and silent `10000.00` capital fallbacks are completely removed from [`StrategyQualificationService`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) and [`AcceptanceGateEvaluator`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/AcceptanceGateEvaluator.java). Initial INR PAPER capital (`>= ₹10,000.00`) is resolved from unreversed `DEPOSIT` entries in `portfolio_transactions`, later post-trading deposits do not inflate starting capital or dilute returns/drawdowns, and missing/insufficient/reversed/currency-invalid/LIVE/ambiguous cases fail closed.
- **`AUDIT-21-02` (Core Resolved, Watermark Scope Conditions Noted):** All fixed `PageRequest.of(0, 1000)` / `PageRequest.of(0, 200)` truncation points in paper qualification evidence collection (and offset `PageRequest` loops in `PaperTradingReconciliationService`) have been replaced with monotonic keyset cursor pagination (`id > afterId ORDER BY id ASC`, `STREAM_BATCH = 200`) and pre/post-scan watermark checks.

**Why `PASS WITH CONDITIONS` (and not unconditional `PASS`):**
Line-by-line inspection identified **three real non-critical (`LOW`) code/design conditions** plus one **`INFORMATIONAL`** indexing note that callers and operations must account for (detailed in Section 10):
1. **`REAUDIT-23-01` (`LOW`):** `resolvePaperPortfolio()` eagerly picks the first session's portfolio when `paperPortfolioUuid == null`, making `collectPaperEvidence()`'s multi-portfolio ambiguity check (`PAPER_PORTFOLIO_AMBIGUOUS`) unreachable whenever at least one `PaperTradingSessionEntity` exists, and allowing `actor`-owned vs `owner`-owned portfolio validation mismatch.
2. **`REAUDIT-23-02` (`LOW`):** `resolveAuthoritativeInitialInrCapital()` separates pre-trading vs post-trading deposits by ledger `id` when trading entries exist (`ORDER BY id ASC`), whereas `PortfolioLedgerService.postTransaction()` allows client-supplied non-monotonic `occurredAtUtc`, and transfer detection relies on `referenceEntityType`/`idempotencyKey` conventions because `PortfolioTransactionEntryType` has no dedicated `TRANSFER` value.
3. **`REAUDIT-23-03` (`LOW`):** Consistent reads are genuinely guaranteed by MySQL InnoDB `REPEATABLE_READ` on `@Transactional` `createAndEvaluateRun()`, **not** by `captureWatermarks()`/`verifySnapshotConsistency()` alone — under `READ_COMMITTED`, `(count, maxId, maxUpdatedAtUtc)` would miss bounded-timestamp updates, equal-count delete+insert swaps, `risk_violations` updates, and `PaperTradingReconciliationService` mid-scan changes.

### Direct Answers to Mandatory Audit Questions (Section 8)

| # | Question | Direct Answer |
|---|---|---|
| 1 | Is the initial INR PAPER capital calculation independently correct? | **Yes, with condition (`REAUDIT-23-01`/`23-02`).** Uses original pre-trading unreversed `INR` `PAPER` `DEPOSIT` (`>= ₹10,000.00`) from `portfolio_transactions`, never current `cashBalance` and never a silent `10000` fallback, when `paperPortfolioUuid` is specified cleanly and `occurredAtUtc` matches ledger sequence. |
| 2 | Can later deposits distort return calculations? | **No.** Post-trading `DEPOSIT` entries (`id > firstTradingTxId`, or `occurredAtUtc > minPosOpenedAtUtc` when no ledger trading rows exist) are excluded from `startingCapital`; `totalNetPnl`, `netReturnPct`, and `maxDrawdownPct` remain anchored strictly to the initial eligible deposit. |
| 3 | Are reversals and concurrent ledger changes handled safely? | **Yes under MySQL `REPEATABLE_READ`.** `V11` enforces `BEFORE UPDATE`/`BEFORE DELETE` immutability and `trg_ptran_before_insert_reversal` on `portfolio_transactions`; `PortfolioLedgerService.reverseTransaction()` uses canonical `portfolio -> balance -> transaction` `FOR UPDATE` locking; `createAndEvaluateRun()` executes in one MySQL `REPEATABLE_READ` transaction sharing an InnoDB MVCC read-view with `computeReadOnlyReconciliationForQualification()`. |
| 4 | Does pagination include all eligible records? | **Yes.** `streamUnscopedSessions`, `streamUnscopedPositions`, `streamScopedSessions`, `streamScopedPositions`, `streamPortfolioTransactions`, `streamStrategyRiskViolations`, and `PaperTradingReconciliationService` order/position/ledger loops all iterate monotonically by `id > afterId ORDER BY id ASC` until `!slice.hasNext()`, proven across `1,250` closed and `1,050` preceding open positions. |
| 5 | Does snapshot consistency protect against inserts, updates, and deletes? | **Protected at DB runtime by InnoDB `REPEATABLE_READ` MVCC; only partially by `captureWatermarks()` alone.** `createAndEvaluateRun()` establishes a single InnoDB consistent read-view across all scanned tables. However, `captureWatermarks()`/`verifySnapshotConsistency()` alone does not cover `risk_violations` or reconciliation entities and could miss non-max `updated_at_utc` updates or equal-count delete+insert pairs if ever run under `READ_COMMITTED`. |
| 6 | Can qualification ever pass with partial or inconsistent evidence? | **No (for `SNAPSHOT_INCONSISTENT` or invalid capital).** `AcceptanceGateEvaluator.evaluatePaperTradingStage()` fails closed immediately (`StageStatus.FAIL` -> `PAPER_TRADING_FAILED`) if `!snapshotOk`, `!capitalOk`, `!reconOk`, `!riskOk`, or `!ddOk`. *(Operational condition: `REAUDIT-23-01` if `paperPortfolioUuid` is omitted on a multi-portfolio strategy.)* |
| 7 | Have the original qualification thresholds remained unchanged? | **Yes.** `MIN_PAPER_DAYS = 60`, `MIN_PAPER_TRADES = 50`, `MIN_PROFIT_FACTOR = 1.5000`, `MAX_DRAWDOWN_PCT = 8.0000`, positive net expectancy after costs, `0` unresolved `CRITICAL` violations, `BALANCED` reconciliation, immutable version, anti-self-approval, `RISK_OFFICER`/reviewer + 2FA all remain unchanged. |
| 8 | Are both `AUDIT-21-01` and `AUDIT-21-02` fully resolved? | **Core defects resolved; Verdict = `PASS WITH CONDITIONS`** due to `REAUDIT-23-01`, `REAUDIT-23-02`, and `REAUDIT-23-03` (`LOW` non-blocking conditions under explicit `paperPortfolioUuid` + MySQL `REPEATABLE_READ`). |

---

## 2. Git & Environment Baseline

Verified in read-only shell checks on **2026-12-18 (IST)**:

| Check | Phase 16.4.3.22 Claim | Phase 16.4.3.23 Observed Baseline | Match |
|---|---|---|---|
| Branch / HEAD | `main` / `dbd0886ef3076bfc7c63ad5b11fbff745e955acd` | `main` / `dbd0886ef3076bfc7c63ad5b11fbff745e955acd` | Yes |
| Working tree entries | `354` pre-report (`355` with report) | `355` total (`117` modified, `64` deleted, `174` untracked) | Yes |
| Phase 16.4.3.22 report present | Created in `docs/` | `Test-Path` -> `True` | Yes |
| Java / Maven | Java `26.0.1` / Maven `3.10.1` | Java `26.0.1+8-34`, Apache Maven `3.10.1` | Yes |
| Python | Python `3.14.3` | Python `3.14.3` | Yes |
| Node / npm | Not enumerated in report | Node `v24.20.0`, npm `11.19.0` | Verified |
| Host MySQL `3306` / Redis `6379` | Inactive (`not listening`) | Inactive (zero sockets listening on `3306` or `6379`) | Yes |
| Migrations `V1–V19` | Unmodified | `git diff --name-only backend/src/main/resources/db/migration/` empty | Yes |
| Safety flags (`application.yml`) | All external/live integrations disabled | `delta-india.enabled=false`, `market-data.delta-india.enabled=false`, `redis.enabled=false`, `quant-engine.enabled=false` (`V12` `LIVE_EXECUTION_CONTROL` unassigned) | Yes |

---

## 3. Initial Deposit Selection, Reversal & Financial Math Audit (`AUDIT-21-01`)

### A. Initial Deposit Selection Trace ([StrategyQualificationService.java](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java))
- **Fallback Elimination:** `PortfolioBalanceRepository` was removed from `StrategyQualificationService` dependencies; `DEFAULT_INR_CAPITAL` no longer exists.
- **Portfolio Validation (`lines 799–819`):** Confirms `AccountScope.PAPER`, `"INR".equalsIgnoreCase(reportingCurrency)`, and `portfolio.user.id == version.strategy.ownerUser.id`. Fails closed with `PAPER_SCOPE_REQUIRED`, `PAPER_CURRENCY_INVALID`, or `PAPER_OWNERSHIP_MISMATCH`.
- **Ledger Scan & Selection (`resolveAuthoritativeInitialInrCapital`, `lines 883–1059`):**
  1. Streams all `portfolio_transactions` rows for `portfolioId` in ascending `id` order (`id > afterId ORDER BY id ASC`).
  2. Collects `reversedTxIds` from `CORRECTION_REVERSAL.reversalOfTx.id`.
  3. Identifies `firstTradingTxId` as the smallest unreversed `id` among `MARGIN_LOCK`, `MARGIN_RELEASE`, `REALIZED_GROSS_PNL`, `FEE`, `FUNDING`.
  4. Filters deposits (`entryType == DEPOSIT`, not in `reversedTxIds`, `signedAmountSettlement > 0`), tracking non-INR deposits (`PAPER_CAPITAL_CURRENCY_INVALID`), pre-trading withdrawals (`hasPreTradingWithdrawal`), and transfer/unrelated deposits (`isTransferOrUnrelatedDeposit`: non-matching `referenceEntityType` or `transfer:`/`internal-transfer:`/`-transfer-` `idempotencyKey` -> `PAPER_CAPITAL_UNRELATED_ONLY`).
  5. Enforces duplicate initialization guard (`initKeyedCount > 1` -> `PAPER_CAPITAL_AMBIGUOUS`), single pre-trading candidate (`preTradingDeposits.size() == 1`), no preceding unrelated/non-INR/withdrawal entry, `cashBalanceAfter == initialAmount` (`0` prior cash balance check), and `initialAmount >= 10000.00000000` (`PAPER_CAPITAL_BELOW_MINIMUM`).
- **Observed Limitation (`REAUDIT-23-01` & `REAUDIT-23-02`):**
  - `resolvePaperPortfolio()` (`lines 749–752`) fetches `PageRequest.of(0, 1)` when `paperPortfolioUuid == null`, preventing `collectPaperEvidence()` (`lines 761–797`) from ever seeing `discovered.size() > 1` when sessions exist across multiple portfolios.
  - `PortfolioLedgerService.postTransaction()` (`lines 291–293`) accepts client-supplied `occurredAtUtc`, so `ORDER BY id ASC` (`id < firstTradingTxId`) does not strictly guarantee `occurredAtUtc` chronology if a backdated deposit is appended later (though `cashBalanceAfter == initialAmount` blocks double-counting initial cash on `tx2`!).

### B. Reversal & Concurrency Safety Audit
- **Database Triggers (`V11__triggers_and_immutability.sql`, `lines 186–228`, `328–340`):** `portfolio_transactions` rejects all `UPDATE` and `DELETE` statements and validates every `CORRECTION_REVERSAL` insert (cannot chain reversals, must match portfolio/currency/negated monetary amounts, unique constraint `uq_ptran_reversal_of_tx`).
- **Ledger Locking (`PortfolioLedgerService.reverseTransaction`, `lines 378–462`):** Acquires `FOR UPDATE` in canonical order (`portfolios -> portfolio_balances -> portfolio_transactions`), preventing double reversal or balance race.
- **TOCTOU Boundary:** Because `createAndEvaluateRun()` runs in a single MySQL `@Transactional` method whose initial read at `line 232` starts InnoDB's `REPEATABLE_READ` MVCC snapshot, concurrent reversal or post-selection deposit commits during `createAndEvaluateRun()` cannot taint the in-flight snapshot. Reversals committed *after* `createAndEvaluateRun()` commits remain visible to subsequent runs and `PaperTradingReconciliationService`.

### C. Return, Drawdown, Profit Factor & Expectancy Formulas ([AcceptanceGateEvaluator.java](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/AcceptanceGateEvaluator.java))
Verified directly on `computePaperStats()` (`lines 481–555`):
- **Only Eligible Closed Trades:** Filters `p.getStatus() == PositionStatus.CLOSED && p.getClosedAtUtc() != null`, sorted by `(closedAtUtc, id)`. `OPEN`/`CLOSING` positions are excluded.
- **No Fabricated Math:** If `!paper.capitalValid() || !paper.snapshotConsistent() || startingCapital == null || <= 0`, returns `null` for `profitFactor`, `maxDrawdownPct`, `expectancyAfterCosts`, `totalNetPnl`, and `netReturnPct` (never substitutes `10000`).
- **Per-Trade Net P&L (`lines 514–519`):** Uses persisted `pos.getNetPnlCumulative()` (which reconciliation validates equals `realizedGrossPnl - postedFees + postedFundingSigned` with execution slippage already embedded in fill `exitPrice` / `realizedGrossPnl`; fallback subtraction of `analyticalSlippageVsReq` only triggers if `netPnlCumulative` is `null` in non-DB unit test objects since DB column `net_pnl_cumulative` in `V7` is `NOT NULL DEFAULT 0`).
- **Independent Arithmetic Check (from Phase 16.4.3.22 test fixture):**
  - Positive P&L fixture (`gainFix`): initial deposit `₹10,000.00`, `40` wins × `(+130 gross - 5 fee) = +5,000.00`, `10` losses × `(-95 gross - 5 fee) = -1,000.00` -> `totalNet = +4,000.00000000`, `netReturnPct = 4000 * 100 / 10000 = 40.0000%` (not diluted by `₹14,000` cash balance), `PF = 5000 / 1000 = 5.0000 >= 1.5000`.
  - Over-1,000 fixture (`audit2102`): `1,000` wins × `+2.50 net = +2,500.00`, `250` losses × `-4.00 net = -1,000.00` -> `totalNet = +1,500.00000000`, `netReturnPct = 15.0000%`, `PF = 2500 / 1000 = 2.5000`.
- **Precision & Zero-Denominator Safety:** All calculations use `BigDecimal` (`RoundingMode.HALF_UP`, scale 4 for ratios/pcts, scale 8 for P&L/expectancy). Zero losing trades (`sumLossAbs == 0`) yields `profitFactor = null`, which fails `PAPER_PROFIT_FACTOR` (`UNDEFINED`), never dividing by zero. Zero/null `startingCapital` fails `PAPER_STARTING_CAPITAL` and skips ratio division cleanly.

---

## 4. Keyset Pagination, Snapshot Consistency & Locking Audit (`AUDIT-21-02`)

### A. Keyset Pagination Correctness
Inspected all six qualification streams (`StrategyQualificationService`, `lines 1143–1279`) and both reconciliation loops (`PaperTradingReconciliationService`, `lines 201–247`, `448–514`):
- **Predicate & Ordering:** All use strict `id > afterId ORDER BY id ASC` on `AUTO_INCREMENT BIGINT UNSIGNED PRIMARY KEY (id)` with `PageRequest.of(0, 200)` (`Slice<...>`). Null/overflow IDs cannot occur on non-null `AUTO_INCREMENT BIGINT UNSIGNED` PKs (`afterId` starts at `0L` and advances per processed entity).
- **Deduplication & Termination:** `LinkedHashMap<Long, Entity>` (`putIfAbsent`) guarantees zero duplicates; loop exits safely on `batch.isEmpty()` or `!slice.hasNext()`.
- **DB-Level Filtering:** `findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc` pushes both `portfolioId` and `strategyVersionId` predicates into SQL rather than fetching `1,000` global rows and filtering in Java.
- **Open vs Closed Handling:** Qualification loads all scoped positions (so `PaperPositionEntity` attribution and earliest `openedAtUtc` include open positions), reconciliation checks every open & closed position (`checkedPositions`), and `computePaperStats()` counts strictly `PositionStatus.CLOSED` with non-null `closedAtUtc`.

### B. Snapshot Consistency & Concurrency Edge Cases
| Scenario During Scan | Behavior Under Default `@Transactional` (MySQL `REPEATABLE_READ`) | Behavior Under Weak Isolation (`READ_COMMITTED` / Non-Transactional) |
|---|---|---|
| 1. New row inserted mid-scan | Hidden from TX's InnoDB MVCC read-view -> consistent snapshot | Caught by `count` & `maxId` pre/post mismatch (`PAPER_SNAPSHOT_INCONSISTENT`) **except** on `risk_violations` or `paper_orders` |
| 2. Existing position updated `OPEN -> CLOSED` | Hidden from MVCC read-view -> consistent snapshot | **Partial gap (`REAUDIT-23-03`):** Caught ONLY if `updated_at_utc` becomes the new `MAX(updated_at_utc)` across the table; missed if another row already has a newer/same-us `updated_at_utc` |
| 3. Position deleted mid-scan | Hidden from MVCC read-view -> consistent snapshot | Caught by `count` mismatch **unless** balanced by a simultaneous insert inside `maxId`/`maxUpdatedAtUtc` bounds |
| 4. Transaction reversed mid-scan | Hidden from MVCC read-view -> consistent snapshot (`CORRECTION_REVERSAL` + `positions` both reflect TX-start state) | Caught by `portfolio_transactions` `count` & `maxId` mismatch |
| 5. Risk violation acknowledged mid-scan | Hidden from MVCC read-view -> consistent snapshot | **Not checked** by `captureWatermarks()` (`REAUDIT-23-03`) |
| 6. Session attribution changed | Hidden from MVCC read-view -> also blocked by `verifySnapshotConsistency()` checks (`lines 1120–1139`) | Session `MAX(updated_at_utc)` + `verifySnapshotConsistency` attribution checks |
| 7. Lower `id` inserted | MySQL `AUTO_INCREMENT` inserts monotonically higher IDs (`innodb_autoinc_lock_mode`), hidden from TX MVCC | Caught by `count` mismatch |
| 8. Concurrent reconciliation activity | Read-only reconciliation uses `Slice` reads; no lock contention | Consistent under `REPEATABLE_READ`; `computeReadOnlyReconciliationForQualification` not included in `captureWatermarks()` under `READ_COMMITTED` |
| 9. DB connection loss mid-batch | Whole `@Transactional` rolls back cleanly (`ValidationRunEntity` only persisted at `line 302`, *after* `collectPaperEvidence`) | Fails atomically; no partial run committed |

### C. Locking, Performance & Index Audit
- **Locking & Deadlocks:** `createAndEvaluateRun()` acquires **zero** `SELECT ... FOR UPDATE` locks during `collectPaperEvidence()` or reconciliation, eliminating deadlock cycles against canonical `portfolios -> portfolio_balances -> orders/positions` write paths.
- **SQL Indexes (`V6`, `V7`):**
  - `portfolio_transactions`: uses `KEY idx_ptran_port_curr_time (portfolio_id, ...)` + `PRIMARY(id)`.
  - `paper_positions` (`V7`, `lines 98–102`): uses `idx_pp_portfolio (portfolio_id)` / `idx_pp_strategy_ver (strategy_version_id)` + `PRIMARY(id)`. No composite `(portfolio_id, strategy_version_id, id)` index exists yet (`REAUDIT-23-04` `INFORMATIONAL`).
  - `paper_trading_sessions` (`V7`, `lines 56–60`): single-column `idx_pts_portfolio` / `idx_pts_strategy_ver`.
- **Memory Bounds:** Bounded DB cursor batches (`200`), though `streamScopedPositions()` retains all `PaperPositionEntity` objects for the `(portfolio, strategyVersion)` in JVM heap for `AcceptanceGateEvaluator.computePaperStats()`. Acceptable at 60-day paper scale (~hundreds to low thousands of trades).

---

## 5. Qualification Policy Regression Verification

Verified unchanged in [`AcceptanceGateEvaluator.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/AcceptanceGateEvaluator.java) and [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java):
- Minimum `60` elapsed calendar days (`MIN_PAPER_DAYS = 60`) **AND** minimum `50` closed completed trades (`MIN_PAPER_TRADES = 50`).
- Profit Factor `>= 1.5000` (`MIN_PROFIT_FACTOR`), Maximum Drawdown `<= 8.0000%` (`MAX_DRAWDOWN_PCT`), positive expectancy after costs (`> 0`).
- `0` unresolved `CRITICAL` risk violations (`PAPER_RISK_VIOLATIONS`).
- Dual-ledger `BALANCED` reconciliation (`PAPER_LEDGER_RECONCILIATION`).
- Immutable strategy version (`versionImmutable == true`) and SHA-256 spec hash (`ValidationRunEntity.strategySpecHash`).
- Independent review (`STRATEGY_VALIDATION_REVIEW`), anti-self-approval (`owner`/`creator`/`initiator` rejected at `lines 433–440`), and `twoFactorVerified == true` (`lines 474–479`).

---

## 6. Fresh Offline Test Verification Results (Run During This Re-Audit)

All suites were executed fresh on **2026-12-18** without modifying any file:

| Suite & Exact Command | Result Summary |
|---|---|
| **Backend Full Suite & Package:** `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` | **199/199 PASSED** (`Failures: 0`, `Errors: 0`, `Skipped: 0`), JAR repackaged, duration `13:11 min` (disposable MySQL `8.0.46`, Flyway `V1–V19`). Subset breakdown: `AcceptanceGateEvaluatorUnitTest` (`4/4`, `0.307s`), `StrategyQualificationIntegrationTest` (`2/2`, `24.82s`), `Phase16_4_3_22QualificationRemediationIntegrationTest` (`9/9`, `24.51s`), `Phase16_4_3_8EndToEndLifecycleIntegrationTest` (`1/1`, `20.28s`), `Phase16_4_3_9ForwardOperationsIntegrationTest` (`1/1`, `19.41s`). |
| **Python Suite:** `python -m pytest -v` (Python `3.14.3` in `python-engine`) | **20/20 PASSED** (`0` failures, `0` skipped, `1` FastAPI/httpx deprecation warning), duration `2.70s`. |
| **Frontend TypeScript (`tsc --noEmit` & `tsc -b --noEmit`):** | **0 errors** in both checks. |
| **Frontend Unit Tests (`npx vitest run`):** | **35/35 PASSED** across `11` test files (`9.08s`). |
| **Frontend Production Build (`npx vite build`):** | **SUCCEEDED** (`3288 modules transformed`, built in `2.77s`). |

*(Environmental note: Host MySQL `3306` and Redis `6379` were inactive; all backend database tests booted ephemeral disposable MySQL `8.0.46` processes with full `V1–V19` Flyway migration & Hibernate `ddl-auto=validate`.)*

---

## 7. Findings Register

| ID | Severity | Source File & Method | Evidence & Impact | Blocks Paper Qualification? | Recommended Remediation |
|---|---|---|---|---|---|
| **`REAUDIT-23-01`** | **LOW** | [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) (`resolvePaperPortfolio` lines 735–753, `collectPaperEvidence` lines 760–797, 813) | When `paperPortfolioUuid == null`, `resolvePaperPortfolio()` queries `PageRequest.of(0, 1)` and returns the first session's portfolio, making `collectPaperEvidence()`'s `PAPER_PORTFOLIO_AMBIGUOUS` multi-portfolio check unreachable whenever any session exists. Also, `resolvePaperPortfolio()` permits `actor`-owned portfolios that `collectPaperEvidence()` later fails inside a persisted run (`PAPER_OWNERSHIP_MISMATCH`). | **No** (provided callers pass explicit `paperPortfolioUuid` cleanly). | Always require explicit `paperPortfolioUuid` when attributed sessions/positions span `>1` portfolio inside `resolvePaperPortfolio()` (scanning distinct portfolio IDs up to 2 rows or deferring resolution into `collectPaperEvidence`), and unify owner vs actor checks cleanly. |
| **`REAUDIT-23-02`** | **LOW** | [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) (`resolveAuthoritativeInitialInrCapital` lines 901–1017, 1061–1078) & [`PortfolioLedgerService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/PortfolioLedgerService.java) (`lines 291–293`) | Uses `id < firstTradingTxId` when trading ledger txs exist (`ORDER BY id ASC`) even though `postTransaction()` permits non-monotonic client `occurredAtUtc`; switches to `occurredAtUtc` filtering when `firstTradingTxId == null`. Transfer classification relies on `referenceEntityType`/`idempotencyKey` conventions rather than a first-class enum. Mitigated by `cashBalanceAfter == initialAmount`. | **No** for normal `paper-init-*` initialization; edge case if historical deposits are backdated out of `id` order. | Enforce or reject out-of-order `occurredAtUtc` across deposits vs trading txs (`deposit.occurredAtUtc > firstTradingTx.occurredAtUtc` check when timestamps are valid), and optionally add an explicit capital-init or transfer subtype in future schema work. |
| **`REAUDIT-23-03`** | **LOW** | [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) (`captureWatermarks` lines 1081–1092, `verifySnapshotConsistency` lines 1094–1141) | Under MySQL `REPEATABLE_READ` on `createAndEvaluateRun()`, InnoDB MVCC guarantees full snapshot consistency across all tables. However, if ever executed under `READ_COMMITTED`, `(count, maxId, maxUpdatedAtUtc)` would miss updates whose `updated_at_utc <= MAX(updated_at_utc)`, equal-count delete+insert swaps, `risk_violations` acknowledgements, and `PaperTradingReconciliationService` mid-scan order/paper-tx writes. | **No** (runtime runs InnoDB `REPEATABLE_READ`). | Explicitly specify `@Transactional(isolation = Isolation.REPEATABLE_READ)` on `createAndEvaluateRun()` (or include `SUM(version)` / `risk_violations` / reconciliation counts in watermarks) so `REPEATABLE_READ` cannot be silently relaxed by profile config. |
| **`REAUDIT-23-04`** | **INFORMATIONAL** | [`V7__signals_and_paper_trading.sql`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V7__signals_and_paper_trading.sql) (`lines 56–60`, `98–102`) & [`StrategyQualificationService.java`](file:///C:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/validation/StrategyQualificationService.java) | No composite `(portfolio_id, strategy_version_id, id)` index on `paper_positions` or `paper_trading_sessions`; `streamScopedPositions()` collects full entity list in memory. | **No** (negligible at 60-day paper scale). | Add composite index `(portfolio_id, strategy_version_id, id)` in a future DDL migration if single-portfolio multi-strategy history grows very large. |

---

## 8. Outstanding Conditions & Recommended Next Action

- **Verdict:** **`PASS WITH CONDITIONS`** — **`AUDIT-21-01`** and **`AUDIT-21-02`** are genuinely remediated and safe for controlled forward paper-trading preparation under MySQL `REPEATABLE_READ` with explicit `paperPortfolioUuid` attribution.
- **Recommended Next Action:** Proceed with controlled paper-operations readiness review (or optionally apply a tiny hardening patch for `REAUDIT-23-01` & `@Transactional(isolation = Isolation.REPEATABLE_READ)` for `REAUDIT-23-03` prior to starting any real 60-day paper session). No schema changes are required immediately.

---

## 9. Read-Only Safety Confirmation

Confirmed directly against repository, configuration, and port state:
- No existing source, test, configuration, documentation, or migration files were modified during this audit (only this new audit report was created).
- `V1–V19` remain completely unchanged.
- `algoforge_dev` was untouched (MySQL port `3306` inactive).
- No database migrations were applied outside ephemeral disposable test schemas.
- No portfolio, deposit, order, position, or paper session was created.
- Qualification clock remains stopped (`QUALIFICATION_CLOCK_STARTED = false`).
- Delta Exchange private APIs, Delta market data, Redis (`6379` inactive), and `LIVE_EXECUTION_CONTROL` remain disabled / unassigned.
- No Git commits or pushes were made.
