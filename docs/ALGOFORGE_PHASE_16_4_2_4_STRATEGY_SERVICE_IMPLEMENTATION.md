# AlgoForge — Phase 16.4.2.4: Strategy Management Services Implementation Report

**Phase:** `16.4.2.4`
**Date:** `2026-12-03`
**Verdict:** **APPROVED WITH CONDITIONS** (`V12` applied only in isolated disposable MySQL `8.0.46`; live `algoforge_dev` intentionally preserved at `V1`–`V11`, Delta India Exchange disabled)

---

## 1. Architecture Overview

Implemented the Domain C strategy-management service and controller layer strictly atop the verified persistence (`V3`, `V5`, `V10`, `V11`), service foundation (`Phase 16.4.2.1`), identity/JWT (`Phase 16.4.2.2`), and RBAC catalogue (`Phase 16.4.2.3`) without modifying `V1`–`V11` or runtime database grants.

### Key Components

| Component | Path | Responsibility |
| --- | --- | --- |
| DTO Contracts | `backend/src/main/java/com/algoforge/service/strategy/dto/StrategyDtos.java` | Immutable Java records for strategy CRUD, immutable version creation, parameter inputs/responses, lifecycle transitions, live approval, and lifecycle history (`0` numeric DB PKs exposed). |
| Validator & Canonicalizer | `backend/src/main/java/com/algoforge/service/strategy/StrategyParameterValidator.java` | Validates `INT`, `DECIMAL` (exact `BigDecimal.toPlainString()`), `BOOLEAN`, `STRING`, and `JSON`; enforces numeric `[minValue, maxValue]` bounds; rejects duplicate keys; canonicalizes DSL JSON trees via `TreeMap` and computes SHA-256 hashes. |
| Mapping & Ownership Helper | `backend/src/main/java/com/algoforge/service/strategy/StrategyMapper.java` | Enforces owner/governance access checks, initializes required lazy associations inside active `@Transactional` boundaries before `MappingSupport.requireInitialized` DTO conversion, and resolves correlation IDs. |
| Strategy CRUD & Archive Service | `backend/src/main/java/com/algoforge/service/strategy/StrategyService.java` | Strategy creation (UUIDv7, owner-scoped slug normalization & uniqueness), UUID retrieval, bounded pagination (`size <= 100`), metadata updates, and transactional archiving/retirement across all versions. |
| Versioning & Parameter Service | `backend/src/main/java/com/algoforge/service/strategy/StrategyVersionService.java` | Concurrency-safe immutable version creation (`strategies -> strategy_versions` lock order), semver/version number/spec-SHA uniqueness, draft lock freezing, unlocked draft parameter updates, deterministic sorted retrieval, and atomic rollback on failure. |
| Lifecycle & Approval Service | `backend/src/main/java/com/algoforge/service/strategy/StrategyLifecycleService.java` | Fail-closed lifecycle state transitions, validation/backtest prerequisite checks, independent two-person 2FA live approval (`ValidationApprovalEntity`), non-automatic `LIVE_ACTIVE` gating (`LIVE_EXECUTION_CONTROL` + `algoforge.exchange.delta-india.enabled`), and append-only event/audit persistence. |
| REST Controller | `backend/src/main/java/com/algoforge/web/strategy/StrategyController.java` | Thin `@Validated` controller under `/api/v1/strategies` protected by `@PreAuthorize` checks and `PagedData` bounded responses. |
| Repository Extensions | `StrategyRepository`, `StrategyVersionRepository`, `StrategyParameterRepository`, `StrategyLifecycleEventRepository` | Added `PESSIMISTIC_WRITE` `*ForUpdate` lock queries, bounded `Page<...>` queries, and deterministic `ORDER BY paramKey ASC, id ASC` queries without altering existing contracts. |

---

## 2. CRUD, Immutable Versioning & Parameter Design

1. **Strategy CRUD & Uniqueness:**
   - Each strategy receives a UUIDv7 `externalUuid` and owner-scoped `slug` (`uq_strategies_owner_slug`).
   - Duplicate `(ownerUserId, slug)` creation returns HTTP `409 Conflict` (`STRATEGY_SLUG_EXISTS`), while independent owners may reuse slugs cleanly.
   - All paginated queries enforce `maxSize = 100` via `PageRequest` and `PagedData.fromPage(...)`; legacy unpaged `StrategyRepository.findByOwnerUser_IdAndArchivedAtUtcIsNull` was marked `@Deprecated(since = "16.4.2.4")` and never called.
   - `archiveStrategy(...)` acquires locks in canonical order (`strategies -> strategy_versions`), blocks archiving if any version is `LIVE_ACTIVE`, retires every non-retired version to `RETIRED` (ensuring `isImmutable=true` and `lockedAtUtc`), records `strategy_lifecycle_events`, and sets `archivedAtUtc`.

2. **Immutable Versioning & V11 Trigger Cooperation:**
   - By default (`CreateStrategyVersionRequest.immutable == null || true`), `createVersion(...)`:
     1. Acquires `PESSIMISTIC_WRITE` on `strategies` (`findByExternalUuidForUpdate`) then `strategy_versions` (`findAllByStrategyIdForUpdateOrderByVersionNumberDesc`) to serialize concurrent version number allocation (`max + 1`).
     2. Computes canonical `specSha256` across normalized DSL JSON + sorted parameters and rejects identical strategy specifications (`409 DUPLICATE_STRATEGY_SPEC`).
     3. Saves the `StrategyVersionEntity` initially with `isImmutable = false` in `DEVELOPMENT`, flushes validated `StrategyParameterEntity` rows, and then locks `isImmutable = true` with `lockedAtUtc` before committing.
   - If `immutable = false` is explicitly requested, the version stays an unlocked `DEVELOPMENT` draft where `PUT /versions/{versionUuid}/parameters` is allowed until `POST /versions/{versionUuid}/lock` or `DEVELOPMENT -> BACKTESTING` locks it permanently.
   - Once locked (`isImmutable = true`), `PUT /parameters` throws `422 STRATEGY_VERSION_IMMUTABLE`, `@PreUpdate` rejects unlocking, and MySQL `V11` triggers (`trg_sv_before_update_immutability`, `trg_sp_before_insert_immutable`, `trg_sp_before_update_immutable`, `trg_sp_before_delete_immutable`) raise `SQLSTATE '45000'` on any direct SQL tampering attempt.
   - Parameter or constraint failures inside `createVersion(...)` roll back the entire Spring transaction cleanly, leaving zero partial versions or orphaned parameters.

3. **Parameter Validation & `BigDecimal` Fidelity:**
   - Supports only the 5 schema types in `StrategyParamType` (`INT`, `DECIMAL`, `STRING`, `BOOLEAN`, `JSON`).
   - Rejects unknown enum types (e.g. `FLOAT`), duplicate `paramKey` entries, invalid values, `minValue > maxValue`, and numeric range violations (`422 PARAMETER_OUT_OF_RANGE`).
   - Parses and formats `DECIMAL` values strictly through `new BigDecimal(trimmed)` and `toPlainString()` (no IEEE floating-point conversion), preserving exact scale and precision.
