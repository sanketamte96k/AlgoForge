# ALGOFORGE — PHASE 16.2.4
# FINAL REVERSAL CONSISTENCY CLARIFICATION REPORT

**Scope:** Documentation-only final consistency resolution across `ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md`, `ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md`, and `ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md`. Zero SQL migrations, zero Java/Python code, zero frontend changes, zero database mutations, and zero Delta Exchange connectivity.

---

## 1. Chosen Reversal Model & Rationale

**Chosen Model:** **Option A — Independent Ledger Reversals**

All three transaction ledgers (`#47 paper_transactions`, `#56 trade_transactions`, and `#63 portfolio_transactions`) already carry `CORRECTION_REVERSAL` in their type enums, self-referencing `reversal_of_tx_id` foreign keys, and `UNIQUE(reversal_of_tx_id)` uniqueness guarantees. Option A aligns all three ledgers consistently while preserving the full `94`-table and `215`-FK architecture without silent cross-ledger side effects:
- Each ledger supports independent `CORRECTION_REVERSAL` entries solely for its own rows using category-aware discriminators (`reversed_tx_type`, `reversed_tx_category`, `reversed_entry_type`).
- Reversing a row in `portfolio_transactions` **never silently or implicitly reverses** a row in `trade_transactions` or `paper_transactions` (and vice versa). When an operational incident spans both an execution/paper sub-ledger and `portfolio_transactions`, the Java `@Transactional` ledger correction service explicitly inserts coordinated, separately referenced `CORRECTION_REVERSAL` rows in each affected ledger sharing the same `correlation_id` and `audit_logs` trace. Portfolio-only events (`DEPOSIT`, `WITHDRAWAL`, `MARGIN_LOCK`, `MARGIN_RELEASE`) reverse solely within `portfolio_transactions`.

---

## 2. Per-Ledger Reversal Capability Matrix

| Attribute | `#47 paper_transactions` | `#56 trade_transactions` | `#63 portfolio_transactions` |
|---|---|---|---|
| **`CORRECTION_REVERSAL` Supported?** | **Yes** (Option A) | **Yes** (Option A) | **Yes** (Option A) |
| **Reversible Original Types** | `REALIZED_GROSS_PNL`, `FEE`, `FUNDING`, `VIRTUAL_SEED` | `REALIZED_GROSS_PNL`, `TRADING_FEE`, `FUNDING_PAYMENT` | `DEPOSIT`, `WITHDRAWAL`, `REALIZED_GROSS_PNL`, `FEE`, `FUNDING`, `MARGIN_LOCK`, `MARGIN_RELEASE` |
| **Original Reference Column** | `reversal_of_tx_id -> paper_transactions.id` + `reversed_tx_type` | `reversal_of_tx_id -> trade_transactions.id` + `reversed_tx_category` | `reversal_of_tx_id -> portfolio_transactions.id` + `reversed_entry_type` |
| **Duplicate / Chained Reversal Prevention** | `UNIQUE(reversal_of_tx_id)` + trigger/app guard (`orig.tx_type <> 'CORRECTION_REVERSAL'`) | `UNIQUE(reversal_of_tx_id)` + trigger/app guard (`orig.tx_category <> 'CORRECTION_REVERSAL'`) | `UNIQUE(reversal_of_tx_id)` + trigger/app guard (`orig.entry_type <> 'CORRECTION_REVERSAL'`) |
| **Cash Dimension Affected?** | Yes (`signed_amount_settlement = -orig.signed_amount_settlement`) | Yes (`signed_amount = -orig.signed_amount`) | Yes for `DEPOSIT`/`WITHDRAWAL`/`REALIZED_GROSS_PNL`/`FEE`/`FUNDING`; **No (`0`)** for `MARGIN_LOCK`/`MARGIN_RELEASE` |
| **Margin Dimension Affected?** | **No** (no margin columns; paper margin lives in `portfolio_transactions` / snapshots) | **No** (no margin columns) | **Yes** (`-orig.margin_delta_settlement`) for `MARGIN_LOCK`/`MARGIN_RELEASE` only; **No (`0`)** for cash/P&L reversals |
| **Trading P&L Dimension Affected?** | `TRUE` for `REALIZED_GROSS_PNL`/`FEE`/`FUNDING`; `FALSE` for `VIRTUAL_SEED` | **Always Yes** (no capital/margin types exist) | `TRUE` for `REALIZED_GROSS_PNL`/`FEE`/`FUNDING`; **`FALSE`** for `DEPOSIT`/`WITHDRAWAL`/`MARGIN_LOCK`/`MARGIN_RELEASE` |

---

## 3. Row-Level `CHECK` vs. Cross-Row Trigger & App Enforcement

*(MySQL 8.0 `CHECK` constraints operate strictly on a single row and cannot query another row or reference `AUTO_INCREMENT` `id`.)*

| Ledger | Enforced by Row-Level SQL Constraints (`CHECK` / `UNIQUE` / `FK`) | Enforced by Cross-Row `BEFORE INSERT` Trigger + Java ACID Transaction |
|---|---|---|
| **`#47 paper_transactions`** | `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `FK(reversal_of_tx_id)`, `CHECK(VIRTUAL_SEED > 0)` on original seed, `CHECK` pairing `(tx_type='CORRECTION_REVERSAL', reversal_of_tx_id IS NOT NULL, reversed_tx_type IS NOT NULL)` (supporting `$0.00` reversals of `$0.00` trading/fee/funding originals), and binding `counts_toward_trading_pnl` to `reversed_tx_type` (`VIRTUAL_SEED` -> `FALSE`, trading entries -> `TRUE`). | Original row exists (`FK` + row lock); original not a `CORRECTION_REVERSAL`; not previously reversed; `reversed_tx_type = orig.tx_type`; matching `(portfolio_id, paper_trading_session_id, settlement_currency)`; `signed_amount_settlement = -orig.signed_amount_settlement`; original immutable (`SELECT, INSERT` privilege only); atomic balance & `audit_logs` commit. |
| **`#56 trade_transactions`** | `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `FK(reversal_of_tx_id)`, `CHECK` pairing `(tx_category='CORRECTION_REVERSAL', reversal_of_tx_id IS NOT NULL, reversed_tx_category IS NOT NULL)` (supporting `$0.00` reversals of `$0.00` execution/fee/funding originals). | Original row exists; original not a `CORRECTION_REVERSAL`; not previously reversed; `reversed_tx_category = orig.tx_category`; matching `(portfolio_id, trading_session_id, currency)`; `signed_amount = -orig.signed_amount`; original immutable; atomic sub-ledger + `audit_logs` commit (explicit coordinated reversal in `portfolio_transactions` if multi-ledger incident). |
| **`#63 portfolio_transactions`** | Preserved 8-value `entry_type` ENUM, `reversed_entry_type`, `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `FK(reversal_of_tx_id)`, non-zero checks on original `DEPOSIT`/`WITHDRAWAL`/`MARGIN_*`, single-row `CHECK` enforcing exact category-aligned cash vs. margin dimensions and `counts_toward_trading_pnl` flags without blanket reversal nonzero bans. | All 8 protections: (1) original exists; (2) original not `CORRECTION_REVERSAL`; (3) original not already reversed; (4) `reversed_entry_type = orig.entry_type`; (5) portfolio, `settlement_currency`, and account scope match; (6) cash (`-orig.signed_amount_settlement`) and margin (`-orig.margin_delta_settlement`) exact opposites; (7) original row immutable; (8) atomic commit with `portfolio_balances`, `daily_pnl` / `monthly_pnl`, and `audit_logs`. |

---

## 4. Self-Reference Prevention Disposition

Removed unsupported `CHECK(...)` and numeric primary-key ordering assumptions from `DATA_DICTIONARY.md` and `INDEXING_AND_INTEGRITY.md` (`MySQL 8.0` `CHECK` constraints cannot reference `AUTO_INCREMENT` `id`, and numeric ID ordering is never relied upon as a correctness guarantee). Across `paper_transactions`, `trade_transactions`, and `portfolio_transactions`, callers cannot supply ledger primary keys; `id` is generated internally by MySQL `AUTO_INCREMENT`, so the application does not know the new reversal row's `id` before insertion and does not compare `reversal_of_tx_id` against it prior to insert. Instead, the Java `@Transactional` reversal service accepts the original transaction ID, loads and locks that row via `SELECT ... FOR UPDATE`, verifies it exists, is not a `CORRECTION_REVERSAL`, and has not already been reversed, and inserts the reversal row without assigning its primary key—while primary-key uniqueness, the self-referencing foreign key, `UNIQUE(reversal_of_tx_id)`, `BEFORE INSERT` trigger validation, original-row immutability, and transactional locking provide the database safeguards.

---

## 5. Cross-Document Audit Results & Counts

Re-ran `audit_phase_16_2.mjs` across the three active specification files (`DATABASE_DESIGN.md`, `ER_DIAGRAM.md`, `DATA_DICTIONARY.md`, `INDEXING_AND_INTEGRITY.md`, `OPEN_DECISIONS.md`):
- **Proposed Tables:** **`94`** unique tables across Domains A–K (unchanged).
- **Foreign Key References:** **`215`** foreign keys (`0` broken or dangling references, unchanged).
- **Monetary Precision:** `0` occurrences of `FLOAT` or `DOUBLE`.
- **Obsolete Reversal / Constraint Patterns Found:** `0` (`CHECK(reversal_of_tx_id <> id)`, `orig.id <> NEW.id`, and ambiguous legacy naming removed across all active design files).
- **Locked Phase 16.1 & Phase 17 Gate Compliance:** All 6 Phase 16.1 baselines, `00:00:00 Asia/Kolkata` daily boundary, unpartitioned FK-enforced `audit_logs`, established balance/P&L formulas, and Phase 17 `exchange_contract_specs.spec_verified = FALSE` gate remain intact.
- **Implementation & Database Compliance:** Zero SQL migrations, zero Java/Python code, zero frontend changes, zero database mutations, and zero Delta Exchange connectivity.
- **Remaining Open Issues:** None within Phase 16.2 (`PHASE 17` live contract parameter verification remains gated as designed).
