# ALGOFORGE — PHASE 16.4.2.8 PAPER TRADING & SIMULATION IMPLEMENTATION REPORT

**Phase:** 16.4.2.8
**Date:** 2026-12-03
**Status:** APPROVED WITH CONDITIONS
**Module:** `com.algoforge.service.execution.paper` & `com.algoforge.web.execution.paper`

---

## 1. Architecture & Components Delivered

The dedicated paper-trading and simulated execution layer operates exclusively against Domain G and Domain I/H paper tables (`paper_trading_sessions`, `paper_orders`, `paper_order_fills`, `paper_positions`, `paper_transactions`, `paper_portfolio_snapshots`, `portfolio_transactions`, `fee_records`, `funding_records`, `realized_pnl_records`, `unrealized_pnl_snapshots`, and `outbox_events`), completely isolated from live exchange tables (`positions`, `orders`, `order_fills`).

### Services (`backend/src/main/java/com/algoforge/service/execution/paper/`)

| Component | Responsibility |
| :--- | :--- |
| `PaperTradingService` | Manages session lifecycle (`startSession`, `pauseSession`, `resumeSession`, `stopSession`, `getSession`, `listSessions`), orchestrates the 10-step signal entry pipeline through `PortfolioRiskManager`, and handles validated exit order requests. Uses an explicit read-only `TransactionTemplate` (`precheckEntry`) prior to central risk evaluation so `RiskEventEntity` / `EmergencyStopEventEntity` writes commit independently when entries are rejected. |
| `PaperOrderService` | Creates approved `ENTRY` orders (`createApprovedEntryOrder`) after verifying risk decision and `risk-res:...` outbox reservation; creates `EXIT` orders; enforces transitions (`acknowledgeOrder`, `cancelOrder` releasing `PENDING` risk reservations, `markOrderAmbiguousUnknown`); provides bounded pagination queries. |
| `PaperExecutionSimulator` | Deterministic explicit-observation fill engine supporting `MARKET`, `LIMIT`, `STOP_MARKET`, and `STOP_LIMIT`, plus partial/incremental fill quantity sizing from `availableLiquidityQty` / `maxFillQty`. Rejects stale, future, and inverted-spread observations cleanly and never connects to Delta Exchange (`algoforge.exchange.delta-india.enabled=false`). |
| `PaperFillService` | Atomic `@Transactional` fill processor under canonical `PESSIMISTIC_WRITE` lock ordering (`portfolios -> paper_trading_sessions -> paper_orders -> outbox`), enforcing duplicate `fillIdempotencyKey` replay vs `409` conflict, `fill_sequence <= 32767` (`F-05`), cumulative fill quantity invariants, `PaperPositionService` invocation, dual-ledger fee recording, and `FILLED` risk-reservation release. |
| `PaperPositionService` | Manages `paper_positions` (`OPEN`, `CLOSED`), weighted-average entry scaling, partial/full closing, margin slice lock/release (preserving other open positions' locked margin while clearing residual dust only when zero `OPEN` positions remain), `RealizedPnlRecordEntity`, `UnrealizedPnlSnapshotEntity` updates on close and mark-to-market, and idempotent explicit funding settlements. |
| `PaperTradingReconciliationService` | Read-only non-mutating verification across `paper_orders`, `paper_order_fills`, `paper_positions`, `paper_transactions`, `portfolio_transactions`, and `outbox_events` inside an explicit read-only `TransactionTemplate`, plus `resolveAmbiguousOrder` recovery strictly from verified persisted fills. |
| `PaperTradingMetricsService` | Computes bounded paper session/order/position/P&L aggregates, persists append-only `paper_portfolio_snapshots`, and delegates IST-aligned Daily Net P&L to `DailyPnlService`. |
| `PaperTradingSupport` | Package-private helper enforcing `BTC`/`ETH`/`PAXG` asset allowlist, strategy `PAPER_TRADING` immutability, strict order transition matrix, market observation freshness bounds, and DTO mapping. |

### REST API & Security (`PaperTradingController` & `SecurityConfig`)

- Exposed under `/api/v1/paper/**` with URL matcher `GET /api/v1/paper/**` -> `PAPER_READ`, and method-level `@PreAuthorize` (`STRATEGY_DEPLOY_PAPER`, `PAPER_TRADE_EXECUTE`, `PAPER_READ`).
- All request/response contracts use immutable records in `PaperTradingDtos` without JPA `@Entity` serialization and with boxed `Boolean` fields where applicable.

### Repository Extensions (Additive)

- `PaperTradingSessionRepository`: `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findTop1ByPortfolio_IdAndStrategyVersion_IdAndSessionStatusInOrderByIdDesc`.
- `PaperOrderRepository`: `findByPaperTradingSession_Portfolio_IdOrderByCreatedAtUtcDescIdDesc`, `findByPaperTradingSession_Portfolio_IdAndStatusInOrderByCreatedAtUtcDescIdDesc`, `findBySessionIdAndStatusInForUpdate`.
- `PaperOrderFillRepository`: `findByPaperOrder_IdOrderByFillSequenceAsc`.
- `PaperTransactionRepository`: `findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc`, `findByPaperOrder_IdOrderByIdAsc`.

---

## 2. Schema Boundaries Observed & Preserved

- **V1–V11 Unchanged:** Zero schema DDL edits and zero trigger definer edits. Live `algoforge_dev` remains strictly at `11` Flyway migrations (`V1`–`V11`), `0` seeded/mutated domain rows, and CRUD-only privileges for `algoforge_app`.
- **Order `UNKNOWN` Representation:** `V7__signals_and_paper_trading.sql` defines `paper_orders.status` as `ENUM('CREATED','SUBMITTED','ACKNOWLEDGED','PARTIALLY_FILLED','FILLED','REJECTED','CANCELLED','EXPIRED')`. Rather than altering V7, ambiguous/`UNKNOWN` recovery state is persisted transactionally in `outbox_events` (`aggregate_type='PAPER_ORDER_RECOVERY'`, `event_type='UNKNOWN_AMBIGUOUS_EXECUTION'`, `idempotency_key='paper-unknown:<paper_order_id>'`, `publish_status='PENDING'`), blocking all execution/retries until resolved via `PaperTradingReconciliationService.resolveAmbiguousOrder`.
- **Delta Exchange Isolation:** `algoforge.exchange.delta-india.enabled` remains `false`; zero exchange clients or outbound calls exist in the paper trading pipeline.
