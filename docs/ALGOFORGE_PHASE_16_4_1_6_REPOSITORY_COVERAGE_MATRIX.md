# ALGOFORGE — PHASE 16.4.1.6
## COMPLETE REPOSITORY COVERAGE MATRIX (94 / 94 REPOSITORIES)

Audited directly across all `94` interfaces in `backend/src/main/java/com/algoforge/repository/`:
- **Locking Repositories (`9`):** `29` `@Lock(LockModeType.PESSIMISTIC_WRITE)` queries + `1` native `FOR UPDATE SKIP LOCKED` query.
- **Paginated Repositories (`58`):** `149` `Pageable` method signatures (`47` `Page<T>`, `99` `Slice<T>`, `3` `@Lock` bounded `List<T>`) — `0` missing `ORDER BY`, `0` missing `id` tie-breaker; `50` `@Deprecated(since = "16.4.1.2")` high-volume unpaged methods.
- **Fixed-Cardinality / Reconciliation Unpaged Repositories (`36`):** Explicit boundedness or mandatory full-set financial/risk evaluation verified.
- **Mutating Repository Queries (`@Modifying`):** `0` across all `94` interfaces.

| # | Repository | Entity / Table | `@Lock` / `SKIP LOCKED` | `Pageable` (`Page` / `Slice` / Locked `List`) | `@Deprecated` `List` | Remaining Unpaged `List` Context | Phase 16.4.1.6 Disposition |
|---:|---|---|---:|---|---:|---|---|
| 1 | `AssetAllocationRepository` | `asset_allocations` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (portfolio/instrument allocation set) | Fixed-cardinality / sizing set |
| 2 | `AuditLogRepository` | `audit_logs` | 0 | 5 (`3P/2S/0L` incl. keyset) | 3 | `4` (3 dep + `correlationId`) | Hardened (`F-02`) |
| 3 | `BacktestConfigurationRepository` | `backtest_configurations` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`exchangeContractSpec`) | `1:1` per run / config lookup |
| 4 | `BacktestEquitySnapshotRepository` | `backtest_equity_snapshots` | 0 | 2 (`0P/2S/0L` incl. keyset) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 5 | `BacktestMetricsRepository` | `backtest_metrics` | 0 | 0 (`0P/0S/0L`) | 0 | `0` (`Optional` unique `1:1`) | Unique-key only |
| 6 | `BacktestRunRepository` | `backtest_runs` | 0 | 2 (`2P/0S/0L`) | 0 | `2` (legacy compat reads) | Hardened (`F-02`) |
| 7 | `BacktestTradeRepository` | `backtest_trades` | 0 | 2 (`1P/1S/0L` incl. keyset) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 8 | `ConfigurationChangeLogRepository` | `configuration_change_logs` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (legacy compat reads) | Hardened (`F-02`) |
| 9 | `DailyPnlRepository` | `daily_pnl` | 0 | 2 (`1P/1S/0L`) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 10 | `EmergencyStopEventRepository` | `emergency_stop_events` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (active halt & portfolio check) | Hardened (`F-02`) |
| 11 | `EncryptedApiCredentialRepository` | `encrypted_api_credentials` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`exchangeAccountId` active keys) | Fixed small set (`1–5` keys/acct) |
| 12 | `ExchangeAccountRepository` | `exchange_accounts` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (by user/status or exchange) | Fixed small per-user set |
| 13 | `ExchangeConnectionEventRepository` | `exchange_connection_events` | 0 | 3 (`0P/3S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 14 | `ExchangeContractSpecRepository` | `exchange_contract_specs` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (active contract specs) | Fixed small venue/instrument set |
| 15 | `ExchangeOrderMappingRepository` | `exchange_order_mappings` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`exchangeOrderId`) | `1:1` order mapping |
| 16 | `ExchangeRepository` | `exchanges` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByIsActiveTrue`) | Curated static venue table |
| 17 | `ExecutionEventRepository` | `execution_events` | 0 | 3 (`1P/2S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 18 | `ExposureSnapshotRepository` | `exposure_snapshots` | 0 | 3 (`0P/3S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 19 | `FeeRecordRepository` | `fee_records` | 0 | 4 (`1P/3S/0L` incl. keyset) | 1 | `3` (1 dep + by `orderId`/`paperOrderId`) | Hardened (`F-02`) |
| 20 | `FundingRateRecordRepository` | `funding_rate_records` | 0 | 3 (`0P/3S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 21 | `FundingRecordRepository` | `funding_records` | 0 | 4 (`1P/3S/0L` incl. keyset) | 1 | `3` (1 dep + by position) | Hardened (`F-02`) |
| 22 | `HistoricalCandleRepository` | `historical_candles` | 0 | 4 (`0P/4S/0L` incl. fwd/bwd keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 23 | `HistoricalDataJobRepository` | `historical_data_jobs` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (status/instrument legacy) | Hardened (`F-02`) |
| 24 | `InstrumentMetadataRepository` | `instrument_metadata` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`correlationGroup`) | `1:1` instrument catalog |
| 25 | `InstrumentRepository` | `instruments` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByIsSupportedTrueOrderBySymbolAsc`) | Curated supported catalog |
| 26 | `InstrumentRiskLimitRepository` | `instrument_risk_limits` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByInstrument_Id`) | Mandatory full pre-trade risk check |
| 27 | `LeverageHistoryRepository` | `leverage_history` | 0 | 5 (`0P/5S/0L` incl. keyset) | 2 | `4` (2 dep + position links) | Hardened (`F-02`) |
| 28 | `MarginSnapshotRepository` | `margin_snapshots` | 0 | 2 (`0P/2S/0L` incl. keyset) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 29 | `MarketDataSourceRepository` | `market_data_sources` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByIsActiveTrueOrderByPriorityAsc`) | Fixed small provider table |
| 30 | `MonthlyPnlRepository` | `monthly_pnl` | 0 | 1 (`1P/0S/0L`) | 0 | `1` (full monthly summary) | Hardened (`F-02`) |
| 31 | `NotificationDeliveryAttemptRepository` | `notification_delivery_attempts` | 0 | 2 (`0P/2S/0L`) | 1 | `2` (1 dep + by `notificationId`/`status`) | Hardened (`F-02`) |
| 32 | `NotificationPreferenceRepository` | `notification_preferences` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByUser_Id`) | Fixed per-user source matrix |
| 33 | `NotificationRepository` | `notifications` | 0 | 3 (`2P/1S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 34 | `NotificationTemplateRepository` | `notification_templates` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (by category & active) | Static finite template registry |
| 35 | `OrderFillRepository` | `order_fills` | 0 | 1 (`0P/1S/0L`) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 36 | `OrderReconciliationRecordRepository` | `order_reconciliation_records` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (active recon & by `orderId`) | Hardened (`F-02`) |
| 37 | `OrderRepository` | `orders` | **5** (`@Lock`) | 4 (`1P/2S/1L` locked `Pageable`) | 1 | `4` (1 dep + `findByStatusForUpdate` + `correlationId`) | **Hardened (`F-01`, `F-02`)** |
| 38 | `OutboxEventRepository` | `outbox_events` | **2** (`@Lock`) + **1** `SKIP LOCKED` | 3 (`1P/2S/0L` incl. keyset) | 1 | `3` (1 dep + `claimPendingBatchForUpdateSkipLocked` + `correlationId`) | **Hardened (`F-01`, `F-02`, `F-10`)** |
| 39 | `OutOfSampleResultRepository` | `out_of_sample_results` | 0 | 2 (`0P/2S/0L`) | 0 | `2` (per-walk-forward / run folds) | Hardened (`F-02`) |
| 40 | `PaperDailyPnlRepository` | `paper_daily_pnl` | 0 | 2 (`1P/1S/0L`) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 41 | `PaperOrderFillRepository` | `paper_order_fills` | 0 | 1 (`0P/1S/0L`) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 42 | `PaperOrderRepository` | `paper_orders` | **4** (`@Lock`) | 2 (`1P/1S/0L`) | 1 | `2` (1 dep + `correlationId`) | **Hardened (`F-01`, `F-02`)** |
| 43 | `PaperPortfolioSnapshotRepository` | `paper_portfolio_snapshots` | 0 | 3 (`0P/3S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 44 | `PaperPositionRepository` | `paper_positions` | **3** (`@Lock`) | 3 (`1P/1S/1L` locked `Pageable`) | 0 | `3` (locked + active + session readers) | **Hardened (`F-01`, `F-02`)** |
| 45 | `PaperTradingSessionRepository` | `paper_trading_sessions` | 0 | 3 (`2P/1S/0L`) | 0 | `3` (status/portfolio/user readers) | Hardened (`F-02`) |
| 46 | `PaperTransactionRepository` | `paper_transactions` | **3** (`@Lock`) | 3 (`1P/2S/0L` incl. keyset) | 2 | `3` (2 dep + `findAllByIdInForUpdateOrderByIdAsc`) | **Hardened (`F-01`, `F-02`)** |
| 47 | `PermissionRepository` | `permissions` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByCategory`) | Static RBAC table (`<100` rows) |
| 48 | `PortfolioBalanceRepository` | `portfolio_balances` | **3** (`@Lock`) | 0 (`0P/0S/0L`) | 0 | `2` (by portfolio + `findByPortfolioIdForUpdateOrderByCurrencyAsc`) | **Hardened (`F-01`; small per-portfolio currency set)** |
| 49 | `PortfolioRepository` | `portfolios` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (per-user/exchange account) | Small per-user portfolio set (`1–10`) |
| 50 | `PortfolioRiskLimitRepository` | `portfolio_risk_limits` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByPortfolio_Id`) | Mandatory full pre-trade risk check |
| 51 | `PortfolioSnapshotRepository` | `portfolio_snapshots` | 0 | 2 (`0P/2S/0L` incl. keyset) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 52 | `PortfolioTransactionRepository` | `portfolio_transactions` | **3** (`@Lock`) | 3 (`1P/2S/0L` incl. keyset + chunked P&L) | 1 | `3` (1 dep + `findAllByIdInForUpdateOrderByIdAsc` + full P&L recon) | **Hardened (`F-01`, `F-02`; full recon preserved)** |
| 53 | `PositionEventRepository` | `position_events` | 0 | 3 (`0P/3S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 54 | `PositionRepository` | `positions` | **3** (`@Lock`) | 3 (`1P/1S/1L` locked `Pageable`) | 0 | `3` (locked + active + portfolio status) | **Hardened (`F-01`, `F-02`)** |
| 55 | `ProtectiveStopRepository` | `protective_stops` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (by `positionId`/status & stop order) | Small per-position active safety set |
| 56 | `RealizedPnlRecordRepository` | `realized_pnl_records` | 0 | 4 (`1P/3S/0L` incl. keyset) | 1 | `3` (1 dep + position/paperPosition links) | Hardened (`F-02`) |
| 57 | `RecoveryCodeRepository` | `recovery_codes` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (unused per user / by 2FA cred) | Fixed per-user 2FA codes (`~8–12`) |
| 58 | `RefreshTokenRepository` | `refresh_tokens` | 0 | 2 (`0P/2S/0L`) | 0 | `3` (revocation family/session/active lists) | Hardened (`F-02`) |
| 59 | `ResearchExperimentRepository` | `research_experiments` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (user/version legacy) | Hardened (`F-02`) |
| 60 | `RiskConfigurationRepository` | `risk_configurations` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (by profile/active & user) | Small versioned profile config set |
| 61 | `RiskEventRepository` | `risk_events` | 0 | 4 (`2P/2S/0L` incl. keyset) | 1 | `3` (1 dep + unresolved severity & cfg) | Hardened (`F-02`) |
| 62 | `RiskProfileRepository` | `risk_profiles` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByUser_IdAndTradingMode`) | Small per-user profile list (`1–5`) |
| 63 | `RiskViolationRepository` | `risk_violations` | 0 | 2 (`0P/2S/0L`) | 1 | `3` (1 dep + by `riskEventId`) | Hardened (`F-02`) |
| 64 | `RolePermissionRepository` | `role_permissions` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (`idRoleId` / `idPermissionId`) | Static RBAC join table |
| 65 | `RoleRepository` | `roles` | 0 | 0 (`0P/0S/0L`) | 0 | `0` (`Optional` unique only) | Unique-key only |
| 66 | `SecurityEventRepository` | `security_events` | 0 | 3 (`2P/1S/0L` incl. keyset) | 2 | `2` (2 dep) | Hardened (`F-02`) |
| 67 | `ServiceHealthEventRepository` | `service_health_events` | 0 | 2 (`0P/2S/0L` incl. keyset) | 1 | `1` (1 dep) | Hardened (`F-02`) |
| 68 | `SignalRepository` | `signals` | 0 | 3 (`1P/2S/0L` incl. keyset) | 1 | `2` (1 dep + `correlationId`) | Hardened (`F-02`) |
| 69 | `StrategyDeploymentAuditRepository` | `strategy_deployment_audit` | 0 | 3 (`1P/2S/0L`) | 0 | `3` (version/record/actor readers) | Hardened (`F-02`) |
| 70 | `StrategyDeploymentRecordRepository` | `strategy_deployment_records` | 0 | 3 (`1P/2S/0L`) | 0 | `3` (mode/version/acct readers) | Hardened (`F-02`) |
| 71 | `StrategyIndicatorRepository` | `strategy_indicators` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByStrategyTimeframe_Id`) | Complete DSL indicator compilation set |
| 72 | `StrategyInstrumentRepository` | `strategy_instruments` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByInstrument_IdAndStrategyVersion_Id`) | Bounded version universe |
| 73 | `StrategyLifecycleEventRepository` | `strategy_lifecycle_events` | 0 | 1 (`1P/0S/0L`) | 0 | `1` (version lifecycle list) | Hardened (`F-02`) |
| 74 | `StrategyParameterRepository` | `strategy_parameters` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByStrategyVersion_Id`) | Complete DSL parameter set |
| 75 | `StrategyRepository` | `strategies` | 0 | 1 (`1P/0S/0L`) | 0 | `1` (owner active list) | Hardened (`F-02`) |
| 76 | `StrategyRiskLimitRepository` | `strategy_risk_limits` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByStrategyVersion_Id`) | Mandatory full pre-trade risk check |
| 77 | `StrategyTimeframeRepository` | `strategy_timeframes` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`findByStrategyVersion_Id`) | Small fixed timeframe set (`1–7`) |
| 78 | `StrategyVersionRepository` | `strategy_versions` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (state/sha256 readers) | Hardened (`F-02`) |
| 79 | `SystemEventRepository` | `system_events` | 0 | 3 (`0P/3S/0L` incl. keyset) | 1 | `2` (1 dep + `correlationId`) | Hardened (`F-02`) |
| 80 | `TradeTransactionRepository` | `trade_transactions` | **3** (`@Lock`) | 3 (`1P/2S/0L` incl. keyset) | 1 | `3` (1 dep + `findAllByIdInForUpdateOrderByIdAsc` + position/category) | **Hardened (`F-01`, `F-02`)** |
| 81 | `TradingFeeScheduleRepository` | `trading_fee_schedules` | 0 | 0 (`0P/0S/0L`) | 0 | `3` (active exchange/instrument schedules) | Mandatory full fee schedule match |
| 82 | `TradingSessionRepository` | `trading_sessions` | 0 | 2 (`1P/1S/0L`) | 0 | `2` (account/status & portfolio readers) | Hardened (`F-02`) |
| 83 | `TwoFactorCredentialRepository` | `two_factor_credentials` | 0 | 0 (`0P/0S/0L`) | 0 | `0` (`Optional` unique `1:1`) | Unique-key only |
| 84 | `UnrealizedPnlSnapshotRepository` | `unrealized_pnl_snapshots` | 0 | 4 (`0P/4S/0L` incl. keyset) | 3 | `3` (3 dep) | Hardened (`F-02`) |
| 85 | `UserRepository` | `users` | 0 | 1 (`1P/0S/0L`) | 0 | `1` (`findByAccountStatus`) | Hardened (`F-02`) |
| 86 | `UserRoleRepository` | `user_roles` | 0 | 0 (`0P/0S/0L`) | 0 | `3` (`idUserId` / `idRoleId` / `grantedBy`) | Internal RBAC join (`1–5`/user) |
| 87 | `UserSessionRepository` | `user_sessions` | 0 | 1 (`0P/1S/0L`) | 0 | `1` (active non-revoked sessions) | Hardened (`F-02`) |
| 88 | `ValidationApprovalRepository` | `validation_approvals` | 0 | 3 (`2P/1S/0L`) | 0 | `3` (version/run/approver readers) | Hardened (`F-02`) |
| 89 | `ValidationCheckRepository` | `validation_checks` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`validationRunId` + outcome) | Fixed finite checklist (`5–20`/run) |
| 90 | `ValidationEvidenceRepository` | `validation_evidence` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (`validationRunId` / `checkId`) | Bounded run/check evidence set |
| 91 | `ValidationFailureRepository` | `validation_failures` | 0 | 0 (`0P/0S/0L`) | 0 | `2` (`validationRunId` / `checkId`) | Bounded run/check failures set |
| 92 | `ValidationResultRepository` | `validation_results` | 0 | 0 (`0P/0S/0L`) | 0 | `1` (`strategyVersionId` + eligible) | `1:1` per validation run |
| 93 | `ValidationRunRepository` | `validation_runs` | 0 | 3 (`2P/1S/0L`) | 0 | `3` (version/backtest/user readers) | Hardened (`F-02`) |
| 94 | `WalkForwardRunRepository` | `walk_forward_runs` | 0 | 1 (`1P/0S/0L`) | 0 | `1` (version WF runs) | Hardened (`F-02`) |
