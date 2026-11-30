-- =============================================================================
-- AlgoForge MySQL 8.0 Schema - Migration V11
-- Triggers for Strategy Immutability, Append-Only Ledgers & Reversal Validation
-- =============================================================================

DELIMITER $$

-- -----------------------------------------------------------------------------
-- 1. Strategy Version & Child Configuration Immutability Triggers
-- -----------------------------------------------------------------------------
CREATE TRIGGER trg_sv_before_update_immutability
BEFORE UPDATE ON strategy_versions
FOR EACH ROW
BEGIN
    IF OLD.is_immutable = TRUE THEN
        IF NEW.is_immutable = FALSE
           OR NEW.strategy_id <> OLD.strategy_id
           OR NOT (NEW.parent_version_id <=> OLD.parent_version_id)
           OR NEW.created_by <> OLD.created_by
           OR NEW.version_semver <> OLD.version_semver
           OR NEW.version_number <> OLD.version_number
           OR NEW.spec_sha256 <> OLD.spec_sha256
           OR NOT (NEW.dsl_spec_json <=> OLD.dsl_spec_json)
           OR NOT (NEW.locked_at_utc <=> OLD.locked_at_utc) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Immutable strategy_versions specification cannot be modified; fork a new version instead.';
        END IF;
    END IF;
END$$

CREATE TRIGGER trg_sp_before_insert_immutable
BEFORE INSERT ON strategy_parameters
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_parameters for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_sp_before_update_immutable
BEFORE UPDATE ON strategy_parameters
FOR EACH ROW
BEGIN
    DECLARE v_old_imm BOOLEAN DEFAULT FALSE;
    DECLARE v_new_imm BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_old_imm FROM strategy_versions WHERE id = OLD.strategy_version_id;
    SELECT is_immutable INTO v_new_imm FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_old_imm = TRUE OR v_new_imm = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot update strategy_parameters for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_sp_before_delete_immutable
BEFORE DELETE ON strategy_parameters
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_parameters for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_si_before_insert_immutable
BEFORE INSERT ON strategy_instruments
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_instruments for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_si_before_update_immutable
BEFORE UPDATE ON strategy_instruments
FOR EACH ROW
BEGIN
    DECLARE v_old_imm BOOLEAN DEFAULT FALSE;
    DECLARE v_new_imm BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_old_imm FROM strategy_versions WHERE id = OLD.strategy_version_id;
    SELECT is_immutable INTO v_new_imm FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_old_imm = TRUE OR v_new_imm = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot update strategy_instruments for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_si_before_delete_immutable
BEFORE DELETE ON strategy_instruments
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_instruments for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_stf_before_insert_immutable
BEFORE INSERT ON strategy_timeframes
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_timeframes for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_stf_before_update_immutable
BEFORE UPDATE ON strategy_timeframes
FOR EACH ROW
BEGIN
    DECLARE v_old_imm BOOLEAN DEFAULT FALSE;
    DECLARE v_new_imm BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_old_imm FROM strategy_versions WHERE id = OLD.strategy_version_id;
    SELECT is_immutable INTO v_new_imm FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_old_imm = TRUE OR v_new_imm = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot update strategy_timeframes for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_stf_before_delete_immutable
BEFORE DELETE ON strategy_timeframes
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_timeframes for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_sind_before_insert_immutable
BEFORE INSERT ON strategy_indicators
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_indicators for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_sind_before_update_immutable
BEFORE UPDATE ON strategy_indicators
FOR EACH ROW
BEGIN
    DECLARE v_old_imm BOOLEAN DEFAULT FALSE;
    DECLARE v_new_imm BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_old_imm FROM strategy_versions WHERE id = OLD.strategy_version_id;
    SELECT is_immutable INTO v_new_imm FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_old_imm = TRUE OR v_new_imm = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot update strategy_indicators for an immutable strategy_version.';
    END IF;
END$$

CREATE TRIGGER trg_sind_before_delete_immutable
BEFORE DELETE ON strategy_indicators
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_indicators for an immutable strategy_version.';
    END IF;
END$$

-- -----------------------------------------------------------------------------
-- 2. Independent Ledger Reversal Validation Triggers (Option A)
-- -----------------------------------------------------------------------------
CREATE TRIGGER trg_ptran_before_insert_reversal
BEFORE INSERT ON portfolio_transactions
FOR EACH ROW
BEGIN
    DECLARE v_found TINYINT DEFAULT 1;
    DECLARE v_orig_portfolio_id BIGINT UNSIGNED;
    DECLARE v_orig_entry_type VARCHAR(32);
    DECLARE v_orig_currency VARCHAR(16);
    DECLARE v_orig_cash DECIMAL(24,8);
    DECLARE v_orig_margin DECIMAL(24,8);
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

    IF NEW.entry_type = 'CORRECTION_REVERSAL' THEN
        SELECT portfolio_id, entry_type, settlement_currency, signed_amount_settlement, margin_delta_settlement
          INTO v_orig_portfolio_id, v_orig_entry_type, v_orig_currency, v_orig_cash, v_orig_margin
          FROM portfolio_transactions
         WHERE id = NEW.reversal_of_tx_id;

        IF v_found = 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'portfolio_transactions reversal target does not exist.';
        END IF;

        IF v_orig_entry_type = 'CORRECTION_REVERSAL' THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Chained CORRECTION_REVERSAL on portfolio_transactions is forbidden.';
        END IF;

        IF NEW.reversed_entry_type <> v_orig_entry_type THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'portfolio_transactions reversed_entry_type must match original entry_type.';
        END IF;

        IF NEW.portfolio_id <> v_orig_portfolio_id OR NEW.settlement_currency <> v_orig_currency THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'portfolio_transactions reversal scope (portfolio_id, settlement_currency) mismatch.';
        END IF;

        IF NEW.signed_amount_settlement <> (-v_orig_cash) OR NEW.margin_delta_settlement <> (-v_orig_margin) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'portfolio_transactions reversal monetary dimensions must exactly negate original row.';
        END IF;
    END IF;
END$$

CREATE TRIGGER trg_tt_before_insert_reversal
BEFORE INSERT ON trade_transactions
FOR EACH ROW
BEGIN
    DECLARE v_found TINYINT DEFAULT 1;
    DECLARE v_orig_session_id BIGINT UNSIGNED;
    DECLARE v_orig_portfolio_id BIGINT UNSIGNED;
    DECLARE v_orig_category VARCHAR(32);
    DECLARE v_orig_currency VARCHAR(16);
    DECLARE v_orig_amount DECIMAL(24,8);
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

    IF NEW.tx_category = 'CORRECTION_REVERSAL' THEN
        SELECT trading_session_id, portfolio_id, tx_category, currency, signed_amount
          INTO v_orig_session_id, v_orig_portfolio_id, v_orig_category, v_orig_currency, v_orig_amount
          FROM trade_transactions
         WHERE id = NEW.reversal_of_tx_id;

        IF v_found = 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'trade_transactions reversal target does not exist.';
        END IF;

        IF v_orig_category = 'CORRECTION_REVERSAL' THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Chained CORRECTION_REVERSAL on trade_transactions is forbidden.';
        END IF;

        IF NEW.reversed_tx_category <> v_orig_category THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'trade_transactions reversed_tx_category must match original tx_category.';
        END IF;

        IF NEW.portfolio_id <> v_orig_portfolio_id
           OR NEW.trading_session_id <> v_orig_session_id
           OR NEW.currency <> v_orig_currency THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'trade_transactions reversal scope (portfolio_id, trading_session_id, currency) mismatch.';
        END IF;

        IF NEW.signed_amount <> (-v_orig_amount) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'trade_transactions reversal signed_amount must exactly negate original row.';
        END IF;
    END IF;
END$$

CREATE TRIGGER trg_ptx_before_insert_reversal
BEFORE INSERT ON paper_transactions
FOR EACH ROW
BEGIN
    DECLARE v_found TINYINT DEFAULT 1;
    DECLARE v_orig_portfolio_id BIGINT UNSIGNED;
    DECLARE v_orig_session_id BIGINT UNSIGNED;
    DECLARE v_orig_type VARCHAR(32);
    DECLARE v_orig_currency VARCHAR(16);
    DECLARE v_orig_amount DECIMAL(24,8);
    DECLARE CONTINUE HANDLER FOR NOT FOUND SET v_found = 0;

    IF NEW.tx_type = 'CORRECTION_REVERSAL' THEN
        SELECT portfolio_id, paper_trading_session_id, tx_type, settlement_currency, signed_amount_settlement
          INTO v_orig_portfolio_id, v_orig_session_id, v_orig_type, v_orig_currency, v_orig_amount
          FROM paper_transactions
         WHERE id = NEW.reversal_of_tx_id;

        IF v_found = 0 THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'paper_transactions reversal target does not exist.';
        END IF;

        IF v_orig_type = 'CORRECTION_REVERSAL' THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'Chained CORRECTION_REVERSAL on paper_transactions is forbidden.';
        END IF;

        IF NEW.reversed_tx_type <> v_orig_type THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'paper_transactions reversed_tx_type must match original tx_type.';
        END IF;

        IF NEW.portfolio_id <> v_orig_portfolio_id
           OR NEW.paper_trading_session_id <> v_orig_session_id
           OR NEW.settlement_currency <> v_orig_currency THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'paper_transactions reversal scope (portfolio_id, paper_trading_session_id, settlement_currency) mismatch.';
        END IF;

        IF NEW.signed_amount_settlement <> (-v_orig_amount) THEN
            SIGNAL SQLSTATE '45000'
                SET MESSAGE_TEXT = 'paper_transactions reversal signed_amount_settlement must exactly negate original row.';
        END IF;
    END IF;
END$$

-- -----------------------------------------------------------------------------
-- 3. Append-Only Immutability Triggers for Financial Ledgers & Audit Logs
-- -----------------------------------------------------------------------------
CREATE TRIGGER trg_ptran_no_update
BEFORE UPDATE ON portfolio_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'portfolio_transactions is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_ptran_no_delete
BEFORE DELETE ON portfolio_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'portfolio_transactions is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_tt_no_update
BEFORE UPDATE ON trade_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'trade_transactions is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_tt_no_delete
BEFORE DELETE ON trade_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'trade_transactions is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_ptx_no_update
BEFORE UPDATE ON paper_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_transactions is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_ptx_no_delete
BEFORE DELETE ON paper_transactions
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_transactions is append-only; DELETE is forbidden.';
END$$

CREATE TRIGGER trg_al_no_update
BEFORE UPDATE ON audit_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only; UPDATE is forbidden.';
END$$

CREATE TRIGGER trg_al_no_delete
BEFORE DELETE ON audit_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only; DELETE is forbidden.';
END$$

DELIMITER ;
