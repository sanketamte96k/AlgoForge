# ALGOFORGE — PHASE 16.4.1.3
# PRIVILEGE REMEDIATION TEST REPORT

**Date:** 2026-12-01<br>
**Offline Maven Test Command:**
```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'; & 'C:\Users\Sanket Amte\.m2\wrapper\dists\apache-maven-3.10.1\0533dd77e4cdfed563aa13aebe806065f2920a12f2ab9be1d5ecae2042eae982\bin\mvn.cmd' -f backend\pom.xml -o "-Daether.syncContext.named.factory=rwlock-local" test
```
**Overall Result:** **`Tests run: 70, Failures: 0, Errors: 1, Skipped: 0`** *(BUILD FAILURE caused strictly by the verified `algoforge_dev` `V11` trigger `DEFINER = algoforge_app@127.0.0.1` blocker on write-test `StrategyManagementSchemaValidationTest#databaseImmutabilityTriggersEnforceLockedVersionAndAllowLifecycleTransition`; `69 / 70` tests passed including all `3` isolated privilege-separation tests).*

---

## 1. Suite-by-Suite Offline Maven Breakdown (`26` Classes, `70` Tests)

| Test Class | Target DB | Run | Failures | Errors | Skipped | Elapsed | Outcome |
|---|---|---:|---:|---:|---:|---:|---|
| `PrivilegeSeparationIsolationTest` *(new)* | Ephemeral `mysqld` (`8.0.46`) | 3 | 0 | 0 | 0 | 17.66 s | **PASS** |
| `ConcurrencyLockingIsolationTest` | Ephemeral `mysqld` (`8.0.46`) | 5 | 0 | 0 | 0 | 33.76 s | **PASS** |
| `ConcurrencyLockingReadOnlyTest` | Live `algoforge_dev` (`algoforge_app` rotated/restricted) | 2 | 0 | 0 | 0 | 4.470 s | **PASS** |
| `PaginationIsolationTest` | Ephemeral `mysqld` (`8.0.46`) | 5 | 0 | 0 | 0 | 17.71 s | **PASS** |
| `PaginationReadOnlyTest` | Live `algoforge_dev` | 2 | 0 | 0 | 0 | 0.241 s | **PASS** |
| `ConfigBindingTest` | Env only (`No DB`) | 1 | 0 | 0 | 0 | 0.409 s | **PASS** |
| `IdentityRbacSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.109 s | **PASS** |
| `ExchangeInstrumentsSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.129 s | **PASS** |
| `ExchangeInstrumentsUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.003 s | **PASS** |
| `StrategyManagementSchemaValidationTest` | Live `algoforge_dev` | 4 | 0 | **1** | 0 | 0.106 s | **1 ERROR** *(trigger `DEFINER` blocker)* |
| `StrategyManagementUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.005 s | **PASS** |
| `ResearchBacktestingSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.137 s | **PASS** |
| `ResearchBacktestingUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.005 s | **PASS** |
| `StrategyValidationSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.058 s | **PASS** |
| `StrategyValidationUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.002 s | **PASS** |
| `PortfolioAccountsAndRiskConfigSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.084 s | **PASS** |
| `PortfolioAccountsAndRiskConfigUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.003 s | **PASS** |
| `SignalsAndPaperTradingSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.078 s | **PASS** |
| `SignalsAndPaperTradingUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.003 s | **PASS** |
| `LiveExecutionSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.077 s | **PASS** |
| `LiveExecutionUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.003 s | **PASS** |
| `PnlFeeFundingAndRiskEventsSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.082 s | **PASS** |
| `PnlFeeFundingAndRiskEventsUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.002 s | **PASS** |
| `NotificationsAuditAndOutboxSchemaValidationTest` | Live `algoforge_dev` | 3 | 0 | 0 | 0 | 0.097 s | **PASS** |
| `NotificationsAuditAndOutboxUnitTest` | Unit | 2 | 0 | 0 | 0 | 0.003 s | **PASS** |
| `UuidV7AndEntityUnitTest` | Unit | 3 | 0 | 0 | 0 | 0.004 s | **PASS** |
| **Total** | — | **70** | **0** | **1** | **0** | **01:25 min (Maven)** | **69 PASS / 1 ERROR** |

---

## 2. Exact Error Details (`1 / 70`)

- **Failing Test:** `StrategyManagementSchemaValidationTest#databaseImmutabilityTriggersEnforceLockedVersionAndAllowLifecycleTransition` (line `198`, `strategyParameterRepository.saveAndFlush(param)` against `algoforge_dev`).
- **Exception:** `InvalidDataAccessResourceUsageException` -> `SQLGrammarException` -> `SQLSyntaxErrorException: TRIGGER command denied to user 'algoforge_app'@'localhost' for table 'strategy_parameters'` (`ErrorCode: 1142, SQLState: 42000`).
- **Why Isolated Tests Passed While Live `algoforge_dev` Failed:** In `PrivilegeSeparationIsolationTest`, `algoforge_migrator@127.0.0.1` created all `24` triggers in `V11` (`DEFINER = 'algoforge_migrator'@'127.0.0.1'`), allowing `algoforge_app@127.0.0.1` (`SELECT, INSERT, UPDATE, DELETE` only) to execute inserts cleanly. In live `algoforge_dev`, the pre-existing `24` triggers were originally created by `'algoforge_app'@'127.0.0.1'` during Phase 16.3.1, so they still hold `DEFINER = 'algoforge_app'@'127.0.0.1'` after `TRIGGER` revocation.
- **Remediation Required Next Step:** Migrate the `DEFINER` of those `24` triggers in `algoforge_dev` to `'algoforge_migrator'@'127.0.0.1'` alongside the Spring Boot `application.yml` / `FLYWAY_DB_USER` wiring step, then re-run `mvn -o test` expecting `70 / 70` passing.

---

## 3. Post-Test Cleanup Confirmation
- Confirmed `0` active `mysqld` child processes from disposable tests and `0` `algoforge-mysql*` temporary directories remaining in `%TEMP%`.
- Confirmed `algoforge_dev` still contains `0` test rows in `portfolio_transactions`, `orders`, `audit_logs`, `outbox_events` and all `11` Flyway migrations intact.
