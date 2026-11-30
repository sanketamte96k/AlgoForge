# ALGOFORGE — PHASE 16.2
# OPEN DECISIONS, SCALABILITY RISKS & FINAL SELF-AUDIT REPORT

---

## 1. Locked Rules & Remaining Open Decisions (Phase 17 / Ops)

> [!NOTE]
> Two items previously flagged as open in Phase 16.2 (`daily_pnl.pnl_date` cutoff boundary and `audit_logs` FK preservation) are now **LOCKED** by Phase 16.2.1 review:
> - **Trading-Day Cutoff**: Locked at **`00:00:00 Asia/Kolkata`** (`18:30:00 UTC` prior day). All DB timestamps store UTC; `daily_pnl.pnl_date`, `paper_daily_pnl.pnl_date`, and CRMS daily loss limits derive strictly on the `Asia/Kolkata` calendar.
> - **Audit FK Integrity**: `audit_logs` retains strict `actor_user_id -> users.id` (`ON DELETE RESTRICT`) and remains **unpartitioned**; aging uses signed cold-archive export rather than FK removal.

1. **Delta Exchange India Verified Contract Parameters (Phase 17 Gate)**
   - Exact `exchange_symbol`, `contract_type` (`LINEAR`, `INVERSE`, or `OTHER_SUPPORTED`), `settlement_currency`, `price_denomination`, `fee_denomination`, `funding_denomination`, `contract_multiplier`, `tick_size`, `lot_size`, `min_order_qty`, margin schedule, and native stop-order modification API behavior for `BTC`, `ETH`, and `PAXG` must be verified against official Delta Exchange India specs during Phase 17 before flipping `exchange_contract_specs.spec_verified = TRUE`.
2. **Parquet Archive Storage Backend**
   - Decide whether `historical_data_jobs.parquet_archive_uri` targets a local VPS persistent Docker volume (`/data/algoforge/parquet/...`) initially or an S3-compatible object bucket (`MinIO` / cloud object store). Schema supports both via URI abstraction.
3. **Snapshot Downsampling & Retention Cadence**
   - Confirm exact retention window before cold-archiving high-frequency monitoring telemetry (`service_health_events`, `margin_snapshots`, `exposure_snapshots`, `unrealized_pnl_snapshots` — recommended: `90 days` hot MySQL, `1+ year` compressed archive).
4. **Audit Log Cold-Archive Export Window**
   - Confirm the hot retention horizon on unpartitioned `audit_logs` (e.g., `2–3 years` hot in MySQL with periodic signed JSON/Parquet archive export + maintenance-window prune) while keeping active operational FKs intact.
5. **Account Scope / Single-Operator vs. Multi-User Portfolios**
   - Current schema models `users 1:N portfolios` and `users 1:N exchange_accounts` cleanly for future multi-operator expansion while supporting single-operator Phase 1–17 rollout with zero schema rework.

---

## 2. Scalability & Operational Risk Register

| Risk | Likelihood | Impact | Database-Level Mitigation |
|---|---|---|---|
| **Time-Series Bloat on `historical_candles` & Snapshots** | High | Medium-High | Limit MySQL `historical_candles` to hot lookback + store multi-year `1m` history in compressed Parquet (`historical_data_jobs`); sample margin/exposure/unrealized snapshots at `1–5m` intervals rather than per-tick. |
| **InnoDB Lock Contention Under Concurrent Fills** | Medium | High | Keep transactional scopes narrow; serialize per `(exchange_account_id, instrument_id)` via Redis/Redisson lock + `@Version` optimistic checks; place `exchange` network I/O outside database transactions. |
| **Non-Idempotent Retry Creating Duplicate Ledger Entries** | Low (if enforced) | Critical | Enforced `UNIQUE(idempotency_key)` on `signals`, `orders`, `paper_orders`, `trade_transactions`, `portfolio_transactions`, `fee_records`, `funding_records`, `realized_pnl_records`, and `outbox_events`. |
| **Floating-Point Rounding Drift Across Daily/Monthly P&L** | Eliminated | High | Zero `FLOAT`/`DOUBLE`; `DECIMAL(24,8)` & `DECIMAL(28,12)` across all prices, quantities, fees, funding; single gross/net convention prevents fee/funding double-counting; `monthly_pnl` sums unrounded `daily_pnl` on locked `00:00 Asia/Kolkata` boundary. |
| **Accidental Loss or Tampering of Audit / Ledger History** | Low | Critical | `audit_logs` retains strict `users.id` FK (`ON DELETE RESTRICT`, unpartitioned); `algoforge_app_rw` lacks `UPDATE`/`DELETE` privileges on ledger & audit tables; non-duplicable `UNIQUE(reversal_of_tx_id)` reversals + off-host encrypted PITR backups. |
| **Protective Stop Desync / Duplicate Exchange Fills** | Low | Critical | `order_fills` enforces `UNIQUE(exchange_account_id, exchange_fill_id)` + payload hash check; `protective_stops.protected_quantity <= positions.open_quantity` synchronized across partial fills, partial closes, and full closes with `UNPROTECTED_ALERT` fallback. |
| **Mixed Paper & Live Capital Contamination** | Eliminated | Critical | Separate `paper_*` domain tables + `portfolios.account_scope` `CHECK` constraint enforcing `exchange_account_id IS NULL` for `PAPER` and `NOT NULL` for `LIVE`. |

---

## 3. Phase 16.2 Final Self-Audit Report

### 3.1 Compliance & Verification Matrix

| Audit Criterion | Result | Evidence |
|---|---|---|
| **1. Foreign Keys Reference Valid Defined Tables** | **PASS** | All `215` FKs across `94` tables audited (including `order_fills.exchange_account_id`, `positions.exchange_contract_spec_id`, `trade_transactions.reversal_of_tx_id`, `paper_transactions.reversal_of_tx_id`, and `audit_logs.actor_user_id`); zero dangling references. |
| **2. No Contradictory Relationships** | **PASS** | Paper (`paper_*`) vs Live (`orders`/`positions`/`trading_sessions`) separation verified; polymorphic links guarded by XOR `CHECK`; `audit_logs` stays unpartitioned with strict FK preserved. |
| **3. Financial Values Use `DECIMAL` & Zero Double-Counting** | **PASS** | All monetary, P&L, fee, funding, slippage, balance, quantity, multiplier, and price fields use `DECIMAL`; unified gross/net equation + worked partial/full close & overnight funding proofs verified. |
| **4. Distinct Identity Keys & Fill Replay Guard** | **PASS** | Surrogate `BIGINT` PK, `BINARY(16)` UUIDv7, `idempotency_key` scopes, `correlation_id`, and `UNIQUE(exchange_account_id, exchange_fill_id)` replay guards verified. |
| **5. Paper & Live Records Separated** | **PASS** | Dedicated `7` `paper_*` tables + `portfolios.account_scope` + multi-currency `portfolio_balances` reconciliation prevent cross-contamination. |
| **6. Strategy Versions Immutable & Reversals Non-Duplicable** | **PASS** | DB update-guard triggers, SHA-256 verification, fork-on-modify, and `UNIQUE(reversal_of_tx_id)` enforced on `portfolio_transactions` & `trade_transactions`. |
| **7. Order States & Protective Stop Synchronization** | **PASS** | All 9 states including `UNKNOWN` lock represented; `protective_stops.protected_quantity <= positions.open_quantity` synced on partial fills/partial closes/full closes; unsafe direct reversals blocked; `UNPROTECTED_ALERT` fallback documented. |
| **8. Financial Records, Cutoff & Contracts Parameterized** | **PASS** | Locked `00:00:00 Asia/Kolkata` cutoff shared across `daily_pnl`, `paper_daily_pnl`, and `risk_configurations`; `LINEAR`/`INVERSE`/`OTHER_SUPPORTED` parameterized (`spec_verified = FALSE`); settlement vs reporting currency separated. |
| **9. Notifications Persistence & All 14 Modules Supported** | **PASS** | Ephemeral WS + durable `notifications` reconnect catch-up documented (zero SMTP/push/webhook); all 14 routes + Auth covered. |
| **10. Respects All 6 Locked Phase 16.1 Decisions & Strict Scope** | **PASS** | All 6 Phase 16.1 decisions unchanged; zero SQL migrations, zero code, zero frontend edits, zero Delta connectivity, Indian-market SignalForge untouched. |

### 3.2 Final Summary Counts

- **Total Tables Designed:** **94** across **11 Domains**
  - Domain A (Identity & Security): `11`
  - Domain B (Exchange & Instruments): `7`
  - Domain C (Strategy Management): `8`
  - Domain D (Research & Backtesting): `10`
  - Domain E (Strategy Validation): `6`
  - Domain F (Paper Trading): `7`
  - Domain G (Live Execution): `11`
  - Domain H (Portfolio & Financial Ledger): `11`
  - Domain I (Risk Management): `11`
  - Domain J (Notifications): `4`
  - Domain K (Audit, Monitoring & Outbox): `8`
- **Documentation Deliverables Created (5 Files in `docs/`):**
  1. `docs/ALGOFORGE_PHASE_16_2_DATABASE_DESIGN.md`
  2. `docs/ALGOFORGE_PHASE_16_2_ER_DIAGRAM.md`
  3. `docs/ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md`
  4. `docs/ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md`
  5. `docs/ALGOFORGE_PHASE_16_2_OPEN_DECISIONS.md`

### 3.3 Final Verdict

**PASS — Ready for Human Review & Sign-Off.** No SQL migration scripts, Java/Python source code, or Phase 16.3 tasks have been initiated pending explicit operator approval.
