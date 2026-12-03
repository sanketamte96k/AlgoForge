# ALGOFORGE — PHASE 16.4.2.8 ORDER & FILL INTEGRITY AUDIT

**Phase:** 16.4.2.8
**Components Audited:** `PaperOrderService`, `PaperFillService`, `PaperTradingReconciliationService`
**Audit Verdict:** PASS

---

## 1. Order Lifecycle & State Machine Integrity

`PaperTradingSupport.validateOrderTransition` enforces an explicit transition graph:
- `CREATED -> SUBMITTED | CANCELLED | REJECTED`
- `SUBMITTED -> ACKNOWLEDGED | PARTIALLY_FILLED | FILLED | REJECTED | CANCELLED | EXPIRED`
- `ACKNOWLEDGED -> PARTIALLY_FILLED | FILLED | REJECTED | CANCELLED | EXPIRED`
- `PARTIALLY_FILLED -> PARTIALLY_FILLED | FILLED | CANCELLED | EXPIRED`
- Terminal states (`FILLED`, `REJECTED`, `CANCELLED`, `EXPIRED`) permit zero outgoing transitions (`422 INVALID_ORDER_STATE_TRANSITION`).

## 2. Fill Atomicity, Sequencing & Idempotency

1. **Canonical Pessimistic Lock Order:** `PaperFillService.applySimulatedFill` acquires `PESSIMISTIC_WRITE` locks in strict order: `portfolios` -> `paper_trading_sessions` -> `paper_orders` -> `outbox_events`, preventing lock-inversion deadlocks across concurrent threads.
2. **Idempotency Without Schema DDL Edits:** Because `V7` `paper_order_fills` has `(paper_order_id, fill_sequence)` uniqueness (`uq_pof_order_seq`) without a fill-level `idempotency_key` column, `PaperFillService` writes a transactional `OutboxEventEntity` (`aggregateType="PAPER_FILL_IDEMPOTENCY"`, key `"paper-fill:" + order.id + ":" + fillIdempotencyKey`) inside the same `@Transactional` boundary.
   - Replaying the exact request returns the original `PaperOrderFillResponse` without writing additional fill, fee, or ledger rows.
   - Reusing the key with different `fillQty` or `fillPrice` throws `409 Conflict` (`DUPLICATE_FILL_IDEMPOTENCY`).
3. **Quantity & Sequence Invariants:**
   - Enforces `fillQty > 0` and `fillQty <= order.remainingQuantity`, else `422 FILL_QUANTITY_EXCEEDS_REMAINING`.
   - Enforces `fill_sequence <= Short.MAX_VALUE` (`32767`, matching `F-05` `SMALLINT UNSIGNED`).
   - Guarantees `filledQuantity + remainingQuantity == quantity` and weighted average `simulatedAvgFillPrice` across sequential fills.
4. **Concurrency Proof:** Under two competing threads executing `POST /api/v1/paper/orders/{uuid}/simulate` simultaneously with distinct idempotency keys (`CountDownLatch`), `PESSIMISTIC_WRITE` serialization produced exactly one `200 OK` fill and one clean `422` rejection (`ORDER_IN_TERMINAL_STATE`) with zero overfill (`1` row in `paper_order_fills`).

## 3. Ambiguous / `UNKNOWN` & Interrupted Recovery

- `markOrderAmbiguousUnknown` flags any open order with `outbox_events` recovery key `"paper-unknown:" + order.id` (`PENDING`) and blocks further simulation or retries (`422 UNKNOWN_ORDER_REQUIRES_RECONCILIATION`).
- `PaperTradingReconciliationService.reconcilePortfolio` inspects orders vs summed fills, ambiguous `UNKNOWN` outbox markers, lingering `PENDING` risk reservations on terminal `ENTRY` orders, position `netPnlCumulative`, and `paper_transactions` vs `portfolio_transactions` inside an explicit read-only `TransactionTemplate` (never silently mutating ledger balances).
- `resolveAmbiguousOrder` reconstructs `filledQuantity`, `remainingQuantity`, `simulatedAvgFillPrice`, and terminal/partial status strictly from persisted `paper_order_fills` rows, releases any pending reservation if `ENTRY` reconciled to `FILLED`, and marks the recovery marker `PUBLISHED`.
- Failed or overfill `applySimulatedFill` attempts roll back inside the `@Transactional` boundary leaving zero partial `paper_order_fills`, `fee_records`, or ledger rows.
