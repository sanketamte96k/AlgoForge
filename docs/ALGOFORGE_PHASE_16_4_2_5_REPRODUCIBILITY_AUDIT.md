# AlgoForge — Phase 16.4.2.5: Research Provenance & Reproducibility Audit

**Audit Scope:** Ensuring experiments, feature/indicator configurations, and execution outputs remain deterministic, exact, and pinned to exact strategy versions.

---

## 1. Provenance Metadata Preserved per Experiment

Every `ResearchExperimentResponse` exposes complete schema-supported provenance without leaking internal primary keys:

1. **Workspace & Actor Provenance:** `workspaceUuid` (`users.external_uuid`), `ownerUsername`.
2. **Exact Strategy & Version Pinning:**
   - `strategyUuid` (`strategies.external_uuid`)
   - `strategyVersionUuid` (`strategy_versions.external_uuid`)
   - `strategyVersionNumber` (`strategy_versions.version_number`)
   - `strategyVersionSemver` (`strategy_versions.version_semver`)
   - `strategyVersionSpecSha256` (`strategy_versions.spec_sha256`)
   - **Immutability Rule:** Once an experiment is created pointing to `v1.0.0`, neither `PUT /experiments/{uuid}` nor subsequent creation of strategy `v2.0.0` can ever alter or advance `strategy_version_id`.
3. **Dataset & Window Provenance:**
   - `instrumentUuid` & `instrumentSymbol` (`instruments`)
   - `marketDataSourceUuid` & `marketDataSourceCode` (`market_data_sources`)
   - `timeframe` (canonical `1m`/`5m`/`15m`/`30m`/`1h`/`4h`/`1d`), `dateFromUtc`, `dateToUtc` (UTC `DATETIME(6)`).
4. **Canonical Feature Configuration & Hashing:**
   - `ResearchFeatureConfigValidator` sorts features by `featureKey`, sorts parameter arrays by `key`, normalizes `indicatorCode` uppercase, and sorts nested JSON object keys via `TreeMap`.
   - Produces deterministic `featureConfigSha256` (`SHA-256` hex) verified invariant across input ordering changes and sensitive to single-digit `BigDecimal` parameter differences.
5. **Exact `BigDecimal` Scale & Precision:**
   - Both `featureConfigJson` (`FeatureParamInput`) and `StrategyIndicatorEntity.paramsJson` parse and format `DECIMAL` inputs exclusively via `BigDecimal` (`toPlainString()`), preserving values such as `"0.000012345678901234"` and `"2.5000"` verbatim with zero floating-point rounding.
6. **Execution Output Provenance (`result_summary_json`):**
   - Internal worker completion (`ResearchExecutionCallbackService.recordCompletion`) embeds `workerRunId`, `completedAtUtc`, `featureConfigSha256`, pinned `strategyVersionUuid` / `strategyVersionNumber`, optional `datasetSha256`, and verified execution `metrics`, hashing the canonical envelope into `audit_logs` (`resultSha256`).

---

## 2. Unsupported Storage / Provenance Extensions (Future Work)

- External Parquet / notebook artifact URI tables for `research_experiments` (object store metadata, multi-file research artifacts, multi-run child history per experiment) do not exist in V1–V11 and require an explicit future Flyway migration and storage adapter phase.
