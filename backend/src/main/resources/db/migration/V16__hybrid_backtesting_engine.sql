-- V16: Phase 16.4.3.6 Hybrid Backtesting Engine Extensions & Risk Ledger
-- Strictly additive migration preserving V1-V15 and keeping algoforge_dev untouched until approved.

ALTER TABLE backtest_runs
    ADD COLUMN idempotency_key VARCHAR(128) NULL AFTER correlation_id,
    ADD COLUMN strategy_spec_hash CHAR(64) NULL AFTER idempotency_key,
    ADD COLUMN is_degraded BOOLEAN NOT NULL DEFAULT FALSE AFTER strategy_spec_hash,
    ADD CONSTRAINT uq_bt_req_idemp UNIQUE (requested_by, idempotency_key);

ALTER TABLE backtest_configurations
    ADD COLUMN timeframe ENUM('1m','5m','15m','30m','1h','4h','1d') NOT NULL DEFAULT '1h' AFTER exchange_contract_spec_id,
    ADD COLUMN instruments_json JSON NULL AFTER timeframe,
    ADD COLUMN run_mode ENUM('FULL','IN_SAMPLE','OUT_OF_SAMPLE','WALK_FORWARD') NOT NULL DEFAULT 'FULL' AFTER instruments_json,
    ADD COLUMN execution_timing ENUM('NEXT_BAR_OPEN','SIGNAL_BAR_CLOSE') NOT NULL DEFAULT 'NEXT_BAR_OPEN' AFTER run_mode,
    ADD COLUMN same_bar_conflict_policy ENUM('CONSERVATIVE_STOP_FIRST') NOT NULL DEFAULT 'CONSERVATIVE_STOP_FIRST' AFTER execution_timing,
    ADD COLUMN incomplete_data_policy ENUM('REJECT','MARK_DEGRADED') NOT NULL DEFAULT 'REJECT' AFTER same_bar_conflict_policy,
    ADD COLUMN max_daily_loss_pct DECIMAL(10,4) NOT NULL DEFAULT 2.0000 AFTER max_leverage,
    ADD COLUMN emergency_loss_pct DECIMAL(10,4) NOT NULL DEFAULT 3.0000 AFTER max_daily_loss_pct,
    ADD COLUMN max_drawdown_pct DECIMAL(10,4) NOT NULL DEFAULT 8.0000 AFTER emergency_loss_pct,
    ADD COLUMN max_margin_utilization_pct DECIMAL(10,4) NOT NULL DEFAULT 30.0000 AFTER max_drawdown_pct,
    ADD COLUMN max_instrument_exposure_pct DECIMAL(10,4) NOT NULL DEFAULT 40.0000 AFTER max_margin_utilization_pct,
    ADD COLUMN max_btc_eth_exposure_pct DECIMAL(10,4) NOT NULL DEFAULT 60.0000 AFTER max_instrument_exposure_pct,
    ADD COLUMN strategy_version_semver VARCHAR(32) NULL AFTER max_btc_eth_exposure_pct,
    ADD COLUMN strategy_spec_hash CHAR(64) NULL AFTER strategy_version_semver;

ALTER TABLE backtest_metrics
    MODIFY COLUMN sharpe_ratio DECIMAL(10,4) NULL,
    MODIFY COLUMN sortino_ratio DECIMAL(10,4) NULL,
    MODIFY COLUMN calmar_ratio DECIMAL(10,4) NULL,
    MODIFY COLUMN profit_factor DECIMAL(10,4) NULL,
    MODIFY COLUMN win_rate_pct DECIMAL(10,4) NULL,
    ADD COLUMN final_equity DECIMAL(24,8) NULL AFTER gross_pnl,
    ADD COLUMN gross_profit DECIMAL(24,8) NOT NULL DEFAULT 0 AFTER final_equity,
    ADD COLUMN gross_loss DECIMAL(24,8) NOT NULL DEFAULT 0 AFTER gross_profit,
    ADD COLUMN winning_trades INT UNSIGNED NOT NULL DEFAULT 0 AFTER total_trades,
    ADD COLUMN losing_trades INT UNSIGNED NOT NULL DEFAULT 0 AFTER winning_trades,
    ADD COLUMN average_win DECIMAL(24,8) NULL AFTER losing_trades,
    ADD COLUMN average_loss DECIMAL(24,8) NULL AFTER average_win,
    ADD COLUMN payoff_ratio DECIMAL(10,4) NULL AFTER average_loss,
    ADD COLUMN expectancy_per_trade DECIMAL(24,8) NULL AFTER payoff_ratio,
    ADD COLUMN cagr_pct DECIMAL(10,4) NULL AFTER expectancy_per_trade,
    ADD COLUMN avg_holding_seconds BIGINT UNSIGNED NULL AFTER cagr_pct,
    ADD COLUMN analytics_detail_json JSON NULL AFTER avg_holding_seconds;

ALTER TABLE backtest_equity_snapshots
    ADD COLUMN cash_balance DECIMAL(24,8) NULL AFTER equity,
    ADD COLUMN realized_pnl DECIMAL(24,8) NULL AFTER cash_balance,
    ADD COLUMN unrealized_pnl DECIMAL(24,8) NULL AFTER realized_pnl,
    ADD COLUMN used_margin DECIMAL(24,8) NULL AFTER unrealized_pnl,
    ADD COLUMN available_margin DECIMAL(24,8) NULL AFTER used_margin;

CREATE TABLE backtest_risk_events (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    backtest_run_id BIGINT UNSIGNED NOT NULL,
    instrument_id BIGINT UNSIGNED NULL,
    event_time_utc DATETIME(6) NOT NULL,
    event_type VARCHAR(32) NOT NULL,
    reason_code VARCHAR(64) NOT NULL,
    detail VARCHAR(500) NOT NULL,
    equity_at_event DECIMAL(24,8) NOT NULL,
    daily_loss_pct DECIMAL(10,4) NOT NULL,
    drawdown_pct DECIMAL(10,4) NOT NULL,
    margin_utilization_pct DECIMAL(10,4) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_bre_run FOREIGN KEY (backtest_run_id) REFERENCES backtest_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_bre_instrument FOREIGN KEY (instrument_id) REFERENCES instruments (id) ON DELETE RESTRICT,
    KEY idx_bre_run_time (backtest_run_id, event_time_utc, id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

DELIMITER $$

CREATE TRIGGER trg_btt_no_update_after_complete
BEFORE UPDATE ON backtest_trades
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(24);
    SELECT status INTO v_status FROM backtest_runs WHERE id = OLD.backtest_run_id;
    IF v_status = 'COMPLETED' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Completed backtest_trades ledger is immutable; UPDATE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_btt_no_delete_after_complete
BEFORE DELETE ON backtest_trades
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(24);
    SELECT status INTO v_status FROM backtest_runs WHERE id = OLD.backtest_run_id;
    IF v_status = 'COMPLETED' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Completed backtest_trades ledger is immutable; DELETE is forbidden.';
    END IF;
END$$

CREATE TRIGGER trg_btm_no_update_after_complete
BEFORE UPDATE ON backtest_metrics
FOR EACH ROW
BEGIN
    DECLARE v_status VARCHAR(24);
    SELECT status INTO v_status FROM backtest_runs WHERE id = OLD.backtest_run_id;
    IF v_status = 'COMPLETED' THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Completed backtest_metrics are immutable; UPDATE is forbidden.';
    END IF;
END$$

DELIMITER ;
