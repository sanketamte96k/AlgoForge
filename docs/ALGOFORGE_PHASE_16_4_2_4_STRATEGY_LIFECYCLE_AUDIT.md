# AlgoForge — Phase 16.4.2.4: Strategy Lifecycle & Governance Audit

**State Machine Implementation:** `backend/src/main/java/com/algoforge/service/strategy/StrategyLifecycleService.java`
**Schema Enum Source:** `StrategyLifecycleState` (`V3__strategy_management.sql`)

---

## 1. Enforced Lifecycle Transition Matrix

| From State | Target State | Allowed? | Required V12 Permission | Actor / Ownership Guard | Database & Business Prerequisites |
| --- | --- | :---: | --- | --- | --- |
| `DEVELOPMENT` | `BACKTESTING` | Yes | `STRATEGY_WRITE` or `RESEARCH_EXECUTE` | Strategy owner only | Automatically sets `is_immutable = TRUE` and `locked_at_utc`; strategy not archived |
| `BACKTESTING` | `VALIDATION` | Yes | `RESEARCH_EXECUTE` | Strategy owner only | At least 1 `COMPLETED` `BacktestRunEntity` for version (`BACKTEST_REQUIRED_FOR_VALIDATION`) |
| `VALIDATION` | `PAPER_TRADING` | Yes | `STRATEGY_DEPLOY_PAPER` | Strategy owner only | At least 1 `PASS` `ValidationRunEntity` for version (`VALIDATION_PASS_REQUIRED`) |
| `PAPER_TRADING` | `MANUAL_APPROVAL_PENDING` | Yes | `STRATEGY_DEPLOY_PAPER` | Strategy owner only | Eligible `ValidationResultEntity` with `eligible_for_manual_live_review = TRUE` (`LIVE_REVIEW_ELIGIBILITY_REQUIRED`) |
| `MANUAL_APPROVAL_PENDING` | `LIVE_APPROVED` | Yes | `LIVE_APPROVE` (`ADMIN` only in V12) | **Anti-Self-Approval:** Actor must NOT be strategy owner OR version creator (`SELF_APPROVAL_FORBIDDEN`) | Eligible `ValidationResultEntity` AND 2FA-verified approval (`twoFactorVerified = TRUE`); inserts immutable `ValidationApprovalEntity` (`APPROVED`) |
| `LIVE_APPROVED` | `LIVE_ACTIVE` | Gated | `LIVE_EXECUTION_CONTROL` (`0` roles in V12) | Independent verified approval required | Blocked for all default roles (`403 ACCESS_DENIED`) AND blocked when `algoforge.exchange.delta-india.enabled=false` (`422 LIVE_EXCHANGE_DISABLED`) |
| `PAPER_TRADING`, `LIVE_APPROVED`, `LIVE_ACTIVE` | `PAUSED` | Yes | `KILL_SWITCH_TRIGGER` (any operator/risk/admin) or `STRATEGY_WRITE` (owner on non-live) | Owner if `STRATEGY_WRITE`; authorized emergency halt if `KILL_SWITCH_TRIGGER` | Cannot pause `DEVELOPMENT` or `RETIRED` |
| `PAUSED` | `PAPER_TRADING` | Yes | `STRATEGY_DEPLOY_PAPER` | Strategy owner only | Retaining `PASS` `ValidationRunEntity`; never auto-resumes to `LIVE_ACTIVE` |
| Non-`RETIRED`, Non-`LIVE_ACTIVE` | `RETIRED` | Yes | `STRATEGY_WRITE` | Strategy owner only | `LIVE_ACTIVE` versions must be `PAUSED` first (`LIVE_VERSION_MUST_BE_PAUSED`) |
| `RETIRED` | *(any state)* | **No** | — | — | Permanently final (`422 RETIRED_STRATEGY_STATE_FINAL`) |
| *(any skipped stage)* | *(e.g. `DEVELOPMENT -> PAPER_TRADING`, `PAPER_TRADING -> LIVE_ACTIVE`)* | **No** | — | — | Rejected fail-closed (`422 INVALID_LIFECYCLE_TRANSITION`) |

---

## 2. Database Triggers & Immutability Verification

1. **Runtime Trigger Exercise (CRUD-Only Account):**
   - Verified under `algoforge_app` holding strictly `SELECT, INSERT, UPDATE, DELETE`:
     - Advancing `lifecycle_state` on an immutable version succeeds while all specification columns remain frozen.
     - Direct SQL `UPDATE strategy_versions SET spec_sha256 = ...` on an immutable version fails with MySQL `SQLSTATE '45000'` (`trg_sv_before_update_immutability`).
     - Direct SQL `UPDATE strategy_parameters SET param_value = ...` / `INSERT` / `DELETE` on an immutable version fails with `SQLSTATE '45000'` (`trg_sp_before_*`).
2. **Constraint Preservation:**
   - `chk_sv_immutable_lock` and `chk_va_2fa_approved` verified intact; `StrategyLifecycleService` never sets non-`DEVELOPMENT` states without `is_immutable = TRUE` and `locked_at_utc`, and never records `APPROVED` `validation_approvals` without `two_factor_verified = TRUE`.

---

## 3. Audit & Lifecycle Event Coverage

- Every version creation and transition appends to immutable `strategy_lifecycle_events` (`from_state`, `to_state`, `actor_user_id`, `reason`, `correlation_id`, `occurred_at_utc`).
- Dual sanitization-enforced records persist in `security_events` and `audit_logs` for:
  - `STRATEGY_CREATED`
  - `STRATEGY_METADATA_UPDATED`
  - `STRATEGY_VERSION_CREATED`
  - `STRATEGY_PARAMETERS_SAVED`
  - `STRATEGY_VERSION_LOCKED`
  - `STRATEGY_LIFECYCLE_TRANSITIONED`
  - `STRATEGY_VERSION_RETIRED`
  - `STRATEGY_RETIRED`
  - `ACCESS_DENIED` & `PRIVILEGED_OPERATION_DENIED` (for unauthorized RBAC / ownership / self-approval denials)
- Verified `0` passwords, hashes, JWTs, or refresh tokens appear in any audit or lifecycle event record.
