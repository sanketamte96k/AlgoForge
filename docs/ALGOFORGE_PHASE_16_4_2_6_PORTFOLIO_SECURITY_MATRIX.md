# AlgoForge — Phase 16.4.2.6: Portfolio Security & RBAC Matrix

All authorization rules reuse the exact `26` permissions seeded in [V12__rbac_seed_catalogue.sql](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql) (`VIEWER`, `OPERATOR`, `RISK_OFFICER`, `ADMIN`) with zero invented permissions and zero default assignment of `LIVE_EXECUTION_CONTROL`.

---

## 1. Endpoint Authorization Matrix (`/api/v1/portfolios`)

| Endpoint | HTTP Guard (`SecurityConfig`) | Method Guard (`@PreAuthorize`) | Service-Level Scope & Ownership Guard |
| :--- | :--- | :--- | :--- |
| `POST /api/v1/portfolios` | Authenticated | `PAPER_TRADE_EXECUTE` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | `PAPER` requires `PAPER_TRADE_EXECUTE`; `LIVE` requires `CREDENTIAL_MANAGE` or `USER_MANAGE` + owned `ExchangeAccount` |
| `GET /api/v1/portfolios` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | `AUDIT_READ` sees platform-wide portfolios (optionally scoped); non-auditors see only own portfolios |
| `GET /api/v1/portfolios/{uuid}` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ` |
| `PUT /api/v1/portfolios/{uuid}` | Authenticated | `PAPER_TRADE_EXECUTE` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | Owner only + scope permission (`PAPER_TRADE_EXECUTE` vs `CREDENTIAL_MANAGE`/`USER_MANAGE`) |
| `POST /api/v1/portfolios/{uuid}/activate` | Authenticated | `PAPER_TRADE_EXECUTE` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | Owner (or `USER_MANAGE` governance) + scope permission |
| `POST /api/v1/portfolios/{uuid}/disable` | Authenticated | `PAPER_TRADE_EXECUTE` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | Owner (or `USER_MANAGE` governance) + scope permission |
| `DELETE /api/v1/portfolios/{uuid}` | Authenticated | `PAPER_TRADE_EXECUTE` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | Owner only; always rejects (`422 IMMUTABLE_FINANCIAL_HISTORY` / `PORTFOLIO_DESTRUCTIVE_DELETE_FORBIDDEN`) |
| `GET /api/v1/portfolios/{uuid}/balance` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ` |
| `POST /api/v1/portfolios/{uuid}/transactions` | Authenticated | `PAPER_TRADE_EXECUTE` OR `LIVE_EXECUTION_CONTROL` | Owner only; `PAPER` -> `PAPER_TRADE_EXECUTE`; `LIVE` -> `LIVE_EXECUTION_CONTROL` (denied by default even to `ADMIN`) |
| `POST /api/v1/portfolios/transactions/{txUuid}/reverse` | Authenticated | `LEDGER_REVERSAL` (`ADMIN` only in V12) | Privileged reversal role (`LEDGER_REVERSAL`); no self/operator bypass |
| `GET /api/v1/portfolios/{uuid}/transactions` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ`; bounded `Page` (`size <= 100`) |
| `PUT /api/v1/portfolios/{uuid}/allocations` | Authenticated | `PAPER_TRADE_EXECUTE` OR `RISK_EDIT` OR `CREDENTIAL_MANAGE` OR `USER_MANAGE` | Owner only (`RISK_OFFICER` denied mutating another operator's portfolio) |
| `GET /api/v1/portfolios/{uuid}/allocations` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ` |
| `GET /api/v1/portfolios/{uuid}/positions` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ`; scope match check |
| `GET /api/v1/portfolios/{uuid}/exposure` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ`; scope match check |
| `GET /api/v1/portfolios/{uuid}/pnl/daily` | `PORTFOLIO_READ` | `PORTFOLIO_READ` | Owner OR `AUDIT_READ` |
| `POST /api/v1/portfolios/{uuid}/reconcile` | Authenticated | `PORTFOLIO_READ` | Owner OR `AUDIT_READ`; read-only calculation + audit log |

---

## 2. Verified Role Capabilities Across Default V12 Roles

| Action | `VIEWER` | `OPERATOR` | `RISK_OFFICER` | `ADMIN` |
| :--- | :---: | :---: | :---: | :---: |
| List / inspect own portfolios | Allowed (`PORTFOLIO_READ`) | Allowed | Allowed | Allowed |
| Cross-user read oversight (`AUDIT_READ`) | Denied (`403`) | Denied (`403`) | Allowed (`200`) | Allowed (`200`) |
| Create/manage `PAPER` portfolio & `PAPER` ledger | Denied (`403`) | Allowed (owner only) | Denied (`403`) | Denied without `PAPER_TRADE_EXECUTE` |
| Create/manage `LIVE` portfolio metadata | Denied (`403`) | Denied (`403`) | Denied (`403`) | Allowed (`CREDENTIAL_MANAGE`/`USER_MANAGE`, owned `ExchangeAccount`) |
| Post `LIVE` ledger entries | Denied (`403`) | Denied (`403`) | Denied (`403`) | Denied by default (`LIVE_EXECUTION_CONTROL` unassigned in V12) |
| Reverse ledger transaction (`CORRECTION_REVERSAL`) | Denied (`403`) | Denied (`403`) | Denied (`403`) | Allowed (`LEDGER_REVERSAL`) |
| Run non-mutating reconciliation (`POST /reconcile`) | Owner only | Owner only | Allowed (`AUDIT_READ`) | Allowed (`AUDIT_READ`) |

---

## 3. Audit Trail Hygiene

All mutations (`PORTFOLIO_CREATED`, `PORTFOLIO_METADATA_UPDATED`, `PORTFOLIO_ACTIVATED`, `PORTFOLIO_DISABLED`, `CAPITAL_ALLOCATION_UPDATED`, `PORTFOLIO_LEDGER_TX_POSTED`, `PORTFOLIO_TRANSACTION_REVERSED`, `RECONCILIATION_EXECUTED`, `RECONCILIATION_DISCREPANCY_DETECTED`) record sanitized `audit_logs` + `security_events` entries without logging raw credentials, passwords, or JWT signing secrets.
