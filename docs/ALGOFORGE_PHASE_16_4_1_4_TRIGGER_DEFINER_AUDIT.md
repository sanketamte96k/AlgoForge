# ALGOFORGE — PHASE 16.4.1.4
## TRIGGER DEFINER & OWNERSHIP FORENSIC AUDIT

**Status:** Complete (Read-Only Diagnostic & Live Metadata Verification)<br>
**Database Target:** `algoforge_dev` on MySQL `8.0.46` (`127.0.0.1:3306`)<br>
**Policy Constraint Respected:** Runtime accounts (`algoforge_app@127.0.0.1`, `algoforge_app@localhost`) remain strictly CRUD-only (`SELECT, INSERT, UPDATE, DELETE`). Zero privilege expansion and zero live trigger DDL were executed in this phase.

---

## 1. Incident & Root Cause Summary

After Phase `16.4.1.3` revoked excessive schema privileges (including `TRIGGER`) from `algoforge_app@127.0.0.1` and `algoforge_app@localhost`, the Maven test suite reported `70` tests run, `69` passed, and `1` error:

- **Failing Test:** `StrategyManagementSchemaValidationTest#databaseImmutabilityTriggersEnforceLockedVersionAndAllowLifecycleTransition`
- **Observed Error:** `SQLSyntaxErrorException` (`ErrorCode: 1142`, `SQLState: 42000`)
- **Message:** `TRIGGER command denied to user 'algoforge_app'@'localhost' for table 'strategy_parameters'`
- **Failure Call Site:** `strategyParameterRepository.saveAndFlush(param)` (an ordinary JPA `INSERT` DML operation inside `@Transactional`, not DDL).

### Key Determination: DML vs DDL
Inspection of the failing test confirmed it issued **zero** `CREATE TRIGGER`, `DROP TRIGGER`, or schema DDL statements. It ran against live `algoforge_dev` (`spring.jpa.hibernate.ddl-auto=validate`, `spring.flyway.enabled=false`) and performed ordinary `INSERT` and `UPDATE` statements using the runtime account (`algoforge_app@localhost`).

---

## 2. MySQL 8.0.46 Trigger Execution & Visibility Semantics

1. **`DEFINER` Execution Context (`SQL SECURITY DEFINER`):**<br>
   In MySQL `8.0`, stored triggers always execute in `DEFINER` security context. When any session executes DML (`INSERT`, `UPDATE`, `DELETE`) on a table with a trigger, MySQL checks whether the **trigger's `DEFINER` account** holds the `TRIGGER` privilege on that table (plus any privileges required by statements inside the trigger body, such as `SELECT` on `strategy_versions` or ledger tables). It does **not** require the DML caller to hold the `TRIGGER` privilege.

2. **Why Phase `16.4.1.3` Exposed Existing Ownership Misconfiguration:**<br>
   All `11` Flyway migrations in `algoforge_dev` (`flyway_schema_history`, ranks `1`–`11`) were historically executed by `installed_by = 'algoforge_app'`. Consequently, all `24` V11 triggers were created with `DEFINER = 'algoforge_app'@'127.0.0.1'`. Once `TRIGGER` was properly revoked from `algoforge_app`, MySQL evaluated the trigger `DEFINER` (`algoforge_app@127.0.0.1`), found no `TRIGGER` grant, and rejected ordinary DML (`INSERT`/`UPDATE`/`DELETE`) on every triggered table with error `1142`.

3. **`information_schema.TRIGGERS` Privilege Filtering:**<br>
   In MySQL `8.0.46`, `SELECT ... FROM information_schema.TRIGGERS` filters rows by whether the querying user has `TRIGGER` privilege on the triggered tables. Querying `information_schema.TRIGGERS` as CRUD-only `algoforge_app` returns `0` rows even when triggers exist and fire during DML; querying as `algoforge_migrator` or `root@localhost` reveals all `24` triggers.

4. **Binlog Creator Setting:**<br>
   Live `algoforge_dev` verified `@@GLOBAL.log_bin_trust_function_creators = 1`, allowing deterministic/non-binary-logging-annotated `CREATE TRIGGER` statements by `algoforge_migrator@127.0.0.1` without `SUPER` or `SET_USER_ID`.

---

## 3. Live `algoforge_dev` Verification Snapshot

Verified via `mysql --login-path=algoforge_admin` (`CURRENT_USER() = root@localhost`):

### 3.1 Account Privilege Verification
| Account | Grants Verified (`SHOW GRANTS`) |
|---|---|
| `'algoforge_app'@'127.0.0.1'` | `GRANT USAGE ON *.*`; `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` |
| `'algoforge_app'@'localhost'` | `GRANT USAGE ON *.*`; `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` |
| `'algoforge_migrator'@'127.0.0.1'` | `GRANT USAGE ON *.*`; `GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*` |

### 3.2 Flyway Schema History Integrity
- **Total rows:** `11` (`installed_rank` `1` through `11`), all with `success = 1`.
- **V11 entry:** `version = 11`, `description = triggers and immutability`, `script = V11__triggers_and_immutability.sql`, `checksum = -1599441462`, `installed_by = algoforge_app`.

### 3.3 Complete Live Inventory of All 24 V11 Triggers (`algoforge_dev`)

Every trigger below currently reports:
- **Current `DEFINER`:** `algoforge_app@127.0.0.1` *(unsafe runtime coupling; must be `algoforge_migrator@127.0.0.1`)*
- **`ACTION_ORIENTATION`:** `ROW` (`FOR EACH ROW`)
- **`SQL_MODE`:** `ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION`
- **`CHARACTER_SET_CLIENT`:** `utf8mb4`
- **`COLLATION_CONNECTION`:** `utf8mb4_0900_ai_ci`
- **`DATABASE_COLLATION`:** `utf8mb4_0900_ai_ci`

| # | Trigger Name | Table (`EVENT_OBJECT_TABLE`) | Timing | Event | Target `DEFINER` |
|---:|---|---|---|---|---|
| 1 | `trg_al_no_delete` | `audit_logs` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 2 | `trg_al_no_update` | `audit_logs` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 3 | `trg_ptx_before_insert_reversal` | `paper_transactions` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 4 | `trg_ptx_no_delete` | `paper_transactions` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 5 | `trg_ptx_no_update` | `paper_transactions` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 6 | `trg_ptran_before_insert_reversal` | `portfolio_transactions` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 7 | `trg_ptran_no_delete` | `portfolio_transactions` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 8 | `trg_ptran_no_update` | `portfolio_transactions` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 9 | `trg_sind_before_delete_immutable` | `strategy_indicators` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 10 | `trg_sind_before_insert_immutable` | `strategy_indicators` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 11 | `trg_sind_before_update_immutable` | `strategy_indicators` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 12 | `trg_si_before_delete_immutable` | `strategy_instruments` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 13 | `trg_si_before_insert_immutable` | `strategy_instruments` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 14 | `trg_si_before_update_immutable` | `strategy_instruments` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 15 | `trg_sp_before_delete_immutable` | `strategy_parameters` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 16 | `trg_sp_before_insert_immutable` | `strategy_parameters` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 17 | `trg_sp_before_update_immutable` | `strategy_parameters` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 18 | `trg_stf_before_delete_immutable` | `strategy_timeframes` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 19 | `trg_stf_before_insert_immutable` | `strategy_timeframes` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 20 | `trg_stf_before_update_immutable` | `strategy_timeframes` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 21 | `trg_sv_before_update_immutability` | `strategy_versions` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |
| 22 | `trg_tt_before_insert_reversal` | `trade_transactions` | `BEFORE` | `INSERT` | `algoforge_migrator@127.0.0.1` |
| 23 | `trg_tt_no_delete` | `trade_transactions` | `BEFORE` | `DELETE` | `algoforge_migrator@127.0.0.1` |
| 24 | `trg_tt_no_update` | `trade_transactions` | `BEFORE` | `UPDATE` | `algoforge_migrator@127.0.0.1` |

---

## 4. Security Decision

- **Never grant `TRIGGER` to `algoforge_app`:** Runtime accounts must never hold `CREATE/DROP TRIGGER` or execute trigger bodies under runtime-owned DDL identity.
- **Target Ownership:** All `24` triggers must be owned by `'algoforge_migrator'@'127.0.0.1'`, matching the migration account provisioned in Phase `16.4.1.3`.
- **Execution Gate:** Live `algoforge_dev` trigger re-creation is prepared in [ALGOFORGE_PHASE_16_4_1_4_REMEDIATION_PLAN.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_4_1_4_REMEDIATION_PLAN.md) and **not executed** until explicit separate approval is granted.
