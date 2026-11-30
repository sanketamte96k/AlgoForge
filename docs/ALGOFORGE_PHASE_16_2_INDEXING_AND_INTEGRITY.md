# ALGOFORGE — PHASE 16.2
# FINANCIAL INTEGRITY, CONTRACT MATH, INDEXING & SECURITY DESIGN

---

## 1. Unified Gross / Net Financial Accounting Convention

AlgoForge enforces **one mathematically consistent gross/net accounting model** across `orders`, `positions`, `paper_positions`, `realized_pnl_records`, `unrealized_pnl_snapshots`, `portfolio_transactions`, `daily_pnl`, and `monthly_pnl`, guaranteeing **zero double-counting** of fees, funding, or slippage.

### 1.1 Fundamental Separation of Terms
1. **Execution Price vs. Analytical Slippage**:
   - Actual fill prices (`fill_price`) **already embed execution slippage**. `slippage_bps` / `analytical_slippage_vs_req` (`requested_price` vs `fill_price`) is purely analytical telemetry — it is **never** subtracted again from cash balances, realized P&L, or daily P&L.
2. **Posted Ledger Costs vs. Accrued Unposted Costs**:
   - **Posted Ledger Costs** (`fee_records`, `funding_records`): Settled cash events written immediately to `portfolio_transactions` and `portfolio_balances.cash_balance` (`posted_fees_settlement`, `posted_funding_signed_settlement`).
   - **Accrued Unposted Costs**: Continuous funding accruing between 8h exchange settlement windows or estimated future exit fee (`accrued_unposted_funding`). Displayed advisories never post to `portfolio_transactions` or `daily_pnl` until actual settlement occurs.
3. **Gross Mark-to-Market vs. Period Net P&L**:
   - `unrealized_pnl_snapshots.unrealized_gross_pnl` holds pure price-movement P&L on remaining `open_quantity` **before** posted fees or funding. (Display-only `unrealized_net_display` never feeds `daily_pnl`.)
   - **Period Daily Net P&L Equation** (`daily_pnl`, `paper_daily_pnl`):
     $$\text{DailyNetPnl}_t = \text{RealizedGrossPnl}_t + \bigl(\text{UnrealizedGross}_{\text{EOD},t} - \text{UnrealizedGross}_{\text{SOD},t}\bigr) - \text{PostedTradingFees}_t + \text{PostedFundingSigned}_t$$
     where `PostedFundingSigned > 0` for funding received and `< 0` for funding paid.
   - Because `UnrealizedGross` does **not** subtract posted fees/funding and `RealizedGrossPnl` uses fill price vs entry price **before** fees/funding, deducting `PostedTradingFees_t` and applying `PostedFundingSigned_t` on the day each cost posts ensures **every fee and funding settlement is counted exactly once**.

### 1.2 Worked Numerical Examples (Zero Double-Counting Proof)

Assume `LINEAR` BTC futures (`contract_multiplier = 1`, `settlement_currency = USDT`), starting Day 1 `cash_balance = $10,000.00`, `UnrealizedGross = $0.00`, `TotalEquity = $10,000.00`.

#### Example A — Partial Close & Example C — Overnight Funding
- **Day 1 (`2026-11-27 IST`)**:
  - Open `1.00 BTC LONG` @ `$90,000.00`; taker fee `-$36.00` **posted** to `fee_records` & `portfolio_transactions`.
  - EOD Mark (`23:59:59 IST`): `$91,000.00` → $\text{UnrealizedGross}_{\text{EOD}} = 1.0 \times (91,000 - 90,000) = +\$1,000.00$.
  - $\text{DailyNetPnl}_{\text{Day 1}} = \$0 + (\$1,000.00 - \$0) - \$36.00 + \$0 = \mathbf{+\$964.00}$.
  - Cash Balance = `$9,964.00`; Total Equity = `$9,964.00 + $1,000.00 = $10,964.00`.
- **Day 2 (`2026-11-28 IST`) — Overnight Funding + Partial Close**:
  - $\text{UnrealizedGross}_{\text{SOD}} = +\$1,000.00$.
  - `05:30 IST` (`00:00 UTC` funding settlement — mapped to `2026-11-28 IST`): Long pays `-$9.10` **posted** to `funding_records` & `portfolio_transactions`.
  - `14:00 IST`: Partial close `0.40 BTC` @ `$91,500.00`; exit fee `-$14.64` **posted** to `fee_records` & `portfolio_transactions`.
    - `RealizedGrossPnl` = $0.40 \times (91,500 - 90,000) = +\$600.00$ posted to `realized_pnl_records` & `portfolio_transactions`.
    - Remaining position: `0.60 BTC` @ `$90,000.00` avg entry; protective stop shrinks to `0.60 BTC`.
  - EOD Mark (`23:59:59 IST`): `$92,000.00` on `0.60 BTC` → $\text{UnrealizedGross}_{\text{EOD}} = 0.60 \times (92,000 - 90,000) = +\$1,200.00$.
  - $\text{DailyNetPnl}_{\text{Day 2}} = +\$600.00 + (\$1,200.00 - \$1,000.00) - \$14.64 + (-\$9.10) = \mathbf{+\$776.26}$.
  - Cash Balance = `$9,964.00 - $9.10 + $600.00 - $14.64 = $10,540.26`; Total Equity = `$10,540.26 + $1,200.00 = $11,740.26` ($\Delta = +\$776.26$ exact match!).

#### Example B — Full Close (Day 3 Reconciliation)
- **Day 3 (`2026-11-29 IST`)**:
  - $\text{UnrealizedGross}_{\text{SOD}} = +\$1,200.00$.
  - `11:00 IST`: Close remaining `0.60 BTC` @ `$92,500.00`; exit fee `-$22.20` **posted**.
    - `RealizedGrossPnl` = $0.60 \times (92,500 - 90,000) = +\$1,500.00$. $\text{UnrealizedGross}_{\text{EOD}} = \$0.00$.
  - $\text{DailyNetPnl}_{\text{Day 3}} = +\$1,500.00 + (\$0.00 - \$1,200.00) - \$22.20 + \$0 = \mathbf{+\$277.80}$.
  - Final Cash = Total Equity = `$12,018.06`.
  - **Cross-Reconciliation Proof**:
    - Sum of Daily Net P&Ls: `$964.00 + $776.26 + $277.80 = +$2,018.06`.
    - Lifetime Trade Net P&L: `TotalRealizedGross ($2,100.00) - AllPostedFees ($72.84) + AllPostedFunding (-$9.10) = +$2,018.06`.

### 1.3 Monthly P&L Reconciliation (`monthly_pnl`)
- `monthly_pnl` for `(portfolio_id, pnl_year, pnl_month, settlement_currency)` aggregates **unrounded** columns directly from `daily_pnl` over the `Asia/Kolkata` calendar month:
  $$\text{MonthlyNetPnl} = \sum \text{daily\_pnl.net\_pnl} = \sum \text{RealizedGross} + \sum \text{UnrealizedGrossDelta} - \sum \text{PostedFees} + \sum \text{PostedFundingSigned}$$
- Month-over-month equity continuity: $\text{ClosingEquity}_{\text{month}} = \text{OpeningEquity}_{\text{month}} + \text{MonthlyNetPnl} + \text{NetCapitalFlows}_{\text{month}}$.
- `profitable_days + losing_days + breakeven_days = trading_days` (`day_status = 'TRADED'`; `NO_TRADES` days are excluded from win/loss day counts).

---

## 2. Parameterized Contract Calculation Model

All futures contracts in `exchange_contract_specs` support three parameterized accounting categories (`contract_type`), with `spec_verified = FALSE` until Delta Exchange India contract specifications are verified in Phase 17 (no claim is made prior to Phase 17 verification regarding which contract types Delta India offers for `BTC`, `ETH`, and `PAXG`):

| Category | Required Fields | Gross P&L Equation ($s = +1$ LONG, $-1$ SHORT) | Fee & Funding Denominations |
|---|---|---|---|
| **`LINEAR`** | `contract_multiplier`, `price_denomination` (quote), `settlement_currency` (quote/stablecoin), `fee_denomination`, `funding_denomination` | $\text{Qty} \times \text{Multiplier} \times s \times (P_{\text{exit}} - P_{\text{entry}})$ | Settled in `fee_denomination` / `funding_denomination` (typically quote/settlement currency) |
| **`INVERSE`** | `contract_multiplier` (USD/contract face value), `price_denomination` (quote), `settlement_currency` (base asset, e.g. `BTC`/`ETH`), `fee_denomination`, `funding_denomination` | $\text{Qty} \times \text{Multiplier} \times s \times \left(\frac{1}{P_{\text{entry}}} - \frac{1}{P_{\text{exit}}}\right)$ | Settled in `fee_denomination` / `funding_denomination` (typically base settlement currency) |
| **`OTHER_SUPPORTED`** | Above fields + explicit `pnl_formula_code` mapped in verified Exchange Adapter | Dispatched deterministically by verified `pnl_formula_code` | Explicitly parameterized per verified spec |

- **Fail-Closed Rule**: Live orders against any `exchange_contract_specs` row where `spec_verified = FALSE` are rejected at the Java Pre-Trade Gate.

---

## 3. Locked Daily Trading-Day Boundary (`00:00:00 Asia/Kolkata`)

- **Storage**: Every instant timestamp column (`*_utc`) persists strictly in **UTC** (`DATETIME(6)`).
- **Trading-Day Cutoff**: AlgoForge locks the daily ledger & risk trading-day boundary at **`00:00:00 Asia/Kolkata`** (`18:30:00 UTC` on the preceding UTC calendar day).
- **Unified Application Across P&L & Risk**:
  - `daily_pnl.pnl_date` and `paper_daily_pnl.pnl_date` derive strictly as `DATE(CONVERT_TZ(occurred_at_utc, '+00:00', '+05:30'))`.
  - CRMS Daily Loss Limit evaluation (`risk_configurations.daily_loss_limit_pct` with `CHECK(trading_day_timezone = 'Asia/Kolkata' AND daily_cutoff_local_time = '00:00:00')`) uses the **exact same `00:00:00 Asia/Kolkata` reset boundary** and `daily_pnl.opening_equity`, eliminating timezone drift between daily P&L charts and automated daily loss halts.

---

## 4. Multi-Currency Portfolio Reconciliation, Margin Movements & Realized P&L Semantics

### 4.1 Scoped Cash Ledger & Margin Movement Accounting
- **Scoped Partitioning**: Balances reconcile independently by **`(portfolio_id, currency, account_scope)`** (`PAPER` vs `LIVE` never mix).
- **Margin Movement Semantics (`MARGIN_LOCK` & `MARGIN_RELEASE`)**:
  - `MARGIN_LOCK` and `MARGIN_RELEASE` are **pure balance-allocation events**, **not** cash inflows, outflows, or trading P&L.
  - Because `portfolio_transactions` is the authoritative cash ledger, `CHECK` constraints enforce that every `MARGIN_LOCK` and `MARGIN_RELEASE` row **must have `signed_amount_settlement = 0` and `counts_toward_trading_pnl = FALSE`**, while recording the signed reservation change in `margin_delta_settlement` (`> 0` for `MARGIN_LOCK`, `< 0` for `MARGIN_RELEASE`). Pure cash events (`DEPOSIT`, `WITHDRAWAL`, `REALIZED_GROSS_PNL`, `FEE`, `FUNDING`) enforce `margin_delta_settlement = 0`.
  - Margin reservation/release updates `portfolio_balances.locked_margin`, `portfolio_balances.available_balance`, and `portfolio_transactions` (`locked_margin_after`, `available_balance_after`), and **can never alter `cash_balance`, `realized_net_pnl_cumulative`, `daily_pnl`, or `total_equity_currency`**.
  - **Audit & Snapshot Reconciliation**: Every `MARGIN_LOCK`/`MARGIN_RELEASE` records `correlation_id` and `(reference_entity_type, reference_entity_id)` linking to the triggering order/position alongside `audit_logs` / `position_events`; `margin_snapshots.used_margin` reconciles against the reporting-currency conversion of `SUM(portfolio_balances.locked_margin)` at capture time.

### 4.2 Authoritative `portfolio_balances` Equations & Naming Clarification
- **`cash_balance`** = exact unrounded sum of cash movements in native `currency`:
  $$\text{cash\_balance}(p, c) = \sum_{tx \in \text{portfolio\_transactions}(p, c)} tx.\text{signed\_amount\_settlement}$$
- **`locked_margin`** = exact unrounded sum of margin reservation events in native `currency`:
  $$\text{locked\_margin}(p, c) = \sum_{tx \in \text{portfolio\_transactions}(p, c)} tx.\text{margin\_delta\_settlement} \ge 0$$
- **`available_balance`** = uncommitted cash collateral (`cash_balance - locked_margin`, while CRMS margin checks also guard against unrealized losses via `total_equity_currency - locked_margin`).
- **`realized_net_pnl_cumulative`** = cumulative **Net Realized Trading P&L** (after all posted `FEE` deductions and signed `FUNDING` settlements, including reversals thereof), strictly excluding `DEPOSIT`, `WITHDRAWAL`, `MARGIN_LOCK`, and `MARGIN_RELEASE`:
  $$\text{realized\_net\_pnl\_cumulative}(p, c) = \sum_{\substack{tx \in \text{portfolio\_transactions}(p, c) \\ tx.\text{counts\_toward\_trading\_pnl} = \text{TRUE}}} tx.\text{signed\_amount\_settlement}$$
  - **Naming Distinction vs. `daily_pnl.realized_gross_pnl`**: `daily_pnl.realized_gross_pnl` is single-day **gross** realized price-change profit (before posted fees & funding shown separately in `daily_pnl.posted_trading_fees` and `daily_pnl.posted_funding_signed`), whereas `portfolio_balances.realized_net_pnl_cumulative` is cumulative **net** realized trading P&L after posted fees and funding.
- **`unrealized_gross_pnl_current`** = current open mark-to-market **gross** unrealized P&L in native `currency`.
- **`total_equity_currency`** = $\text{cash\_balance} + \text{unrealized\_gross\_pnl\_current} = \text{NetCapitalFlows} + \text{realized\_net\_pnl\_cumulative} + \text{unrealized\_gross\_pnl\_current}$.

### 4.3 Settlement vs. Reporting Currency Separation
- All ledgers (`portfolio_transactions`, `realized_pnl_records`, `fee_records`, `funding_records`, `daily_pnl`) store authoritative **native `settlement_currency` / `fee_currency` / `funding_currency`** amounts cleanly separated from optional snapshot reporting conversions (`reporting_currency`, `fx_rate_to_reporting`, `amount_reporting_equiv`). Native settlement reconciliation never depends on FX conversion rates.
- `DEPOSIT` and `WITHDRAWAL` are hard-blocked from trading P&L via `CHECK(counts_toward_trading_pnl = FALSE)`.

---

## 5. Idempotency Scopes, Fill Uniqueness & Event Replay Behavior

| Entity / Operation | Idempotency / Uniqueness Key | Scope & Replay / Duplicate Protection Behavior |
|---|---|---|
| **Strategy Signals** (`signals`) | `UNIQUE(idempotency_key)` | `sig:{strategyVerId}:{instrumentId}:{timeframe}:{barCloseUtc}:{direction}:{intent}` — RabbitMQ redelivery ignored atomically without re-entering risk gate. |
| **Live Orders** (`orders`) | `UNIQUE(client_order_id)`, `UNIQUE(idempotency_key)` | `ord:{tradingSessionId}:{signalIdOrManualUuid}` — prevents duplicate submission on broker or caller retry. |
| **Exchange Order Map** (`exchange_order_mappings`) | `UNIQUE(exchange_account_id, exchange_order_id)` | Prevents conflicting internal order mappings across reconciliation sweeps. |
| **Exchange Fills** (`order_fills`) | `UNIQUE(exchange_account_id, exchange_fill_id)`, `UNIQUE(idempotency_key)` | `fill:{exchangeAccountId}:{exchangeFillId}` — guarantees the same exchange fill can never be recorded twice even across WS replay + REST reconciliation! On replay collision, Java compares `payload_sha256`: identical replay is a safe idempotent no-op; conflicting quantity/price/fee raises `CRITICAL` `order_reconciliation_records` + `notifications` mismatch alert. |
| **Financial Ledger Entries** (`portfolio_transactions`, `trade_transactions`, `fee_records`, `funding_records`, `realized_pnl_records`) | `UNIQUE(idempotency_key)` | `tx:{tableTag}:{sourceEntityId}:{subSeq}` — guarantees consumer retries never create duplicate fees, funding charges, or realized P&L credits. |

---

## 6. Protective Stop Quantity & Lifecycle Synchronization

- **Core Invariant**: `protective_stops.protected_quantity <= positions.open_quantity` (`reduce_only = TRUE` enforced). `protected_quantity` tracks **`positions.open_quantity`**, never entry order `filled_quantity`.
- **Partial Entry Fill**: Entry fills increment `positions.open_quantity`; within the same fill ACID transaction, `protective_stops.desired_quantity` updates to `positions.open_quantity` and dispatches exchange stop creation/increase.
- **Partial Close (Manual or Target)**: Closing part of a position decrements `positions.open_quantity` (`e.g., 0.42 -> 0.20 BTC`). `protective_stops` sets `desired_quantity = 0.20`, `stop_status = 'UPDATING'`, and issues a `reduce_only` exchange modify/cancel-replace so stop size **never** exceeds remaining open exposure.
- **Full Close (`open_quantity = 0`)**: `protective_stops` sets `desired_quantity = 0`, `stop_status = 'CANCELLING' -> 'CANCELLED'`, and cancels the exchange conditional stop immediately.
- **Position Reversal Policy**: Direct single-order position reversal is **prohibited**. Changing direction (`LONG -> SHORT`) requires strict two-step closure: (1) full close to `open_quantity = 0` + cancel old `protective_stops`, then (2) open new opposite-direction position + create fresh `protective_stops`.
- **Exchange Stop Modification Failure Handling**: If cancel/replace fails or times out, `protective_stops.stop_status` enters `SYNC_FAILED` / `UNPROTECTED_ALERT` (`last_sync_error` recorded, `retry_attempts` incremented), writes a `CRITICAL` `risk_events` + `notifications` alert, locks further entries on that instrument/session, and optionally executes emergency protective flatten according to `portfolio_risk_limits`.

---

## 7. Strategy Immutability & Non-Duplicable Financial Reversals

1. **Multi-Layer Strategy Version Immutability (Beyond `is_immutable`)**:
   - **Check Constraint**: `strategy_versions` enforces `CHECK((lifecycle_state = 'DEVELOPMENT') OR (is_immutable = TRUE AND locked_at_utc IS NOT NULL))`.
   - **Database Guard Triggers & Privileges**: Before-update triggers (and narrow service update policies) reject any mutation to `spec_sha256`, `dsl_spec_json`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, or `strategy_indicators` once `is_immutable = TRUE`.
   - **Runtime Hash Verification**: Java & Python recompute canonical SHA-256 of the strategy spec before executing any backtest, validation, paper, or live run; mismatch immediately aborts execution and writes a `CRITICAL` `security_events` alert.
   - **Fork-on-Modify**: Changes require inserting a new `strategy_versions` row (`parent_version_id` linked, `version_number + 1`, `lifecycle_state = 'DEVELOPMENT'`), resetting qualification.
2. **Option A — Independent Ledger Reversals & Non-Duplicable History (`portfolio_transactions`, `trade_transactions`, `paper_transactions`)**:
   - **Chosen Architecture Model (Option A)**: Each of the three transaction ledgers independently supports `CORRECTION_REVERSAL` entries for its own records with immutable originals (`algoforge_app_rw` lacks `UPDATE`/`DELETE`), category-aware reversal metadata (`reversed_entry_type` on `portfolio_transactions`, `reversed_tx_category` on `trade_transactions`, `reversed_tx_type` on `paper_transactions`), `UNIQUE(reversal_of_tx_id)`, row-level `CHECK`s, and cross-row `BEFORE INSERT` trigger + Java ACID validation.
   - **No Silent Cross-Ledger Propagation**: Reversing a `portfolio_transactions` row never automatically reverses `trade_transactions` or `paper_transactions` (and vice versa). When an operational discrepancy affects both an execution sub-ledger and `portfolio_transactions`, the Java `@Transactional` correction service writes explicit, individually referenced reversals across each affected ledger under a shared `correlation_id` and `audit_logs` record; portfolio-only adjustments (`DEPOSIT`, `WITHDRAWAL`, `MARGIN_LOCK`, `MARGIN_RELEASE`) occur solely in `portfolio_transactions`.
   - **Per-Ledger Reversal Dimensions**:
     - `portfolio_transactions`: Reversing `DEPOSIT`/`WITHDRAWAL` reverses `signed_amount_settlement` only (`counts_toward_trading_pnl = FALSE`, `margin_delta_settlement = 0`). Reversing `REALIZED_GROSS_PNL`/`FEE`/`FUNDING` reverses `signed_amount_settlement` only (`counts_toward_trading_pnl = TRUE`, `margin_delta_settlement = 0`). Reversing `MARGIN_LOCK`/`MARGIN_RELEASE` keeps `signed_amount_settlement = 0` & `counts_toward_trading_pnl = FALSE` and applies `-orig.margin_delta_settlement`.
     - `trade_transactions`: Supports reversing `REALIZED_GROSS_PNL`, `TRADING_FEE`, `FUNDING_PAYMENT` (`signed_amount = -orig.signed_amount`; zero margin or capital-transfer dimensions).
     - `paper_transactions`: Supports reversing `REALIZED_GROSS_PNL`, `FEE`, `FUNDING` (`counts_toward_trading_pnl = TRUE`), and `VIRTUAL_SEED` (`counts_toward_trading_pnl = FALSE`) via exact `-orig.signed_amount_settlement` (zero margin dimensions).
   - **Zero-Value Transaction & Reversal Policy**:
     - Meaningful zero-value original transactions (such as a `$0.00` maker/rebate `FEE`, `$0.00` `FUNDING` settlement, or break-even `$0.00` `REALIZED_GROSS_PNL`) are valid and remain auditable across all three ledgers. Reversing such an original therefore permits zero values in the corresponding monetary dimension (`-0 = 0`), without any blanket nonzero `CHECK` on `CORRECTION_REVERSAL` rows.
     - Non-zero business requirements belong exclusively on the specific original event types that require them (`DEPOSIT > 0`, `WITHDRAWAL < 0`, `MARGIN_LOCK > 0`, `MARGIN_RELEASE < 0`, `VIRTUAL_SEED > 0`), never as a blanket reversal prohibition.
     - A zero-value reversal still enforces: valid `reversal_of_tx_id` FK, exact category discriminator (`reversed_*`), matching currency + portfolio/session/account scope, original `counts_toward_trading_pnl` classification, `UNIQUE(reversal_of_tx_id)` (never bypassed or treated as missing), original-row immutability, non-chaining (`orig` is not a `CORRECTION_REVERSAL`), and exact inverse (`-orig`) across all monetary dimensions (with cash `= 0` and exact inverse margin delta for margin-only reversals).
   - **Self-Reference Prevention & Internal `AUTO_INCREMENT` Key Generation (`paper_transactions`, `trade_transactions`, `portfolio_transactions`)**:
     - Across all three independent transaction ledgers (`paper_transactions`, `trade_transactions`, and `portfolio_transactions`), ledger primary keys (`id`) are generated strictly internally by MySQL `AUTO_INCREMENT`. Callers and application APIs cannot supply ledger primary keys, so the application does not know the new reversal row's `id` prior to insertion and never compares `reversal_of_tx_id` against an unassigned pre-insert `id`.
     - **Java Reversal Service Responsibilities (`@Transactional`)**:
       1. Accept the original transaction ID (never a caller-supplied primary key for the new reversal row).
       2. Load and lock the original row inside the transaction using `SELECT ... FOR UPDATE`.
       3. Verify that the locked original row exists, is not a `CORRECTION_REVERSAL`, and has not already been reversed (alongside matching category discriminator, scope/currency, and exact inverse amounts).
       4. Create and insert the reversal row without assigning its primary key, leaving MySQL `AUTO_INCREMENT` to generate the new distinct primary key upon insertion.
     - **Database Safeguards**: Database protection rests on `PRIMARY KEY (id)` uniqueness with internal `AUTO_INCREMENT` key generation, the self-referencing `FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`, `UNIQUE(reversal_of_tx_id)`, `BEFORE INSERT` trigger validation, original-row immutability (`algoforge_app_rw` lacks `UPDATE`/`DELETE`), and transactional locking (`SELECT ... FOR UPDATE`). The design never relies on numeric ID ordering (such as requiring the original ID to be less than the reversal ID) as a correctness guarantee.
   - **DB-Enforceable Row-Level Constraints vs. Cross-Row Protection (MySQL 8.0 Boundary)**:
     - *Row-Level SQL Constraints*: `UNIQUE(reversal_of_tx_id)` (no duplicate reversal), `UNIQUE(idempotency_key)`, `FOREIGN KEY (reversal_of_tx_id) ... ON DELETE RESTRICT`, business non-zero checks on applicable *original* capital/margin/seed types, and single-row `CHECK` constraints tying reversal flags, category discriminators, `counts_toward_trading_pnl`, and dimension zeroes (`margin_delta_settlement = 0` for cash/P&L; `signed_amount_settlement = 0` for margin). *(MySQL 8.0 `CHECK` constraints cannot inspect another row or reference `AUTO_INCREMENT` `id`.)*
     - *Cross-Row Protections (`BEFORE INSERT` Trigger + Java ACID Transaction)*: Enforce (1) callers cannot provide ledger primary keys and the Java reversal service accepts the original transaction ID, loads and locks it with `SELECT ... FOR UPDATE`, verifies it exists, is not a `CORRECTION_REVERSAL`, and has not already been reversed, and inserts the reversal without assigning its primary key (while primary-key uniqueness, self-referencing FK, `UNIQUE(reversal_of_tx_id)`, trigger validation, original-row immutability, and transactional locking provide the database safeguards), (2) reversal category discriminator matches original type, (3) portfolio, settlement currency, and account scope (plus session where applicable) match, (4) cash and margin amounts are exact opposites in their respective dimensions, (5) original transaction remains immutable, and (6) reversal commits atomically with applicable balance, P&L, and `audit_logs` updates.

### 7.1 Worked Reversal Verification (`USDT` Settlement Ledger)
Starting baseline after Deposit `+$10,000.00`, Margin Lock `+$2,000.00`, Entry Fee `-$36.00`, and EOD Unrealized Gross `+$1,000.00`: `cash = $9,964.00`, `locked_margin = $2,000.00`, `available = $7,964.00`, `realized_net_pnl_cumulative = -$36.00`, `total_equity = $10,964.00`.  
Suppose three erroneous entries posted prior to correction: `tx-101` (`DEPOSIT +$1,500.00`), `tx-102` (`FEE -$12.00`), `tx-103` (`MARGIN_LOCK +$500.00`), leaving pre-reversal state at `cash = $11,452.00`, `locked_margin = $2,500.00`, `available = $8,952.00`, `realized_net = -$48.00`, `total_equity = $12,452.00`:

1. **Reverse Deposit (`tx-101`: `+$1,500.00`)** -> `tx-104` (`CORRECTION_REVERSAL`, `reversed_entry_type = 'DEPOSIT'`, `counts_toward_trading_pnl = FALSE`, `signed_amount = -$1,500.00`, `margin_delta = $0.00`):  
   `cash = $9,952.00`, `locked_margin = $2,500.00`, `available = $7,452.00`, `realized_net = -$48.00` *(unchanged)*, `total_equity = $10,952.00`.
2. **Reverse Posted Fee (`tx-102`: `-$12.00`)** -> `tx-105` (`CORRECTION_REVERSAL`, `reversed_entry_type = 'FEE'`, `counts_toward_trading_pnl = TRUE`, `signed_amount = +$12.00`, `margin_delta = $0.00`):  
   `cash = $9,964.00`, `locked_margin = $2,500.00`, `available = $7,464.00`, `realized_net = -$36.00`, `total_equity = $10,964.00`.
3. **Reverse Excess Margin Lock (`tx-103`: `margin_delta = +$500.00`)** -> `tx-106` (`CORRECTION_REVERSAL`, `reversed_entry_type = 'MARGIN_LOCK'`, `counts_toward_trading_pnl = FALSE`, `signed_amount = $0.00`, `margin_delta = -$500.00`):  
   `cash = $9,964.00` *(unchanged)*, `locked_margin = $2,000.00`, `available = $7,964.00`, `realized_net = -$36.00` *(unchanged)*, `total_equity = $10,964.00` *(exact baseline restored)*.
4. **Second Reversal Attempt on `tx-102`** -> `tx-107` (`reversal_of_tx_id = tx-102`) **REJECTED** by `UNIQUE(reversal_of_tx_id)` (MySQL SQLSTATE `23000`); balances and original rows (`tx-102`, `tx-105`) remain untouched.

---

## 8. ACID Transaction Boundaries

| Operation | Single ACID Transaction Boundary (`InnoDB`) |
|---|---|
| **Pre-Trade Rejection** | `signals` (`REJECTED`) + `orders` (`REJECTED`) + `risk_events` + `risk_violations` + `audit_logs` + `outbox_events` |
| **Order Creation (Pre-Dispatch)** | Lock session/instrument + `orders` (`CREATED`) + `execution_events` + `outbox_events` (**commits before network I/O**) |
| **Fill Settlement & Stop Sync** | Lock `orders` & `positions` -> `order_fills` (`UNIQUE(exchange_account_id, exchange_fill_id)`) -> update `orders` -> `fee_records` -> update `positions` & `position_events` -> `trade_transactions` -> `portfolio_transactions` -> `portfolio_balances` -> `realized_pnl_records` (if reduced/closed) -> `daily_pnl` (IST) -> `protective_stops` (`desired_quantity = open_quantity`) -> `outbox_events` |
| **`UNKNOWN` Timeout Lock** | `orders` (`UNKNOWN`, `reconciliation_required = TRUE`) + `order_reconciliation_records` (`PENDING`) + `execution_events` + `risk_events` + `outbox_events` |
| **Single-Ledger Reversal** (`paper_transactions` OR `trade_transactions` OR `portfolio_transactions`) | In one DB transaction: `SELECT ... FOR UPDATE` lock on original ledger row -> verify exists, not `CORRECTION_REVERSAL`, and not yet reversed -> validate category discriminator & exact inverse dimension -> insert `CORRECTION_REVERSAL` (`UNIQUE(reversal_of_tx_id)`) in that same ledger -> update only applicable derived projections (`portfolio_balances`, `daily_pnl`/`monthly_pnl`, `paper_daily_pnl`, or position/session totals) -> insert `audit_logs` with `correlation_id` -> commit atomically |
| **Coordinated Multi-Ledger Reversal** (incident spanning >1 ledger under Option A) | In one Java `@Transactional` DB transaction: lock all affected original rows across ledgers in deterministic order (`portfolio_transactions` -> `trade_transactions` -> `paper_transactions`, ordered by `id ASC` to prevent deadlocks) -> validate non-reversal & unreversed state on each -> insert separately referenced `CORRECTION_REVERSAL` rows in each affected ledger sharing one `correlation_id` -> update every affected balance & P&L projection -> insert `audit_logs` trace -> commit all together or roll all back *(never auto-propagates silently; `DEPOSIT`/`WITHDRAWAL`/`MARGIN_LOCK`/`MARGIN_RELEASE` stay strictly `portfolio_transactions`-only unless an explicit operational incident spans another ledger)* |

---

## 9. Indexing, Audit FK Preservation & Scalability

### 9.1 Primary Index Catalogue
- **User ID**: `portfolios(user_id, account_scope)`, `strategies(owner_user_id, archived_at_utc)`, `notifications(user_id, deleted_at_utc, is_read, category, created_at_utc DESC)`
- **Strategy ID & Version**: `strategy_versions(lifecycle_state, strategy_id)`, `orders(trading_session_id)`, `positions(strategy_version_id, status)`
- **Instrument & Timeframe**: `historical_candles(instrument_id, timeframe, open_time_utc DESC)`, `funding_rate_records(instrument_id, funding_timestamp_utc DESC)`
- **Order Status & Exchange IDs**: `orders(status, created_at_utc DESC)`, `orders(exchange_account_id, instrument_id, status)`, `exchange_order_mappings(exchange_account_id, exchange_order_id)`, `order_fills(exchange_account_id, exchange_fill_id)`
- **Idempotency Keys**: `UNIQUE` on `signals`, `orders`, `order_fills`, `paper_orders`, `trade_transactions`, `portfolio_transactions`, `fee_records`, `funding_records`, `realized_pnl_records`, `outbox_events`
- **Position Status, Timestamps, Daily P&L, Audit & FKs**: `positions(status, exchange_account_id, instrument_id)`, `daily_pnl(pnl_date, portfolio_id, settlement_currency)`, `audit_logs(event_type, occurred_at_utc DESC)`, `audit_logs(entity_type, entity_id, occurred_at_utc DESC)`, plus leading/explicit B-Tree indexes on every FK column.

### 9.2 Strict Audit FK Integrity & Non-Partitioning Policy
- **Strict FK Preservation on `audit_logs`**: `audit_logs.actor_user_id -> users.id (ON DELETE RESTRICT)` is **strictly retained**. `audit_logs` is **NOT** partitioned, and its FK is never removed merely to permit MySQL range partitioning.
- **Cold-Archive Alternative for `audit_logs`**: Once `audit_logs` ages beyond hot query window (e.g., `2–3 years`), a signed, SHA-256 checksummed batch archive process exports older immutable rows to cold compressed Parquet/JSON object storage and prunes exported windows cleanly inside controlled maintenance batches.
- **Optional Partitioning Limited to FK-Free Telemetry/Archive Tables**: Partitioning is optional and restricted exclusively to FK-free operational logs/archives (`system_events`, `service_health_events`) or offline archive tables with zero FKs. All core financial/strategy/audit tables (`orders`, `order_fills`, `positions`, `daily_pnl`, `portfolios`, `users`, `strategy_versions`, `audit_logs`) remain unpartitioned to preserve full InnoDB FK enforcement.

---

## 10. Notifications Persistence & Security Architecture

### 10.1 Transient WebSocket vs. Persisted Notifications
- **Durable Record**: All alerts (`Critical`, `Warning`, `Informational`) persist in MySQL `notifications` prior to delivery.
- **Transient WebSocket Push**: Live STOMP/WS pushes are ephemeral and non-blocking (`WEBSOCKET` row in `notification_delivery_attempts` logged as `DELIVERED` or `DROPPED_OFFLINE`).
- **Reconnect Catch-Up**: On browser reload, disconnect recovery, or session change, the client queries persisted `notifications` (`IN_APP_POLL` REST catch-up) so zero critical alerts are lost when offline. No SMTP, email, browser push, or webhook channels are designed or active.

### 10.2 Database Security & Recovery
- **AES-256-GCM Envelope Encryption**: `encrypted_api_credentials` & `two_factor_credentials` store Vault/KMS-wrapped DEKs + GCM ciphertexts (`wrapped_dek`, `iv`, `auth_tag`, `vault_secret_path`); raw secrets never enter MySQL, logs, Python, or frontend.
- **Least-Privilege DB Accounts**: `algoforge_app_rw` (no `UPDATE`/`DELETE` on ledgers or `audit_logs`), `algoforge_quant_ro` (read-only market/strategy specs; blocked from IAM/credentials/orders), `algoforge_backup_ro`, and deploy-only `algoforge_migrator`.
- **Encrypted PITR Backups**: Automated encrypted snapshots + continuous `ROW`-format binary logs off-host with periodic restore + ledger balance reconciliation drills (`SUM(portfolio_transactions) == portfolio_balances.cash_balance`).
