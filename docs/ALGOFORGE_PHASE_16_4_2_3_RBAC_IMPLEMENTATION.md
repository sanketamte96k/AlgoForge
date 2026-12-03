# AlgoForge — Phase 16.4.2.3: RBAC Seed Catalogue & Authorization Implementation Report

**Phase:** `16.4.2.3`
**Date:** `2026-12-03`
**Status:** Implemented & Verified Against Isolated Disposable MySQL `8.0.46` (`algoforge_dev` preserved read-only at V1–V11)
**Verdict:** **APPROVED WITH CONDITIONS** (live `algoforge_dev` has intentionally not executed `V12` yet and `.env` requires operator-managed secrets before production/live runtime use)

---

## 1. Objective

Seed AlgoForge's approved database-backed Role-Based Access Control (RBAC) catalogue cleanly and idempotently in Flyway `V12__rbac_seed_catalogue.sql` without modifying `V1`–`V11`, and harden runtime Spring Security and service-layer authorization to enforce fail-closed, least-privilege governance.

---

## 2. Database Migration (`V12__rbac_seed_catalogue.sql`)

**Path:** `backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql`

### Design Guarantees
1. **Non-Destructive & Idempotent Upsert:**
   - Seeds the 4 system roles (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`) using `INSERT INTO roles ... ON DUPLICATE KEY UPDATE role_name = VALUES(role_name), description = VALUES(description), is_system_role = VALUES(is_system_role)`.
   - Seeds 26 platform permissions using `INSERT INTO permissions ... ON DUPLICATE KEY UPDATE category = VALUES(category), description = VALUES(description)`.
   - Maps `role_permissions` using `INSERT IGNORE INTO role_permissions (role_id, permission_id)` joined by `role_code` and `perm_code`.
2. **Identity & Surrogate Preservation:**
   - Existing `id` surrogate keys and `external_uuid` values on `roles` and `permissions` are **never overwritten** on re-execution.
   - Pre-existing custom roles (`is_system_role = FALSE`, e.g., `CUSTOM_OBSERVER` in integration verification) and existing `user_roles` assignments remain completely untouched.
   - Only `role_code` (`VARCHAR(50) UNIQUE`) and `perm_code` (`VARCHAR(80) UNIQUE`) act as natural idempotency keys.
3. **Deterministic Baseline UUIDv7 Identifiers:**
   - Fresh seed rows receive deterministic 16-byte `BINARY(16)` UUIDs via `UUID_TO_BIN(...)`:
     - Roles: `01938800-0000-7000-8000-000000000001` through `...000000000004`
     - Permissions: `01938800-0001-7000-8000-000000000001` through `...000000000026`
4. **No Default Live Exchange Execution:**
   - `LIVE_EXECUTION_CONTROL` is seeded in `permissions` (`EXECUTION` category) and intentionally left with **0 default role grants** in `role_permissions`.

---

## 3. Backend Implementation Summary

### 3.1 Synchronized RBAC Constants & DTOs
- `RbacConstants`: synchronized `APPROVED_ROLES` (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`), `PRIVILEGED_ROLES` (`OPERATOR`, `RISK_OFFICER`, `ADMIN`), `ALLOWED_SELF_REGISTRATION_ROLES` (`VIEWER`), and all 26 `PERM_*` constants / `APPROVED_PERMISSIONS`.
- `RbacDtos`: added immutable response records `RoleCatalogResponse` and `PermissionCatalogResponse`.

### 3.2 Repository Enhancements
- `RoleRepository`: added `findAllByOrderByIdAsc()`.
- `PermissionRepository`: added `findAllByOrderByCategoryAscPermCodeAsc()`.
- `RolePermissionRepository`: added deterministic `@Query` method `findPermissionCodesByRoleId(Long roleId)` ordered by `rp.permission.permCode ASC`.

### 3.3 Service-Layer Governance (`RbacService` & `AccountLifecycleService`)
- Replaced legacy `@PreAuthorize("hasRole('ADMIN') or hasAuthority('USER_MANAGE')")` checks in `IdentityAdminController` and `AccountLifecycleService` with strict permission-based `@PreAuthorize("hasAuthority('USER_MANAGE')")`.
- Added read-only catalogue inspection methods in `RbacService` (`listRolesCatalog()` and `listPermissionsCatalog()`), both guarded by `@PreAuthorize("hasAuthority('USER_READ')")`.
- Added role revocation in `RbacService.revokeRole(...)` guarded by `@PreAuthorize("hasAuthority('USER_MANAGE')")`:
  - Normalizes `roleCode` safely and acquires a pessimistic write lock (`findByExternalUuidForUpdate`) on the target user first.
  - Explicitly rejects **self-role assignment** (`SELF_ROLE_ASSIGNMENT_FORBIDDEN`, HTTP 403) and **self-role revocation** (`SELF_ROLE_REVOCATION_FORBIDDEN`, HTTP 403).
  - Explicitly rejects assigning new roles to `DISABLED` users (`DISABLED_ACCOUNT_ROLE_MUTATION_FORBIDDEN`, HTTP 422).
  - Enforces canonical lock order (`users -> user_sessions -> refresh_tokens(id ASC)`) via `invalidateTargetSessionsAndRefreshTokens(...)` so any role grant or revocation **immediately revokes all active sessions and refresh tokens** of the target user.
  - Persists sanitized before/after role snapshots in `security_events` and `audit_logs` (`RBAC_ROLE_ASSIGNED`, `RBAC_ROLE_REVOKED`).

### 3.4 HTTP Security, Controllers & Audit Trail Hardening
- `SecurityConfig`:
  - `/api/v1/admin/users/**` requires `hasAuthority("USER_MANAGE")`
  - `/api/v1/admin/rbac/**` requires `hasAuthority("USER_READ")`
  - `/api/v1/audit/**` requires `hasAuthority("AUDIT_READ")`
  - `anyRequest().authenticated()` remains fail-closed.
- `AuthController`: annotated `GET /api/v1/auth/me` and `GET /api/v1/auth/sessions` with `@PreAuthorize("hasAuthority('PROFILE_READ')")`.
- `IdentityAdminController`: added `DELETE /api/v1/admin/users/{userUuid}/roles/{roleCode}` (`@PreAuthorize("hasAuthority('USER_MANAGE')")`) and updated existing role assignment and lifecycle endpoints strictly to `hasAuthority('USER_MANAGE')`.
- `RbacAdminController`: added `GET /api/v1/admin/rbac/roles` and `GET /api/v1/admin/rbac/permissions` (`@PreAuthorize("hasAuthority('USER_READ')")`).
- `GlobalExceptionHandler`: added sanitized, non-secret audit persistence (`SecurityAuditService`) for both Spring Security `AccessDeniedException` (`ACCESS_DENIED`) and `UnauthorizedOperationException` (`PRIVILEGED_OPERATION_DENIED`), injected via `ObjectProvider` so existing `@WebMvcTest` slice tests remain decoupled from JPA beans.

---

## 4. Modified & Created Files

| Artifact | Purpose |
| --- | --- |
| `backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql` | Idempotent V12 RBAC seed catalogue (`4` roles, `26` permissions, `52` links) |
| `backend/src/main/java/com/algoforge/service/identity/RbacConstants.java` | Authoritative role & 26-permission constants |
| `backend/src/main/java/com/algoforge/service/identity/dto/RbacDtos.java` | `RoleCatalogResponse` & `PermissionCatalogResponse` DTOs |
| `backend/src/main/java/com/algoforge/service/identity/RbacService.java` | Catalogue reads, role assignment/revocation, self-escalation guard, session invalidation |
| `backend/src/main/java/com/algoforge/service/identity/AccountLifecycleService.java` | Switched lifecycle `@PreAuthorize` checks to `hasAuthority('USER_MANAGE')` |
| `backend/src/main/java/com/algoforge/repository/RoleRepository.java` | Deterministic role catalogue ordering query |
| `backend/src/main/java/com/algoforge/repository/PermissionRepository.java` | Deterministic category/code permission ordering query |
| `backend/src/main/java/com/algoforge/repository/RolePermissionRepository.java` | Per-role permission code projection query |
| `backend/src/main/java/com/algoforge/config/SecurityConfig.java` | Permission-based fail-closed endpoint URL authorization rules |
| `backend/src/main/java/com/algoforge/web/identity/AuthController.java` | `@PreAuthorize("hasAuthority('PROFILE_READ')")` on `/me` & `/sessions` |
| `backend/src/main/java/com/algoforge/web/identity/IdentityAdminController.java` | Added `DELETE /{userUuid}/roles/{roleCode}` and strict `USER_MANAGE` checks |
| `backend/src/main/java/com/algoforge/web/identity/RbacAdminController.java` | Added `/api/v1/admin/rbac/roles` and `/api/v1/admin/rbac/permissions` |
| `backend/src/main/java/com/algoforge/common/api/GlobalExceptionHandler.java` | Audited `ACCESS_DENIED` and `PRIVILEGED_OPERATION_DENIED` security/audit events |
| `backend/src/test/java/com/algoforge/RbacSeedAndAuthorizationIntegrationTest.java` | Full isolated MySQL `8.0.46` verification across 16 RBAC/security scenarios |
| `backend/src/test/java/com/algoforge/IdentityAndAuthIntegrationTest.java` | Updated manual `RbacService` constructor invocation |
| `backend/src/test/java/com/algoforge/PrivilegeSeparationIsolationTest.java` | Updated applied Flyway migration count check from `11` to `12` |
