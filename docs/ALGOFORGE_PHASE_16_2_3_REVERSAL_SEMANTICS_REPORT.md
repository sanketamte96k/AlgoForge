# ALGOFORGE — PHASE 16.2.3
# FINAL CORRECTION REVERSAL SEMANTICS & AUDIT REPORT

**Scope:** Documentation-only resolution of `portfolio_transactions` correction-reversal semantics across `ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md`, `ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md`, and `ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md`. Zero SQL migrations, zero Java/Python code, zero frontend changes, zero database mutations, and zero Delta Exchange connectivity.

---

## 1. Root Inconsistency Identified & Resolved

In Phase 16.2.2, `#63 portfolio_transactions` enforced:
- `CHECK((entry_type IN ('MARGIN_LOCK','MARGIN_RELEASE') AND signed_amount_settlement = 0 AND margin_delta_settlement <> 0) OR (entry_type NOT IN ('MARGIN_LOCK','MARGIN_RELEASE') AND margin_delta_settlement = 0))`
- `CHECK(reversal_of_tx_id <> id)`

That caused two concrete SQL/accounting issues:
1. A `CORRECTION_REVERSAL` row reversing a `MARGIN_LOCK` or `MARGIN_RELEASE` needed `margin_delta_settlement <> 0` and `signed_amount_settlement = 0`, which violated the `entry_type NOT IN ('MARGIN_LOCK','MARGIN_RELEASE') AND margin_delta_settlement = 0` branch.
2. MySQL 8.0 forbids referencing an `AUTO_INCREMENT` column (`id`) or querying another row inside a `CHECK` constraint (`ERROR 3814`).

**Resolution (Compatible With Existing `entry_type` Enum & All Formulas):**
- Retained the exact 8-value `entry_type` ENUM (`'DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE','CORRECTION_REVERSAL'`), `UNIQUE(reversal_of_tx_id)`, `94` tables, and `215` FKs.
- Added `reversed_entry_type ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE') NULL` on `portfolio_transactions` (excluding `'CORRECTION_REVERSAL'`), paired with strict single-row `CHECK` constraints AND explicit `BEFORE INSERT` trigger + Java ACID enforcement for cross-row checks.

---

## 2. Category-Aligned Reversal Rules & Enforcement Boundary

| Original `entry_type` | `CORRECTION_REVERSAL` `reversed_entry_type` | `signed_amount_settlement` | `margin_delta_settlement` | `counts_toward_trading_pnl` | Effect on Ledger & P&L |
|---|---|---|---|---|---|
| `DEPOSIT` / `WITHDRAWAL` | `'DEPOSIT'` / `'WITHDRAWAL'` | `-orig.signed_amount_settlement` (`<> 0`) | `0` | `FALSE` | Offsets cash & equity only; **never enters trading P&L**. |
| `REALIZED_GROSS_PNL` / `FEE` / `FUNDING` | `'REALIZED_GROSS_PNL'` / `'FEE'` / `'FUNDING'` | `-orig.signed_amount_settlement` (`<> 0`) | `0` | `TRUE` | Offsets cash, `realized_net_pnl_cumulative`, and `daily_pnl` / `monthly_pnl` on the adjustment IST date. |
| `MARGIN_LOCK` / `MARGIN_RELEASE` | `'MARGIN_LOCK'` / `'MARGIN_RELEASE'` | `0` | `-orig.margin_delta_settlement` (`<> 0`) | `FALSE` | Offsets `locked_margin` & `available_balance` only; **never alters `cash_balance`, `realized_net_pnl_cumulative`, or `total_equity_currency`**. |

### Database Row-Level `CHECK` vs. Cross-Row Trigger/App Validation

| Integrity Rule (#1–#10) | Enforcing Mechanism | Why / How |
|---|---|---|
| **Rule 1:** Reversal references exactly one original transaction | Row `CHECK` + `FK (reversal_of_tx_id -> portfolio_transactions.id ON DELETE RESTRICT)` | Row `CHECK` mandates `reversal_of_tx_id IS NOT NULL` & `reversed_entry_type IS NOT NULL` iff `entry_type = 'CORRECTION_REVERSAL'`. |
| **Rule 2:** Original transaction stays immutable | `algoforge_app_rw` lacks `UPDATE`/`DELETE` on `portfolio_transactions` | Append-only DB privilege model preserves original row forever. |
| **Rule 3:** No more than one reversal per transaction | `UNIQUE(reversal_of_tx_id)` | MySQL allows multiple `NULL`s and rejects any 2nd non-`NULL` `reversal_of_tx_id` (`SQLSTATE 23000`). |
| **Rule 4:** Same portfolio, currency & account scope | `BEFORE INSERT` DB trigger + Java `@Transactional` service | Cross-row check (`NEW.portfolio_id = orig.portfolio_id`, `NEW.settlement_currency = orig.settlement_currency`; `CHECK` cannot inspect `orig`). |
| **Rule 5 & 6:** Exact cash or margin negation | `BEFORE INSERT` trigger + Java tx | Trigger asserts `NEW.signed_amount_settlement = -orig.signed_amount_settlement` and `NEW.margin_delta_settlement = -orig.margin_delta_settlement`, and `orig.entry_type <> 'CORRECTION_REVERSAL'` + `orig.id <> NEW.id`. |
| **Rule 7, 8 & 9:** Single-dimension XOR & strict P&L isolation | Single-row `CHECK` constraints using `(entry_type, reversed_entry_type)` | Enforces `DEPOSIT`/`WITHDRAWAL`/`MARGIN_*` reversals keep `counts_toward_trading_pnl = FALSE`, `REALIZED_GROSS_PNL`/`FEE`/`FUNDING` reversals keep `counts_toward_trading_pnl = TRUE`, and cash/margin never mutate together on one row. |
| **Rule 10:** Balance & P&L formulas stay reconcilable | `SUM(signed_amount_settlement)`, `SUM(margin_delta_settlement)`, `SUM(signed_amount WHERE counts_toward_trading_pnl=TRUE)` | Reversals fold directly into the unmodified aggregate formulas cleanly. |

---

## 3. Worked Numerical Verification (`USDT` Settlement Ledger)

Starting clean open state (`Deposit +$10,000.00`, `Margin Lock +$2,000.00`, `Entry Fee -$36.00`, EOD Mark `UnrealizedGross = +$1,000.00`):  
`cash = $9,964.00`, `locked_margin = $2,000.00`, `available = $7,964.00`, `realized_net = -$36.00`, `total_equity = $10,964.00`.

Suppose three erroneous rows (`tx-101 DEPOSIT +$1,500.00`, `tx-102 FEE -$12.00`, `tx-103 MARGIN_LOCK +$500.00`) posted, shifting pre-reversal state to:  
`cash = $11,452.00`, `locked_margin = $2,500.00`, `available = $8,952.00`, `realized_net = -$48.00`, `unrealized_gross = +$1,000.00`, `total_equity = $12,452.00`.

| Step | Action | `counts_pnl` | `signed_amount` | `margin_delta` | `cash_balance` | `locked_margin` | `available_balance` | `realized_net_pnl_cumulative` | `total_equity_currency` | Verdict |
|---:|---|---|---:|---:|---:|---:|---:|---:|---:|---|
| 0 | Pre-reversal corrupted state (`tx-101..103`) | — | — | — | `11,452.00` | `2,500.00` | `8,952.00` | `-48.00` | `12,452.00` | Baseline |
| 1 | `tx-104`: Reverse `tx-101` (`DEPOSIT`) | `FALSE` | `-1,500.00` | `0.00` | `9,952.00` | `2,500.00` | `7,452.00` | **`-48.00`** | `10,952.00` | **PASS** (P&L untouched) |
| 2 | `tx-105`: Reverse `tx-102` (`FEE`) | `TRUE` | `+12.00` | `0.00` | `9,964.00` | `2,500.00` | `7,464.00` | **`-36.00`** | `10,964.00` | **PASS** (Fee & P&L restored) |
| 3 | `tx-106`: Reverse `tx-103` (`MARGIN_LOCK`) | `FALSE` | **`0.00`** | `-500.00` | **`9,964.00`** | `2,000.00` | `7,964.00` | **`-36.00`** | **`10,964.00`** | **PASS** (Cash/Equity untouched) |
| 4 | `tx-107`: 2nd reversal of `tx-102` | — | — | — | `9,964.00` | `2,000.00` | `7,964.00` | `-36.00` | `10,964.00` | **PASS** (`UNIQUE` rejects SQLSTATE `23000`) |

---

## 4. Modified Files & Final Consistency Audit

### Files Updated / Created
1. [ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md) (`#47 paper_transactions`, `#56 trade_transactions`, `#63 portfolio_transactions`)
2. [ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md) (§7.2, §7.1 worked reversal verification)
3. [ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md) (§5.4)
4. [ALGOFORGE_PHASE_16_2_3_REVERSAL_SEMANTICS_REPORT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_3_REVERSAL_SEMANTICS_REPORT.md) (this report)

### Audit Results
- **94 Tables & 215 FKs Preserved:** Verified `94` unique tables and `215` valid FKs (`0` broken targets, `0` `FLOAT`/`DOUBLE` types).
- **No `AUTO_INCREMENT` in MySQL `CHECK`:** Verified all `CHECK(reversal_of_tx_id <> id)` pseudo-checks were removed and explicitly assigned to `BEFORE INSERT` triggers + transactional app checks.
- **Unresolved Issues:** None within Phase 16.2 documentation scope; Phase 17 exchange contract spec verification remains gated (`spec_verified = FALSE`).
- **Scope Verified:** Zero SQL migrations, zero Java/Python code, zero frontend edits, zero database mutations, and zero Delta Exchange connectivity.
