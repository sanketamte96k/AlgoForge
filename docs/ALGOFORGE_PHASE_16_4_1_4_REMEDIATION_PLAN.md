# ALGOFORGE — PHASE 16.4.1.4
## SAFE, REVERSIBLE LIVE TRIGGER DEFINER REMEDIATION PLAN

> [!IMPORTANT]
> **PLAN ONLY — NOT EXECUTED:** No DDL (`DROP TRIGGER` / `CREATE TRIGGER`) was executed against live `algoforge_dev` during Phase `16.4.1.4`. Review and grant explicit approval before running Section 4 against `algoforge_dev`.

---

## 1. Objective & Non-Destructive Guarantees

Replace the `DEFINER` metadata on all `24` triggers in `algoforge_dev` from `'algoforge_app'@'127.0.0.1'` to `'algoforge_migrator'@'127.0.0.1'` so that CRUD-only runtime connections (`algoforge_app`) can execute normal `INSERT`, `UPDATE`, and `DELETE` DML across all `9` triggered tables without `ERROR 1142 (42000): TRIGGER command denied`.

- **No Runtime Privilege Expansion:** `algoforge_app@127.0.0.1` and `algoforge_app@localhost` remain `SELECT, INSERT, UPDATE, DELETE` only.
- **No Flyway File or History Edits:** `V11__triggers_and_immutability.sql` is **not** modified; `flyway_schema_history` checksum (`-1599441462` for rank `11`) remains intact and `flyway validate` continues passing.
- **Exact Fidelity Preserved:** Every trigger retains its exact `ACTION_TIMING`, `EVENT_MANIPULATION`, `FOR EACH ROW` orientation, `SQL_MODE`, `utf8mb4` client charset, `utf8mb4_0900_ai_ci` connection collation, and exact trigger body from [V11__triggers_and_immutability.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V11__triggers_and_immutability.sql).
- **Future Environment Rule:** Always execute Flyway migrations with `--username=algoforge_migrator` (`spring.flyway.user=algoforge_migrator`) so new schemas create V11 triggers owned by `algoforge_migrator` automatically.

---

## 2. Prerequisites & Safety Checks Before Execution

1. **Confirm privilege prerequisites (`algoforge_migrator@127.0.0.1` vs `root@localhost`):**
   - Executing `CREATE DEFINER='algoforge_migrator'@'127.0.0.1' TRIGGER ...` directly as `'algoforge_migrator'@'127.0.0.1'` requires no `SET_USER_ID` or `SUPER` privilege because the session user equals the `DEFINER` (with `@@GLOBAL.log_bin_trust_function_creators = 1`, verified in live `algoforge_dev`).
   - Executing as `root@localhost` (`--login-path=algoforge_admin`) is also permitted cleanly in MySQL `8.0.46`.

2. **Maintenance Window & Metadata Lock Check:**
   Verify no active application traffic holds locks on the `9` triggered tables (`strategy_versions`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `portfolio_transactions`, `trade_transactions`, `paper_transactions`, `audit_logs`):
   ```sql
   SELECT * FROM performance_schema.metadata_locks
    WHERE OBJECT_SCHEMA = 'algoforge_dev';
   ```

3. **Take Pre-Change Logical Trigger Backup:**
   ```powershell
   & 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe' --login-path=algoforge_admin --triggers --no-create-info --no-data --no-create-db --skip-opt algoforge_dev > algoforge_dev_triggers_backup_pre_remediation.sql
   ```

4. **Enforce Exact Session Mode & Character Set Before Trigger Creation:**
   ```sql
   SET SESSION sql_mode = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
   SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
   USE algoforge_dev;
   ```

---

## 3. Impacted Tables & Trigger Groups

| Group | Tables Covered | Triggers Replaced |
|---|---|---:|
| Strategy immutability | `strategy_versions` (1), `strategy_parameters` (3), `strategy_instruments` (3), `strategy_timeframes` (3), `strategy_indicators` (3) | 13 |
| Financial ledger reversals | `portfolio_transactions` (1), `trade_transactions` (1), `paper_transactions` (1) | 3 |
| Append-only ledgers & audit logs | `portfolio_transactions` (2), `trade_transactions` (2), `paper_transactions` (2), `audit_logs` (2) | 8 |
| **Total** | **9 tables** | **24** |

---

## 4. Exact Forward Remediation SQL (All 24 Triggers)

Execute inside a single `mysql` session (`--login-path=algoforge_admin` or `algoforge_migrator@127.0.0.1` over `127.0.0.1:3306`):

```sql
SET SESSION sql_mode = 'ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION';
SET NAMES utf8mb4 COLLATE utf8mb4_0900_ai_ci;
USE algoforge_dev;

DELIMITER $$

-- 1. Strategy Version & Child Configuration Immutability Triggers (13)
DROP TRIGGER IF EXISTS trg_sv_before_update_immutability$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sv_before_update_immutability`
BEFORE UPDATE ON `strategy_versions`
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

DROP TRIGGER IF EXISTS trg_sp_before_insert_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sp_before_insert_immutable`
BEFORE INSERT ON `strategy_parameters`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_parameters for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_sp_before_update_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sp_before_update_immutable`
BEFORE UPDATE ON `strategy_parameters`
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

DROP TRIGGER IF EXISTS trg_sp_before_delete_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sp_before_delete_immutable`
BEFORE DELETE ON `strategy_parameters`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_parameters for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_si_before_insert_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_si_before_insert_immutable`
BEFORE INSERT ON `strategy_instruments`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_instruments for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_si_before_update_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_si_before_update_immutable`
BEFORE UPDATE ON `strategy_instruments`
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

DROP TRIGGER IF EXISTS trg_si_before_delete_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_si_before_delete_immutable`
BEFORE DELETE ON `strategy_instruments`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_instruments for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_stf_before_insert_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_stf_before_insert_immutable`
BEFORE INSERT ON `strategy_timeframes`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_timeframes for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_stf_before_update_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_stf_before_update_immutable`
BEFORE UPDATE ON `strategy_timeframes`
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

DROP TRIGGER IF EXISTS trg_stf_before_delete_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_stf_before_delete_immutable`
BEFORE DELETE ON `strategy_timeframes`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_timeframes for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_sind_before_insert_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sind_before_insert_immutable`
BEFORE INSERT ON `strategy_indicators`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = NEW.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot insert strategy_indicators for an immutable strategy_version.';
    END IF;
END$$

DROP TRIGGER IF EXISTS trg_sind_before_update_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sind_before_update_immutable`
BEFORE UPDATE ON `strategy_indicators`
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

DROP TRIGGER IF EXISTS trg_sind_before_delete_immutable$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_sind_before_delete_immutable`
BEFORE DELETE ON `strategy_indicators`
FOR EACH ROW
BEGIN
    DECLARE v_immutable BOOLEAN DEFAULT FALSE;
    SELECT is_immutable INTO v_immutable FROM strategy_versions WHERE id = OLD.strategy_version_id;
    IF v_immutable = TRUE THEN
        SIGNAL SQLSTATE '45000'
            SET MESSAGE_TEXT = 'Cannot delete strategy_indicators for an immutable strategy_version.';
    END IF;
END$$

-- 2. Independent Ledger Reversal Validation Triggers (3)
DROP TRIGGER IF EXISTS trg_ptran_before_insert_reversal$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptran_before_insert_reversal`
BEFORE INSERT ON `portfolio_transactions`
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

DROP TRIGGER IF EXISTS trg_tt_before_insert_reversal$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_tt_before_insert_reversal`
BEFORE INSERT ON `trade_transactions`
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

DROP TRIGGER IF EXISTS trg_ptx_before_insert_reversal$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptx_before_insert_reversal`
BEFORE INSERT ON `paper_transactions`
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

-- 3. Append-Only Immutability Triggers for Financial Ledgers & Audit Logs (8)
DROP TRIGGER IF EXISTS trg_ptran_no_update$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptran_no_update`
BEFORE UPDATE ON `portfolio_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'portfolio_transactions is append-only; UPDATE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_ptran_no_delete$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptran_no_delete`
BEFORE DELETE ON `portfolio_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'portfolio_transactions is append-only; DELETE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_tt_no_update$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_tt_no_update`
BEFORE UPDATE ON `trade_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'trade_transactions is append-only; UPDATE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_tt_no_delete$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_tt_no_delete`
BEFORE DELETE ON `trade_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'trade_transactions is append-only; DELETE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_ptx_no_update$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptx_no_update`
BEFORE UPDATE ON `paper_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_transactions is append-only; UPDATE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_ptx_no_delete$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_ptx_no_delete`
BEFORE DELETE ON `paper_transactions`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'paper_transactions is append-only; DELETE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_al_no_update$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_al_no_update`
BEFORE UPDATE ON `audit_logs`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only; UPDATE is forbidden.';
END$$

DROP TRIGGER IF EXISTS trg_al_no_delete$$
CREATE DEFINER=`algoforge_migrator`@`127.0.0.1` TRIGGER `trg_al_no_delete`
BEFORE DELETE ON `audit_logs`
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only; DELETE is forbidden.';
END$$

DELIMITER ;
```

---

## 5. Post-Execution Verification Steps

1. **Metadata Ownership & Collation Check (`algoforge_admin`):**
   ```sql
   SELECT COUNT(*) AS trigger_count,
          COUNT(DISTINCT DEFINER) AS distinct_definers,
          MIN(DEFINER) AS definer,
          COUNT(DISTINCT SQL_MODE) AS distinct_sql_modes,
          COUNT(DISTINCT COLLATION_CONNECTION) AS distinct_collations
     FROM information_schema.TRIGGERS
    WHERE TRIGGER_SCHEMA = 'algoforge_dev';
   ```
   Expected result: `trigger_count = 24`, `distinct_definers = 1`, `definer = algoforge_migrator@127.0.0.1`, `distinct_sql_modes = 1`, `distinct_collations = 1`.

2. **Flyway Validation Check:**
   Confirm `flyway_schema_history` still holds `11` rows with `success = 1` and V11 `checksum = -1599441462`.

3. **Rolled-Back Runtime CRUD Smoke Test (`algoforge_app@localhost`):**
   Inside a `START TRANSACTION; ... ROLLBACK;` block (leaving `0` test rows persisted), verify an `INSERT` into `users` -> `strategies` -> `strategy_versions` -> `strategy_parameters` succeeds without `ERROR 1142` and locking `strategy_versions` rejects subsequent parameter mutation with `ERROR 1644 (45000)`.

4. **Runtime Account Grant Re-Check:**
   Confirm `SHOW GRANTS` for `'algoforge_app'@'127.0.0.1'` and `'algoforge_app'@'localhost'` still show strictly `SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*`.

---

## 6. Reversible Rollback Procedure

If an unexpected regression occurs during the approved window:
1. Restore the pre-change trigger backup created in Section 2.3:
   ```powershell
   & 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe' --login-path=algoforge_admin algoforge_dev < algoforge_dev_triggers_backup_pre_remediation.sql
   ```
   *(Note: restoring `DEFINER='algoforge_app'@'127.0.0.1'` is only a pre-change metadata revert while `TRIGGER` remains revoked; do **not** grant `TRIGGER` to `algoforge_app` as a workaround.)*
