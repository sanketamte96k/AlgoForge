-- V15: Phase 16.4.3.4 Historical Market Data Ingestion & Persistent Gap Tracking
-- Strictly additive migration preserving V1-V14 and keeping algoforge_dev untouched.

ALTER TABLE historical_data_jobs
    MODIFY COLUMN job_status ENUM(
        'CREATED',
        'QUEUED',
        'RUNNING',
        'PAUSED',
        'COMPLETED',
        'COMPLETED_WITH_GAPS',
        'FAILED',
        'CANCELLED'
    ) NOT NULL,
    ADD COLUMN last_checkpoint_utc DATETIME(6) NULL AFTER range_end_utc,
    ADD COLUMN available_range_start_utc DATETIME(6) NULL AFTER last_checkpoint_utc,
    ADD COLUMN available_range_end_utc DATETIME(6) NULL AFTER available_range_start_utc,
    ADD COLUMN candles_inserted INT UNSIGNED NOT NULL DEFAULT 0 AFTER candles_fetched,
    ADD COLUMN duplicate_candles_skipped INT UNSIGNED NOT NULL DEFAULT 0 AFTER candles_inserted,
    ADD COLUMN invalid_candles_rejected INT UNSIGNED NOT NULL DEFAULT 0 AFTER duplicate_candles_skipped,
    ADD COLUMN retry_count INT UNSIGNED NOT NULL DEFAULT 0 AFTER gap_count,
    ADD COLUMN started_at_utc DATETIME(6) NULL AFTER job_status,
    ADD COLUMN completed_at_utc DATETIME(6) NULL AFTER started_at_utc,
    ADD COLUMN failure_reason VARCHAR(500) NULL AFTER completed_at_utc,
    ADD KEY idx_hdj_status_created (job_status, created_at_utc DESC),
    ADD KEY idx_hdj_scope_status (exchange_id, instrument_id, timeframe, job_status);

CREATE TABLE market_data_gaps (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    external_uuid BINARY(16) NOT NULL,
    exchange_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NOT NULL,
    timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL,
    gap_start_utc DATETIME(6) NOT NULL,
    gap_end_utc DATETIME(6) NOT NULL,
    missing_bars_count INT UNSIGNED NOT NULL,
    gap_status ENUM('OPEN','BACKFILLING','RESOLVED','UNRECOVERABLE') NOT NULL,
    gap_cause ENUM('UNKNOWN','UPSTREAM_EMPTY','RATE_LIMITED','PARTIAL_FAILURE','MAINTENANCE') NOT NULL DEFAULT 'UNKNOWN',
    historical_data_job_id BIGINT UNSIGNED NULL,
    repair_job_id BIGINT UNSIGNED NULL,
    detected_at_utc DATETIME(6) NOT NULL,
    resolved_at_utc DATETIME(6) NULL,
    detail VARCHAR(255) NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uq_mdg_external_uuid UNIQUE (external_uuid),
    CONSTRAINT fk_mdg_exchange FOREIGN KEY (exchange_id) REFERENCES exchanges (id) ON DELETE RESTRICT,
    CONSTRAINT fk_mdg_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    CONSTRAINT fk_mdg_origin_job FOREIGN KEY (historical_data_job_id) REFERENCES historical_data_jobs (id) ON DELETE SET NULL,
    CONSTRAINT fk_mdg_repair_job FOREIGN KEY (repair_job_id) REFERENCES historical_data_jobs (id) ON DELETE SET NULL,
    CONSTRAINT uq_mdg_scope_start UNIQUE (exchange_id, instrument_id, timeframe, gap_start_utc),
    CONSTRAINT chk_mdg_range CHECK (gap_end_utc > gap_start_utc AND missing_bars_count > 0),
    KEY idx_mdg_scope_status (exchange_id, instrument_id, timeframe, gap_status, gap_start_utc),
    KEY idx_mdg_status_detected (gap_status, detected_at_utc DESC),
    KEY idx_mdg_origin_job (historical_data_job_id),
    KEY idx_mdg_repair_job (repair_job_id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
