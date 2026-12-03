# AlgoForge — Phase 16.4.2.4: Strategy Security & RBAC Enforcement Matrix

**RBAC Baseline:** `V12__rbac_seed_catalogue.sql` (no new permissions added; no role mappings altered)
**Security Configuration:** `SecurityConfig.java`, `StrategyController.java`, `StrategyService.java`, `StrategyVersionService.java`, `StrategyLifecycleService.java`

---

## 1. Endpoint & Service Permission Matrix

| Operation / Endpoint | Required Permission(s) | Ownership / Separation Rule | `VIEWER` | `OPERATOR` | `RISK_OFFICER` | `ADMIN` |
| --- | --- | --- | :---: | :---: | :---: | :---: |
| `POST /api/v1/strategies` | `STRATEGY_WRITE` | Creator becomes `owner_user_id` | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `GET /api/v1/strategies` | `STRATEGY_READ` | Owner sees own; `AUDIT_READ` sees platform read-only | Allow (own) | Allow (own) | Allow (all, read-only) | Allow (all, read-only) |
| `GET /api/v1/strategies/{uuid}` | `STRATEGY_READ` | Owner-only unless caller holds `AUDIT_READ` | Allow (own) | Allow (own) | Allow (read-only) | Allow (read-only) |
| `PUT /api/v1/strategies/{uuid}` | `STRATEGY_WRITE` | Strict owner only (`STRATEGY_OWNERSHIP_REQUIRED`) | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST /api/v1/strategies/{uuid}/archive` | `STRATEGY_WRITE` | Strict owner only | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST /api/v1/strategies/{uuid}/versions` | `STRATEGY_WRITE` | Strict owner only | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST .../versions/{ver}/lock` | `STRATEGY_WRITE` | Strict owner only | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `PUT .../versions/{ver}/parameters` | `STRATEGY_WRITE` | Strict owner only + unlocked `DEVELOPMENT` draft only | Deny (`403`) | Allow (own draft) | Deny (`403`) | Deny (`403`) |
| `GET .../versions` / `.../parameters` / `.../lifecycle-events` | `STRATEGY_READ` | Owner-only unless `AUDIT_READ` | Allow (own) | Allow (own) | Allow (read-only) | Allow (read-only) |
| `POST .../lifecycle` -> `BACKTESTING` | `STRATEGY_WRITE` / `RESEARCH_EXECUTE` | Strict owner only | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST .../lifecycle` -> `VALIDATION` | `RESEARCH_EXECUTE` | Strict owner only + `COMPLETED` backtest | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST .../lifecycle` -> `PAPER_TRADING` / `MANUAL_APPROVAL_PENDING` | `STRATEGY_DEPLOY_PAPER` | Strict owner only + `PASS` validation / eligible result | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST .../lifecycle` -> `PAUSED` | `KILL_SWITCH_TRIGGER` or `STRATEGY_WRITE` | Emergency halt (`KILL_SWITCH_TRIGGER`) or owner | Deny (`403`) | Allow | Allow | Allow |
| `POST .../approve-live` / `-> LIVE_APPROVED` | `LIVE_APPROVE` | **Anti-self-approval** (`actor != owner && actor != creator`) + `twoFactorVerified=true` | Deny (`403`) | Deny (`403`) | Deny (`403`) | Allow (non-owner) |
| `POST .../lifecycle` -> `LIVE_ACTIVE` | `LIVE_EXECUTION_CONTROL` | `0` default roles + requires `delta-india.enabled=true` | Deny (`403`) | Deny (`403`) | Deny (`403`) | Deny (`403`) |
| `POST .../lifecycle` -> `RETIRED` | `STRATEGY_WRITE` | Strict owner only | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |

---

## 2. Fail-Closed Guarantees Verified

- Unauthenticated calls return `401 AUTHENTICATION_REQUIRED` via `JwtAuthenticationFilter` + `SecurityConfig`.
- URL-level `GET /api/v1/strategies/**` rule requires `STRATEGY_READ` in `SecurityConfig`; every service and controller method is additionally guarded with `@PreAuthorize`.
- Missing role/permission (`AccessDeniedException`) and cross-user ownership/self-approval rejections (`UnauthorizedOperationException`) emit audited `ACCESS_DENIED` / `PRIVILEGED_OPERATION_DENIED` events in `security_events` and `audit_logs` cleanly via `GlobalExceptionHandler`.
