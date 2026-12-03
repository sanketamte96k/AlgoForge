# ALGOFORGE — PHASE 16.4.2.8 PAPER P&L & DUAL-LEDGER AUDIT

**Phase:** 16.4.2.8
**Components Audited:** `PaperPositionService`, `PaperFillService`, `PaperTradingMetricsService`, `PaperTradingReconciliationService`
**Audit Verdict:** PASS

---

## 1. Position Lifecycle & P&L Accuracy

1. **Opening & Scaling (`applyFillToPosition`):**
   - Creates `PaperPositionEntity` exclusively in `paper_positions` (`AccountScope.PAPER`), never touching live `positions`.
   - On subsequent same-direction fills, computes exact weighted-average `entryPrice`:
     `(oldQty * oldEntryPrice + fillQty * fillPrice) / (oldQty + fillQty)` (8 decimal places, `HALF_UP`; verified in integration test: `0.02 @ 50050 + 0.015 @ 50800 + 0.015 @ 51200 = 0.05 @ 50620.00000000`).
2. **Partial & Full Closing (`reduceOrClosePosition`):**
   - Computes incremental gross realized P&L: `(exitPrice - entryPrice) * fillQty` for `LONG`, `(entryPrice - exitPrice) * fillQty` for `SHORT`.
   - Releases only the closing portion's locked margin (`fillQty * entryPrice / leverage`), clearing any residual rounding dust solely when `paperPositionRepository.countByPortfolio_IdAndStatusIn(..., [OPEN]) == 0`. This preserves locked margin belonging to concurrent open positions on other instruments.
   - Updates `unrealizedGrossPnl` to remaining open unrealized (or `0.00000000` on `CLOSED`) and persists an updated `UnrealizedPnlSnapshotEntity` so `DailyPnlService` (`EOD - SOD`) never retains stale positive unrealized P&L for closed positions.
   - Writes `RealizedPnlRecordEntity` (`paperPosition` populated, `position` `null` per `chk_rpr_pos_xor`).

## 2. Explicit Fee, Funding & Dual-Ledger Synchronization

| Posting Type | Portfolio Ledger (`portfolio_transactions`) | Paper Ledger (`paper_transactions`) | Supporting Audit Table |
| :--- | :--- | :--- | :--- |
| Simulated Fee (`PaperFillService`) | `PortfolioTransactionEntryType.FEE` (`-simulatedFee`) | `PaperTransactionType.FEE` (`-simulatedFee`, `countsTowardTradingPnl=true`) | `fee_records` (`paper_order_id`, `paper_order_fill_id`) |
| Realized Gross P&L (`PaperPositionService`) | `PortfolioTransactionEntryType.REALIZED_GROSS_PNL` | `PaperTransactionType.REALIZED_GROSS_PNL` (`countsTowardTradingPnl=true`) | `realized_pnl_records` (`paper_position_id`) |
| Explicit Funding (`PaperPositionService`) | `PortfolioTransactionEntryType.FUNDING` | `PaperTransactionType.FUNDING` (`countsTowardTradingPnl=true`) | `funding_records` (`paper_position_id`) |
| Margin Lock / Release (`PaperPositionService`) | `MARGIN_LOCK` / `MARGIN_RELEASE` | N/A (`PaperTransactionType` holds P&L/cash items only) | `portfolio_balances.locked_margin` |

- Funding idempotency: Replaying `applyFundingSettlement` with identical `(positionUuid, idempotencyKey, fundingRate, signedFundingAmount)` returns `200 OK` without duplicate rows; conflicting payloads return `409 Conflict` (`DUPLICATE_FUNDING_SETTLEMENT`).
- `PaperTradingReconciliationService` verifies `paper_transactions` totals against `portfolio_transactions` totals for `FEE`, `REALIZED_GROSS_PNL`, and `FUNDING` (accounting for `CORRECTION_REVERSAL`), confirming exact parity down to `1e-8`.
- `PaperTradingMetricsService` delegates IST-aligned Daily Net P&L (`00:00:00 Asia/Kolkata`) directly to `DailyPnlService` and persists virtual snapshots to `paper_portfolio_snapshots`.
