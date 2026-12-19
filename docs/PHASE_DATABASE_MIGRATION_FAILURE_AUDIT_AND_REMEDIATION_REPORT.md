# AlgoForge — Database Migration Failure: Full Audit & Safe Remediation Report

- **Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)
- **Backend / Stack:** Spring Boot `4.1.2`, Flyway `12.4.0` (`flyway-core`, `flyway-mysql`), MySQL `8.0.46`, Maven `3.10.1`
- **Target Development Database:** `algoforge_dev` (`127.0.0.1:3306`) — **PRESERVED UNTOUCHED**
- **Git Baseline:** `main` @ `40d2f8d4c183fdfd3459178a03c693b987833a1f` (no commits or pushes)

---

## 1. Root Cause

### Source-Code Findings
1. **Fallback to Runtime Credentials in [`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L31-L41):**
   Before remediation, `spring.flyway` in `application.yml` declared:
   - `enabled: ${FLYWAY_ENABLED:true}` (auto-ran Flyway on normal app startup)
   - `user: ${FLYWAY_USER:${DB_USER}}` (silently fell back to runtime `DB_USER`)
   - `password: ${FLYWAY_PASSWORD:${DB_PASSWORD}}` (silently fell back to runtime `DB_PASSWORD`)
   - No `spring.flyway.url` (allowing Spring Boot `4.1.2` `FlywayAutoConfiguration$FlywayConfiguration.getMigrationDataSource` to fall back to the runtime Hikari `DataSource` whenever `spring.flyway.url` and `spring.flyway.user` were absent).
2. **Environment Configuration in `.env` and [`ConfigBindingTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ConfigBindingTest.java):**
   - Local `.env` sets `DB_USER=algoforge_app` and `FLYWAY_ENABLED=true`, while omitting `FLYWAY_USER` and `FLYWAY_PASSWORD`.
   - Phase `16.4.1.3` previously restricted `'algoforge_app'@'127.0.0.1'` and `'algoforge_app'@'localhost'` in MySQL to least-privilege DML only (`SELECT, INSERT, UPDATE, DELETE`) while provisioning `'algoforge_migrator'@'127.0.0.1'` for DDL + triggers, **without updating `application.yml`, `.env`, `.env.example`, or `ConfigBindingTest.java`**.
   - As a result, starting Spring Boot locally on `2026-12-19 18:23:48` caused Flyway to connect as `algoforge_app`, succeed on `V12__rbac_seed_catalogue.sql` (because `V12` contains only `INSERT` DML statements), and immediately fail on `V13__notification_and_audit_hardening.sql` (which starts with `ALTER TABLE`), recording `installed_by = 'algoforge_app'`, `success = 0` in `flyway_schema_history`.
3. **Java Runtime Selection Cause (Verified):**
   - `JAVA_HOME` is unset in the OS environment and `C:\Program Files\Common Files\Oracle\Java\javapath\java.exe` (Oracle Java `26.0.1`) precedes Eclipse Adoptium JDK `21.0.13` (`C:\Users\Sanket Amte\AppData\Local\Programs\Eclipse Adoptium\jdk-21.0.13.9-hotspot`) in `PATH`.

---

## 2. Exact V13 Failure Statement & Dependency Findings

### Exact Failing Statement ([`V13__notification_and_audit_hardening.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V13__notification_and_audit_hardening.sql#L11-L19))
The first SQL statement in `V13` requires `ALTER` privilege (and fails with MySQL Error `1142: ALTER command denied to user 'algoforge_app'@'127.0.0.1' for table 'notifications'`):
```sql
ALTER TABLE notifications
    ADD COLUMN paper_trading_session_id BIGINT UNSIGNED NULL AFTER order_id,
    ADD COLUMN paper_order_id BIGINT UNSIGNED NULL AFTER paper_trading_session_id,
    ADD COLUMN idempotency_key VARCHAR(128) NULL AFTER correlation_id,
    ADD CONSTRAINT uq_notif_user_idempotency UNIQUE (user_id, idempotency_key),
    ADD CONSTRAINT fk_notif_paper_session FOREIGN KEY (paper_trading_session_id) REFERENCES paper_trading_sessions (id) ON DELETE SET NULL,
    ADD CONSTRAINT fk_notif_paper_order FOREIGN KEY (paper_order_id) REFERENCES paper_orders (id) ON DELETE SET NULL,
    ADD KEY idx_notif_paper_session (paper_trading_session_id),
    ADD KEY idx_notif_paper_order (paper_order_id);
```

### Multi-Statement Analysis & V14–V20 Dependencies
- `V13` contains: (1) `ALTER TABLE notifications ...`, (2) `ALTER TABLE outbox_events ...`, (3) `INSERT INTO notification_templates ... ON DUPLICATE KEY UPDATE ...` (8 templates), and (4) `12` `CREATE TRIGGER` statements across `security_events`, `system_events`, `service_health_events`, `configuration_change_logs`, `strategy_deployment_audit`, and `exchange_connection_events`.
- Because Statement 1 (`ALTER TABLE notifications`) failed first (verified at `18ms` execution time), **none** of the later statements in `V13` ran (verified against live `algoforge_dev` below).
- **Hidden Operational Dependency Discovered on Live `algoforge_dev` (`Verified Fact`):** `SELECT @@VERSION, @@log_bin, @@log_bin_trust_function_creators` on `algoforge_dev` returned `8.0.46`, `1`, **`0`**. Because binary logging is ON (`@@log_bin = 1`) and `log_bin_trust_function_creators = 0`, even `algoforge_migrator` (which lacks `SUPER`/`SYSTEM_VARIABLES_ADMIN`) would hit **MySQL Error 1419** on line 116 (`CREATE TRIGGER trg_se_no_update`) of `V13` (and triggers in `V16`–`V19`) unless `SET PERSIST log_bin_trust_function_creators = 1;` is enabled by an admin beforehand. Failure to enable this beforehand would allow Statements 1–3 of `V13` to commit via MySQL implicit DDL commit and then fail mid-script on Statement 4!
- **Failed Flyway History Behavior:** Flyway `validate-on-migrate: true` blocks any subsequent migration (`V14`–`V20`) while `flyway_schema_history` contains a failed row (`version = '13'`, `success = 0`).
- **V14–V20 Dependencies on V13:** `V17` and `V18` insert rows into `notification_templates` (created in `V10`; `V13` seeds initial 8 templates) and `V16`–`V19` rely on `log_bin_trust_function_creators = 1` for triggers; `V14`–`V20` also depend on sequential Flyway ordering after `V13`.

---

## 3. Live `algoforge_dev` Database-State Findings (Strictly Read-Only)

All queries below executed strictly read-only via `mysql --login-path=algoforge_admin -D algoforge_dev` (`CURRENT_USER() = root@localhost`). **Zero rows, privileges, triggers, or schema objects were altered.**

| Check | Verified Result on `algoforge_dev` | Meaning |
|---|---|---|
| `flyway_schema_history` | Ranks `1`–`11` (`2026-11-30`, `installed_by='algoforge_app'`, `success=1`); Rank `12` (`2026-12-19 18:23:48`, `installed_by='algoforge_app'`, `success=1`); Rank `13` (`2026-12-19 18:23:48`, `checksum=311279161`, `installed_by='algoforge_app'`, `execution_time=18ms`, `success=0`) | `V1`–`V12` applied; `V13` failed cleanly without completing |
| `V13` columns on `notifications` (`paper_trading_session_id`, `paper_order_id`, `idempotency_key`) | `0` rows returned | First `V13` DDL statement did **not** apply |
| Indexes on `notifications` & `outbox_events` | Only `V10` indexes exist (`idx_notif_feed`, `idx_notif_order`, `idx_notif_risk_event`, `idx_notif_strategy_ver`, `idx_notif_template`, `PRIMARY`, `uq_notif_external_uuid`, `idx_outbox_pending`, `uq_outbox_idempotency_key`); `idx_notif_paper_session`, `idx_notif_paper_order`, `idx_outbox_agg_status_created` absent | No partial `V13` index changes exist |
| `V13` constraints on `notifications` | `0` rows returned (`uq_notif_user_idempotency`, `fk_notif_paper_session`, `fk_notif_paper_order` absent) | Clean pre-V13 state |
| `notification_templates` rows | `0` rows | `V13` `INSERT` did not execute |
| Triggers in `algoforge_dev` | `24` triggers (all from `V11`), all with `DEFINER = algoforge_migrator@127.0.0.1`; none of the `12` `V13` triggers exist | `V11` trigger state intact |
| Application table count & data check | `94` tables; `roles = 4`, `permissions = 26`, `users = 0`, `strategies = 0`, `portfolios = 0`, `paper_trading_sessions = 0` | `algoforge_dev` untouched before and after remediation |
| MySQL binary log / trigger setting | `@@VERSION = 8.0.46`, `@@log_bin = 1`, `@@log_bin_trust_function_creators = 0` | Requires admin `SET PERSIST log_bin_trust_function_creators = 1` before `algoforge_migrator` runs `V13` |

---

## 4. Database Permission Findings (`Verified Facts`)

- `'algoforge_app'@'127.0.0.1'`: `GRANT USAGE ON *.*`, `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` (strictly DML-only; zero `ALTER`, `CREATE`, `DROP`, `TRIGGER`).
- `'algoforge_app'@'localhost'`: `GRANT USAGE ON *.*`, `GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_dev.*` (strictly DML-only).
- `'algoforge_migrator'@'127.0.0.1'`: `GRANT USAGE ON *.*`, `GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON algoforge_dev.*`.
- Neither runtime nor migrator grants were altered on `algoforge_dev`.

---

## 5. Files Inspected

- Configuration & build: [`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml), [`.env.example`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.env.example), local `.env` (secret values redacted), [`pom.xml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/pom.xml)
- Spring Boot `4.1.2` / Flyway `12.4.0` bytecode (`javap`): `FlywayProperties`, `FlywayAutoConfiguration$FlywayConfiguration`, `FlywayConnectionDetails`, `DataSourceProperties`, `Flyway`
- Migrations: [`V12__rbac_seed_catalogue.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql), [`V13__notification_and_audit_hardening.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V13__notification_and_audit_hardening.sql), [`V14`–`V20` migration files](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/)
- Historical reports & tests: [`ALGOFORGE_PHASE_16_3_1_IMPLEMENTATION_REPORT.md`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_3_1_IMPLEMENTATION_REPORT.md), [`ALGOFORGE_PHASE_16_4_1_3_PRIVILEGE_REMEDIATION.md`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_4_1_3_PRIVILEGE_REMEDIATION.md), [`ALGOFORGE_PHASE_16_4_1_5_TRIGGER_DEFINER_REMEDIATION.md`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_4_1_5_TRIGGER_DEFINER_REMEDIATION.md), [`ConfigBindingTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ConfigBindingTest.java), [`PrivilegeSeparationIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PrivilegeSeparationIsolationTest.java), [`ConcurrencyLockingIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ConcurrencyLockingIsolationTest.java), [`PaginationIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PaginationIsolationTest.java)

---

## 6 & 7. Files Changed & Configuration / Code Remediations

1. **Added [`FlywayDatasourceSeparationConfig.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/config/FlywayDatasourceSeparationConfig.java):**
   - Active only when `spring.flyway.enabled=true` and Spring Boot `FlywayProperties` + `DataSourceProperties` beans exist.
   - Registers both a `FlywayConfigurationCustomizer` (runs before Flyway builds/connects) and a `FlywayMigrationStrategy` (runs before `flyway.migrate()`).
   - Enforces:
     - Explicit non-blank `spring.flyway.url`, `spring.flyway.user`, and `spring.flyway.password` (fails fast with `IllegalStateException` if missing/blank — prevents silent fallback to the runtime `DataSource`).
     - Rejects least-privilege runtime identities (`algoforge_app`, `algoforge_runtime`, `algoforge_dev_user`) and any `flywayUser` equal to `spring.datasource.username`.
     - Asserts `flyway.getConfiguration().getDataSource() != runtimeDataSource` (guarantees object-identity isolation from the runtime Hikari pool).
2. **Updated [`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L31-L41):**
   - Changed `spring.flyway.enabled` default from `true` to `false` (`${FLYWAY_ENABLED:false}`).
   - Added `spring.flyway.url: ${FLYWAY_URL:${spring.datasource.url}}` so Flyway builds its own `SimpleDriverDataSource`.
   - Removed runtime fallbacks: `user: ${FLYWAY_USER:}` and `password: ${FLYWAY_PASSWORD:}`.
   - Kept Hibernate `ddl-auto: none` (and `validate` in test/runtime validation), and kept `algoforge.exchange.delta-india.enabled`, `algoforge.market-data.delta-india.enabled`, `algoforge.market-data.redis.enabled`, and `algoforge.quant-engine.enabled` defaulted to `false`.
3. **Updated [`.env.example`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/.env.example#L10-L24):**
   - Set `DB_USER=algoforge_app` and `FLYWAY_ENABLED=false` by default, and documented mandatory `FLYWAY_USER=algoforge_migrator` + `FLYWAY_PASSWORD` + optional `FLYWAY_URL` when enabling Flyway. (Local `.env` credentials were NOT modified.)
4. **Updated / Added Backend Tests:**
   - [`ConfigBindingTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ConfigBindingTest.java): verifies `spring.flyway.user` does not inherit `algoforge_app` from `DB_USER` even against local `.env`, and verifies `spring.flyway.url` resolution.
   - [`ConcurrencyLockingIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/ConcurrencyLockingIsolationTest.java) & [`PaginationIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PaginationIsolationTest.java): upgraded disposable MySQL setup from shared `root` to separated `algoforge_app` (DML-only) + `algoforge_migrator` (DDL + triggers) with `spring.flyway.url` and ephemeral passwords.
   - Added [`FlywayDatasourceSeparationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/FlywayDatasourceSeparationTest.java): tests fail-fast behavior on missing/blank/runtime Flyway credentials, verified separated `SimpleDriverDataSource` identity (`algoforge_migrator`) vs runtime Hikari pool (`algoforge_app`), V13 failure reproduction under `algoforge_app`, repair + single-target V13 recovery, incremental V14–V20 execution, and Hibernate validation across all 106 entities.

---

## 8 & 9. Tests Executed, Disposable Databases & Java 21 Runtime

### Java 21 Session Commands (Verified — No System-Wide Changes)
Use these PowerShell commands in the current terminal session to select Eclipse Adoptium JDK `21.0.13` instead of Oracle Java `26.0.1`:
```powershell
$env:JAVA_HOME = "C:\Users\Sanket Amte\AppData\Local\Programs\Eclipse Adoptium\jdk-21.0.13.9-hotspot"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
java -version
```
Verified output: `openjdk version "21.0.13" 2026-10-20 LTS` / `OpenJDK Runtime Environment Temurin-21.0.13+9`.

### Test Results & Disposable Databases Used (All Passed Under Adoptium JDK `21.0.13`)
- **Focused Separation & V13 Recovery Run:**
  - Command: `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" "-Dtest=ConfigBindingTest,FlywayDatasourceSeparationTest,PrivilegeSeparationIsolationTest,ConcurrencyLockingIsolationTest,PaginationIsolationTest" test`
  - Result: **`17` tests run, `0` failures, `0` errors, `0` skipped** (`BUILD SUCCESS`)
- **Full Backend Regression & Package Run:**
  - Command: `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package`
  - Result: **`209` tests run, `0` failures, `0` errors, `0` skipped** (`BUILD SUCCESS` in `21m 19s`)
- **Disposable MySQL 8.0.46 Schemas Used:** `algoforge_disposable_v13_audit` and `algoforge_disposable_v13_recovery` inside [`FlywayDatasourceSeparationTest`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/FlywayDatasourceSeparationTest.java) (alongside each suite's isolated ephemeral temp-dir MySQL instances). Zero connections or writes to `algoforge_dev`.

---

## 10. Non-Executed V13 Recovery Plan for `algoforge_dev`

*(Prepared for operator review — NOT executed against `algoforge_dev`.)*

1. **Quiesce Connections & Verify Zero Active Writers:** Confirm no backend Java process is running on `8080` and `SELECT * FROM information_schema.PROCESSLIST WHERE DB = 'algoforge_dev'` shows no app/migrator writers.
2. **Back Up `algoforge_dev` Before Any Change:**
   ```powershell
   & "C:\Program Files\MySQL\MySQL Server 8.0\bin\mysqldump.exe" --login-path=algoforge_admin --single-transaction --routines --triggers --events --set-gtid-purged=OFF --databases algoforge_dev > algoforge_dev_pre_v13_backup.sql
   ```
3. **Re-Verify Pre-V13 Schema State & History Entry:** Confirm only `1` failed row exists in `flyway_schema_history` (`installed_rank = 13`, `version = '13'`, `success = 0`) and confirm `notifications` has no `V13` columns, `notification_templates` has `0` rows, and `TRIGGERS` count is `24`.
4. **Prevent Error 1419 Mid-Script Partial DDL Failure:** Under `root@localhost` (`--login-path=algoforge_admin`), persist trigger creation support before invoking `algoforge_migrator`:
   ```sql
   SET PERSIST log_bin_trust_function_creators = 1;
   ```
5. **Confirm Why `repair` Is Appropriate Here:** Because Section 3 proved **zero statements** from `V13` executed (`ALTER TABLE notifications` failed on the first DDL statement), the schema is identically at `V12`. Running official Flyway `repair` using the **dedicated `algoforge_migrator` identity** removes only the `success = 0` rank-13 failed entry without altering `V1`–`V12` checksums or user data. Never run `repair` blindly without confirming zero partial DDL state first.
6. **Execute `repair` + Target `V13` Exactly Once via `algoforge_migrator`:** Supply `FLYWAY_ENABLED=true`, `FLYWAY_USER=algoforge_migrator`, `FLYWAY_PASSWORD=<migrator-secret>` in the session only (NOT permanent `.env` `FLYWAY_ENABLED=true`) and run Flyway `repair` followed by `migrate -target=13` (or Spring Boot startup with `-Dspring.flyway.target=13` once `repair` has removed the `success = 0` row).
7. **Validate `V13` Before Proceeding to `V14`–`V20`:** Confirm:
   - `flyway_schema_history` shows `version = '13'`, `installed_by = 'algoforge_migrator'`, `success = 1`.
   - `notifications` has `paper_trading_session_id`, `paper_order_id`, `idempotency_key`, `uq_notif_user_idempotency`, `fk_notif_paper_session`, `fk_notif_paper_order`.
   - `outbox_events` has `idx_outbox_agg_status_created`.
   - `notification_templates` has `8` rows.
   - `information_schema.TRIGGERS` has `36` triggers (`24` from `V11` + `12` from `V13`), all owned by `DEFINER = 'algoforge_migrator'@'127.0.0.1'`.
   - Confirm existing `roles` (`4`), `permissions` (`26`), and any project records remain intact.
8. **Advance `V14`–`V20` Only When Ready (Separately Authorized):** Remove `target=13` and run `algoforge_migrator` to apply `V14`–`V20`, then immediately revert session/local `.env` to `FLYWAY_ENABLED=false` so runtime startup uses `algoforge_app` only.

---

## 11. Remaining Risks & Open Items / Unverified Assumptions

1. **Local `.env` Still Has `FLYWAY_ENABLED=true` Without `FLYWAY_USER`/`FLYWAY_PASSWORD`:** Because credential files were preserved untouched, starting Spring Boot locally without overriding `.env` will now **fail safely** via `FlywayDatasourceSeparationConfig` (prohibiting silent `algoforge_app` fallback). Updating local `.env` to `FLYWAY_ENABLED=false` requires operator action.
2. **MySQL `log_bin_trust_function_creators` on `algoforge_dev` Is Currently `0`:** Until an admin runs `SET PERSIST log_bin_trust_function_creators = 1;`, `algoforge_migrator` would fail halfway through `V13` at `CREATE TRIGGER` (Error `1419`) AFTER committing the `ALTER TABLE` statements.
3. **Production/Runtime Spring Startup Against `algoforge_dev` Not Executed (`By Design`):** Live startup against `algoforge_dev` with `FLYWAY_ENABLED=false` cannot succeed with `ddl-auto: validate` until `V13`–`V20` are promoted; currently `application.yml` uses `ddl-auto: none` and `algoforge_dev` remains intentionally untouched at `V12` (+ failed `V13`).
4. **Migration Checklist Note:** On `algoforge_dev`, ranks `1`–`12` in `flyway_schema_history` still show historical `installed_by = 'algoforge_app'` from when `algoforge_app` temporarily held schema privileges in Phase `16.3.1`; those rows are untouched (`V11` trigger `DEFINER`s were already reassigned to `algoforge_migrator@127.0.0.1` in Phase `16.4.1.5`).

---

## 12. Exact Manual Steps Requiring User Approval

None of the following were executed; all await your explicit approval:

1. **Select Adoptium JDK 21 in the current PowerShell terminal** (no system-wide change):
   ```powershell
   $env:JAVA_HOME = "C:\Users\Sanket Amte\AppData\Local\Programs\Eclipse Adoptium\jdk-21.0.13.9-hotspot"
   $env:Path = "$env:JAVA_HOME\bin;$env:Path"
   ```
2. **Update local `.env`** (gitignored) to set `FLYWAY_ENABLED=false` for normal runtime, and keep `FLYWAY_USER` / `FLYWAY_PASSWORD` isolated to migration sessions (never equal to `algoforge_app`).
3. **Back up `algoforge_dev`** using `mysqldump --login-path=algoforge_admin ... algoforge_dev > algoforge_dev_pre_v13_backup.sql`.
4. **Persist trigger creation permission on MySQL `8.0.46`** (using `--login-path=algoforge_admin`):
   ```sql
   SET PERSIST log_bin_trust_function_creators = 1;
   ```
5. **Run official Flyway repair + `V13` migration as `algoforge_migrator@127.0.0.1`** against `algoforge_dev`, validate the 3 `notifications` columns, `outbox_events` index, `8` `notification_templates` rows, and `36` triggers, and decide separately whether to promote `V14`–`V20` to `algoforge_dev`.
