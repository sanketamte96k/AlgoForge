# AlgoForge — Phase 16.4.2.7: Concurrency, Reservation & Exposure Audit

## 1. Canonical Locking & Concurrent Entry Serialization

Inside `PortfolioRiskManager.evaluateEntry`:
1. Acquires `@Lock(LockModeType.PESSIMISTIC_WRITE)` locks in strict canonical order:
   `portfolios` (`findByExternalUuidForUpdate`) -> `portfolio_balances` (`findByPortfolioIdAndCurrencyForUpdate`) -> `outbox_events` idempotency check (`findByIdempotencyKeyForUpdate`).
2. Never holds database locks over network/exchange calls (`Delta India` disabled; zero external calls).
3. Computes live exposure + existing active `PENDING` reservations inside the locked critical section before evaluating capacity.
4. Verified under `4`-thread concurrent contention where each thread requested `25%` (`$2,500`) single-instrument `BTCUSD` risk against the `40%` single-instrument ceiling: strictly `1` thread was allowed and `3` were conservatively rejected on `SINGLE_INSTRUMENT_CAP_EXCEEDED`.

---

## 2. Schema-Grounded Reservation Design & Limitations (`F-05` Guarded)

- **Existing Schema Reality**: `V1`–`V11` does not include a standalone `risk_reservations` table, and Phase `16.4.2.7` prohibits schema modifications.
- **Chosen Pattern**: Reuses `outbox_events` (`aggregate_type = 'RISK_RESERVATION'`, `event_type = 'RISK_ENTRY_RESERVED'`, `idempotency_key = 'risk-res:<portfolioId>:<key>'` backed by `uq_outbox_idempotency_key`):
  - Active reservation state: `publish_status = 'PENDING'` with explicit `expiresAtUtc` TTL (`300s`).
  - Explicit release state: `PortfolioRiskManager.releaseReservation` transitions `publish_status` to `'PUBLISHED'` with `published_at_utc` and an audit entry (`RISK_RESERVATION_RELEASED`).
  - Duplicate prevention: `findByIdempotencyKeyForUpdate` + unique constraint rejects duplicate keys cleanly (`409 DUPLICATE_RISK_RESERVATION`).
- **Condition Carry-Forward**: Any future generic outbox dispatcher calling `claimPendingBatchForUpdateSkipLocked` must filter `aggregate_type <> 'RISK_RESERVATION'` (or migrate reservations into a dedicated `risk_reservations` table when DDL changes are approved).
- **`F-05` Bounded Retry Counter**: `RiskCalculationSupport.incrementRetryCountSafely` enforces the signed `Byte` ceiling (`127`) on `OutboxEventEntity.retryCount` (`TINYINT UNSIGNED`), preventing overflow (`RETRY_LIMIT_EXCEEDED`).

---

## 3. Scope Isolation, Exposure Aggregation & Unsupported Correlation

- **Paper/Live Separation**: `AccountScope.PAPER` aggregates exclusively from `paper_positions` (`PositionStatus.OPEN`) and requires `PAPER_TRADE_EXECUTE`; `AccountScope.LIVE` aggregates from `positions` (`LivePositionStatus.OPEN`, multiplying `openQuantity * currentMarkPrice * contractMultiplier`) and requires `LIVE_EXECUTION_CONTROL`. Both paths deduplicate positions by primary key across paged scans.
- **Correlation Capability Status (`NOT_IMPLEMENTED`)**: Multi-asset correlation-adjusted exposure is explicitly returned as `correlationCapabilityStatus = "NOT_IMPLEMENTED"` with diagnostic explanation. No synthetic correlation coefficients or artificial correlation risk scores are generated.
