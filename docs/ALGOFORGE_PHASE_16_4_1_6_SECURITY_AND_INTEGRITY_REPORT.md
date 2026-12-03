# ALGOFORGE — PHASE 16.4.1.6
## SECURITY, PRIVILEGE & FINANCIAL INTEGRITY REPORT

**Scope:** Database privilege posture, live V11 trigger ownership, secret hygiene, `BigDecimal` precision fidelity, append-only ledger invariants, reversal serialization, idempotency, IST daily P&L boundaries, and locking safety.

---

## 1. Security & Privilege Posture

### 1.1 Account Separation (`SHOW GRANTS` Live `algoforge_dev`)
| Account | Grants Verified | Role | Status |
|---|---|---|---|
| `'algoforge_app'@'127.0.0.1'` | `GRANT USAGE ON *.*`; `SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` | Spring Boot runtime datasource (`127.0.0.1:3306`) | **PASS (CRUD-only)** |
| `'algoforge_app'@'localhost'` | `GRANT USAGE ON *.*`; `SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` | Localhost runtime account | **PASS (CRUD-only)** |
| `'algoforge_migrator'@'127.0.0.1'` | `SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*` | Schema migration & trigger owner | **PASS (Isolated)** |

- **Live Trigger Ownership (`information_schema.TRIGGERS`):** `24 / 24` triggers in `algoforge_dev` carry `DEFINER = algoforge_migrator@127.0.0.1` (`distinct_definers = 1`), preserving exact `V11` definitions (`DiffsCount = 0`).
- **Residual F-03 Condition (Staging / Production):** In local dev, `algoforge_app` retains schema-wide `UPDATE`/`DELETE` rather than table-level `SELECT, INSERT`-only restrictions on append-only audit/fill/P&L tables (`F-06`). Stage/production deployments should split `algoforge_app_rw` grants by table sensitivity and pass `FLYWAY_USER=algoforge_migrator` when running migrations (`application.yml` already supports `FLYWAY_USER`/`FLYWAY_PASSWORD`).

### 1.2 Gitignore & Secret Hygiene
- Verified [.gitignore](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.gitignore#L27-L29) ignores `.env` and `.env.*` while retaining `!.env.example`.
- `git check-ignore -v .env backend\.env` confirms `.env` and `backend\.env` are ignored; `git ls-files .env* backend/.env*` returns only `.env.example`.
- Regex scan across `backend/src/**` and `docs/*.md` found **`0`** exposed credentials, hardcoded passwords, or connection secrets (`SecretHits = 0`).

---

## 2. Financial Integrity Audit

### 2.1 `DECIMAL(p,s)` → `BigDecimal` Fidelity
- Live query against `information_schema.COLUMNS` in `algoforge_dev` enumerated **`209`** `DECIMAL` columns across the `94` tables.
- Static entity audit verified **`209 / 209`** map to `java.math.BigDecimal` with exact `@Column(precision = p, scale = s)` matching (`DecimalMismatches = 0`).

### 2.2 Append-Only Ledgers & Reversal Uniqueness / Locking
| Financial Ledger / Event Table | Append-Only Enforcement | Reversal Uniqueness & Check Constraints | Repository Locking Contract |
|---|---|---|---|
| `portfolio_transactions` | V11 `trg_ptran_no_update`, `trg_ptran_no_delete` (`SQLSTATE 45000`) | `uq_ptran_reversal_of_tx`, `chk_ptran_rev_pairing`, `chk_ptran_rev_dimensions`, `chk_ptran_entry_semantics`, V11 `trg_ptran_before_insert_reversal` | `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc`, `existsByReversalOfTx_Id` |
| `trade_transactions` | V11 `trg_tt_no_update`, `trg_tt_no_delete` (`SQLSTATE 45000`) | `uq_tt_reversal_of_tx`, `chk_tt_rev_pairing`, V11 `trg_tt_before_insert_reversal` | `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc`, `existsByReversalOfTx_Id` |
| `paper_transactions` | V11 `trg_ptx_no_update`, `trg_ptx_no_delete` (`SQLSTATE 45000`) | `uq_ptx_reversal_of_tx`, `chk_ptx_rev_pairing`, `chk_ptx_pnl_flag`, V11 `trg_ptx_before_insert_reversal` | `findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc`, `existsByReversalOfTx_Id` |
| `audit_logs` | V11 `trg_al_no_update`, `trg_al_no_delete` (`SQLSTATE 45000`) | UUID uniqueness `uq_al_external_uuid` | Append-only inserts; indexed pagination (`idx_al_type_time`, `idx_al_entity`, `idx_al_actor`) |
| `9` secondary immutable tables (`F-06`) | All `9` entities enforce `@Column(..., updatable = false)` (`7`–`17` attrs each); `0` `@Modifying` repo methods | V8/V9 `UNIQUE` + `CHECK` constraints (`chk_rpr_pos_xor`, `chk_fee_nonneg`, `chk_fee_fill_xor`, `chk_fund_pos_xor`) | Guarded by ORM immutability in dev; table-level `GRANT SELECT, INSERT` split advised for staging/prod |

### 2.3 Idempotency, P&L / Fee / Funding Semantics & Daily IST Cutoff
1. **Idempotency `UNIQUE` Keys Verified in `algoforge_dev`:**
   - `uq_ptran_idempotency_key` (`portfolio_transactions`), `uq_ptx_idempotency_key` (`paper_transactions`), `uq_tt_idempotency_key` (`trade_transactions`), `uq_sig_idempotency_key` (`signals`), `uq_po_idempotency_key` + `uq_po_client_order_id` (`paper_orders`), `uq_ord_idempotency_key` + `uq_ord_client_order_id` (`orders`), `uq_of_idempotency_key` (`order_fills`), `uq_rpr_idempotency_key` (`realized_pnl_records`), `uq_fee_idempotency_key` (`fee_records`), `uq_fund_idempotency_key` (`funding_records`), `uq_outbox_idempotency_key` (`outbox_events`).
2. **Fee, Funding, Realized & Unrealized P&L Semantics (V9):**
   - `realized_pnl_records`, `unrealized_pnl_snapshots`, and `funding_records` enforce mutually exclusive live vs. paper position attribution via `CHECK` constraints (`chk_rpr_pos_xor`, `chk_ups_pos_xor`, `chk_fund_pos_xor`), while `fee_records` enforces `chk_fee_nonneg` and `chk_fee_fill_xor`.
   - `PortfolioTransactionRepository.findByPortfolio_IdAndCountsTowardTradingPnlOrderByOccurredAtUtcAsc` remains non-deprecated alongside bounded chunked keyset iteration (`findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc`) so P&L reconciliation never drops rows.
3. **Daily IST P&L Boundary:**
   - `risk_configurations` enforces `chk_rc_ist_cutoff CHECK (trading_day_timezone = 'Asia/Kolkata' AND daily_cutoff_local_time = '00:00:00')`.
   - `daily_pnl` (`uq_dpnl_port_date_curr`) and `paper_daily_pnl` (`uq_pdp_port_date_curr`) store `pnl_date DATE NOT NULL` per `(portfolio_id, pnl_date, settlement_currency)` with `LocalDate` mappings in `DailyPnlEntity` and `PaperDailyPnlEntity`.
   - **Bootstrap Condition (`OBS-01`):** `AlgoForgeApplication` does not yet invoke `TimeZone.setDefault(TimeZone.getTimeZone("UTC"))` at JVM startup. Because [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml) sets `connectionTimeZone=UTC` and `hibernate.jdbc.time_zone=UTC`, non-UTC host JVMs (e.g., `Asia/Kolkata`) can shift `RiskConfigurationEntity.dailyCutoffLocalTime` (`LocalTime.MIDNIGHT`) unless `-Duser.timezone=UTC` or `TimeZone.setDefault(...)` is configured when Phase `16.4.2` starts writing risk configurations.

### 2.4 Transactional Outbox & Optimistic/Pessimistic Locking
- `OutboxEventRepository.claimPendingBatchForUpdateSkipLocked(int limit)` uses `FORCE INDEX (idx_outbox_pending) WHERE publish_status = 'PENDING' ORDER BY created_at_utc ASC, id ASC LIMIT :limit FOR UPDATE SKIP LOCKED`, preventing both InnoDB table-scan over-locking and duplicate worker claims (`F-10`).
- All `6` `@Version` entities (`OrderEntity`, `PaperOrderEntity`, `PaperPositionEntity`, `PortfolioBalanceEntity`, `PositionEntity`, `RiskConfigurationEntity`) retain optimistic locking alongside Phase `16.4.1.1` pessimistic row locks.
