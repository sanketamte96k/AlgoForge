-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V10
-- Domain J (Notifications #83-#86) + Domain K (Audit, Monitoring & Outbox #87-#94)
-- =============================================================================

CREATE TABLE notification_templates (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    template_code VARCHAR(64) NOT NULL,
    category ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL,
    title_pattern VARCHAR(160) NOT NULL,
    body_pattern VARCHAR(500) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_nt_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_nt_template_code UNIQUE (template_code),
    KEY idx_nt_cat (category, is_active)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notifications (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    user_id BIGINT UNSIGNED NOT NULL,
    notification_template_id BIGINT UNSIGNED NULL,
    strategy_version_id BIGINT UNSIGNED NULL,
    order_id BIGINT UNSIGNED NULL,
    risk_event_id BIGINT UNSIGNED NULL,
    category ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL,
    event_source VARCHAR(64) NOT NULL,
    title VARCHAR(180) NOT NULL,
    message TEXT NOT NULL,
    metadata_json JSON NULL,
    is_read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at_utc DATETIME(6) NULL,
    deleted_at_utc DATETIME(6) NULL,
    correlation_id VARCHAR(64) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_notif_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT fk_notif_template FOREIGN KEY (notification_template_id) REFERENCES notification_templates (id) ON DELETE SET NULL,
    CONSTRAINT fk_notif_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE SET NULL,
    CONSTRAINT fk_notif_order FOREIGN KEY (order_id) REFERENCES orders (id) ON DELETE SET NULL,
    CONSTRAINT fk_notif_risk_event FOREIGN KEY (risk_event_id) REFERENCES risk_events (id) ON DELETE SET NULL,
    KEY idx_notif_feed (user_id, deleted_at_utc, is_read, category, created_at_utc DESC),
    KEY idx_notif_template (notification_template_id),
    KEY idx_notif_strategy_ver (strategy_version_id),
    KEY idx_notif_order (order_id),
    KEY idx_notif_risk_event (risk_event_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_preferences (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    user_id BIGINT UNSIGNED NOT NULL,
    event_source VARCHAR(64) NOT NULL,
    in_app_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    websocket_toast_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    min_severity ENUM('CRITICAL','WARNING','INFORMATIONAL') NOT NULL DEFAULT 'INFORMATIONAL',
    mute_until_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_np_user_source UNIQUE (user_id, event_source),
    CONSTRAINT fk_np_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    KEY idx_np_user (user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification_delivery_attempts (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    notification_id BIGINT UNSIGNED NOT NULL,
    user_session_id BIGINT UNSIGNED NULL,
    delivery_channel ENUM('WEBSOCKET','IN_APP_POLL') NOT NULL,
    delivery_status ENUM('PENDING','DELIVERED','DROPPED_OFFLINE','ACKED') NOT NULL,
    attempt_number TINYINT UNSIGNED NOT NULL DEFAULT 1,
    error_detail VARCHAR(255) NULL,
    attempted_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_nda_notification FOREIGN KEY (notification_id) REFERENCES notifications (id) ON DELETE CASCADE,
    CONSTRAINT fk_nda_user_session FOREIGN KEY (user_session_id) REFERENCES user_sessions (id) ON DELETE SET NULL,
    CONSTRAINT chk_nda_attempt_num CHECK (attempt_number >= 1),
    KEY idx_nda_notif_status (notification_id, delivery_status),
    KEY idx_nda_user_session (user_session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_logs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    actor_user_id BIGINT UNSIGNED NULL,
    actor_type ENUM('USER','SYSTEM','JAVA_EXECUTION','RISK_ENGINE','PYTHON_QUANT') NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    entity_type VARCHAR(64) NOT NULL,
    entity_id VARCHAR(64) NOT NULL,
    action_summary VARCHAR(255) NOT NULL,
    before_state_json JSON NULL,
    after_state_json JSON NULL,
    correlation_id VARCHAR(64) NOT NULL,
    ip_address VARCHAR(45) NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_al_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_al_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    KEY idx_al_type_time (event_type, occurred_at_utc DESC),
    KEY idx_al_entity (entity_type, entity_id, occurred_at_utc DESC),
    KEY idx_al_actor (actor_user_id, occurred_at_utc DESC),
    KEY idx_al_corr (correlation_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE security_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    user_id BIGINT UNSIGNED NULL,
    user_session_id BIGINT UNSIGNED NULL,
    security_event_type VARCHAR(64) NOT NULL,
    severity ENUM('INFO','WARNING','CRITICAL') NOT NULL,
    outcome ENUM('SUCCESS','FAILURE','BLOCKED') NOT NULL,
    source_ip VARCHAR(45) NOT NULL,
    detail VARCHAR(500) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_se_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_se_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT fk_se_user_session FOREIGN KEY (user_session_id) REFERENCES user_sessions (id) ON DELETE SET NULL,
    KEY idx_se_user_time (user_id, occurred_at_utc DESC),
    KEY idx_se_type_time (security_event_type, occurred_at_utc DESC),
    KEY idx_se_user_session (user_session_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE system_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    service_name VARCHAR(64) NOT NULL,
    event_code VARCHAR(64) NOT NULL,
    severity ENUM('INFO','WARNING','ERROR','CRITICAL') NOT NULL,
    correlation_id VARCHAR(64) NULL,
    payload_json JSON NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_syse_svc_time (service_name, occurred_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE service_health_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    component_name VARCHAR(64) NOT NULL,
    health_status ENUM('UP','DEGRADED','DOWN','STANDBY') NOT NULL,
    latency_ms INT UNSIGNED NULL,
    error_message VARCHAR(255) NULL,
    checked_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_she_comp_time (component_name, checked_at_utc DESC)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE configuration_change_logs (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    changed_by_user_id BIGINT UNSIGNED NOT NULL,
    config_domain ENUM('RISK','EXCHANGE_SPEC','WORKSPACE_SETTINGS','NOTIFICATIONS') NOT NULL,
    target_table VARCHAR(64) NOT NULL,
    target_record_id BIGINT UNSIGNED NOT NULL,
    previous_json JSON NULL,
    new_json JSON NOT NULL,
    change_reason VARCHAR(255) NOT NULL,
    two_factor_verified BOOLEAN NOT NULL DEFAULT FALSE,
    changed_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_ccl_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_ccl_changed_by FOREIGN KEY (changed_by_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    KEY idx_ccl_domain_time (config_domain, changed_at_utc DESC),
    KEY idx_ccl_user (changed_by_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE strategy_deployment_audit (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_version_id BIGINT UNSIGNED NOT NULL,
    strategy_deployment_record_id BIGINT UNSIGNED NOT NULL,
    actor_user_id BIGINT UNSIGNED NOT NULL,
    audit_action ENUM('REQUESTED','MANUAL_APPROVED','DEPLOYED','PAUSED','RESUMED','HALTED','RETIRED','REJECTED') NOT NULL,
    two_factor_verified BOOLEAN NOT NULL DEFAULT FALSE,
    comment VARCHAR(500) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_sda_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_sda_strategy_version FOREIGN KEY (strategy_version_id) REFERENCES strategy_versions (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sda_deployment_record FOREIGN KEY (strategy_deployment_record_id) REFERENCES strategy_deployment_records (id) ON DELETE RESTRICT,
    CONSTRAINT fk_sda_actor_user FOREIGN KEY (actor_user_id) REFERENCES users (id) ON DELETE RESTRICT,
    CONSTRAINT chk_sda_2fa_approved CHECK ((audit_action <> 'MANUAL_APPROVED') OR (two_factor_verified = TRUE)),
    KEY idx_sda_ver_time (strategy_version_id, occurred_at_utc DESC),
    KEY idx_sda_deployment_record (strategy_deployment_record_id),
    KEY idx_sda_actor_user (actor_user_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE exchange_connection_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    exchange_id BIGINT UNSIGNED NOT NULL,
    exchange_account_id BIGINT UNSIGNED NULL,
    channel_type ENUM('REST','WEBSOCKET_PUBLIC','WEBSOCKET_PRIVATE') NOT NULL,
    connection_state ENUM('DISCONNECTED','CONNECTING','CONNECTED','DEGRADED','RATE_LIMITED') NOT NULL,
    reason_detail VARCHAR(255) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_ece_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_ece_exchange_account FOREIGN KEY (exchange_account_id) REFERENCES exchange_accounts (id) ON DELETE RESTRICT,
    KEY idx_ece_exch_time (exchange_id, occurred_at_utc DESC),
    KEY idx_ece_exch_acct (exchange_account_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE outbox_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    aggregate_type VARCHAR(64) NOT NULL,
    aggregate_id BIGINT UNSIGNED NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    correlation_id VARCHAR(64) NOT NULL,
    payload_json JSON NOT NULL,
    publish_status ENUM('PENDING','PUBLISHED','FAILED') NOT NULL DEFAULT 'PENDING',
    retry_count TINYINT UNSIGNED NOT NULL DEFAULT 0,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    published_at_utc DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_outbox_idempotency_key UNIQUE (idempotency_key),
    KEY idx_outbox_pending (publish_status, created_at_utc)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
