# AlgoForge — Phase 16.4.2.3: RBAC & Authorization Test Report

**Date:** `2026-12-03`
**Execution Command:** `mvn.cmd -f backend\pom.xml -o "-Daether.syncContext.named.factory=rwlock-local" test`
**Build Result:** **`BUILD SUCCESS`** (`02:40 min`)
**Totals:** **`Tests run: 94, Failures: 0, Errors: 0, Skipped: 0`** (`35` test suites)

---

## 1. Phase 16.4.2.3 Targeted Verification Matrix (`RbacSeedAndAuthorizationIntegrationTest`)

Executed inside an isolated ephemeral MySQL `8.0.46` instance (`algoforge_migrator` running Flyway `V1`–`V12`; Spring runtime connecting strictly as CRUD-only `algoforge_app`):

| # | Required Verification Scenario | Verification Method | Result |
| --- | --- | --- | --- |
| 1 | All 4 approved roles (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`) seeded with expected UUID/metadata | JDBC `flyway_schema_history` (`12`) + `roleRepository.findAllByOrderByIdAsc()` UUID/flag assertions | **PASS** |
| 2 | All 26 approved permissions seeded with stable codes, categories & UUIDs | `permissionRepository.findAllByOrderByCategoryAscPermCodeAsc()` against `RbacConstants.APPROVED_PERMISSIONS` | **PASS** |
| 3 | Expected `role_permissions` mappings (`VIEWER=6`, `OPERATOR=16`, `RISK_OFFICER=14`, `ADMIN=16`, total `52`) | `rolePermissionRepository.findPermissionCodesByRoleId(...)` exact set equality assertions | **PASS** |
| 4 | `LIVE_EXECUTION_CONTROL` not granted by default to any system role | Negative set containment check across all 4 system roles | **PASS** |
| 5 | Repeatable V12 execution preserves existing roles, custom role (`CUSTOM_OBSERVER`), `permissions`, & `user_roles` without duplicates | Re-executed `V12__rbac_seed_catalogue.sql` twice via `algoforge_migrator` after creating custom role & user grant | **PASS** |
| 6 | Unauthenticated access returns `401 AUTHENTICATION_REQUIRED` | `GET /api/v1/admin/rbac/roles`, `GET /api/v1/auth/me` without bearer header | **PASS** |
| 7 | `VIEWER` denied admin/write endpoints (`403 ACCESS_DENIED`), allowed `/api/v1/auth/me` (`PROFILE_READ`) | `MockMvc` HTTP + JSON assertions for `rbac_viewer` | **PASS** |
| 8 | `OPERATOR` has strategy authoring/paper/manual-exit permissions; denied `USER_MANAGE`/`USER_READ` (`403`) & lacks `LIVE_APPROVE`/`RISK_EDIT`/`LIVE_EXECUTION_CONTROL` | `MockMvc` `GET /admin/rbac/permissions`, `POST /admin/users/.../roles` + `loadRolesAndPermissions` | **PASS** |
| 9 | `RISK_OFFICER` has `RISK_EDIT`/`KILL_SWITCH_*`/`AUDIT_READ`; denied `/admin/users/**` (`403`) & lacks `LIVE_APPROVE`/trading | `MockMvc` `POST /admin/users/.../disable` + `loadRolesAndPermissions` | **PASS** |
| 10 | `ADMIN` accesses RBAC catalogue & identity management while separated from `STRATEGY_WRITE`/`PAPER_TRADE_EXECUTE` & blocked from `audit_logs` mutation by V11 trigger | `MockMvc` `GET /admin/rbac/roles` & `/permissions` + JDBC `UPDATE audit_logs` (`SQLSTATE 45000`) | **PASS** |
| 11 | Locked and disabled accounts fail active sessions (`401`) and `DISABLED` accounts reject role assignment (`422`) | `POST /lock` -> `GET /me` (`401`), `POST /disable` -> `POST /roles` (`422 DISABLED_ACCOUNT_ROLE_MUTATION_FORBIDDEN`) | **PASS** |
| 12 | Self-role assignment & self-role revocation rejected (`403`) | `POST /admin/users/{self}/roles` (`SELF_ROLE_ASSIGNMENT_FORBIDDEN`), `DELETE /admin/users/{self}/roles/ADMIN` (`SELF_ROLE_REVOCATION_FORBIDDEN`) | **PASS** |
| 13 | Unauthorized role assignment by non-`USER_MANAGE` user rejected (`403 ACCESS_DENIED`) | `VIEWER` and `OPERATOR` attempting `POST /admin/users/.../roles` | **PASS** |
| 14 | Role grant and revocation invalidate target active sessions & refresh tokens immediately; forged JWT rejected (`401`) | Existing JWT `GET /me` (`401`), refresh (`401`), DB active session empty check, forged payload JWT (`401`), fresh re-login shows updated roles | **PASS** |
| 15 | Audit trail records `RBAC_ROLE_ASSIGNED`, `RBAC_ROLE_REVOKED`, `ACCESS_DENIED`, & `PRIVILEGED_OPERATION_DENIED` | `securityEventRepository` + `auditLogRepository` non-empty assertions per event type | **PASS** |
| 16 | Zero raw passwords, hashes, JWTs, or refresh tokens in audit/security records | Exhaustive substring exclusion across all `audit_logs` & `security_events` rows | **PASS** |

---

## 2. Full Backend Surefire Results (`35` Suites, `94` Tests)

| Suite | Tests | Failures | Errors | Skipped | Time (s) |
| --- | :---: | :---: | :---: | :---: | :---: |
| `com.algoforge.ApiExceptionAndResponseContractTest` | 4 | 0 | 0 | 0 | 8.203 |
| `com.algoforge.BeanValidationConventionsTest` | 3 | 0 | 0 | 0 | 0.134 |
| `com.algoforge.ConcurrencyLockingIsolationTest` | 5 | 0 | 0 | 0 | 33.730 |
| `com.algoforge.ConcurrencyLockingReadOnlyTest` | 2 | 0 | 0 | 0 | 6.237 |
| `com.algoforge.ConfigBindingTest` | 1 | 0 | 0 | 0 | 0.696 |
| `com.algoforge.DtoEntitySeparationConventionTest` | 4 | 0 | 0 | 0 | 0.473 |
| `com.algoforge.ExchangeInstrumentsSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.185 |
| `com.algoforge.ExchangeInstrumentsUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `com.algoforge.IdentityAndAuthIntegrationTest` | 3 | 0 | 0 | 0 | 22.380 |
| `com.algoforge.IdentityRbacSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.099 |
| `com.algoforge.JwtAndCryptoUnitTest` | 3 | 0 | 0 | 0 | 0.620 |
| `com.algoforge.LiveExecutionSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.098 |
| `com.algoforge.LiveExecutionUnitTest` | 2 | 0 | 0 | 0 | 0.004 |
| `com.algoforge.NotificationsAuditAndOutboxSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.140 |
| `com.algoforge.NotificationsAuditAndOutboxUnitTest` | 2 | 0 | 0 | 0 | 0.004 |
| `com.algoforge.PaginationIsolationTest` | 5 | 0 | 0 | 0 | 20.369 |
| `com.algoforge.PaginationReadOnlyTest` | 2 | 0 | 0 | 0 | 0.175 |
| `com.algoforge.PnlFeeFundingAndRiskEventsSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.077 |
| `com.algoforge.PnlFeeFundingAndRiskEventsUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `com.algoforge.PortfolioAccountsAndRiskConfigSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.091 |
| `com.algoforge.PortfolioAccountsAndRiskConfigUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `com.algoforge.PrivilegeSeparationIsolationTest` | 3 | 0 | 0 | 0 | 19.332 |
| `com.algoforge.RbacSeedAndAuthorizationIntegrationTest` | 2 | 0 | 0 | 0 | 20.290 |
| `com.algoforge.ResearchBacktestingSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.080 |
| `com.algoforge.ResearchBacktestingUnitTest` | 2 | 0 | 0 | 0 | 0.002 |
| `com.algoforge.SignalsAndPaperTradingSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.055 |
| `com.algoforge.SignalsAndPaperTradingUnitTest` | 2 | 0 | 0 | 0 | 0.002 |
| `com.algoforge.StrategyManagementSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.071 |
| `com.algoforge.StrategyManagementTriggerIsolationTest` | 2 | 0 | 0 | 0 | 20.503 |
| `com.algoforge.StrategyManagementUnitTest` | 2 | 0 | 0 | 0 | 0.006 |
| `com.algoforge.StrategyValidationSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.065 |
| `com.algoforge.StrategyValidationUnitTest` | 2 | 0 | 0 | 0 | 0.002 |
| `com.algoforge.TransactionConventionTest` | 3 | 0 | 0 | 0 | 0.143 |
| `com.algoforge.UtcTimezoneConfigurationTest` | 1 | 0 | 0 | 0 | 0.065 |
| `com.algoforge.UuidV7AndEntityUnitTest` | 3 | 0 | 0 | 0 | 0.006 |
| **TOTAL (`35` Suites)** | **94** | **0** | **0** | **0** | **~160s (`02:40 min`)** |

---

## 3. Environment & Isolation Hygiene Checks

- **Live `algoforge_dev` (`MySQL 8.0.46`):**
  - `flyway_schema_history`: `11` rows (`V1`–`V11` untouched)
  - Tables: `94` application tables (`roles=0`, `permissions=0`, `role_permissions=0`, `users=0`)
  - Runtime grants: `SELECT, INSERT, UPDATE, DELETE` only for `algoforge_app@127.0.0.1` and `algoforge_app@localhost`
- **Protected Artifacts:** `git status` confirms `V1`–`V11`, `.env`, `.gitignore`, `frontend/`, and `python/` are untouched.
- **Disposable Test Artifacts:** `0` leftover `algoforge-mysql*` directories in `%TEMP%`; `0` stray `java` or `mysqld` processes.
