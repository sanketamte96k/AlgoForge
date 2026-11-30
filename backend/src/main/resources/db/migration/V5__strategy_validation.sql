-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V5
-- Domain E (Strategy Validation): Tables #37 - #42
-- =============================================================================

CREATE TABLE validation_runs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    backtest_run_id BIGINT UNSIGNED NULL,
    initiated_by BIGINT UNSIGNED NULL,
    validation_stage ENUM('QUANT_GATE','PAPER_QUALIFICATION','PRE_LIVE_REVIEW') NOT NULL,
    overall_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL DEFAULT 'INCOMPLETE',
    completed_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_val_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_val_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_val_backtest_run FOREIGN KEY (backtest_run_id) REFERENCES backtest_runs (id) ON DELETE RESTRICT,
    CONSTRAINT fk_val_initiated_by FOREIGN KEY (initiated_by) REFERENCES users (id) ON DELETE SET NULL,
    KEY idx_val_ver_outcome (strategy_version_id, overall_outcome, created_at_utc DESC),
    KEY idx_val_bt_run (backtest_run_id),
    KEY idx_val_initiated_by (initiated_by)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE validation_checks (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    check_code VARCHAR(48) NOT NULL,
    check_name VARCHAR(120) NOT NULL,
    threshold_value VARCHAR(64) NOT NULL,
    observed_value VARCHAR(64) NULL,
    check_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL,
    detail VARCHAR(500) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_vc_run_code UNIQUE (validation_run_id, check_code),
    CONSTRAINT fk_vc_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE CASCADE,
    KEY idx_vc_outcome (validation_run_id, check_outcome)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE validation_results (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    overall_outcome ENUM('PASS','FAIL','INCOMPLETE') NOT NULL,
    req_min_paper_days INT UNSIGNED NOT NULL DEFAULT 60,
    req_min_paper_trades INT UNSIGNED NOT NULL DEFAULT 50,
    req_min_profit_factor DECIMAL(10,4) NOT NULL DEFAULT 1.5000,
    req_max_drawdown_pct DECIMAL(10,4) NOT NULL DEFAULT 8.0000,
    actual_paper_days INT UNSIGNED NOT NULL DEFAULT 0,
    actual_paper_trades INT UNSIGNED NOT NULL DEFAULT 0,
    actual_profit_factor DECIMAL(10,4) NULL,
    actual_max_drawdown_pct DECIMAL(10,4) NULL,
    monte_carlo_p95_dd_pct DECIMAL(10,4) NULL,
    eligible_for_manual_live_review BOOLEAN NOT NULL DEFAULT FALSE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_vr_run UNIQUE (validation_run_id),
    CONSTRAINT fk_vr_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_vr_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT chk_vr_eligible_pass CHECK ((overall_outcome = 'PASS') OR (eligible_for_manual_live_review = FALSE)),
    KEY idx_vr_ver_eligible (strategy_version_id, eligible_for_manual_live_review)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE validation_evidence (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    validation_check_id BIGINT UNSIGNED NULL,
    evidence_type VARCHAR(48) NOT NULL,
    payload_json JSON NOT NULL,
    payload_sha256 CHAR(64) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_ve_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_ve_check FOREIGN KEY (validation_check_id) REFERENCES validation_checks (id) ON DELETE SET NULL,
    KEY idx_ve_run (validation_run_id),
    KEY idx_ve_check (validation_check_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE validation_approvals (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    approved_by_user_id BIGINT UNSIGNED NOT NULL,
    approval_decision ENUM('APPROVED','REJECTED','REVOKED') NOT NULL,
    two_factor_verified BOOLEAN NOT NULL,
    justification VARCHAR(500) NOT NULL,
    decided_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_va_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_va_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE RESTRICT,
    CONSTRAINT fk_va_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_va_approved_by FOREIGN KEY (approved_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_va_2fa_approved CHECK ((approval_decision <> 'APPROVED') OR (two_factor_verified = TRUE)),
    KEY idx_va_ver_decision (strategy_version_id, approval_decision, decided_at_utc DESC),
    KEY idx_va_run (validation_run_id),
    KEY idx_va_approved_by (approved_by_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE validation_failures (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    validation_run_id BIGINT UNSIGNED NOT NULL,
    validation_check_id BIGINT UNSIGNED NULL,
    failure_code VARCHAR(48) NOT NULL,
    severity ENUM('BLOCKER','WARNING') NOT NULL,
    reason_detail VARCHAR(500) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_vf_run FOREIGN KEY (validation_run_id) REFERENCES validation_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_vf_check FOREIGN KEY (validation_check_id) REFERENCES validation_checks (id) ON DELETE SET NULL,
    KEY idx_vf_run (validation_run_id),
    KEY idx_vf_check (validation_check_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
