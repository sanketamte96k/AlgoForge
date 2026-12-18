# AlgoForge — Phase 16.4.3.9 Controlled Forward Paper-Trading Operations & Evidence Collection
## Implementation Plan

---

## 1. Execution Sequence (Dependency Order)

### Step 1: Forward-Only Database Schema (`V18__forward_paper_operations_and_evidence.sql`)
- Never modify `V1`–`V17`; all changes additive in `V18`:
  1. **`paper_trading_sessions` extensions:**
     - `config_snapshot_json JSON NULL`
     - `halt_reason VARCHAR(500) NULL`
     - `recovery_count INT UNSIGNED NOT NULL DEFAULT 0`
     - `last_recovered_at_utc DATETIME(6) NULL`
  2. **`paper_market_data_health` table:**
     - Tracks instrument (`BTC`, `ETH`, `PAXG`), `health_status` (`HEALTHY`, `STALE`, `OUTAGE`, `INVALID`, `UNKNOWN`), `last_exchange_event_utc`, `last_ingested_utc`, `last_observation_delay_ms`, `latest_bid`, `latest_ask`, `latest_mark`, `missing_count`, `duplicate_count`, `invalid_count`, `out_of_order_count`, `outage_count`, `last_outage_utc`, `last_recovered_utc`, `last_error_detail` (DECIMAL(24,8), zero FLOAT/DOUBLE).
  3. **`paper_reconciliation_runs` table:**
     - Persists daily/on-demand reconciliation runs (`portfolio_id`, `reconciliation_date_ist`, `currency`, `status` [`BALANCED`, `WARNING`, `DISCREPANCY_BLOCKED`], `orders_checked`, `fills_checked`, `positions_checked`, `snapshots_checked`, `discrepancies_json`, `resolved_by_run_id`, `reconciled_at_utc`, `correlation_id`).
  4. **`paper_operation_evidence` (Append-Only) + Immutability Triggers:**
     - `id`, `external_uuid` (`BINARY(16)`), `correlation_id`, `portfolio_id`, `paper_trading_session_id`, `strategy_version_id`, `evidence_category`, `source_ref`, `event_time_utc`, `payload_json`, `payload_sha256` (`CHAR(64)`), `supersedes_evidence_id`, `created_at_utc`.
     - Add `trg_poe_no_update` and `trg_poe_no_delete` (`SQLSTATE '45000'`) guaranteeing immutable audit evidence.
  5. **`paper_operation_reports` (Append-Only Daily & Session-End Reports):**
     - `id`, `external_uuid`, `report_type` (`DAILY`, `SESSION_END`), `portfolio_id`, `paper_trading_session_id`, `report_date_ist`, `correlation_id`, `summary_json`, `report_sha256` (`CHAR(64)`), `generated_by_user_id`, `generated_at_utc`.
  6. **Notifications V18 Hardening (Workstream G):**
     - Extend `notification_templates.category`, `notifications.category`, `notification_preferences.min_severity` to include `HIGH` (`ENUM('CRITICAL','HIGH','WARNING','INFORMATIONAL')`).
     - Extend `notification_delivery_attempts.delivery_channel` to `ENUM('WEBSOCKET','IN_APP_POLL','EMAIL','BROWSER')`, add `email_enabled` and `browser_enabled` on `notification_preferences`.
     - Seed paper operational templates (`PAPER_MARKET_DATA_OUTAGE`, `PAPER_MARKET_DATA_RECOVERED`, `PAPER_DAILY_RECONCILIATION_DISCREPANCY`, `PAPER_SESSION_HALTED_BY_RISK`, `PAPER_DAILY_EVIDENCE_REPORT`, `PAPER_EMERGENCY_CLOSE`).
  7. **Validate V1 -> V18 on disposable MySQL 8.0.46** (checksums, Hibernate validation, zero FLOAT/DOUBLE, zero changes to `algoforge_dev`).

### Step 2: Java Backend Operational Workstreams (A–G)
- **Workstream A (`PaperOperationsOrchestrationService` + `PaperTradingService` updates):**
  - Capture immutable session config JSON snapshot at start, record lifecycle evidence on start/pause/resume/stop/halt/recovery, support safe `recoverSessionsAfterRestart` & controlled risk-halt transitions (`HALTED_BY_RISK`), and support multiple simultaneous strategies bounded by `PortfolioRiskManager`.
- **Workstream B (`PaperMarketDataHealthService`):**
  - Monitor `BTC`, `ETH`, `PAXG` market observations, track exchange vs ingestion timestamps, delay ms, duplicates, out-of-order timestamps, invalid prices (reject <= 0, `ask < bid`, future timestamps), missing interval gaps, outage persistence, and explicit recovery conditions (`HEALTHY` restored only after valid non-stale increasing observation).
  - Fail closed on new paper entry orders when an instrument has active `OUTAGE`, `STALE`, or `INVALID` feed health recorded in `paper_market_data_health`.
- **Workstream C (`PaperExecutionQualityService`):**
  - Compute simulated execution metrics from persisted `signals`, `paper_orders`, `paper_order_fills`, and cost assumptions: signal-to-order latency, order-to-fill latency, average/worst slippage bps & INR delta, partial-fill ratio, rejection rate, cancellation rate, unfilled exposure, plus explicit `SIMULATED_PAPER_EXECUTION` disclosure.
- **Workstream D (`PaperRiskMonitoringService` & `PaperEmergencyCloseService`):**
  - Compute portfolio & per-strategy risk state (strategy net P&L, portfolio realized/unrealized/net P&L, current drawdown vs peak & max drawdown, instrument exposure, per-strategy exposure, margin utilization %, daily loss limit proximity, emergency threshold proximity).
  - Preserve hybrid 2% daily loss entry stop + 3% hard emergency loss trigger (`PAPER` scope executes controlled simulated emergency close of open `PAPER` positions, cancels pending paper entries, transitions sessions to `HALTED_BY_RISK`, and emits CRITICAL multi-channel notifications — never touching `LIVE`).
- **Workstream E (`PaperOperationalReconciliationService` & `PaperDailyPnlRepository`):**
  - Reconcile orders vs fills, fills vs positions, positions vs snapshots & `portfolio_balances`, funding, fees, realized & unrealized P&L, and upsert deterministic `paper_daily_pnl` rows (`uq_pdp_port_date_curr`) without duplicate ledger entries.
  - Record `paper_reconciliation_runs`; if status is `DISCREPANCY_BLOCKED`, block new paper entries until resolved via reconciliation / recovery.
- **Workstream F (`PaperEvidenceCollectionService`):**
  - Append SHA-256-checksummed `paper_operation_evidence` records across all lifecycle/order/fill/risk/health/reconciliation/operator events and generate reproducible `DAILY` & `SESSION_END` `paper_operation_reports`.
- **Workstream G (`NotificationService` & `NotificationOutboxDispatcher` multi-channel support):**
  - Support `INFO` (mapped/aligned with `INFORMATIONAL`), `WARNING`, `HIGH`, `CRITICAL`.
  - Dispatch `CRITICAL` (and opted-in `HIGH`) alerts across supported channels (`IN_APP_POLL`, `WEBSOCKET` / `BROWSER`, and `EMAIL` via pluggable sandboxed/local transport) with strict idempotency and zero Telegram integration.
- **REST API Surface (`/api/v1/paper/operations/**`):**
  - Expose RBAC-secured endpoints (`PAPER_READ`, `PAPER_TRADE_EXECUTE`, `STRATEGY_DEPLOY_PAPER`, `AUDIT_READ`) for operations summary, market data health check & recovery, execution quality, risk monitoring & simulated emergency close, daily reconciliation & `paper_daily_pnl`, evidence feed, and daily/session-end reports.

### Step 3: Python Quantitative Operational Analytics (`python-engine/`)
- Add `app/services/paper_operations.py` & `app/api/paper_ops.py` (`/api/v1/quant/paper-ops/analyze`):
  - Deterministic Decimal-only P&L, peak-to-trough drawdown, strategy-level attribution, market observation integrity validation (stale/future/duplicate/out-of-order/invalid price detection), and execution quality calculation (latency ms, slippage bps, partial-fill/rejection/cancel ratios).
  - Comprehensive unit & FastAPI endpoint tests in `python-engine/tests/test_paper_operations.py`.

### Step 4: Frontend Forward Paper Operations Dashboard (`src/`)
- Extend `src/types/backendDomain.ts`, `src/services/paperTradingApi.ts`, and `src/pages/PaperTradingPage.tsx` (adding clean Forward Operations workspace tabs/panels):
  1. Active paper sessions & multi-strategy status
  2. Session lifecycle controls (`Start`, `Pause`, `Resume`, `Stop`, `Recover`)
  3. Market data health (`BTC`, `ETH`, `PAXG` delay/freshness/outage/recovery)
  4. Strategy performance breakdown
  5. Portfolio & strategy risk gauges (2% daily loss, 3% emergency close threshold, exposure, margin)
  6. Execution quality metrics (slippage, latency, partial fill/cancel/reject ratios + explicit simulation notice)
  7. Daily P&L (`Asia/Kolkata`, `INR`, Net P&L-only chart via `NetPnlChart`, zero candlesticks)
  8. Reconciliation status & manual trigger
  9. Evidence collection feed & Daily/Session-End report generation/viewer
  10. Operational alerts panel (linking real notification feed + severity filters)

### Step 5: Comprehensive Verification, Gates A–I & Final Reports
- Implement Java unit/integration tests + `Phase16_4_3_9ForwardOperationsIntegrationTest.java` covering Gates A–I on disposable MySQL 8.0.46 (`V1`–`V18`), Python `pytest`, and Frontend Vitest tests (`phase16_4_3_9PaperOperations.test.tsx`).
- Run full Maven `test package`, full `pytest -v`, `npx tsc --noEmit`, `npx tsc -b --noEmit`, `npx vitest run`, `npx vite build`.
- Deliver:
  1. `PHASE_16_4_3_9_AUDIT_AND_GAP_ANALYSIS.md`
  2. `PHASE_16_4_3_9_IMPLEMENTATION_PLAN.md`
  3. `PHASE_16_4_3_9_IMPLEMENTATION_REPORT.md`
  4. `PHASE_16_4_3_9_ACCEPTANCE_TEST_REPORT.md`
  5. `PHASE_16_4_3_9_SAFETY_AUDIT.md`
