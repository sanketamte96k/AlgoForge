# ALGOFORGE — PHASE 16.3.3
# FINANCIAL INTEGRITY & PRECISION AUDIT

**Audit Scope:** All financial, ledger, quantity, fee, funding, margin, equity, and P&L schemas across `V1`–`V10`, live `algoforge_dev` column metadata, Java `BigDecimal` entity mappings, and approved Phase 16.2 financial definitions.

---

## 1. Numeric Precision Verification (`209` `DECIMAL` Columns / `0` Floating-Point)

Live `information_schema.COLUMNS` query confirmed **`0` `FLOAT` or `DOUBLE` columns** across all `94` tables, and static/metamodel analysis confirmed **`0` `float`/`Float`/`double`/`Double` Java fields** across all `94` entities:

| MySQL `COLUMN_TYPE` | Column Count | Java Mapping | Domain Usage | Parity |
|---|---|---|---|---|
| `decimal(24,8)` | `127` | `BigDecimal(precision = 24, scale = 8)` | Cash balances, locked/available margin, equity, prices, realized/unrealized P&L, fees, funding, notionals | **PASS (`127/127`)** |
| `decimal(10,4)` | `49` | `BigDecimal(precision = 10, scale = 4)` | Leverage, `%` exposure/risk/allocation caps, drawdown, Sharpe/Sortino/Calmar/PF, weights, volatility | **PASS (`49/49`)** |
| `decimal(28,12)` | `20` | `BigDecimal(precision = 28, scale = 12)` | Quantities, filled/remaining quantities, volumes, contract multipliers, tick/lot sizes | **PASS (`20/20`)** |
| `decimal(12,6)` | `8` | `BigDecimal(precision = 12, scale = 6)` | Slippage / maker-taker bps | **PASS (`8/8`)** |
| `decimal(12,8)` | `2` | `BigDecimal(precision = 12, scale = 8)` | `funding_rate_records.funding_rate`, `funding_records.applied_rate` | **PASS (`2/2`)** |
| `decimal(10,6)` | `2` | `BigDecimal(precision = 10, scale = 6)` | `trading_fee_schedules.maker_fee_rate` / `taker_fee_rate` | **PASS (`2/2`)** |
| `decimal(24,10)` | `1` | `BigDecimal(precision = 24, scale = 10)` | `portfolio_transactions.fx_rate_to_reporting` | **PASS (`1/1`)** |

---

## 2. Preservation of Approved Accounting Definitions

| Approved Accounting Invariant | Backing Tables & Columns Verified | Entity Preservation Status |
|---|---|---|
| `cash_balance = SUM(signed_amount_settlement)` | `portfolio_balances.cash_balance` (`DECIMAL(24,8)`); `portfolio_transactions.signed_amount_settlement` (`DECIMAL(24,8)`) | **PASS** — No mutating entity callback recalculates or overrides cash balances. |
| `locked_margin = SUM(margin_delta_settlement)` | `portfolio_balances.locked_margin` (`DECIMAL(24,8)`); `portfolio_transactions.margin_delta_settlement` (`DECIMAL(24,8)`), isolated via DB `CHECK` (`signed_amount_settlement = 0` on `MARGIN_LOCK`/`MARGIN_RELEASE`) | **PASS** — Non-negative DB check `locked_margin >= 0` preserved. |
| `available_balance = cash_balance - locked_margin` | `portfolio_balances.available_balance` (`DECIMAL(24,8)`); `portfolio_transactions.available_balance_after` (`DECIMAL(24,8)`) | **PASS** — Snapshot & balance fields mapped verbatim. |
| `total_equity_currency = cash_balance + unrealized_gross_pnl_current` | `portfolio_balances.total_equity_currency`, `unrealized_gross_pnl_current` (`DECIMAL(24,8)`) | **PASS** — Separated from posted fee/funding advisory fields (`unrealized_pnl_snapshots`). |
| `realized_net_pnl_cumulative = SUM(signed_amount_settlement WHERE counts_toward_trading_pnl = TRUE)` | `portfolio_balances.realized_net_pnl_cumulative` (`DECIMAL(24,8)`); `portfolio_transactions.counts_toward_trading_pnl` (`BOOLEAN`) | **PASS** — `DEPOSIT`/`WITHDRAWAL`/`MARGIN_*` strictly `FALSE`; trading P&L/fee/funding strictly `TRUE`. |
| `DailyNetPnl = RealizedGross + UnrealizedGross_EOD - UnrealizedGross_SOD - PostedTradingFees + PostedFundingSigned` | `daily_pnl` (`realized_gross_pnl`, `unrealized_gross_delta`, `posted_trading_fees`, `posted_funding_signed`, `net_pnl`, `net_capital_flows`, `pnl_date DATE`) & `paper_daily_pnl` | **PASS** — Capital flows tracked separately from `net_pnl`; `LocalDate` `pnl_date` aligns to locked `Asia/Kolkata 00:00:00` boundary (`risk_configurations`). |

---

## 3. Ledger Isolation, Idempotency & Cross-Domain Checks

1. **Paper vs. Live Separation:** `portfolios.account_scope` (`PAPER`/`LIVE`, `updatable = false`), `risk_profiles.trading_mode` (`PAPER`/`LIVE`, `updatable = false`), and XOR `CHECK` constraints on `realized_pnl_records`, `unrealized_pnl_snapshots`, `fee_records`, and `funding_records` strictly segregate live vs. paper positions and orders.
2. **Idempotency Keys:** `UNIQUE(idempotency_key)` mapped on `portfolio_transactions`, `trade_transactions`, `paper_transactions`, `signals`, `orders`, `order_fills`, `paper_orders`, `realized_pnl_records`, `fee_records`, `funding_records`, and `outbox_events`.
3. **Currency Clarity:** Every monetary table carries explicit native currency (`settlement_currency`, `currency`, `fee_currency`, `funding_currency`) separated from optional display `reporting_currency` and `_reporting_equiv` fields.
4. **Polymorphic / Non-FK References (`F-04`, MEDIUM):** `portfolio_balances.last_reconciled_tx_id` (`Long`) and `portfolio_transactions.reference_entity_type`/`reference_entity_id` intentionally have no SQL FK (avoiding circular FK with `portfolio_transactions` or polymorphic FKs across `orders`/`order_fills`/`paper_orders`). Phase 16.4 settlement services must update `last_reconciled_tx_id` atomically within the same `@Transactional` boundary.
5. **No Speculative Calculations:** Zero entity `@PrePersist`/`@PreUpdate` methods perform P&L, margin, fee, or liquidation math; defaults initialize safely (`BigDecimal.ZERO` where SQL defines `DEFAULT 0`).
