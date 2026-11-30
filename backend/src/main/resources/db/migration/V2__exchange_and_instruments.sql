-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V2
-- Domain B (Exchanges & Instruments #12-#18) + Domain A Exchange Accounts (#10-#11)
-- =============================================================================

CREATE TABLE exchanges (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_code VARCHAR(32) NOT NULL,
    display_name VARCHAR(80) NOT NULL,
    rest_base_url VARCHAR(255) NOT NULL,
    ws_base_url VARCHAR(255) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT FALSE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_exchanges_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_exchanges_code UNIQUE (exchange_code)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE instruments (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    symbol VARCHAR(16) NOT NULL,
    asset_name VARCHAR(64) NOT NULL,
    asset_class ENUM('CRYPTO','COMMODITY_TOKEN') NOT NULL,
    is_supported BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_instruments_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_instruments_symbol UNIQUE (symbol),
    KEY idx_instruments_supported (is_supported, symbol)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE market_data_sources (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    source_code VARCHAR(48) NOT NULL,
    source_type ENUM('EXCHANGE_REST','EXCHANGE_WS','PARQUET_LOCAL') NOT NULL,
    priority TINYINT UNSIGNED NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    notes VARCHAR(255) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_mds_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_mds_source_code UNIQUE (source_code),
    KEY idx_mds_active (is_active, priority)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE exchange_contract_specs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    exchange_symbol VARCHAR(48) NOT NULL,
    contract_type ENUM('LINEAR','INVERSE','OTHER_SUPPORTED') NOT NULL,
    pnl_formula_code VARCHAR(48) NOT NULL DEFAULT 'STANDARD',
    base_currency VARCHAR(16) NOT NULL,
    quote_currency VARCHAR(16) NOT NULL,
    price_denomination VARCHAR(16) NOT NULL,
    settlement_currency VARCHAR(16) NOT NULL,
    fee_denomination VARCHAR(16) NOT NULL,
    funding_denomination VARCHAR(16) NOT NULL,
    contract_multiplier DECIMAL(28,12) NOT NULL,
    tick_size DECIMAL(24,8) NOT NULL,
    lot_size DECIMAL(28,12) NOT NULL,
    min_order_qty DECIMAL(28,12) NOT NULL,
    initial_margin_rate DECIMAL(10,6) NOT NULL,
    maintenance_margin_rate DECIMAL(10,6) NOT NULL,
    max_exchange_leverage DECIMAL(10,4) NOT NULL,
    supported_order_types_json JSON NOT NULL,
    supports_conditional_stop BOOLEAN NOT NULL,
    supports_reduce_only BOOLEAN NOT NULL,
    spec_verified BOOLEAN NOT NULL DEFAULT FALSE,
    effective_from_utc DATETIME(6) NOT NULL,
    effective_to_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_ecs_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_ecs_exch_inst_sym_eff UNIQUE (exchange_id, instrument_id, exchange_symbol, effective_from_utc),
    CONSTRAINT fk_ecs_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ecs_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_ecs_positive_sizes CHECK (contract_multiplier > 0 AND tick_size > 0 AND lot_size > 0 AND min_order_qty > 0),
    CONSTRAINT chk_ecs_margin_rates CHECK (maintenance_margin_rate > 0 AND initial_margin_rate >= maintenance_margin_rate),
    KEY idx_contract_active (exchange_id, instrument_id, effective_to_utc),
    KEY idx_ecs_instrument (instrument_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE instrument_metadata (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    instrument_id BIGINT UNSIGNED NOT NULL,
    pair_display VARCHAR(32) NOT NULL,
    correlation_group VARCHAR(32) NOT NULL,
    chart_hex_color CHAR(7) NOT NULL,
    price_display_decimals TINYINT UNSIGNED NOT NULL,
    qty_display_decimals TINYINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_inst_meta_instrument UNIQUE (instrument_id),
    CONSTRAINT fk_inst_meta_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE CASCADE,
    KEY idx_inst_meta_group (correlation_group)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE trading_fee_schedules (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NULL,
    tier_code VARCHAR(32) NOT NULL,
    maker_fee_bps DECIMAL(12,6) NOT NULL,
    taker_fee_bps DECIMAL(12,6) NOT NULL,
    effective_from_utc DATETIME(6) NOT NULL,
    effective_to_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_tfs_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_tfs_exch_inst_tier_eff UNIQUE (exchange_id, instrument_id, tier_code, effective_from_utc),
    CONSTRAINT fk_tfs_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_tfs_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_tfs_taker_fee CHECK (taker_fee_bps >= 0),
    KEY idx_fee_sched_active (exchange_id, instrument_id, effective_to_utc),
    KEY idx_tfs_instrument (instrument_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE funding_rate_records (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    exchange_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    market_data_source_id BIGINT UNSIGNED NOT NULL,
    funding_interval_hours TINYINT UNSIGNED NOT NULL DEFAULT 8,
    funding_rate DECIMAL(12,8) NOT NULL,
    mark_price DECIMAL(24,8) NOT NULL,
    funding_timestamp_utc DATETIME(6) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_frr_exch_inst_time UNIQUE (exchange_id, instrument_id, funding_timestamp_utc),
    CONSTRAINT fk_frr_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_frr_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_frr_mds FOREIGN KEY (market_data_source_id) REFERENCES market_data_sources (id) ON DELETE RESTRICT,
    KEY idx_funding_inst_time (instrument_id, funding_timestamp_utc DESC),
    KEY idx_frr_mds (market_data_source_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE exchange_accounts (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    exchange_id BIGINT UNSIGNED NOT NULL,
    account_label VARCHAR(80) NOT NULL,
    environment_mode ENUM('SANDBOX','PRODUCTION') NOT NULL,
    connection_status ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED') NOT NULL DEFAULT 'DISCONNECTED',
    live_trading_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    withdrawals_disabled_verified BOOLEAN NOT NULL DEFAULT FALSE,
    last_heartbeat_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_exch_acct_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_exch_acct_user_exch_lbl UNIQUE (user_id, exchange_id, account_label),
    CONSTRAINT fk_exch_acct_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_exch_acct_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    KEY idx_exch_acct_user_status (user_id, connection_status),
    KEY idx_exch_acct_exchange (exchange_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE encrypted_api_credentials (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_account_id BIGINT UNSIGNED NOT NULL,
    key_alias VARCHAR(64) NOT NULL,
    vault_secret_path VARCHAR(255) NOT NULL,
    kms_adapter_type ENUM('HASHICORP_VAULT','CLOUD_KMS','LOCAL_HSM_SIM') NOT NULL,
    kek_version VARCHAR(64) NOT NULL,
    wrapped_dek VARBINARY(512) NOT NULL,
    iv VARBINARY(16) NOT NULL,
    auth_tag VARBINARY(32) NOT NULL,
    encrypted_payload VARBINARY(2048) NOT NULL,
    api_key_last4 CHAR(4) NOT NULL,
    permissions_scope VARCHAR(128) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    rotated_at_utc DATETIME(6) NULL,
    revoked_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_eac_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_eac_acct_alias UNIQUE (exchange_account_id, key_alias),
    CONSTRAINT fk_eac_exchange_account FOREIGN KEY (exchange_account_id) REFERENCES exchange_accounts (id) ON DELETE RESTRICT,
    KEY idx_cred_acct_active (exchange_account_id, is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
