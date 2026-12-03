# AlgoForge — Phase 16.4.2.7: Risk Verification & Test Report

- **Test Database**: Isolated disposable MySQL `8.0.46` instances provisioned per integration suite (`algoforge_migrator` applying Flyway `V1`–`V12`; `algoforge_app` restricted to `SELECT, INSERT, UPDATE, DELETE`; Delta India exchange disabled).
- **Toolchain**: Java `21.0.7`, Spring Boot `4.1.2`, Maven `3.10.1` (`-o` offline mode).

---

## 1. Phase `16.4.2.7` New Test Coverage

1. [RiskCalculationSupportUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/risk/RiskCalculationSupportUnitTest.java) — `4/4` tests passed:
   - Initial simulation policy defaults (`0.5 / 2 / 3 / 8 / 30 / 40 / 60`) and `NOT_IMPLEMENTED` correlation capability.
   - Database discrepancy reporting without overwriting DB values.
   - `F-05` `OutboxEventEntity.retryCount` cap enforcement (`<= 127`, rejects at `128` with `RETRY_LIMIT_EXCEEDED`).
   - Exact `Asia/Kolkata` (`00:00:00 IST` / `18:30:00Z` UTC prior day) boundaries and `BTC`/`ETH` symbol detection.
2. [RiskServiceIntegrationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RiskServiceIntegrationTest.java) — All `26` required Phase `16.4.2.7` scenarios passed (`1/1` test class, `0` failures, `0` errors):
   - `#1`–`#2`: Fail-closed missing-config check, paper default initialization (`RISK_OFFICER` allowed, `OPERATOR` denied), validation of `emergency < daily`, sensitive relaxation confirmation, versioned `ConfigurationChangeLogEntity` trail, and DB discrepancy reporting.
   - `#3`–`#4`: Verified-spec `0.5%` risk-per-trade budget (`fee` + `slippage` included, exact pass at `$49 <= $50`, reject at `$55 > $50`), invalid/wrong-direction stop-loss rejection.
   - `#5`–`#10`: Daily loss below `2%` (`1.5%` allowed), exact `2.0000%` (`-$200 / $10,000`) entry block activation (`DAILY_LOSS_LIMIT`), above `2%` stay blocked with today's `$5,000` deposit excluded, existing `PaperPositionEntity` preserved `OPEN` (`emergencyCloseRequested = false`), and automatic reset across IST midnight boundary (`DAILY_LOSS_BLOCK_IST_RESET`).
   - `#11`–`#13`: Emergency threshold at exact `3.0000%` (`-$300 / $10,000`) activates `EMERGENCY_LOSS_AUTO` + `CRITICAL` event + `outbox_events` pending cancellation/close contract requests (`reconciliationRequired = true`, zero fake closures), persists across IST midnight, blocks threshold relaxation (`EMERGENCY_LOCK_ACTIVE_CONFIG_CHANGE_FORBIDDEN`), denies `OPERATOR` and `ADMIN` unlock (`403`), and unlocks cleanly via `RISK_OFFICER` (`KILL_SWITCH_RESET`).
   - `#14`–`#18`: Snapshot-backed max drawdown at exact `8.0000%` (`$10,000 -> $9,200`), margin utilization at exact `30.0000%` (allow) vs `31%` (reject), single-instrument cap at exact `40.0000%` (allow) vs `41%` (reject), BTC+ETH combined cap at exact `60.0000%` (allow) vs `65%` (reject) with `PAXG` unaffected, and strict `PAPER`/`LIVE` isolation + default `ADMIN` blocked on `LIVE` evaluation without `LIVE_EXECUTION_CONTROL`.
   - `#19`–`#26`: `4`-thread concurrent entry evaluation (`PESSIMISTIC_WRITE` allows `1`, rejects `3`), `409 DUPLICATE_RISK_RESERVATION` + execution bypass gate check (`assertDecisionPermitsEntry`) + audited reservation release, strategy risk budgets (`15%` alloc, `3x` leverage), unverified contract spec rejection (`CONTRACT_SPEC_UNVERIFIED`), `NOT_IMPLEMENTED` correlation capability reporting, risk event listing + `RISK_EVENT_ACKNOWLEDGE`, and sanitized audit logs (`0` exposed credentials/tokens).

---

## 2. Full Offline Maven Test Suite

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
mvn.cmd -f backend\pom.xml -o "-Daether.syncContext.named.factory=rwlock-local" test
```

- **Suites Executed**: `43` (`backend/target/surefire-reports/*.xml`)
- **Tests Run**: `111`
- **Failures**: `0`
- **Errors**: `0`
- **Skipped**: `0`
- **Build Status**: `BUILD SUCCESS` (`03:55 min`)

---

## 3. Live Environment & Safety Verification

- Verified read-only via `mysql --login-path=algoforge_admin` (`root@localhost`):
  - `flyway_schema_history`: `11` rows (`V1`–`V11` unchanged; `V12` not applied to live `algoforge_dev`).
  - `risk_profiles`, `risk_configurations`, `risk_events`, `emergency_stop_events`, `outbox_events`, `roles`, `users`: all `0` rows.
  - `algoforge_app@127.0.0.1` and `algoforge_app@localhost`: strictly `SELECT, INSERT, UPDATE, DELETE` on `algoforge_dev.*`.
- Protected directories (`V1`–`V11`, `.env`, `frontend/`, `python/`): untouched. Zero stray `mysqld`/`java` processes or temp directories remain.
