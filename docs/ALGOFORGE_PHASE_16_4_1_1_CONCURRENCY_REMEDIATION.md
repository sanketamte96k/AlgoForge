# ALGOFORGE — PHASE 16.4.1.1
# PERSISTENCE AUDIT REMEDIATION — CONCURRENCY & LOCKING

**Date:** 2026-11-30  
**Scope:** Finding `F-01` (Pessimistic Locking Contracts Across Critical Repositories) and Related Finding `F-10` (Transactional Outbox `FOR UPDATE SKIP LOCKED` Claiming) from [ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md)  
**Verdict:** **COMPLETED** — `9` target repositories hardened with `@Lock(LockModeType.PESSIMISTIC_WRITE)` / `FOR UPDATE SKIP LOCKED` contracts; `60 / 60` offline tests passing (`0` failures, `0` errors, `0` skipped); zero writes or schema modifications applied to `algoforge_dev`.

---

## 1. Objective & Scope Boundary

Phase 16.3.3 identified **F-01** (*MEDIUM*: missing `@Lock(LockModeType.PESSIMISTIC_WRITE)` repository contracts across financial ledgers, balances, live execution, and paper execution) and **F-10** (*INFORMATIONAL*: `outbox_events` has no `@Version` column and requires MySQL 8.0 `FOR UPDATE SKIP LOCKED` for multi-worker publishing).

Phase 16.4.1.1 implements **only** the repository-level concurrency and locking contracts plus focused verification tests:
- **In scope:** Pessimistic row-locking queries, duplicate-reversal existence guards (`existsByReversalOfTx_Id`), deterministic lock ordering helpers, MySQL 8.0 `FOR UPDATE SKIP LOCKED` native batch claim on `OutboxEventRepository`, read-only verification against `algoforge_dev`, and multi-threaded concurrency/lock-contention tests against an ephemeral isolated MySQL `8.0.46` instance.
- **Explicitly deferred (out of scope):** Non-locking pagination remediation (`F-02`), DB user privilege splitting (`F-03`), business/application services, reconciliation workers, outbox publisher daemons, and REST controllers.
- **Untouched invariants:** `V1`–`V11` Flyway SQL scripts, `algoforge_dev` schema and `0`-row clean state, `.env`, [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml) (`ddl-auto: none`, `clean-disabled: true`, `DELTA_EXCHANGE_ENABLED=false`), and frontend code.

---

## 2. Repository Hardening Summary (9 Repositories)

| # | Repository | Table & Version Lock Status | Concurrency / Locking Remediation Applied | File Link |
|---|---|---|---|---|
| 1 | `PortfolioTransactionRepository` | `portfolio_transactions` (append-only, no `@Version`) | Added `existsByReversalOfTx_Id`, `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc` | [PortfolioTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioTransactionRepository.java) |
| 2 | `TradeTransactionRepository` | `trade_transactions` (append-only, no `@Version`) | Added `existsByReversalOfTx_Id`, `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc` | [TradeTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/TradeTransactionRepository.java) |
| 3 | `PaperTransactionRepository` | `paper_transactions` (append-only, no `@Version`) | Added `existsByReversalOfTx_Id`, `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc` | [PaperTransactionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperTransactionRepository.java) |
| 4 | `PortfolioBalanceRepository` | `portfolio_balances` (mutable, retains `@Version`) | Added `findByIdForUpdate`, `findByPortfolioIdAndCurrencyForUpdate`, `findByPortfolioIdForUpdateOrderByCurrencyAsc` | [PortfolioBalanceRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PortfolioBalanceRepository.java) |
| 5 | `OrderRepository` | `orders` (mutable, retains `@Version`) | Added `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findByClientOrderIdForUpdate`, `findByIdempotencyKeyForUpdate`, bounded `findByStatusForUpdate(..., Pageable)` | [OrderRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OrderRepository.java) |
| 6 | `PositionRepository` | `positions` (mutable, retains `@Version`) | Added `findByIdForUpdate`, `findByExternalUuidForUpdate`, bounded `findByStatusAndExchangeAccountIdAndInstrumentIdForUpdate(..., Pageable)` | [PositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PositionRepository.java) |
| 7 | `PaperOrderRepository` | `paper_orders` (mutable, retains `@Version`) | Added `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findByClientOrderIdForUpdate`, `findByIdempotencyKeyForUpdate` | [PaperOrderRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperOrderRepository.java) |
| 8 | `PaperPositionRepository` | `paper_positions` (mutable, retains `@Version`) | Added `findByIdForUpdate`, `findByExternalUuidForUpdate`, bounded `findByStatusAndInstrumentIdAndPortfolioIdForUpdate(..., Pageable)` | [PaperPositionRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/PaperPositionRepository.java) |
| 9 | `OutboxEventRepository` | `outbox_events` (mutable, no `@Version`) | Added `findByIdForUpdate`, `findByIdempotencyKeyForUpdate`, and native `claimPendingBatchForUpdateSkipLocked(@Param("limit") int limit)` with `FORCE INDEX (idx_outbox_pending)` + `FOR UPDATE SKIP LOCKED` | [OutboxEventRepository.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OutboxEventRepository.java) |

---

## 3. Architectural & Production-Behavior Findings Observed

1. **Outbox `FORCE INDEX (idx_outbox_pending)` Prevention of Low-Volume Table-Scan Over-Locking**  
   During concurrent `SKIP LOCKED` verification on a 10-row pending outbox batch (`limit = 4`), MySQL 8.0's optimizer initially avoided `idx_outbox_pending (publish_status, created_at_utc)` in favor of a full table scan + filesort when 100% of rows in a small queue were `PENDING`, which locked all 10 rows during the sort phase before applying `LIMIT 4` and left Worker 2 with `0` rows instead of `4`. Adding `FORCE INDEX (idx_outbox_pending)` to [OutboxEventRepository.claimPendingBatchForUpdateSkipLocked](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OutboxEventRepository.java#L25-L36) guarantees InnoDB scans strictly in `(created_at_utc, id)` index order, locking only the `LIMIT` slice and returning strictly disjoint batches across concurrent workers (`batch1 = 4`, `batch2 = 4`, `batch3 = 2`, intersection empty).

2. **Reversal Serialization Protocol (Layering Over Unique Keys & V11 Triggers)**  
   Locking the target transaction row via `findByIdForUpdate` / `findByExternalUuidForUpdate` and checking `existsByReversalOfTx_Id` inside the same transaction serializes concurrent reversal workers cleanly so duplicate requests abort in application logic before touching the append-only unique constraint (`uq_ptran_reversal_of` / `uq_tt_reversal_of` / `uq_ptx_reversal_of`) or V11 reversal validation triggers (`trg_ptran_before_insert_reversal`, `trg_tt_before_insert_reversal`, `trg_ptx_before_insert_reversal`). Direct constraint bypass attempts remain blocked at the database layer.

3. **Schema Collation Alignment (`utf8mb4_0900_ai_ci`) & JVM Default Timezone Observation**  
   - V11 reversal triggers declare `VARCHAR(32)` local variables checked against `ENUM` columns on `utf8mb4_0900_ai_ci` tables; any fresh schema initialization must use `CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci` (matching `algoforge_dev`) to avoid `Illegal mix of collations` errors.
   - `risk_configurations` enforces `chk_rc_ist_cutoff CHECK (trading_day_timezone = 'Asia/Kolkata' AND daily_cutoff_local_time = '00:00:00')`. Because [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml) sets `connectionTimeZone=UTC` and `hibernate.jdbc.time_zone=UTC`, running the JVM under a non-UTC default timezone shifts `LocalTime.MIDNIGHT` during JDBC binding unless JVM default timezone is UTC (as ensured in the test fixture bootstrap). Noted for Phase 16.4/application bootstrap verification without altering production code in this phase.

4. **Safe Preservation of Existing Read Methods & Optimistic Locking (`@Version`)**  
   All existing repository read methods and entity `@Version` fields (`PortfolioBalanceEntity`, `OrderEntity`, `PositionEntity`, `PaperOrderEntity`, `PaperPositionEntity`) were preserved unchanged, providing defense-in-depth between pessimistic single-transaction critical sections and optimistic stale-entity detection (`ObjectOptimisticLockingFailureException`).

---

## 4. Phase 16.4 Service Adoption Rules & Deadlock Prevention

When Phase 16.4 services consume these repositories:
1. **Deterministic Cross-Table Lock Order:** Always acquire locks in the order defined by [ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md) (§8):  
   `orders` / `paper_orders` -> `positions` / `paper_positions` -> `portfolio_transactions` -> `trade_transactions` -> `paper_transactions` -> `portfolio_balances` (ordered by `currency ASC, id ASC`) -> `outbox_events`.
2. **Deterministic Multi-Row Order Within a Table:** Use `findAllByIdInForUpdateOrderByIdAsc` (ascending PK order) and `findByPortfolioIdForUpdateOrderByCurrencyAsc` when locking multiple rows in the same table.
3. **Transaction Boundary Requirement:** All `*ForUpdate` and `claimPendingBatchForUpdateSkipLocked` methods MUST execute inside an active `@Transactional` boundary (`REPEATABLE_READ` on InnoDB `8.0.46`) and NEVER hold row locks across network I/O or external Delta Exchange calls.
