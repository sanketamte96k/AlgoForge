# AlgoForge — Phase 16.4.2.5: Research Lifecycle & Immutability Audit

**Source Services:** `ResearchExperimentService`, `ResearchExecutionCallbackService`, `ResearchConfigurationService`
**Schema Enum Source:** `AsyncJobStatus` (`V4__research_and_backtesting.sql`: `QUEUED`, `RUNNING`, `COMPLETED`, `FAILED`)

---

## 1. Supported Lifecycle Transitions & Guardrails

| From State | To State | Caller Allowed | Locking & Guardrail Checks | Result / Mutation Rules |
| --- | --- | --- | --- | --- |
| *(new)* | `QUEUED` | Public API (`RESEARCH_EXECUTE`) | Validates `dateToUtc > dateFromUtc`, active `MarketDataSource`, supported `Instrument`, valid pinned non-retired owned `StrategyVersion`, canonical `featureConfigJson` | Forces `status = QUEUED`, `resultSummaryJson = NULL` |
| `QUEUED` | `QUEUED` (metadata/config edit) | Public API Owner (`RESEARCH_EXECUTE`) | Acquires `findByExternalUuidForUpdate`; rejects non-owners (`403`) & non-`QUEUED` runs (`422 RESEARCH_EXPERIMENT_IMMUTABLE`) | Updates `title`, `timeframe`, dates, `featureConfigJson`; **never alters `strategyVersion`, `status`, or `resultSummaryJson`** |
| `QUEUED` | `RUNNING` | **Internal Worker Service Only** (`ResearchExecutionCallbackService.markRunning`) | Rejects authenticated interactive HTTP principals (`AccessDeniedException`); acquires `findByExternalUuidForUpdate`; requires `status == QUEUED` | Audited as `RESEARCH_EXPERIMENT_STARTED` (`AuditActorType.SYSTEM`) |
| `RUNNING` | `COMPLETED` | **Internal Worker Service Only** (`ResearchExecutionCallbackService.recordCompletion`) | Rejects HTTP user principals (`AccessDeniedException`); rejects `COMPLETED` overwrite (`422 COMPLETED_RESEARCH_RESULT_IMMUTABLE`); requires `RUNNING`, non-blank `workerRunId`, and non-empty JSON execution evidence | Enriches & freezes `resultSummaryJson` with provenance metadata and `RESEARCH_RESULT_RECORDED` audit |
| `QUEUED` / `RUNNING` | `FAILED` (Cancel) | Public API Owner (`RESEARCH_EXECUTE`) | Acquires `findByExternalUuidForUpdate`; rejects non-owners (`403`) and terminal `COMPLETED`/`FAILED` (`422 INVALID_RESEARCH_STATE_TRANSITION`) | Clears `resultSummaryJson = NULL` (never fabricates metrics); audited as `RESEARCH_EXPERIMENT_CANCELLED` |
| `QUEUED` / `RUNNING` | `FAILED` (Worker Error) | **Internal Worker Service Only** (`ResearchExecutionCallbackService.recordFailure`) | Rejects HTTP user principals; rejects `COMPLETED` runs (`422 COMPLETED_RESEARCH_RESULT_IMMUTABLE`) | Clears `resultSummaryJson = NULL`; audited as `RESEARCH_EXPERIMENT_FAILED` |
| `COMPLETED` / `FAILED` | *(any state)* | **Blocked** | Terminal immutability enforced across all public & internal transitions | `COMPLETED` results and `FAILED` experiments cannot be overwritten, reopened, or re-executed |

---

## 2. Strategy-Scoped Indicator & Timeframe Immutability (`V3` + `V11`)

- `ResearchConfigurationService` permits creating `StrategyTimeframeEntity` and `StrategyIndicatorEntity` entries **only** while:
  1. The strategy belongs to the authenticated caller and is not archived.
  2. The strategy version is in `DEVELOPMENT` and `isImmutable == false`.
  3. Zero `COMPLETED` `research_experiments` reference that `strategy_version_id`.
- Once the strategy version is locked (`POST /strategies/{uuid}/versions/{ver}/lock` or `DEVELOPMENT -> BACKTESTING`), MySQL `V11` database triggers (`trg_stf_before_*`, `trg_sind_before_*`) enforce immutability at the database engine level (`SQLSTATE '45000'`) even under direct SQL connections from `algoforge_app`.
