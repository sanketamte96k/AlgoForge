# ALGOFORGE — PHASE 16.4.2.8 RISK INTEGRATION & SECURITY AUDIT

**Phase:** 16.4.2.8
**Components Audited:** `PaperTradingService`, `PaperOrderService`, `PaperFillService`, `PaperTradingController`, `SecurityConfig`
**Audit Verdict:** PASS WITH CONDITIONS

---

## 1. Mandatory `PortfolioRiskManager` Gate (No Bypass Path)

1. Every `ENTRY` signal enters `PaperTradingService.submitEntrySignal`:
   - Steps 1–7 run inside `readOnlyTxTemplate` (`precheckEntry`): UUID validation, `AccountScope.PAPER`, active portfolio, `PaperSessionStatus.RUNNING`, owner check, immutable `StrategyLifecycleState.PAPER_TRADING` check, `BTC`/`ETH`/`PAXG` allowlist, and fresh non-future `SimulatedMarketObservationInput`.
   - Step 8 invokes `PortfolioRiskManager.evaluateEntry(...)` (`AccountScope.PAPER`, `reserveRisk = true`, `allowUnverifiedPaperEstimate = false`). Because `submitEntrySignal` intentionally runs outside an enclosing transaction, `RiskEventEntity` and `EmergencyStopEventEntity` writes inside `PortfolioRiskManager` commit independently even when entry is denied.
   - Step 9 rejects any unapproved decision with `422 RISK_GATE_REJECTED` before any `paper_orders` insert occurs.
   - Step 10 (`PaperOrderService.createApprovedEntryOrder`) independently calls `portfolioRiskManager.assertDecisionPermitsEntry(...)`, preventing internal service calls from creating `ENTRY` orders without an active risk evaluation/reservation.
2. **Reservation Lifecycle:**
   - Entry approved -> `outbox_events` (`risk-res:<portfolioId>:<idempotencyKey>`) created in `PENDING`.
   - Order filled (`OrderStatus.FILLED`) or cancelled (`OrderStatus.CANCELLED`) or unknown-reconciled to `FILLED` -> `PortfolioRiskManager.releaseReservation(...)` transitions the reservation to `PUBLISHED`.
   - Verified in integration test: cancelling an open `LIMIT` `ENTRY` order releases its `PENDING` reservation cleanly; filling a `MARKET` `ENTRY` order releases its `PENDING` reservation cleanly.

## 2. Loss Limits, Emergency Locks & Position Preservation

- **2% IST Daily Loss Limit:** After simulated BTC closes produced `-208.60` gross realized P&L (`> 2%` of `$10,000` IST opening equity, `< 3%`), subsequent `ENTRY` signals failed with `422 RISK_GATE_REJECTED` (`DAILY_LOSS_LIMIT`) while existing `ETHUSD` and `PAXGUSD` open positions remained `OPEN`.
- **3% Emergency Drawdown Lock:** Closing `PAXGUSD` at a loss pushed cumulative loss beyond `-3%`, causing the next `ENTRY` check to trigger a persistent `EmergencyStopEventEntity` lock and reject entries without closing the remaining open `ETHUSD` position or fabricating artificial exit orders.

## 3. RBAC, Live Separation & Audit Sanitization

- `SecurityConfig`: Added `GET /api/v1/paper/**` -> `hasAuthority("PAPER_READ")`.
- Controller & service methods enforce `STRATEGY_DEPLOY_PAPER` (session start), `PAPER_TRADE_EXECUTE` (pause/resume/stop, orders, simulation, funding, MTM, snapshots, UNKNOWN recovery), and `PAPER_READ` (reads, metrics, reconciliation).
- In `V12__rbac_seed_catalogue.sql`: `OPERATOR` holds `PAPER_READ`, `PAPER_TRADE_EXECUTE`, `STRATEGY_DEPLOY_PAPER`; `VIEWER` holds `PAPER_READ` (allowed only for own portfolios because `VIEWER` lacks `AUDIT_READ`); `ADMIN` and `RISK_OFFICER` hold `AUDIT_READ` / `RISK_READ` without `PAPER_TRADE_EXECUTE` or `PAPER_READ` (privilege separation).
- Verified `positionRepository.count() == 0`, `orderRepository.count() == 0`, and `orderFillRepository.count() == 0` after all paper trading flows.
- Verified `AuditLogEntity` records are sanitized (`0` leaked passwords, JWTs, or signing secrets).

## 4. Conditions Tracked

1. **Simulated-Only Scope:** All paper trades operate exclusively against explicit caller-supplied `SimulatedMarketObservationInput` and `SimulationCostAssumptionsInput`; no live market feed or exchange client is connected (`algoforge.exchange.delta-india.enabled=false`).
2. **`V12` Deferred on Live DB:** `V12__rbac_seed_catalogue.sql` remains applied only inside disposable test MySQL `8.0.46`; live `algoforge_dev` stays strictly at `V1`–`V11`.
