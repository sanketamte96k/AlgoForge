-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V13
-- Notification Hardening, Paper References, Outbox Aggregate Isolation,
-- Default Notification Templates, and Append-Only Audit Triggers.
-- Additive migration only; preserves V1-V12 and existing records.
-- =============================================================================

-- -----------------------------------------------------------------------------
-- 1. Notifications: Per-User Idempotency Key & Isolated Paper-Trading Refs
-- -----------------------------------------------------------------------------
ALTER TABLE notifications
    ADD COLUMN paper_trading_session_id BIGINT UNSIGNED NULL AFTER order_id,
    ADD COLUMN paper_order_id BIGINT UNSIGNED NULL AFTER paper_trading_session_id,
    ADD COLUMN idempotency_key VARCHAR(128) NULL AFTER correlation_id,
    ADD CONSTRAINT uq_notif_user_idempotency UNIQUE (user_id, idempotency_key),
    ADD CONSTRAINT fk_notif_paper_session FOREIGN KEY (paper_trading_session_id) REFERENCES paper_trading_sessions (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_notif_paper_order FOREIGN KEY (paper_order_id) REFERENCES paper_orders (id) ON DELETE SET NULL,
    ADD KEY idx_notif_paper_session (paper_trading_session_id),
    ADD KEY idx_notif_paper_order (paper_order_id);

-- -----------------------------------------------------------------------------
-- 2. Outbox Events: Aggregate-Scoped Pending Claim Index
--    Preserves existing idx_outbox_pending and domain reservation rows.
-- -----------------------------------------------------------------------------
ALTER TABLE outbox_events
    ADD KEY idx_outbox_agg_status_created (aggregate_type, publish_status, created_at_utc ASC, id ASC);

-- -----------------------------------------------------------------------------
-- 3. Default Notification Templates (Idempotent & Deterministic Seed)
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
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000001'),
        'RISK_KILL_SWITCH',
        'CRITICAL',
        'Emergency Kill Switch Triggered',
        'Trading halted following an emergency kill switch activation. Review active risk events and open positions immediately.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000002'),
        'RISK_LIMIT_BREACH',
        'CRITICAL',
        'Risk Limit Breach Detected',
        'A portfolio or strategy risk limit was breached and automated protective risk controls have been enforced.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000003'),
        'PAPER_ORDER_UNKNOWN',
        'CRITICAL',
        'Paper Order Requires Recovery',
        'A simulated paper order entered an unknown or interrupted execution state. Run reconciliation before continuing paper trading.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000004'),
        'PAPER_FILL',
        'INFORMATIONAL',
        'Paper Order Filled',
        'A simulated paper order fill was executed and posted to the paper portfolio ledger.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000005'),
        'PAPER_POSITION_CLOSED',
        'INFORMATIONAL',
        'Paper Position Closed',
        'A simulated paper position has closed with realized P&L and ledger accounting entries finalized.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000006'),
        'AUTH_SECURITY_ALERT',
        'WARNING',
        'Account Security Alert',
        'A security-relevant authentication, session revocation, or access control event was recorded for your account.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000007'),
        'STRATEGY_VALIDATION_FAILED',
        'WARNING',
        'Strategy Validation Failed',
        'Strategy validation did not pass readiness checks and remains ineligible for deployment.',
        TRUE
    ),
    (
        UUID_TO_BIN('01938800-0002-7000-8000-000000000008'),
        'STRATEGY_DEPLOYMENT_FAILED',
        'CRITICAL',
        'Strategy Deployment Failed',
        'A strategy deployment request failed pre-deployment validation or lifecycle state checks.',
        TRUE
    ) AS new_tpl
ON DUPLICATE KEY UPDATE
    category = new_tpl.category,
    title_pattern = new_tpl.title_pattern,
    body_pattern = new_tpl.body_pattern,
    is_active = new_tpl.is_active;

-- -----------------------------------------------------------------------------
-- 4. Append-Only Enforcement Triggers on Remaining Audit & Monitoring Tables
--    Leaves V11 audit_logs triggers untouched; inherits migrator DEFINER.
-- -----------------------------------------------------------------------------
DELIMITER $$

CREATE TRIGGER trg_se_no_update
BEFORE UPDATE ON security_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'security_events is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_se_no_delete
BEFORE DELETE ON security_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'security_events is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_syse_no_update
BEFORE UPDATE ON system_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'system_events is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_syse_no_delete
BEFORE DELETE ON system_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'system_events is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_she_no_update
BEFORE UPDATE ON service_health_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'service_health_events is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_she_no_delete
BEFORE DELETE ON service_health_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'service_health_events is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_ccl_no_update
BEFORE UPDATE ON configuration_change_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'configuration_change_logs is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_ccl_no_delete
BEFORE DELETE ON configuration_change_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'configuration_change_logs is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_sda_no_update
BEFORE UPDATE ON strategy_deployment_audit
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'strategy_deployment_audit is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_sda_no_delete
BEFORE DELETE ON strategy_deployment_audit
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'strategy_deployment_audit is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_ece_no_update
BEFORE UPDATE ON exchange_connection_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'exchange_connection_events is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_ece_no_delete
BEFORE DELETE ON exchange_connection_events
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'exchange_connection_events is append-only; DELETE is forbidden.';
END$$

DELIMITER ;
