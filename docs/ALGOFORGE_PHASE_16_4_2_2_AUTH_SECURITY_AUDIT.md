# ALGOFORGE — PHASE 16.4.2.2
## AUTHENTICATION & SECURITY FORENSIC AUDIT

**Status:** **APPROVED WITH CONDITIONS**
**Secret Exposure Scan:** `0` secrets committed or logged; request/response DTO `toString()` methods redact passwords, access tokens, and refresh tokens.

---

## 1. Cryptographic & Token Verification Posture

| Control | Implementation Verified |
|---|---|
| Password Hashing | `BCryptPasswordEncoder` with configurable `algoforge.security.bcrypt-strength` (default `12`; `10` verified in `IdentityAndAuthIntegrationTest` & `JwtAndCryptoUnitTest`); password bounds `12–72` chars prevent silent BCrypt 72-byte truncation. |
| Opaque Refresh Token Generation | `SecureRandom` `32` bytes (`256` bits) URL-safe Base64 without padding (`TokenCryptoSupport.generateOpaqueToken()`). |
| Refresh Token Storage | `CHAR(64)` SHA-256 hex digest persisted (`refresh_tokens.token_hash`); raw opaque token never stored in DB or audit logs. |
| Refresh Token UUIDv7 (`F-07`) | Resolved explicitly in `AuthTransactionService` (`UuidV7Generator.generate()`) and guarded in `RefreshTokenEntity.@PrePersist` (`version() == 7` verified). |
| JWT Signing & Claims | `io.jsonwebtoken` (`0.12.6`) `HS256` requiring `>= 32` UTF-8 bytes (`256`-bit key) from `JWT_SECRET` environment variable (zero hardcoded secret fallback). Validated claims: signature, `iss`, `aud`, `sub` (user UUIDv7), `sid` (session JTI), `exp` (`Clock.systemUTC()`). |
| Stateful JWT Session Revocation | `JwtAuthenticationFilter` delegates to read-only `AuthService.resolveActivePrincipal`, confirming DB `users.account_status == ACTIVE` and `user_sessions.revoked_at_utc IS NULL` & unexpired — ensuring logout, reuse revocation, and admin lock/disable invalidate existing JWTs immediately. |
| Failure Timing & Account Enumeration | Unknown principals execute dummy `BCrypt` match and return identical `"Invalid credentials."` (`401`) message; account `LOCKED`/`DISABLED` check executes only after valid password match. |

---

## 2. Concurrency, Deadlock Order & Committed Failure Auditing

1. **Canonical Identity Lock Order:** Every mutating session/token operation acquires InnoDB `SELECT ... FOR UPDATE` (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) strictly top-down:
   `users` → `user_sessions` → `refresh_tokens (ORDER BY id ASC)`.
2. **Concurrent Refresh Serialization Verified:** Under two parallel threads hitting `POST /api/v1/auth/refresh` with an identical refresh token against MySQL `8.0.46`, strictly `1` succeeds (`200`) and `1` fails (`403 REFRESH_TOKEN_REUSE_DETECTED`), triggering family-wide revocation with `0` deadlocks and `0` duplicate valid successors.
3. **Audit-Safe Failure Transactions:** `AuthTransactionService` returns typed outcomes (`LoginOutcome` / `RefreshOutcome`) and commits incremented `failedLoginAttempts`, automatic `LOCKED` state transitions, revoked families, `security_events`, and append-only `audit_logs` rows cleanly **before** `AuthService` raises sanitized HTTP exceptions.

---

## 3. Schema Limitations & Deployment Conditions (Not Bypassed)

1. **`JWT_SECRET` Environment Provisioning Condition:** Per safety rules, `.env` was not modified in Phase `16.4.2.2`. `JwtTokenService` throws `IllegalStateException` unless `JWT_SECRET` (`>= 32` UTF-8 bytes) is provided in runtime `.env` / process environment prior to issuing or validating JWT tokens.
2. **RBAC Seed Catalog Prerequisite (`roles` / `permissions` = `0` in `algoforge_dev`):** `V1`–`V11` contain DDL only and Phase `16.4.2.2` strictly preserved `0` rows in `algoforge_dev`. Public registration cleanly fails with `422 DEFAULT_ROLE_NOT_SEEDED` against an unseeded `roles` table until `VIEWER` (`OPERATOR`, `RISK_OFFICER`, `ADMIN`) rows are seeded in `algoforge_dev` via an explicitly approved seed step.
3. **V1 Absence of `@Version` on `users` / `user_sessions` / `refresh_tokens`:** Serialized safely via pessimistic `FOR UPDATE` locking (`userRepository`, `userSessionRepository`, `refreshTokenRepository`) without altering V1 DDL.
4. **TOTP 2FA Verification Deferred:** `two_factor_credentials` and `recovery_codes` tables remain ready for a dedicated 2FA increment; `PENDING_2FA` accounts are strictly rejected from bearer login (`ACCOUNT_DISABLED` / blocked) until 2FA verification is implemented.
