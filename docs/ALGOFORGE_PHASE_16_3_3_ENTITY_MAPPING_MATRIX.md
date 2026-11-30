# ALGOFORGE — PHASE 16.3.3
# ENTITY-TO-SCHEMA MAPPING MATRIX (ALL 94 TABLES, V1–V10)

**Source of Truth Verified:** `backend/src/main/resources/db/migration/V1`–`V10`, live `127.0.0.1:3306/algoforge_dev` (`MySQL 8.0.46` `information_schema`), and `backend/src/main/java/com/algoforge/entity/*.java`.  
**Summary Result:** `94 / 94` tables mapped (**94 PASS**, `0` FAIL, `0` NEEDS REVIEW at Hibernate column/type validation level; behavioral/query-layer advisories tracked in [ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/docs/ALGOFORGE_PHASE_16_3_3_REMEDIATION_REGISTER.md)).

| # | Ver | Table Name | Entity Class | Repository Interface | PK / UUID Type | FKs | Opt. Lock (`@Version`) | Audit / Immutability Notes | Status |
|---|---|---|---|---|---|---|---|---|---|
| 1 | V1 | `users` | `UserEntity` | `UserRepository` | `Long` / `UUID` | 0 | No | Scalar `toString`; no passwordHash leak | PASS |
| 2 | V1 | `roles` | `RoleEntity` | `RoleRepository` | `Long` / `UUID` | 0 | No | Unique `role_code` | PASS |
| 3 | V1 | `permissions` | `PermissionEntity` | `PermissionRepository` | `Long` / `UUID` | 0 | No | Unique `perm_code` | PASS |
| 4 | V1 | `user_roles` | `UserRoleEntity` | `UserRoleRepository` | `@EmbeddedId UserRoleId` | 3 | No | `@MapsId` user/role + `grantedBy` lazy | PASS |
| 5 | V1 | `role_permissions` | `RolePermissionEntity` | `RolePermissionRepository` | `@EmbeddedId RolePermissionId` | 2 | No | `@MapsId` role/permission lazy | PASS |
| 6 | V1 | `user_sessions` | `UserSessionEntity` | `UserSessionRepository` | `Long` / `UUID` | 1 | No | Unique `session_jti`, `CHAR(64)` UA hash | PASS |
| 7 | V1 | `refresh_tokens` | `RefreshTokenEntity` | `RefreshTokenRepository` | `Long` / nullable `UUID` | 3 | No | Unique `CHAR(64)` `token_hash`; self-FK `replaced_by_id` | PASS |
| 8 | V1 | `two_factor_credentials` | `TwoFactorCredentialEntity` | `TwoFactorCredentialRepository` | `Long` / `UUID` | 1 | No | `VARBINARY` ciphertext/DEK/IV/tag; scalar `toString` | PASS |
| 9 | V1 | `recovery_codes` | `RecoveryCodeEntity` | `RecoveryCodeRepository` | `Long` / — | 2 | No | Hashed codes only; scalar `toString` | PASS |
| 10 | V2 | `exchanges` | `ExchangeEntity` | `ExchangeRepository` | `Long` / `UUID` | 0 | No | Unique `exchange_code` | PASS |
| 11 | V2 | `instruments` | `InstrumentEntity` | `InstrumentRepository` | `Long` / `UUID` | 0 | No | `AssetClass` enum; `isActive` flag | PASS |
| 12 | V2 | `market_data_sources` | `MarketDataSourceEntity` | `MarketDataSourceRepository` | `Long` / `UUID` | 0 | No | `TINYINT UNSIGNED` `priority` (`Byte`) | PASS |
| 13 | V2 | `exchange_contract_specs` | `ExchangeContractSpecEntity` | `ExchangeContractSpecRepository` | `Long` / `UUID` | 2 | No | `DECIMAL(28,12)`/`(10,4)`; Phase 17 `specVerified` default `FALSE` | PASS |
| 14 | V2 | `instrument_metadata` | `InstrumentMetadataEntity` | `InstrumentMetadataRepository` | `Long` / — | 1 | No | `DECIMAL(24,8)` & `TINYINT UNSIGNED` decimals | PASS |
| 15 | V2 | `trading_fee_schedules` | `TradingFeeScheduleEntity` | `TradingFeeScheduleRepository` | `Long` / `UUID` | 2 | No | `DECIMAL(10,6)` maker/taker fee rates | PASS |
| 16 | V2 | `funding_rate_records` | `FundingRateRecordEntity` | `FundingRateRecordRepository` | `Long` / — | 3 | No | `DECIMAL(12,8)` funding rate; `TINYINT` interval | PASS |
| 17 | V2 | `exchange_accounts` | `ExchangeAccountEntity` | `ExchangeAccountRepository` | `Long` / `UUID` | 2 | No | `EnvironmentMode` (`DEMO`/`LIVE`) immutable | PASS |
| 18 | V2 | `encrypted_api_credentials` | `EncryptedApiCredentialEntity` | `EncryptedApiCredentialRepository` | `Long` / `UUID` | 1 | No | Envelope encryption fields; scalar `toString` (`apiKeyLast4` only) | PASS |
| 19 | V3 | `strategies` | `StrategyEntity` | `StrategyRepository` | `Long` / `UUID` | 1 | No | `TEXT` description; unique `(owner_user_id, slug)` | PASS |
| 20 | V3 | `strategy_versions` | `StrategyVersionEntity` | `StrategyVersionRepository` | `Long` / `UUID` | 3 | No | `JSON` DSL, `CHAR(64)` SHA-256, `V11` + JPA immutability guards | PASS |
| 21 | V3 | `strategy_parameters` | `StrategyParameterEntity` | `StrategyParameterRepository` | `Long` / — | 1 | No | `V11` immutability triggers when parent locked | PASS |
| 22 | V3 | `strategy_instruments` | `StrategyInstrumentEntity` | `StrategyInstrumentRepository` | `Long` / — | 2 | No | `DECIMAL(10,4)` weights; `V11` immutability triggers | PASS |
| 23 | V3 | `strategy_timeframes` | `StrategyTimeframeEntity` | `StrategyTimeframeRepository` | `Long` / — | 1 | No | `StrategyTimeframeConverter` (`1m`..`1d`); `V11` triggers | PASS |
| 24 | V3 | `strategy_indicators` | `StrategyIndicatorEntity` | `StrategyIndicatorRepository` | `Long` / — | 2 | No | `JSON` params; `V11` immutability triggers | PASS |
| 25 | V3 | `strategy_lifecycle_events` | `StrategyLifecycleEventEntity` | `StrategyLifecycleEventRepository` | `Long` / `UUID` | 2 | No | Immutable (`updatable = false`) lifecycle transitions | PASS |
| 26 | V3 | `strategy_deployment_records` | `StrategyDeploymentRecordEntity` | `StrategyDeploymentRecordRepository` | `Long` / `UUID` | 4 | No | Explicit human approval gate for `LIVE` target | PASS |
| 27 | V4 | `research_experiments` | `ResearchExperimentEntity` | `ResearchExperimentRepository` | `Long` / `UUID` | 4 | No | `JSON` feature/result payloads; nullable `strategy_version_id` | PASS |
| 28 | V4 | `historical_data_jobs` | `HistoricalDataJobEntity` | `HistoricalDataJobRepository` | `Long` / `UUID` | 4 | No | `StrategyTimeframeConverter`; `CHAR(64)` `parquet_sha256` | PASS |
| 29 | V4 | `historical_candles` | `HistoricalCandleEntity` | `HistoricalCandleRepository` | `Long` / — | 4 | No | `DECIMAL(24,8)` OHLC, `DECIMAL(28,12)` volume, `CandleQualityFlag` | PASS |
| 30 | V4 | `backtest_runs` | `BacktestRunEntity` | `BacktestRunRepository` | `Long` / `UUID` | 3 | No | Unique `correlation_id`; `BacktestStatus` | PASS |
| 31 | V4 | `backtest_configurations` | `BacktestConfigurationEntity` | `BacktestConfigurationRepository` | `Long` / — | 2 | No | Frozen snapshot (`updatable = false`); `DECIMAL(24,8)`/`(12,6)`/`(10,4)` | PASS |
| 32 | V4 | `backtest_metrics` | `BacktestMetricsEntity` | `BacktestMetricsRepository` | `Long` / — | 1 | No | `@OneToOne` `backtest_run_id`; `DECIMAL(24,8)`/`(10,4)` | PASS |
| 33 | V4 | `backtest_trades` | `BacktestTradeEntity` | `BacktestTradeRepository` | `Long` / — | 2 | No | Immutable trades (`updatable = false`); `DECIMAL(28,12)`/`(24,8)` | PASS |
| 34 | V4 | `backtest_equity_snapshots` | `BacktestEquitySnapshotEntity` | `BacktestEquitySnapshotRepository` | `Long` / — | 1 | No | Immutable equity points (`updatable = false`); `DECIMAL(24,8)`/`(10,4)` | PASS |
| 35 | V4 | `walk_forward_runs` | `WalkForwardRunEntity` | `WalkForwardRunRepository` | `Long` / `UUID` | 2 | No | `SMALLINT UNSIGNED` (`Short`); `DECIMAL(10,4)` stability score | PASS |
| 36 | V4 | `out_of_sample_results` | `OutOfSampleResultEntity` | `OutOfSampleResultRepository` | `Long` / — | 2 | No | Immutable OOS folds (`updatable = false`); `DECIMAL(24,8)`/`(10,4)` | PASS |
| 37 | V5 | `validation_runs` | `ValidationRunEntity` | `ValidationRunRepository` | `Long` / `UUID` | 3 | No | `ValidationStage` (`updatable = false`), default `INCOMPLETE` | PASS |
| 38 | V5 | `validation_checks` | `ValidationCheckEntity` | `ValidationCheckRepository` | `Long` / — | 1 | No | Unique `(validation_run_id, check_code)` | PASS |
| 39 | V5 | `validation_results` | `ValidationResultEntity` | `ValidationResultRepository` | `Long` / — | 2 | No | `@OneToOne` run; defaults `60`d/`50`t/`1.5000`/`8.0000`/`eligible=false` | PASS |
| 40 | V5 | `validation_evidence` | `ValidationEvidenceEntity` | `ValidationEvidenceRepository` | `Long` / — | 2 | No | Immutable (`updatable = false`), `JSON` + `CHAR(64)` | PASS |
| 41 | V5 | `validation_approvals` | `ValidationApprovalEntity` | `ValidationApprovalRepository` | `Long` / `UUID` | 3 | No | Immutable (`updatable = false`), `two_factor_verified` | PASS |
| 42 | V5 | `validation_failures` | `ValidationFailureEntity` | `ValidationFailureRepository` | `Long` / — | 2 | No | Immutable (`updatable = false`), `BLOCKER`/`WARNING` | PASS |
| 43 | V6 | `portfolios` | `PortfolioEntity` | `PortfolioRepository` | `Long` / `UUID` | 2 | No | `AccountScope` (`PAPER`/`LIVE`) immutable; paper/live isolation | PASS |
| 44 | V6 | `portfolio_balances` | `PortfolioBalanceEntity` | `PortfolioBalanceRepository` | `Long` / — | 1 | **Yes** | `DECIMAL(24,8)` balances; `@Version Long` | PASS |
| 45 | V6 | `portfolio_transactions` | `PortfolioTransactionEntity` | `PortfolioTransactionRepository` | `Long` / `UUID` | 2 | No | Append-only (`updatable = false` + `V11` triggers); `DECIMAL(24,10)` FX; Option A reversal | PASS |
| 46 | V6 | `portfolio_snapshots` | `PortfolioSnapshotEntity` | `PortfolioSnapshotRepository` | `Long` / — | 1 | No | Immutable (`updatable = false`), `JSON` FX snapshot | PASS |
| 47 | V6 | `asset_allocations` | `AssetAllocationEntity` | `AssetAllocationRepository` | `Long` / — | 2 | No | `DECIMAL(10,4)` weights, `DECIMAL(24,8)` capital | PASS |
| 48 | V6 | `daily_pnl` | `DailyPnlEntity` | `DailyPnlRepository` | `Long` / — | 1 | No | `LocalDate` `pnl_date`; `DECIMAL(24,8)` P&L/flows | PASS |
| 49 | V6 | `monthly_pnl` | `MonthlyPnlEntity` | `MonthlyPnlRepository` | `Long` / — | 1 | No | `Short` year, `Byte` month (`1..12`), `DECIMAL(24,8)` | PASS |
| 50 | V6 | `risk_profiles` | `RiskProfileEntity` | `RiskProfileRepository` | `Long` / `UUID` | 1 | No | `TradingMode` (`PAPER`/`LIVE`) immutable | PASS |
| 51 | V6 | `risk_configurations` | `RiskConfigurationEntity` | `RiskConfigurationRepository` | `Long` / `UUID` | 2 | **Yes** | `Asia/Kolkata` + `LocalTime.MIDNIGHT`; `DECIMAL(10,4)` | PASS |
| 52 | V6 | `portfolio_risk_limits` | `PortfolioRiskLimitEntity` | `PortfolioRiskLimitRepository` | `Long` / — | 2 | No | Distinct from strategy limits; `DECIMAL(10,4)` | PASS |
| 53 | V6 | `strategy_risk_limits` | `StrategyRiskLimitEntity` | `StrategyRiskLimitRepository` | `Long` / — | 2 | No | `DECIMAL(10,4)` caps; `90s` default cooldown | PASS |
| 54 | V6 | `instrument_risk_limits` | `InstrumentRiskLimitEntity` | `InstrumentRiskLimitRepository` | `Long` / — | 2 | No | `DECIMAL(10,4)` limits + `DECIMAL(12,6)` slippage cap | PASS |
| 55 | V7 | `signals` | `SignalEntity` | `SignalRepository` | `Long` / `UUID` | 3 | No | Unique `idempotency_key`; `DECIMAL(24,8)` prices | PASS |
| 56 | V7 | `paper_trading_sessions` | `PaperTradingSessionEntity` | `PaperTradingSessionRepository` | `Long` / `UUID` | 4 | No | `DECIMAL(10,4)` leverage/risk; `PAPER` portfolio link | PASS |
| 57 | V7 | `paper_positions` | `PaperPositionEntity` | `PaperPositionRepository` | `Long` / `UUID` | 4 | **Yes** | `DECIMAL(28,12)` qty, `DECIMAL(24,8)` prices/PnL, `@Version` | PASS |
| 58 | V7 | `paper_orders` | `PaperOrderEntity` | `PaperOrderRepository` | `Long` / `UUID` | 4 | **Yes** | Unique `client_order_id`/`idempotency_key`, `@Version` | PASS |
| 59 | V7 | `paper_order_fills` | `PaperOrderFillEntity` | `PaperOrderFillRepository` | `Long` / `UUID` | 1 | No | Immutable (`updatable = false`); `DECIMAL(12,6)` slippage | PASS |
| 60 | V7 | `paper_transactions` | `PaperTransactionEntity` | `PaperTransactionRepository` | `Long` / `UUID` | 5 | No | Append-only (`updatable = false` + `V11` triggers); Option A reversal | PASS |
| 61 | V7 | `paper_portfolio_snapshots` | `PaperPortfolioSnapshotEntity` | `PaperPortfolioSnapshotRepository` | `Long` / — | 2 | No | Immutable (`updatable = false`), `DECIMAL(24,8)` | PASS |
| 62 | V7 | `paper_daily_pnl` | `PaperDailyPnlEntity` | `PaperDailyPnlRepository` | `Long` / — | 1 | No | `LocalDate`, `DECIMAL(24,8)` realized/unrealized/fees/funding | PASS |
| 63 | V8 | `trading_sessions` | `TradingSessionEntity` | `TradingSessionRepository` | `Long` / `UUID` | 6 | No | Default `READY`; deployment record FK | PASS |
| 64 | V8 | `positions` | `PositionEntity` | `PositionRepository` | `Long` / `UUID` | 6 | **Yes** | `RECONCILING` status supported; `DECIMAL(28,12)`/`(24,8)`, `@Version` | PASS |
| 65 | V8 | `orders` | `OrderEntity` | `OrderRepository` | `Long` / `UUID` | 7 | **Yes** | All 9 statuses incl. `UNKNOWN` + `reconciliation_required`, `@Version` | PASS |
| 66 | V8 | `order_fills` | `OrderFillEntity` | `OrderFillRepository` | `Long` / `UUID` | 2 | No | Immutable (`updatable = false`), `CHAR(64)` hash, `DECIMAL(12,6)` | PASS |
| 67 | V8 | `position_events` | `PositionEventEntity` | `PositionEventRepository` | `Long` / `UUID` | 3 | No | Immutable (`updatable = false`), `DECIMAL(28,12)` `qty_delta` | PASS |
| 68 | V8 | `trade_transactions` | `TradeTransactionEntity` | `TradeTransactionRepository` | `Long` / `UUID` | 6 | No | Append-only (`updatable = false` + `V11` triggers); Option A reversal | PASS |
| 69 | V8 | `execution_events` | `ExecutionEventEntity` | `ExecutionEventRepository` | `Long` / `UUID` | 2 | No | Immutable (`updatable = false`) order transitions | PASS |
| 70 | V8 | `order_reconciliation_records` | `OrderReconciliationRecordEntity` | `OrderReconciliationRecordRepository` | `Long` / `UUID` | 3 | No | `JSON` `exchange_query_payload`; resolution workflow fields | PASS |
| 71 | V8 | `exchange_order_mappings` | `ExchangeOrderMappingEntity` | `ExchangeOrderMappingRepository` | `Long` / — | 2 | No | `@OneToOne` `order_id`; unique `(acct, exchange_order_id)` | PASS |
| 72 | V8 | `protective_stops` | `ProtectiveStopEntity` | `ProtectiveStopRepository` | `Long` / `UUID` | 2 | No | `reduceOnly = TRUE` default; `DECIMAL(24,8)`/`(28,12)` | PASS |
| 73 | V9 | `realized_pnl_records` | `RealizedPnlRecordEntity` | `RealizedPnlRecordRepository` | `Long` / `UUID` | 4 | No | Immutable (`updatable = false`); live/paper position XOR | PASS |
| 74 | V9 | `unrealized_pnl_snapshots` | `UnrealizedPnlSnapshotEntity` | `UnrealizedPnlSnapshotRepository` | `Long` / — | 4 | No | Immutable (`updatable = false`); `DECIMAL(24,8)` | PASS |
| 75 | V9 | `fee_records` | `FeeRecordEntity` | `FeeRecordRepository` | `Long` / `UUID` | 5 | No | Immutable (`updatable = false`); unique `idempotency_key` | PASS |
| 76 | V9 | `funding_records` | `FundingRecordEntity` | `FundingRecordRepository` | `Long` / `UUID` | 5 | No | Immutable (`updatable = false`); `DECIMAL(12,8)` `applied_rate` | PASS |
| 77 | V9 | `risk_events` | `RiskEventEntity` | `RiskEventRepository` | `Long` / `UUID` | 6 | No | Immutable core event + mutable ack/resolved fields | PASS |
| 78 | V9 | `risk_violations` | `RiskViolationEntity` | `RiskViolationRepository` | `Long` / — | 3 | No | Immutable (`updatable = false`) rule breach breakdown | PASS |
| 79 | V9 | `emergency_stop_events` | `EmergencyStopEventEntity` | `EmergencyStopEventRepository` | `Long` / `UUID` | 4 | No | Immutable trigger + mutable `isActive`/`resetByUser`/`resetAtUtc` | PASS |
| 80 | V9 | `margin_snapshots` | `MarginSnapshotEntity` | `MarginSnapshotRepository` | `Long` / — | 1 | No | Immutable (`updatable = false`); `DECIMAL(24,8)`/`(10,4)` | PASS |
| 81 | V9 | `exposure_snapshots` | `ExposureSnapshotEntity` | `ExposureSnapshotRepository` | `Long` / — | 2 | No | Immutable (`updatable = false`); `DECIMAL(24,8)`/`(10,4)` | PASS |
| 82 | V9 | `leverage_history` | `LeverageHistoryEntity` | `LeverageHistoryRepository` | `Long` / — | 4 | No | Immutable (`updatable = false`); `DECIMAL(10,4)` | PASS |
| 83 | V10 | `notification_templates` | `NotificationTemplateEntity` | `NotificationTemplateRepository` | `Long` / `UUID` | 0 | No | Unique `template_code`; `NotificationCategory` | PASS |
| 84 | V10 | `notifications` | `NotificationEntity` | `NotificationRepository` | `Long` / `UUID` | 5 | No | In-app `TEXT` + `JSON`; mutable `isRead`/`readAt`/`deletedAt` | PASS |
| 85 | V10 | `notification_preferences` | `NotificationPreferenceEntity` | `NotificationPreferenceRepository` | `Long` / — | 1 | No | `WEBSOCKET` + `IN_APP_POLL` scope; unique `(user_id, event_source)` | PASS |
| 86 | V10 | `notification_delivery_attempts` | `NotificationDeliveryAttemptEntity` | `NotificationDeliveryAttemptRepository` | `Long` / — | 2 | No | Strictly `WEBSOCKET` / `IN_APP_POLL`; `Byte` `attemptNumber` | PASS |
| 87 | V10 | `audit_logs` | `AuditLogEntity` | `AuditLogRepository` | `Long` / `UUID` | 1 | No | Append-only (`updatable = false` + `V11` triggers); `JSON` states | PASS |
| 88 | V10 | `security_events` | `SecurityEventEntity` | `SecurityEventRepository` | `Long` / `UUID` | 2 | No | Immutable (`updatable = false`), `SecurityEventOutcome` | PASS |
| 89 | V10 | `system_events` | `SystemEventEntity` | `SystemEventRepository` | `Long` / — | 0 | No | Immutable (`updatable = false`), `JSON` payload | PASS |
| 90 | V10 | `service_health_events` | `ServiceHealthEventEntity` | `ServiceHealthEventRepository` | `Long` / — | 0 | No | Immutable (`updatable = false`), `Integer` latencyMs | PASS |
| 91 | V10 | `configuration_change_logs` | `ConfigurationChangeLogEntity` | `ConfigurationChangeLogRepository` | `Long` / `UUID` | 1 | No | Immutable (`updatable = false`), `previous_json`/`new_json` | PASS |
| 92 | V10 | `strategy_deployment_audit` | `StrategyDeploymentAuditEntity` | `StrategyDeploymentAuditRepository` | `Long` / `UUID` | 3 | No | Immutable (`updatable = false`), `two_factor_verified` | PASS |
| 93 | V10 | `exchange_connection_events` | `ExchangeConnectionEventEntity` | `ExchangeConnectionEventRepository` | `Long` / — | 2 | No | Immutable (`updatable = false`), 5-state `ExchangeChannelConnectionState` | PASS |
| 94 | V10 | `outbox_events` | `OutboxEventEntity` | `OutboxEventRepository` | `Long` / — | 0 | No | Unique `idempotency_key`; `JSON` payload; `PENDING`/`PUBLISHED`/`FAILED` | PASS |
