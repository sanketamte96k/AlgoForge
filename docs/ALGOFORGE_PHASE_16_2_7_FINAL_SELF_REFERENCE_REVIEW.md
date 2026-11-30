# ALGOFORGE — PHASE 16.2.7
# FINAL SELF-REFERENCE GUARD CONSISTENCY REVIEW

**Scope:** Strict documentation-only clarification resolving the Phase 16.2.6 ambiguity regarding `reversal_of_tx_id == id` pre-insert comparison across `paper_transactions`, `trade_transactions`, and `portfolio_transactions`. Zero SQL migrations, zero Java/Python/frontend/backend implementation changes, zero database mutations, zero Delta Exchange connectivity, and zero changes to financial formulas, table counts, categories, or ACID boundaries. Phase 16.3 has not begun.

---

## 1. Resolution Summary (Technical Ambiguity Addressed)

In Phase 16.2.6, wording was added requiring the Java reversal service to reject `reversal_of_tx_id == id`. Because ledger primary keys (`id`) are generated internally by MySQL `AUTO_INCREMENT`, the application does **not** know the newly inserted reversal row's `id` prior to insertion, making a pre-insert comparison between `reversal_of_tx_id` and the new row's `id` inapplicable.

Phase 16.2.7 removes that pre-insert comparison requirement across the affected specification and summary documents (`ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md` `§7 item 2` and `ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md` `§4`, superseding the `reversal_of_tx_id == id` wording in the Phase 16.2.6 report) and establishes the exact operational and database model below.

---

## 2. Files Inspected & Modified

### Modified Files
1. [ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md) (`§7 item 2`)
2. [ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_4_FINAL_REVERSAL_CONSISTENCY_REPORT.md) (`§4`)

### Inspected & Unchanged Files
- [ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md) — Contains no pre-insert `id` comparison requirement; left unchanged.
- [ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md) — Contains no pre-insert `id` comparison requirement; `#47`, `#56`, and `#63` definitions left unchanged.
- [ALGOFORGE_PHASE_16_2_ER_DIAGRAM.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_ER_DIAGRAM.md) and [ALGOFORGE_PHASE_16_2_OPEN_DECISIONS.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_OPEN_DECISIONS.md) — Contain no pre-insert `id` comparison requirement; left unchanged.
- [ALGOFORGE_PHASE_16_2_6_SELF_REFERENCE_GUARD_REPORT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_2_6_SELF_REFERENCE_GUARD_REPORT.md) — Preserved as the historical Phase 16.2.6 record; its pre-insert `reversal_of_tx_id == id` check wording is superseded by this Phase 16.2.7 review.

---

## 3. Exact Responsibility Model (Consistent Across All Three Ledgers)

Applies uniformly to `#47 paper_transactions`, `#56 trade_transactions`, and `#63 portfolio_transactions`:

1. **No Caller-Supplied Ledger Primary Keys:** Callers and application APIs cannot supply ledger primary keys (`id`). Primary keys are generated strictly internally by MySQL `AUTO_INCREMENT`.
2. **Java `@Transactional` Reversal Service Flow:**
   - Accepts the original transaction ID (`targetTxId`).
   - Loads and locks the original transaction row using `SELECT ... FOR UPDATE`.
   - Verifies that the locked row exists, is not itself a `CORRECTION_REVERSAL`, and has not already been reversed (plus category, scope/currency matching, and exact negated monetary dimensions).
   - Creates and inserts the `CORRECTION_REVERSAL` row **without assigning its primary key**, allowing MySQL `AUTO_INCREMENT` to generate the new distinct `id` on insert.
   - Never attempts a pre-insert comparison of `reversal_of_tx_id` against an unassigned new-row `id`.
3. **Database Safeguards:**
   - Primary-key uniqueness (`PRIMARY KEY (id)` with internal `AUTO_INCREMENT` assignment).
   - Self-referencing foreign key (`FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`).
   - `UNIQUE(reversal_of_tx_id)` preventing more than one reversal per original row.
   - `BEFORE INSERT` cross-row trigger validation confirming original existence, non-reversal status, scope match, and exact inverse values.
   - Original-row immutability (`algoforge_app_rw` lacks `UPDATE`/`DELETE`) and transactional row locking (`SELECT ... FOR UPDATE`).
4. **No Numeric ID-Ordering Assumption:** No correctness guarantee relies on numeric primary-key ordering (`original.id < reversal.id`).

---

## 4. Phase 16.2 Documentation Audit Results

Executed `node "C:\Users\Sanket Amte\.gemini\antigravity\brain\2cccc365-2119-4b7f-8b2d-11fe4c3b23f8\scratch\audit_phase_16_2.mjs"` after all edits (`exit code 0`):
- **Audited Active Design Documents:** `5` (`DATABASE_DESIGN.md`, `ER_DIAGRAM.md`, `DATA_DICTIONARY.md`, `INDEXING_AND_INTEGRITY.md`, `OPEN_DECISIONS.md`)
- **Total Tables:** `94` (`UNIQUE: 94`)
- **Foreign Keys:** `215`
- **Broken Foreign Keys:** `0` (`BROKEN_FKS: []`)
- **`FLOAT` / `DOUBLE` Matches:** `0`
- **Stale Patterns (`STALE_HITS_ACTIVE_5` / `STALE_HITS_16_2_4_REPORT`):** `0` (`[]`)
- **Pre-Insert `reversal_of_tx_id == id` Sweep Across Active Design Docs + `16_2_4`:** `0` matches.
- **Unresolved Issues:** None within Phase 16.2 (`exchange_contract_specs.spec_verified` remains gated for Phase 17 exchange verification as designed).
