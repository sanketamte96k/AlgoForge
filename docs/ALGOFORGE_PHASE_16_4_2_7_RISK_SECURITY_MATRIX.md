# AlgoForge — Phase 16.4.2.7: Central Risk Security & RBAC Matrix

All authorization enforces the exact `26` permissions from [V12__rbac_seed_catalogue.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql) (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`) with zero newly invented permissions.

---

## 1. Endpoint Authorization Matrix (`/api/v1/risk`)

| Endpoint | HTTP Filter (`SecurityConfig`) | Method Guard (`@PreAuthorize`) | Service-Level & Ownership Constraints |
| :--- | :--- | :--- | :--- |
| `GET /api/v1/risk/policies/simulation-defaults` | `RISK_READ` | `RISK_READ` | Read-only initial policy defaults & capability status. |
| `GET /api/v1/risk/portfolios/{uuid}/state` | `RISK_READ` | `RISK_READ` | Portfolio owner OR `AUDIT_READ`. |
| `GET /api/v1/risk/configurations/active` | `RISK_READ` | `RISK_READ` | Own user ID OR `AUDIT_READ`. |
| `GET /api/v1/risk/configurations/{uuid}` | `RISK_READ` | `RISK_READ` | Owner OR `AUDIT_READ`. |
| `POST /api/v1/risk/configurations/initialize-paper-defaults` | Authenticated | `RISK_EDIT` | Restricted to `RISK_OFFICER`; fails on duplicate profile. |
| `PUT /api/v1/risk/configurations` | Authenticated | `RISK_EDIT` | Restricted to `RISK_OFFICER`; blocked under active emergency lock; requires `confirmSensitiveChange=true` to relax limits. |
| `PUT /api/v1/risk/portfolios/{uuid}/limits` | Authenticated | `RISK_EDIT` | Restricted to `RISK_OFFICER`; audited to `configuration_change_logs`. |
| `PUT /api/v1/risk/strategies/{uuid}/limits` | Authenticated | `RISK_EDIT` | Restricted to `RISK_OFFICER`; audited to `configuration_change_logs`. |
| `PUT /api/v1/risk/instruments/{uuid}/limits` | Authenticated | `RISK_EDIT` | Restricted to `RISK_OFFICER`; audited to `configuration_change_logs`. |
| `POST /api/v1/risk/evaluate` | Authenticated | `PAPER_TRADE_EXECUTE` OR `LIVE_EXECUTION_CONTROL` | Portfolio owner only; `PAPER` checks `PAPER_TRADE_EXECUTE`; `LIVE` checks `LIVE_EXECUTION_CONTROL` (denied by default even to `ADMIN`). |
| `POST /api/v1/risk/reservations/release` | Authenticated | `PAPER_TRADE_EXECUTE` OR `LIVE_EXECUTION_CONTROL` | Owner + scope permission; explicit audited `PENDING -> PUBLISHED` transition. |
| `GET /api/v1/risk/events` | `RISK_READ` | `RISK_READ` | Portfolio owner OR `AUDIT_READ` for platform-wide queries. |
| `POST /api/v1/risk/events/{uuid}/acknowledge` | Authenticated | `RISK_EVENT_ACKNOWLEDGE` | `OPERATOR` (own portfolio) / `RISK_OFFICER` (`AUDIT_READ`). |
| `GET /api/v1/risk/emergency-stops` | `RISK_READ` | `RISK_READ` | Portfolio owner OR `AUDIT_READ`. |
| `POST /api/v1/risk/emergency-stops/trigger` | Authenticated | `KILL_SWITCH_TRIGGER` | `OPERATOR`, `RISK_OFFICER`, `ADMIN`; dispatches safe outbox cancel/close contract. |
| `POST /api/v1/risk/emergency-stops/{uuid}/reset` | Authenticated | `KILL_SWITCH_RESET` | **Exclusively `RISK_OFFICER` in V12**; requires clearance & reconciliation confirmation (`OPERATOR` and `ADMIN` denied `403`). |

---

## 2. Verification Summary of Sensitive Operations

- **Emergency Unlock Protection**: Verified in [RiskServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java) that both `OPERATOR` and `ADMIN` receive `403 Forbidden` attempting emergency unlock, and `VIEWER` receives `403 Forbidden` across risk endpoints.
- **Secret & Credential Hygiene**: Verified across all generated `audit_logs` rows that zero passwords, JWT signing keys, or bearer tokens appear in summaries or JSON snapshots.
