# AlgoForge — Phase 16.4.2.5: Research Security & RBAC Enforcement Matrix

**RBAC Baseline:** `V12__rbac_seed_catalogue.sql` (strictly uses existing `RESEARCH_READ`, `RESEARCH_EXECUTE`, `STRATEGY_WRITE`, `AUDIT_READ`; no new permissions created or granted)
**URL Security:** `SecurityConfig.java` (`GET /api/v1/research/** -> RESEARCH_READ`; non-GET `/api/v1/research/** -> RESEARCH_EXECUTE`)

---

## 1. Endpoint & Service Authorization Matrix

| Operation / Endpoint | Required Permission(s) | Ownership / Guard Rule | `VIEWER` | `OPERATOR` | `RISK_OFFICER` | `ADMIN` |
| --- | --- | --- | :---: | :---: | :---: | :---: |
| `GET /api/v1/research/workspaces/me` | `RESEARCH_READ` | Caller's own personal workspace | Allow (own) | Allow (own) | Allow (own) | Allow (own) |
| `GET /api/v1/research/workspaces` | `RESEARCH_READ` | Owner sees `1` own workspace; `AUDIT_READ` sees bounded platform workspaces | Allow (own) | Allow (own) | Allow (all) | Allow (all) |
| `GET /api/v1/research/workspaces/{uuid}` | `RESEARCH_READ` | Own UUID unless caller holds `AUDIT_READ` (`403 RESEARCH_ACCESS_DENIED`) | Allow (own) | Allow (own) | Allow (read-only) | Allow (read-only) |
| `PUT /api/v1/research/workspaces/{uuid}/settings` | `RESEARCH_EXECUTE` | Strict owner only (`WORKSPACE_OWNERSHIP_REQUIRED`) | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST /api/v1/research/workspaces` & `/archive` | `RESEARCH_EXECUTE` | Unsupported schema capability (`422` explicit blocker) | Deny (`403`) | Guarded (`422`) | Deny (`403`) | Deny (`403`) |
| `POST /api/v1/research/experiments` | `RESEARCH_EXECUTE` | Strategy version (if provided) must be owned by actor and not retired | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `GET /api/v1/research/experiments` & `/{uuid}` | `RESEARCH_READ` | Own experiments unless caller holds `AUDIT_READ` (`403 RESEARCH_ACCESS_DENIED`) | Allow (own) | Allow (own) | Allow (all, read-only) | Allow (all, read-only) |
| `PUT /api/v1/research/experiments/{uuid}` | `RESEARCH_EXECUTE` | Strict owner only & strictly `QUEUED` status | Deny (`403`) | Allow (own `QUEUED`) | Deny (`403`) | Deny (`403`) |
| `POST /api/v1/research/experiments/{uuid}/cancel` | `RESEARCH_EXECUTE` | Strict owner only & non-terminal status | Deny (`403`) | Allow (own) | Deny (`403`) | Deny (`403`) |
| `POST .../strategies/{s}/versions/{v}/timeframes` | `RESEARCH_EXECUTE` (URL) + `RESEARCH_EXECUTE`/`STRATEGY_WRITE` | Strategy owner + mutable `DEVELOPMENT` draft + no completed experiment | Deny (`403`) | Allow (own draft) | Deny (`403`) | Deny (`403`) |
| `POST .../strategies/{s}/versions/{v}/indicators` | `RESEARCH_EXECUTE` (URL) + `RESEARCH_EXECUTE`/`STRATEGY_WRITE` | Strategy owner + mutable `DEVELOPMENT` draft + no completed experiment | Deny (`403`) | Allow (own draft) | Deny (`403`) | Deny (`403`) |
| `GET .../timeframes` & `.../indicators` | `RESEARCH_READ` | Owner unless `AUDIT_READ` | Allow (own) | Allow (own) | Allow (read-only) | Allow (read-only) |
| `ResearchExecutionCallbackService` (`markRunning`, `recordCompletion`, `recordFailure`) | Internal worker only (no HTTP route) | Rejects interactive HTTP user principals (`AccessDeniedException`) | Blocked | Blocked | Blocked | Blocked |

---

## 2. Audit & Zero-Secret Hygiene

- Every workspace setting edit writes both immutable `configuration_change_logs` (`WORKSPACE_SETTINGS`) and `audit_logs`/`security_events`.
- Experiment creation, queued edits, cancellation, worker start, verified result completion, failure, timeframe/indicator configuration, and denied privileged/cross-user operations record sanitized `audit_logs` & `security_events` entries with zero passwords, hashes, JWTs, or refresh tokens.
