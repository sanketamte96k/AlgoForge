# ALGOFORGE — PHASE 16.2
# ENTITY-RELATIONSHIP DIAGRAMS & CARDINALITY MODEL

This document presents the relational topology across all 11 domains (`94` tables) of AlgoForge's MySQL 8.0 database.

---

## 1. Master Cross-Domain Entity-Relationship Diagram

```mermaid
erDiagram
    users ||--o{ user_roles : assigned
    roles ||--o{ user_roles : includes
    roles ||--o{ role_permissions : grants
    permissions ||--o{ role_permissions : mapped
    users ||--o{ exchange_accounts : owns
    exchanges ||--o{ exchange_accounts : hosts
    exchange_accounts ||--o{ encrypted_api_credentials : secured_by

    exchanges ||--o{ exchange_contract_specs : lists
    instruments ||--o{ exchange_contract_specs : parameterized_for
    instruments ||--|| instrument_metadata : described_by

    users ||--o{ strategies : authors
    strategies ||--o{ strategy_versions : versions
    strategy_versions ||--o{ backtest_runs : backtested_in
    backtest_runs ||--o{ backtest_trades : yields
    strategy_versions ||--o{ validation_runs : validated_by
    validation_runs ||--o{ validation_results : outputs

    users ||--o{ portfolios : owns
    exchange_accounts |o--o{ portfolios : backs_live
    portfolios ||--o{ daily_pnl : rolls_up
    portfolios ||--o{ portfolio_transactions : records

    strategy_versions ||--o{ paper_trading_sessions : simulated_in
    paper_trading_sessions ||--o{ paper_orders : places
    paper_orders ||--o{ paper_order_fills : fills_via
    paper_positions ||--o{ paper_transactions : generates

    strategy_versions ||--o{ signals : emits
    strategy_versions ||--o{ trading_sessions : deployed_to
    exchange_accounts ||--o{ trading_sessions : executes_on
    trading_sessions ||--o{ orders : dispatches
    signals |o--o{ orders : triggers
    orders ||--o{ order_fills : settles_via
    exchange_accounts ||--o{ order_fills : deduplicates_fills_per_account
    positions ||--o{ orders : linked_to
    positions ||--o{ trade_transactions : incurs
    positions ||--o{ protective_stops : protected_by

    risk_profiles ||--o{ risk_configurations : parameterizes
    risk_configurations ||--o{ risk_events : triggers
    users ||--o{ notifications : receives
    users ||--o{ audit_logs : performs
```

---

## 2. Domain A & B — Identity, Security & Exchange Instruments

```mermaid
erDiagram
    users ||--o{ user_sessions : opens
    user_sessions ||--o{ refresh_tokens : issues
    users ||--o{ refresh_tokens : owns
    users ||--o| two_factor_credentials : secures_2fa
    two_factor_credentials ||--o{ recovery_codes : backup_codes
    users ||--o{ user_roles : has
    roles ||--o{ user_roles : grants
    roles ||--o{ role_permissions : has
    permissions ||--o{ role_permissions : binds

    users ||--o{ exchange_accounts : configures
    exchanges ||--o{ exchange_accounts : venue
    exchange_accounts ||--o{ encrypted_api_credentials : stores_wrapped_secrets

    exchanges ||--o{ exchange_contract_specs : publishes
    instruments ||--o{ exchange_contract_specs : contract_specs
    instruments ||--|| instrument_metadata : metadata
    exchanges ||--o{ trading_fee_schedules : fee_tiers
    instruments ||--o{ trading_fee_schedules : instrument_fees
    exchanges ||--o{ funding_rate_records : funding_venue
    instruments ||--o{ funding_rate_records : funding_asset
    market_data_sources ||--o{ funding_rate_records : sourced_from
```

---

## 3. Domain C, D & E — Strategy, Research, Backtesting & Validation

```mermaid
erDiagram
    users ||--o{ strategies : owns
    strategies ||--o{ strategy_versions : produces
    strategy_versions ||--o{ strategy_parameters : defines
    strategy_versions ||--o{ strategy_instruments : targets
    instruments ||--o{ strategy_instruments : traded_by
    strategy_versions ||--o{ strategy_timeframes : analyzes
    strategy_timeframes ||--o{ strategy_indicators : hosts
    strategy_versions ||--o{ strategy_indicators : uses
    strategy_versions ||--o{ strategy_lifecycle_events : transitions
    strategy_versions ||--o{ strategy_deployment_records : deployment_requests

    market_data_sources ||--o{ historical_data_jobs : ingests_from
    exchanges ||--o{ historical_data_jobs : venue_source
    instruments ||--o{ historical_data_jobs : asset_source
    historical_data_jobs ||--o{ historical_candles : loads
    instruments ||--o{ historical_candles : series_for

    users ||--o{ research_experiments : conducts
    instruments ||--o{ research_experiments : studies
    strategy_versions ||--o{ backtest_runs : tested_via
    backtest_runs ||--|| backtest_configurations : configured_by
    backtest_runs ||--|| backtest_metrics : summarized_by
    backtest_runs ||--o{ backtest_trades : records
    backtest_runs ||--o{ backtest_equity_snapshots : curve_points

    strategy_versions ||--o{ walk_forward_runs : walk_forward
    walk_forward_runs ||--o{ out_of_sample_results : folds

    strategy_versions ||--o{ validation_runs : checked_by
    backtest_runs |o--o{ validation_runs : input_backtest
    validation_runs ||--o{ validation_checks : individual_checks
    validation_runs ||--|| validation_results : overall_verdict
    validation_runs ||--o{ validation_evidence : supporting_artifacts
    validation_runs ||--o{ validation_approvals : manual_signoffs
    validation_runs ||--o{ validation_failures : failure_reasons
```

---

## 4. Domain F & G — Paper Trading Isolation vs. Live Execution Authority

```mermaid
erDiagram
    portfolios ||--o{ paper_trading_sessions : funds_paper
    strategy_versions ||--o{ paper_trading_sessions : runs_in_paper
    risk_configurations ||--o{ paper_trading_sessions : bounds_paper
    paper_trading_sessions ||--o{ paper_orders : places
    paper_positions |o--o{ paper_orders : closes_or_scales
    paper_orders ||--o{ paper_order_fills : settles
    paper_trading_sessions ||--o{ paper_positions : tracks
    paper_positions |o--o{ paper_transactions : ledger_entries
    paper_orders |o--o{ paper_transactions : fee_slippage_entries
    portfolios ||--o{ paper_portfolio_snapshots : snapshots
    portfolios ||--o{ paper_daily_pnl : daily_summary

    strategy_versions ||--o{ signals : emits
    instruments ||--o{ signals : targets
    trading_sessions ||--o{ orders : creates
    signals |o--o{ orders : originates_from
    positions |o--o{ orders : manages_position
    exchange_accounts ||--o{ orders : submitted_under
    exchange_contract_specs ||--o{ orders : sized_using
    orders ||--o{ order_fills : settles_via
    exchange_accounts ||--o{ order_fills : enforces_account_fill_uniqueness
    orders ||--o{ execution_events : logs
    orders ||--o| exchange_order_mappings : external_ref
    orders ||--o{ order_reconciliation_records : reconciles_unknown
    positions ||--o{ position_events : lifecycle
    positions ||--o{ protective_stops : guarded_by
    orders |o--o{ protective_stops : stop_order_ref
    positions |o--o{ trade_transactions : produces
```

---

## 5. Domain H, I, J & K — Portfolio Ledger, Risk, Notifications & Audit

```mermaid
erDiagram
    users ||--o{ portfolios : owns
    portfolios ||--o{ portfolio_balances : currency_balances
    portfolios ||--o{ portfolio_transactions : cashflows
    portfolios ||--o{ portfolio_snapshots : equity_series
    portfolios ||--o{ asset_allocations : target_and_actual_weights
    portfolios ||--o{ realized_pnl_records : realized_net
    portfolios ||--o{ unrealized_pnl_snapshots : mark_to_market
    portfolios ||--o{ daily_pnl : daily_net
    portfolios ||--o{ monthly_pnl : monthly_rollup
    portfolios ||--o{ fee_records : fee_audit
    portfolios ||--o{ funding_records : funding_audit

    users ||--o{ risk_profiles : owns
    risk_profiles ||--o{ risk_configurations : versions
    risk_configurations ||--o{ portfolio_risk_limits : portfolio_caps
    risk_configurations ||--o{ strategy_risk_limits : strategy_caps
    risk_configurations ||--o{ instrument_risk_limits : instrument_caps
    risk_configurations ||--o{ risk_events : evaluates
    risk_events ||--o{ risk_violations : specifics
    risk_events |o--o{ emergency_stop_events : kill_switch
    portfolios ||--o{ margin_snapshots : margin_state
    portfolios ||--o{ exposure_snapshots : correlation_exposure
    portfolios ||--o{ leverage_history : leverage_audit

    users ||--o{ notifications : recipient
    notification_templates |o--o{ notifications : templated_by
    users ||--o{ notification_preferences : prefs
    notifications ||--o{ notification_delivery_attempts : ws_delivery

    users |o--o{ audit_logs : actor
    users |o--o{ security_events : subject
    users ||--o{ configuration_change_logs : editor
    strategy_deployment_records ||--o{ strategy_deployment_audit : audited_by
    exchanges ||--o{ exchange_connection_events : heartbeat_and_drops
```

---
## 6. Critical Cross-Domain Relationship Matrix

| Parent Entity | Child Entity | Cardinality | Delete / Integrity Semantics |
|---|---|---|---|
| `users` | `exchange_accounts` | `1 : N` | `ON DELETE RESTRICT` — accounts with historical ledger/orders cannot be deleted |
| `strategies` | `strategy_versions` | `1 : N` | `ON DELETE RESTRICT` — immutable historical versions retained for trade/audit lineage |
| `backtest_runs` | `backtest_trades` | `1 : N` | `ON DELETE CASCADE` only when purging draft/failed unreferenced runs (`RESTRICT` once cited by `validation_runs`) |
| `strategy_versions` | `validation_runs` | `1 : N` | `ON DELETE RESTRICT` — all `PASS`, `FAIL`, and `INCOMPLETE` evidence preserved |
| `orders` | `order_fills` | `1 : N` | `ON DELETE RESTRICT` — fill quantities sum to `orders.filled_quantity`; `UNIQUE(exchange_account_id, exchange_fill_id)` prevents duplicate fills |
| `positions` | `trade_transactions` | `1 : N` | `ON DELETE RESTRICT` — fee, funding, and realized P&L ledger entries form reconcilable trail; reversals enforce `UNIQUE(reversal_of_tx_id)` |
| `portfolios` | `daily_pnl` | `1 : N` | `ON DELETE RESTRICT` — unique `(portfolio_id, pnl_date)` in `Asia/Kolkata` reconciles daily net equity change (excluding capital flows) |
| `users` | `audit_logs` | `1 : N` | `ON DELETE RESTRICT` — strict FK preserved (`audit_logs` remains unpartitioned; historical cold-archival exported offline) |
| `risk_configurations` | `risk_events` | `1 : N` | `ON DELETE RESTRICT` — historical risk rejections/breaches keep exact rule snapshot active at incident time |
| `users` | `notifications` | `1 : N` | `ON DELETE CASCADE` (for non-audit user notifications) or soft-dismiss (`deleted_at_utc`) |
