# ALGOFORGE — PHASE 16.4.1.3
# RUNTIME DATABASE PRIVILEGE REMEDIATION REPORT

**Date:** 2026-12-01<br>
**Target Server:** `MySQL 8.0.46` (`127.0.0.1:3306`, schema `algoforge_dev`)<br>
**Administrator Session Verified:** `root@localhost` via local encrypted `--login-path=algoforge_admin` (`SELECT CURRENT_USER()`)<br>
**Scope:** Runtime account privilege restriction and credential rotation for `'algoforge_app'@'127.0.0.1'` and `'algoforge_app'@'localhost'`; zero edits to `algoforge_migrator@127.0.0.1`, unrelated MySQL accounts/databases, `V1`–`V11`, [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml), [.env.example](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.env.example), or frontend code.

---

## 1. Diagnosis of Previous Workbench `REVOKE` Errors & Trigger `DEFINER` State

1. **Previous Workbench SQL Syntax Diagnosis:**
   - Inspected MySQL Workbench SQL history (`%APPDATA%\MySQL\Workbench\sql_history\`): earlier `2026-11-30` and `2026-06-04` account provisioning (`CREATE USER`, `GRANT ALL PRIVILEGES ON algoforge_dev.*`, `algoforge_migrator@127.0.0.1` setup) was recorded, while failed `REVOKE` syntax attempts were not persisted before statement parsing rejection.
   - In MySQL `8.0`, schema-level `REVOKE ALL` errors occur if `GRANT OPTION` is combined with `ON db.*` in one clause (`REVOKE ALL PRIVILEGES, GRANT OPTION FROM ...` has no `ON` clause), if `ON algoforge_dev.*` is omitted, or if host strings containing dots are left unquoted.
   - Executed clean MySQL `8.0.46` schema-level statements using `--login-path=algoforge_admin` after confirming zero global privileges and `GRANT OPTION = NO` on both runtime accounts:
     ```sql
     REVOKE ALL PRIVILEGES ON algoforge_dev.* FROM 'algoforge_app'@'127.0.0.1';
     GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.* TO 'algoforge_app'@'127.0.0.1';
     REVOKE ALL PRIVILEGES ON algoforge_dev.* FROM 'algoforge_app'@'localhost';
     GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.* TO 'algoforge_app'@'localhost';
     FLUSH PRIVILEGES;
     ```
2. **Operational Finding / Blocker Discovered After `TRIGGER` Revocation (`DEFINER` Mismatch on Existing `algoforge_dev` `V11` Triggers):**
   - Querying `information_schema.TRIGGERS` on `algoforge_dev` proved that all **`24`** triggers created during Phase 16.3.1 `V11` execution currently have **`DEFINER = 'algoforge_app'@'127.0.0.1'`**.
   - In MySQL `8.0`, trigger execution checks the **trigger `DEFINER`'s** `TRIGGER` privilege. Once `TRIGGER` was properly revoked from `'algoforge_app'@'127.0.0.1'`, runtime DML against trigger-protected tables in `algoforge_dev` (`strategy_versions`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `portfolio_transactions`, `trade_transactions`, `paper_transactions`, `audit_logs`) fails with `ERROR 1142 (42000): TRIGGER command denied` until those `24` triggers in `algoforge_dev` are recreated under `DEFINER = 'algoforge_migrator'@'127.0.0.1'`.
   - Meanwhile, [PrivilegeSeparationIsolationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PrivilegeSeparationIsolationTest.java) proved (`3 / 3` passed) that when `V11` is applied by `'algoforge_migrator'@'127.0.0.1'`, all `24` triggers carry `DEFINER = 'algoforge_migrator'@'127.0.0.1'` and the CRUD-only runtime user `'algoforge_app'@'127.0.0.1'` executes `SELECT/INSERT/UPDATE/DELETE` cleanly without needing `TRIGGER`.
   - Respecting strict step boundaries (*"Only modify the two named runtime accounts and `algoforge_dev`-scoped permissions"*), `algoforge_app` was **not** re-granted `TRIGGER`, and `algoforge_dev` trigger DDL was **not** modified in this step; trigger `DEFINER` reassignment is tracked as the required follow-up operational action alongside the next Spring configuration step.

---

## 2. Exact Before / After Grants Matrix

| Account | Before (`SHOW GRANTS`) | After (`SHOW GRANTS`) | `GRANT OPTION` / Global Privs |
|---|---|---|---|
| `'algoforge_app'@'127.0.0.1'` | `GRANT USAGE ON *.*` <br> `GRANT ALL PRIVILEGES ON algoforge_dev.*` *(18 schema privileges including `CREATE`, `ALTER`, `DROP`, `INDEX`, `TRIGGER`)* | `GRANT USAGE ON *.*` <br> `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` *(4 CRUD privileges only)* | None (`is_grantable = NO`) |
| `'algoforge_app'@'localhost'` | `GRANT USAGE ON *.*` <br> `GRANT ALL PRIVILEGES ON algoforge_dev.*` *(18 schema privileges including `CREATE`, `ALTER`, `DROP`, `INDEX`, `TRIGGER`)* | `GRANT USAGE ON *.*` <br> `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` *(4 CRUD privileges only)* | None (`is_grantable = NO`) |
| `'algoforge_migrator'@'127.0.0.1'` *(Untouched)* | `GRANT USAGE ON *.*` <br> `GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*` | **Unchanged** *(verified identical)* | None (`is_grantable = NO`) |

`information_schema.schema_privileges` confirmed exactly **`4`** rows (`DELETE`, `INSERT`, `SELECT`, `UPDATE`) per runtime account on `algoforge_dev`, with **`0`** rows for `CREATE`, `ALTER`, `DROP`, `INDEX`, `REFERENCES`, `CREATE VIEW`, `SHOW VIEW`, `TRIGGER`, `EVENT`, `CREATE ROUTINE`, `ALTER ROUTINE`, `CREATE TEMPORARY TABLES`, `LOCK TABLES`, `EXECUTE`, or `GRANT OPTION`.

---

## 3. Credential Rotation & `.env` Synchronization Status

- **Runtime Password Generation:** Two independent **`32`-character** cryptographically random passwords were generated locally in-memory using `.NET` `System.Security.Cryptography.RandomNumberGenerator` (no plaintext exposed in CLI args, stdout, logs, or docs).
- **MySQL Accounts Rotated:**
  - `'algoforge_app'@'127.0.0.1'` — Rotated cleanly (`ALTER USER` via stdin to `mysql --login-path=algoforge_admin`).
  - `'algoforge_app'@'localhost'` — Rotated independently cleanly.
  - `'algoforge_migrator'@'127.0.0.1'` — Untouched (as instructed).
- **Local `.env` Update:** Ignored root `.env` (`DB_PASSWORD`) updated with the rotated `'algoforge_app'@'127.0.0.1'` secret; all other `.env` keys (`SERVER_PORT`, `SPRING_PROFILES_ACTIVE`, `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USER`, `FLYWAY_ENABLED`, `DELTA_EXCHANGE_ENABLED`) preserved intact.
- **Gitignore Verification:** [.gitignore](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.gitignore#L27-L29) explicitly ignores `.env` and `.env.*` (keeping only safe placeholder template [.env.example](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.env.example)).

---

## 4. `F-03` & `F-08` Status in This Subphase

- **`F-08` (Local Credential Rotation):** **COMPLETED** for both runtime accounts (`'algoforge_app'@'127.0.0.1'` and `'algoforge_app'@'localhost'`) and synchronized with `.env` (following earlier user rotation of `'algoforge_migrator'@'127.0.0.1'`).
- **`F-03` (Least-Privilege Runtime vs. Migration Separation):**
  - MySQL account grants separated and verified (`SELECT, INSERT, UPDATE, DELETE` only on runtime accounts; DDL/trigger grants isolated to `'algoforge_migrator'@'127.0.0.1'`).
  - Pending next step (per prompt scope boundary):
    1. Update [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml) & [.env.example](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.env.example) / `.env` to bind `FLYWAY_DB_USER` & `FLYWAY_DB_PASSWORD` cleanly to `spring.flyway.*`.
    2. Reassign `DEFINER` of the `24` existing `V11` triggers on `algoforge_dev` from `'algoforge_app'@'127.0.0.1'` to `'algoforge_migrator'@'127.0.0.1'` (recreating triggers via `algoforge_migrator` without modifying `V11` SQL file or `flyway_schema_history` checksums).
