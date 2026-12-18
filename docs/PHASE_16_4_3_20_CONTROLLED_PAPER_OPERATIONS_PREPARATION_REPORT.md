# ALGOFORGE — PHASE 16.4.3.20 CONTROLLED PAPER-OPERATIONS PREPARATION REPORT

**Final Verdict:** `READY WITH CONDITIONS`  
**Qualification Clock Status:** `QUALIFICATION_CLOCK_STARTED = false`

> **Phase Scope Note:** This phase is strictly preparation, policy verification, operational readiness documentation, and isolated verification on disposable MySQL `8.0.46`. No production paper session was created, no ₹10,000 production virtual account was funded, `algoforge.market-data.redis.enabled`, `algoforge.market-data.delta-india.enabled`, and `algoforge.exchange.delta-india.enabled` remain `false`, `V12–V19` remain unpromoted, `algoforge_dev` was untouched, and **forward-paper qualification has NOT started**.

---

## 1. Executive Summary

Independent preparation review and isolated verification confirmed that AlgoForge's platform architecture, paper capital accounting, risk guardrails, market-data fail-closed safety, execution/reconciliation controls, and qualification gate evaluator enforce every Phase 16.4.3.20 policy requirement:

- **Qualification Policy Verified:** Stage D enforces **both** `>= 60` elapsed calendar days (`MIN_PAPER_DAYS = 60`) **and** `>= 50` closed attributed trades (`MIN_PAPER_TRADES = 50`), Profit Factor `>= 1.5000`, Max Drawdown `<= 8.0000%`, strictly positive net expectancy after fees/slippage/funding, `0` unresolved critical risk violations, dual-ledger balance (`BALANCED`, `ambiguousOrdersCount == 0`), anti-self-approval, `STRATEGY_VALIDATION_REVIEW` (`ROLE_RISK_OFFICER`), and `twoFactorVerified = true`.
- **Virtual Capital ₹10,000.00 Verified:** Idempotent `PAPER`-scoped INR portfolio initialization (`PortfolioAccountService` + `PortfolioLedgerService` + `portfolioApi.initializeStandardPaperPortfolio()`) creates a `PAPER` INR portfolio once and posts one idempotent `DEPOSIT` (`paper-init-inr-10000:<portfolioUuid>`), rejecting duplicate deposits and preventing LIVE cross-contamination.
- **Risk Defaults Verified (100% Match):** `DefaultSimulationRiskPolicy` sets `0.5000%` risk per trade, `2.0000%` daily loss limit, `3.0000%` emergency loss limit, `8.0000%` max portfolio drawdown, `30.0000%` max margin utilization, `40.0000%` single-instrument cap, and `60.0000%` BTC+ETH combined exposure cap — all enforced atomically in Java (`PortfolioRiskManager`), never bypassable by frontend or Python.
- **Redis-Disabled Single-Instance Mode Verified:** `algoforge.market-data.redis.enabled=false` keeps single-instance MySQL advisory lock (`GET_LOCK` on an unpooled session) active and explicitly reports Redis as `redisEnabled=false, redisHealthy=false, cacheMode=DEGRADED_IN_MEMORY` (`ResilientMarketDataSnapshotStore.getCacheHealth()`).
- **Strategy Readiness Condition:** No strategy version has been persisted and passed Historical Backtest (Stage A), Out-of-Sample (Stage B), and Walk-Forward (Stage C) gates in any target database (`V1–V19` contain zero seeded production strategies; `example_ema_rsi_strategy.py` is a test fixture only). **Therefore, forward-paper qualification is NOT ready to begin until an actual strategy version passes Stages A–C and explicit launch authorization is granted.**

---

## 2. Initial Environment and Git Baseline

| Item | Observed Value | Evidence Type |
|---|---|---|
| **Git Branch / HEAD** | `main` @ `dbd0886ef3076bfc7c63ad5b11fbff745e955acd` | Source / Git CLI |
| **Initial Working Tree** | `350` total (`116` modified, `64` deleted, `170` untracked) | Source / Git CLI |
| **Java / Maven** | Oracle JDK `26.0.1` (`target/release 21`), Apache Maven `3.10.1` | Executable check |
| **Python** | `Python 3.14.3` (`pytest 9.1.1`) | Executable check |
| **Node / npm** | Node `v24.20.0`, npm `11.19.0` | Executable check |
| **MySQL / `algoforge_dev`** | `mysqld.exe Ver 8.0.46`; `127.0.0.1:3306` closed (`PORT_3306=False`, `algoforge_dev` untouched) | Executable check |
| **Redis** | Disabled & unavailable (`PORT_6379=False`, `algoforge.market-data.redis.enabled=false`) | Source & TCP probe |
| **Delta / Live Flags** | `algoforge.exchange.delta-india.enabled=false`, `algoforge.market-data.delta-india.enabled=false`, Python `live_trading_enabled=False`, `LIVE_EXECUTION_CONTROL` unassigned (`V12`) | Source inspection |
| **Builds & Health** | Backend `.jar` compiles & passes `190/190` tests; Frontend `vite build` passes & `35/35` tests; Python `pytest` `20/20` passes | Executable verification |

---

## 3. Qualification Policy Verification

Inspected `AcceptanceGateEvaluator.java` (`lines 37–629`), `StrategyQualificationService.java` (`lines 115–860`), and `V17__strategy_validation_and_qualification.sql`:

| Requirement | Policy Target | Implemented Control | Match |
|---|---|---|---|
| **Virtual Capital** | `₹10,000` | `DEFAULT_INR_CAPITAL = 10000.00000000` INR; `collectPaperEvidence` reads persisted INR PAPER balance (`DEFAULT_INR_CAPITAL` fallback before funded trade) | Match *(Note: `startingCap` uses current INR cash balance if positive)* |
| **Min Calendar Duration** | `60 days` | `MIN_PAPER_DAYS = 60` (`Duration.between(firstActivityUtc, evaluatedAtUtc).toDays() >= 60`) | Exact match |
| **Min Completed Trades** | `50` | `MIN_PAPER_TRADES = 50` counting `PositionStatus.CLOSED && closedAtUtc != null` only | Exact match |
| **Open/Cancelled Exclusion** | Never counted | Open positions (`PositionStatus.OPEN`), pending orders (`PaperOrderEntity`), and cancelled orders excluded from `closed` stream | Exact match |
| **Profit Factor** | `>= 1.50` | `MIN_PROFIT_FACTOR = 1.5000` | Exact match |
| **Max Drawdown** | `<= 8%` | `MAX_DRAWDOWN_PCT = 8.0000` | Exact match |
| **Net Expectancy** | `> 0` after costs | `expectancyAfterCosts > 0` using `netPnlCumulative` (realized gross - fees + funding - slippage) | Exact match |
| **Critical Violations** | `0` | Unacknowledged `RiskEventSeverity.CRITICAL` count must equal `0` | Exact match |
| **Synthetic Evidence Ban** | Real persisted data only | `collectPaperEvidence` & `resolveBacktestRun` query persisted entities by `strategyVersionId` + `BacktestRunMode` + spec SHA-256; rejects cross-strategy/cross-account evidence | Exact match |
| **Immutability & Hash** | Locked immutable version | `VERSION_IMMUTABILITY` gate checks `version.getIsImmutable() == true`; SHA-256 digest stored in `ValidationEvidenceEntity` | Exact match |
| **Anti-Self-Approval & Review** | Independent `RISK_OFFICER` + 2FA | `reviewRun` enforces `STRATEGY_VALIDATION_REVIEW` (granted solely to `ROLE_RISK_OFFICER` in `V17`), rejects owner/creator/initiator, requires `twoFactorVerified == true`, requires Stages A–C + Stage D `PASS` | Exact match |

- **Evidence Classification:** Source inspection (`AcceptanceGateEvaluator.java`, `StrategyQualificationService.java`), unit tests (`AcceptanceGateEvaluatorUnitTest` `4/4`), disposable MySQL integration tests (`StrategyQualificationIntegrationTest` `2/2`, `Phase16_4_3_8EndToEndLifecycleIntegrationTest` `1/1`).

---

## 4. Virtual Capital Initialization Review

Inspected `PortfolioAccountService.java` (`lines 76–150`), `PortfolioLedgerService.java`, `OverviewPage.tsx`, `PaperTradingPage.tsx`, and `src/services/portfolioApi.ts` (`lines 172–210`):

- **Currency & Amount:** Primary reporting currency is `"INR"`, `STANDARD_PAPER_INITIAL_CAPITAL_INR = '10000.00'` (`₹10,000.00`), scoped strictly to `AccountScope.PAPER` (`exchangeAccount == null`).
- **Idempotency & Concurrency:**
  - `PortfolioAccountService.createPortfolio()` rejects duplicate `(user_id, account_scope, portfolio_name)` via `DUPLICATE_PORTFOLIO` and atomically creates a zero-balance `PortfolioBalanceEntity`.
  - `portfolioApi.initializeStandardPaperPortfolio()` checks existing `PAPER` portfolios first, checks existing `DEPOSIT` transactions, and submits `DEPOSIT` with deterministic `idempotencyKey = "paper-init-inr-10000:${portfolio.externalUuid}"` so concurrent/repeat clicks never double-credit.
  - `PortfolioLedgerService` posts append-only `PortfolioTransactionEntity` under `portfolios -> portfolio_balances -> portfolio_transactions` locks and writes an audit record (`PORTFOLIO_CREATED`, `PORTFOLIO_TRANSACTION_POSTED`).
- **UI Presentation:** Badges explicitly show `PAPER SANDBOX • INR`, `Execution Mode: Paper Sandbox`, `Virtual Equity`, and `Persisted accounting truth • Virtual capital only`.
- **Evidence Classification:** Source inspection + disposable MySQL test (`PortfolioServiceIntegrationTest` `1/1`) + Frontend Vitest (`realDataElimination.test.tsx` `4/4`). **No production portfolio created or funded.**

---

## 5. Market-Data Readiness

Inspected `application.yml`, `MarketDataInstrumentCatalog.java`, `MarketDataQueryService.java`, `PaperMarketDataHealthService.java`, and `ResilientMarketDataSnapshotStore.java`:

- **Approved Instruments Only:** `BTCUSD` (Product ID `27`), `ETHUSD` (Product ID `3136`), and `PAXGUSD` (Product ID `123006`).
- **Default Disabled Flags:** `algoforge.market-data.delta-india.enabled=false`, `algoforge.exchange.delta-india.enabled=false`; public REST/WS endpoints require zero private exchange credentials.
- **Fail-Closed Health Gates:** `UNKNOWN` (unseeded or awaiting restart confirmation), `STALE`, `INVALID`, `OUTAGE`, and `UNAVAILABLE`/`STANDBY` states all yield `entryPermitted = false` and block `submitEntrySignal()` / `createApprovedEntryOrder()`.
- **Timestamp & Anomaly Controls:** Out-of-order and duplicate observations increment diagnostic counters without regressing `lastExchangeEventUtc`; fresh post-restart committed observations per instrument are required before `isRuntimeConfirmed()` clears an entry gate.
- **Existing Position Protection:** Market-data outage blocks **new entries** only (`assertHealthyForEntryAuthoritative`), never auto-closing or deleting open paper positions.
- **Real Market-Data Status:** **Requires explicit user action** — `algoforge.market-data.delta-india.enabled` remains `false` during this phase; live Delta India WebSocket/REST streaming into the target database will only activate when explicitly authorized.

---

## 6. Redis-Disabled Single-Instance Architecture

Inspected `application.yml` (`lines 80–88`), `PaperMarketDataInstanceCoordinator.java`, and `ResilientMarketDataSnapshotStore.java` (`lines 260–284`):

- **Configured Policy:** `algoforge.market-data.redis.enabled=${MARKET_DATA_REDIS_ENABLED:false}`.
- **Single-Instance Coordinator:** `PaperMarketDataInstanceCoordinator` maintains a schema-scoped MySQL `GET_LOCK("af:pmd:<sha256_32>", 0)` on a dedicated unpooled `DriverManager` session (`openDedicatedLeaseConnection()`), keeping shared Hikari pool `activeConnections == 0` while idle and fencing peer instances (`MARKET_DATA_MULTI_INSTANCE_STANDBY`).
- **Honest Redis Health Reporting:** `ResilientMarketDataSnapshotStore.getCacheHealth()` returns `redisEnabled=false`, `redisHealthy=false`, `cacheMode="DEGRADED_IN_MEMORY"`, `detail="Redis cache unavailable/disabled (MARKET_DATA_REDIS_ENABLED=false); using bounded in-memory snapshot fallback"`. `MarketDataQueryService.getMarketDataStatus()` surfaces those exact fields cleanly to `/api/v1/market-data/status`.
- **Condition:** Multi-instance horizontal scaling with `redis.enabled=true` is **NOT VERIFIED** against a live Redis server daemon (no Redis daemon installed on host) and must remain disabled (`false`) until live Redis recovery tests are executed on a Redis-equipped host.

---

## 7. Risk Configuration Review

Inspected `DefaultSimulationRiskPolicy.java`, `RiskConfigurationService.java`, `PortfolioRiskManager.java`, `EmergencyStopService.java`, and `PaperOperationalRiskService.java`:

| Risk Control | Expected Target | Configured Code Default (`DefaultSimulationRiskPolicy`) | Enforcement Location |
|---|---|---|---|
| **Risk per trade** | `0.5%` | `RISK_PER_TRADE_PCT = 0.5000` | `PortfolioRiskManager.evaluateEntry` (line 579) |
| **Daily loss limit** | `2%` | `DAILY_LOSS_LIMIT_PCT = 2.0000` | `PortfolioRiskManager.evaluateEntry` (line 376, IST day) |
| **Emergency loss threshold** | `3%` | `EMERGENCY_LOSS_LIMIT_PCT = 3.0000` | `PortfolioRiskManager.evaluateEntry` (line 315) |
| **Max portfolio drawdown** | `8%` | `MAX_PORTFOLIO_DRAWDOWN_PCT = 8.0000` | `RiskConfigurationEntity` & `AcceptanceGateEvaluator` |
| **Max margin utilization** | `30%` | `MAX_MARGIN_UTILIZATION_PCT = 30.0000` | `PortfolioRiskManager.evaluateEntry` (line 590) |
| **Single-instrument exposure** | `40%` | `MAX_SINGLE_INSTRUMENT_ALLOCATION_PCT = 40.0000` | `PortfolioRiskManager.evaluateEntry` (lines 607–639) |
| **Combined BTC + ETH exposure** | `60%` | `MAX_BTC_ETH_COMBINED_ALLOCATION_PCT = 60.0000` | `PortfolioRiskManager.evaluateEntry` (lines 642–650) |

- **Zero Configuration Mismatches Found.**
- **Authority & Concurrency Controls:** Enforced exclusively by Java `PortfolioRiskManager` (`@PreAuthorize`, `findByExternalUuidForUpdate`, idempotent `RISK_RESERVATION` outbox events); daily loss blocks new entries while preserving positions; emergency loss activates `EmergencyStopEventEntity` requiring server-verified `BALANCED` reconciliation and `KILL_SWITCH_RESET` + `AUDIT_READ`/ownership before release.
- **Evidence Classification:** Source inspection + disposable MySQL test (`RiskServiceIntegrationTest` `1/1`, `Phase16_4_3_14RemediationIntegrationTest`).

---

## 8. Strategy Readiness

Inspected `StrategyLifecycleService.java` (`lines 54–320`), `BacktestingEngineIntegrationTest`, `StrategyQualificationIntegrationTest`, `V1–V19`, and `python-engine/app/`:

- **Pipeline Controls Verified:** Immutable `StrategyVersionEntity` (`isImmutable=true`, SHA-256 `specSha256`), approved instrument/timeframe validation, chronological Python backtest/OOS/WF evaluation, deterministic sizing/leverage caps, fees/slippage/funding modeling, and strict `VALIDATION -> PAPER_TRADING` prerequisite (`isEligibleForPaperDeployment` requiring completed Stage A–C evidence).
- **Current Strategy Status:** **ZERO strategies exist in `V1–V19` migrations or an accessible target DB**, and `python-engine/app/fixtures/example_ema_rsi_strategy.py` is solely an automated test fixture.
- **Mandatory Determination (Section 8):** **Because NO strategy version has yet been persisted, backtested on verified historical data, and passed Historical Backtest and Out-of-Sample/Walk-Forward qualification gates, forward-paper qualification is NOT ready to begin.**

---

## 9. Paper Execution Readiness

Inspected `PaperTradingService.java`, `PaperOrderService.java`, `PaperExecutionSimulator.java`, `PaperFillService`, `PaperTradingReconciliationService.java`, `PaperOperationalRiskService.java`, `PaperOperationsOrchestrationService.java`, and `PaperEvidenceCollectionService.java`:

- `startSession()` enforces `STRATEGY_DEPLOY_PAPER`/`PAPER_TRADE_EXECUTE`, owner, `PAPER` scope, active portfolio, `PAPER_TRADING` immutable version, active `PAPER` risk profile, single active session per `(portfolio, strategy_version)`, and immutable `configSnapshotJson` + `SESSION_STARTED` evidence.
- `submitEntrySignal()` -> `PortfolioRiskManager.evaluateEntry(reserveRisk=true)` -> `PaperOrderService.createApprovedEntryOrder()` revalidates all 13 entry gates atomically under `Portfolio -> Session -> Order` locks and rolls back provisional reservations on rejection.
- `PaperExecutionSimulator` models MARKET/LIMIT/STOP_MARKET fills against fresh validated observations (`fee`, `slippage`, partial fills with `tryReplayExistingFill` idempotency, `PaperTransactionEntity` + `PortfolioTransactionEntity` dual-ledger postings).
- Zero live exchange endpoints are callable from paper execution (`LiveExchangeExecutionPort` disconnected / Delta private APIs disabled).
- **Evidence Classification:** Source inspection + disposable MySQL integration tests (`PaperTradingServiceIntegrationTest`, `Phase16_4_3_9ForwardOperationsIntegrationTest`, `Phase16_4_3_16EntryGateAndLockOrderIntegrationTest`, `Phase16_4_3_18RemediationIntegrationTest`).

---

## 10. Operational Checklist

### A. Before Launch (Requires Explicit Authorization)
1. **Database Backup & Migration Promotion:** Take full snapshot backup of target MySQL 8.0.x (`algoforge_dev`/staging); verify Flyway checksums (`V1–V19`) and explicitly authorize migration promotion from V11 -> V19 (do **not** alter V1–V19).
2. **Service Health:** Confirm MySQL 8.0.x healthy (`SHOW GLOBAL STATUS`), Java Spring Boot `/actuator/health` UP (single backend instance only with `algoforge.market-data.redis.enabled=false`), Python FastAPI `/health` (`live_trading_enabled == false`) UP, and Frontend production bundle served over HTTPS/localhost origin.
3. **Advisory-Lock Ownership:** Confirm `IS_USED_LOCK('af:pmd:<schema_sha256>')` matches the single backend process's dedicated JDBC `CONNECTION_ID()` and `HikariPoolMXBean.getActiveConnections() == 0` at idle.
4. **Public Market Data Readiness:** Enable `MARKET_DATA_DELTA_INDIA_ENABLED=true` (keeping `DELTA_EXCHANGE_ENABLED=false` and `MARKET_DATA_REDIS_ENABLED=false`); verify `BTCUSD (27)`, `ETHUSD (3136)`, `PAXGUSD (123006)` contract specs (`live`, `operational`) and WebSocket `wss://public-socket.india.delta.exchange` feed `HEALTHY` (`entryPermitted=true`) across BTC, ETH, PAXG.
5. **Strategy Version & Hash:** Create, lock (`isImmutable=true`), backtest (Stage A), OOS-test (Stage B), walk-forward test (Stage C), and verify `specSha256` + `ValidationRun` Stage A–C `PASS` for the chosen strategy version; promote version to `PAPER_TRADING`.
6. **Virtual Capital & Risk Defaults:** Verify `PAPER` INR portfolio exists with exact ₹10,000.00 initial `DEPOSIT` (`paper-init-inr-10000:<uuid>`) and `PAPER` risk profile matches `0.5% / 2% / 3% / 8% / 30% / 40% / 60%`.
7. **Pre-Launch Isolated Verification (Non-Qualifying Smoke Test / Pre-Start Checks):** Verify notification WebSocket delivery (`IN_APP` + WS), `audit_logs` write, reconciliation endpoint (`BALANCED`), and emergency-stop trigger/reset verification on disposable/non-qualification account before starting the real operator qualification session.
8. **Role Separation:** Confirm Operator (`OPERATOR`: session execution, `PAPER_READ`, `PAPER_TRADE_EXECUTE`) and Risk Officer (`ROLE_RISK_OFFICER`: `STRATEGY_VALIDATION_REVIEW`, `KILL_SWITCH_TRIGGER`, `KILL_SWITCH_RESET`, `AUDIT_READ`) are **distinct users** (anti-self-approval).

### B. During Operation (Minimum 60 Calendar Days & >= 50 Closed Trades)
- Monitor Market Data Gate (`BTC`, `ETH`, `PAXG`) freshness, delay ms, outage counters, and stale alerts (In-App + WebSocket).
- Monitor active paper orders (`CREATED`/`SUBMITTED`/`ACKNOWLEDGED`/`PARTIALLY_FILLED`), fill quality (`ExecutionQualityService`), slippage bps, and zero `paper-unknown:<id>` stuck markers.
- Run daily `PaperOperationalReconciliationService` (`BALANCED`, zero discrepancy notes) and review IST daily P&L (`Asia/Kolkata` boundary), daily loss % (`< 2%`), emergency loss % (`< 3%`), drawdown % (`<= 8%`), margin utilization (`<= 30%`), and single-instance lock status.
- Preserve runtime logs, restart recovery counts (`recoverActiveSessions`), and immutable `paper_operational_evidence` SHA-256 chains.

### C. After Operation / Qualification Evaluation
- Verify daily evidence & operational report SHA-256 integrity (`DAILY`, `SESSION_END`).
- Review market-data gap/invalid/outage logs, execution slippage/fee/funding drag, and risk violation logs (`0` unresolved `CRITICAL` violations).
- Run `StrategyQualificationService.createAndEvaluateRun()` (Stage D check: `actualDays >= 60` AND `actualCompletedTrades >= 50`, `PF >= 1.5000`, `DD <= 8.0000%`, `expectancy > 0`, `BALANCED`).
- Submit to independent `ROLE_RISK_OFFICER` for manual review + 2FA (`APPROVED_FOR_DEPLOYMENT_REVIEW` or `REJECTED`); **note live trading still remains disabled**.

---

## 11. Failure-Response Procedures

| Failure Condition | Automatic System Behavior | Required Operator / Risk-Officer Action (Never Weaken Limits) |
|---|---|---|
| **MySQL Outage** | Transactions fail cleanly; advisory lock disconnects | Halt order submission; wait for MySQL recovery; verify InnoDB recovery & run `recoverActiveSessions` + reconciliation before resuming |
| **Backend Crash** | In-flight transactions roll back; dedicated advisory lock drops automatically | Restart single backend instance; inspect `IS_USED_LOCK`, run `recoverActiveSessions`, verify any interrupted order (`paper-unknown`), and commit fresh market observations |
| **Python Engine Outage** | Java fails signal/backtest calls cleanly without submitting orders | Inspect Python service logs/health; restart `python-engine`; never synthesize signals manually |
| **Market-Data Outage** | `OUTAGE` / `UNAVAILABLE` -> blocks new entries (`entryPermitted=false`); **existing positions untouched** | Inspect Delta public WS connection; wait for valid non-outage fresh observations per instrument before allowing entries |
| **Advisory-Lock Loss** | Instance fences to `STANDBY`, wipes runtime confirmations, blocks entries (`MARKET_DATA_MULTI_INSTANCE_STANDBY`) | Identify duplicate instance or MySQL session kill; terminate rogue instance; re-verify single leader & fresh observations |
| **Redis Disabled State** | Normal in approved single-instance prep (`redisEnabled=false`, `cacheMode=DEGRADED_IN_MEMORY`) | Keep single-instance deployment only; do **not** spin up second instance or enable Redis without completing live Redis Section 6 tests |
| **Stale Observations** | Entries fail closed (`MARKET_DATA_UNSAFE_FOR_ENTRY`) | Verify feed lag / NTP UTC sync; wait for fresh `HEALTHY` committed observation (`<= staleThresholdSeconds`) |
| **Reconciliation Discrepancy** | Portfolio flagged `DISCREPANCY_BLOCKED`; entries & emergency-stop reset blocked | Risk Officer investigates dual-ledger/order/fill discrepancy; resolve ambiguous orders (`resolveAmbiguousOrder`), post corrective reversal only per Option A rules, re-reconcile to `BALANCED` |
| **Emergency Stop Triggered** | Stops entries, halts sessions, locks portfolio/scope (`EMERGENCY_LOCK_ACTIVE`) | Risk Officer triggers controlled paper emergency close if open exposure exists, confirms `BALANCED` reconciliation, obtains `KILL_SWITCH_RESET` + `AUDIT_READ` clearance (`clearanceConfirmed=true`) |
| **Duplicate Order** | Rejected/replayed deterministically by `idempotencyKey` without double reservation | Inspect client retry loop & correlation ID; confirm single order record only |
| **Unexpected Fill / Ambiguous Order** | Flagged via `paper-unknown:<orderId>` (`UNKNOWN_ORDER_REQUIRES_RECONCILIATION`) | Inspect `paper_order_fills` & `paper_transactions`; run `resolveAmbiguousOrder` (using `releaseReservationForLockedPortfolio`) then re-reconcile |
| **Position Mismatch** | Detected by `PaperTradingReconciliationService` (`DISCREPANCY_BLOCKED`) | Halt new entries immediately; escalate to Risk Officer; inspect `paper_positions` vs `paper_transactions` + `portfolio_transactions`; do not override lock |

---

## 12. Qualification-Clock Protection

**`QUALIFICATION_CLOCK_STARTED = false`**

Verified across `PaperTradingService.startSession()`, `StrategyQualificationService`, `ValidationRunEntity`, `PaperTradingSessionEntity`, and `StrategyValidationPage.tsx`:
- Only `PaperTradingService.startSession()` sets `PaperTradingSessionEntity.startedAtUtc` when an operator explicitly launches an eligible `PAPER_TRADING` session.
- `StrategyQualificationService.computePaperStats()` computes `actualDays` from actual persisted session `startedAtUtc` / position `openedAtUtc` to `evaluatedAtUtc`.
- Frontend `StrategyValidationPage.tsx` displays `0 / 60 days` or empty state cleanly without any client-side timer, fallback balance, or synthetic clock.
- Zero production databases (`algoforge_dev` unreachable/offline), zero production paper sessions, zero `started_at_utc` mutations, and zero qualifying notifications exist.

---

## 13. Test Results (Freshly Executed in Phase 16.4.3.20)

All verification runs executed after confirming zero code/test/migration modifications on real disposable `mysqld.exe Ver 8.0.46`:

### Focused Preparation Verification Suites (Run Inside Full Maven Suite)

| Focus Area | Test Class | Exact Result | Runtime | Database / Scope |
|---|---|---|---|---|
| **Qualification Thresholds, 60d + 50 Trades** | `AcceptanceGateEvaluatorUnitTest` | `4 passed, 0 failed, 0 skipped` | `0.357 s` | In-memory unit |
| **4-Stage Qualification, Synthetic Rejection, Anti-Self-Approval, V16->V17** | `StrategyQualificationIntegrationTest` | `2 passed, 0 failed, 0 skipped` | `29.16 s` | Disposable MySQL `8.0.46` |
| **₹10,000 Paper Capital, Ledger Idempotency, PAPER/LIVE Isolation** | `PortfolioServiceIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `24.02 s` | Disposable MySQL `8.0.46` |
| **Risk Limits (`0.5/2/3/8/30/40/60`), Emergency Stop, Reservations** | `RiskServiceIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `22.44 s` | Disposable MySQL `8.0.46` |
| **E2E Strategy Lifecycle & Qualification Continuity** | `Phase16_4_3_8EndToEndLifecycleIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `23.68 s` | Disposable MySQL `8.0.46` |
| **Forward Paper Ops, Market-Data Gate, Reconciliation, Evidence** | `Phase16_4_3_9ForwardOperationsIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `21.69 s` | Disposable MySQL `8.0.46` |
| **Paper Execution Simulator, Fills, Accounting, Restart Recovery** | `PaperTradingServiceIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `24.72 s` | Disposable MySQL `8.0.46` |
| **Authoritative 13-Gate Entry & Canonical Lock Order** | `Phase16_4_3_16EntryGateAndLockOrderIntegrationTest` | `3 passed, 0 failed, 0 skipped` | `24.59 s` | Disposable MySQL `8.0.46` |
| **Multi-Process Advisory Lock & Hikari Leak-Threshold 1500ms** | `Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest` | `1 passed, 0 failed, 0 skipped` | `106.1 s` | Separate OS JVMs + Disposable MySQL `8.0.46` |
| **Residual Lock Inversion, UNKNOWN Fail-Closed, Hikari 1200ms** | `Phase16_4_3_18RemediationIntegrationTest` | `4 passed, 0 failed, 0 skipped` | `24.56 s` | Disposable MySQL `8.0.46` (Redis scenario via loopback RESP mock; **real Redis NOT VERIFIED**) |

### Full Regression Suites

| Suite | Command | Exact Result | Runtime | Environment |
|---|---|---|---|---|
| **Java Backend** | `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` | **`Tests run: 190, Failures: 0, Errors: 0, Skipped: 0`**, `BUILD SUCCESS` | `15m54s` | Disposable MySQL `8.0.46` (`V1–V19`), Redis disabled / mock RESP for coordination unit tests |
| **Python Engine** | `python -m pytest -v` | **`20 passed, 1 warning`** (Starlette `httpx` deprecation warning only) | `3.32s` | Python `3.14.3` |
| **Frontend** | `npx tsc --noEmit`, `npx tsc -b --noEmit`, `npx vitest run`, `npx vite build` | `0` TS errors; **`11` files / `35` tests passed**; `vite build` clean (`3288` modules) | `40s` total (`14.52s` Vitest, `2.75s` Vite) | Node `v24.20.0` / npm `11.19.0` |

---

## 14. Database and Migration Preservation

- Migrations `V1` through `V19` remain completely unmodified.
- Zero migrations were promoted; `algoforge_dev` was never accessed or modified (`PORT_3306=False`).
- All database tests ran strictly against isolated disposable MySQL `8.0.46` databases that were torn down after test completion.

---

## 15. Git Preservation

- **Initial Baseline:** `branch=main`, `HEAD=dbd0886ef3076bfc7c63ad5b11fbff745e955acd`, `350` total entries (`116` modified, `64` deleted, `170` untracked).
- **Phase 16.4.3.20 Changes:** Added `docs/PHASE_16_4_3_20_CONTROLLED_PAPER_OPERATIONS_PREPARATION_REPORT.md` only (`+1` untracked report file; zero source, test, config, or migration edits). Zero commits, zero pushes, zero destructive Git commands.

---

## 16. Outstanding Risks and Prerequisites

1. **No Strategy Passed Historical Backtest & OOS/WF Gates Yet (Requires Explicit User/Operator Workflow):** No strategy version exists in `V1–V19` or a live target DB, so **forward-paper qualification is NOT ready to begin** until a real strategy is created, locked, backtested/validated across Stages A–C, and transitioned to `PAPER_TRADING`.
2. **Database Migrations Unpromoted & Public Market-Data Disabled (`Requires Explicit User Action`):** `V12–V19` must be explicitly promoted to the target MySQL 8.0 database, `algoforge.market-data.delta-india.enabled` explicitly configured for public read-only market data (`BTCUSD`, `ETHUSD`, `PAXGUSD`), virtual ₹10,000.00 capital + risk defaults explicitly initialized, and separate Operator / Risk Officer accounts provisioned before paper trading starts.
3. **Redis Multi-Instance Coordination (`NOT VERIFIED` Against Live Redis Daemon):** Must remain disabled (`algoforge.market-data.redis.enabled=false`, single backend instance only) unless live Redis recovery testing (Phase 16.4.3.19 Section 6) is completed against a real Redis server.

---

## 17. Final Readiness Verdict

**`READY WITH CONDITIONS`**

AlgoForge's software controls, virtual ₹10,000 INR accounting, risk guardrails, single-instance market-data gating (`redis.enabled=false`), qualification thresholds, and full regression suites (`190/190` Java, `20/20` Python, `35/35` Frontend) are verified **ready** for controlled paper-operations preparation. Launching the 60-day forward-paper qualification remains **blocked pending**:
1. Explicit user authorization to promote `V12–V19` to the target MySQL database and initialize the designated virtual INR 10,000.00 paper account + risk defaults.
2. Persisting, locking, backtesting, and passing Stage A (Historical), Stage B (Out-of-Sample), and Stage C (Walk-Forward) qualification gates for the intended strategy version.
3. Explicitly enabling read-only public Delta India market-data ingestion (single backend instance only while `algoforge.market-data.redis.enabled=false`).
4. Explicit separate user authorization to start the paper-trading session (`QUALIFICATION_CLOCK_STARTED = false`).
