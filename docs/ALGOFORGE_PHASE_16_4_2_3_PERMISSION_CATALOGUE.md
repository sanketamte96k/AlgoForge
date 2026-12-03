# AlgoForge — Phase 16.4.2.3: Approved Permission & Role Seed Catalogue

**Migration Source:** `backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql`
**Constants Source:** `backend/src/main/java/com/algoforge/service/identity/RbacConstants.java`

---

## 1. Approved System Roles (`4` Roles)

| Surrogate Seed Order | `external_uuid` | `role_code` | `role_name` | `is_system_role` | Purpose |
| --- | --- | --- | --- | --- | --- |
| 1 | `01938800-0000-7000-8000-000000000001` | `VIEWER` | `Viewer` | `TRUE` | Read-only access to dashboard, portfolio, strategy specs, paper views, and research. |
| 2 | `01938800-0000-7000-8000-000000000002` | `OPERATOR` | `Operator` | `TRUE` | Operational strategy authoring, research execution, paper trading, and emergency exit/halt. |
| 3 | `01938800-0000-7000-8000-000000000003` | `RISK_OFFICER` | `Risk Officer` | `TRUE` | Risk configuration, alert acknowledgement, emergency halt governance, and audit oversight. |
| 4 | `01938800-0000-7000-8000-000000000004` | `ADMIN` | `Administrator` | `TRUE` | Identity/RBAC governance, credentials, ledger reversals, manual live approval, and audit. |

---

## 2. Granular Platform Permission Catalogue (`26` Permissions)

| # | `external_uuid` | `perm_code` | `category` | Description |
| --- | --- | --- | --- | --- |
| 1 | `01938800-0001-7000-8000-000000000001` | `PROFILE_READ` | `IDENTITY` | View authenticated user profile and active session metadata |
| 2 | `01938800-0001-7000-8000-000000000002` | `USER_READ` | `IDENTITY` | View platform user accounts, RBAC roles, and permission assignments |
| 3 | `01938800-0001-7000-8000-000000000003` | `USER_MANAGE` | `IDENTITY` | Assign/revoke roles and manage user account activation/lockout lifecycle |
| 4 | `01938800-0001-7000-8000-000000000004` | `CREDENTIAL_MANAGE` | `IDENTITY` | Manage encrypted exchange API credential metadata and key rotation |
| 5 | `01938800-0001-7000-8000-000000000005` | `STRATEGY_READ` | `STRATEGY` | View strategies, versions, parameters, indicators, and lifecycle history |
| 6 | `01938800-0001-7000-8000-000000000006` | `STRATEGY_WRITE` | `STRATEGY` | Create strategies, edit unlocked versions, and fork new strategy versions |
| 7 | `01938800-0001-7000-8000-000000000007` | `STRATEGY_DEPLOY_PAPER` | `STRATEGY` | Deploy validated strategy versions into paper trading mode |
| 8 | `01938800-0001-7000-8000-000000000008` | `LIVE_APPROVE` | `STRATEGY` | Provide manual two-person approval on PASS strategy versions before live deployment |
| 9 | `01938800-0001-7000-8000-000000000009` | `RESEARCH_READ` | `RESEARCH` | View historical candles, research experiments, backtest runs, and validation results |
| 10 | `01938800-0001-7000-8000-000000000010` | `RESEARCH_EXECUTE` | `RESEARCH` | Launch historical data sync jobs, experiments, backtests, walk-forward, and validation |
| 11 | `01938800-0001-7000-8000-000000000011` | `PAPER_READ` | `PAPER` | View paper trading sessions, orders, fills, positions, and paper daily P&L |
| 12 | `01938800-0001-7000-8000-000000000012` | `PAPER_TRADE_EXECUTE` | `PAPER` | Start/stop paper trading sessions and execute simulated paper orders |
| 13 | `01938800-0001-7000-8000-000000000013` | `PORTFOLIO_READ` | `PORTFOLIO` | View portfolios, balances, allocations, positions, and realized/daily P&L |
| 14 | `01938800-0001-7000-8000-000000000014` | `LEDGER_REVERSAL` | `PORTFOLIO` | Post compensating `CORRECTION_REVERSAL` entries to append-only financial ledgers |
| 15 | `01938800-0001-7000-8000-000000000015` | `EXECUTION_READ` | `EXECUTION` | View live trading sessions, orders, fills, reconciliations, and execution events |
| 16 | `01938800-0001-7000-8000-000000000016` | `ORDER_MANUAL_EXIT` | `EXECUTION` | Execute emergency manual exit/close controls on open positions or orders |
| 17 | `01938800-0001-7000-8000-000000000017` | `LIVE_EXECUTION_CONTROL` | `EXECUTION` | Start or control live exchange trading sessions (never assigned by default) |
| 18 | `01938800-0001-7000-8000-000000000018` | `RISK_READ` | `RISK` | View risk profiles, limits, margin/exposure snapshots, and risk violations |
| 19 | `01938800-0001-7000-8000-000000000019` | `RISK_EDIT` | `RISK` | Create or update versioned risk configurations within hard safety bounds |
| 20 | `01938800-0001-7000-8000-000000000020` | `RISK_EVENT_ACKNOWLEDGE` | `RISK` | Acknowledge resolved or reviewed risk events |
| 21 | `01938800-0001-7000-8000-000000000021` | `KILL_SWITCH_TRIGGER` | `RISK` | Trigger immediate manual emergency kill switch halt |
| 22 | `01938800-0001-7000-8000-000000000022` | `KILL_SWITCH_RESET` | `RISK` | Reset an active emergency kill switch after formal safety clearance |
| 23 | `01938800-0001-7000-8000-000000000023` | `NOTIFICATION_READ` | `NOTIFICATION` | View notifications, templates, preferences, and delivery attempts |
| 24 | `01938800-0001-7000-8000-000000000024` | `NOTIFICATION_MANAGE` | `NOTIFICATION` | Update user notification preferences and mark notifications read/archived |
| 25 | `01938800-0001-7000-8000-000000000025` | `AUDIT_READ` | `AUDIT` | Read append-only audit logs, security events, config changes, and deployment audits |
| 26 | `01938800-0001-7000-8000-000000000026` | `SYSTEM_MONITOR_READ` | `AUDIT` | View system health events, exchange connection events, and outbox status |

---

## 3. Summary Counts

- **Total Approved Roles:** `4`
- **Total Approved Permissions:** `26`
- **Categories Covered (`9`):** `IDENTITY` (4), `STRATEGY` (4), `RESEARCH` (2), `PAPER` (2), `PORTFOLIO` (2), `EXECUTION` (3), `RISK` (5), `NOTIFICATION` (2), `AUDIT` (2)
- **Permissions Intentionally Unassigned by Default (`1`):** `LIVE_EXECUTION_CONTROL`
