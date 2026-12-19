# AlgoForge — Database Migration Second Safety Review (Read-Only)

- **Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)
- **Scope:** Strictly read-only second safety audit of the database migration failure remediation and `V13` recovery plan
- **Target Database:** `algoforge_dev` (`127.0.0.1:3306`, MySQL `8.0.46`) — **UNTOUCHED**
- **Git Baseline:** `main` @ `40d2f8d4c183fdfd3459178a03c693b987833a1f` (zero repository files, credentials, server settings, or Git history modified during this review)

---

## Executive Verdict

- **Do NOT use `SET PERSIST log_bin_trust_function_creators = 1`** on `algoforge_dev` and **do NOT execute `V13` recovery yet without closing two critical guards identified below**:
  1. Running `V13` as `algoforge_migrator@127.0.0.1` while `log_bin = ON` and `log_bin_trust_function_creators = OFF` (`0`) **causes partial DDL execution** (`ALTER TABLE notifications` and `ALTER TABLE outbox_events` implicitly commit in MySQL `8.0.46` before line `116` `CREATE TRIGGER trg_se_no_update` fails with `ERROR 1419`), leaving `algoforge_dev` in a broken half-migrated state where re-running `V13` fails with duplicate-column errors.
  2. Application startup with `spring.flyway.enabled=false` + `ddl-auto: validate` (Question 8) is **not** currently configured in `application.yml` (`ddl-auto` is `none`) and **cannot** pass against `algoforge_dev` while `algoforge_dev` remains at `V12` (`106` JPA entities expect `V20`).
- Instead of `SET PERSIST` or permanent `*.*` privileges, this review identifies two **safer, non-persistent alternatives** (preferring temporary `SET GLOBAL log_bin_trust_function_creators = 1` reverted immediately to `0` after the maintenance window).

---

## Evidence Classification

- **Verified Facts (Read-Only Inspection of `algoforge_dev`):**
  - `version = 8.0.46`, `log_bin = ON`, `binlog_format = ROW`, `log_bin_trust_function_creators = OFF`, `gtid_mode = OFF`, `enforce_gtid_consistency = OFF`, `sql_mode = ONLY_FULL_GROUP_BY,STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION`, `transaction_isolation = REPEATABLE-READ`, `innodb_strict_mode = ON`, `lower_case_table_names = 1`.
  - `mysql.user` global privileges for `algoforge_app@127.0.0.1`, `algoforge_app@localhost`, and `algoforge_migrator@127.0.0.1`: `Super_priv = N`, `Create_priv = N`, `Trigger_priv = N`, `Alter_priv = N`, `Shutdown_priv = N`; `information_schema.USER_PRIVILEGES` shows only `USAGE` (`*.*`) for all three.
  - `algoforge_migrator@127.0.0.1` schema grants: `SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*`.
  - `algoforge_app@127.0.0.1` and `algoforge_app@localhost` schema grants: `SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*`.
  - `flyway_schema_history`: ranks `1`–`12` have `success = 1`; rank `13` (`V13__notification_and_audit_hardening.sql`) has `success = 0`, `installed_by = 'algoforge_app'`. Schema has `94` tables, `24` `V11` triggers, `0` `V13` columns/indexes/FKs on `notifications`, `0` rows in `notification_templates`.
- **Source-Code Findings:** Inspected `application.yml`, `.env.example`, `FlywayDatasourceSeparationConfig.java`, `V13`–`V20` SQL scripts, and JUnit harnesses.
- **Test-Database Results (Ephemeral Disposable MySQL `8.0.46` with `log_bin = ON`, `binlog_format = ROW`, `log_bin_trust_function_creators = OFF`):**
  - **Case 1 (`algoforge_migrator` + `log_bin_trust_function_creators = OFF`):** Executing `V13` failed at line `116` with `ERROR 1419 (HY000)` **after** `ALTER TABLE notifications` (3 columns added), `ALTER TABLE outbox_events`, and `INSERT INTO notification_templates` (8 rows) had already succeeded and committed (`trig_cnt` stayed `24`).
  - **Case 2 (Individual dynamic privileges with `log_bin_trust_function_creators = OFF`):**
    - `TRIGGER ON db.*` + `BINLOG_ADMIN ON *.*`: **FAILED (`ERROR 1419`)**
    - `TRIGGER ON db.*` + `SYSTEM_VARIABLES_ADMIN ON *.*`: **FAILED (`ERROR 1419`)**
    - `TRIGGER ON db.*` + `SET_USER_ID ON *.*`: **SUCCEEDED (`EXIT = 0`)**
  - **Case 3 (`SUPER ON *.*` with `log_bin_trust_function_creators = OFF`):** `V13`–`V20` all executed cleanly (`EXIT = 0`, `55` total triggers).
  - **Case 4 (Temporary `SET GLOBAL log_bin_trust_function_creators = 1` -> `algoforge_migrator` creates trigger -> `SET GLOBAL log_bin_trust_function_creators = 0`):** Trigger created with `DEFINER = 'algoforge_migrator'@'127.0.0.1'` and continued firing cleanly (`EXIT = 0`) after reverting `log_bin_trust_function_creators` back to `OFF`.
- **Unverified Assumptions Explicitly Avoided / Noted:**
  - `algoforge_dev` local MySQL `my.ini` / `mysqld-auto.cnf` files outside the project workspace were not accessed directly; server state was verified via `SHOW VARIABLES`.
  - Earlier JUnit integration tests (`FlywayDatasourceSeparationTest` etc.) launched `mysqld` with `--log-bin-trust-function-creators=1`, which had masked `ERROR 1419` until tested empirically in this second review.

---

## Detailed Answers to Questions 1–10

### 1. Is `SET PERSIST log_bin_trust_function_creators = 1` genuinely required for V13 on this MySQL 8.0 server?
**No.** Making the change **persistent** (`SET PERSIST`) is **not** required.
On MySQL `8.0.46` with `log_bin = ON` and `log_bin_trust_function_creators = OFF`, creating triggers requires **one** of:
1. Temporarily setting `log_bin_trust_function_creators = 1` only for the migration window (`SET GLOBAL log_bin_trust_function_creators = 1;` -> run migrations -> `SET GLOBAL log_bin_trust_function_creators = 0;`), leaving server configuration and restarts (`OFF`) unchanged; **or**
2. Creating the triggers using an account that holds `SET_USER_ID ON *.*` (or deprecated `SUPER ON *.*`) without modifying `log_bin_trust_function_creators` at all.

Once a trigger exists, MySQL does **not** require `log_bin_trust_function_creators = 1` or `SUPER`/`SET_USER_ID` to execute that trigger on `INSERT`/`UPDATE`/`DELETE` (verified empirically in Case 4).

---

### 2. Which exact V13 trigger statements cause MySQL error 1419?
All **12 `CREATE TRIGGER` statements** in [`V13__notification_and_audit_hardening.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V13__notification_and_audit_hardening.sql#L116-L198) fail the MySQL `8.0.46` Error `1419` check when `log_bin = ON`, `log_bin_trust_function_creators = 0`, and the migrating account lacks `SET_USER_ID` / `SUPER`. The very first failing statement is line `116`:
- Lines `116–121`: `CREATE TRIGGER trg_se_no_update BEFORE UPDATE ON security_events` (**exact failure point**)
- Lines `123–128`: `CREATE TRIGGER trg_se_no_delete BEFORE DELETE ON security_events`
- Lines `130–135`: `CREATE TRIGGER trg_syse_no_update BEFORE UPDATE ON system_events`
- Lines `137–142`: `CREATE TRIGGER trg_syse_no_delete BEFORE DELETE ON system_events`
- Lines `144–149`: `CREATE TRIGGER trg_she_no_update BEFORE UPDATE ON service_health_events`
- Lines `151–156`: `CREATE TRIGGER trg_she_no_delete BEFORE DELETE ON service_health_events`
- Lines `158–163`: `CREATE TRIGGER trg_ccl_no_update BEFORE UPDATE ON configuration_change_logs`
- Lines `165–170`: `CREATE TRIGGER trg_ccl_no_delete BEFORE DELETE ON configuration_change_logs`
- Lines `172–177`: `CREATE TRIGGER trg_sda_no_update BEFORE UPDATE ON strategy_deployment_audit`
- Lines `179–184`: `CREATE TRIGGER trg_sda_no_delete BEFORE DELETE ON strategy_deployment_audit`
- Lines `186–191`: `CREATE TRIGGER trg_ece_no_update BEFORE UPDATE ON exchange_connection_events`
- Lines `193–198`: `CREATE TRIGGER trg_ece_no_delete BEFORE DELETE ON exchange_connection_events`

*(Additionally, `V16` defines `3` triggers, `V17` defines `10` triggers, `V18` defines `2` triggers, and `V19` defines `4` triggers — all `19` of those later triggers are subject to the exact same `ERROR 1419` rule under `log_bin = ON`, `log_bin_trust_function_creators = OFF`.)*

---

### 3. Can the migration safely be executed using a dedicated, appropriately privileged migration identity without changing this global server setting?
**Yes — mechanically verified, with important privilege caveats:**
- Testing on disposable MySQL `8.0.46` (`log_bin = ON`, `binlog_format = ROW`, `log_bin_trust_function_creators = OFF`) proved that granting **`SET_USER_ID ON *.*`** (or deprecated `SUPER ON *.*`) allows `CREATE TRIGGER` without touching `log_bin_trust_function_creators`. `BINLOG_ADMIN` and `SYSTEM_VARIABLES_ADMIN` do **not** suffice.
- **Safety caveat:** `SET_USER_ID ON *.*` (like `SUPER`) is a **global (`*.*`) privilege** that lets the holder specify arbitrary `DEFINER` values (including `'root'@'localhost'`) on triggers, views, or stored routines while granted.
- Therefore:
  - **Never** leave `SET_USER_ID` or `SUPER` permanently granted to `algoforge_migrator`.
  - Either use `SET_USER_ID` only ephemerally (granted before migration and `REVOKE`d immediately afterward), **or** keep `algoforge_migrator` free of `*.*` privileges and use temporary non-persisted `SET GLOBAL log_bin_trust_function_creators = 1` / `0` (recommended below).

---

### 4. What are the security implications of enabling `log_bin_trust_function_creators` globally and persistently?
1. **Persistent Weakening Across Restarts:** `SET PERSIST` writes the override into `mysqld-auto.cnf`, permanently changing server-wide behavior across restarts.
2. **Server-Wide Scope (All Databases & Accounts):** It applies to every database and every MySQL user on the server, not just `algoforge_dev` / `algoforge_migrator`.
3. **Bypass of Stored-Program / Trigger Creation Guard:** Under `log_bin = ON`, any user granted `TRIGGER` or `CREATE ROUTINE` on any schema can create triggers or non-deterministic stored functions (`NO SQL` / `DETERMINISTIC` declaration checks relaxed). While `algoforge_app` lacks `TRIGGER` and `CREATE ROUTINE`, persistent lowering violates least-privilege defense-in-depth if other schemas or accounts exist or are later provisioned on the MySQL host.
4. *(Operational note: because `binlog_format = ROW` is active on `algoforge_dev`, row-based binary logging already logs row images rather than trigger statement re-execution, reducing replication-drift risk — which makes a **temporary** maintenance-window `SET GLOBAL` far less risky than `SET PERSIST`.)*

---

### 5. Does the existing `algoforge_migrator@127.0.0.1` account have every privilege required for V13–V20?
- **Schema-level (`algoforge_dev.*`):** **Yes.** `algoforge_migrator@127.0.0.1` holds `SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*`. Across `V13–V20`, migrations execute only `ALTER TABLE`, `CREATE TABLE`, `CREATE INDEX`/constraints, `INSERT`/`ON DUPLICATE KEY UPDATE`, `UPDATE` (e.g. V14 seed updates), and `CREATE TRIGGER` (`0` stored functions, `0` stored procedures, `0` events, `0` cross-schema foreign keys).
- **Trigger-binlog check (`*.*`):** **No, not alone under `log_bin_trust_function_creators = OFF`.** Because `algoforge_migrator@127.0.0.1` holds only `USAGE ON *.*` (zero `SET_USER_ID` or `SUPER`), running `V13` or `V16`–`V19` while `log_bin = ON` and `log_bin_trust_function_creators = OFF` fails at the first `CREATE TRIGGER` with `ERROR 1419` (verified in Case 1). Either temporary `SET GLOBAL log_bin_trust_function_creators = 1` (then `0`) or temporary `SET_USER_ID ON *.*` (then `REVOKE`) is required during trigger-creating migrations (`V13`, `V16`–`V19`).

---

### 6. Does the actual V13 migration work correctly on a disposable MySQL instance with binary logging enabled and the same relevant server settings?
- **Under identical settings (`log_bin = ON`, `binlog_format = ROW`, `log_bin_trust_function_creators = OFF`, same `sql_mode`) with `algoforge_migrator` unchanged:** **NO — `V13` fails cleanly at line `116` (`ERROR 1419`) AFTER implicitly committing Statements 1–3** (Case 1).
- **Under the same settings with `SET_USER_ID` / `SUPER`, or with temporary `SET GLOBAL log_bin_trust_function_creators = 1`:** **YES** — all statements in `V13` (and `V14–V20`) succeed cleanly (`36` triggers after `V13`; `55` triggers after `V20`), and all triggers remain functional after reverting `log_bin_trust_function_creators = 0`.
- **Important nuance:** In Flyway JUnit tests (`FlywayDatasourceSeparationTest`), `mysqld` was started with `--log-bin-trust-function-creators=1`; therefore the raw `ERROR 1419` check was newly verified in this second review using a disposable `mysqld 8.0.46` instance configured identically to `algoforge_dev`.

---

### 7. Is the Flyway configuration guaranteed to use dedicated credentials and never fall back to the runtime account?
**Strongly enforced in Spring Boot startup, with four subtle boundaries to understand:**
- **Guaranteed inside Spring Boot:**
  1. [`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L31-L41) defaults `spring.flyway.enabled` to `false` and binds `user: ${FLYWAY_USER:}` / `password: ${FLYWAY_PASSWORD:}` (no `${DB_USER}` fallback) plus explicit `url: ${FLYWAY_URL:${spring.datasource.url}}`.
  2. [`FlywayDatasourceSeparationConfig`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/FlywayDatasourceSeparationConfig.java) runs both before `Flyway` initializes (`FlywayConfigurationCustomizer`) and before `migrate()` (`FlywayMigrationStrategy`), rejecting blank `url`/`user`/`password`, rejecting `algoforge_app` / `algoforge_runtime` / `algoforge_dev_user`, rejecting `flywayUser == spring.datasource.username`, and verifying `flyway.getConfiguration().getDataSource() != runtimeDataSource`.
- **Residual boundaries / edge cases (read-only observations):**
  1. **Direct Flyway CLI / non-Spring tools:** If an operator runs Flyway CLI directly with `-user=algoforge_app`, MySQL still blocks DDL (`ALTER`/`CREATE`/`TRIGGER`), **but `algoforge_app` still holds `SELECT, INSERT, UPDATE, DELETE` on `algoforge_dev.*` (including `flyway_schema_history`)** and could theoretically apply a DML-only migration like `V12`.
  2. **Hibernate / JDBC URL param smuggling:** If someone configured `spring.datasource.username=dummy` and hid `?user=algoforge_app` in `DB_HOST`/JDBC query string, `dataSourceProperties.getUsername()` wouldn't inspect query parameters (`RESERVED_RUNTIME_USERS` still blocks `FLYWAY_USER=algoforge_app`).
  3. **Custom `@FlywayDataSource` / `FlywayConnectionDetails` beans or non-`RESERVED_RUNTIME_USERS` alias:** No such beans exist in the codebase, and exact-match checks (`flywayUser != runtimeUser`) cover custom runtime usernames provided via `spring.datasource.username`.
  4. **Local `.env`:** Currently still contains `FLYWAY_ENABLED=true` with unset `FLYWAY_USER`/`FLYWAY_PASSWORD` (preserved per rules); starting Spring Boot right now fails fast inside `FlywayDatasourceSeparationConfig` without touching MySQL.

---

### 8. Can the application run with Flyway disabled while preserving Hibernate schema validation?
- **Current configuration fact:** [`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L22-L26) currently sets `spring.jpa.hibernate.ddl-auto: none` (NOT `validate`).
- **Architectural answer:**
  - **After `algoforge_dev` is promoted to `V20`:** **Yes.** Spring Boot runs cleanly with `spring.flyway.enabled=false` and `spring.jpa.hibernate.ddl-auto=validate` using only `algoforge_app` (`SELECT, INSERT, UPDATE, DELETE`), as already verified in `PrivilegeSeparationIsolationTest` and the `13` schema validation tests.
  - **Right now while `algoforge_dev` is at `V12`:** **No.** Setting `ddl-auto=validate` against `algoforge_dev` while it is at `V12` (+ failed `V13`) will fail startup immediately because the `106` compiled JPA entities require tables/columns introduced in `V13`–`V20`.

---

### 9. What exact backup and verification steps are required before attempting V13 on the existing database?
1. **Confirm quiescence (`root@localhost` via `--login-path=algoforge_admin`):** Confirm port `8080` has no Java process and `information_schema.PROCESSLIST`, `INNODB_TRX`, and `performance_schema.metadata_locks` show zero active transactions or writers on `algoforge_dev`.
2. **Create and verify full logical backup (`mysqldump`):**
   ```powershell
   & "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe" --login-path=algoforge_admin --single-transaction --routines --triggers --events --set-gtid-purged=OFF --databases algoforge_dev > algoforge_dev_pre_v13_backup.sql
   ```
   Verify the dump is non-empty, exits cleanly (`$LASTEXITCODE -eq 0`), and contains `CREATE DATABASE`, `flyway_schema_history`, `roles`, `permissions`, and all `24` `V11` triggers.
3. **Re-verify exact pre-V13 baseline state on `algoforge_dev`:**
   - `flyway_schema_history`: ranks `1`–`12` (`success = 1`), rank `13` (`version = '13'`, `success = 0`, `checksum = 311279161`).
   - Zero `V13` artifacts exist (`notifications` lacks `paper_trading_session_id`/`paper_order_id`/`idempotency_key`; `notification_templates` count = `0`; `TRIGGERS` count = `24`).
   - Baseline row counts (`roles = 4`, `permissions = 26`, and any project records) recorded before touching anything.
4. **Verify `algoforge_migrator@127.0.0.1` login works cleanly** (`SELECT CURRENT_USER()`).

---

### 10. Is there any possibility of V13 partially executing on the existing database despite the current inspection results?
- **Already partially executed right now?** **No.** Verified directly against `algoforge_dev` (`0` `V13` columns, indexes, FKs, templates, or triggers exist; `Statement 1` failed immediately).
- **Risk of partial execution WHEN running `V13` later:** **YES — critical risk.**
  - In MySQL `8.0.46`, `ALTER TABLE` performs an **implicit commit** even when Flyway wraps a migration in a transaction (`executeInTransaction = true`).
  - Therefore, if Statement 1 (`ALTER TABLE notifications`) succeeds under `algoforge_migrator`, Statement 2 (`ALTER TABLE outbox_events`) succeeds, Statement 3 (`INSERT INTO notification_templates`) succeeds, and Statement 4 (`CREATE TRIGGER trg_se_no_update`) fails with **`ERROR 1419`** (as directly reproduced in Case 1!), Statements 1–3 are **already permanently committed**, `flyway_schema_history` records `success = 0` for `V13`, and simply re-running `V13` after repair fails with `Duplicate column name 'paper_trading_session_id'`.
  - Avoiding `ERROR 1419` (via Option A or Option B below) **before** executing `V13` eliminates this partial-DDL failure mode.

---

## Exact MySQL Privileges Required

- **Runtime (`'algoforge_app'@'127.0.0.1'`, `'algoforge_app'@'localhost'`):**
  `USAGE ON *.*` + `SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` (already exact; keep unchanged).
- **Migration (`'algoforge_migrator'@'127.0.0.1'`):**
  - Existing schema grant: `SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*` — sufficient for **all non-trigger DDL/DML in `V13`–`V20`**, and sufficient for `V13`/`V16`–`V19` triggers **when** `log_bin_trust_function_creators = 1` temporarily OR when paired with temporary `SET_USER_ID ON *.*`.
  - **Recommended:** Keep `algoforge_migrator` permanently at zero `*.*` privileges and temporarily toggle `SET GLOBAL log_bin_trust_function_creators = 1` (reverted to `0` right after) in an admin session.

---

## Safer Alternatives to `SET PERSIST log_bin_trust_function_creators = 1`

| Option | Global Persistent Impact? | Grants `*.*` to `algoforge_migrator`? | Trigger `DEFINER` | Recommendation |
|---|---|---|---|---|
| **Alt A: Temporary `SET GLOBAL log_bin_trust_function_creators = 1` -> `V13` (or `V13..V20`) -> `SET GLOBAL ... = 0`** | **No** (reverts immediately & on restart) | **No** (`algoforge_dev.*` only) | `algoforge_migrator@127.0.0.1` | **Recommended** for local/dev maintenance window |
| **Alt B: Temporary `GRANT SET_USER_ID ON *.*` -> migrate -> `REVOKE SET_USER_ID ON *.*`** | **No** | Temporary only (allows arbitrary `DEFINER` during window) | `algoforge_migrator@127.0.0.1` | Acceptable fallback if modifying `SET GLOBAL` is disallowed and CI revokes immediately |
| **Old Proposal (`SET PERSIST log_bin_trust_function_creators = 1`)** | **Yes** (writes `mysqld-auto.cnf` permanently) | No | `algoforge_migrator@127.0.0.1` | Not recommended — unnecessary persistent relaxation |

---

## Safe Step-by-Step Recovery Plan & Rollback Considerations

*(For review only — **NOT executed**; requires explicit user approval before each step.)*

### Prerequisites
- Eclipse Adoptium JDK `21.0.13` selected in terminal (`$env:JAVA_HOME = "C:\Users\Sanket Amte\AppData\Local\Programs\Eclipse Adoptium\jdk-21.0.13.9-hotspot"; $env:Path = "$env:JAVA_HOME\bin;$env:Path"`).
- `algoforge_migrator@127.0.0.1` password available in operator secret store / session env.
- Local `.env` updated separately by user so `FLYWAY_ENABLED=false` during normal runtime runs.

### Recovery Procedure (Preserving All Existing Records)
1. **Quiesce & Verify Pre-State:** Confirm zero active writers on `algoforge_dev`; verify rank `13` is `success = 0` and zero `V13` objects exist.
2. **Take Verified Logical Backup:** Run `mysqldump --login-path=algoforge_admin --single-transaction --routines --triggers --events --set-gtid-purged=OFF --databases algoforge_dev > algoforge_dev_pre_v13_backup.sql` and verify dump contents.
3. **Temporarily Enable Trigger Creation in Memory Only (`root@localhost`):**
   ```sql
   SET GLOBAL log_bin_trust_function_creators = 1;
   ```
   *(Do **NOT** use `SET PERSIST`.)*
4. **Repair Rank-13 Failed Entry Only via `algoforge_migrator`:** Safe solely because Step 1 confirmed zero `V13` DDL/DML ran. Run Flyway `repair` as `algoforge_migrator` (removes rank-13 `success = 0` row; `V1`–`V12` checksums and data untouched).
5. **Apply `V13` Alone (`target=13`) via `algoforge_migrator`:** Pass session-scoped `FLYWAY_ENABLED=true`, `FLYWAY_USER=algoforge_migrator`, `FLYWAY_PASSWORD=<secret>`, and `--spring.flyway.target=13` (plus `DELTA_EXCHANGE_ENABLED=false`, `MARKET_DATA_DELTA_INDIA_ENABLED=false`). Verify `flyway_schema_history` shows `version = '13'`, `installed_by = 'algoforge_migrator'`, `success = 1`.
6. **Optional Decision Point — Promote `V14`–`V20` Before Reverting `SET GLOBAL`:** Because `V16`–`V19` also create triggers (`19` triggers), either run `V14`–`V20` in the same authorized maintenance window before Step 7, or revert `SET GLOBAL` now and re-enable temporarily when `V14`–`V20` are authorized later.
7. **Immediately Revert Global Variable (`root@localhost`):**
   ```sql
   SET GLOBAL log_bin_trust_function_creators = 0;
   SHOW VARIABLES LIKE 'log_bin_trust_function_creators'; -- Must read OFF
   ```
8. **Post-Recovery Validation:** Verify `notifications` columns/FKs/indexes, `outbox_events` index, `8` rows in `notification_templates`, `36` triggers (`24` V11 + `12` V13, all `DEFINER = algoforge_migrator@127.0.0.1`), `roles = 4`, `permissions = 26`, zero `algoforge_app` privilege escalation, and `FLYWAY_ENABLED=false` restored for normal app runtime. *(Note: update `application.yml` `ddl-auto` to `validate` only after `V14`–`V20` are also promoted to `algoforge_dev`.)*

### Rollback Considerations
- Because MySQL `ALTER TABLE` commits implicitly, **if any step in `V13` fails mid-script, restore from `algoforge_dev_pre_v13_backup.sql`** into `algoforge_dev` (preserving any concurrent writes should never be needed because Step 1 quiesces writers beforehand) rather than deleting rows from `flyway_schema_history` and retrying on top of half-altered tables.
- If `V13` succeeds and `SET GLOBAL log_bin_trust_function_creators = 0;` is executed, zero server persistence remains (`mysqld-auto.cnf` untouched) and existing triggers continue functioning normally.
