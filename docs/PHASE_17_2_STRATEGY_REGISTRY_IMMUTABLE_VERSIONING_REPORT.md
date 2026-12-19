# Phase 17.2 — Strategy Registry & Immutable Versioning Report

- **Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)
- **Phase:** 17.2 — Strategy Registry & Immutable Versioning
- **Git Branch / HEAD:** `main` @ `40d2f8d4c183fdfd3459178a03c693b987833a1f`
- **Migration Baseline Scope:** Additive `V20__strategy_registry_and_external_metadata.sql` (verified on disposable MySQL 8.0.46; NOT applied to `algoforge_dev`)

---

## 1. Existing Strategy Model & Reuse Findings

Inspection of the existing codebase established that AlgoForge already possessed a strong immutable versioning and lifecycle backbone:
- `strategies` (`StrategyEntity`, V3/V11): strategy UUID, `ownerUserId`, `slug`, `name`, `description`, `archivedAtUtc`, and immutable/archive MySQL triggers (`V11`, `V13`, `V16`–`V19`).
- `strategy_versions` (`StrategyVersionEntity`, V3/V11): `versionNumber`, `dslJson`, `dslSha256`, `parentVersionId`, `lifecycleState` (`StrategyLifecycleState`), `lockedAtUtc`, `approvedLiveAtUtc`, and trigger-enforced immutability once locked.
- `StrategyVersionService`, `StrategyLifecycleService`, `StrategyParameterValidator`, `StrategyService`, `StrategyMapper`, `StrategyController`, and `src/pages/StrategiesPage.tsx`.

Rather than duplicating `strategies` or `strategy_versions`, Phase 17.2 extended the existing schema and services additively, preserving all 55 existing database triggers and the single authoritative `StrategyLifecycleState` state machine.

---

## 2. V20 Additive Schema & Trigger Preservation

Created [`V20__strategy_registry_and_external_metadata.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V20__strategy_registry_and_external_metadata.sql):
- **Extended `strategies`:**
  - `strategy_origin ENUM('NATIVE','EXTERNAL_IMPORT') NOT NULL DEFAULT 'NATIVE'`
  - `strategy_category ENUM('TREND_FOLLOWING','TREND_PULLBACK','BREAKOUT','MEAN_REVERSION','MOMENTUM','CUSTOM') NOT NULL DEFAULT 'CUSTOM'`
  - `verification_status ENUM('UNVERIFIED','PENDING_VERIFICATION','VERIFIED_REPRODUCED','REJECTED') NOT NULL DEFAULT 'UNVERIFIED'`
  - `current_version_id BIGINT UNSIGNED NULL` with FK `fk_strategies_current_version` referencing `strategy_versions(id) ON DELETE SET NULL`
  - `proposed_instruments_json JSON NULL`
  - Composite filter index `idx_strategies_registry_filter` and `idx_strategies_current_ver`
- **Created `external_strategy_metadata`:**
  - Stores external provenance (`provider_name`, `source_url_or_repo`, `original_strategy_name`, `original_version`, `source_provenance`, `imported_at_utc`)
  - Stores inert raw source artifacts (`raw_source_format`, `raw_source_code MEDIUMTEXT`, `raw_source_sha256 CHAR(64)`) — never executed or dynamically evaluated
  - Stores claimed metrics in strict `DECIMAL` types (`claimed_return_pct`, `claimed_profit_factor`, `claimed_max_drawdown_pct`, `claimed_win_rate_pct`), `claimed_timeframe`, `claimed_notes`, `claimed_metadata_json`, with zero `FLOAT`/`DOUBLE` columns
  - Enforces `CONSTRAINT chk_esm_claim_unverified CHECK (claim_trust_label = 'UNVERIFIED')`
- **Trigger preservation:** Zero new triggers added in V20; `V1–V19` remain completely unmodified (`git diff --name-only backend/src/main/resources/db/migration/` is empty).

---

## 3. Native Strategy Identities (Logical Identities Only)

Implemented [`NativeStrategyIdentityCatalog.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/NativeStrategyIdentityCatalog.java) defining the five initial logical registry identities without any entry/exit rules, indicator formulas, or executable DSL specifications:
1. `TREND_FOLLOWING` (`native-trend-following`) — Trend Following
2. `TREND_PULLBACK` (`native-trend-pullback`) — Trend Pullback
3. `BREAKOUT` (`native-breakout`) — Breakout
4. `MEAN_REVERSION` (`native-mean-reversion`) — Mean Reversion
5. `MOMENTUM` (`native-momentum`) — Momentum

Bootstrap via `POST /api/v1/strategies/native-identities/bootstrap` is idempotent per owner: repeated invocations do not create duplicate native identities.

---

## 4. External Strategy Quarantine Model (`UNVERIFIED`)

Implemented [`ExternalStrategyMetadataEntity.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/ExternalStrategyMetadataEntity.java) and [`ExternalStrategyMetadataRepository.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/ExternalStrategyMetadataRepository.java), plus [`ExternalSourceFormat.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/ExternalSourceFormat.java):
- External imports (`StrategyOrigin.EXTERNAL_IMPORT`) always start with `verificationStatus = StrategyVerificationStatus.UNVERIFIED` and cannot bypass verification via API metadata updates.
- Claimed external metrics live strictly on `external_strategy_metadata` with `claim_trust_label = 'UNVERIFIED'` checked in MySQL and are never written into backtest, validation, or qualification evidence tables.
- External source snippets (Pine Script, Python text, pseudocode, JSON spec) are stored solely as inert text with a SHA-256 digest (`raw_source_sha256`), never compiled or executed.
- Unsupported proposed research instruments (e.g., `XRP`, `XRPUSD`) remain blocked from active signal/execution DSL validation and Paper/Live execution while allowing research-stage quarantine metadata to surface the block explicitly in the UI.

---

## 5. Immutable Versioning & SHA-256 Verification

Preserved and enhanced in `StrategyVersionService`, `StrategyParameterValidator`, and `StrategyController`:
- **`POST /api/v1/strategies/{strategyUuid}/versions`** creates immutable sequential versions, maintains `parentVersionId` lineage, and updates `strategies.current_version_id`.
- **`POST /api/v1/strategies/{strategyUuid}/versions/{versionUuid}/lock`** preserves immutable locking under MySQL triggers and existing guards.
- **`POST /api/v1/strategies/{strategyUuid}/versions/{versionUuid}/verify-hash`** recomputes the canonical SHA-256 digest from persisted `dslJson`, compares it against stored `dslSha256`, records durable security audit telemetry (`SecurityAuditService`) inside an isolated transaction **before** raising `STRATEGY_HASH_MISMATCH` on tampering (ensuring mismatch audit evidence persists even when verification fails), and returns a structured `VersionHashVerificationResponse`.
- Executable version specs remain strictly constrained to approved Delta Exchange India instruments (`BTCUSD`, `ETHUSD`, `PAXGUSD`) via `StrategyParameterValidator.isApprovedDslSymbol(...)`.

---

## 6. Lifecycle & Registry State Mapping

Implemented [`StrategyRegistryStage.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/StrategyRegistryStage.java) and `StrategyMapper.deriveRegistryStage(...)` without introducing a second state machine:
- Every strategy/version stage maps deterministically from `archivedAtUtc`, `verificationStatus`, and `currentVersion.lifecycleState` (`StrategyLifecycleState`).
- `StrategyLifecycleService.listTransitionRules()` exposes transition rules via `GET /api/v1/strategies/lifecycle/transitions`.
- `StrategyRegistryStage.QUALIFIED` strictly keeps `liveExecutionEnabled = false` — qualification never unlocks live trading or assigns `LIVE_EXECUTION_CONTROL`.

---

## 7. Search, Filtering & Authorization

- Added `StrategyRepository.searchRegistry(...)` supporting owner-scoped (or `AUDIT_READ`) paginated queries filtered by `includeArchived`, `origin` (`StrategyOrigin`), `category` (`StrategyCategory`), `verificationStatus` (`StrategyVerificationStatus`), `lifecycleState` (`StrategyLifecycleState`), and case-insensitive `search` text.
- Preserved RBAC (`STRATEGY_READ`, `STRATEGY_WRITE`, `AUDIT_READ`) and ownership checks across all new and existing `StrategyController` endpoints:
  - `GET /api/v1/strategies`
  - `POST /api/v1/strategies`
  - `GET /api/v1/strategies/{strategyUuid}`
  - `PUT /api/v1/strategies/{strategyUuid}`
  - `POST /api/v1/strategies/{strategyUuid}/archive`
  - `GET /api/v1/strategies/native-identities`
  - `POST /api/v1/strategies/native-identities/bootstrap`
  - `GET /api/v1/strategies/lifecycle/transitions`
  - `GET /api/v1/strategies/{strategyUuid}/versions`
  - `POST /api/v1/strategies/{strategyUuid}/versions`
  - `GET /api/v1/strategies/{strategyUuid}/versions/{versionUuid}`
  - `POST /api/v1/strategies/{strategyUuid}/versions/{versionUuid}/lock`
  - `POST /api/v1/strategies/{strategyUuid}/versions/{versionUuid}/verify-hash`

---

## 8. Frontend Integration (`StrategiesPage`)

Updated [`strategyApi.ts`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/strategyApi.ts), [`backendDomain.ts`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/types/backendDomain.ts), and [`StrategiesPage.tsx`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/StrategiesPage.tsx), plus added unit/component coverage in [`strategiesRegistryPage.test.tsx`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/__tests__/strategiesRegistryPage.test.tsx):
- Removed any reliance on fabricated fallback strategy lists; renders truthful empty states and explicit API error states.
- Added native identity bootstrap button, origin/category/verification/lifecycle/search filters, native & quarantined `EXTERNAL_IMPORT` registration forms, `UNVERIFIED` quarantine badges, explicit XRP/unsupported-instrument research block notice, metadata editing, new immutable version creation, SHA-256 hash verification action + audit banner, and explicit archive confirmation.

---

## 9. Files Changed / Added in Phase 17.2

### Backend Added
- [`V20__strategy_registry_and_external_metadata.sql`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/db/migration/V20__strategy_registry_and_external_metadata.sql)
- [`ExternalSourceFormat.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/ExternalSourceFormat.java)
- [`StrategyCategory.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/StrategyCategory.java)
- [`StrategyOrigin.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/StrategyOrigin.java)
- [`StrategyRegistryStage.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/StrategyRegistryStage.java)
- [`StrategyVerificationStatus.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/enums/StrategyVerificationStatus.java)
- [`ExternalStrategyMetadataEntity.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/ExternalStrategyMetadataEntity.java)
- [`ExternalStrategyMetadataRepository.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/ExternalStrategyMetadataRepository.java)
- [`NativeStrategyIdentityCatalog.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/NativeStrategyIdentityCatalog.java)
- [`Phase17_2StrategyRegistryIntegrationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase17_2StrategyRegistryIntegrationTest.java)

### Backend Modified
- [`StrategyEntity.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/entity/StrategyEntity.java)
- [`StrategyRepository.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/StrategyRepository.java)
- [`StrategyDtos.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/dto/StrategyDtos.java)
- [`StrategyMapper.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyMapper.java)
- [`StrategyParameterValidator.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyParameterValidator.java)
- [`StrategyService.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyService.java)
- [`StrategyVersionService.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyVersionService.java)
- [`StrategyLifecycleService.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/strategy/StrategyLifecycleService.java)
- [`StrategyController.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/web/strategy/StrategyController.java)
- Baseline test updates for V20 / 106 JPA repositories:
  - [`Phase16_4_3_10IncrementalMigrationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/Phase16_4_3_10IncrementalMigrationTest.java)
  - [`PrivilegeSeparationIsolationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PrivilegeSeparationIsolationTest.java)
  - [`RbacSeedAndAuthorizationIntegrationTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/RbacSeedAndAuthorizationIntegrationTest.java)
  - [`TransactionConventionTest.java`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/TransactionConventionTest.java)

### Frontend Modified / Added
- [`backendDomain.ts`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/types/backendDomain.ts)
- [`strategyApi.ts`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/services/strategyApi.ts)
- [`StrategiesPage.tsx`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/StrategiesPage.tsx)
- [`strategiesRegistryPage.test.tsx`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/src/pages/__tests__/strategiesRegistryPage.test.tsx)

---

## 10. Verification Results (Latest Uncontested Runs)

| Suite | Command | Result |
|---|---|---|
| Backend Full Suite + Package | `mvn -f backend/pom.xml -o "-Daether.syncContext.named.factory=noop" test package` | **206 passed, 0 failures, 0 errors, 0 skipped** (`BUILD SUCCESS`) |
| Python Quantitative Engine | `python -m pytest -v` (`python-engine/`) | **20 passed** in `2.09s` |
| Frontend TypeScript | `npx tsc --noEmit` & `npx tsc -b --noEmit` | **0 errors** |
| Frontend Vitest Suite | `npx vitest run` | **12 test files passed, 37 tests passed** |
| Frontend Production Bundle | `npx vite build` | **Built cleanly** in `2.19s` (`vite v8.4.0`) |

### `Phase17_2StrategyRegistryIntegrationTest` Test Cases Verified (MySQL 8.0.46, V1→V20)
1. `schemaVerificationV1ThroughV20AndZeroFloatDoubleColumns`
2. `nativeBootstrapFilteringOwnershipMetadataArchivalAndDuplicatePrevention`
3. `externalQuarantineUnverifiedCodeInertAndUnsupportedInstrumentsBlocked`
4. `versioningParentLinkageHashVerificationTamperDetectionAndLifecycleSafety`

---

## 11. Safety & Operational Invariants Verification

- `algoforge.exchange.delta-india.enabled`: defaults to `false` ([`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L57))
- `algoforge.market-data.delta-india.enabled`: defaults to `false` ([`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L60))
- `algoforge.market-data.redis.enabled`: defaults to `false` ([`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L81)); `127.0.0.1:6379` verified `REDIS_INACTIVE`
- `algoforge.quant-engine.enabled`: defaults to `false` ([`application.yml`](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml#L128))
- **Live execution / exchange orders / `LIVE_EXECUTION_CONTROL`:** Disabled and unassigned.
- **Database safety:** `V1–V19` untouched; `V20` tested only in disposable MySQL databases (`algoforge_disposable_p17_2`, `algoforge_disposable_test`); `algoforge_dev` untouched and `V20` not promoted.
- **Paper trading / qualification clock:** Zero production paper sessions, deposits, orders, or qualification runs created; 60-day clock remains stopped.
- **Git state:** `HEAD` remains `40d2f8d4c183fdfd3459178a03c693b987833a1f` on `main`; no commits or pushes performed; pre-existing uncommitted work preserved (`88` status entries before this report file).
- **Strategy boundaries:** Zero trading rules, indicators, or executable strategy definitions added for the 5 native strategies; XRP/unsupported tokens remain blocked from active execution.

---

## 12. Next Safe Step (Pending Explicit Authorization)

Phase 17.2 stops here for independent review. Phase 17.3 (research specifications, indicator parameterization, and native rule implementation) must not begin until explicitly authorized by the user.
