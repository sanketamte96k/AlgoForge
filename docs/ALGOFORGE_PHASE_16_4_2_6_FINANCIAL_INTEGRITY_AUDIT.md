# AlgoForge — Phase 16.4.2.6: Financial Integrity Audit

## 1. Ledger-Derived Balances & `F-04` Cursor Atomic Maintenance

- **Authoritative Ledger Table**: `portfolio_transactions` is the sole financial source of truth for cash, locked margin, and cumulative realized net P&L per `(portfolio_id, settlement_currency)`.
- **Cached Projection (`portfolio_balances`)**: Maintained inside the same `@Transactional` boundary under canonical lock acquisition order (`portfolios -> portfolio_balances -> portfolio_transactions`) using `@Lock(LockModeType.PESSIMISTIC_WRITE)`.
- **`F-04` Reconciliation Cursor (`last_reconciled_tx_id`)**: Every forward ledger entry and every `CORRECTION_REVERSAL` atomically sets `portfolio_balances.last_reconciled_tx_id` to the newly persisted `portfolio_transactions.id` only after `saveAndFlush`. Concurrent deposits serialized cleanly under `6`-thread parallel load with zero lost updates or cursor drift.
- **No Unbounded Loads**: Ledger verification and balance derivation stream strictly via indexed `Slice` batches (`200` rows per batch, `id > afterId ORDER BY id ASC`).

---

## 2. Option A Compensating Reversals & V11 Append-Only Enforcement

Consistent with [ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md) and [V11__triggers_and_immutability.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V11__triggers_and_immutability.sql):

1. **Trigger Immutability**: Live MySQL `BEFORE UPDATE` and `BEFORE DELETE` triggers on `portfolio_transactions` reject direct mutation or deletion with `SQLSTATE 45000`. Tested end-to-end against `algoforge_app` (`CRUD`-only) in [PortfolioServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PortfolioServiceIntegrationTest.java).
2. **Compensating `CORRECTION_REVERSAL` Rules**:
   - Posted solely via `POST /api/v1/portfolios/transactions/{txUuid}/reverse` (`LEDGER_REVERSAL` required). Direct `CORRECTION_REVERSAL` submission to `POST /transactions` fails with `USE_REVERSAL_ENDPOINT`.
   - `reversal_of_tx_id` links to the original entry, `reversed_entry_type` captures the original entry type, `counts_toward_trading_pnl` preserves trading-P&L classification of the reversed entry, and amounts negate (`signed_amount_settlement`, `margin_delta_settlement`).
   - Chained reversal of a `CORRECTION_REVERSAL` is blocked (`CHAINED_REVERSAL_FORBIDDEN`).
   - Duplicate reversal of the same `originalTx` is blocked (`DUPLICATE_REVERSAL`, HTTP `409`).
   - Reversals that would violate non-negative `locked_margin` or `available_balance` are rejected before insert (`INVALID_MARGIN_STATE` / `INSUFFICIENT_AVAILABLE_BALANCE`).

---

## 3. Strict `PAPER` vs `LIVE` Scope Isolation

| Guard Layer | Enforcement Mechanism | Result on Violation |
| :--- | :--- | :--- |
| Schema Check (`V6`) | `chk_port_scope_account`: `(account_scope='PAPER' AND exchange_account_id IS NULL) OR (account_scope='LIVE' AND exchange_account_id IS NOT NULL)` | Rejected cleanly at service layer (`CROSS_SCOPE_EXCHANGE_ACCOUNT_FORBIDDEN` / `EXCHANGE_ACCOUNT_REQUIRED_FOR_LIVE`) and DB `CHECK` fallback |
| Service Mutation Scope | `PortfolioAccountingSupport.enforceScope(portfolio, expectedScope)` across ledger & position exposure APIs | `422 CROSS_SCOPE_MUTATION_FORBIDDEN` |
| Polymorphic Reference Check | `VALID_PAPER_REF_TYPES` vs `VALID_LIVE_REF_TYPES` in `PortfolioAccountingSupport.validateReferenceIntegrity` | `422 CROSS_SCOPE_REFERENCE_FORBIDDEN` (e.g., `ORDER` rejected on `PAPER`, `PAPER_POSITION` rejected on `LIVE`) |
| Position Read Source | `AccountScope.PAPER` queries `paper_positions`; `AccountScope.LIVE` queries `positions` | Physically separate tables & read-side mappers |

---

## 4. Non-Mutating Reconciliation Behaviour

`PortfolioReconciliationService.reconcilePortfolio` performs a strictly read-only comparison between cached `portfolio_balances` and freshly streamed `portfolio_transactions` totals (`cashBalance`, `lockedMargin`, `availableBalance`, `realizedNetPnl`, `totalEquity`, and `last_reconciled_tx_id`).
- When balanced: `balanced=true`, `cursorSynced=true`, zero balance modification, records `RECONCILIATION_EXECUTED`.
- When tampered/drifted (verified via SQL `UPDATE` injection in integration testing): returns `balanced=false`, exact discrepancy magnitudes (`cashDiscrepancy = 123.45000000`), diagnostic `discrepancyNotes`, and `RECONCILIATION_DISCREPANCY_DETECTED` audit log while leaving `portfolio_balances` untouched for explicit administrative investigation / compensating reversal.
