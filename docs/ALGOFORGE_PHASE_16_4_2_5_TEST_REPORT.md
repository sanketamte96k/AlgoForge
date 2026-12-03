# AlgoForge — Phase 16.4.2.5: Research Management Services Test Report

**Date:** `2026-12-03`
**Offline Maven Command:** `mvn.cmd -f backend\pom.xml -o "-Daether.syncContext.named.factory=rwlock-local" test`
**Build Status:** **`BUILD SUCCESS`** (`02:57 min`)
**Totals:** **`Tests run: 100, Failures: 0, Errors: 0, Skipped: 0`** (`39` test suites)

---

## 1. All 22 Required Research Scenarios (`ResearchServiceIntegrationTest` & `ResearchFeatureConfigValidatorUnitTest`)

Executed inside isolated disposable MySQL `8.0.46` (`algoforge_migrator` running `V1`–`V12`; Spring runtime connecting strictly as CRUD-only `algoforge_app`; `algoforge.exchange.delta-india.enabled=false`):

| # | Required Scenario | Result | Verified Behaviour / Guard |
| --- | --- | :---: | --- |
| 1 | Research workspace creation / initialization & settings | **PASS** | `GET /workspaces/me`, `PUT /workspaces/{uuid}/settings` persisted IANA timezone + `WORKSPACE_SETTINGS` `configuration_change_logs` row; standalone multi-workspace create/archive rejected explicitly (`422 STANDALONE_WORKSPACE_UNSUPPORTED` / `WORKSPACE_ARCHIVE_UNSUPPORTED`) |
| 2 | Workspace ownership enforcement | **PASS** | Cross-user `PUT /workspaces/{opA}/settings` by Operator B rejected (`403 WORKSPACE_OWNERSHIP_REQUIRED`) |
| 3 | Workspace listing and bounded pagination | **PASS** | Owner sees `items=1, totalElements=1`; `RISK_OFFICER` (`AUDIT_READ`) sees bounded page (`size=2, totalElements=4, hasNext=true`) |
| 4 | Unauthorized cross-user access rejection | **PASS** | Operator B rejected on `GET /workspaces/{opA}` (`403`) & `GET /experiments/{opA_exp}` (`403 RESEARCH_ACCESS_DENIED`) |
| 5 | Experiment creation | **PASS** | `201 Created`, UUIDv7 `externalUuid`, `status=QUEUED`, `resultSummaryJson=null`, `0` numeric DB PKs exposed |
| 6 | Exact strategy-version association | **PASS** | Experiment bound to `v1` reports exact `v1` UUID, `versionNumber=1`, `semver=1.0.0`, and `specSha256` even after `v2` creation |
| 7 | Strategy-version reference immutability | **PASS** | `PUT /experiments/{uuid}` attempting `"strategyVersionUuid": v2` leaves experiment pinned strictly to `v1` |
| 8 | Configuration validation | **PASS** | Rejects invalid timeframe (`2h`), invalid range (`PARAMETER_OUT_OF_RANGE`), inverted dates (`dateToUtc <= dateFromUtc`), malformed/empty JSON, and locked-version edits (`STRATEGY_VERSION_IMMUTABLE` + V11 SQL trigger `45000`) |
| 9 | `BigDecimal` precision preservation | **PASS** | `"0.000012345678901234"` & `"2.5000"` preserved verbatim in both `strategy_indicators.params_json` and `research_experiments.feature_config_json` |
| 10 | Duplicate configuration rejection | **PASS** | Duplicate `featureKey`/`paramKey` rejected (`422`); duplicate `(timeframe, tfRole)` (`409 DUPLICATE_STRATEGY_TIMEFRAME`) & `indicatorAlias` (`409 DUPLICATE_INDICATOR_ALIAS`) rejected |
| 11 | Research-run creation | **PASS** | Starts strictly in `AsyncJobStatus.QUEUED` with `resultSummaryJson=null` |
| 12 | Valid and invalid lifecycle transitions | **PASS** | Skipping `QUEUED -> COMPLETED` fails (`422`); `QUEUED -> RUNNING -> COMPLETED` succeeds; `COMPLETED -> FAILED` rejected |
| 13 | Worker-only transition protection | **PASS** | No HTTP routes expose `markRunning`/`recordCompletion`/`recordFailure`; invoking callback under an authenticated user `SecurityContext` throws `AccessDeniedException` |
| 14 | Cancellation authorization | **PASS** | Non-owner Operator B denied cancel (`403 RESEARCH_OWNERSHIP_REQUIRED`); owner cancels queued experiment to `FAILED` with null `resultSummaryJson` |
| 15 | Result provenance | **PASS** | Completed `resultSummaryJson` records `workerRunId`, `completedAtUtc`, `featureConfigSha256`, `strategyVersionUuid`, `strategyVersionNumber`, `datasetSha256`, and verified `metrics` |
| 16 | Duplicate result / idempotency protection | **PASS** | Second `recordCompletion` call on `COMPLETED` experiment fails (`422 COMPLETED_RESEARCH_RESULT_IMMUTABLE`) without overwriting original result |
| 17 | Completed-run result immutability | **PASS** | `PUT /experiments/{completed}` (`422 RESEARCH_EXPERIMENT_IMMUTABLE`) and `/cancel` (`422 INVALID_RESEARCH_STATE_TRANSITION`) rejected cleanly |
| 18 | Concurrent experiment/run updates | **PASS** | Parallel `updateExperiment` vs worker `markRunning` serialized under `findByExternalUuidForUpdate` leaving consistent `RUNNING` state with zero lost updates |
| 19 | RBAC permission enforcement | **PASS** | `VIEWER` & `RISK_OFFICER` denied `POST /experiments` (`403 ACCESS_DENIED`); `RISK_OFFICER` allowed read-only experiment & workspace inspection via `RESEARCH_READ` + `AUDIT_READ` |
| 20 | Audit-event verification | **PASS** | Verified `WORKSPACE_SETTINGS_UPDATED`, `RESEARCH_TIMEFRAME_CONFIGURED`, `RESEARCH_INDICATOR_CONFIGURED`, `RESEARCH_EXPERIMENT_CREATED`, `RESEARCH_EXPERIMENT_UPDATED`, `RESEARCH_EXPERIMENT_STARTED`, `RESEARCH_RESULT_RECORDED`, `RESEARCH_EXPERIMENT_CANCELLED`, `ACCESS_DENIED`, `PRIVILEGED_OPERATION_DENIED` |
| 21 | No fabricated completed research results | **PASS** | Blank `workerRunId` & `{}` empty summary rejected (`INVALID_WORKER_EVIDENCE` / `MISSING_EXECUTION_EVIDENCE`); queued/cancelled runs keep `resultSummaryJson == null` |
| 22 | No secret leakage | **PASS** | Zero passwords, password hashes, or JWTs across `audit_logs` and `security_events` |

---

## 2. Complete Offline Maven Suite Summary (`39` Suites, `100` Tests)

| Suite | Tests | Failures | Errors | Skipped | Time (s) |
| --- | :---: | :---: | :---: | :---: | :---: |
| `ApiExceptionAndResponseContractTest` | 4 | 0 | 0 | 0 | 6.068 |
| `BeanValidationConventionsTest` | 3 | 0 | 0 | 0 | 0.085 |
| `ConcurrencyLockingIsolationTest` | 5 | 0 | 0 | 0 | 27.959 |
| `ConcurrencyLockingReadOnlyTest` | 2 | 0 | 0 | 0 | 4.622 |
| `ConfigBindingTest` | 1 | 0 | 0 | 0 | 0.472 |
| `DtoEntitySeparationConventionTest` | 4 | 0 | 0 | 0 | 0.462 |
| `ExchangeInstrumentsSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.165 |
| `ExchangeInstrumentsUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `IdentityAndAuthIntegrationTest` | 3 | 0 | 0 | 0 | 20.904 |
| `IdentityRbacSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.105 |
| `JwtAndCryptoUnitTest` | 3 | 0 | 0 | 0 | 0.409 |
| `LiveExecutionSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.101 |
| `LiveExecutionUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `NotificationsAuditAndOutboxSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.116 |
| `NotificationsAuditAndOutboxUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `PaginationIsolationTest` | 5 | 0 | 0 | 0 | 18.396 |
| `PaginationReadOnlyTest` | 2 | 0 | 0 | 0 | 0.185 |
| `PnlFeeFundingAndRiskEventsSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.116 |
| `PnlFeeFundingAndRiskEventsUnitTest` | 2 | 0 | 0 | 0 | 0.004 |
| `PortfolioAccountsAndRiskConfigSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.093 |
| `PortfolioAccountsAndRiskConfigUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `PrivilegeSeparationIsolationTest` | 3 | 0 | 0 | 0 | 17.757 |
| `RbacSeedAndAuthorizationIntegrationTest` | 2 | 0 | 0 | 0 | 18.884 |
| `ResearchBacktestingSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.087 |
| `ResearchBacktestingUnitTest` | 2 | 0 | 0 | 0 | 0.002 |
| `ResearchFeatureConfigValidatorUnitTest` | 2 | 0 | 0 | 0 | 0.011 |
| `ResearchServiceIntegrationTest` | 1 | 0 | 0 | 0 | 18.805 |
| `SignalsAndPaperTradingSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.063 |
| `SignalsAndPaperTradingUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `StrategyManagementSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.060 |
| `StrategyManagementTriggerIsolationTest` | 2 | 0 | 0 | 0 | 16.587 |
| `StrategyManagementUnitTest` | 2 | 0 | 0 | 0 | 0.004 |
| `StrategyParameterValidatorUnitTest` | 2 | 0 | 0 | 0 | 0.012 |
| `StrategyServiceIntegrationTest` | 1 | 0 | 0 | 0 | 18.723 |
| `StrategyValidationSchemaValidationTest` | 3 | 0 | 0 | 0 | 0.042 |
| `StrategyValidationUnitTest` | 2 | 0 | 0 | 0 | 0.003 |
| `TransactionConventionTest` | 3 | 0 | 0 | 0 | 0.093 |
| `UtcTimezoneConfigurationTest` | 1 | 0 | 0 | 0 | 0.059 |
| `UuidV7AndEntityUnitTest` | 3 | 0 | 0 | 0 | 0.004 |
| **TOTAL (`39` Suites)** | **100** | **0** | **0** | **0** | **`02:57 min`** |

---

## 3. Environment & Isolation Hygiene Confirmations

- **Live `algoforge_dev` (`MySQL 8.0.46`):** `11` successful Flyway rows (`V1`–`V11`), `0` `research_experiments`, `0` `strategies`, `0` `roles`, `0` `users`; `algoforge_app@127.0.0.1` and `algoforge_app@localhost` remain strictly CRUD-only.
- **Unmodified Paths:** `V1`–`V11`, `.env`, `.gitignore`, `frontend/`, and `python/` untouched (`V12__rbac_seed_catalogue.sql` unapplied to `algoforge_dev`).
- **Cleanup:** `0` leftover `algoforge-mysql*` directories in `%TEMP%`; `0` lingering `java` processes.
