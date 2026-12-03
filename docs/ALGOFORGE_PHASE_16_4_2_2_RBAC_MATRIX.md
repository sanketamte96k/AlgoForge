# ALGOFORGE — PHASE 16.4.2.2
## RBAC ROLE & PERMISSION ENFORCEMENT MATRIX

**Authoritative Source:** [RbacConstants.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/identity/RbacConstants.java) & [RbacService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/identity/RbacService.java) (aligned with `ALGOFORGE_PHASE_16_2_DATA_DICTIONARY.md`).

---

## 1. Platform Roles & Registration Boundaries

| Role Code (`roles.role_code`) | Classification | Permitted via Public `/api/v1/auth/register`? | Purpose |
|---|---|---|---|
| `VIEWER` | Non-privileged default role | **YES** *(only permitted self-registration role)* | Authenticated read-only profile & session visibility; zero admin or privileged execution grants. |
| `OPERATOR` | Privileged | **NO (Forbidden)** | Platform trading operator role (assigned only by `ADMIN` / `USER_MANAGE`). |
| `RISK_OFFICER` | Privileged | **NO (Forbidden)** | Risk oversight and limit governance role (assigned only by `ADMIN` / `USER_MANAGE`). |
| `ADMIN` | Privileged | **NO (Forbidden)** | Platform administrator & user/RBAC lifecycle governance. |

### Privilege Escalation Defenses Verified
1. [RegisterRequest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/identity/dto/RegisterRequest.java) omits any role/authority field; extra JSON fields such as `"roles": ["ADMIN"]` are ignored and registered accounts receive strictly `VIEWER`.
2. `RbacService.resolveDefaultRegistrationRole()` rejects any configuration outside `RbacConstants.ALLOWED_SELF_REGISTRATION_ROLES` (`{"VIEWER"}`) with `BusinessRuleViolationException("PRIVILEGED_REGISTRATION_ROLE_FORBIDDEN")`.
3. `RbacService.assignRole(...)` requires `hasRole('ADMIN') or hasAuthority('USER_MANAGE')` and explicitly blocks self-assignment of privileged roles (`SELF_PRIVILEGE_ESCALATION_FORBIDDEN`).

---

## 2. Database-Backed Permission & Endpoint Enforcement Matrix

All JWT bearer authorizations resolve authoritative `ROLE_<roleCode>` and `<permCode>` grants from MySQL (`user_roles` → `roles` → `role_permissions` → `permissions`) inside `AuthService.resolveActivePrincipal`. Client-supplied role headers or unverified claims are never trusted.

| Endpoint / Method | URL & Method Security | Required Authority / Access | Verified Result for `VIEWER` | Verified Result for `ADMIN` |
|---|---|---|---|---|
| `POST /api/v1/auth/register` | `.permitAll()` | Public (validates input & assigns `VIEWER` only) | `201 Created` | `201 Created` (`VIEWER` only) |
| `POST /api/v1/auth/login` | `.permitAll()` | Public (credential + status check) | `200 OK` | `200 OK` |
| `POST /api/v1/auth/refresh` | `.permitAll()` | Valid unrevoked opaque refresh token | `200 OK` *(or `403` reuse / `401` invalid)* | `200 OK` |
| `POST /api/v1/auth/logout` | `.authenticated()` | Valid active Bearer JWT & session | `200 OK` | `200 OK` |
| `GET /api/v1/auth/me` | `.authenticated()` | Valid active Bearer JWT & session | `200 OK` | `200 OK` |
| `GET /api/v1/auth/sessions` | `.authenticated()` | Valid active Bearer JWT & bounded `Pageable` | `200 OK` | `200 OK` |
| `POST /api/v1/admin/users/{userUuid}/roles` | URL + `@PreAuthorize` | `ROLE_ADMIN` or `USER_MANAGE` | `403 ACCESS_DENIED` | `200 OK` *(blocks self-escalation)* |
| `POST /api/v1/admin/users/{userUuid}/activate` | URL + `@PreAuthorize` | `ROLE_ADMIN` or `USER_MANAGE` | `403 ACCESS_DENIED` | `200 OK` |
| `POST /api/v1/admin/users/{userUuid}/disable` | URL + `@PreAuthorize` | `ROLE_ADMIN` or `USER_MANAGE` | `403 ACCESS_DENIED` | `200 OK` *(blocks self-disable)* |
| `POST /api/v1/admin/users/{userUuid}/lock` | URL + `@PreAuthorize` | `ROLE_ADMIN` or `USER_MANAGE` | `403 ACCESS_DENIED` | `200 OK` *(blocks self-lock)* |

*(Catalog permission constants aligned with Phase 16.2 Data Dictionary: `LIVE_APPROVE`, `ORDER_MANUAL_EXIT`, `KILL_SWITCH_TRIGGER`, `CREDENTIAL_MANAGE`, `RISK_EDIT`, `USER_MANAGE`, `AUDIT_READ`, `PORTFOLIO_READ`, `STRATEGY_READ`, `STRATEGY_WRITE`.)*
