# ALGOFORGE — PHASE 16.2.6
# SELF-REFERENCE REVERSAL GUARD CLARIFICATION REPORT

**Scope:** Strict documentation-only clarification of self-reference reversal prevention across `paper_transactions`, `trade_transactions`, and `portfolio_transactions`. Zero SQL migrations, zero Java/Python/frontend/backend implementation changes, zero database mutations, zero Delta Exchange connectivity, and zero changes to financial formulas, table counts, column definitions, reversal categories, or ACID boundaries. Phase 16.2 remains pending human review/approval; Phase 16.3 has not begun.

---

## 1. Files Inspected & Changed

### Files Modified
1. [ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md) (`§7 item 2`)
2. [ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md) (`§4`)

### Files Inspected & Unchanged
3. [ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md) — Inspected; contains no claim that a self-referencing FK alone proves non-self-reference. Left unchanged.
4. [ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md) — Inspected (`#47 paper_transactions`, `#56 trade_transactions`, `#63 portfolio_transactions`); states `orig exists via FK` paired with `BEFORE INSERT` trigger and Java ACID transaction rather than claiming FK alone proves non-self-reference. Left unchanged.

---

## 2. Exact Old vs. New Wording

### A. `ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md` (`§7 item 2`)

**Exact Old Wording:**
```markdown
   - **DB-Enforceable Row-Level Constraints vs. Cross-Row Protection (MySQL 8.0 Boundary)**:
     - *Row-Level SQL Constraints*: `UNIQUE(reversal_of_tx_id)` (no duplicate reversal), `UNIQUE(idempotency_key)`, `FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`, business non-zero checks on applicable *original* capital/margin/seed types, and single-row `CHECK` constraints tying reversal flags, category discriminators, `counts_toward_trading_pnl`, and dimension zeroes (`margin_delta_settlement = 0` for cash/P&L; `signed_amount_settlement = 0` for margin). *(MySQL 8.0 `CHECK` constraints cannot inspect another row or reference `AUTO_INCREMENT` `id`.)*
     - *Cross-Row Protections (`BEFORE INSERT` Trigger + Java ACID Transaction)*: Enforce (1) referenced original parent row exists when the self-referencing FK is checked (since a newly inserted row cannot reference itself as a pre-existing parent prior to insertion), (2) original is independently verified as an existing non-`CORRECTION_REVERSAL` row, (3) original has not already been reversed, (4) reversal category discriminator matches original type, (5) portfolio, settlement currency, and account scope (plus session where applicable) match, (6) cash and margin amounts are exact opposites in their respective dimensions, (7) original transaction remains immutable, and (8) reversal commits atomically with applicable balance, P&L, and `audit_logs` updates.
```

**Exact New Wording:**
```markdown
   - **Self-Reference Prevention & Internal Key Generation (`paper_transactions`, `trade_transactions`, `portfolio_transactions`)**:
     - Self-referencing foreign keys (`FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`) verify target existence at the database constraint layer, but do not by themselves prove that a newly inserted reversal row cannot reference itself, and the design does not rely on numeric primary-key ordering (such as requiring an original row ID to be strictly less than a reversal row ID) as a correctness guarantee.
     - Across all three independent ledgers (`paper_transactions`, `trade_transactions`, `portfolio_transactions`), self-referencing reversals are prevented by layered application and database controls:
       1. *Internal-Only Primary Key Generation*: Application APIs must not accept caller-supplied ledger primary keys; ledger `id` values are generated strictly internally.
       2. *Java Reversal Service Guard*: Inside the reversal flow, the Java reversal service must explicitly reject any candidate reversal where `reversal_of_tx_id == id` (and must verify that the target row locked for reversal is an already-committed, unreversed non-`CORRECTION_REVERSAL` row).
       3. *Retained Database & Transactional Controls*: Each ledger retains its self-referencing foreign key (`reversal_of_tx_id`), `UNIQUE(reversal_of_tx_id)`, original-row immutability (`algoforge_app_rw` lacks `UPDATE`/`DELETE`), `BEFORE INSERT` cross-row trigger validation, and `SELECT ... FOR UPDATE` transactional locking.
   - **DB-Enforceable Row-Level Constraints vs. Cross-Row Protection (MySQL 8.0 Boundary)**:
     - *Row-Level SQL Constraints*: `UNIQUE(reversal_of_tx_id)` (no duplicate reversal), `UNIQUE(idempotency_key)`, `FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`, business non-zero checks on applicable *original* capital/margin/seed types, and single-row `CHECK` constraints tying reversal flags, category discriminators, `counts_toward_trading_pnl`, and dimension zeroes (`margin_delta_settlement = 0` for cash/P&L; `signed_amount_settlement = 0` for margin). *(MySQL 8.0 `CHECK` constraints cannot inspect another row or reference `AUTO_INCREMENT` `id`.)*
     - *Cross-Row Protections (`BEFORE INSERT` Trigger + Java ACID Transaction)*: Enforce (1) referenced original row exists via FK and is locked under `SELECT ... FOR UPDATE`, while application APIs forbid caller-supplied ledger primary keys (IDs generated internally) and the Java reversal service explicitly rejects `reversal_of_tx_id == id`, (2) original is independently verified as an existing non-`CORRECTION_REVERSAL` row, (3) original has not already been reversed, (4) reversal category discriminator matches original type, (5) portfolio, settlement currency, and account scope (plus session where applicable) match, (6) cash and margin amounts are exact opposites in their respective dimensions, (7) original transaction remains immutable, and (8) reversal commits atomically with applicable balance, P&L, and `audit_logs` updates.
```

---

### B. `ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md` (`§4`)

**Exact Old Wording:**
```markdown
## 4. Redundant Self-Reference Check Disposition

Removed the redundant separate `id` inequality trigger check requirement from `DATA_DICTIONARY.md` and `INDEXING_AND_INTEGRITY.md`. Because the self-referencing `FOREIGN KEY (reversal_of_tx_id)` requires the referenced parent row to **already exist** when the constraint is checked, a newly inserted row cannot reference itself as a pre-existing parent prior to its own insertion. Independently verifying that the referenced original is an existing non-reversal row, enforcing `UNIQUE(reversal_of_tx_id)`, preserving original-row immutability, and enforcing exact category matching provide full protection without redundant self-reference trigger logic or relying on numeric primary-key ordering assumptions.
```

**Exact New Wording:**
```markdown
## 4. Self-Reference Prevention Disposition

Removed unsupported `CHECK(...)` and numeric primary-key ordering assumptions from `DATA_DICTIONARY.md` and `INDEXING_AND_INTEGRITY.md` (`MySQL 8.0` `CHECK` constraints cannot reference `AUTO_INCREMENT` `id`, and numeric ID ordering is never relied upon as a correctness guarantee). Because a self-referencing `FOREIGN KEY (reversal_of_tx_id)` alone does not prove that a newly inserted reversal row cannot reference itself across all insertion paths, self-reference across `paper_transactions`, `trade_transactions`, and `portfolio_transactions` is prevented by layered application and database controls: application APIs must not accept caller-supplied ledger primary keys (IDs are generated internally), the Java reversal service must explicitly reject `reversal_of_tx_id == id`, and the database/transactional layer retains the self-referencing foreign key, `UNIQUE(reversal_of_tx_id)`, `SELECT ... FOR UPDATE` row locking, `BEFORE INSERT` trigger validation (verifying an existing unreversed non-reversal target in matching scope with exact inverse amounts), and original-row immutability.
```

---

## 3. Layered Self-Reference Prevention Responsibilities

| Control Layer | Mechanism | Responsibility |
|---|---|---|
| **Application API Layer** | Internal-only primary key generation | Application APIs never accept caller-supplied ledger primary keys; ledger `id` values are generated strictly internally. |
| **Java Reversal Service (`@Transactional`)** | Explicit guard + row lock | Explicitly rejects any reversal attempt where `reversal_of_tx_id == id`; acquires `SELECT ... FOR UPDATE` lock on the target original row; verifies the original exists, is not a `CORRECTION_REVERSAL`, is unreversed, and matches category, currency, scope, and exact negated amounts; commits atomically with balance/P&L projections and `audit_logs`. |
| **MySQL Schema Constraints** | `FOREIGN KEY` + `UNIQUE` + `CHECK` | Enforces `FOREIGN KEY (reversal_of_tx_id) REFERENCES <same_ledger>(id) ON DELETE RESTRICT`, `UNIQUE(reversal_of_tx_id)`, `UNIQUE(idempotency_key)`, and single-row `CHECK` pairing (`CORRECTION_REVERSAL` <-> non-null `reversal_of_tx_id` + `reversed_*` discriminator). |
| **MySQL Trigger & Privilege Boundary** | `BEFORE INSERT` trigger + insert-only grants | `BEFORE INSERT` validates that the referenced original row exists, is not itself a `CORRECTION_REVERSAL`, shares portfolio/session/currency scope, and matches negated amounts; `algoforge_app_rw` lacks `UPDATE`/`DELETE` privileges, keeping original rows immutable. |
| **Explicit Non-Guarantee** | No numeric ID ordering assumption | Neither triggers nor Java logic rely on numeric primary-key ordering (`original.id < reversal.id`) as a correctness proof. |

---

## 4. Uniform Three-Ledger Policy Confirmation

All three independent transaction ledgers under **Option A** follow the exact same self-reference prevention policy without exception:
- `#47 paper_transactions` (`tx_type`, `reversed_tx_type`, `reversal_of_tx_id -> paper_transactions.id`)
- `#56 trade_transactions` (`tx_category`, `reversed_tx_category`, `reversal_of_tx_id -> trade_transactions.id`)
- `#63 portfolio_transactions` (`entry_type`, `reversed_entry_type`, `reversal_of_tx_id -> portfolio_transactions.id`)

---

## 5. Cross-Document Consistency & Audit Results

Executed `node ".../scratch/audit_phase_16_2.mjs"` after final edits (`exit code 0`):
- **Audited Active Design Documents:** `5` (`DATABASE_DESIGN.md`, `ER_DIAGRAM.md`, `DATA_DICTIONARY.md`, `INDEXING_AND_INTEGRITY.md`, `OPEN_DECISIONS.md`)
- **Total Tables Verified:** `94` unique tables (`94` across Domains A–K)
- **Foreign Keys Verified:** `215`
- **Broken Foreign Keys:** `0` (`[]`)
- **`FLOAT` / `DOUBLE` Matches:** `0`
- **Stale / Contradictory Reversal Wording (`STALE_HITS_ACTIVE_5` / `STALE_HITS_16_2_4_REPORT`):** `0` (`[]`)
- **Remaining Unresolved Issues:** None within the Phase 16.2 documentation scope (`exchange_contract_specs.spec_verified` remains gated for Phase 17 exchange verification as designed).
