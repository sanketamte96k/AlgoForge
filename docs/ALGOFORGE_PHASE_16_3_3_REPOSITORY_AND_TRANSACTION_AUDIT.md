# ALGOFORGE — PHASE 16.3.3
# REPOSITORY & TRANSACTION-SAFETY AUDIT

**Audit Scope:** Static and metamodel inspection of all `94` Spring Data JPA repository interfaces (`backend/src/main/java/com/algoforge/repository/*.java`).

---

## 1. Safety & Correctness Checks Across All `94` Repositories

| Check Category | Audit Result | Evidence |
|---|---|---|
| **Derived Query Integrity** | **PASS (`94/94`)** | Every interface booted cleanly inside Spring Data JPA (`94` repositories discovered) with valid property paths (`_Id` nested property traversals verified). |
| **Accidental Bulk Updates / Deletes (`@Modifying`, `deleteBy*`, `removeBy*`)** | **PASS (`0` unsafe methods)** | Zero custom `@Modifying` queries, zero `deleteBy*`/`removeBy*` methods; `NotificationRepository` filters soft-deleted feeds via `DeletedAtUtcIsNull`. |
| **REST Controller Exposure (`@RepositoryRestResource`)** | **PASS (`0` exposed)** | Zero REST controllers or Spring Data REST exports exist. |
| **Idempotency & Uniqueness Lookup Coverage** | **PASS** | `findByIdempotencyKey` exists on `SignalRepository`, `PaperOrderRepository`, `PaperTransactionRepository`, `OrderRepository`, `OrderFillRepository`, `TradeTransactionRepository`, `PortfolioTransactionRepository`, `RealizedPnlRecordRepository`, `FeeRecordRepository`, `FundingRecordRepository`, `BacktestRunRepository` (`findByCorrelationId`), and `OutboxEventRepository`; `findByExternalUuid` present on every UUID-bearing entity repository. |
| **Optimistic Locking Entities (`@Version`)** | **PASS (`6/6`)** | `@Version Long version` present on all `6` schema-versioned tables: `portfolio_balances`, `risk_configurations`, `paper_positions`, `paper_orders`, `positions`, `orders`. |
| **Lazy Associations (`ManyToOne` / `OneToOne`)** | **PASS (`0` `EAGER` overrides)** | All `ManyToOne` and `OneToOne` relationships specify `FetchType.LAZY`; `open-in-view: false` prevents accidental view-layer lazy fetches. |

---

## 2. Concurrency, Pagination & Relationship Findings (Pre-Phase 16.4)

1. **Missing Explicit `@Lock(LockModeType.PESSIMISTIC_WRITE)` Methods (`F-01`, MEDIUM — Condition C-1):**
   - **Finding:** Scan across all `94` repositories confirmed **`0` `@Lock` annotations**.
   - **Affected Repositories:** `PortfolioTransactionRepository`, `TradeTransactionRepository`, `PaperTransactionRepository` (required for `SELECT ... FOR UPDATE` reversal target locking), `PortfolioBalanceRepository`, `OrderRepository`, `PositionRepository`, `PaperOrderRepository`, `PaperPositionRepository`, and `OutboxEventRepository` (concurrent outbox worker dispatch needs `SELECT ... FOR UPDATE SKIP LOCKED` or advisory locking since `outbox_events` has no `@Version`, see `F-10`).
   - **Assessment:** Not a JPA mapping error (`EntityManager` also supports `PESSIMISTIC_WRITE`), so persistence phase is valid, but adding explicit locked repository query methods is recommended before/during Phase 16.4 service implementation.

2. **Unbounded `List<...>` Queries Without `Pageable` / `Slice` (`F-02`, MEDIUM — Condition C-2):**
   - **Finding:** `94 / 94` repositories currently expose only unpaged `List<...>` methods (no `Pageable`/`Page`/`Slice` imports).
   - **High-Growth Repositories Requiring Bounded Queries in Phase 16.4:**
     - `HistoricalCandleRepository` (large candle windows)
     - `BacktestTradeRepository`, `BacktestEquitySnapshotRepository`
     - `PortfolioTransactionRepository`, `TradeTransactionRepository`, `PaperTransactionRepository`, `PortfolioSnapshotRepository`, `DailyPnlRepository`
     - `OrderFillRepository`, `ExecutionEventRepository`, `PositionEventRepository`
     - `RiskEventRepository`, `MarginSnapshotRepository`, `ExposureSnapshotRepository`, `LeverageHistoryRepository`
     - `NotificationRepository`, `AuditLogRepository`, `SecurityEventRepository`, `SystemEventRepository`, `ServiceHealthEventRepository`, `OutboxEventRepository`

3. **Potential N+1 Query Paths During Phase 16.4 Joins:**
   - Because all `ManyToOne` / `OneToOne` links are `FetchType.LAZY` and `open-in-view=false`, Phase 16.4 services fetching detail views (e.g., `notifications` -> `notificationTemplate`/`riskEvent`, `orders` -> `instrument`/`exchangeContractSpec`, `positions` -> `protective_stops`) should introduce focused `@EntityGraph` or JPQL `JOIN FETCH` repository methods as services require them rather than switching entity associations to `EAGER`.

4. **Cross-Ledger & Multi-Table ACID Service Responsibilities (Design Preserved):**
   - Option A independent reversals (`portfolio_transactions`, `trade_transactions`, `paper_transactions`) require single `@Transactional` boundaries locking rows deterministically (`portfolio_transactions` -> `trade_transactions` -> `paper_transactions` by `id ASC` when coordinated) and updating derived projections (`portfolio_balances`, `daily_pnl`, `monthly_pnl`, `audit_logs`, `outbox_events`) together.
