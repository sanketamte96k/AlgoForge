-- =============================================================================
-- V20: Phase 17.2 Strategy Registry & External Metadata Foundation
-- Strictly additive migration preserving V1-V19 and all V11/V13/V16-V19 triggers.
-- =============================================================================

ALTER TABLE strategies
    ADD COLUMN strategy_origin ENUM('NATIVE','EXTERNAL_IMPORT') NOT NULL DEFAULT 'NATIVE' AFTER description,
    ADD COLUMN strategy_category ENUM('TREND_FOLLOWING','TREND_PULLBACK','BREAKOUT','MEAN_REVERSION','MOMENTUM','CUSTOM') NOT NULL DEFAULT 'CUSTOM' AFTER strategy_origin,
    ADD COLUMN verification_status ENUM('UNVERIFIED','PENDING_VERIFICATION','VERIFIED_REPRODUCED','REJECTED') NOT NULL DEFAULT 'UNVERIFIED' AFTER strategy_category,
    ADD COLUMN current_version_id BIGINT UNSIGNED NULL AFTER verification_status,
    ADD COLUMN proposed_instruments_json JSON NULL AFTER current_version_id,
    ADD CONSTRAINT fk_strategies_current_version FOREIGN KEY (current_version_id) REFERENCES strategy_versions (id) ON DELETE SET NULL,
    ADD KEY idx_strategies_registry_filter (owner_user_id, strategy_origin, strategy_category, verification_status, archived_at_utc),
    ADD KEY idx_strategies_current_ver (current_version_id);

CREATE TABLE external_strategy_metadata (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    strategy_id BIGINT UNSIGNED NOT NULL,
    provider_name VARCHAR(120) NOT NULL,
    source_url_or_repo VARCHAR(512) NOT NULL,
    original_strategy_name VARCHAR(160) NOT NULL,
    original_version VARCHAR(64) NOT NULL,
    source_provenance VARCHAR(500) NOT NULL,
    raw_source_format ENUM('PINE_SCRIPT','PYTHON','PSEUDOCODE','JSON_SPEC','OTHER') NOT NULL DEFAULT 'PSEUDOCODE',
    raw_source_code MEDIUMTEXT NULL,
    raw_source_sha256 CHAR(64) NULL,
    claimed_return_pct DECIMAL(12,4) NULL,
    claimed_profit_factor DECIMAL(10,4) NULL,
    claimed_max_drawdown_pct DECIMAL(10,4) NULL,
    claimed_win_rate_pct DECIMAL(10,4) NULL,
    claimed_timeframe VARCHAR(32) NULL,
    claimed_notes VARCHAR(1000) NULL,
    claimed_metadata_json JSON NULL,
    claim_trust_label VARCHAR(24) NOT NULL DEFAULT 'UNVERIFIED',
    imported_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_esm_external_uuid UNIQUE (external_uuid),
    CONSTRAINT uq_esm_strategy UNIQUE (strategy_id),
    CONSTRAINT fk_esm_strategy FOREIGN KEY (strategy_id) REFERENCES strategies (id) ON DELETE CASCADE,
    CONSTRAINT chk_esm_claim_unverified CHECK (claim_trust_label = 'UNVERIFIED'),
    KEY idx_esm_provider (provider_name)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
