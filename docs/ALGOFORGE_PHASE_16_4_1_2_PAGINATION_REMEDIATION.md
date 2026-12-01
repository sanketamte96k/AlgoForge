# ALGOFORGE — PHASE 16.4.1.2
# REPOSITORY PAGINATION REMEDIATION — F-02

**Date:** 2026-11-30  
**Scope:** Finding `F-02` (*Unbounded `List<...>` Queries Without `Pageable`/`Slice`*) from [ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md) and [ALGOFORGE_PHASE_16_3_3_REPOSITORY_AND_TRANSACTION_AUDIT.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_3_3_REPOSITORY_AND_TRANSACTION_AUDIT.md)  
**Verdict:** **RESOLVED** — All `94 / 94` Spring Data JPA repositories inventoried against `V1`–`V10` schema indexes; `58` repositories hardened with bounded `Page<T>`, `Slice<T>`, and keyset/seek pagination contracts; all `36` remaining repositories classified with explicit fixed-cardinality or full-reconciliation justification; `67 / 67` offline Maven tests passing (`0` failures, `0` errors, `0` skipped); zero writes or schema changes on `algoforge_dev`.

---

## 1. Objective & Scope Boundary

Phase 16.3.3 flagged **F-02** (*MEDIUM*): `94 / 94` Spring Data JPA repository interfaces previously exposed only unpaged `List<...>` methods, posing JVM heap exhaustion risks once high-volume time-series (`historical_candles`, snapshots, ticks/trades), telemetry, ledger, notification, audit, and outbox tables accumulate production data.

Phase 16.4.1.2 resolves **F-02** at the repository contract layer:
- **In scope:** Complete repository inventory (`94` interfaces), index-backed `Slice<T>` (preferred where counts are unnecessary), `Page<T>` (where UI/operator total counts are genuinely required), cursor/keyset seek queries (`findSliceBeforeCursor`, `findForwardSliceAfterOpenTime`, etc.) for large append-only datasets, deterministic `id` tie-breakers on every sorted query, deprecation notices on unsafe unbounded high-volume `List<T>` methods, preservation of complete financial reconciliation queries and all Phase 16.4.1.1 `@Lock` / `SKIP LOCKED` contracts, and automated pagination tests.
- **Explicitly deferred (out of scope):** DB privilege separation (`F-03`), `.env` credential rotation (`F-08`), application services, DTO projections / `@EntityGraph` service read models, REST controllers, and frontend UI.
- **Untouched invariants:** `V1`–`V11` SQL scripts, `algoforge_dev` schema and empty table state, `.env`, [application.yml](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/resources/application.yml) (`ddl-auto: none`, `clean-disabled: true`, `DELTA_EXCHANGE_ENABLED=false`), and frontend code.

---

## 2. Pagination Architecture & Design Decisions

### 2.1 `Slice<T>` vs. `Page<T>` vs. Keyset/Seek Selection
| Pattern | Applied Domains | Why Chosen |
|---|---|---|
| **Keyset / Seek (`Slice<T>` + `CURSOR` `(timestamp, id)` or monotonic `(seq, id)`)** | `HistoricalCandleRepository`, `FundingRateRecordRepository`, `BacktestTradeRepository`, `BacktestEquitySnapshotRepository`, `SignalRepository`, `PortfolioTransactionRepository`, `PortfolioSnapshotRepository`, `TradeTransactionRepository`, `PaperTransactionRepository`, `PaperPortfolioSnapshotRepository`, `PositionEventRepository`, `ExecutionEventRepository`, `RealizedPnlRecordRepository`, `UnrealizedPnlSnapshotRepository`, `FeeRecordRepository`, `FundingRecordRepository`, `RiskEventRepository`, `MarginSnapshotRepository`, `ExposureSnapshotRepository`, `LeverageHistoryRepository`, `NotificationRepository`, `AuditLogRepository`, `SecurityEventRepository`, `SystemEventRepository`, `ServiceHealthEventRepository`, `ExchangeConnectionEventRepository`, `OutboxEventRepository` (monitoring) | Avoids `O(offset)` deep-scan stalls and avoids `COUNT(*)` overhead on million-row append-only tables while strictly following `V1`–`V10` descending/ascending composite indexes. |
| **`Slice<T>` (Index-ordered, no `COUNT(*)`)** | Secondary telemetry/job/audit/session/fill queries (`HistoricalDataJobRepository`, `OrderFillRepository`, `PaperOrderFillRepository`, `NotificationDeliveryAttemptRepository`, `RiskViolationRepository`, `EmergencyStopEventRepository`, `StrategyDeploymentAuditRepository`, `UserSessionRepository`, `RefreshTokenRepository`, `OutOfSampleResultRepository`) | Loads `size + 1` rows (`hasNext()` known accurately) without issuing extra full-index `COUNT(*)` scans. |
| **`Page<T>` (Total counts needed)** | Operator/UI grid endpoints (`BacktestRunRepository`, `BacktestTradeRepository`, `WalkForwardRunRepository`, `ValidationRunRepository`, `ValidationApprovalRepository`, `DailyPnlRepository`, `MonthlyPnlRepository`, `PaperDailyPnlRepository`, `PortfolioTransactionRepository`, `TradeTransactionRepository`, `PaperTransactionRepository`, `OrderRepository`, `PositionRepository`, `PaperOrderRepository`, `PaperPositionRepository`, `OrderReconciliationRecordRepository`, `FeeRecordRepository`, `FundingRecordRepository`, `RiskEventRepository`, `EmergencyStopEventRepository`, `NotificationRepository`, `AuditLogRepository`, `SecurityEventRepository`, `ConfigurationChangeLogRepository`, `StrategyDeploymentAuditRepository`, `StrategyRepository`, `StrategyVersionRepository`, `StrategyDeploymentRecordRepository`, `StrategyLifecycleEventRepository`, `UserRepository`, `TradingSessionRepository`, `PaperTradingSessionRepository`, `ResearchExperimentRepository`, `HistoricalDataJobRepository`, `OutboxEventRepository` DLQ view) | Provides total page count / total items specifically for tabular pagination controls on bounded filter slices (`portfolio_id`, `user_id`, `status`, etc.). |

### 2.2 Deterministic Tie-Breaking (`id`)
Timestamps in MySQL (`DATETIME(6)` / `Instant`) can still tie under rapid synthetic bursts or batch commits. Every new paginated and keyset query explicitly adds secondary `id` tie-breaking:
- Descending history queries: `ORDER BY <timestamp> DESC, id DESC` and keyset condition `(<ts> < :cursorTs OR (<ts> = :cursorTs AND id < :cursorId))`.
- Ascending replay/audit queries: `ORDER BY <timestamp_or_seq> ASC, id ASC` and keyset condition `(<key> > :afterKey OR ...)`.

Verified in [PaginationIsolationTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/PaginationIsolationTest.java) against tied `occurred_at_utc` values on both `portfolio_transactions` and `audit_logs` (`0` duplicates, `0` skipped rows).

### 2.3 Locking & Outbox Compatibility (Strict Preservation)
Verified across all `9` Phase 16.4.1.1 repositories documented in [ALGOFORGE_PHASE_16_4_1_1_LOCKING_MATRIX.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_4_1_1_LOCKING_MATRIX.md):
1. All `@Lock(LockModeType.PESSIMISTIC_WRITE)` queries (`findByIdForUpdate`, `findByExternalUuidForUpdate`, `findAllByIdInForUpdateOrderByIdAsc`, `findByPortfolioIdAndCurrencyForUpdate`, `findByPortfolioIdForUpdateOrderByCurrencyAsc`, `findByClientOrderIdForUpdate`, `findByIdempotencyKeyForUpdate`, bounded `findByStatusForUpdate(..., Pageable)`, `findByStatusAndExchangeAccountIdAndInstrumentIdForUpdate(..., Pageable)`, `findByStatusAndInstrumentIdAndPortfolioIdForUpdate(..., Pageable)`) are **100% preserved unchanged**.
2. Ordinary non-locking pagination queries NEVER inject `FOR UPDATE` locks and NEVER introduce offset pagination into concurrent claiming.
3. [OutboxEventRepository.claimPendingBatchForUpdateSkipLocked(int limit)](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/repository/OutboxEventRepository.java#L25-L36) preserves `FORCE INDEX (idx_outbox_pending) ... LIMIT :limit FOR UPDATE SKIP LOCKED` untouched; new `Page` and keyset `Slice` monitoring queries are strictly non-locking (`SELECT` only).

### 2.4 Financial Reconciliation Preservation
- `PortfolioTransactionRepository.findByPortfolio_IdAndCountsTowardTradingPnlOrderByOccurredAtUtcAsc` remains **non-deprecated** and unpaged so full cumulative P&L reconciliation cannot accidentally truncate rows.
- A companion streaming keyset helper `findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc(..., Long afterId, Pageable)` allows bounded chunk-by-chunk iteration in chronological PK order when summing very large ledgers without dropping any row.
- Fixed-cardinality financial configuration/balance tables (`PortfolioBalanceRepository`, `AssetAllocationRepository`, `MonthlyPnlRepository` full-portfolio summary, `RiskConfigurationRepository`, `PortfolioRiskLimitRepository`, `StrategyRiskLimitRepository`, `InstrumentRiskLimitRepository`, `TradingFeeScheduleRepository`, `ExchangeContractSpecRepository`) preserve their full collection readers because complete evaluation is mandatory for margin, allocation, and pre-trade risk enforcement.

### 2.5 Query Safety, Indexes & N+1 Assessment
- Every `Page`/`Slice`/keyset query targets an existing indexed leading prefix in `V1`–`V10` (`idx_hc_lookup`, `uq_hc_exch_inst_tf_open`, `idx_funding_inst_time`, `uq_btt_run_seq`, `idx_btt_run_entry`, `uq_bte_run_time`, `idx_sig_ver_time`, `idx_ptran_port_curr_time`, `idx_psnap_port_time`, `idx_tt_port_time`, `idx_ptx_port_time`, `idx_pps_port_time`, `idx_ord_status_created`, `idx_of_order_time`, `idx_pe_pos_time`, `idx_ee_order_time`, `idx_ee_sev_time`, `idx_rpr_port_inst_time`, `idx_ups_port_time`, `idx_fee_port_time`, `idx_fund_port_inst`, `idx_re_port_time`, `idx_re_sev_res_time`, `idx_ms_port_time`, `idx_es_port_inst_time`, `idx_lh_port_time`, `idx_notif_feed`, `idx_al_type_time`, `idx_al_entity`, `idx_al_actor`, `idx_se_user_time`, `idx_se_type_time`, `idx_syse_svc_time`, `idx_she_comp_time`, `idx_ece_exch_time`, `idx_outbox_pending`).
- All entity associations remain `FetchType.LAZY` with `spring.jpa.open-in-view=false`; Phase 16.4 detail-view services returning DTO projections requiring joined parent attributes should add explicit `@EntityGraph` / DTO constructor projections per use case without altering entity fetch defaults.
- Zero `EAGER` overrides, zero `@Modifying` bulk mutations, and zero `@RepositoryRestResource` exports exist.

---

## 3. F-02 Disposition & Remaining Risks

- **`F-02` Status:** **RESOLVED** across the repository persistence layer (`58` repositories updated; all `94` inventoried and documented in [ALGOFORGE_PHASE_16_4_1_2_REPOSITORY_PAGINATION_MATRIX.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_4_1_2_REPOSITORY_PAGINATION_MATRIX.md)).
- **Residual Governance Notes (Not Blocking Phase 16.4 Service Start):**
  1. Existing legacy `@Deprecated(since = "16.4.1.2")` unpaged `List<T>` methods remain temporarily for compile-time backwards compatibility with Phase 16.3.3 schema tests (reflected by expected `javac` deprecation notes in `LiveExecutionSchemaValidationTest`); Phase 16.4 services must strictly call only the bounded `Slice`/`Page`/keyset variants and remove `@Deprecated` methods once Phase 16.3.3 tests are updated or superseded.
  2. `Page<T>` queries still trigger a `COUNT(*)` query per page fetch; service authors should restrict `Page<T>` to UI/operator screens that genuinely display page counts and prefer `Slice<T>` or keyset cursor queries everywhere else.
  3. Phase 16.3.3 `F-03` (runtime DB least-privilege split) and `F-08` (local credential rotation) remain deferred per task boundary.
