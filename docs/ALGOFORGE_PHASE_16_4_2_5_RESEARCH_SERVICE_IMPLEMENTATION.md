# AlgoForge — Phase 16.4.2.5: Research Management Services Implementation Report

**Phase:** `16.4.2.5`
**Date:** `2026-12-03`
**Verdict:** **APPROVED WITH CONDITIONS** (live `algoforge_dev` preserved untouched at `V1`–`V11`; `V12` applied only in isolated disposable MySQL `8.0.46`; Delta Exchange remains disabled; unsupported multi-workspace/archive/object-storage schema concepts documented honestly below)

---

## 1. Architecture & Components Implemented

| Component | Path | Responsibility |
| --- | --- | --- |
| DTO Contracts | `backend/src/main/java/com/algoforge/service/research/dto/ResearchDtos.java` | Immutable Java records for user-scoped workspaces, workspace settings updates, experiments/queued runs, feature/indicator config, strategy timeframes/indicators (`0` numeric DB PKs exposed). |
| Feature & Config Validator | `backend/src/main/java/com/algoforge/service/research/ResearchFeatureConfigValidator.java` | Validates supported `StrategyTimeframe` (`1m`, `5m`, `15m`, `30m`, `1h`, `4h`, `1d`), `StrategyParamType`, numeric bounds (`BigDecimal`), exact decimal precision (`toPlainString()`), duplicate `featureKey`/`paramKey` checks, canonical `TreeMap` JSON serialization, SHA-256 hashing, and non-empty result JSON validation. |
| Mapping & Access Helper | `backend/src/main/java/com/algoforge/service/research/ResearchMapper.java` | Enforces owner/audit-read boundaries, initializes lazy associations inside active `@Transactional` boundaries before `MappingSupport.requireInitialized`, and aggregates status counts. |
| Workspace Service | `backend/src/main/java/com/algoforge/service/research/ResearchWorkspaceService.java` | Serves single personal user-scoped workspaces (`users` + `research_experiments` aggregations), bounded listing (`PagedData`), IANA timezone settings updates logged to immutable `configuration_change_logs` (`WORKSPACE_SETTINGS`), and honest `422` rejections for unsupported standalone multi-workspace creation/archival. |
| Experiment & Run Service | `backend/src/main/java/com/algoforge/service/research/ResearchExperimentService.java` | Experiment CRUD (`QUEUED` creation with null `resultSummaryJson`), strict pinned `strategy_version_id` association, queued-only modification guard (`RESEARCH_EXPERIMENT_IMMUTABLE`), owner-authorized cancellation (`QUEUED`/`RUNNING` -> `FAILED`), and bounded filtered pagination. |
| Indicator & Timeframe Service | `backend/src/main/java/com/algoforge/service/research/ResearchConfigurationService.java` | Manages V3 `strategy_timeframes` and `strategy_indicators` exclusively on unlocked `DEVELOPMENT` strategy versions prior to V11 immutability locking or completed-experiment references. |
| Internal Worker Callback Service | `backend/src/main/java/com/algoforge/service/research/ResearchExecutionCallbackService.java` | Non-HTTP internal service guarding `QUEUED -> RUNNING -> COMPLETED/FAILED`, blocking interactive user HTTP sessions (`AccessDeniedException`), enforcing verified execution output + provenance, and locking completed results against duplicate/overwrite calls. |
| REST Controller | `backend/src/main/java/com/algoforge/web/research/ResearchController.java` | Thin `@Validated` controller under `/api/v1/research` enforcing `@PreAuthorize` checks and `size <= 100` bounded `PagedData`. |
| Repository & Security Updates | `ResearchExperimentRepository`, `UserRepository`, `StrategyTimeframeRepository`, `StrategyIndicatorRepository`, `SecurityConfig` | Added `@Lock(PESSIMISTIC_WRITE)` queries, deterministic bounded `Page<...>` queries, grouped status counts, and `SecurityConfig` URL gates (`GET /api/v1/research/** -> RESEARCH_READ`, mutating `/api/v1/research/** -> RESEARCH_EXECUTE`). |

---

## 2. Existing Schema Capabilities vs. Unsupported Concepts (Explicit Gap Inventory)

Per strict schema governance rules (`V1`–`V11` unmodified), the existing 94-table schema supports and omits the following capabilities cleanly:

| Capability | Existing Schema Reality (`V1`–`V11`) | Implemented Behaviour in Phase `16.4.2.5` |
| --- | --- | --- |
| **Multi-Workspace Folders & Archival** | **No `research_workspaces` table exists.** Research rows in `research_experiments` link directly to `users.id`; only `configuration_change_logs.config_domain = 'WORKSPACE_SETTINGS'` exists. | Models each user's intrinsic Personal Research Workspace (`workspaceUuid = user.externalUuid`, `supportsMultiWorkspace = false`) with timezone settings audited in `configuration_change_logs`. Multi-workspace creation (`POST /workspaces`) and workspace archive (`POST /workspaces/{id}/archive`) fail cleanly with `422 STANDALONE_WORKSPACE_UNSUPPORTED` / `WORKSPACE_ARCHIVE_UNSUPPORTED`. |
| **Separate Child `research_runs` Table** | `research_experiments` embeds run status (`QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`) and `result_summary_json` directly on each experiment row. | Public API creates experiments strictly in `QUEUED` with null `resultSummaryJson`; internal worker service advances `QUEUED -> RUNNING -> COMPLETED/FAILED`. |
| **Dedicated `CANCELLED` & `ARCHIVED` Experiment States** | `research_experiments.status` ENUM has only `QUEUED, RUNNING, COMPLETED, FAILED`; no `archived_at_utc` column exists. | Owner-authorized cancellation transitions `QUEUED`/`RUNNING` to `FAILED` with null `resultSummaryJson` and audited cancellation reason (`RESEARCH_EXPERIMENT_CANCELLED`). Experiment archival returns `422 EXPERIMENT_ARCHIVE_UNSUPPORTED`. |
| **Artifact File/Object Storage Table** | No `research_artifacts` table or object-store table exists for research experiments (`parquet_archive_uri` / `parquet_dataset_ref` belong to `historical_data_jobs` and `backtest_runs`). | Persists structured execution summary & provenance hashes (`workerRunId`, `featureConfigSha256`, `strategyVersionUuid`, optional `datasetSha256`) strictly in `result_summary_json` without fabricating local filesystem storage. |
| **Indicator / Quantitative Calculation Engine** | Quantitative calculation and backtesting engines are out of scope (`Phase 16.4.2.5`). | Validates indicator/feature metadata, enum timeframes, and `BigDecimal` parameter definitions; leaves execution calculation to future worker integration. |
