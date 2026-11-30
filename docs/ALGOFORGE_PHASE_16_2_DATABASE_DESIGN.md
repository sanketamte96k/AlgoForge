# ALGOFORGE — PHASE 16.2
# DATABASE SCHEMA DESIGN & ARCHITECTURE

**Platform:** AlgoForge — Autonomous Quantitative Trading Platform  
**Database Engine:** MySQL 8.0 (`InnoDB`, `utf8mb4` / `utf8mb4_0900_ai_ci`)  
**Scope:** Database design, ER modeling, data dictionary, indexing, and financial integrity specification only. Zero SQL migrations, zero live DB mutations, zero application code, and zero frontend modifications.

---

## 1. Adherence to Locked Phase 16.1 Decisions

Every structural choice in Phase 16.2 strictly implements the six locked architectural baselines from [ALGOFORGE_PHASE_16_1_ARCHITECTURE.md](file:///C:/Users/Sanket%20Amte/.gemini/antigravity/brain/2cccc365-2119-4b7f-8b2d-11fe4c3b23f8/ALGOFORGE_PHASE_16_1_ARCHITECTURE.md):

1. **MySQL 8.0 Keying, Idempotency & Correlation Separation**
   - **Internal Surrogate Primary Keys**: Every entity uses `BIGINT UNSIGNED AUTO_INCREMENT` (or composite natural PK for pure join tables) for compact clustered InnoDB B-Tree indexes and fast join performance.
   - **External Identifiers (`uuid_v7`)**: Externally addressable entities carry `external_uuid BINARY(16) NOT NULL UNIQUE` (or `CHAR(36)` representation in API DTOs) populated via application-generated **UUIDv7** (time-ordered monotonic identifiers preventing sequential ID enumeration in URLs).
   - **Idempotency Keys (`idempotency_key`)**: Dedicated `VARCHAR(128)` unique deduplication tokens bound to *action/intent uniqueness* (e.g., `sig:{verId}:{inst}:{tf}:{barTs}:{dir}:{intent}` or `tx:{mode}:{sourceRef}`) so at-least-once RabbitMQ deliveries or network retries never execute twice.
   - **Correlation IDs (`correlation_id`)**: Dedicated `VARCHAR(64)` end-to-end distributed tracing identifiers (`corr-...`) grouping a full causal chain across multiple tables (`signals` -> `risk_events` -> `orders` -> `order_fills` -> `trade_transactions` -> `notifications` -> `audit_logs`). Multiple rows intentionally share the same `correlation_id`, whereas `idempotency_key` is strictly unique per state-mutating operation.
2. **Delta Exchange India Contract Parameterization & Calculation Model**
   - `exchange_contract_specs` stores per-instrument (`BTC`, `ETH`, `PAXG`) `contract_type` (`LINEAR`, `INVERSE`, `OTHER_SUPPORTED`), base/quote/settlement currencies, `price_denomination`, `fee_denomination`, `funding_denomination`, contract multipliers, tick sizes, lot sizes, minimum order quantities, initial/maintenance margin rates, supported order types, conditional stop capabilities, and `effective_from_utc` / `effective_to_utc` windows.
   - All Delta India contract rows carry `spec_verified BOOLEAN NOT NULL DEFAULT FALSE`; verified specifications and supported contract types are deferred strictly to Phase 17 exchange verification. No contract sizes or margin tiers are hardcoded across BTC, ETH, and PAXG.
3. **AES-256-GCM Envelope Encryption & Vault/KMS Abstraction**
   - `encrypted_api_credentials` stores only Vault/KMS references (`vault_secret_path`, `kek_key_version`), wrapped DEK (`wrapped_dek VARBINARY(512)`), IV (`iv VARBINARY(16)`), GCM tag (`auth_tag VARBINARY(32)`), encrypted key/secret ciphertext (`VARBINARY(1024)`), and masked suffix (`key_last4`). Plaintext exchange secrets never enter MySQL, application logs, or frontend DTOs.
4. **Configurable Qualification Thresholds**
   - `validation_results` and `risk_configurations` persist configurable paper qualification thresholds (`min_paper_days = 60`, `min_paper_trades = 50`, `min_profit_factor = 1.5000`, `max_drawdown_pct = 8.0000`) while explicitly preserving `PASS`, `FAIL`, and `INCOMPLETE` verdicts and forbidding live deployment unless `PASS` + manual administrator sign-off exist.
5. **Historical Data & Provenance**
   - `historical_data_jobs`, `market_data_sources`, and `historical_candles` record exact exchange origin, ingest job ID, candle completeness flags, gap counts, and Parquet archive URI/checksum references for `>= 1 year` historical retention.
6. **In-App WebSocket Notifications Only**
   - `notifications`, `notification_preferences`, `notification_delivery_attempts`, and `notification_templates` model persisted Notification Center feeds and transient WebSocket delivery tracking only. Because WebSocket pushes are ephemeral, persisted `notifications` remain the durable source of truth retrieved on reconnect (`IN_APP_POLL` / REST catch-up). No SMTP, email, browser push, or webhook tables or columns are provisioned.

---

## 2. Database Engine, Precision & Timezone Standards

| Standard | Specification | Engineering Rationale |
|---|---|---|
| **Engine & Charset** | MySQL 8.0, `ENGINE=InnoDB`, `DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci` | ACID transactions, row-level locking, FK enforcement, and full Unicode support without truncation. |
| **Monetary / P&L / Balance Values** | `DECIMAL(24,8)` | Supports institutional account balances, cumulative equity, realized/unrealized P&L, and sub-cent crypto fee/funding granularity with zero IEEE-754 floating-point drift. |
| **Crypto Prices** | `DECIMAL(24,8)` | Accommodates high-value BTC spot/perp pricing (`90000+`) and sub-dollar fractional precision uniformly. |
| **Quantities & Multipliers** | `DECIMAL(28,12)` | Handles fractional BTC/ETH/PAXG quantities (`0.00000001` BTC satoshi granularity) and variable contract multipliers cleanly. |
| **Rates, Percentages, Ratios & Metrics** | `DECIMAL(12,6)` (bps/funding rates) and `DECIMAL(10,4)` (% weights, leverage, Sharpe, Win Rate, PF) | Preserves exact basis-point slippage (`3.3000 bps`), 8h funding rates (`0.000102`), and risk thresholds (`8.0000%`) cleanly. |
| **Timestamps & Trading-Day Cutoff** | `DATETIME(6)` stored strictly in **UTC**; `pnl_date DATE` derived in **`Asia/Kolkata`** (`00:00:00 IST` cutoff) | Microsecond UTC event ordering without DST/clock ambiguity; AlgoForge locks the daily trading-day & daily loss reset boundary at `00:00:00 Asia/Kolkata` (`18:30:00 UTC` prior day), deriving `daily_pnl.pnl_date` and `paper_daily_pnl.pnl_date` identically from the IST calendar. |
| **Prohibited Numeric Types** | `FLOAT`, `DOUBLE` | Strictly forbidden on all financial, pricing, fee, funding, balance, or quantity columns. |

---

## 3. Domain-Wise Proposed Table Inventory (`94` Tables Total)

| Code | Domain | Table Count | Tables Included |
|---|---|---:|---|
| **A** | **Identity & Security** | 11 | `users`, `roles`, `permissions`, `user_roles`, `role_permissions`, `user_sessions`, `refresh_tokens`, `two_factor_credentials`, `recovery_codes`, `exchange_accounts`, `encrypted_api_credentials` |
| **B** | **Exchange & Instruments** | 7 | `exchanges`, `instruments`, `exchange_contract_specs`, `instrument_metadata`, `trading_fee_schedules`, `funding_rate_records`, `market_data_sources` |
| **C** | **Strategy Management** | 8 | `strategies`, `strategy_versions`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `strategy_lifecycle_events`, `strategy_deployment_records` |
| **D** | **Research & Backtesting** | 10 | `research_experiments`, `historical_data_jobs`, `historical_candles`, `backtest_runs`, `backtest_configurations`, `backtest_metrics`, `backtest_trades`, `backtest_equity_snapshots`, `walk_forward_runs`, `out_of_sample_results` |
| **E** | **Strategy Validation** | 6 | `validation_runs`, `validation_checks`, `validation_results`, `validation_evidence`, `validation_approvals`, `validation_failures` |
| **F** | **Paper Trading** | 7 | `paper_trading_sessions`, `paper_orders`, `paper_order_fills`, `paper_positions`, `paper_transactions`, `paper_portfolio_snapshots`, `paper_daily_pnl` |
| **G** | **Live Execution** | 11 | `signals`, `trading_sessions`, `orders`, `order_fills`, `positions`, `position_events`, `trade_transactions`, `execution_events`, `order_reconciliation_records`, `exchange_order_mappings`, `protective_stops` |
| **H** | **Portfolio & Financial Ledger** | 11 | `portfolios`, `portfolio_balances`, `portfolio_transactions`, `portfolio_snapshots`, `asset_allocations`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `daily_pnl`, `monthly_pnl`, `fee_records`, `funding_records` |
| **I** | **Risk Management** | 11 | `risk_profiles`, `risk_configurations`, `portfolio_risk_limits`, `strategy_risk_limits`, `instrument_risk_limits`, `risk_events`, `risk_violations`, `emergency_stop_events`, `margin_snapshots`, `exposure_snapshots`, `leverage_history` |
| **J** | **Notifications** | 4 | `notifications`, `notification_preferences`, `notification_delivery_attempts`, `notification_templates` |
| **K** | **Audit, Monitoring & Outbox** | 8 | `audit_logs`, `security_events`, `system_events`, `service_health_events`, `configuration_change_logs`, `strategy_deployment_audit`, `exchange_connection_events`, `outbox_events` |
| | **Total** | **94** | Complete relational platform coverage |

---

## 4. Mapping to All 14 Existing Frontend Modules (+ Auth)

| Frontend Route / Module | Primary Authoritative Backing Tables |
|---|---|
| `/login` (Auth, 2FA, Recovery) | `users`, `user_sessions`, `refresh_tokens`, `two_factor_credentials`, `recovery_codes`, `security_events` |
| `/` (**Overview**) | `portfolios`, `portfolio_snapshots`, `asset_allocations`, `daily_pnl`, `monthly_pnl`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `strategies`, `strategy_versions`, `positions`, `paper_positions`, `trade_transactions`, `paper_transactions` |
| `/strategies` (**Strategies**) | `strategies`, `strategy_versions`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `strategy_lifecycle_events` |
| `/market-watch` (**Market Watch**) | `instruments`, `instrument_metadata`, `historical_candles`, `funding_rate_records`, `realized_pnl_records`, `unrealized_pnl_snapshots` |
| `/research-lab` (**Research Lab**) | `research_experiments`, `historical_data_jobs`, `historical_candles`, `market_data_sources` |
| `/backtesting` (**Backtesting**) | `backtest_runs`, `backtest_configurations`, `backtest_metrics`, `backtest_trades`, `backtest_equity_snapshots`, `walk_forward_runs` |
| `/strategy-validation` (**Strategy Validation**) | `validation_runs`, `validation_checks`, `validation_results`, `validation_evidence`, `validation_approvals`, `validation_failures`, `out_of_sample_results` |
| `/paper-trading` (**Paper Trading**) | `paper_trading_sessions`, `paper_orders`, `paper_order_fills`, `paper_positions`, `paper_transactions`, `paper_portfolio_snapshots`, `paper_daily_pnl` |
| `/live-trading` (**Live Trading**) | `trading_sessions`, `strategy_deployment_records`, `validation_approvals`, `exchange_accounts`, `orders`, `positions`, `audit_logs` |
| `/positions` (**Positions**) | `positions`, `position_events`, `protective_stops`, `paper_positions`, `realized_pnl_records`, `unrealized_pnl_snapshots` |
| `/orders-executions` (**Orders & Executions**) | `orders`, `order_fills`, `execution_events`, `order_reconciliation_records`, `exchange_order_mappings`, `fee_records`, `signals` |
| `/risk-center` (**Risk Center**) | `risk_profiles`, `risk_configurations`, `portfolio_risk_limits`, `strategy_risk_limits`, `instrument_risk_limits`, `risk_events`, `risk_violations`, `emergency_stop_events`, `margin_snapshots`, `exposure_snapshots`, `leverage_history` |
| `/notifications` (**Notifications**) | `notifications`, `notification_preferences`, `notification_delivery_attempts`, `notification_templates` |
| `/audit-monitoring` (**Audit & Monitoring**) | `audit_logs`, `security_events`, `system_events`, `service_health_events`, `configuration_change_logs`, `strategy_deployment_audit`, `exchange_connection_events` |
| `/settings` (**Settings**) | `users`, `exchange_accounts`, `encrypted_api_credentials`, `notification_preferences`, `risk_profiles`, `exchanges`, `exchange_contract_specs` |

---

## 5. Key Architectural Separations & Governance Guarantees

1. **Logical Isolation Between Paper & Live Execution**: Paper orders, paper fills, paper positions, paper cashflow transactions, and paper daily P&L reside in Domain F (`paper_*`) and bind to `portfolios.account_scope = 'PAPER'`. Live execution resides in Domain G and binds to `portfolios.account_scope = 'LIVE'` + verified `exchange_accounts`. Cross-scope writes are blocked both by foreign keys (`exchange_account_id` required in live sessions, `NULL` in paper portfolios) and application authorization guards.
2. **Immutable Strategy Versions & Multi-Layer Enforcement**: `strategy_versions` locks `spec_sha256`, `dsl_spec_json`, and child tables (`strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`) once leaving `DEVELOPMENT`. Immutability is enforced beyond `is_immutable` via DB update-guard triggers/role restrictions on locked versions, SHA-256 hash verification by both Java and Python prior to any run, and mandatory fork-on-modify (`parent_version_id`, incremented `version_number`) forcing full revalidation.
3. **Deterministic Order State Machine, `UNKNOWN` Safety & Protective Stop Sync**: Live `orders.status` strictly enumerates `CREATED`, `SUBMITTED`, `ACKNOWLEDGED`, `PARTIALLY_FILLED`, `FILLED`, `REJECTED`, `CANCELLED`, `EXPIRED`, and `UNKNOWN`. Orders in `UNKNOWN` status link to `order_reconciliation_records` and block automated retry/resubmit on that instrument/session until resolved. `protective_stops.protected_quantity` tracks live `positions.open_quantity` (never exceeding open exposure), synchronizes across partial fills, partial closes, and full closes, prohibits unsafe direct position reversals, and triggers `UNPROTECTED_ALERT` if exchange stop modification fails.
4. **Append-Only Auditability, Margin-Neutral Cash Accounting & Option A Independent Ledger Reversals**: Domain H financial ledgers (`portfolio_transactions`, `trade_transactions`, `fee_records`, `funding_records`, `realized_pnl_records`), Domain F `paper_transactions`, and Domain K audit tables (`audit_logs` preserving strict `actor_user_id -> users.id` FK enforcement without partitioning, `security_events`, `configuration_change_logs`, `strategy_deployment_audit`) are strictly insert-only. Following **Option A (Independent Ledger Reversals)**, `portfolio_transactions`, `trade_transactions`, and `paper_transactions` each support single-ledger ACID `CORRECTION_REVERSAL` rows (`reversed_entry_type` / `reversed_tx_category` / `reversed_tx_type` + `UNIQUE(reversal_of_tx_id)`) as well as deterministic lock-ordered coordinated multi-ledger reversals sharing one `correlation_id` inside one Java `@Transactional` boundary without silent cross-ledger propagation. Meaningful zero-value original trading/fee/funding events and their exact `-0 = 0` reversals remain valid and auditable without blanket nonzero reversal blocks (`DEPOSIT`, `WITHDRAWAL`, `MARGIN_LOCK`, `MARGIN_RELEASE`, `VIRTUAL_SEED` carry non-zero rules on the original event types themselves). Pure `MARGIN_LOCK` and `MARGIN_RELEASE` events (and their reversals) keep `signed_amount_settlement = 0` and `counts_toward_trading_pnl = FALSE`, leaving `cash_balance`, `realized_net_pnl_cumulative`, and `total_equity_currency = cash_balance + unrealized_gross_pnl_current` unchanged.

---

## 6. Related Phase 16.2 Documentation Set

- [ALGOFORGE_PHASE_16_2_ER_DIAGRAM.md](./ALGOFORGE_PHASE_16_2_ER_DIAGRAM.md) — Complete cross-domain and domain-focused Mermaid ER diagrams and cardinality specifications.
- [ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md](./ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md) — Column-level specifications, types, nullability, PKs, FKs, unique constraints, checks, and indexes for all `94` tables.
- [ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md](./ALGOFORGE_PHASE_16_2_INDEXING_AND_INTEGRITY.md) — Financial P&L equations, reconciliation math, ACID transaction boundaries, composite indexing, archival/partitioning, and database security hardening.
- [ALGOFORGE_PHASE_16_2_OPEN_DECISIONS.md](./ALGOFORGE_PHASE_16_2_OPEN_DECISIONS.md) — Unresolved Phase 17 contract/ops questions, scalability risk register, and self-audit verification report.
