-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V6
-- Domain H Core (#61-#65, #68-#69) + Domain I Config (#72-#76)
-- =============================================================================

CREATE TABLE portfolios (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    exchange_account_id BIGINT UNSIGNED NULL,
    account_scope ENUM('PAPER','LIVE') NOT NULL,
    portfolio_name VARCHAR(80) NOT NULL,
    reporting_currency VARCHAR(16) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_port_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_port_user_scope_name UNIQUE (user_id, account_scope, portfolio_name),
    CONSTRAINT fk_port_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_port_exchange_account FOREIGN KEY (exchange_account_id) REFERENCES exchange_accounts (id) ON DELETE RESTRICT,
    CONSTRAINT chk_port_scope_account CHECK ((account_scope = 'PAPER' AND exchange_account_id IS NULL) OR (account_scope = 'LIVE' AND exchange_account_id IS NOT NULL)),
    KEY idx_port_user_scope (user_id, account_scope),
    KEY idx_port_exch_acct (exchange_account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_balances (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    currency VARCHAR(16) NOT NULL,
    cash_balance DECIMAL(24,8) NOT NULL,
    locked_margin DECIMAL(24,8) NOT NULL,
    available_balance DECIMAL(24,8) NOT NULL,
    realized_net_pnl_cumulative DECIMAL(24,8) NOT NULL DEFAULT 0,
    unrealized_gross_pnl_current DECIMAL(24,8) NOT NULL DEFAULT 0,
    total_equity_currency DECIMAL(24,8) NOT NULL,
    last_reconciled_tx_id BIGINT UNSIGNED NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_pb_port_curr UNIQUE (portfolio_id, currency),
    CONSTRAINT fk_pb_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT chk_pb_margin_nonneg CHECK (locked_margin >= 0 AND available_balance >= 0),
    KEY idx_pb_port (portfolio_id, currency)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_transactions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    reversal_of_tx_id BIGINT UNSIGNED NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    entry_type ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE','CORRECTION_REVERSAL') NOT NULL,
    reversed_entry_type ENUM('DEPOSIT','WITHDRAWAL','REALIZED_GROSS_PNL','FEE','FUNDING','MARGIN_LOCK','MARGIN_RELEASE') NULL,
    counts_toward_trading_pnl BOOLEAN NOT NULL,
    settlement_currency VARCHAR(16) NOT NULL,
    signed_amount_settlement DECIMAL(24,8) NOT NULL,
    margin_delta_settlement DECIMAL(24,8) NOT NULL DEFAULT 0,
    cash_balance_after DECIMAL(24,8) NOT NULL,
    locked_margin_after DECIMAL(24,8) NOT NULL,
    available_balance_after DECIMAL(24,8) NOT NULL,
    reporting_currency VARCHAR(16) NULL,
    fx_rate_to_reporting DECIMAL(24,10) NULL,
    amount_reporting_equiv DECIMAL(24,8) NULL,
    reference_entity_type VARCHAR(48) NULL,
    reference_entity_id BIGINT UNSIGNED NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_ptran_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_ptran_idempotency_key UNIQUE (idempotency_key),
    CONSTRAINT uq_ptran_reversal_of_tx UNIQUE (reversal_of_tx_id),
    CONSTRAINT fk_ptran_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ptran_reversal_orig FOREIGN KEY (reversal_of_tx_id) REFERENCES portfolio_transactions (id) ON DELETE RESTRICT,
    CONSTRAINT chk_ptran_rev_pairing CHECK (
        (entry_type = 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NOT NULL AND reversed_entry_type IS NOT NULL)
        OR (entry_type <> 'CORRECTION_REVERSAL' AND reversal_of_tx_id IS NULL AND reversed_entry_type IS NULL)
    ),
    CONSTRAINT chk_ptran_entry_semantics CHECK (
        (entry_type = 'DEPOSIT' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement > 0 AND margin_delta_settlement = 0)
        OR (entry_type = 'WITHDRAWAL' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement < 0 AND margin_delta_settlement = 0)
        OR (entry_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE AND margin_delta_settlement = 0)
        OR (entry_type = 'MARGIN_LOCK' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0 AND margin_delta_settlement > 0)
        OR (entry_type = 'MARGIN_RELEASE' AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0 AND margin_delta_settlement < 0)
        OR (entry_type = 'CORRECTION_REVERSAL')
    ),
    CONSTRAINT chk_ptran_rev_dimensions CHECK (
        (entry_type <> 'CORRECTION_REVERSAL')
        OR (reversed_entry_type IN ('DEPOSIT','WITHDRAWAL') AND counts_toward_trading_pnl = FALSE AND margin_delta_settlement = 0)
        OR (reversed_entry_type IN ('REALIZED_GROSS_PNL','FEE','FUNDING') AND counts_toward_trading_pnl = TRUE AND margin_delta_settlement = 0)
        OR (reversed_entry_type IN ('MARGIN_LOCK','MARGIN_RELEASE') AND counts_toward_trading_pnl = FALSE AND signed_amount_settlement = 0)
    ),
    KEY idx_ptran_port_curr_time (portfolio_id, settlement_currency, occurred_at_utc DESC),
    KEY idx_ptran_type_pnl (portfolio_id, counts_toward_trading_pnl, occurred_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_snapshots (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    reporting_currency VARCHAR(16) NOT NULL,
    cash_balance_reporting DECIMAL(24,8) NOT NULL,
    realized_net_pnl_reporting DECIMAL(24,8) NOT NULL,
    unrealized_gross_pnl_reporting DECIMAL(24,8) NOT NULL,
    total_equity_reporting DECIMAL(24,8) NOT NULL,
    available_margin_reporting DECIMAL(24,8) NOT NULL,
    used_margin_reporting DECIMAL(24,8) NOT NULL,
    cumulative_net_pnl_reporting DECIMAL(24,8) NOT NULL,
    fx_rates_snapshot_json JSON NULL,
    snapshot_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_psnap_port_time UNIQUE (portfolio_id, snapshot_at_utc),
    CONSTRAINT fk_psnap_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    KEY idx_psnap_port_time (portfolio_id, snapshot_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE asset_allocations (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    target_weight_pct DECIMAL(10,4) NOT NULL,
    reporting_currency VARCHAR(16) NOT NULL,
    allocated_capital_reporting DECIMAL(24,8) NOT NULL,
    actual_weight_pct DECIMAL(10,4) NOT NULL,
    computed_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_aa_port_inst UNIQUE (portfolio_id, instrument_id),
    CONSTRAINT fk_aa_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_aa_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_aa_weight CHECK (target_weight_pct >= 0 AND target_weight_pct <= 100),
    KEY idx_aa_port (portfolio_id),
    KEY idx_aa_instrument (instrument_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE daily_pnl (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    pnl_date DATE NOT NULL,
    settlement_currency VARCHAR(16) NOT NULL,
    opening_cash_balance DECIMAL(24,8) NOT NULL,
    closing_cash_balance DECIMAL(24,8) NOT NULL,
    opening_equity DECIMAL(24,8) NOT NULL,
    closing_equity DECIMAL(24,8) NOT NULL,
    realized_gross_pnl DECIMAL(24,8) NOT NULL DEFAULT 0,
    unrealized_gross_delta DECIMAL(24,8) NOT NULL DEFAULT 0,
    posted_trading_fees DECIMAL(24,8) NOT NULL DEFAULT 0,
    posted_funding_signed DECIMAL(24,8) NOT NULL DEFAULT 0,
    net_pnl DECIMAL(24,8) NOT NULL,
    net_capital_flows DECIMAL(24,8) NOT NULL DEFAULT 0,
    reporting_currency VARCHAR(16) NULL,
    net_pnl_reporting_equiv DECIMAL(24,8) NULL,
    trades_count INT UNSIGNED NOT NULL DEFAULT 0,
    winning_trades INT UNSIGNED NOT NULL DEFAULT 0,
    losing_trades INT UNSIGNED NOT NULL DEFAULT 0,
    day_status ENUM('TRADED','NO_TRADES') NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_dpnl_port_date_curr UNIQUE (portfolio_id, pnl_date, settlement_currency),
    CONSTRAINT fk_dpnl_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    KEY idx_dpnl_date (pnl_date, portfolio_id, settlement_currency)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE monthly_pnl (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    pnl_year SMALLINT UNSIGNED NOT NULL,
    pnl_month TINYINT UNSIGNED NOT NULL,
    settlement_currency VARCHAR(16) NOT NULL,
    realized_gross_pnl DECIMAL(24,8) NOT NULL,
    unrealized_gross_delta DECIMAL(24,8) NOT NULL,
    total_posted_fees DECIMAL(24,8) NOT NULL,
    total_posted_funding_signed DECIMAL(24,8) NOT NULL,
    monthly_net_pnl DECIMAL(24,8) NOT NULL,
    trading_days INT UNSIGNED NOT NULL,
    profitable_days INT UNSIGNED NOT NULL,
    losing_days INT UNSIGNED NOT NULL,
    breakeven_days INT UNSIGNED NOT NULL,
    total_trades INT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_mpnl_port_ym_curr UNIQUE (portfolio_id, pnl_year, pnl_month, settlement_currency),
    CONSTRAINT fk_mpnl_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT chk_mpnl_month CHECK (pnl_month BETWEEN 1 AND 12),
    CONSTRAINT chk_mpnl_days_sum CHECK (profitable_days + losing_days + breakeven_days = trading_days),
    KEY idx_mpnl_port_ym (portfolio_id, pnl_year DESC, pnl_month DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE risk_profiles (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    profile_code VARCHAR(32) NOT NULL,
    profile_name VARCHAR(80) NOT NULL,
    trading_mode ENUM('PAPER','LIVE') NOT NULL,
    is_default BOOLEAN NOT NULL DEFAULT FALSE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_rp_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_rp_user_code_mode UNIQUE (user_id, profile_code, trading_mode),
    CONSTRAINT fk_rp_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    KEY idx_rp_user_mode (user_id, trading_mode)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE risk_configurations (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    risk_profile_id BIGINT UNSIGNED NOT NULL,
    updated_by_user_id BIGINT UNSIGNED NOT NULL,
    config_version INT UNSIGNED NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    trading_day_timezone VARCHAR(32) NOT NULL DEFAULT 'Asia/Kolkata',
    daily_cutoff_local_time TIME NOT NULL DEFAULT '00:00:00',
    risk_per_trade_pct DECIMAL(10,4) NOT NULL,
    max_leverage DECIMAL(10,4) NOT NULL,
    dynamic_leverage_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    daily_loss_limit_pct DECIMAL(10,4) NOT NULL,
    emergency_loss_limit_pct DECIMAL(10,4) NOT NULL,
    max_portfolio_drawdown_pct DECIMAL(10,4) NOT NULL,
    max_margin_utilization_pct DECIMAL(10,4) NOT NULL,
    min_liquidation_buffer_pct DECIMAL(10,4) NOT NULL,
    correlation_threshold DECIMAL(10,4) NOT NULL DEFAULT 0.7000,
    max_correlated_exposure_pct DECIMAL(10,4) NOT NULL,
    version BIGINT UNSIGNED NOT NULL DEFAULT 0,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_rc_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_rc_profile_ver UNIQUE (risk_profile_id, config_version),
    CONSTRAINT fk_rc_profile FOREIGN KEY (risk_profile_id) REFERENCES risk_profiles (id) ON DELETE RESTRICT,
    CONSTRAINT fk_rc_updated_by FOREIGN KEY (updated_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_rc_ist_cutoff CHECK (trading_day_timezone = 'Asia/Kolkata' AND daily_cutoff_local_time = '00:00:00'),
    CONSTRAINT chk_rc_thresholds CHECK (risk_per_trade_pct > 0 AND max_leverage >= 1.0000 AND emergency_loss_limit_pct >= daily_loss_limit_pct),
    KEY idx_rc_active (risk_profile_id, is_active),
    KEY idx_rc_updated_by (updated_by_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE portfolio_risk_limits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    risk_configuration_id BIGINT UNSIGNED NOT NULL,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    max_concurrent_positions SMALLINT UNSIGNED NOT NULL,
    max_gross_notional_pct DECIMAL(10,4) NOT NULL,
    max_net_exposure_pct DECIMAL(10,4) NOT NULL,
    auto_flatten_on_emergency BOOLEAN NOT NULL DEFAULT FALSE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_prl_rc_port UNIQUE (risk_configuration_id, portfolio_id),
    CONSTRAINT fk_prl_rc FOREIGN KEY (risk_configuration_id) REFERENCES risk_configurations (id) ON DELETE CASCADE,
    CONSTRAINT fk_prl_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT chk_prl_positive CHECK (max_concurrent_positions > 0 AND max_gross_notional_pct > 0),
    KEY idx_prl_port (portfolio_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_risk_limits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    risk_configuration_id BIGINT UNSIGNED NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    max_strategy_allocation_pct DECIMAL(10,4) NOT NULL,
    max_strategy_leverage DECIMAL(10,4) NOT NULL,
    max_open_trades SMALLINT UNSIGNED NOT NULL,
    duplicate_cooldown_seconds INT UNSIGNED NOT NULL DEFAULT 90,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_srl_rc_ver UNIQUE (risk_configuration_id, strategy_version_id),
    CONSTRAINT fk_srl_rc FOREIGN KEY (risk_configuration_id) REFERENCES risk_configurations (id) ON DELETE CASCADE,
    CONSTRAINT fk_srl_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT chk_srl_leverage CHECK (max_strategy_leverage >= 1.0000),
    KEY idx_srl_ver (strategy_version_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE instrument_risk_limits (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    risk_configuration_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    max_instrument_exposure_pct DECIMAL(10,4) NOT NULL,
    max_instrument_leverage DECIMAL(10,4) NOT NULL,
    max_allowed_slippage_bps DECIMAL(12,6) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_irl_rc_inst UNIQUE (risk_configuration_id, instrument_id),
    CONSTRAINT fk_irl_rc FOREIGN KEY (risk_configuration_id) REFERENCES risk_configurations (id) ON DELETE CASCADE,
    CONSTRAINT fk_irl_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_irl_leverage CHECK (max_instrument_leverage >= 1.0000),
    KEY idx_irl_inst (instrument_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
