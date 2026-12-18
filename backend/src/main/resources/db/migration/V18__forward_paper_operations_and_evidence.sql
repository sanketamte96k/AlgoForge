-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V18
-- Phase 16.4.3.9 Controlled Forward Paper-Trading Operations, Market Data Health,
-- Operational Reconciliation, Immutable Evidence Collection, Reports & Multi-Channel Alerts.
-- Strictly forward-only additive migration; preserves V1-V17 unchanged.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Paper Trading Sessions: Operational Config Snapshots & Recovery Metadata
-- -----------------------------------------------------------------------------
ALTER TABLE paper_trading_sessions
    ADD COLUMN config_snapshot_json JSON NULL AFTER risk_per_trade_pct,
    ADD COLUMN halt_reason VARCHAR(500) NULL AFTER stopped_at_utc,
    ADD COLUMN recovery_count INT UNSIGNED NOT NULL DEFAULT 0 AFTER halt_reason,
    ADD COLUMN last_recovered_at_utc DATETIME(6) NULL AFTER recovery_count;

-- -----------------------------------------------------------------------------
-- 2. Paper Market Data Health Monitor State (BTC, ETH, PAXG Allowlist Only)
-- -----------------------------------------------------------------------------
CREATE TABLE paper_market_data_health (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    instrument_symbol VARCHAR(32) NOT NULL,
    health_status ENUM('UNKNOWN','HEALTHY','STALE','OUTAGE','INVALID') NOT NULL DEFAULT 'UNKNOWN',
    last_exchange_event_utc DATETIME(6) NULL,
    last_ingested_utc DATETIME(6) NULL,
    last_observation_delay_ms BIGINT NULL,
    latest_bid DECIMAL(24,8) NULL,
    latest_ask DECIMAL(24,8) NULL,
    latest_mark DECIMAL(24,8) NULL,
    missing_count INT UNSIGNED NOT NULL DEFAULT 0,
    duplicate_count INT UNSIGNED NOT NULL DEFAULT 0,
    invalid_count INT UNSIGNED NOT NULL DEFAULT 0,
    out_of_order_count INT UNSIGNED NOT NULL DEFAULT 0,
    outage_count INT UNSIGNED NOT NULL DEFAULT 0,
    last_outage_utc DATETIME(6) NULL,
    last_recovered_utc DATETIME(6) NULL,
    last_error_detail VARCHAR(500) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_pmdh_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_pmdh_instrument UNIQUE (instrument_id),
    CONSTRAINT fk_pmdh_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT chk_pmdh_positive_prices CHECK (
        (latest_bid IS NULL OR latest_bid > 0)
        AND (latest_ask IS NULL OR latest_ask > 0)
        AND (latest_mark IS NULL OR latest_mark > 0)
    ),
    KEY idx_pmdh_status_upd (health_status, updated_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 3. Persistent Operational Accounting & Reconciliation Runs
-- -----------------------------------------------------------------------------
CREATE TABLE paper_reconciliation_runs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    reconciliation_date_ist DATE NOT NULL,
    currency VARCHAR(16) NOT NULL,
    status ENUM('BALANCED','WARNING','DISCREPANCY_BLOCKED') NOT NULL,
    orders_checked INT UNSIGNED NOT NULL DEFAULT 0,
    fills_checked INT UNSIGNED NOT NULL DEFAULT 0,
    positions_checked INT UNSIGNED NOT NULL DEFAULT 0,
    snapshots_checked INT UNSIGNED NOT NULL DEFAULT 0,
    ambiguous_orders_count INT UNSIGNED NOT NULL DEFAULT 0,
    discrepancy_count INT UNSIGNED NOT NULL DEFAULT 0,
    discrepancies_json JSON NULL,
    resolved_by_run_id BIGINT UNSIGNED NULL,
    correlation_id VARCHAR(64) NOT NULL,
    reconciled_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_prr_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_prr_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_prr_resolved_by FOREIGN KEY (resolved_by_run_id) REFERENCES paper_reconciliation_runs (id) ON DELETE SET NULL,
    KEY idx_prr_port_time (portfolio_id, reconciled_at_utc DESC, id DESC),
    KEY idx_prr_port_date (portfolio_id, reconciliation_date_ist DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 4. Immutable Operational Evidence Store + Append-Only DB Triggers
-- -----------------------------------------------------------------------------
CREATE TABLE paper_operation_evidence (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    portfolio_id BIGINT UNSIGNED NULL,
    paper_trading_session_id BIGINT UNSIGNED NULL,
    strategy_version_id BIGINT UNSIGNED NULL,
    evidence_category VARCHAR(48) NOT NULL,
    source_ref VARCHAR(128) NOT NULL,
    event_time_utc DATETIME(6) NOT NULL,
    payload_json JSON NOT NULL,
    payload_sha256 CHAR(64) NOT NULL,
    supersedes_evidence_id BIGINT UNSIGNED NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_poe_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_poe_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_poe_session FOREIGN KEY (paper_trading_session_id) REFERENCES paper_trading_sessions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_poe_strategy_ver FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_poe_supersedes FOREIGN KEY (supersedes_evidence_id) REFERENCES paper_operation_evidence (id) ON DELETE RESTRICT,
    KEY idx_poe_port_time (portfolio_id, event_time_utc DESC, id DESC),
    KEY idx_poe_sess_time (paper_trading_session_id, event_time_utc DESC, id DESC),
    KEY idx_poe_cat_time (evidence_category, event_time_utc DESC),
    KEY idx_poe_corr (correlation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DELIMITER $$
CREATE TRIGGER trg_poe_no_update
BEFORE UPDATE ON paper_operation_evidence
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_operation_evidence is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_poe_no_delete
BEFORE DELETE ON paper_operation_evidence
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_operation_evidence is append-only; DELETE is forbidden.';
END$$
DELIMITER ;

-- -----------------------------------------------------------------------------
-- 5. Daily & Session-End Operational Audit Reports
-- -----------------------------------------------------------------------------
CREATE TABLE paper_operation_reports (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    report_type ENUM('DAILY','SESSION_END') NOT NULL,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    paper_trading_session_id BIGINT UNSIGNED NULL,
    report_date_ist DATE NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    summary_json JSON NOT NULL,
    report_sha256 CHAR(64) NOT NULL,
    generated_by_user_id BIGINT UNSIGNED NULL,
    generated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_por_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_por_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_por_session FOREIGN KEY (paper_trading_session_id) REFERENCES paper_trading_sessions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_por_gen_user FOREIGN KEY (generated_by_user_id) REFERENCES users (id) ON DELETE SET NULL,
    KEY idx_por_port_type_date (portfolio_id, report_type, report_date_ist DESC, id DESC),
    KEY idx_por_session (paper_trading_session_id, generated_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 6. Multi-Channel Operational Notification Dispatches (IN_APP, EMAIL, BROWSER; Zero Telegram)
-- -----------------------------------------------------------------------------
CREATE TABLE paper_notification_dispatches (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    notification_id BIGINT UNSIGNED NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    channel ENUM('IN_APP','EMAIL','BROWSER') NOT NULL,
    severity ENUM('INFO','WARNING','HIGH','CRITICAL') NOT NULL,
    dispatch_status ENUM('PENDING','DELIVERED','SKIPPED_OPT_OUT','FAILED') NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    recipient_target VARCHAR(160) NULL,
    detail VARCHAR(255) NULL,
    dispatched_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_pnd_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_pnd_idemp UNIQUE (idempotency_key),
    CONSTRAINT fk_pnd_notification FOREIGN KEY (notification_id) REFERENCES notifications (id) ON DELETE CASCADE,
    CONSTRAINT fk_pnd_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    KEY idx_pnd_notif (notification_id),
    KEY idx_pnd_user_time (user_id, dispatched_at_utc DESC, id DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 7. Seed Operational Notification Templates
-- -----------------------------------------------------------------------------
INSERT INTO notification_templates (
    external_uuid,
    template_code,
    category,
    title_pattern,
    body_pattern,
    is_active
)
VALUES
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000019'), 'PAPER_MARKET_DATA_OUTAGE', 'CRITICAL', 'Market Data Feed Unsafe: {instrument}', 'Paper market data health degraded/outage for {instrument}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000020'), 'PAPER_MARKET_DATA_RECOVERED', 'INFORMATIONAL', 'Market Data Feed Recovered: {instrument}', 'Fresh valid market observations restored feed health for {instrument}.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000021'), 'PAPER_RECONCILIATION_BLOCKED', 'CRITICAL', 'Paper Accounting Discrepancy Blocked Entries', 'Critical accounting discrepancy detected on paper portfolio {portfolioUuid}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000022'), 'PAPER_SESSION_HALTED', 'CRITICAL', 'Paper Session Halted by Risk Control', 'Paper trading session {sessionUuid} transitioned to HALTED_BY_RISK: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000023'), 'PAPER_EMERGENCY_CLOSE', 'CRITICAL', 'Simulated Paper Emergency Close Executed', 'Controlled emergency close executed for PAPER positions on {portfolioUuid}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000024'), 'PAPER_DAILY_REPORT_READY', 'INFORMATIONAL', 'Daily Paper Operations Report Generated', 'Daily forward paper-trading evidence report finalized for IST date {istDate}.', TRUE)
ON DUPLICATE KEY UPDATE
    category = VALUES(category),
    title_pattern = VALUES(title_pattern),
    body_pattern = VALUES(body_pattern),
    is_active = VALUES(is_active);
