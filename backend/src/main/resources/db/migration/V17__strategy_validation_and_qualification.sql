-- V17: Phase 16.4.3.7 Strategy Validation & Qualification Engine
-- Strictly additive migration preserving V1-V16 and keeping algoforge_dev untouched until approved.

-- -----------------------------------------------------------------------------
-- 1. Extend validation_runs with explicit OOS/WF/Paper linkage, 15-state lifecycle,
--    immutability metadata, idempotency, correlation, and expiration/suspension fields.
-- -----------------------------------------------------------------------------
ALTER TABLE validation_runs
    ADD COLUMN oos_backtest_run_id BIGINT UNSIGNED NULL AFTER backtest_run_id,
    ADD COLUMN walk_forward_run_id BIGINT UNSIGNED NULL AFTER oos_backtest_run_id,
    ADD COLUMN paper_portfolio_id BIGINT UNSIGNED NULL AFTER walk_forward_run_id,
    ADD COLUMN qualification_status VARCHAR(40) NOT NULL DEFAULT 'NOT_SUBMITTED' AFTER overall_outcome,
    ADD COLUMN strategy_spec_hash CHAR(64) NULL AFTER qualification_status,
    ADD COLUMN engine_version VARCHAR(32) NOT NULL DEFAULT '16.4.3.7-v1' AFTER strategy_spec_hash,
    ADD COLUMN correlation_id VARCHAR(64) NULL AFTER engine_version,
    ADD COLUMN idempotency_key VARCHAR(128) NULL AFTER correlation_id,
    ADD COLUMN evidence_start_utc DATETIME(6) NULL AFTER idempotency_key,
    ADD COLUMN evidence_end_utc DATETIME(6) NULL AFTER evidence_start_utc,
    ADD COLUMN expires_at_utc DATETIME(6) NULL AFTER evidence_end_utc,
    ADD COLUMN suspended_at_utc DATETIME(6) NULL AFTER expires_at_utc,
    ADD COLUMN suspension_reason VARCHAR(500) NULL AFTER suspended_at_utc,
    ADD COLUMN summary_detail VARCHAR(500) NULL AFTER suspension_reason,
    ADD CONSTRAINT fk_val_oos_bt_run FOREIGN KEY (oos_backtest_run_id) REFERENCES backtest_runs (id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_val_wf_run FOREIGN KEY (walk_forward_run_id) REFERENCES walk_forward_runs (id) ON DELETE RESTRICT,
    ADD CONSTRAINT fk_val_paper_portfolio FOREIGN KEY (paper_portfolio_id) REFERENCES portfolios (id) ON DELETE RESTRICT,
    ADD CONSTRAINT uq_val_init_idemp UNIQUE (initiated_by, idempotency_key),
    ADD KEY idx_val_ver_qual_status (strategy_version_id, qualification_status, created_at_utc DESC),
    ADD KEY idx_val_oos_bt (oos_backtest_run_id),
    ADD KEY idx_val_wf_run (walk_forward_run_id);

-- -----------------------------------------------------------------------------
-- 2. Extend validation_checks (Acceptance Gates) and validation_results (Stage Snapshots)
-- -----------------------------------------------------------------------------
ALTER TABLE validation_checks
    ADD COLUMN gate_stage VARCHAR(32) NOT NULL DEFAULT 'HISTORICAL_BACKTEST' AFTER check_name,
    ADD COLUMN evidence_source VARCHAR(120) NULL AFTER detail,
    ADD COLUMN evaluated_at_utc DATETIME(6) NULL AFTER evidence_source,
    ADD KEY idx_vc_stage_outcome (validation_run_id, gate_stage, check_outcome);

ALTER TABLE validation_results
    ADD COLUMN bt_profit_factor DECIMAL(10,4) NULL AFTER monte_carlo_p95_dd_pct,
    ADD COLUMN bt_max_drawdown_pct DECIMAL(10,4) NULL AFTER bt_profit_factor,
    ADD COLUMN bt_expectancy DECIMAL(24,8) NULL AFTER bt_max_drawdown_pct,
    ADD COLUMN bt_total_trades INT UNSIGNED NULL AFTER bt_expectancy,
    ADD COLUMN oos_profit_factor DECIMAL(10,4) NULL AFTER bt_total_trades,
    ADD COLUMN oos_max_drawdown_pct DECIMAL(10,4) NULL AFTER oos_profit_factor,
    ADD COLUMN oos_expectancy DECIMAL(24,8) NULL AFTER oos_max_drawdown_pct,
    ADD COLUMN oos_total_trades INT UNSIGNED NULL AFTER oos_expectancy,
    ADD COLUMN wf_stability_score DECIMAL(10,4) NULL AFTER oos_total_trades,
    ADD COLUMN wf_passed_folds INT UNSIGNED NULL AFTER wf_stability_score,
    ADD COLUMN wf_total_folds INT UNSIGNED NULL AFTER wf_passed_folds,
    ADD COLUMN paper_expectancy DECIMAL(24,8) NULL AFTER wf_total_folds,
    ADD COLUMN paper_reconciled BOOLEAN NOT NULL DEFAULT FALSE AFTER paper_expectancy,
    ADD COLUMN paper_critical_risk_violations INT UNSIGNED NOT NULL DEFAULT 0 AFTER paper_reconciled;

-- -----------------------------------------------------------------------------
-- 3. Append-only validation_state_transitions audit trail
-- -----------------------------------------------------------------------------
CREATE TABLE validation_state_transitions (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    from_status VARCHAR(40) NOT NULL,
    to_status VARCHAR(40) NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    reason VARCHAR(500) NOT NULL,
    evidence_hash CHAR(64) NULL,
    correlation_id VARCHAR(64) NULL,
    transitioned_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_vst_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_vst_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_vst_actor FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE SET NULL,
    KEY idx_vst_run_time (validation_run_id, transitioned_at_utc, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- -----------------------------------------------------------------------------
-- 4. Additive RBAC permission: STRATEGY_VALIDATION_REVIEW (never LIVE_EXECUTION_CONTROL)
-- -----------------------------------------------------------------------------
INSERT INTO permissions (external_uuid, perm_code, category, description)
VALUES (
    UUID_TO_BIN('01938800-0001-7000-8000-000000000029'),
    'STRATEGY_VALIDATION_REVIEW',
    'STRATEGY',
    'Independently review, approve, reject, or suspend qualified strategy versions prior to deployment review.'
)
ON DUPLICATE KEY UPDATE
    category = VALUES(category),
    description = VALUES(description);

INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.perm_code = 'STRATEGY_VALIDATION_REVIEW'
WHERE r.role_code IN ('RISK_OFFICER', 'ADMIN');

-- -----------------------------------------------------------------------------
-- 5. Additive Notification Templates for Qualification Events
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
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000009'), 'VALIDATION_QUALIFICATION_STARTED', 'INFORMATIONAL', 'Strategy Qualification Started: {strategyName}', 'Qualification evaluation started for strategy {strategyName}. Review gate results for detailed threshold checks.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000010'), 'VALIDATION_BACKTEST_FAILED', 'WARNING', 'Backtest Gate Failed: {strategyName}', 'Historical backtest qualification failed for {strategyName}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000011'), 'VALIDATION_OOS_FAILED', 'WARNING', 'Out-of-Sample Gate Failed: {strategyName}', 'Out-of-sample qualification failed for {strategyName}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000012'), 'VALIDATION_WALK_FORWARD_FAILED', 'WARNING', 'Walk-Forward Gate Failed: {strategyName}', 'Walk-forward qualification failed for {strategyName}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000013'), 'VALIDATION_PAPER_STARTED', 'INFORMATIONAL', 'Paper Qualification Started: {strategyName}', 'Forward paper-trading qualification tracking started for {strategyName}. Requires 60 calendar days and 50 completed trades.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000014'), 'VALIDATION_PAPER_COMPLETED', 'INFORMATIONAL', 'Paper Qualification Completed: {strategyName}', 'Forward paper-trading requirements satisfied for {strategyName}.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000015'), 'VALIDATION_REVIEW_REQUESTED', 'INFORMATIONAL', 'Independent Review Requested: {strategyName}', 'Strategy {strategyName} passed all automated qualification gates and awaits independent review.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000016'), 'VALIDATION_SUSPENDED', 'CRITICAL', 'Qualification Suspended: {strategyName}', 'Strategy qualification suspended for {strategyName}: {reason}', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000017'), 'VALIDATION_APPROVED', 'INFORMATIONAL', 'Qualification Approved for Deployment Review: {strategyName}', 'Independent reviewer approved {strategyName} for separate deployment review. Live trading remains disabled.', TRUE),
    (UUID_TO_BIN('01938800-0002-7000-8000-000000000018'), 'VALIDATION_REJECTED', 'WARNING', 'Qualification Rejected: {strategyName}', 'Independent reviewer rejected qualification for {strategyName}: {reason}', TRUE)
ON DUPLICATE KEY UPDATE
    category = VALUES(category),
    title_pattern = VALUES(title_pattern),
    body_pattern = VALUES(body_pattern),
    is_active = VALUES(is_active);

-- -----------------------------------------------------------------------------
-- 6. Database Immutability Triggers for Completed Reports & Append-Only Audit Tables
-- -----------------------------------------------------------------------------
DELIMITER $$

CREATE TRIGGER trg_vc_no_update_after_terminal
BEFORE UPDATE ON validation_checks
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(40);
    SELECT qualification_status INTO v_status FROM validation_runs WHERE id = OLD.validation_run_id;
    IF v_status IN ('APPROVED_FOR_DEPLOYMENT_REVIEW', 'REJECTED', 'SUSPENDED', 'EXPIRED') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Terminal qualification validation_checks are immutable; UPDATE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_vc_no_delete_after_terminal
BEFORE DELETE ON validation_checks
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(40);
    SELECT qualification_status INTO v_status FROM validation_runs WHERE id = OLD.validation_run_id;
    IF v_status IN ('APPROVED_FOR_DEPLOYMENT_REVIEW', 'REJECTED', 'SUSPENDED', 'EXPIRED') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Terminal qualification validation_checks are immutable; DELETE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_vr_no_update_after_terminal
BEFORE UPDATE ON validation_results
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(40);
    SELECT qualification_status INTO v_status FROM validation_runs WHERE id = OLD.validation_run_id;
    IF v_status IN ('APPROVED_FOR_DEPLOYMENT_REVIEW', 'REJECTED', 'EXPIRED') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Completed qualification validation_results are immutable; UPDATE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_vr_no_delete_after_terminal
BEFORE DELETE ON validation_results
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(40);
    SELECT qualification_status INTO v_status FROM validation_runs WHERE id = OLD.validation_run_id;
    IF v_status IN ('APPROVED_FOR_DEPLOYMENT_REVIEW', 'REJECTED', 'SUSPENDED', 'EXPIRED') THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Completed qualification validation_results are immutable; DELETE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_ve_no_update
BEFORE UPDATE ON validation_evidence
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_evidence snapshots are strictly append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_ve_no_delete
BEFORE DELETE ON validation_evidence
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_evidence snapshots are strictly append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_vst_no_update
BEFORE UPDATE ON validation_state_transitions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_state_transitions are strictly append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_vst_no_delete
BEFORE DELETE ON validation_state_transitions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_state_transitions are strictly append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_va_no_update
BEFORE UPDATE ON validation_approvals
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_approvals are strictly append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_va_no_delete
BEFORE DELETE ON validation_approvals
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000'
        SET MESSAGE_TEXT = 'validation_approvals are strictly append-only; DELETE is forbidden.';
END$$

DELIMITER ;
