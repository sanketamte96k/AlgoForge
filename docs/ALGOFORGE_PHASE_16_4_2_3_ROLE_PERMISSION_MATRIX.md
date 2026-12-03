# AlgoForge — Phase 16.4.2.3: Role–Permission Matrix

**Migration Source:** `backend/src/main/resources/db/migration/V12__rbac_seed_catalogue.sql`
**Total Seeded `role_permissions` Mappings:** `52` (`6` + `16` + `14` + `16`)

---

## 1. Full `26 × 4` Least-Privilege Matrix

| Permission (`perm_code`) | Category | `VIEWER` | `OPERATOR` | `RISK_OFFICER` | `ADMIN` |
| --- | --- | :---: | :---: | :---: | :---: |
| `PROFILE_READ` | `IDENTITY` | Yes | Yes | Yes | Yes |
| `USER_READ` | `IDENTITY` | — | — | — | Yes |
| `USER_MANAGE` | `IDENTITY` | — | — | — | Yes |
| `CREDENTIAL_MANAGE` | `IDENTITY` | — | — | — | Yes |
| `STRATEGY_READ` | `STRATEGY` | Yes | Yes | Yes | Yes |
| `STRATEGY_WRITE` | `STRATEGY` | — | Yes | — | — |
| `STRATEGY_DEPLOY_PAPER` | `STRATEGY` | — | Yes | — | — |
| `LIVE_APPROVE` | `STRATEGY` | — | — | — | Yes |
| `RESEARCH_READ` | `RESEARCH` | Yes | Yes | Yes | Yes |
| `RESEARCH_EXECUTE` | `RESEARCH` | — | Yes | — | — |
| `PAPER_READ` | `PAPER` | Yes | Yes | — | — |
| `PAPER_TRADE_EXECUTE` | `PAPER` | — | Yes | — | — |
| `PORTFOLIO_READ` | `PORTFOLIO` | Yes | Yes | Yes | Yes |
| `LEDGER_REVERSAL` | `PORTFOLIO` | — | — | — | Yes |
| `EXECUTION_READ` | `EXECUTION` | — | Yes | Yes | Yes |
| `ORDER_MANUAL_EXIT` | `EXECUTION` | — | Yes | — | — |
| `LIVE_EXECUTION_CONTROL` | `EXECUTION` | — | — | — | — |
| `RISK_READ` | `RISK` | — | Yes | Yes | Yes |
| `RISK_EDIT` | `RISK` | — | — | Yes | — |
| `RISK_EVENT_ACKNOWLEDGE` | `RISK` | — | Yes | Yes | — |
| `KILL_SWITCH_TRIGGER` | `RISK` | — | Yes | Yes | Yes |
| `KILL_SWITCH_RESET` | `RISK` | — | — | Yes | — |
| `NOTIFICATION_READ` | `NOTIFICATION` | Yes | Yes | Yes | Yes |
| `NOTIFICATION_MANAGE` | `NOTIFICATION` | — | Yes | Yes | Yes |
| `AUDIT_READ` | `AUDIT` | — | — | Yes | Yes |
| `SYSTEM_MONITOR_READ` | `AUDIT` | — | — | Yes | Yes |
| **Total Granted** | — | **6** | **16** | **14** | **16** |

---

## 2. Separation-of-Duties & Safety Design Controls

1. **Authoring vs. Live Approval Separation:**
   - `OPERATOR` holds `STRATEGY_WRITE`, `STRATEGY_DEPLOY_PAPER`, `RESEARCH_EXECUTE`, `PAPER_TRADE_EXECUTE`, and `ORDER_MANUAL_EXIT`, but **does not hold** `LIVE_APPROVE`, `RISK_EDIT`, or `USER_MANAGE`.
   - `ADMIN` holds `LIVE_APPROVE`, `USER_READ`, `USER_MANAGE`, `CREDENTIAL_MANAGE`, and `LEDGER_REVERSAL`, but **does not hold** `STRATEGY_WRITE`, `STRATEGY_DEPLOY_PAPER`, `PAPER_TRADE_EXECUTE`, or `RISK_EDIT`.
2. **Risk Governance Independence:**
   - `RISK_OFFICER` holds `RISK_EDIT`, `KILL_SWITCH_TRIGGER`, `KILL_SWITCH_RESET`, `RISK_EVENT_ACKNOWLEDGE`, `AUDIT_READ`, and `SYSTEM_MONITOR_READ`, while **never holding** `USER_MANAGE`, `LIVE_APPROVE`, `STRATEGY_WRITE`, or `PAPER_TRADE_EXECUTE`.
   - Database `CHECK` constraints (`V7`, `V8`, `V9`) and immutable audit/strategy triggers (`V10`, `V11`) cannot be bypassed by any application role.
3. **Zero Default Live Exchange Execution:**
   - `LIVE_EXECUTION_CONTROL` is assigned to **0** roles by default, and live exchange execution remains disabled (`algoforge.exchange.delta.enabled=false`).
4. **Fail-Closed Kill Switch Trigger vs. Reset Separation:**
   - `OPERATOR`, `RISK_OFFICER`, and `ADMIN` may trigger an emergency halt (`KILL_SWITCH_TRIGGER`), while clearing/resetting an active halt (`KILL_SWITCH_RESET`) is restricted exclusively to `RISK_OFFICER`.
