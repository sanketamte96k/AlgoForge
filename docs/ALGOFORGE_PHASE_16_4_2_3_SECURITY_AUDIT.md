# AlgoForge — Phase 16.4.2.3: Security Audit & Authorization Hardening Report

**Audit Target:** Phase 16.4.2.3 RBAC Seed Catalogue, Spring Security Authorization Chain & Database Privilege Boundaries
**Auditor Mode:** Code & Runtime Verification (Isolated Disposable MySQL `8.0.46` + Read-Only Live `algoforge_dev` Inspection)
**Date:** `2026-12-03`

---

## 1. Security Controls Verified

| Control Area | Verification Finding | Evidence |
| --- | --- | --- |
| **DB-Backed Authority Resolution** | `JwtAuthenticationFilter` validates HS256 JWT signature + session status (`JwtTokenService` + `AuthService.resolveActivePrincipal`), and resolves authorities strictly from MySQL (`RbacService.loadAuthoritiesForUser`) on every authenticated request. Client-supplied roles or tampered JWT payloads are never trusted. | `JwtAuthenticationFilter.java`, `RbacSeedAndAuthorizationIntegrationTest` (forged payload `401`) |
| **Fail-Closed Endpoint & Method Security** | `@EnableMethodSecurity` active; `SecurityConfig` restricts `/api/v1/admin/users/**` to `USER_MANAGE`, `/api/v1/admin/rbac/**` to `USER_READ`, `/api/v1/audit/**` to `AUDIT_READ`, and defaults all other routes to `.authenticated()`. All controllers/services enforce permission-based `@PreAuthorize("hasAuthority(...)")`. | `SecurityConfig.java`, `AuthController.java`, `IdentityAdminController.java`, `RbacAdminController.java`, `RbacService.java`, `AccountLifecycleService.java` |
| **Self-Registration Escalation Defense** | `RegisterRequest` accepts no role field; JSON injections such as `"roles":["ADMIN"]` are ignored, and `RbacService.resolveDefaultRegistrationRole()` restricts self-registration exclusively to `ALLOWED_SELF_REGISTRATION_ROLES = {"VIEWER"}`. | `RbacService.java`, `IdentityAndAuthIntegrationTest`, `RbacSeedAndAuthorizationIntegrationTest` |
| **Self Role Mutation Prevention** | `RbacService.assignRole` and `RbacService.revokeRole` compare `actor.getId().equals(target.getId())` after locking the target row and reject both self-assignment (`SELF_ROLE_ASSIGNMENT_FORBIDDEN`, HTTP 403) and self-revocation (`SELF_ROLE_REVOCATION_FORBIDDEN`, HTTP 403). | `RbacService.java`, `RbacSeedAndAuthorizationIntegrationTest` |
| **Immediate Session & Refresh Invalidation on Role Change** | Both `assignRole` and `revokeRole` acquire `users -> user_sessions -> refresh_tokens(id ASC)` locks in canonical order and revoke all active sessions and refresh tokens for the target user immediately, preventing stale tokens from carrying outdated grants or continuing unauthorized access. | `RbacService.java`, `RbacSeedAndAuthorizationIntegrationTest` |
| **Locked / Disabled Account Enforcement** | Locked or disabled accounts fail active JWT/session validation immediately (`401 AUTHENTICATION_REQUIRED`) and `RbacService.assignRole` blocks role grants against `DISABLED` accounts (`422 DISABLED_ACCOUNT_ROLE_MUTATION_FORBIDDEN`). | `AuthService.java`, `RbacService.java`, `RbacSeedAndAuthorizationIntegrationTest` |
| **Sanitized Audit & Security Events** | Role assignments (`RBAC_ROLE_ASSIGNED`), role revocations (`RBAC_ROLE_REVOKED`), Spring Security authorization denials (`ACCESS_DENIED`), and service-level authorization denials (`PRIVILEGED_OPERATION_DENIED`) persist dual records to `security_events` and `audit_logs` with zero raw passwords, hashes, JWTs, or refresh tokens. | `SecurityAuditService.java`, `GlobalExceptionHandler.java`, `RbacSeedAndAuthorizationIntegrationTest` |
| **Database Privilege & Trigger Integrity** | Runtime account `algoforge_app` remains CRUD-only (`SELECT, INSERT, UPDATE, DELETE`) on both `127.0.0.1` and `localhost`; `algoforge_migrator` owns schema DDL/triggers (`V1`–`V12`). V11 append-only `audit_logs` trigger rejects `UPDATE audit_logs` with `SQLSTATE 45000` even under the runtime account. Live `algoforge_dev` was untouched (`11` Flyway rows, `0` rows in `roles`/`permissions`/`users`). | Live `algoforge_dev` inspection, `PrivilegeSeparationIsolationTest`, `RbacSeedAndAuthorizationIntegrationTest` |

---

## 2. Residual Conditions & Operational Notes

1. **Live `algoforge_dev` Migration Pending Explicit Approval:**
   - Per Phase 16.4.2.3 safety boundaries, `V12__rbac_seed_catalogue.sql` was tested exclusively against isolated disposable MySQL `8.0.46` instances and has **not yet been applied** to live `algoforge_dev` (`11` applied migrations remain untouched).
   - Executing `V12` against `algoforge_dev` requires explicit operator execution/approval using `algoforge_migrator`.
2. **Environment Secret Prerequisites (from Phase 16.4.2.2):**
   - Runtime launch requires setting `ALGOFORGE_JWT_SECRET` (minimum 32-byte HMAC key) and runtime MySQL credentials via `.env` / environment variables; `.env` remains git-ignored and unmodified.
3. **Bootstrap Initial Admin Provisioning:**
   - Because public self-registration assigns only `VIEWER` and live `algoforge_dev` contains zero users, initial `ADMIN` bootstrapping in non-test environments must follow an audited CLI/migrator bootstrap path with mandatory credential hardening (not unauthenticated HTTP).
