# AlgoForge — Phase 16.4.2.7: Risk Policy & Calculation Audit

## 1. Authoritative Policy Values vs. Database Persistence

| Risk Parameter | Initial Simulation Default | Persistence Backing | Notes |
| :--- | :---: | :--- | :--- |
| Risk per trade | `0.5000%` | `risk_configurations.risk_per_trade_pct` | DB value loaded fail-closed (`RISK_CONFIGURATION_MISSING` if absent). |
| Daily loss entry-stop limit | `2.0000%` | `risk_configurations.daily_loss_limit_pct` | Triggers `DAILY_LOSS_AUTO` (`DAILY_LOSS_LIMIT`) at `>= 2%`. |
| Emergency-loss threshold | `3.0000%` | `risk_configurations.emergency_loss_limit_pct` | Must satisfy `emergency_loss_limit_pct >= daily_loss_limit_pct` (`chk_rc_thresholds`). |
| Maximum portfolio drawdown | `8.0000%` | `risk_configurations.max_portfolio_drawdown_pct` | Evaluated against snapshot-backed peak equity reference at `>= 8%`. |
| Maximum margin utilization | `30.0000%` | `risk_configurations.max_margin_utilization_pct` | Allows `<= 30.0000%` including active reservations; rejects `> 30%`. |
| Maximum single-instrument cap | `40.0000%` | `DefaultSimulationRiskPolicy` + `instrument_risk_limits.max_instrument_exposure_pct` | No dedicated column on `risk_configurations`; service takes `min(40%, instrumentLimit)`. |
| Maximum BTC + ETH combined cap | `60.0000%` | `DefaultSimulationRiskPolicy` | No dedicated column in `V6` DDL; enforced centrally in `PortfolioRiskManager`. |

- **Non-Overwrite Guarantee**: `RiskConfigurationService.initializePaperSimulationDefaults` refuses overwriting existing profiles (`DUPLICATE_RISK_PROFILE`), and `DefaultSimulationRiskPolicy.detectDiscrepancies` surfaces differences cleanly without altering user configuration.
- **Discrepancy Audit**: Updating a parameter (e.g., `riskPerTradePct = 0.7500%`) reports exact `policyDiscrepancies` on read and records full `previous_json`/`new_json` in `configuration_change_logs`.

---

## 2. Risk-Per-Trade & Contract Specification Discipline

In `PortfolioRiskManager.evaluateEntry`:
1. Validates positive `entryPrice`, positive `stopLossPrice`, and directional distance (`LONG`: `stopLoss < entry`; `SHORT`: `stopLoss > entry`).
2. Requires an active, non-expired `ExchangeContractSpecEntity` matching both `instrument` and `portfolio.reportingCurrency`.
3. Never fabricates multipliers or tick sizes:
   - Unverified (`specVerified == false`) or missing contract specs are rejected cleanly (`CONTRACT_SPEC_UNVERIFIED`, `liquidationCalculationVerified = false`) unless explicitly simulating in `PAPER` mode with an existing spec row (`ESTIMATED_ALLOW_UNVERIFIED_SPEC`).
4. Uses pure `BigDecimal` (`scale 8` money, `scale 6` slippage bps):
   $$\text{ProposedRiskAmount} = |P_{\text{entry}} - P_{\text{stop}}| \times Q \times M_{\text{contract}} + \text{Fee}_{\text{est}} + \frac{\text{Notional} \times \text{Slippage}_{\text{bps}}}{10000}$$
   Rejects with `RISK_PER_TRADE_BUDGET_EXCEEDED` when $\text{ProposedRiskAmount} > \text{Equity} \times \frac{\text{riskPerTradePct}}{100}$.

---

## 3. Daily P&L & Drawdown Anti-Double-Counting Guarantees

- **Daily Accounting**: Uses `[00:00:00 Asia/Kolkata, +1 day 00:00:00 IST)` (`18:30:00Z` UTC prior day) via `PortfolioRiskMetricsCalculator.computeSnapshot`, applying Phase `16.2` `DailyNetPnl = RealizedGross + (UE_EOD - UE_SOD) - PostedTradingFees + PostedFundingSigned`, strictly excluding `DEPOSIT`/`WITHDRAWAL`.
- **Current Equity Without Double Counting**: `currentEquity = ledgerDerivedCashBalance + latestPerPositionUnrealizedGross`. Because ledger `cashBalance` already incorporates cumulative realized P&L, fees, and funding, adding only `unrealizedGrossEod` prevents double counting realized gains/losses.
- **Drawdown Peak Reference**: Uses `MAX(total_equity_reporting)` across bounded `portfolio_snapshots` slices (`peakEquitySource = "PORTFOLIO_SNAPSHOTS"`). When zero snapshots exist, falls back transparently to net capital contributed only if trading losses occurred (`CAPITAL_BASIS_FALLBACK_NO_SNAPSHOTS`) or reports `INSUFFICIENT_SNAPSHOT_HISTORY` without fabricating snapshot rows.
