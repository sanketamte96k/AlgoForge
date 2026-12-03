# ALGOFORGE — PHASE 16.4.2.8 EXECUTION SIMULATOR AUDIT

**Phase:** 16.4.2.8
**Component Audited:** `PaperExecutionSimulator`, `PaperTradingSupport`
**Audit Verdict:** PASS WITH OBSERVATIONS

---

## 1. Deterministic Explicit-Observation Design

The simulator (`PaperExecutionSimulator`) never invents prices, never defaults missing fee schedules or funding rates, and never reads external live exchange feeds. Every simulation call requires explicit `SimulatedMarketObservationInput` (`bidPrice`, `askPrice`, `markPrice`, optional `availableLiquidityQty`, `observedAtUtc`) and `SimulationCostAssumptionsInput` (`configuredFeeRateBps`, `configuredSlippageBps`, `feeRole`).

| Control | Implementation | Verified Behavior |
| :--- | :--- | :--- |
| Supported Assets Allowlist | `PaperTradingSupport.isSupportedPaperAsset` | Restricts trading to supported `BTC*`, `ETH*`, and `PAXG*` instruments; non-allowlisted assets (`SOLUSD`, `DOGEUSD`) or disabled assets fail with `422 UNSUPPORTED_PAPER_INSTRUMENT`. |
| Future Look-Ahead Guard | `validateMarketObservation` | Rejects `observedAtUtc > nowUtc` with `422 FUTURE_MARKET_DATA_FORBIDDEN`. |
| Stale Market Data Guard | `validateMarketObservation` | Rejects `Duration.between(observedAtUtc, nowUtc).getSeconds() > maxMarketDataAgeSeconds` (`60s` default) with `422 STALE_MARKET_DATA`. |
| Pre-Order Look-Back Guard | `validateMarketObservation` | During execution, rejects `observedAtUtc < order.createdAtUtc` with `422 STALE_MARKET_DATA_FOR_ORDER`. |
| Inverted Book Spread Guard | `validateMarketObservation` | Rejects `bid <= 0`, `ask <= 0`, `mark <= 0`, or `ask < bid` with `422 INVALID_MARKET_SPREAD` / `INVALID_MARKET_DATA`. |
| Slippage Application | `determineExecutionPrice` | For `MARKET` / `STOP_MARKET`: `LONG` fills at `ask * (1 + bps/10000)` scaled to 8 decimals; `SHORT` fills at `max(0.00000001, bid * (1 - bps/10000))`. |
| Limit Crossing Semantics | `determineExecutionPrice` | For `LIMIT` / `STOP_LIMIT`: `LONG` requires `ask <= limit` (`min(ask, limit)`), `SHORT` requires `bid >= limit` (`max(bid, limit)`), otherwise fails with `422 LIMIT_PRICE_NOT_CROSSED`. |
| Stop Trigger Verification | `determineExecutionPrice` | `STOP_MARKET` verifies `LONG` `mark >= requestedPrice` and `SHORT` `mark <= requestedPrice`, else `422 STOP_PRICE_NOT_TRIGGERED`. |
| PartialLiquidity Capping | `determineFillQuantity` | Caps fill quantity at `min(remainingQuantity, availableLiquidityQty, maxFillQty)` scaled to 12 decimals (`RoundingMode.DOWN`). |
| Strategy Eligibility Guard | `enforceStrategyEligibleForPaper` | Requires owner match, unarchived strategy, `isImmutable = true`, and `lifecycleState = PAPER_TRADING`. |

## 2. Idempotent Replay Before Liquidity Check

During Phase `16.4.2.8` testing, replaying `/simulate` with the same `fillIdempotencyKey` on an already `FILLED` order initially threw `NO_SIMULATED_LIQUIDITY` because `remainingQuantity` had reached `0`. `PaperExecutionSimulator` now invokes `PaperFillService.tryReplayExistingFill` after validating market observation and price calculation and before `determineFillQuantity`, ensuring identical retries return `200 OK` with the stored fill while conflicting parameters (`maxFillQty` or resolved `fillPrice` mismatch) return `409 DUPLICATE_FILL_IDEMPOTENCY`.
