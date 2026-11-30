-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V3
-- Domain C (Strategy Management): Tables #19 - #26
-- =============================================================================

CREATE TABLE strategies (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    owner_user_id BIGINT UNSIGNED NOT NULL,
    slug VARCHAR(80) NOT NULL,
    name VARCHAR(120) NOT NULL,
    description TEXT NULL,
    archived_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_strategies_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_strategies_owner_slug UNIQUE (owner_user_id, slug),
    CONSTRAINT fk_strategies_owner FOREIGN KEY (owner_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    KEY idx_strategies_owner (owner_user_id, archived_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_versions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_id BIGINT UNSIGNED NOT NULL,
    parent_version_id BIGINT UNSIGNED NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    version_semver VARCHAR(32) NOT NULL,
    version_number INT UNSIGNED NOT NULL,
    spec_sha256 CHAR(64) NOT NULL,
    dsl_spec_json JSON NOT NULL,
    lifecycle_state ENUM('DEVELOPMENT','BACKTESTING','VALIDATION','PAPER_TRADING','MANUAL_APPROVAL_PENDING','LIVE_APPROVED','LIVE_ACTIVE','PAUSED','RETIRED') NOT NULL DEFAULT 'DEVELOPMENT',
    is_immutable BOOLEAN NOT NULL DEFAULT FALSE,
    locked_at_utc DATETIME(6) NULL,
    change_summary VARCHAR(255) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_sv_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_sv_strat_semver UNIQUE (strategy_id, version_semver),
    CONSTRAINT uq_sv_strat_vernum UNIQUE (strategy_id, version_number),
    CONSTRAINT uq_sv_strat_sha256 UNIQUE (strategy_id, spec_sha256),
    CONSTRAINT fk_sv_strategy FOREIGN KEY (strategy_id) REFERENCES strategies (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sv_parent FOREIGN KEY (parent_version_id) REFERENCES strategy_versions (id) ON DELETE SET NULL,
    CONSTRAINT fk_sv_created_by FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sv_immutable_lock CHECK ((lifecycle_state = 'DEVELOPMENT') OR (is_immutable = TRUE AND locked_at_utc IS NOT NULL)),
    KEY idx_sv_state (lifecycle_state, strategy_id),
    KEY idx_sv_sha (spec_sha256),
    KEY idx_sv_parent (parent_version_id),
    KEY idx_sv_created_by (created_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_parameters (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    param_key VARCHAR(64) NOT NULL,
    param_label VARCHAR(100) NOT NULL,
    param_type ENUM('INT','DECIMAL','STRING','BOOLEAN','JSON') NOT NULL,
    param_value VARCHAR(255) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_sp_ver_key UNIQUE (strategy_version_id, param_key),
    CONSTRAINT fk_sp_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE CASCADE,
    KEY idx_sp_ver (strategy_version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_instruments (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    allowed_direction ENUM('LONG','SHORT','BOTH') NOT NULL,
    max_strategy_leverage DECIMAL(10,4) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_si_ver_inst UNIQUE (strategy_version_id, instrument_id),
    CONSTRAINT fk_si_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE CASCADE,
    CONSTRAINT fk_si_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_si_max_leverage CHECK (max_strategy_leverage >= 1.0000),
    KEY idx_si_inst (instrument_id, strategy_version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_timeframes (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL,
    tf_role ENUM('PRIMARY_EXECUTION','HTF_REGIME','LTF_TIMING') NOT NULL,
    lookback_bars INT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_stf_ver_tf_role UNIQUE (strategy_version_id, timeframe, tf_role),
    CONSTRAINT fk_stf_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE CASCADE,
    CONSTRAINT chk_stf_lookback CHECK (lookback_bars > 0),
    KEY idx_stf_ver (strategy_version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_indicators (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    strategy_timeframe_id BIGINT UNSIGNED NOT NULL,
    indicator_alias VARCHAR(64) NOT NULL,
    indicator_code VARCHAR(32) NOT NULL,
    params_json JSON NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_sind_ver_alias UNIQUE (strategy_version_id, indicator_alias),
    CONSTRAINT fk_sind_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE CASCADE,
    CONSTRAINT fk_sind_timeframe FOREIGN KEY (strategy_timeframe_id) REFERENCES strategy_timeframes (id) ON DELETE CASCADE,
    KEY idx_sind_tf (strategy_timeframe_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_lifecycle_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    from_state VARCHAR(40) NULL,
    to_state VARCHAR(40) NOT NULL,
    reason VARCHAR(255) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_sle_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_sle_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sle_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL,
    KEY idx_sle_ver_time (strategy_version_id, occurred_at_utc DESC),
    KEY idx_sle_actor (actor_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_deployment_records (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    requested_by BIGINT UNSIGNED NOT NULL,
    approved_by BIGINT UNSIGNED NULL,
    exchange_account_id BIGINT UNSIGNED NULL,
    target_mode ENUM('PAPER','LIVE') NOT NULL,
    deployment_status ENUM('REQUESTED','ACTIVE','PAUSED','HALTED','RETIRED','REJECTED') NOT NULL,
    approved_at_utc DATETIME(6) NULL,
    notes VARCHAR(500) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_sdr_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_sdr_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sdr_requested_by FOREIGN KEY (requested_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sdr_approved_by FOREIGN KEY (approved_by) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sdr_exchange_account FOREIGN KEY (exchange_account_id) REFERENCES exchange_accounts (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sdr_live_account CHECK ((target_mode = 'PAPER') OR (exchange_account_id IS NOT NULL)),
    KEY idx_sdr_mode_status (target_mode, deployment_status, strategy_version_id),
    KEY idx_sdr_version (strategy_version_id),
    KEY idx_sdr_requested_by (requested_by),
    KEY idx_sdr_approved_by (approved_by),
    KEY idx_sdr_exch_acct (exchange_account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
