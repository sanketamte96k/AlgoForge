-- =============================================================================
-- ALGOFORGE MIGRATION V19 — Operational Security, Immutability & Drawdown Hardening
-- Phase 16.4.3.10 Remediation (Additive on top of V1-V18)
-- Strictly preserves V1-V18 untouched. Zero FLOAT/DOUBLE. UTC internal timestamps.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Persistent Paper Portfolio High-Water Mark & Cumulative Drawdown Tracking
--    (Eliminates 200-snapshot truncation window bug for peak equity & drawdown)
-- -----------------------------------------------------------------------------
CREATE TABLE paper_portfolio_risk_watermarks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    currency VARCHAR(16) NOT NULL,
    peak_equity DECIMAL(24,8) NOT NULL,
    max_drawdown_pct DECIMAL(10,4) NOT NULL DEFAULT 0.0000,
    last_snapshot_id BIGINT UNSIGNED NULL,
    last_snapshot_at_utc DATETIME(6) NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_pprw_portfolio_currency UNIQUE (portfolio_id, currency),
    CONSTRAINT fk_pprw_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_pprw_last_snapshot FOREIGN KEY (last_snapshot_id) REFERENCES paper_portfolio_snapshots (id) ON DELETE SET NULL,
    CONSTRAINT chk_pprw_non_neg CHECK (peak_equity >= 0 AND max_drawdown_pct >= 0),
    KEY idx_pprw_portfolio_updated (portfolio_id, updated_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 2. Durable Emergency Close Execution Tracker (Partial-Failure & Retry Safety)
-- -----------------------------------------------------------------------------
CREATE TABLE paper_emergency_close_executions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    portfolio_id BIGINT UNSIGNED NOT NULL,
    emergency_stop_event_id BIGINT UNSIGNED NULL,
    execution_status ENUM('IN_PROGRESS','COMPLETED','PARTIAL_FAILURE','FAILED') NOT NULL,
    cancelled_orders_count INT NOT NULL DEFAULT 0,
    released_reservations_count INT NOT NULL DEFAULT 0,
    closed_positions_count INT NOT NULL DEFAULT 0,
    halted_sessions_count INT NOT NULL DEFAULT 0,
    failed_operations_count INT NOT NULL DEFAULT 0,
    unresolved_orders_count INT NOT NULL DEFAULT 0,
    unresolved_positions_count INT NOT NULL DEFAULT 0,
    failure_details_json JSON NULL,
    correlation_id VARCHAR(64) NOT NULL,
    started_at_utc DATETIME(6) NOT NULL,
    completed_at_utc DATETIME(6) NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_pece_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_pece_portfolio FOREIGN KEY (portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    CONSTRAINT fk_pece_stop_event FOREIGN KEY (emergency_stop_event_id) REFERENCES emergency_stop_events (id) ON DELETE SET NULL,
    CONSTRAINT chk_pece_counts CHECK (
        cancelled_orders_count >= 0
        AND released_reservations_count >= 0
        AND closed_positions_count >= 0
        AND halted_sessions_count >= 0
        AND failed_operations_count >= 0
        AND unresolved_orders_count >= 0
        AND unresolved_positions_count >= 0
    ),
    KEY idx_pece_port_started (portfolio_id, started_at_utc DESC, id DESC),
    KEY idx_pece_status (execution_status, started_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 3. Immutability Triggers for Session Configuration Snapshots, Reports & Alerts
-- -----------------------------------------------------------------------------
DELIMITER $$
CREATE TRIGGER trg_pts_config_snapshot_immutable
BEFORE UPDATE ON paper_trading_sessions
FOR EACH ROW
BEGIN
    IF OLD.config_snapshot_json IS NOT NULL
       AND NOT (NEW.config_snapshot_json <=> OLD.config_snapshot_json) THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'paper_trading_sessions.config_snapshot_json is immutable once set.';
    END IF;
END$$

CREATE TRIGGER trg_por_no_update
BEFORE UPDATE ON paper_operation_reports
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'paper_operation_reports is immutable and append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_por_no_delete
BEFORE DELETE ON paper_operation_reports
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'paper_operation_reports is immutable and append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_pnd_enforce_supported_channel
BEFORE INSERT ON paper_notification_dispatches
FOR EACH ROW
BEGIN
    IF NEW.channel <> 'IN_APP' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Only persisted IN_APP notification dispatches backed by NOTIFICATION_DISPATCH outbox are supported.';
    END IF;
END$$
DELIMITER ;
