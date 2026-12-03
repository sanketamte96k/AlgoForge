# AlgoForge — Phase 16.4.2.6: P&L & Accounting Audit

## 1. Arithmetic & Scale Discipline

- **Zero Floating-Point Types**: All monetary, margin, quantity, price, FX rate, and percentage calculations in Domain H use `java.math.BigDecimal` with explicit precision/scale enforcement:
  - Monetary & P&L fields: `scale <= 8` verified by `PortfolioAccountingSupport.scaleMoney` (`DECIMAL(24,8)` in MySQL `V6`/`V7`/`V8`/`V9`).
  - Allocation weights & leverage: `scale <= 4` verified by `PortfolioAccountingSupport.scaleWeight` (`DECIMAL(10,4)`).
  - FX conversion rate (`fx_rate_to_reporting`): `scale <= 10` (`DECIMAL(20,10)`), product rounded `HALF_UP` to `scale 8` (`amount_reporting_equiv`).
  - Unit tests in [PortfolioAccountingSupportUnitTest.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/test/java/com/algoforge/service/portfolio/PortfolioAccountingSupportUnitTest.java) verify rejection of over-scale inputs (`scale > 8` money, `scale > 4` weight) instead of silent truncation.

---

## 2. Entry Semantics & Trading-P&L Classification

Checked before persistence in `PortfolioLedgerService.validateEntrySemantics` (aligned with `V6` CHECK constraints `chk_ptran_entry_semantics`, `chk_ptran_rev_pairing`, `chk_ptran_rev_dimensions`):

| Entry Type | Cash Sign Rule | Margin Delta Rule | `counts_toward_trading_pnl` |
| :--- | :--- | :--- | :--- |
| `DEPOSIT` | `> 0` | `= 0` | `false` |
| `WITHDRAWAL` | `< 0` | `= 0` | `false` |
| `MARGIN_LOCK` | `= 0` | `> 0` | `false` |
| `MARGIN_RELEASE` | `= 0` | `< 0` | `false` |
| `REALIZED_GROSS_PNL` | Any (`<= 0` or `> 0` or `0`) | `= 0` | `true` |
| `FEE` | Any (zero allowed, e.g., `$0.00000000` fee-free/rebate) | `= 0` | `true` |
| `FUNDING` | Any (zero allowed) | `= 0` | `true` |
| `CORRECTION_REVERSAL` | Negation of reversed row | Negation of reversed row | Inherits reversed entry's trading-P&L classification |

---

## 3. Phase 16.2 IST (`00:00:00 Asia/Kolkata`) Daily P&L Verification

Implemented in [DailyPnlService.java](file:///c:/Study%20Roadmap/PROJECTS/SignalForge-Crypto/backend/src/main/java/com/algoforge/service/portfolio/DailyPnlService.java):

1. **Exact UTC Window Calculation**:
   - `windowStartUtc = istDate.atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant()`
   - `windowEndExclusiveUtc = istDate.plusDays(1).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant()`
   - Example verified in both unit and integration tests for `2026-06-10 IST`:
     - `windowStartUtc = 2026-06-09T18:30:00Z`
     - `windowEndExclusiveUtc = 2026-06-10T18:30:00Z`
     - Transaction at `2026-06-09T18:29:59Z` is strictly excluded from `2026-06-10 IST` and attributed to `2026-06-09 IST`; transaction at `2026-06-09T18:30:00Z` is strictly included in `2026-06-10 IST`.
2. **Exact Phase 16.2 Daily Net P&L Formula**:
   $$\text{DailyNetPnl} = \text{RealizedGross} + (\text{UE}_{\text{EOD}} - \text{UE}_{\text{SOD}}) - \text{PostedTradingFees} + \text{PostedFundingSigned}$$
   - `FEE` cash debits (`signed_amount_settlement = -15.00`) contribute `+15.00` to `postedTradingFees`, subtracting `15.00` once in `- PostedTradingFees`.
   - `UE_SOD` and `UE_EOD` aggregate deduplicated latest `unrealized_pnl_snapshots` per `(position_id / paper_position_id)` as-of `windowStartUtc` and `windowEndExclusiveUtc`.
   - `DEPOSIT` and `WITHDRAWAL` cash transfers inside the IST window are excluded from `DailyNetPnl` and reported separately in `netCapitalFlowsExcluded` (`5000.00000000` verified in integration test).
