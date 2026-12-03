# ALGOFORGE — PHASE 16.4.2.1
## TRANSACTION, LOCKING & FINANCIAL SAFETY CONVENTIONS

**Applies To:** All future business services under `com.algoforge.service.*` (`Phase 16.4.2+` and `Phase 17+`).

---

## 1. Core `@Transactional` Rules (No Generic Opaque Wrappers)

Generic helper templates or abstract base service wrappers that conceal commit/rollback scope are **forbidden**. Every service entry method must declare standard Spring transaction boundaries explicitly:

1. **Read-Only Queries:**
   - Service query methods use `@Transactional(readOnly = true)` so Hibernate skips dirty-checking overhead and clearly signals non-mutating intent.
   - `spring.jpa.open-in-view` remains `false`; DTOs must be mapped completely inside the `@Transactional(readOnly = true)` boundary (using `MappingSupport.requireInitialized` / `mapIfInitialized` if parent associations are needed via `@EntityGraph` / DTO queries).
2. **Write & Multi-Step Atomic Operations:**
   - Financial posting, balance updates, order state changes, risk halts, and strategy locks use explicit read-write `@Transactional` (runtime exception rollback semantics including `AlgoForgeServiceException` subclasses).
   - Multi-table ledger + balance + outbox writes must execute within a single atomic transaction (`F-04`: `portfolio_balances.last_reconciled_tx_id` and polymorphic ledger references updated alongside ledger row insertion).

---

## 2. Pessimistic & Optimistic Locking Conventions (`F-01`, `F-10`)

1. **Active Transaction Prerequisite:** All repository `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`*ForUpdate`) queries and `OutboxEventRepository.claimPendingBatchForUpdateSkipLocked(int)` **must** execute inside an active `@Transactional` boundary under InnoDB `REPEATABLE_READ`.
2. **Mandatory Cross-Table Lock Order:** When locking across multiple tables inside a single transaction, always acquire locks in strict canonical ascending order to eliminate deadlocks:
   1. `orders` / `paper_orders` (`OrderRepository` / `PaperOrderRepository`)
   2. `positions` / `paper_positions` (`PositionRepository` / `PaperPositionRepository`)
   3. `portfolio_transactions` (`PortfolioTransactionRepository.findByIdForUpdate` / `findAllByIdInForUpdateOrderByIdAsc`)
   4. `trade_transactions` (`TradeTransactionRepository.findByIdForUpdate` / `findAllByIdInForUpdateOrderByIdAsc`)
   5. `paper_transactions` (`PaperTransactionRepository.findByIdForUpdate` / `findAllByIdInForUpdateOrderByIdAsc`)
   6. `portfolio_balances` (`PortfolioBalanceRepository.findByPortfolioIdAndCurrencyForUpdate` or deterministic `findByPortfolioIdForUpdateOrderByCurrencyAsc`)
   7. `outbox_events` (`OutboxEventRepository`)
3. **Intra-Table Batch Order:** Multi-row ledger locks must always use `findAllByIdInForUpdateOrderByIdAsc` (ascending PK order).
4. **Optimistic + Pessimistic Defense-in-Depth:** Retain `@Version` on `OrderEntity`, `PaperOrderEntity`, `PaperPositionEntity`, `PortfolioBalanceEntity`, `PositionEntity`, and `RiskConfigurationEntity`. Any stale version conflict translates cleanly via [GlobalExceptionHandler.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/common/api/GlobalExceptionHandler.java) to HTTP `409 CONCURRENCY_CONFLICT`.

---

## 3. Exchange Network Isolation & `UNKNOWN` Order Safety

1. **No Network I/O Inside DB Transactions:** Services must **never** perform Delta India REST/WebSocket HTTP calls, DNS lookups, or external I/O while holding a database connection or `@Transactional` row lock. Instead:
   - Step A (`@Transactional` #1): Persist intent / reserve margin / record `SUBMITTING` order state + write outbox row -> commit and release DB locks.
   - Step B (Outside transaction): Perform external exchange REST call.
   - Step C (`@Transactional` #2): Record terminal confirmation, fill, or `UNKNOWN` reconciliation record via locked `findByIdForUpdate`.
2. **Zero Blind Retries on `UNKNOWN` Exchange Orders:** If an exchange order call times out, disconnects, or returns ambiguous status, services must transition/persist the order in `UNKNOWN` state and enqueue/record an `OrderReconciliationRecordEntity` check (enforced by V8 `chk_ord_unknown_recon`) — never blind-retry order submission.

---

## 4. Append-Only Ledger & Deletion Safety

1. **Append-Only Preservation:** `portfolio_transactions`, `trade_transactions`, `paper_transactions`, and `audit_logs` are protected at the MySQL layer by V11 `BEFORE UPDATE` / `BEFORE DELETE` triggers (`DEFINER = algoforge_migrator@127.0.0.1`). Corrections must append `CORRECTION_REVERSAL` rows after locking the original row via `*ForUpdate` and checking `existsByReversalOfTx_Id`.
2. **Secondary Immutable Entities (`F-06`):** `SecurityEventEntity`, `ConfigurationChangeLogEntity`, `StrategyDeploymentAuditEntity`, `OrderFillEntity`, `FeeRecordEntity`, `FundingRecordEntity`, `RealizedPnlRecordEntity`, `ValidationEvidenceEntity`, and `ValidationApprovalEntity` use `updatable = false`; services must never issue native or JPQL updates against them.
3. **Zero Repository `@Modifying` Mutations & Zero Financial Cascade Deletes:** Verified by [TransactionConventionTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/TransactionConventionTest.java) across all `94` repository interfaces and core financial entities.
4. **Pagination Discipline (`OBS-02`):** Services must strictly use bounded `Page<T>`, `Slice<T>`, or keyset cursor repository queries (`0` calls to `@Deprecated(since = "16.4.1.2")` unpaged readers) and must cap retry counters below signed `Byte` (`127`) / `Short` (`32,767`) limits (`F-05`).
