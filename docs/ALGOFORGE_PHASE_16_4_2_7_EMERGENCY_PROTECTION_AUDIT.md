# AlgoForge — Phase 16.4.2.7: Emergency Protection & Governance Audit

## 1. Daily Loss Entry-Stop (`2%`) vs. Emergency-Loss Lock (`3%`)

| Control Attribute | Daily Loss Entry-Stop (`>= 2.0000%`) | Emergency-Loss Lock (`>= 3.0000%`) |
| :--- | :--- | :--- |
| Trigger Source | `DAILY_LOSS_AUTO` (`EmergencyStopScope.PORTFOLIO`) | `EMERGENCY_LOSS_AUTO` (`EmergencyStopScope.PORTFOLIO`) |
| Risk Event Logged | `DAILY_LOSS_LIMIT` (`WARNING`) + `RiskViolationEntity` | `EMERGENCY_DRAWDOWN` (`CRITICAL`) + `RiskViolationEntity` |
| New Strategy Entries | Blocked (`DAILY_LOSS_LIMIT_BREACHED` / `DAILY_ENTRY_BLOCK_ACTIVE`) | Blocked (`EMERGENCY_LOSS_LIMIT_BREACHED` / `EMERGENCY_LOCK_ACTIVE`) |
| Pending Entries | Cancellation contract queued in `outbox_events` | Cancellation contract queued in `outbox_events` |
| Existing Open Positions | **Strictly preserved** (`emergencyCloseRequested = false`; positions remain `OPEN`) | Emergency close request queued via `EmergencyExecutionControlPort` with `reconciliationRequired = true`; zero fake closes |
| IST Midnight Behaviour | Automatically cleared on subsequent IST trading day **only if no persistent emergency lock holds** (`DAILY_LOSS_BLOCK_IST_RESET`) | **Never auto-clears across IST midnight** |
| Manual Clear Requirement | Clears on new IST day or authorized `KILL_SWITCH_RESET` | Strict `KILL_SWITCH_RESET` (`RISK_OFFICER` only) with `clearanceConfirmed=true`, `exposureReconciled=true`, and audit note (`>= 10` chars) |

---

## 2. Hard Anti-Bypass Protections

1. **No Operator or ADMIN Bypass**:
   - In `V12__rbac_seed_catalogue.sql`, `KILL_SWITCH_RESET` is granted exclusively to `RISK_OFFICER`. Both `OPERATOR` and `ADMIN` receive HTTP `403` when attempting to reset an active emergency stop (`EmergencyStopService.resetEmergencyStop`).
2. **Threshold Modification Freeze Under Lock**:
   - `RiskConfigurationService.createConfigurationVersion` calls `enforceNoActiveEmergencyLockForUserScope`, rejecting configuration updates with `422 EMERGENCY_LOCK_ACTIVE_CONFIG_CHANGE_FORBIDDEN` whenever any emergency stop lock is active for that user/mode (blocking attempts to raise `3%` -> `10%` to bypass a lock).
3. **No Fabricated Position Closures**:
   - [DisabledExecutionEmergencyControlAdapter.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/risk/DisabledExecutionEmergencyControlAdapter.java) records outbox contract events (`EMERGENCY_PENDING_ENTRIES_CANCEL_REQUESTED` & `EMERGENCY_POSITION_CLOSE_REQUESTED`) with `executed = false` and `reconciliationRequired = true`, never mutating position statuses to `CLOSED` or calling Delta Exchange.
4. **Central Risk Gate Enforcement (`assertDecisionPermitsEntry`)**:
   - Future execution services must present an active, non-expired `PortfolioRiskManager` reservation key matching `(portfolio, strategyVersion, instrument)` before accepting entries; missing/expired/released reservations raise `BusinessRuleViolationException`.
