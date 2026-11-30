# ALGOFORGE — PHASE 16.2
# COMPLETE DATABASE DATA DICTIONARY (MySQL 8.0)

**Database Engine:** MySQL 8.0 (`InnoDB`, `utf8mb4_0900_ai_ci`)  
**Total Specified Tables:** **94** across Domains A–K  
**Global Columns Applied Unless Noted:**  
- `id BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY` (surrogate PK for InnoDB clustering efficiency; join tables use composite PKs).  
- `external_uuid BINARY(16) NOT NULL` (`UNIQUE`) on externally addressable entities, generated via **UUIDv7** (monotonically sortable external identity, never exposed sequential integers).  
- Audit timestamps: `created_at_utc DATETIME(6) NOT NULL`, `updated_at_utc DATETIME(6) NOT NULL` on mutable config/state tables (omitted on strictly append-only event/ledger tables which carry `occurred_at_utc` or `created_at_utc` only).  
- Optimistic locking: `version BIGINT UNSIGNED NOT NULL DEFAULT 0` on stateful transactional entities (`orders`, `positions`, `paper_orders`, `paper_positions`, `portfolio_balances`, `risk_configurations`).

---

## Domain A — Identity & Security (`11` Tables)

### 1. `users`
- **Purpose:** Core platform operator and administrator accounts.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:**
  - `email VARCHAR(255) NOT NULL`
  - `username VARCHAR(64) NOT NULL`
  - `password_hash VARCHAR(255) NOT NULL` (Argon2id/BCrypt digest; never plaintext)
  - `display_name VARCHAR(120) NOT NULL`
  - `preferred_timezone VARCHAR(64) NOT NULL DEFAULT 'Asia/Kolkata'`
  - `account_status ENUM('ACTIVE','LOCKED','DISABLED','PENDING_2FA') NOT NULL`
  - `failed_login_attempts INT UNSIGNED NOT NULL DEFAULT 0`
  - `locked_until_utc DATETIME(6) NULL`
  - `last_login_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(email)`, `UNIQUE(username)`, `CHECK(failed_login_attempts >= 0)`
- **Indexes:** `idx_users_status (account_status)`
- **Cardinality:** `1:N` -> `user_sessions`, `exchange_accounts`, `strategies`, `portfolios`, `notifications`, `audit_logs`; `1:0..1` -> `two_factor_credentials`.

### 2. `roles`
- **Purpose:** RBAC role catalog (`ADMIN`, `OPERATOR`, `RISK_OFFICER`, `VIEWER`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `role_code VARCHAR(40) NOT NULL`, `role_name VARCHAR(100) NOT NULL`, `description VARCHAR(255) NULL`, `is_system_role BOOLEAN NOT NULL DEFAULT TRUE`
- **Constraints:** `UNIQUE(role_code)`
- **Indexes:** PK + `UNIQUE(role_code)`
- **Cardinality:** `1:N` -> `user_roles`, `role_permissions`.

### 3. `permissions`
- **Purpose:** Granular authorization capabilities (`LIVE_APPROVE`, `ORDER_MANUAL_EXIT`, `KILL_SWITCH_TRIGGER`, `CREDENTIAL_MANAGE`, `RISK_EDIT`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `perm_code VARCHAR(64) NOT NULL`, `category VARCHAR(48) NOT NULL`, `description VARCHAR(255) NULL`
- **Constraints:** `UNIQUE(perm_code)`
- **Indexes:** `idx_permissions_category (category)`
- **Cardinality:** `1:N` -> `role_permissions`.

### 4. `user_roles`
- **Purpose:** Many-to-many assignment of roles to users.
- **PK:** Composite `(user_id, role_id)`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`, `role_id -> roles.id (ON DELETE CASCADE)`, `granted_by -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `user_id BIGINT UNSIGNED NOT NULL`, `role_id BIGINT UNSIGNED NOT NULL`, `granted_at_utc DATETIME(6) NOT NULL`
- **Constraints:** Composite PK `(user_id, role_id)`
- **Indexes:** `idx_user_roles_role (role_id)`
- **Cardinality:** `N:1` to `users` and `roles`.

### 5. `role_permissions`
- **Purpose:** Many-to-many mapping between roles and permissions.
- **PK:** Composite `(role_id, permission_id)`
- **Foreign Keys:** `role_id -> roles.id (ON DELETE CASCADE)`, `permission_id -> permissions.id (ON DELETE CASCADE)`
- **Key Columns:** `role_id BIGINT UNSIGNED NOT NULL`, `permission_id BIGINT UNSIGNED NOT NULL`
- **Constraints:** Composite PK `(role_id, permission_id)`
- **Indexes:** `idx_role_perms_perm (permission_id)`
- **Cardinality:** `N:1` to `roles` and `permissions`.

### 6. `user_sessions`
- **Purpose:** Track authenticated web/API sessions, 2FA verification state, and WebSocket association.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`
- **Key Columns:** `session_jti VARCHAR(64) NOT NULL`, `two_fa_verified BOOLEAN NOT NULL DEFAULT FALSE`, `ip_address VARCHAR(45) NOT NULL`, `user_agent_hash CHAR(64) NOT NULL`, `expires_at_utc DATETIME(6) NOT NULL`, `revoked_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(session_jti)`
- **Indexes:** `idx_sessions_user_active (user_id, revoked_at_utc, expires_at_utc)`
- **Cardinality:** `N:1` -> `users`; `1:N` -> `refresh_tokens`, `notification_delivery_attempts`.

### 7. `refresh_tokens`
- **Purpose:** Rotating hashed refresh tokens supporting family-based theft revocation.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; internal token lineage (optional `external_uuid`)
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`, `user_session_id -> user_sessions.id (ON DELETE CASCADE)`, `replaced_by_id -> refresh_tokens.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `token_hash CHAR(64) NOT NULL`, `token_family_id CHAR(36) NOT NULL`, `expires_at_utc DATETIME(6) NOT NULL`, `revoked_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(token_hash)`
- **Indexes:** `idx_refresh_family (token_family_id)`, `idx_refresh_user_exp (user_id, expires_at_utc)`
- **Cardinality:** `N:1` -> `user_sessions`, `users`.

### 8. `two_factor_credentials`
- **Purpose:** Encrypted TOTP 2FA enrollment state per user.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`
- **Key Columns:** `totp_secret_ciphertext VARBINARY(256) NOT NULL`, `wrapped_dek VARBINARY(512) NOT NULL`, `iv VARBINARY(16) NOT NULL`, `auth_tag VARBINARY(32) NOT NULL`, `issuer VARCHAR(64) NOT NULL DEFAULT 'AlgoForge'`, `digits TINYINT UNSIGNED NOT NULL DEFAULT 6`, `period_sec TINYINT UNSIGNED NOT NULL DEFAULT 30`, `is_verified BOOLEAN NOT NULL DEFAULT FALSE`, `last_used_step BIGINT NULL`
- **Constraints:** `UNIQUE(user_id)`, `CHECK(digits IN (6,8))`, `CHECK(period_sec > 0)`
- **Indexes:** `UNIQUE(user_id)`
- **Cardinality:** `1:1` -> `users`; `1:N` -> `recovery_codes`.

### 9. `recovery_codes`
- **Purpose:** Single-use hashed 2FA recovery codes.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`, `two_factor_credential_id -> two_factor_credentials.id (ON DELETE CASCADE)`
- **Key Columns:** `code_hash VARCHAR(255) NOT NULL`, `used_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(user_id, code_hash)`
- **Indexes:** `idx_recovery_user_unused (user_id, used_at_utc)`
- **Cardinality:** `N:1` -> `two_factor_credentials`, `users`.

### 10. `exchange_accounts`
- **Purpose:** Configured operator exchange account metadata (e.g., Delta Exchange India). Live execution remains disabled until explicitly verified and enabled.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`, `exchange_id -> exchanges.id (ON DELETE RESTRICT)`
- **Key Columns:** `account_label VARCHAR(80) NOT NULL`, `environment_mode ENUM('SANDBOX','PRODUCTION') NOT NULL`, `connection_status ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED') NOT NULL DEFAULT 'DISCONNECTED'`, `live_trading_enabled BOOLEAN NOT NULL DEFAULT FALSE`, `withdrawals_disabled_verified BOOLEAN NOT NULL DEFAULT FALSE`, `last_heartbeat_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(user_id, exchange_id, account_label)`
- **Indexes:** `idx_exch_acct_user_status (user_id, connection_status)`
- **Cardinality:** `N:1` -> `users`, `exchanges`; `1:N` -> `encrypted_api_credentials`, `trading_sessions`, `orders`, `portfolios`.

### 11. `encrypted_api_credentials`
- **Purpose:** Vault/KMS-backed AES-256-GCM envelope-encrypted API credential references. Never stores plaintext keys or secrets.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`
- **Key Columns:** `key_alias VARCHAR(64) NOT NULL`, `vault_secret_path VARCHAR(255) NOT NULL`, `kms_adapter_type ENUM('HASHICORP_VAULT','CLOUD_KMS','LOCAL_HSM_SIM') NOT NULL`, `kek_version VARCHAR(64) NOT NULL`, `wrapped_dek VARBINARY(512) NOT NULL`, `iv VARBINARY(16) NOT NULL`, `auth_tag VARBINARY(32) NOT NULL`, `encrypted_payload VARBINARY(2048) NOT NULL`, `api_key_last4 CHAR(4) NOT NULL`, `permissions_scope VARCHAR(128) NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`, `rotated_at_utc DATETIME(6) NULL`, `revoked_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(exchange_account_id, key_alias)`
- **Indexes:** `idx_cred_acct_active (exchange_account_id, is_active)`
- **Cardinality:** `N:1` -> `exchange_accounts`.

---

## Domain B — Exchange & Instruments (`7` Tables)

### 12. `exchanges`
- **Purpose:** Supported trading venues (`DELTA_INDIA`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `exchange_code VARCHAR(32) NOT NULL`, `display_name VARCHAR(80) NOT NULL`, `rest_base_url VARCHAR(255) NOT NULL`, `ws_base_url VARCHAR(255) NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT FALSE`
- **Constraints:** `UNIQUE(exchange_code)`
- **Indexes:** `UNIQUE(exchange_code)`
- **Cardinality:** `1:N` -> `exchange_accounts`, `exchange_contract_specs`, `trading_fee_schedules`, `funding_rate_records`, `historical_candles`.

### 13. `instruments`
- **Purpose:** Canonical platform asset universe (`BTC`, `ETH`, `PAXG`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `symbol VARCHAR(16) NOT NULL` (`BTC`, `ETH`, `PAXG`), `asset_name VARCHAR(64) NOT NULL`, `asset_class ENUM('CRYPTO','COMMODITY_TOKEN') NOT NULL`, `is_supported BOOLEAN NOT NULL DEFAULT TRUE`
- **Constraints:** `UNIQUE(symbol)`
- **Indexes:** `idx_instruments_supported (is_supported, symbol)`
- **Cardinality:** `1:1` -> `instrument_metadata`; `1:N` -> `exchange_contract_specs`, `strategy_instruments`, `orders`, `positions`, `historical_candles`.

### 14. `exchange_contract_specs`
- **Purpose:** Parameterized, effective-dated futures contract rules per `(exchange, instrument)` supporting `LINEAR`, `INVERSE`, and `OTHER_SUPPORTED` calculation models — explicitly distinct across BTC, ETH, and PAXG, and marked unverified until Phase 17 exchange validation.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:**
  - `exchange_symbol VARCHAR(48) NOT NULL` (pending Phase 17 verification; never claimed live-supported before verification)
  - `contract_type ENUM('LINEAR','INVERSE','OTHER_SUPPORTED') NOT NULL`
  - `pnl_formula_code VARCHAR(48) NOT NULL DEFAULT 'STANDARD'` (parameterized calculation selector for `OTHER_SUPPORTED`)
  - `base_currency VARCHAR(16) NOT NULL`
  - `quote_currency VARCHAR(16) NOT NULL`
  - `price_denomination VARCHAR(16) NOT NULL`
  - `settlement_currency VARCHAR(16) NOT NULL`
  - `fee_denomination VARCHAR(16) NOT NULL`
  - `funding_denomination VARCHAR(16) NOT NULL`
  - `contract_multiplier DECIMAL(28,12) NOT NULL`
  - `tick_size DECIMAL(24,8) NOT NULL`
  - `lot_size DECIMAL(28,12) NOT NULL`
  - `min_order_qty DECIMAL(28,12) NOT NULL`
  - `initial_margin_rate DECIMAL(10,6) NOT NULL`
  - `maintenance_margin_rate DECIMAL(10,6) NOT NULL`
  - `max_exchange_leverage DECIMAL(10,4) NOT NULL`
  - `supported_order_types_json JSON NOT NULL`
  - `supports_conditional_stop BOOLEAN NOT NULL`
  - `supports_reduce_only BOOLEAN NOT NULL`
  - `spec_verified BOOLEAN NOT NULL DEFAULT FALSE`
  - `effective_from_utc DATETIME(6) NOT NULL`
  - `effective_to_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(exchange_id, instrument_id, exchange_symbol, effective_from_utc)`, `CHECK(contract_multiplier > 0 AND tick_size > 0 AND lot_size > 0 AND min_order_qty > 0)`, `CHECK(maintenance_margin_rate > 0 AND initial_margin_rate >= maintenance_margin_rate)`
- **Indexes:** `idx_contract_active (exchange_id, instrument_id, effective_to_utc)`
- **Cardinality:** `N:1` -> `exchanges`, `instruments`; `1:N` -> `orders`, `backtest_configurations`.

### 15. `instrument_metadata`
- **Purpose:** Display metadata, default correlation clustering, and UI color tags (`BTC`, `ETH`, `PAXG`).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `instrument_id -> instruments.id (ON DELETE CASCADE)`
- **Key Columns:** `instrument_id BIGINT UNSIGNED NOT NULL`, `pair_display VARCHAR(32) NOT NULL`, `correlation_group VARCHAR(32) NOT NULL`, `chart_hex_color CHAR(7) NOT NULL`, `price_display_decimals TINYINT UNSIGNED NOT NULL`, `qty_display_decimals TINYINT UNSIGNED NOT NULL`
- **Constraints:** `UNIQUE(instrument_id)`
- **Indexes:** `idx_inst_meta_group (correlation_group)`
- **Cardinality:** `1:1` -> `instruments`.

### 16. `trading_fee_schedules`
- **Purpose:** Effective-dated maker/taker fee rates and VIP tier configurations per exchange and instrument.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `tier_code VARCHAR(32) NOT NULL`, `maker_fee_bps DECIMAL(12,6) NOT NULL`, `taker_fee_bps DECIMAL(12,6) NOT NULL`, `effective_from_utc DATETIME(6) NOT NULL`, `effective_to_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(exchange_id, instrument_id, tier_code, effective_from_utc)`, `CHECK(taker_fee_bps >= 0)`
- **Indexes:** `idx_fee_sched_active (exchange_id, instrument_id, effective_to_utc)`
- **Cardinality:** `N:1` -> `exchanges`, `instruments`.

### 17. `funding_rate_records`
- **Purpose:** Historical and live periodic funding rate snapshots for perpetual futures.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `market_data_source_id -> market_data_sources.id (ON DELETE RESTRICT)`
- **Key Columns:** `funding_interval_hours TINYINT UNSIGNED NOT NULL DEFAULT 8`, `funding_rate DECIMAL(12,8) NOT NULL`, `mark_price DECIMAL(24,8) NOT NULL`, `funding_timestamp_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(exchange_id, instrument_id, funding_timestamp_utc)`
- **Indexes:** `idx_funding_inst_time (instrument_id, funding_timestamp_utc DESC)`
- **Cardinality:** `N:1` -> `exchanges`, `instruments`, `market_data_sources`; `1:N` -> `funding_records`.

### 18. `market_data_sources`
- **Purpose:** Provenance registry for OHLCV, funding, and ticker feeds (`DELTA_INDIA_REST`, `DELTA_INDIA_WS`, `PARQUET_ARCHIVE`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `source_code VARCHAR(48) NOT NULL`, `source_type ENUM('EXCHANGE_REST','EXCHANGE_WS','PARQUET_LOCAL') NOT NULL`, `priority TINYINT UNSIGNED NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`, `notes VARCHAR(255) NULL`
- **Constraints:** `UNIQUE(source_code)`
- **Indexes:** `idx_mds_active (is_active, priority)`
- **Cardinality:** `1:N` -> `historical_data_jobs`, `historical_candles`, `funding_rate_records`, `backtest_runs`, `research_experiments`.

---

## Domain C — Strategy Management (`8` Tables)

### 19. `strategies`
- **Purpose:** Logical parent identity for an operator trading strategy across its version history.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `owner_user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `slug VARCHAR(80) NOT NULL`, `name VARCHAR(120) NOT NULL`, `description TEXT NULL`, `archived_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(owner_user_id, slug)`
- **Indexes:** `idx_strategies_owner (owner_user_id, archived_at_utc)`
- **Cardinality:** `N:1` -> `users`; `1:N` -> `strategy_versions`.

### 20. `strategy_versions`
- **Purpose:** Immutable versioned specification (`v1.0.0`, `v2.4.0`) enforced via DB update-guard triggers, role permissions, canonical `spec_sha256` verification, and mandatory fork-on-modify (`parent_version_id`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_id -> strategies.id (ON DELETE RESTRICT)`, `parent_version_id -> strategy_versions.id NULL (ON DELETE SET NULL)`, `created_by -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `version_semver VARCHAR(32) NOT NULL`, `version_number INT UNSIGNED NOT NULL`, `spec_sha256 CHAR(64) NOT NULL`, `dsl_spec_json JSON NOT NULL`, `lifecycle_state ENUM('DEVELOPMENT','BACKTESTING','VALIDATION','PAPER_TRADING','MANUAL_APPROVAL_PENDING','LIVE_APPROVED','LIVE_ACTIVE','PAUSED','RETIRED') NOT NULL DEFAULT 'DEVELOPMENT'`, `is_immutable BOOLEAN NOT NULL DEFAULT FALSE`, `locked_at_utc DATETIME(6) NULL`, `change_summary VARCHAR(255) NULL`
- **Constraints:** `UNIQUE(strategy_id, version_semver)`, `UNIQUE(strategy_id, version_number)`, `UNIQUE(strategy_id, spec_sha256)`, `CHECK((lifecycle_state = 'DEVELOPMENT') OR (is_immutable = TRUE AND locked_at_utc IS NOT NULL))`
- **Indexes:** `idx_sv_state (lifecycle_state, strategy_id)`, `idx_sv_sha (spec_sha256)`
- **Cardinality:** `N:1` -> `strategies`; `1:N` -> `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `backtest_runs`, `validation_runs`, `paper_trading_sessions`, `trading_sessions`, `signals`.

### 21. `strategy_parameters`
- **Purpose:** Typed tunable rules & parameters (`fastEma`, `adxThreshold`, stop ATR multiples) frozen with each version.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE CASCADE)`
- **Key Columns:** `param_key VARCHAR(64) NOT NULL`, `param_label VARCHAR(100) NOT NULL`, `param_type ENUM('INT','DECIMAL','STRING','BOOLEAN','JSON') NOT NULL`, `param_value VARCHAR(255) NOT NULL`
- **Constraints:** `UNIQUE(strategy_version_id, param_key)`
- **Indexes:** `idx_sp_ver (strategy_version_id)`
- **Cardinality:** `N:1` -> `strategy_versions`.

### 22. `strategy_instruments`
- **Purpose:** Instruments (`BTC`, `ETH`, `PAXG`) and allowed directions (`LONG`, `SHORT`, `BOTH`) bound to a strategy version.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE CASCADE)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:** `allowed_direction ENUM('LONG','SHORT','BOTH') NOT NULL`, `max_strategy_leverage DECIMAL(10,4) NOT NULL`
- **Constraints:** `UNIQUE(strategy_version_id, instrument_id)`, `CHECK(max_strategy_leverage >= 1.0000)`
- **Indexes:** `idx_si_inst (instrument_id, strategy_version_id)`
- **Cardinality:** `N:1` -> `strategy_versions`, `instruments`.

### 23. `strategy_timeframes`
- **Purpose:** Primary execution timeframe and multi-timeframe context intervals bound to a strategy version.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE CASCADE)`
- **Key Columns:** `timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL`, `tf_role ENUM('PRIMARY_EXECUTION','HTF_REGIME','LTF_TIMING') NOT NULL`, `lookback_bars INT UNSIGNED NOT NULL`
- **Constraints:** `UNIQUE(strategy_version_id, timeframe, tf_role)`, `CHECK(lookback_bars > 0)`
- **Indexes:** `idx_stf_ver (strategy_version_id)`
- **Cardinality:** `N:1` -> `strategy_versions`; `1:N` -> `strategy_indicators`.

### 24. `strategy_indicators`
- **Purpose:** Deterministic indicator definitions (`EMA`, `RSI`, `ATR`, `BBANDS`, `ADX`) anchored to explicit strategy timeframes.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE CASCADE)`, `strategy_timeframe_id -> strategy_timeframes.id (ON DELETE CASCADE)`
- **Key Columns:** `indicator_alias VARCHAR(64) NOT NULL`, `indicator_code VARCHAR(32) NOT NULL`, `params_json JSON NOT NULL`
- **Constraints:** `UNIQUE(strategy_version_id, indicator_alias)`
- **Indexes:** `idx_sind_tf (strategy_timeframe_id)`
- **Cardinality:** `N:1` -> `strategy_versions`, `strategy_timeframes`.

### 25. `strategy_lifecycle_events`
- **Purpose:** Chronological state transition history for strategy versions (`DEVELOPMENT` -> `BACKTESTING` -> ... -> `RETIRED`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `actor_user_id -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `from_state VARCHAR(40) NULL`, `to_state VARCHAR(40) NOT NULL`, `reason VARCHAR(255) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_sle_ver_time (strategy_version_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `strategy_versions`, `users`.

### 26. `strategy_deployment_records`
- **Purpose:** Formal deployment intents linking a validated version to Paper or Live targets (never auto-activating Live without `validation_approval_id`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `requested_by -> users.id (ON DELETE RESTRICT)`, `approved_by -> users.id NULL (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `target_mode ENUM('PAPER','LIVE') NOT NULL`, `deployment_status ENUM('REQUESTED','ACTIVE','PAUSED','HALTED','RETIRED','REJECTED') NOT NULL`, `approved_at_utc DATETIME(6) NULL`, `notes VARCHAR(500) NULL`
- **Constraints:** `CHECK((target_mode = 'PAPER') OR (exchange_account_id IS NOT NULL))`
- **Indexes:** `idx_sdr_mode_status (target_mode, deployment_status, strategy_version_id)`
- **Cardinality:** `N:1` -> `strategy_versions`, `users`, `exchange_accounts`; `1:N` -> `trading_sessions`, `strategy_deployment_audit`.

---

## Domain D — Research & Backtesting (`10` Tables)

### 27. `research_experiments`
- **Purpose:** Saved feature/correlation/regime notebooks from Research Lab.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `market_data_source_id -> market_data_sources.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `title VARCHAR(140) NOT NULL`, `timeframe VARCHAR(16) NOT NULL`, `date_from_utc DATETIME(6) NOT NULL`, `date_to_utc DATETIME(6) NOT NULL`, `feature_config_json JSON NOT NULL`, `result_summary_json JSON NULL`, `status ENUM('QUEUED','RUNNING','COMPLETED','FAILED') NOT NULL`
- **Constraints:** `CHECK(date_to_utc > date_from_utc)`
- **Indexes:** `idx_re_user_created (user_id, created_at_utc DESC)`
- **Cardinality:** `N:1` -> `users`, `instruments`, `market_data_sources`, `strategy_versions`.

### 28. `historical_data_jobs`
- **Purpose:** Ingestion and Parquet archival jobs tracking data lineage and quality verification (1-year+ retention).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `market_data_source_id -> market_data_sources.id (ON DELETE RESTRICT)`, `triggered_by -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL`, `range_start_utc DATETIME(6) NOT NULL`, `range_end_utc DATETIME(6) NOT NULL`, `candles_fetched INT UNSIGNED NOT NULL DEFAULT 0`, `gap_count INT UNSIGNED NOT NULL DEFAULT 0`, `data_quality_status ENUM('VERIFIED','GAPS_DETECTED','STALE','FAILED') NOT NULL`, `parquet_archive_uri VARCHAR(512) NULL`, `parquet_sha256 CHAR(64) NULL`, `job_status ENUM('QUEUED','RUNNING','COMPLETED','FAILED') NOT NULL`
- **Constraints:** `CHECK(range_end_utc > range_start_utc)`
- **Indexes:** `idx_hdj_inst_tf (instrument_id, timeframe, range_end_utc)`
- **Cardinality:** `N:1` -> `exchanges`, `instruments`, `market_data_sources`, `users`; `1:N` -> `historical_candles`.

### 29. `historical_candles`
- **Purpose:** Hot MySQL OHLCV cache and provenance metadata paired with long-term Parquet archive references.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `market_data_source_id -> market_data_sources.id (ON DELETE RESTRICT)`, `historical_data_job_id -> historical_data_jobs.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL`, `open_time_utc DATETIME(6) NOT NULL`, `close_time_utc DATETIME(6) NOT NULL`, `open_price DECIMAL(24,8) NOT NULL`, `high_price DECIMAL(24,8) NOT NULL`, `low_price DECIMAL(24,8) NOT NULL`, `close_price DECIMAL(24,8) NOT NULL`, `volume DECIMAL(28,12) NOT NULL`, `is_closed BOOLEAN NOT NULL DEFAULT TRUE`, `quality_flag ENUM('CLEAN','INTERPOLATED_DISABLED_GAP','SUSPECT') NOT NULL DEFAULT 'CLEAN'`, `archived_in_parquet BOOLEAN NOT NULL DEFAULT FALSE`
- **Constraints:** `UNIQUE(exchange_id, instrument_id, timeframe, open_time_utc)`, `CHECK(high_price >= low_price AND volume >= 0)`
- **Indexes:** `idx_hc_lookup (instrument_id, timeframe, open_time_utc DESC)`
- **Cardinality:** `N:1` -> `exchanges`, `instruments`, `market_data_sources`, `historical_data_jobs`.

### 30. `backtest_runs`
- **Purpose:** Asynchronous backtest execution headers dispatched via RabbitMQ to Python Quant Engine.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `requested_by -> users.id (ON DELETE RESTRICT)`, `market_data_source_id -> market_data_sources.id (ON DELETE RESTRICT)`
- **Key Columns:** `status ENUM('QUEUED','RUNNING','COMPLETED','FAILED','CANCELLED') NOT NULL`, `parquet_dataset_ref VARCHAR(512) NULL`, `correlation_id VARCHAR(64) NOT NULL`, `started_at_utc DATETIME(6) NULL`, `completed_at_utc DATETIME(6) NULL`, `error_message VARCHAR(500) NULL`
- **Constraints:** `UNIQUE(correlation_id)`
- **Indexes:** `idx_bt_ver_status (strategy_version_id, status, created_at_utc DESC)`
- **Cardinality:** `N:1` -> `strategy_versions`, `users`, `market_data_sources`; `1:1` -> `backtest_configurations`, `backtest_metrics`; `1:N` -> `backtest_trades`, `backtest_equity_snapshots`, `validation_runs`.

### 31. `backtest_configurations`
- **Purpose:** Exact cost, margin, date window, and sizing parameters frozen per backtest run (capital parameterized, never hardcoded).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `backtest_run_id -> backtest_runs.id (ON DELETE CASCADE)`, `exchange_contract_spec_id -> exchange_contract_specs.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `start_date_utc DATETIME(6) NOT NULL`, `end_date_utc DATETIME(6) NOT NULL`, `simulated_starting_equity DECIMAL(24,8) NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `maker_fee_bps DECIMAL(12,6) NOT NULL`, `taker_fee_bps DECIMAL(12,6) NOT NULL`, `slippage_bps DECIMAL(12,6) NOT NULL`, `include_funding BOOLEAN NOT NULL DEFAULT TRUE`, `risk_per_trade_pct DECIMAL(10,4) NOT NULL`, `max_leverage DECIMAL(10,4) NOT NULL`
- **Constraints:** `UNIQUE(backtest_run_id)`, `CHECK(simulated_starting_equity > 0 AND end_date_utc > start_date_utc)`
- **Indexes:** `UNIQUE(backtest_run_id)`
- **Cardinality:** `1:1` -> `backtest_runs`; `N:1` -> `exchange_contract_specs`.

### 32. `backtest_metrics`
- **Purpose:** Summary Net P&L, fee/funding drag, drawdown, and risk-adjusted metrics per completed backtest.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `backtest_run_id -> backtest_runs.id (ON DELETE CASCADE)`
- **Key Columns:** `gross_pnl DECIMAL(24,8) NOT NULL`, `total_fees DECIMAL(24,8) NOT NULL`, `total_funding DECIMAL(24,8) NOT NULL`, `total_slippage DECIMAL(24,8) NOT NULL`, `net_pnl DECIMAL(24,8) NOT NULL`, `net_return_pct DECIMAL(10,4) NOT NULL`, `sharpe_ratio DECIMAL(10,4) NOT NULL`, `sortino_ratio DECIMAL(10,4) NOT NULL`, `calmar_ratio DECIMAL(10,4) NOT NULL`, `profit_factor DECIMAL(10,4) NOT NULL`, `max_drawdown_pct DECIMAL(10,4) NOT NULL`, `win_rate_pct DECIMAL(10,4) NOT NULL`, `total_trades INT UNSIGNED NOT NULL`
- **Constraints:** `UNIQUE(backtest_run_id)`
- **Indexes:** `UNIQUE(backtest_run_id)`
- **Cardinality:** `1:1` -> `backtest_runs`.

### 33. `backtest_trades`
- **Purpose:** Simulated trade-by-trade ledger generated by Python Backtest Simulator (`analytical_slippage_vs_req` is informational; execution `exit_price` / `entry_price` already incorporate simulated slippage).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `backtest_run_id -> backtest_runs.id (ON DELETE CASCADE)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:** `trade_seq INT UNSIGNED NOT NULL`, `side ENUM('LONG','SHORT') NOT NULL`, `contract_type ENUM('LINEAR','INVERSE','OTHER_SUPPORTED') NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `entry_time_utc DATETIME(6) NOT NULL`, `exit_time_utc DATETIME(6) NOT NULL`, `entry_price DECIMAL(24,8) NOT NULL`, `exit_price DECIMAL(24,8) NOT NULL`, `quantity DECIMAL(28,12) NOT NULL`, `gross_pnl DECIMAL(24,8) NOT NULL`, `fee_cost DECIMAL(24,8) NOT NULL`, `funding_cost DECIMAL(24,8) NOT NULL`, `analytical_slippage_vs_req DECIMAL(24,8) NOT NULL DEFAULT 0`, `net_pnl DECIMAL(24,8) NOT NULL`, `exit_reason VARCHAR(64) NOT NULL`
- **Constraints:** `UNIQUE(backtest_run_id, trade_seq)`
- **Indexes:** `idx_btt_run_entry (backtest_run_id, entry_time_utc)`
- **Cardinality:** `N:1` -> `backtest_runs`, `instruments`.

### 34. `backtest_equity_snapshots`
- **Purpose:** Time-series cumulative Net P&L and drawdown points for rendering Backtesting Net P&L charts.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `backtest_run_id -> backtest_runs.id (ON DELETE CASCADE)`
- **Key Columns:** `snapshot_time_utc DATETIME(6) NOT NULL`, `equity DECIMAL(24,8) NOT NULL`, `cumulative_net_pnl DECIMAL(24,8) NOT NULL`, `drawdown_pct DECIMAL(10,4) NOT NULL`
- **Constraints:** `UNIQUE(backtest_run_id, snapshot_time_utc)`
- **Indexes:** `idx_bte_run_time (backtest_run_id, snapshot_time_utc)`
- **Cardinality:** `N:1` -> `backtest_runs`.

### 35. `walk_forward_runs`
- **Purpose:** Walk-forward rolling/anchored optimization & out-of-sample split evaluations.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `requested_by -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `split_method ENUM('ROLLING','ANCHORED') NOT NULL`, `fold_count SMALLINT UNSIGNED NOT NULL`, `in_sample_days SMALLINT UNSIGNED NOT NULL`, `out_of_sample_days SMALLINT UNSIGNED NOT NULL`, `stability_score DECIMAL(10,4) NULL`, `status ENUM('QUEUED','RUNNING','COMPLETED','FAILED') NOT NULL`
- **Constraints:** `CHECK(fold_count >= 2)`
- **Indexes:** `idx_wf_ver (strategy_version_id, created_at_utc DESC)`
- **Cardinality:** `N:1` -> `strategy_versions`, `users`; `1:N` -> `out_of_sample_results`.

### 36. `out_of_sample_results`
- **Purpose:** Per-fold out-of-sample performance metrics proving strategy resilience on unseen bars.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `walk_forward_run_id -> walk_forward_runs.id (ON DELETE CASCADE)`, `backtest_run_id -> backtest_runs.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `fold_index SMALLINT UNSIGNED NOT NULL`, `oos_start_utc DATETIME(6) NOT NULL`, `oos_end_utc DATETIME(6) NOT NULL`, `oos_net_pnl DECIMAL(24,8) NOT NULL`, `oos_sharpe DECIMAL(10,4) NOT NULL`, `oos_profit_factor DECIMAL(10,4) NOT NULL`, `oos_max_drawdown_pct DECIMAL(10,4) NOT NULL`, `oos_trades_count INT UNSIGNED NOT NULL`, `passed_fold BOOLEAN NOT NULL`
- **Constraints:** `UNIQUE(walk_forward_run_id, fold_index)`
- **Indexes:** `idx_oos_wf (walk_forward_run_id, passed_fold)`
- **Cardinality:** `N:1` -> `walk_forward_runs`, `backtest_runs`.

---

## Domain E — Strategy Validation (`6` Tables)

### 37. `validation_runs`
- **Purpose:** Formal pre-paper/pre-live quantitative validation workflow (`PASS`, `FAIL`, `INCOMPLETE`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `backtest_run_id -> backtest_runs.id NULL (ON DELETE RESTRICT)`, `initiated_by -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `validation_stage ENUM('QUANT_GATE','PAPER_QUALIFICATION','PRE_LIVE_REVIEW') NOT NULL`, `overall_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL DEFAULT 'INCOMPLETE'`, `completed_at_utc DATETIME(6) NULL`
- **Constraints:** None.
- **Indexes:** `idx_val_ver_outcome (strategy_version_id, overall_outcome, created_at_utc DESC)`
- **Cardinality:** `N:1` -> `strategy_versions`, `backtest_runs`, `users`; `1:N` -> `validation_checks`, `validation_evidence`, `validation_approvals`, `validation_failures`; `1:1` -> `validation_results`.

### 38. `validation_checks`
- **Purpose:** Individual rule checks inside a validation run (Walk-Forward, Monte Carlo, Cost Shock, Min Paper Days, Min Paper Trades, PF, Max DD).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `validation_run_id -> validation_runs.id (ON DELETE CASCADE)`
- **Key Columns:** `check_code VARCHAR(48) NOT NULL`, `check_name VARCHAR(120) NOT NULL`, `threshold_value VARCHAR(64) NOT NULL`, `observed_value VARCHAR(64) NULL`, `check_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL`, `detail VARCHAR(500) NULL`
- **Constraints:** `UNIQUE(validation_run_id, check_code)`
- **Indexes:** `idx_vc_outcome (validation_run_id, check_outcome)`
- **Cardinality:** `N:1` -> `validation_runs`; `1:N` -> `validation_evidence`, `validation_failures`.

### 39. `validation_results`
- **Purpose:** Consolidated qualification verdict persisting exact configurable defaults (`60` paper days, `50` paper trades, `PF >= 1.50`, `Max DD <= 8%`).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `validation_run_id -> validation_runs.id (ON DELETE CASCADE)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`
- **Key Columns:**
  - `overall_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL`
  - `req_min_paper_days INT UNSIGNED NOT NULL DEFAULT 60`
  - `req_min_paper_trades INT UNSIGNED NOT NULL DEFAULT 50`
  - `req_min_profit_factor DECIMAL(10,4) NOT NULL DEFAULT 1.5000`
  - `req_max_drawdown_pct DECIMAL(10,4) NOT NULL DEFAULT 8.0000`
  - `actual_paper_days INT UNSIGNED NOT NULL DEFAULT 0`
  - `actual_paper_trades INT UNSIGNED NOT NULL DEFAULT 0`
  - `actual_profit_factor DECIMAL(10,4) NULL`
  - `actual_max_drawdown_pct DECIMAL(10,4) NULL`
  - `monte_carlo_p95_dd_pct DECIMAL(10,4) NULL`
  - `eligible_for_manual_live_review BOOLEAN NOT NULL DEFAULT FALSE`
- **Constraints:** `UNIQUE(validation_run_id)`, `CHECK((overall_outcome = 'PASS') OR (eligible_for_manual_live_review = FALSE))`
- **Indexes:** `idx_vr_ver_eligible (strategy_version_id, eligible_for_manual_live_review)`
- **Cardinality:** `1:1` -> `validation_runs`; `N:1` -> `strategy_versions`.

### 40. `validation_evidence`
- **Purpose:** Immutable statistical snapshots (Monte Carlo distributions, slippage stress curves) supporting each check.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `validation_run_id -> validation_runs.id (ON DELETE CASCADE)`, `validation_check_id -> validation_checks.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `evidence_type VARCHAR(48) NOT NULL`, `payload_json JSON NOT NULL`, `payload_sha256 CHAR(64) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_ve_run (validation_run_id)`
- **Cardinality:** `N:1` -> `validation_runs`, `validation_checks`.

### 41. `validation_approvals`
- **Purpose:** Explicit human administrator sign-off required before any `PASS` strategy version may enter live deployment.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `validation_run_id -> validation_runs.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `approved_by_user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `approval_decision ENUM('APPROVED','REJECTED','REVOKED') NOT NULL`, `two_factor_verified BOOLEAN NOT NULL`, `justification VARCHAR(500) NOT NULL`, `decided_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK((approval_decision <> 'APPROVED') OR (two_factor_verified = TRUE))`
- **Indexes:** `idx_va_ver_decision (strategy_version_id, approval_decision, decided_at_utc DESC)`
- **Cardinality:** `N:1` -> `validation_runs`, `strategy_versions`, `users`.

### 42. `validation_failures`
- **Purpose:** Structured audit breakdown of failed/incomplete criteria blocking promotion.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `validation_run_id -> validation_runs.id (ON DELETE CASCADE)`, `validation_check_id -> validation_checks.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `failure_code VARCHAR(48) NOT NULL`, `severity ENUM('BLOCKER','WARNING') NOT NULL`, `reason_detail VARCHAR(500) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_vf_run (validation_run_id)`
- **Cardinality:** `N:1` -> `validation_runs`, `validation_checks`.

---

## Domain F — Paper Trading (`7` Tables)

### 43. `paper_trading_sessions`
- **Purpose:** Isolated virtual trading sessions bound strictly to `PAPER` portfolios; never submits live exchange orders.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `risk_configuration_id -> risk_configurations.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `session_status ENUM('RUNNING','PAUSED','STOPPED','HALTED_BY_RISK') NOT NULL`, `leverage DECIMAL(10,4) NOT NULL`, `risk_per_trade_pct DECIMAL(10,4) NOT NULL`, `started_at_utc DATETIME(6) NOT NULL`, `stopped_at_utc DATETIME(6) NULL`
- **Constraints:** `CHECK(leverage >= 1.0000 AND risk_per_trade_pct > 0)`
- **Indexes:** `idx_pts_status_ver (session_status, strategy_version_id)`, `idx_pts_portfolio (portfolio_id)`
- **Cardinality:** `N:1` -> `users`, `strategy_versions`, `risk_configurations`, `portfolios`; `1:N` -> `paper_orders`, `paper_positions`, `paper_transactions`, `paper_portfolio_snapshots`.

### 44. `paper_orders`
- **Purpose:** Simulated order lifecycle ledger completely separated from live `orders`.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `paper_trading_session_id -> paper_trading_sessions.id (ON DELETE RESTRICT)`, `signal_id -> signals.id NULL (ON DELETE SET NULL)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:** `client_order_id VARCHAR(64) NOT NULL`, `idempotency_key VARCHAR(128) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `direction ENUM('LONG','SHORT') NOT NULL`, `intent ENUM('ENTRY','EXIT','PROTECTIVE_STOP') NOT NULL`, `order_type ENUM('MARKET','LIMIT','STOP_LIMIT','STOP_MARKET') NOT NULL`, `quantity DECIMAL(28,12) NOT NULL`, `filled_quantity DECIMAL(28,12) NOT NULL DEFAULT 0`, `remaining_quantity DECIMAL(28,12) NOT NULL`, `requested_price DECIMAL(24,8) NOT NULL`, `simulated_avg_fill_price DECIMAL(24,8) NULL`, `status ENUM('CREATED','SUBMITTED','ACKNOWLEDGED','PARTIALLY_FILLED','FILLED','REJECTED','CANCELLED','EXPIRED') NOT NULL`, `rejection_reason VARCHAR(255) NULL`, `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `UNIQUE(client_order_id)`, `UNIQUE(idempotency_key)`, `CHECK(quantity > 0 AND filled_quantity >= 0 AND remaining_quantity >= 0)`
- **Indexes:** `idx_po_sess_status (paper_trading_session_id, status, created_at_utc DESC)`, `idx_po_corr (correlation_id)`
- **Cardinality:** `N:1` -> `paper_trading_sessions`, `signals`, `paper_positions`, `instruments`; `1:N` -> `paper_order_fills`, `paper_transactions`, `fee_records`.

### 45. `paper_order_fills`
- **Purpose:** Virtual partial/full fill slices determining paper fees and slippage.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `paper_order_id -> paper_orders.id (ON DELETE RESTRICT)`
- **Key Columns:** `fill_sequence SMALLINT UNSIGNED NOT NULL`, `fill_qty DECIMAL(28,12) NOT NULL`, `fill_price DECIMAL(24,8) NOT NULL`, `simulated_fee DECIMAL(24,8) NOT NULL`, `simulated_slippage_bps DECIMAL(12,6) NOT NULL`, `filled_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(paper_order_id, fill_sequence)`, `CHECK(fill_qty > 0 AND fill_price > 0 AND simulated_fee >= 0)`
- **Indexes:** `idx_pof_order_time (paper_order_id, filled_at_utc)`
- **Cardinality:** `N:1` -> `paper_orders`; `1:N` -> `fee_records`.

### 46. `paper_positions`
- **Purpose:** Simulated open and closed virtual positions distinguishing price-based gross P&L (`realized_gross_pnl` / `unrealized_gross_pnl`) from posted fees & funding (`posted_fees`, `posted_funding_signed`) and advisory slippage vs requested trigger.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `paper_trading_session_id -> paper_trading_sessions.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `direction ENUM('LONG','SHORT') NOT NULL`, `status ENUM('OPEN','CLOSING','CLOSED') NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `quantity DECIMAL(28,12) NOT NULL`, `entry_price DECIMAL(24,8) NOT NULL`, `mark_price DECIMAL(24,8) NOT NULL`, `exit_price DECIMAL(24,8) NULL`, `leverage DECIMAL(10,4) NOT NULL`, `realized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0`, `unrealized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_fees DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_funding_signed DECIMAL(24,8) NOT NULL DEFAULT 0`, `accrued_unposted_funding DECIMAL(24,8) NOT NULL DEFAULT 0`, `analytical_slippage_vs_req DECIMAL(24,8) NOT NULL DEFAULT 0`, `net_pnl_cumulative DECIMAL(24,8) NOT NULL DEFAULT 0`, `protective_stop_price DECIMAL(24,8) NULL`, `opened_at_utc DATETIME(6) NOT NULL`, `closed_at_utc DATETIME(6) NULL`, `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `CHECK(quantity >= 0 AND entry_price > 0)`
- **Indexes:** `idx_pp_status_inst (status, instrument_id, portfolio_id)`
- **Cardinality:** `N:1` -> `paper_trading_sessions`, `strategy_versions`, `instruments`, `portfolios`; `1:N` -> `paper_orders`, `paper_transactions`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `funding_records`, `leverage_history`.

### 47. `paper_transactions`
- **Purpose:** Append-only virtual cashflow & trading-P&L ledger (`REALIZED_GROSS_PNL`, `FEE`, `FUNDING`, `VIRTUAL_SEED`, `CORRECTION_REVERSAL`) inside paper sandbox under **Option A (Independent Ledger Reversals)**. Does not hold margin lock/release entries (`signed_amount_settlement` only); `VIRTUAL_SEED` and its reversals carry `counts_toward_trading_pnl = FALSE`. Preserves original rows forever; reversing an entry here does not implicitly alter `portfolio_transactions`.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `paper_trading_session_id -> paper_trading_sessions.id (ON DELETE RESTRICT)`, `paper_order_id -> paper_orders.id NULL (ON DELETE RESTRICT)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`, `reversal_of_tx_id -> paper_transactions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `tx_type ENUM('REALIZED_GROSS_PNL','FEE','FUNDING','CORRECTION_REVERSAL','VIRTUAL_SEED') NOT NULL`, `reversed_tx_type ENUM('REALIZED_GROSS_PNL','FEE','FUNDING','VIRTUAL_SEED') NULL`, `counts_toward_trading_pnl BOOLEAN NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `signed_amount_settlement DECIMAL(24,8) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `CHECK((tx_type <> 'VIRTUAL_SEED') OR (signed_amount_settlement > 0))`, `CHECK((tx_type = 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NOT NULL AND reversed_tx_type IS NOT NULL) OR (tx_type <> 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NULL AND reversed_tx_type IS NULL))`, `CHECK((tx_type = 'VIRTUAL_SEED' AND counts_toward_trading_pnl = FALSE) OR (tx_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE) OR (tx_type = 'CORRECTION_REVERSAL' AND ((reversed_tx_type = 'VIRTUAL_SEED' AND counts_toward_trading_pnl = FALSE) OR (reversed_tx_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE))))` *(zero-value original trading/fee/funding events and their exact `-0 = 0` reversals remain valid and auditable; cross-row invariants — `orig` exists via FK & is not `CORRECTION_REVERSAL`, not already reversed, `reversed_tx_type = orig.tx_type`, matching `(portfolio_id, paper_trading_session_id, settlement_currency)`, and `signed_amount_settlement = -orig.signed_amount_settlement` — enforced via `BEFORE INSERT` trigger + Java ACID tx)*
- **Indexes:** `idx_ptx_port_time (portfolio_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `paper_trading_sessions`, `paper_orders`, `paper_positions`, self (`reversal_of_tx_id`).

### 48. `paper_portfolio_snapshots`
- **Purpose:** Periodic virtual equity, margin utilization, and gross unrealized P&L curve points for Paper Trading analytics.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `paper_trading_session_id -> paper_trading_sessions.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `reporting_currency VARCHAR(16) NOT NULL`, `virtual_cash_balance DECIMAL(24,8) NOT NULL`, `virtual_equity DECIMAL(24,8) NOT NULL`, `used_margin DECIMAL(24,8) NOT NULL`, `free_margin DECIMAL(24,8) NOT NULL`, `unrealized_gross_pnl DECIMAL(24,8) NOT NULL`, `realized_net_pnl_cumulative DECIMAL(24,8) NOT NULL`, `captured_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_pps_port_time (portfolio_id, captured_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `paper_trading_sessions`.

### 49. `paper_daily_pnl`
- **Purpose:** Pre-aggregated daily virtual net P&L summaries derived strictly on the `00:00:00 Asia/Kolkata` (`18:30:00 UTC`) calendar cutoff, using gross unrealized delta + realized gross - posted fees + signed posted funding.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `pnl_date DATE NOT NULL` (`Asia/Kolkata` calendar day), `settlement_currency VARCHAR(16) NOT NULL`, `realized_gross_pnl DECIMAL(24,8) NOT NULL`, `unrealized_gross_delta DECIMAL(24,8) NOT NULL`, `posted_trading_fees DECIMAL(24,8) NOT NULL`, `posted_funding_signed DECIMAL(24,8) NOT NULL`, `net_pnl DECIMAL(24,8) NOT NULL`, `trades_count INT UNSIGNED NOT NULL`, `winning_trades INT UNSIGNED NOT NULL`
- **Constraints:** `UNIQUE(portfolio_id, pnl_date, settlement_currency)`
- **Indexes:** `idx_pdp_date (portfolio_id, pnl_date DESC)`
- **Cardinality:** `N:1` -> `portfolios`.

---

## Domain G — Live Execution (`11` Tables)

### 50. `signals`
- **Purpose:** Advisory signals emitted by Python Quantitative Engine; serves as traceable input to Paper or Live Risk Gates (never bypasses Java).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `risk_configuration_id -> risk_configurations.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `target_mode ENUM('PAPER','LIVE') NOT NULL`, `direction ENUM('LONG','SHORT') NOT NULL`, `intent ENUM('ENTRY','EXIT') NOT NULL`, `timeframe VARCHAR(16) NOT NULL`, `bar_close_time_utc DATETIME(6) NOT NULL`, `reference_price DECIMAL(24,8) NOT NULL`, `suggested_stop_price DECIMAL(24,8) NULL`, `idempotency_key VARCHAR(128) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `processing_status ENUM('RECEIVED','APPROVED','REJECTED','DUPLICATE_IGNORED') NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`
- **Indexes:** `idx_sig_ver_time (strategy_version_id, bar_close_time_utc DESC)`, `idx_sig_corr (correlation_id)`
- **Cardinality:** `N:1` -> `strategy_versions`, `instruments`, `risk_configurations`; `1:N` -> `orders`, `paper_orders`.

### 51. `trading_sessions`
- **Purpose:** Live execution sessions authorized explicitly by a `LIVE_APPROVAL` record (`validation_approvals` + `strategy_deployment_records`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`, `risk_configuration_id -> risk_configurations.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `strategy_deployment_record_id -> strategy_deployment_records.id (ON DELETE RESTRICT)`
- **Key Columns:** `session_status ENUM('READY','ACTIVE','PAUSED','HALTED','DISCONNECTED_HALT','STOPPED') NOT NULL DEFAULT 'READY'`, `started_at_utc DATETIME(6) NULL`, `stopped_at_utc DATETIME(6) NULL`
- **Constraints:** None.
- **Indexes:** `idx_ts_acct_status (exchange_account_id, session_status)`
- **Cardinality:** `N:1` -> `users`, `strategy_versions`, `exchange_accounts`, `risk_configurations`, `portfolios`, `strategy_deployment_records`; `1:N` -> `orders`, `positions`, `trade_transactions`.

### 52. `orders`
- **Purpose:** Authoritative live order state machine managed exclusively by Java Live Execution Service.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `trading_session_id -> trading_sessions.id (ON DELETE RESTRICT)`, `signal_id -> signals.id NULL (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `exchange_contract_spec_id -> exchange_contract_specs.id (ON DELETE RESTRICT)`, `initiated_by_user_id -> users.id NULL (ON DELETE RESTRICT)`
- **Key Columns:**
  - `client_order_id VARCHAR(64) NOT NULL`
  - `idempotency_key VARCHAR(128) NOT NULL`
  - `correlation_id VARCHAR(64) NOT NULL`
  - `direction ENUM('LONG','SHORT') NOT NULL`
  - `intent ENUM('AUTOMATED_ENTRY','MANUAL_ORDINARY_EXIT','PROTECTIVE_STOP','EMERGENCY_EXIT') NOT NULL`
  - `order_type ENUM('MARKET','LIMIT','STOP_LIMIT','STOP_MARKET') NOT NULL`
  - `reduce_only BOOLEAN NOT NULL DEFAULT FALSE`
  - `requested_quantity DECIMAL(28,12) NOT NULL`
  - `filled_quantity DECIMAL(28,12) NOT NULL DEFAULT 0`
  - `remaining_quantity DECIMAL(28,12) NOT NULL`
  - `requested_price DECIMAL(24,8) NOT NULL`
  - `avg_fill_price DECIMAL(24,8) NULL`
  - `status ENUM('CREATED','SUBMITTED','ACKNOWLEDGED','PARTIALLY_FILLED','FILLED','REJECTED','CANCELLED','EXPIRED','UNKNOWN') NOT NULL`
  - `rejection_reason VARCHAR(500) NULL`
  - `reconciliation_required BOOLEAN NOT NULL DEFAULT FALSE`
  - `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `UNIQUE(client_order_id)`, `UNIQUE(idempotency_key)`, `CHECK(requested_quantity > 0 AND filled_quantity >= 0 AND remaining_quantity >= 0)`, `CHECK((status <> 'UNKNOWN') OR (reconciliation_required = TRUE))`
- **Indexes:** `idx_ord_status_created (status, created_at_utc DESC)`, `idx_ord_acct_inst_status (exchange_account_id, instrument_id, status)`, `idx_ord_corr (correlation_id)`, `idx_ord_sess (trading_session_id)`
- **Cardinality:** `N:1` -> `trading_sessions`, `signals`, `positions`, `exchange_accounts`, `instruments`, `exchange_contract_specs`, `users`; `1:N` -> `order_fills`, `execution_events`, `order_reconciliation_records`, `trade_transactions`, `fee_records`, `risk_events`; `1:0..1` -> `exchange_order_mappings`, `protective_stops`.

### 53. `order_fills`
- **Purpose:** Exchange-confirmed partial or full fill executions linked to `orders` and `exchange_accounts`; source of truth for fill-derived execution fees and analytical slippage, guarded against duplicate event replay.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `order_id -> orders.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`
- **Key Columns:** `exchange_fill_id VARCHAR(128) NOT NULL`, `idempotency_key VARCHAR(128) NOT NULL` (`fill:{exchangeAccountId}:{exchangeFillId}`), `fill_quantity DECIMAL(28,12) NOT NULL`, `fill_price DECIMAL(24,8) NOT NULL`, `fee_amount DECIMAL(24,8) NOT NULL`, `fee_currency VARCHAR(16) NOT NULL`, `slippage_bps DECIMAL(12,6) NOT NULL DEFAULT 0`, `liquidity_role ENUM('MAKER','TAKER','UNKNOWN') NOT NULL`, `payload_sha256 CHAR(64) NOT NULL`, `filled_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(exchange_account_id, exchange_fill_id)`, `UNIQUE(idempotency_key)`, `CHECK(fill_quantity > 0 AND fill_price > 0 AND fee_amount >= 0)`
- **Indexes:** `idx_of_order_time (order_id, filled_at_utc)`, `idx_of_acct_fill (exchange_account_id, exchange_fill_id)`
- **Cardinality:** `N:1` -> `orders`, `exchange_accounts`; `1:N` -> `trade_transactions`, `fee_records`.

### 54. `positions`
- **Purpose:** Authoritative live futures positions supporting manual exits, partial updates, protective stop links, parameterized contract math (`contract_type`, `settlement_currency`), and zero-double-counting gross vs posted cost tracking.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `trading_session_id -> trading_sessions.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `exchange_contract_spec_id -> exchange_contract_specs.id (ON DELETE RESTRICT)`
- **Key Columns:** `direction ENUM('LONG','SHORT') NOT NULL`, `status ENUM('OPEN','CLOSING','CLOSED','RECONCILING') NOT NULL`, `contract_type ENUM('LINEAR','INVERSE','OTHER_SUPPORTED') NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `contract_multiplier DECIMAL(28,12) NOT NULL`, `open_quantity DECIMAL(28,12) NOT NULL`, `avg_entry_price DECIMAL(24,8) NOT NULL`, `current_mark_price DECIMAL(24,8) NOT NULL`, `effective_leverage DECIMAL(10,4) NOT NULL`, `liquidation_price_est DECIMAL(24,8) NULL`, `realized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0`, `unrealized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_fees_settlement DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_funding_signed_settlement DECIMAL(24,8) NOT NULL DEFAULT 0`, `accrued_unposted_funding DECIMAL(24,8) NOT NULL DEFAULT 0`, `analytical_slippage_vs_req DECIMAL(24,8) NOT NULL DEFAULT 0`, `net_pnl_cumulative DECIMAL(24,8) NOT NULL DEFAULT 0`, `opened_at_utc DATETIME(6) NOT NULL`, `closed_at_utc DATETIME(6) NULL`, `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `CHECK(open_quantity >= 0 AND effective_leverage >= 1.0000 AND contract_multiplier > 0)`
- **Indexes:** `idx_pos_status_acct (status, exchange_account_id, instrument_id)`, `idx_pos_port (portfolio_id, status)`
- **Cardinality:** `N:1` -> `trading_sessions`, `strategy_versions`, `exchange_accounts`, `instruments`, `portfolios`, `exchange_contract_specs`; `1:N` -> `orders`, `position_events`, `trade_transactions`, `protective_stops`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `funding_records`, `leverage_history`.

### 55. `position_events`
- **Purpose:** Append-only lifecycle log for position opens, scale-ins, partial exits, manual exits, and protective stop adjustments.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `position_id -> positions.id (ON DELETE RESTRICT)`, `order_id -> orders.id NULL (ON DELETE RESTRICT)`, `actor_user_id -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `event_type ENUM('OPENED','INCREASED','REDUCED','MANUAL_EXIT_REQUESTED','STOP_UPDATED','CLOSED','EXCHANGE_SYNCED') NOT NULL`, `qty_delta DECIMAL(28,12) NOT NULL`, `detail VARCHAR(500) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_pe_pos_time (position_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `positions`, `orders`, `users`.

### 56. `trade_transactions`
- **Purpose:** Append-only live execution sub-ledger (`REALIZED_GROSS_PNL`, `TRADING_FEE`, `FUNDING_PAYMENT`, `CORRECTION_REVERSAL`) under **Option A (Independent Ledger Reversals)**. Does not carry deposits, withdrawals, or margin allocations; every entry and reversal affects the execution P&L/cash dimension in settlement `currency`. Reversing a `trade_transactions` row does not implicitly reverse `portfolio_transactions` (paired reversals are written explicitly in one Java ACID transaction when both ledgers are affected).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `trading_session_id -> trading_sessions.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `order_id -> orders.id NULL (ON DELETE RESTRICT)`, `order_fill_id -> order_fills.id NULL (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `reversal_of_tx_id -> trade_transactions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `tx_category ENUM('REALIZED_GROSS_PNL','TRADING_FEE','FUNDING_PAYMENT','CORRECTION_REVERSAL') NOT NULL`, `reversed_tx_category ENUM('REALIZED_GROSS_PNL','TRADING_FEE','FUNDING_PAYMENT') NULL`, `currency VARCHAR(16) NOT NULL`, `signed_amount DECIMAL(24,8) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `CHECK((tx_category = 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NOT NULL AND reversed_tx_category IS NOT NULL) OR (tx_category <> 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NULL AND reversed_tx_category IS NULL))` *(zero-value original execution events such as zero fees or break-even realized P&L and their exact `-0 = 0` reversals remain valid and auditable; cross-row invariants — `orig` exists via FK & is not `CORRECTION_REVERSAL`, not already reversed, `reversed_tx_category = orig.tx_category`, matching `(portfolio_id, trading_session_id, currency)`, and `signed_amount = -orig.signed_amount` — enforced via `BEFORE INSERT` trigger + Java ACID tx)*
- **Indexes:** `idx_tt_port_time (portfolio_id, occurred_at_utc DESC)`, `idx_tt_pos (position_id, tx_category)`
- **Cardinality:** `N:1` -> `trading_sessions`, `portfolios`, `orders`, `order_fills`, `positions`, self (`reversal_of_tx_id`).

### 57. `execution_events`
- **Purpose:** Immutable order state transition telemetry powering Orders & Executions Event Log.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `order_id -> orders.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`
- **Key Columns:** `previous_state VARCHAR(32) NULL`, `new_state VARCHAR(32) NOT NULL`, `event_severity ENUM('INFO','SUCCESS','WARNING','DANGER') NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `detail VARCHAR(500) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_ee_order_time (order_id, occurred_at_utc DESC)`, `idx_ee_sev_time (event_severity, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `orders`, `exchange_accounts`.

### 58. `order_reconciliation_records`
- **Purpose:** Tracks detection and mandatory resolution of `UNKNOWN` or mismatched orders before retry/trading resumes.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `order_id -> orders.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`, `resolved_by_user_id -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `reconciliation_reason ENUM('TIMEOUT_UNKNOWN','EXCHANGE_MISMATCH','RESTART_RECOVERY','DUPLICATE_SUSPECTED') NOT NULL`, `reconciliation_status ENUM('PENDING','IN_PROGRESS','RESOLVED_FILLED','RESOLVED_PARTIAL','RESOLVED_CANCELLED','ESCALATED') NOT NULL`, `exchange_query_payload JSON NULL`, `resolution_note VARCHAR(500) NULL`, `detected_at_utc DATETIME(6) NOT NULL`, `resolved_at_utc DATETIME(6) NULL`
- **Constraints:** None.
- **Indexes:** `idx_orr_status (reconciliation_status, exchange_account_id, detected_at_utc)`
- **Cardinality:** `N:1` -> `orders`, `exchange_accounts`, `users`.

### 59. `exchange_order_mappings`
- **Purpose:** Dedicated lookup table separating external exchange identifiers (`exchange_order_id`) from internal `orders`.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `order_id -> orders.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id (ON DELETE RESTRICT)`
- **Key Columns:** `exchange_order_id VARCHAR(128) NOT NULL`, `client_order_id VARCHAR(64) NOT NULL`, `exchange_raw_status VARCHAR(48) NULL`, `first_seen_at_utc DATETIME(6) NOT NULL`, `last_synced_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(order_id)`, `UNIQUE(exchange_account_id, exchange_order_id)`, `UNIQUE(exchange_account_id, client_order_id)`
- **Indexes:** `idx_eom_exch_order (exchange_order_id)`
- **Cardinality:** `1:1` -> `orders`; `N:1` -> `exchange_accounts`.

### 60. `protective_stops`
- **Purpose:** Authoritative `reduce_only` protective stop plans (`STOP_MARKET`, `STOP_LIMIT`, ATR trailing, break-even ratchet) tightly synchronized to `positions.open_quantity` so stop size never exceeds open exposure.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `position_id -> positions.id (ON DELETE RESTRICT)`, `active_stop_order_id -> orders.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `stop_method ENUM('FIXED','ATR_MULTIPLE','TRAILING_ATR','BREAK_EVEN_LOCK') NOT NULL`, `trigger_price DECIMAL(24,8) NOT NULL`, `limit_price DECIMAL(24,8) NULL`, `desired_quantity DECIMAL(28,12) NOT NULL`, `protected_quantity DECIMAL(28,12) NOT NULL`, `reduce_only BOOLEAN NOT NULL DEFAULT TRUE`, `stop_status ENUM('PENDING_PLACEMENT','ACTIVE','UPDATING','CANCELLING','TRIGGERED','CANCELLED','SYNC_FAILED','UNPROTECTED_ALERT') NOT NULL`, `trail_offset_value DECIMAL(24,8) NULL`, `break_even_armed BOOLEAN NOT NULL DEFAULT FALSE`, `retry_attempts SMALLINT UNSIGNED NOT NULL DEFAULT 0`, `last_sync_error VARCHAR(255) NULL`, `last_synced_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK(trigger_price > 0 AND desired_quantity >= 0 AND protected_quantity >= 0 AND reduce_only = TRUE)` (application + transaction guard ensures `protected_quantity <= positions.open_quantity`)
- **Indexes:** `idx_ps_pos_status (position_id, stop_status)`
- **Cardinality:** `N:1` -> `positions`, `orders`.

---

## Domain H — Portfolio & Financial Ledger (`11` Tables)

### 61. `portfolios`
- **Purpose:** Root accounting container strictly isolating `PAPER` virtual accounts from `LIVE` exchange-backed accounts and separating per-currency settlement balances from optional reporting-currency display.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `account_scope ENUM('PAPER','LIVE') NOT NULL`, `portfolio_name VARCHAR(80) NOT NULL`, `reporting_currency VARCHAR(16) NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`
- **Constraints:** `UNIQUE(user_id, account_scope, portfolio_name)`, `CHECK((account_scope = 'PAPER' AND exchange_account_id IS NULL) OR (account_scope = 'LIVE' AND exchange_account_id IS NOT NULL))`
- **Indexes:** `idx_port_user_scope (user_id, account_scope)`
- **Cardinality:** `N:1` -> `users`, `exchange_accounts`; `1:N` -> `portfolio_balances`, `portfolio_transactions`, `portfolio_snapshots`, `asset_allocations`, `daily_pnl`, `monthly_pnl`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `fee_records`, `funding_records`, `margin_snapshots`, `exposure_snapshots`.

### 62. `portfolio_balances`
- **Purpose:** Authoritative per-`(portfolio, currency)` balance bucket cleanly separating cash balance (`SUM(portfolio_transactions.signed_amount_settlement)`), locked margin (`SUM(portfolio_transactions.margin_delta_settlement)`), available cash balance (`cash_balance - locked_margin`), cumulative **net** realized trading P&L (`realized_net_pnl_cumulative`), current gross unrealized P&L, and total currency equity (`cash_balance + unrealized_gross_pnl_current`).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `currency VARCHAR(16) NOT NULL` (native settlement/wallet currency), `cash_balance DECIMAL(24,8) NOT NULL`, `locked_margin DECIMAL(24,8) NOT NULL`, `available_balance DECIMAL(24,8) NOT NULL`, `realized_net_pnl_cumulative DECIMAL(24,8) NOT NULL DEFAULT 0` (net of posted fees & signed funding; distinct from `daily_pnl.realized_gross_pnl`), `unrealized_gross_pnl_current DECIMAL(24,8) NOT NULL DEFAULT 0`, `total_equity_currency DECIMAL(24,8) NOT NULL`, `last_reconciled_tx_id BIGINT UNSIGNED NULL`, `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `UNIQUE(portfolio_id, currency)`, `CHECK(locked_margin >= 0 AND available_balance >= 0)`
- **Indexes:** `idx_pb_port (portfolio_id, currency)`
- **Cardinality:** `N:1` -> `portfolios`.

### 63. `portfolio_transactions`
- **Purpose:** Authoritative immutable cash & margin-allocation event ledger per `(portfolio, currency, account_scope)`. `MARGIN_LOCK` and `MARGIN_RELEASE` are pure balance-allocation events (`signed_amount_settlement = 0`, `margin_delta_settlement <> 0`), never cash flows or trading P&L; `DEPOSIT`/`WITHDRAWAL` carry `counts_toward_trading_pnl = FALSE`. Preserves original rows forever; `CORRECTION_REVERSAL` rows carry `reversed_entry_type` and mirror the original entry's category (`DEPOSIT`/`WITHDRAWAL` -> cash only, `counts_toward_trading_pnl = FALSE`; `REALIZED_GROSS_PNL`/`FEE`/`FUNDING` -> cash only, `counts_toward_trading_pnl = TRUE`; `MARGIN_LOCK`/`MARGIN_RELEASE` -> margin only, `signed_amount_settlement = 0`, `counts_toward_trading_pnl = FALSE`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `reversal_of_tx_id -> portfolio_transactions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `entry_type ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE','CORRECTION_REVERSAL') NOT NULL`, `reversed_entry_type ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE') NULL`, `counts_toward_trading_pnl BOOLEAN NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `signed_amount_settlement DECIMAL(24,8) NOT NULL`, `margin_delta_settlement DECIMAL(24,8) NOT NULL DEFAULT 0`, `cash_balance_after DECIMAL(24,8) NOT NULL`, `locked_margin_after DECIMAL(24,8) NOT NULL`, `available_balance_after DECIMAL(24,8) NOT NULL`, `reporting_currency VARCHAR(16) NULL`, `fx_rate_to_reporting DECIMAL(24,10) NULL`, `amount_reporting_equiv DECIMAL(24,8) NULL`, `reference_entity_type VARCHAR(48) NULL`, `reference_entity_id BIGINT UNSIGNED NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `UNIQUE(reversal_of_tx_id)`, `CHECK((entry_type = 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NOT NULL AND reversed_entry_type IS NOT NULL) OR (entry_type <> 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NULL AND reversed_entry_type IS NULL))`, `CHECK((entry_type = 'DEPOSIT' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement > 0 AND margin_delta_settlement = 0) OR (entry_type = 'WITHDRAWAL' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement < 0 AND margin_delta_settlement = 0) OR (entry_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE AND margin_delta_settlement = 0) OR (entry_type = 'MARGIN_LOCK' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0 AND margin_delta_settlement > 0) OR (entry_type = 'MARGIN_RELEASE' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0 AND margin_delta_settlement < 0) OR (entry_type = 'CORRECTION_REVERSAL'))`, `CHECK((entry_type <> 'CORRECTION_REVERSAL') OR (reversed_entry_type IN ('DEPOSIT','WITHDRAWAL') AND counts_toward_trading_pnl = FALSE AND margin_delta_settlement = 0) OR (reversed_entry_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE AND margin_delta_settlement = 0) OR (reversed_entry_type IN ('MARGIN_LOCK','MARGIN_RELEASE') AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0))` *(non-zero business restrictions apply to original `DEPOSIT`/`WITHDRAWAL`/`MARGIN_LOCK`/`MARGIN_RELEASE` events, never as a blanket reversal ban; zero-value trading/fee/funding originals and their exact `-0 = 0` reversals remain valid and auditable; cross-row invariants — `orig` exists via FK, `orig.entry_type <> 'CORRECTION_REVERSAL'`, not previously reversed via `UNIQUE(reversal_of_tx_id)`, `reversed_entry_type = orig.entry_type`, same `(portfolio_id, settlement_currency)` and account scope, and exact negation of `signed_amount_settlement`/`margin_delta_settlement` — are enforced by `BEFORE INSERT` trigger + Java ACID service tx; MySQL 8.0 `CHECK` constraints are single-row only and cannot inspect another row)*
- **Indexes:** `idx_ptran_port_curr_time (portfolio_id, settlement_currency, occurred_at_utc DESC)`, `idx_ptran_type_pnl (portfolio_id, counts_toward_trading_pnl, occurred_at_utc)`
- **Cardinality:** `N:1` -> `portfolios`, self (`reversal_of_tx_id`).

### 64. `portfolio_snapshots`
- **Purpose:** Time-series reporting-currency equity, cash, margin, and cumulative Net P&L snapshots powering Overview cumulative P&L charts (explicitly recording FX snapshot metadata when multi-currency conversion applies).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `reporting_currency VARCHAR(16) NOT NULL`, `cash_balance_reporting DECIMAL(24,8) NOT NULL`, `realized_net_pnl_reporting DECIMAL(24,8) NOT NULL`, `unrealized_gross_pnl_reporting DECIMAL(24,8) NOT NULL`, `total_equity_reporting DECIMAL(24,8) NOT NULL`, `available_margin_reporting DECIMAL(24,8) NOT NULL`, `used_margin_reporting DECIMAL(24,8) NOT NULL`, `cumulative_net_pnl_reporting DECIMAL(24,8) NOT NULL`, `fx_rates_snapshot_json JSON NULL`, `snapshot_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(portfolio_id, snapshot_at_utc)`
- **Indexes:** `idx_psnap_port_time (portfolio_id, snapshot_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`.

### 65. `asset_allocations`
- **Purpose:** Target and observed capital allocation weights across `BTC`, `ETH`, and `PAXG` (explicitly separate from Profit Contribution).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:** `target_weight_pct DECIMAL(10,4) NOT NULL`, `reporting_currency VARCHAR(16) NOT NULL`, `allocated_capital_reporting DECIMAL(24,8) NOT NULL`, `actual_weight_pct DECIMAL(10,4) NOT NULL`, `computed_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(portfolio_id, instrument_id)`, `CHECK(target_weight_pct >= 0 AND target_weight_pct <= 100)`
- **Indexes:** `idx_aa_port (portfolio_id)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`.

### 66. `realized_pnl_records`
- **Purpose:** Explicit realized trade closure P&L records attributing gross profit (`LINEAR`/`INVERSE`/`OTHER_SUPPORTED`), allocated entry/exit fees, allocated funding, and lifetime Net P&L in native settlement currency + reporting equivalent.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `closed_qty DECIMAL(28,12) NOT NULL`, `gross_realized_pnl DECIMAL(24,8) NOT NULL`, `allocated_fee_cost DECIMAL(24,8) NOT NULL`, `allocated_funding_signed DECIMAL(24,8) NOT NULL`, `analytical_slippage_vs_req DECIMAL(24,8) NOT NULL DEFAULT 0`, `net_realized_pnl_lifetime DECIMAL(24,8) NOT NULL`, `reporting_currency VARCHAR(16) NULL`, `net_realized_pnl_reporting DECIMAL(24,8) NULL`, `realized_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `CHECK((position_id IS NOT NULL AND paper_position_id IS NULL) OR (position_id IS NULL AND paper_position_id IS NOT NULL))`
- **Indexes:** `idx_rpr_port_inst_time (portfolio_id, instrument_id, realized_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`, `positions`, `paper_positions`.

### 67. `unrealized_pnl_snapshots`
- **Purpose:** Periodic mark-to-market snapshots separating `unrealized_gross_pnl` (used in period `daily_pnl` delta without double-counting posted costs) from advisory accrued/unposted funding and display-only net unrealized P&L.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `settlement_currency VARCHAR(16) NOT NULL`, `mark_price DECIMAL(24,8) NOT NULL`, `unrealized_gross_pnl DECIMAL(24,8) NOT NULL`, `posted_fees_and_funding_advisory DECIMAL(24,8) NOT NULL DEFAULT 0`, `accrued_unposted_funding DECIMAL(24,8) NOT NULL DEFAULT 0`, `unrealized_net_display DECIMAL(24,8) NOT NULL`, `captured_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK((position_id IS NOT NULL AND paper_position_id IS NULL) OR (position_id IS NULL AND paper_position_id IS NOT NULL))`
- **Indexes:** `idx_ups_port_time (portfolio_id, captured_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`, `positions`, `paper_positions`.

### 68. `daily_pnl`
- **Purpose:** Authoritative daily net P&L ledger keyed per `(portfolio, pnl_date, settlement_currency)` on the **locked `00:00:00 Asia/Kolkata` (`18:30:00 UTC`) boundary** (`RealizedGross + UnrealizedGrossDelta - PostedTradingFees + PostedFundingSigned`, deposits/withdrawals excluded).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `pnl_date DATE NOT NULL` (derived in `Asia/Kolkata` from UTC event times), `settlement_currency VARCHAR(16) NOT NULL`, `opening_cash_balance DECIMAL(24,8) NOT NULL`, `closing_cash_balance DECIMAL(24,8) NOT NULL`, `opening_equity DECIMAL(24,8) NOT NULL`, `closing_equity DECIMAL(24,8) NOT NULL`, `realized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0`, `unrealized_gross_delta DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_trading_fees DECIMAL(24,8) NOT NULL DEFAULT 0`, `posted_funding_signed DECIMAL(24,8) NOT NULL DEFAULT 0`, `net_pnl DECIMAL(24,8) NOT NULL`, `net_capital_flows DECIMAL(24,8) NOT NULL DEFAULT 0`, `reporting_currency VARCHAR(16) NULL`, `net_pnl_reporting_equiv DECIMAL(24,8) NULL`, `trades_count INT UNSIGNED NOT NULL DEFAULT 0`, `winning_trades INT UNSIGNED NOT NULL DEFAULT 0`, `losing_trades INT UNSIGNED NOT NULL DEFAULT 0`, `day_status ENUM('TRADED','NO_TRADES') NOT NULL`
- **Constraints:** `UNIQUE(portfolio_id, pnl_date, settlement_currency)`
- **Indexes:** `idx_dpnl_date (pnl_date, portfolio_id, settlement_currency)`
- **Cardinality:** `N:1` -> `portfolios`.

### 69. `monthly_pnl`
- **Purpose:** Reconciled monthly rollup per `(portfolio, settlement_currency)` derived strictly by unrounded summation of `daily_pnl` rows on the `Asia/Kolkata` calendar.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `pnl_year SMALLINT UNSIGNED NOT NULL`, `pnl_month TINYINT UNSIGNED NOT NULL`, `settlement_currency VARCHAR(16) NOT NULL`, `realized_gross_pnl DECIMAL(24,8) NOT NULL`, `unrealized_gross_delta DECIMAL(24,8) NOT NULL`, `total_posted_fees DECIMAL(24,8) NOT NULL`, `total_posted_funding_signed DECIMAL(24,8) NOT NULL`, `monthly_net_pnl DECIMAL(24,8) NOT NULL`, `trading_days INT UNSIGNED NOT NULL`, `profitable_days INT UNSIGNED NOT NULL`, `losing_days INT UNSIGNED NOT NULL`, `breakeven_days INT UNSIGNED NOT NULL`, `total_trades INT UNSIGNED NOT NULL`
- **Constraints:** `UNIQUE(portfolio_id, pnl_year, pnl_month, settlement_currency)`, `CHECK(pnl_month BETWEEN 1 AND 12)`, `CHECK(profitable_days + losing_days + breakeven_days = trading_days)`
- **Indexes:** `idx_mpnl_port_ym (portfolio_id, pnl_year DESC, pnl_month DESC)`
- **Cardinality:** `N:1` -> `portfolios`.

### 70. `fee_records`
- **Purpose:** Direct posted fee attribution linking every trading fee charge strictly to a fill record (`order_fills` or `paper_order_fills`), preserving native fee currency alongside optional reporting equivalent.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `order_id -> orders.id NULL (ON DELETE RESTRICT)`, `order_fill_id -> order_fills.id NULL (ON DELETE RESTRICT)`, `paper_order_id -> paper_orders.id NULL (ON DELETE RESTRICT)`, `paper_order_fill_id -> paper_order_fills.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `fee_currency VARCHAR(16) NOT NULL`, `fee_amount DECIMAL(24,8) NOT NULL`, `reporting_currency VARCHAR(16) NULL`, `fee_reporting_equiv DECIMAL(24,8) NULL`, `fee_role ENUM('MAKER','TAKER','LIQUIDATION','OTHER') NOT NULL`, `charged_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `CHECK(fee_amount >= 0)`, `CHECK((order_fill_id IS NOT NULL AND paper_order_fill_id IS NULL) OR (order_fill_id IS NULL AND paper_order_fill_id IS NOT NULL))`
- **Indexes:** `idx_fee_port_time (portfolio_id, charged_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `orders`, `order_fills`, `paper_orders`, `paper_order_fills`.

### 71. `funding_records`
- **Purpose:** Periodic posted funding cashflow records settled at funding intervals and bound to open positions; explicitly separates posted settlements from accrued unposted estimates.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`, `funding_rate_record_id -> funding_rate_records.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `idempotency_key VARCHAR(128) NOT NULL`, `funding_currency VARCHAR(16) NOT NULL`, `position_notional DECIMAL(24,8) NOT NULL`, `applied_rate DECIMAL(12,8) NOT NULL`, `signed_funding_amount DECIMAL(24,8) NOT NULL`, `reporting_currency VARCHAR(16) NULL`, `funding_reporting_equiv DECIMAL(24,8) NULL`, `settled_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `UNIQUE(idempotency_key)`, `CHECK((position_id IS NOT NULL AND paper_position_id IS NULL) OR (position_id IS NULL AND paper_position_id IS NOT NULL))`
- **Indexes:** `idx_fund_port_inst (portfolio_id, instrument_id, settled_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`, `positions`, `paper_positions`, `funding_rate_records`.

---

## Domain I — Risk Management (`11` Tables)

### 72. `risk_profiles`
- **Purpose:** Named operator risk presets (`Conservative`, `Balanced`, `Aggressive`).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `profile_code VARCHAR(32) NOT NULL`, `profile_name VARCHAR(80) NOT NULL`, `trading_mode ENUM('PAPER','LIVE') NOT NULL`, `is_default BOOLEAN NOT NULL DEFAULT FALSE`
- **Constraints:** `UNIQUE(user_id, profile_code, trading_mode)`
- **Indexes:** `idx_rp_user_mode (user_id, trading_mode)`
- **Cardinality:** `N:1` -> `users`; `1:N` -> `risk_configurations`.

### 73. `risk_configurations`
- **Purpose:** Versioned, auditable risk rule snapshots holding `%` risk-per-trade, dynamic leverage caps, daily loss limits (anchored to `00:00:00 Asia/Kolkata` cutoff), and emergency loss limits (no assumed capital).
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `risk_profile_id -> risk_profiles.id (ON DELETE RESTRICT)`, `updated_by_user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:**
  - `config_version INT UNSIGNED NOT NULL`
  - `is_active BOOLEAN NOT NULL DEFAULT TRUE`
  - `trading_day_timezone VARCHAR(32) NOT NULL DEFAULT 'Asia/Kolkata'`
  - `daily_cutoff_local_time TIME NOT NULL DEFAULT '00:00:00'`
  - `risk_per_trade_pct DECIMAL(10,4) NOT NULL`
  - `max_leverage DECIMAL(10,4) NOT NULL`
  - `dynamic_leverage_enabled BOOLEAN NOT NULL DEFAULT TRUE`
  - `daily_loss_limit_pct DECIMAL(10,4) NOT NULL`
  - `emergency_loss_limit_pct DECIMAL(10,4) NOT NULL`
  - `max_portfolio_drawdown_pct DECIMAL(10,4) NOT NULL`
  - `max_margin_utilization_pct DECIMAL(10,4) NOT NULL`
  - `min_liquidation_buffer_pct DECIMAL(10,4) NOT NULL`
  - `correlation_threshold DECIMAL(10,4) NOT NULL DEFAULT 0.7000`
  - `max_correlated_exposure_pct DECIMAL(10,4) NOT NULL`
  - `version BIGINT UNSIGNED NOT NULL DEFAULT 0`
- **Constraints:** `UNIQUE(risk_profile_id, config_version)`, `CHECK(trading_day_timezone = 'Asia/Kolkata' AND daily_cutoff_local_time = '00:00:00')`, `CHECK(risk_per_trade_pct > 0 AND max_leverage >= 1.0000 AND emergency_loss_limit_pct >= daily_loss_limit_pct)`
- **Indexes:** `idx_rc_active (risk_profile_id, is_active)`
- **Cardinality:** `N:1` -> `risk_profiles`, `users`; `1:N` -> `portfolio_risk_limits`, `strategy_risk_limits`, `instrument_risk_limits`, `risk_events`, `risk_violations`, `paper_trading_sessions`, `trading_sessions`, `signals`.

### 74. `portfolio_risk_limits`
- **Purpose:** Portfolio-wide gross/net exposure multiple, concurrent position count, and daily/emergency loss rules per `(risk_configuration, portfolio)`.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `risk_configuration_id -> risk_configurations.id (ON DELETE CASCADE)`, `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `max_concurrent_positions SMALLINT UNSIGNED NOT NULL`, `max_gross_notional_pct DECIMAL(10,4) NOT NULL`, `max_net_exposure_pct DECIMAL(10,4) NOT NULL`, `auto_flatten_on_emergency BOOLEAN NOT NULL DEFAULT FALSE`
- **Constraints:** `UNIQUE(risk_configuration_id, portfolio_id)`, `CHECK(max_concurrent_positions > 0 AND max_gross_notional_pct > 0)`
- **Indexes:** `idx_prl_port (portfolio_id)`
- **Cardinality:** `N:1` -> `risk_configurations`, `portfolios`.

### 75. `strategy_risk_limits`
- **Purpose:** Per-strategy-version exposure cap, max concurrent entries, and duplicate cooldown window.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `risk_configuration_id -> risk_configurations.id (ON DELETE CASCADE)`, `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`
- **Key Columns:** `max_strategy_allocation_pct DECIMAL(10,4) NOT NULL`, `max_strategy_leverage DECIMAL(10,4) NOT NULL`, `max_open_trades SMALLINT UNSIGNED NOT NULL`, `duplicate_cooldown_seconds INT UNSIGNED NOT NULL DEFAULT 90`
- **Constraints:** `UNIQUE(risk_configuration_id, strategy_version_id)`, `CHECK(max_strategy_leverage >= 1.0000)`
- **Indexes:** `idx_srl_ver (strategy_version_id)`
- **Cardinality:** `N:1` -> `risk_configurations`, `strategy_versions`.

### 76. `instrument_risk_limits`
- **Purpose:** Per-asset (`BTC`, `ETH`, `PAXG`) risk weights, max leverage, and slippage ceiling.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `risk_configuration_id -> risk_configurations.id (ON DELETE CASCADE)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`
- **Key Columns:** `max_instrument_exposure_pct DECIMAL(10,4) NOT NULL`, `max_instrument_leverage DECIMAL(10,4) NOT NULL`, `max_allowed_slippage_bps DECIMAL(12,6) NOT NULL`
- **Constraints:** `UNIQUE(risk_configuration_id, instrument_id)`, `CHECK(max_instrument_leverage >= 1.0000)`
- **Indexes:** `idx_irl_inst (instrument_id)`
- **Cardinality:** `N:1` -> `risk_configurations`, `instruments`.

### 77. `risk_events`
- **Purpose:** Immutable incident log of all risk gate denials, drawdown warnings, and limit breaches.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `risk_configuration_id -> risk_configurations.id (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id NULL (ON DELETE RESTRICT)`, `order_id -> orders.id NULL (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `paper_order_id -> paper_orders.id NULL (ON DELETE RESTRICT)`, `acknowledged_by_user_id -> users.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `event_category ENUM('PRE_TRADE_REJECTION','DAILY_LOSS_LIMIT','EMERGENCY_DRAWDOWN','MARGIN_WARNING','CORRELATION_CAP','DUPLICATE_GUARD','DISCONNECT_HALT') NOT NULL`, `severity ENUM('INFO','WARNING','CRITICAL') NOT NULL`, `action_taken VARCHAR(120) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `detail VARCHAR(500) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`, `resolved_at_utc DATETIME(6) NULL`
- **Constraints:** None.
- **Indexes:** `idx_re_sev_res_time (severity, resolved_at_utc, occurred_at_utc DESC)`, `idx_re_port_time (portfolio_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `risk_configurations`, `portfolios`, `orders`, `positions`, `paper_orders`, `users`; `1:N` -> `risk_violations`, `emergency_stop_events`, `notifications`.

### 78. `risk_violations`
- **Purpose:** Quantitative rule-vs-observed breakdown for every rejected order or threshold violation.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `risk_event_id -> risk_events.id (ON DELETE CASCADE)`, `risk_configuration_id -> risk_configurations.id (ON DELETE RESTRICT)`, `strategy_version_id -> strategy_versions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `rule_code VARCHAR(64) NOT NULL`, `configured_limit VARCHAR(64) NOT NULL`, `observed_value VARCHAR(64) NOT NULL`, `breach_delta VARCHAR(64) NULL`
- **Constraints:** None.
- **Indexes:** `idx_rv_rule (rule_code, risk_event_id)`
- **Cardinality:** `N:1` -> `risk_events`, `risk_configurations`, `strategy_versions`.

### 79. `emergency_stop_events`
- **Purpose:** Authoritative kill-switch activations and explicit operator resets.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `triggered_by_user_id -> users.id NULL (ON DELETE RESTRICT)`, `reset_by_user_id -> users.id NULL (ON DELETE RESTRICT)`, `portfolio_id -> portfolios.id NULL (ON DELETE RESTRICT)`, `risk_event_id -> risk_events.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `trigger_source ENUM('MANUAL_OPERATOR','DAILY_LOSS_AUTO','EMERGENCY_LOSS_AUTO','EXCHANGE_DISCONNECT','ANOMALY_BURST') NOT NULL`, `scope ENUM('GLOBAL','PAPER_ONLY','LIVE_ONLY','PORTFOLIO') NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`, `cancelled_orders_count INT UNSIGNED NOT NULL DEFAULT 0`, `reason VARCHAR(500) NOT NULL`, `triggered_at_utc DATETIME(6) NOT NULL`, `reset_at_utc DATETIME(6) NULL`
- **Constraints:** None.
- **Indexes:** `idx_ese_active_scope (is_active, scope, triggered_at_utc DESC)`
- **Cardinality:** `N:1` -> `users`, `portfolios`, `risk_events`.

### 80. `margin_snapshots`
- **Purpose:** Historical margin usage, free margin, and liquidation buffer telemetry for Risk Center monitor.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`
- **Key Columns:** `total_equity DECIMAL(24,8) NOT NULL`, `used_margin DECIMAL(24,8) NOT NULL`, `free_margin DECIMAL(24,8) NOT NULL`, `margin_utilization_pct DECIMAL(10,4) NOT NULL`, `min_liquidation_buffer_pct DECIMAL(10,4) NULL`, `captured_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_ms_port_time (portfolio_id, captured_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`.

### 81. `exposure_snapshots`
- **Purpose:** Long/short notional exposure and pairwise correlation-adjusted exposure monitoring (`BTC`, `ETH`, `PAXG`).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `long_notional DECIMAL(24,8) NOT NULL`, `short_notional DECIMAL(24,8) NOT NULL`, `net_notional DECIMAL(24,8) NOT NULL`, `gross_exposure_pct DECIMAL(10,4) NOT NULL`, `correlation_adjusted_exposure_pct DECIMAL(10,4) NOT NULL`, `captured_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_es_port_inst_time (portfolio_id, instrument_id, captured_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`.

### 82. `leverage_history`
- **Purpose:** Audit trail of dynamic volatility-adjusted leverage decisions applied at entry or scaling.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `portfolio_id -> portfolios.id (ON DELETE RESTRICT)`, `instrument_id -> instruments.id (ON DELETE RESTRICT)`, `position_id -> positions.id NULL (ON DELETE RESTRICT)`, `paper_position_id -> paper_positions.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `configured_max_leverage DECIMAL(10,4) NOT NULL`, `realized_volatility_pct DECIMAL(10,4) NOT NULL`, `applied_leverage DECIMAL(10,4) NOT NULL`, `rationale VARCHAR(255) NOT NULL`, `recorded_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK(applied_leverage >= 1.0000 AND applied_leverage <= configured_max_leverage)`
- **Indexes:** `idx_lh_port_time (portfolio_id, recorded_at_utc DESC)`
- **Cardinality:** `N:1` -> `portfolios`, `instruments`, `positions`, `paper_positions`.

---

## Domain J — Notifications (`4` Tables — In-App & WebSocket Only)

### 83. `notification_templates`
- **Purpose:** Standardized templates for validation results, fills, UNKNOWN orders, risk breaches, and health events.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** None.
- **Key Columns:** `template_code VARCHAR(64) NOT NULL`, `category ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL`, `title_pattern VARCHAR(160) NOT NULL`, `body_pattern VARCHAR(500) NOT NULL`, `is_active BOOLEAN NOT NULL DEFAULT TRUE`
- **Constraints:** `UNIQUE(template_code)`
- **Indexes:** `idx_nt_cat (category, is_active)`
- **Cardinality:** `1:N` -> `notifications`.

### 84. `notifications`
- **Purpose:** Persisted Notification Center items linked to strategies, orders, or risk incidents.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`, `notification_template_id -> notification_templates.id NULL (ON DELETE SET NULL)`, `strategy_version_id -> strategy_versions.id NULL (ON DELETE SET NULL)`, `order_id -> orders.id NULL (ON DELETE SET NULL)`, `risk_event_id -> risk_events.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `category ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL`, `event_source VARCHAR(64) NOT NULL`, `title VARCHAR(180) NOT NULL`, `message TEXT NOT NULL`, `metadata_json JSON NULL`, `is_read BOOLEAN NOT NULL DEFAULT FALSE`, `read_at_utc DATETIME(6) NULL`, `deleted_at_utc DATETIME(6) NULL`, `correlation_id VARCHAR(64) NULL`, `created_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_notif_feed (user_id, deleted_at_utc, is_read, category, created_at_utc DESC)`
- **Cardinality:** `N:1` -> `users`, `notification_templates`, `strategy_versions`, `orders`, `risk_events`; `1:N` -> `notification_delivery_attempts`.

### 85. `notification_preferences`
- **Purpose:** Per-user Notification Center filtering and WebSocket toast/sound preferences (strictly in-app; no email/SMTP/push/webhook columns).
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `user_id -> users.id (ON DELETE CASCADE)`
- **Key Columns:** `event_source VARCHAR(64) NOT NULL`, `in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE`, `websocket_toast_enabled BOOLEAN NOT NULL DEFAULT TRUE`, `min_severity ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL DEFAULT 'INFORMATIONAL'`, `mute_until_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(user_id, event_source)`
- **Indexes:** `idx_np_user (user_id)`
- **Cardinality:** `N:1` -> `users`.

### 86. `notification_delivery_attempts`
- **Purpose:** Tracks transient real-time WebSocket push attempts (`WEBSOCKET`) and post-reconnect Notification Center catch-up fetches (`IN_APP_POLL`); MySQL `notifications` remains the durable record retrieved on reconnect. Zero SMTP, email, push, or webhook channels exist.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `notification_id -> notifications.id (ON DELETE CASCADE)`, `user_session_id -> user_sessions.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `delivery_channel ENUM('WEBSOCKET','IN_APP_POLL') NOT NULL`, `delivery_status ENUM('PENDING','DELIVERED','DROPPED_OFFLINE','ACKED') NOT NULL`, `attempt_number TINYINT UNSIGNED NOT NULL DEFAULT 1`, `error_detail VARCHAR(255) NULL`, `attempted_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK(attempt_number >= 1)`
- **Indexes:** `idx_nda_notif_status (notification_id, delivery_status)`
- **Cardinality:** `N:1` -> `notifications`, `user_sessions`.

---

## Domain K — Audit, Monitoring & Outbox (`8` Tables — Append-Only Integrity)

### 87. `audit_logs`
- **Purpose:** Immutable platform audit trail across auth, governance, execution, risk, and operator actions. Retains strict `actor_user_id -> users.id` FK enforcement (`ON DELETE RESTRICT`) and remains **unpartitioned**; long-term scaling uses verified cold-archive exports.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `actor_user_id -> users.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `actor_type ENUM('USER','SYSTEM','JAVA_EXECUTION','RISK_ENGINE','PYTHON_QUANT') NOT NULL`, `event_type VARCHAR(64) NOT NULL`, `entity_type VARCHAR(64) NOT NULL`, `entity_id VARCHAR(64) NOT NULL`, `action_summary VARCHAR(255) NOT NULL`, `before_state_json JSON NULL`, `after_state_json JSON NULL`, `correlation_id VARCHAR(64) NOT NULL`, `ip_address VARCHAR(45) NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `ON DELETE RESTRICT` FK on `actor_user_id`; append-only via `algoforge_app_rw` privilege boundary (no `UPDATE`/`DELETE`).
- **Indexes:** `idx_al_type_time (event_type, occurred_at_utc DESC)`, `idx_al_entity (entity_type, entity_id, occurred_at_utc DESC)`, `idx_al_actor (actor_user_id, occurred_at_utc DESC)`, `idx_al_corr (correlation_id)`
- **Cardinality:** `N:1` -> `users`.

### 88. `security_events`
- **Purpose:** Append-only security telemetry for login successes/failures, 2FA verification, token theft detection, and permission denials.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `user_id -> users.id NULL (ON DELETE RESTRICT)`, `user_session_id -> user_sessions.id NULL (ON DELETE SET NULL)`
- **Key Columns:** `security_event_type VARCHAR(64) NOT NULL`, `severity ENUM('INFO','WARNING','CRITICAL') NOT NULL`, `outcome ENUM('SUCCESS','FAILURE','BLOCKED') NOT NULL`, `source_ip VARCHAR(45) NOT NULL`, `detail VARCHAR(500) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_se_user_time (user_id, occurred_at_utc DESC)`, `idx_se_type_time (security_event_type, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `users`, `user_sessions`.

### 89. `system_events`
- **Purpose:** Operational lifecycle log for service startups, shutdowns, reconciliation sweeps, and scheduler jobs.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** None.
- **Key Columns:** `service_name VARCHAR(64) NOT NULL`, `event_code VARCHAR(64) NOT NULL`, `severity ENUM('INFO','WARNING','ERROR','CRITICAL') NOT NULL`, `correlation_id VARCHAR(64) NULL`, `payload_json JSON NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_syse_svc_time (service_name, occurred_at_utc DESC)`
- **Cardinality:** Standalone operational ledger.

### 90. `service_health_events`
- **Purpose:** Periodic heartbeat & latency checks across Java Core, Python FastAPI, MySQL, Redis, RabbitMQ, and Market Adapter.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** None.
- **Key Columns:** `component_name VARCHAR(64) NOT NULL`, `health_status ENUM('UP','DEGRADED','DOWN','STANDBY') NOT NULL`, `latency_ms INT UNSIGNED NULL`, `error_message VARCHAR(255) NULL`, `checked_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_she_comp_time (component_name, checked_at_utc DESC)`
- **Cardinality:** Standalone monitoring telemetry.

### 91. `configuration_change_logs`
- **Purpose:** Dedicated append-only audit trail for every risk, contract, notification, and workspace setting edit.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `changed_by_user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `config_domain ENUM('RISK','EXCHANGE_SPEC','WORKSPACE_SETTINGS','NOTIFICATIONS') NOT NULL`, `target_table VARCHAR(64) NOT NULL`, `target_record_id BIGINT UNSIGNED NOT NULL`, `previous_json JSON NULL`, `new_json JSON NOT NULL`, `change_reason VARCHAR(255) NOT NULL`, `two_factor_verified BOOLEAN NOT NULL DEFAULT FALSE`, `changed_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_ccl_domain_time (config_domain, changed_at_utc DESC)`, `idx_ccl_user (changed_by_user_id)`
- **Cardinality:** `N:1` -> `users`.

### 92. `strategy_deployment_audit`
- **Purpose:** Immutable audit log of manual live approvals, pauses, emergency halts, and retirements.
- **PK / External UUID:** `id BIGINT UNSIGNED PK`; `external_uuid BINARY(16) UNIQUE`
- **Foreign Keys:** `strategy_version_id -> strategy_versions.id (ON DELETE RESTRICT)`, `strategy_deployment_record_id -> strategy_deployment_records.id (ON DELETE RESTRICT)`, `actor_user_id -> users.id (ON DELETE RESTRICT)`
- **Key Columns:** `audit_action ENUM('REQUESTED','MANUAL_APPROVED','DEPLOYED','PAUSED','RESUMED','HALTED','RETIRED','REJECTED') NOT NULL`, `two_factor_verified BOOLEAN NOT NULL DEFAULT FALSE`, `comment VARCHAR(500) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** `CHECK((audit_action <> 'MANUAL_APPROVED') OR (two_factor_verified = TRUE))`
- **Indexes:** `idx_sda_ver_time (strategy_version_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `strategy_versions`, `strategy_deployment_records`, `users`.

### 93. `exchange_connection_events`
- **Purpose:** Tracks Exchange REST/WS connection states, heartbeat timeouts, rate-limit `429` backoffs, and recovery events.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** `exchange_id -> exchanges.id (ON DELETE RESTRICT)`, `exchange_account_id -> exchange_accounts.id NULL (ON DELETE RESTRICT)`
- **Key Columns:** `channel_type ENUM('REST','WEBSOCKET_PUBLIC','WEBSOCKET_PRIVATE') NOT NULL`, `connection_state ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED','RATE_LIMITED') NOT NULL`, `reason_detail VARCHAR(255) NOT NULL`, `occurred_at_utc DATETIME(6) NOT NULL`
- **Constraints:** None.
- **Indexes:** `idx_ece_exch_time (exchange_id, occurred_at_utc DESC)`
- **Cardinality:** `N:1` -> `exchanges`, `exchange_accounts`.

### 94. `outbox_events`
- **Purpose:** Transactional Outbox guaranteeing atomic persistence + confirmed RabbitMQ publication for execution, risk, and notification events.
- **PK:** `id BIGINT UNSIGNED PK`
- **Foreign Keys:** None.
- **Key Columns:** `aggregate_type VARCHAR(64) NOT NULL`, `aggregate_id BIGINT UNSIGNED NOT NULL`, `event_type VARCHAR(64) NOT NULL`, `idempotency_key VARCHAR(128) NOT NULL`, `correlation_id VARCHAR(64) NOT NULL`, `payload_json JSON NOT NULL`, `publish_status ENUM('PENDING','PUBLISHED','FAILED') NOT NULL DEFAULT 'PENDING'`, `retry_count TINYINT UNSIGNED NOT NULL DEFAULT 0`, `created_at_utc DATETIME(6) NOT NULL`, `published_at_utc DATETIME(6) NULL`
- **Constraints:** `UNIQUE(idempotency_key)`
- **Indexes:** `idx_outbox_pending (publish_status, created_at_utc)`
- **Cardinality:** Standalone messaging reliability buffer.
