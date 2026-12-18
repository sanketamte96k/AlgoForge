# ALGOFORGE — PHASE 16.4.3.7 PRE-IMPLEMENTATION REPOSITORY AUDIT REPORT
## Strategy Validation & Qualification Engine

---

## 1. Repository & Git Working Tree Audit

- **Git Status:** `244` uncommitted entries (`86` modified, `64` deleted legacy mock/demo frontend modules, `94` untracked phase files across `backend/`, `python-engine/`, `docs/`, and `src/`). All prior uncommitted changes are preserved untouched. No Git commits or pushes performed.
- **Persistent Database Policy:** `V1–V16` migrations remain immutable on disk; neither `V16` nor any new migration is assumed applied to `algoforge_dev`. Schema verification runs exclusively against ephemeral/disposable MySQL `8.0.46`.

---

## 2. Quantitative & Backtesting Engines (`python-engine/` & Phase 16.4.3.6)

- **Python Quantitative Engine (`python-engine/`):**
  - Strictly signal/simulation-only (`live_trading_enabled=False` enforced on startup in `python-engine/app/config.py`).
  - Exposes `/api/v1/quant/indicators/calculate`, `/api/v1/quant/signals/evaluate`, `/api/v1/quant/backtests/simulate`, and `/api/v1/quant/backtests/walk-forward`.
  - Produces structured `BacktestSimulationResponse` and `WalkForwardSimulationResponse` containing exact `Decimal`-string metrics (`profitFactor`, `maxDrawdownPct`, `expectancyPerTrade`, `totalTrades`, `sharpeRatio`, `sortinoRatio`, `calmarRatio`, `winRatePct`), `isDegraded`, `dataQualityFlags`, `metricNotes`, `riskEvents`, and `reconciliation`.
- **Java Backtesting Engine (`backend/.../service/backtesting/`):**
  - Enforces immutable `StrategyVersionEntity` (`isImmutable=true`), validates closed candles, persists `BacktestRunEntity`, `BacktestConfigurationEntity`, `BacktestMetricsEntity`, `BacktestTradeEntity`, `BacktestEquitySnapshotEntity`, `BacktestRiskEventEntity`, `WalkForwardRunEntity`, and `OutOfSampleResultEntity`.
  - V16 immutability triggers prevent updating/deleting completed backtest trades and metrics.

---

## 3. Strategy Lifecycle, Paper Trading & Risk Governance

- **Strategy Lifecycle ([StrategyLifecycleService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyLifecycleService.java)):**
  - Enforces `DEVELOPMENT -> BACKTESTING -> VALIDATION -> PAPER_TRADING -> MANUAL_APPROVAL_PENDING -> LIVE_APPROVED -> LIVE_ACTIVE / PAUSED / RETIRED`.
  - Currently checks `backtestRunRepository` (`COMPLETED`) for `BACKTESTING -> VALIDATION`, `validationRunRepository` (`PASS`) for `VALIDATION -> PAPER_TRADING`, `validationResultRepository.findByStrategyVersion_IdAndEligibleForManualLiveReview(..., true)` for `PAPER_TRADING -> MANUAL_APPROVAL_PENDING`, and anti-self-approval + `2FA` + `LIVE_APPROVE` for `LIVE_APPROVED` (`LIVE_ACTIVE` blocked while `algoforge.exchange.delta-india.enabled=false`).
  - Gap: there is currently **no Java Validation / Qualification Engine** (`ValidationRunEntity`, `ValidationCheckEntity`, `ValidationResultEntity`, `ValidationEvidenceEntity`, `ValidationApprovalEntity`, `ValidationFailureEntity` have repositories and schema tests only, with no service or `/api/v1/strategy-validation/**` REST controller).
- **Paper Trading & Reconciliation ([PaperTradingMetricsService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingMetricsService.java), [PaperTradingReconciliationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/execution/paper/PaperTradingReconciliationService.java)):**
  - Existing paper positions track `strategyVersion`, `openedAtUtc`, `closedAtUtc`, `realizedGrossPnl`, `postedFees`, `postedFundingSigned`, and `netPnlCumulative` (note: slippage cost is tracked analytically on orders/fills and realized cashflows reconcile across `paper_transactions` and `portfolio_transactions`).
  - `PaperTradingReconciliationService.reconcilePortfolio(...)` provides authoritative dual-ledger consistency checks (`balanced`, `ambiguousOrdersCount`, `discrepancyNotes`) across `paper_orders`, `paper_order_fills`, `paper_positions`, `paper_transactions`, and `portfolio_transactions`.
- **Portfolio Risk Manager ([PortfolioRiskManager.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/PortfolioRiskManager.java)):**
  - Enforces 2% IST daily loss lock, 3% emergency loss lock, 8% drawdown limit, 30% max margin utilization, 40% single-instrument cap, 60% combined BTC+ETH cap, and records `RiskViolationEntity` (`strategyVersion`, `resolvedAtUtc`).

---

## 4. Database Schema V1–V16 & Existing V5 Validation Tables

- Existing `V5__strategy_validation.sql` provides 6 tables: `validation_runs`, `validation_checks`, `validation_results`, `validation_evidence`, `validation_approvals`, `validation_failures`.
- Gaps requiring an **additive `V17__strategy_validation_and_qualification.sql`** migration (without touching `V1–V16`):
  - Full 15-state qualification lifecycle status (`qualification_status`: `NOT_SUBMITTED`, `PENDING_BACKTEST`, `BACKTEST_FAILED`, `PENDING_OUT_OF_SAMPLE`, `OUT_OF_SAMPLE_FAILED`, `PENDING_WALK_FORWARD`, `WALK_FORWARD_FAILED`, `PENDING_PAPER_TRADING`, `PAPER_TRADING_IN_PROGRESS`, `PAPER_TRADING_FAILED`, `READY_FOR_INDEPENDENT_REVIEW`, `APPROVED_FOR_DEPLOYMENT_REVIEW`, `REJECTED`, `SUSPENDED`, `EXPIRED`) while keeping `V5.overall_outcome` (`PASS`/`FAIL`/`INCOMPLETE`) intact for `StrategyLifecycleService` and `StrategyValidationSchemaValidationTest` compatibility.
  - Explicit OOS run linkage (`walk_forward_run_id` / evidence links), idempotency key (`(initiated_by, idempotency_key)`), strategy spec SHA-256 snapshot, engine version, correlation ID, actor transition audit table (`validation_state_transitions`), reviewer assignment/decision metadata (`STRATEGY_VALIDATION_REVIEW`), and completed validation report immutability triggers (`validation_runs` when terminal/completed, `validation_checks`, `validation_results`, `validation_evidence`, `validation_failures`).

---

## 5. RBAC, Notifications & Frontend Build Failure Audit

- **RBAC (`V12` + `V14` + [RbacConstants.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/identity/RbacConstants.java)):** Currently seeds `28` permissions and `58` role-permission grants (validated by `IdentityRbacSchemaValidationTest`, `MarketDataIntegrationTest`, and `RbacSeedAndAuthorizationIntegrationTest`). Adding `STRATEGY_VALIDATION_REVIEW` in `V17` (granted to `RISK_OFFICER` and `ADMIN`, never `LIVE_EXECUTION_CONTROL`) cleanly separates validation review from strategy authoring (`OPERATOR`), while keeping `LIVE_APPROVE` (`ADMIN`) as deployment review.
- **Notifications ([NotificationService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/notification/NotificationService.java), [NotificationTemplateService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/notification/NotificationTemplateService.java)):** Uses `NOTIFICATION_DISPATCH` outbox records inside the business transaction; we will enqueue qualification notifications through `NotificationService.createNotification(...)` without touching domain outbox records.
- **Frontend Build Issue ([marketDataApi.ts](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/marketDataApi.ts) vs [apiClient.ts](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/apiClient.ts)):**
  - `src/services/marketDataApi.ts` imports `{ apiClient } from './apiClient'` and invokes `apiClient.get(...)`.
  - `src/services/apiClient.ts` exports `apiRequest<T>(path, options)`, `ApiClientError`, and `authApi`, not `apiClient`.
  - Root cause is purely an import/method-name mismatch from an earlier phase; minimal safe fix is updating `marketDataApi.ts` to call `apiRequest<...>(path, { method: 'GET', signal })` with a Vitest regression test, verifying `tsc --noEmit`, `tsc -b --noEmit`, and `vite build` all pass cleanly.
- **Frontend Strategy Validation Page ([StrategyValidationPage.tsx](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/StrategyValidationPage.tsx)):** Currently shows an honest `"Automated Quantitative Validation Suite API Not Implemented"` placeholder banner alongside strategy version listing and deployment audits. Ready to connect to real `/api/v1/strategy-validation/**` backend APIs.
