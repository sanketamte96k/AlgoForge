# Phase 17.1 — Multi-Strategy Research & Selection Engine Architecture

- **Date:** 2026-12-19 (Asia/Kolkata)
- **Project:** AlgoForge (`C:\Study Roadmap\PROJECTS\SignalForge-Crypto\`)
- **GitHub:** `https://github.com/sanketamte96k/AlgoForge`
- **Git Baseline:** `main` @ `40d2f8d4c183fdfd3459178a03c693b987833a1f`
- **Phase Scope:** Architecture & Design ONLY (zero strategy code implemented, zero migrations created/applied, `V1`–`V19` untouched, `algoforge_dev` untouched)

---

## 1. Executive Summary

AlgoForge already possesses a strong, safety-hardened single-strategy infrastructure across MySQL (`V1`–`V19`), Java Spring Boot (strategy CRUD/immutability, risk controls, backtest orchestration, 4-stage qualification, forward paper trading, dual-ledger accounting), Python FastAPI (`IndicatorService`, `StrategyEvaluator`, `BacktestSimulatorService`, `WalkForwardSimulatorService`), and React/TypeScript (`StrategiesPage`, `ResearchLabPage`, `BacktestingPage`, `StrategyValidationPage`, `PaperTradingPage`, Net P&L chart-only UI).

Phase 17 extends this foundation into a **Multi-Strategy Research, External Discovery, Independent Verification & Selection Engine** without duplicating existing backtesting, qualification, or ledger engines. The architecture covers:

1. **Five Native Strategy Archetypes** (Trend Following, Trend Pullback, Breakout, Mean Reversion, Momentum) built on an extended declarative, immutable, hash-verified DSL (supporting exit rules, trailing ATR stops, time stops, and leakage-free multi-timeframe alignment).
2. **External Strategy Registry & Quarantine Discovery**, treating all external metrics (e.g., third-party XRP directional strategies) strictly as `UNVERIFIED` until converted into reproducible AlgoForge DSL/plugin specs and independently reproduced on verified historical data.
3. **Controlled Instrument Onboarding Policy**, preserving the current approved universe (`BTCUSD`, `ETHUSD`, `PAXGUSD` on Delta Exchange India) and requiring explicit exchange contract verification and governance approval before any new instrument (such as `XRPUSD`) can enter historical research.
4. **Fair Multi-Stage Strategy Comparison & Ranking**, synthesizing cost-adjusted reproduced historical, OOS, walk-forward, and forward paper evidence while enforcing a hard separation between analytical ranking and qualification/live approval.
5. **Unchanged Risk, Qualification & Execution Authority**, keeping Java Spring Boot authoritative for risk/accounting/qualification/deployment, preserving all Phase 16.4.3.7/16.4.3.24/16.4.3.25 gates (`60 days`, `50 closed trades`, `PF >= 1.5000`, `DD <= 8.0000%`, positive expectancy, `BALANCED` reconciliation, `0` critical violations, anti-self-approval, 2FA), and keeping Delta Exchange private APIs, Delta public market data, Redis, and LIVE execution disabled.

---

## 2. Existing Architecture Assessment & Reuse Matrix

### 2.1 Reusable Existing Components (Must Not Be Duplicated)

| Layer | Existing Component | Verified Capabilities Reused in Phase 17 |
|---|---|---|
| **Strategy Core (`V3`, `V11`)** | `strategies`, `strategy_versions`, `strategy_parameters`, `strategy_instruments`, `strategy_timeframes`, `strategy_indicators`, `strategy_lifecycle_events`, `strategy_deployment_records`; `StrategyService`, `StrategyVersionService`, `StrategyLifecycleService`, `StrategyController` | Immutable SHA-256 locked specs (`chk_sv_immutable_lock`), monotonic `version_number` & `version_semver`, canonical `strategies -> strategy_versions` row locking, append-only lifecycle audit trail. |
| **Instrument & Market Data (`V2`, `V14`, `V15`)** | `exchanges`, `instruments`, `exchange_contract_specs`, `historical_candles`, `historical_data_jobs`; `MarketDataInstrumentCatalog`, `MarketDataInstrumentRegistryService`, `HistoricalGapTrackingService` | Delta Exchange India contract metadata (`contract_multiplier`, `tick_size`, `lot_size`, `min_order_qty`, margin rates), closed-only candle queries, `CLEAN`/`INTERPOLATED_DISABLED_GAP`/`SUSPECT` quality flags, persistent gap tracking. |
| **Python Quant Engine (`python-engine/`)** | `IndicatorService` (`EMA`, `SMA`, `RSI`, `ATR`, `ADX`, `BBANDS`, `RVOL`, `SWING`), `StrategyEvaluator`, `BacktestSimulatorService`, `WalkForwardSimulatorService` | Exact `Decimal` calculations, warm-up bar guards, bar `t-1 -> t` crossover checks, `NEXT_BAR_OPEN` execution timing, `CONSERVATIVE_STOP_FIRST` intrabar conflict rule, maker/taker bps fees, slippage, 8h funding, lot quantization, virtual ₹10,000 ledger. |
| **Backtest Orchestration (`V4`, `V16`)** | `BacktestExecutionService`, `BacktestQueryService`, `PythonQuantEngineClient`; `backtest_runs`, `backtest_trades`, `backtest_metrics`, `backtest_risk_events`, `walk_forward_runs`, `out_of_sample_results` | Out-of-transaction Python calls, completion immutability triggers (`trg_btt_no_update_after_complete`, `trg_btm_no_update_after_complete`), existing `compareRuns` read base. |
| **Qualification & Paper Ops (`V5`, `V17`–`V19`)** | `AcceptanceGateEvaluator`, `StrategyQualificationService`, `PaperTradingService`, `PaperTradingReconciliationService`, `PortfolioLedgerService` | Four-stage gates (`60d`, `50` closed trades, `PF >= 1.50`, `DD <= 8%`, `WF >= 2` folds & `>= 60%` pass ratio), `REPEATABLE_READ` MVCC snapshot + `CONNECTION_ID()` verification, server `PAPER_INITIAL_CAPITAL` evidence, anti-self-approval, 2FA. |
| **Frontend (`src/`)** | `StrategiesPage.tsx`, `ResearchLabPage.tsx`, `BacktestingPage.tsx`, `StrategyValidationPage.tsx`, `NetPnlChart.tsx` | Net P&L + drawdown chart-only policy (no candlestick/OHLC charts), RBAC-aware data states, IST timestamps, INR currency formatting. |

### 2.2 Identified Architectural Gaps Requiring Phase 17 Extensions

1. **Strategy Categorization & Native Templates:** `strategies` and `strategy_versions` lack `strategy_origin` (`NATIVE`, `EXTERNAL_IMPORT`), `strategy_archetype` (`TREND_FOLLOWING`, `TREND_PULLBACK`, `BREAKOUT`, `MEAN_REVERSION`, `MOMENTUM`, `CUSTOM`), parameter-bound schema descriptors, and native template catalogs.
2. **DSL Exit, Stop & Multi-Timeframe Gaps (`python-engine/app/schemas/strategy.py`):**
   - `StrategyDefinition` currently supports entry `longRules`/`shortRules` (`AND` conjunction) with static `stopAtrMultiplier` and `targetRiskRewardRatio`, but lacks **indicator-driven exit rules** (`longExitRules` / `shortExitRules`), **trailing ATR stops**, **time-based exits (`maxHoldingBars`)**, and **per-rule `OR` group composition** needed by Mean Reversion and Trend Following exits.
   - `StrategyEvaluator` rejects indicators whose `timeframe != execution_timeframe`, so **higher-timeframe (`HTF_REGIME`) context** (e.g., 4h/1d trend filter for a 15m/1h Trend Pullback strategy) requires leakage-free closed-HTF-bar alignment (`htfCandle.closeTimeUtc <= primaryCandle.closeTimeUtc`).
   - `IndicatorService` already covers `EMA`, `SMA`, `RSI`, `ATR`, `ADX` (`.adx`, `.plus_di`, `.minus_di`), `BBANDS` (`.upper`, `.middle`, `.lower`, `.bandwidth`, `.percent_b`), `RVOL`, and `SWING` (`.high`, `.low`, strict `[t-period .. t-1]` lookback). Additive deterministic indicators (`ROC`, `DONCHIAN` alias or `EMA` slope, `VWAP` rolling/session if needed) should use the same exact `Decimal` pipeline.
3. **External Strategy Discovery & Quarantine Registry:** No schema or workflow exists for external candidate metadata, URL/provider attribution, claimed vs. reproduced metrics segregation, repainting/lookahead audit checklists, or `UNVERIFIED` -> `REPRODUCED` / `REJECTED` verification tracking.
4. **Controlled Instrument Onboarding (`XRPUSD`):** `MarketDataInstrumentCatalog` (Java) and `ApprovedInstrument` (Python) currently hardcode `BTC`, `ETH`, `PAXG`. Extending beyond these 3 requires a governance-approved registry workflow rather than silent symbol expansion.
5. **Cross-Strategy Multi-Stage Ranking Engine:** No ranking/scoring service aggregates reproduced IS, OOS, walk-forward, paper telemetry, risk violations, and cost drag across competing native and external strategies.

---

## 3. Multi-Strategy Component Architecture

```mermaid
flowchart TB
    subgraph UI["React / TypeScript Research & Strategy UI (Net P&L Only)"]
        SUI["Strategies Catalog & Native Builder"]
        EUI["External Discovery & Verification Queue"]
        CUI["Cross-Strategy Comparison & Ranking"]
        VUI["Validation, Paper Ops & Independent Review"]
    end

    subgraph JAVA["Java Spring Boot (Authoritative Governance, Risk, Accounting & Lifecycle)"]
        SREG["Native & Versioned Strategy Registry Service"]
        EREG["External Strategy Discovery & Quarantine Service"]
        INST["Controlled Instrument Onboarding Governance Service"]
        ORCH["Multi-Strategy Backtest, OOS & WF Orchestrator"]
        VER["Independent Verification & Bias Audit Coordinator"]
        RANK["Multi-Stage Comparison & Ranking Service"]
        QUAL["StrategyQualificationService & AcceptanceGateEvaluator"]
    end

    subgraph PY["Python FastAPI Quantitative Engine (Stateless Research & Signal Compute)"]
        IND["IndicatorService + HTF Closed-Bar Aligner"]
        EVAL["StrategyEvaluator DSL v2 + Leakage/Repaint Auditor"]
        SIM["BacktestSimulatorService (Event-Driven + Vectorized Filter)"]
        WFS["WalkForwardSimulatorService"]
    end

    subgraph DB["MySQL 8.0+ Persistence (V1-V19 + Additive V20+)"]
        MD["historical_candles / exchange_contract_specs"]
        STR["strategies / strategy_versions / external_strategy_candidates"]
        BTD["backtest_runs / walk_forward_runs / verification_runs / rankings"]
        VAL["validation_runs / paper_operation_evidence / paper_positions"]
    end

    SUI --> SREG
    EUI --> EREG
    CUI --> RANK
    VUI --> QUAL
    EREG --> INST
    EREG --> VER
    SREG --> ORCH
    VER --> ORCH
    ORCH --> PY
    PY --> EVAL
    EVAL --> IND
    ORCH --> BTD
    VER --> BTD
    RANK --> BTD
    RANK --> VAL
    QUAL --> BTD
    QUAL --> VAL
    INST --> MD
```

---

## 4. Five Initial Native Strategies

All five native strategies are defined as **declarative, parameterized, versioned specifications (`StrategyDefinition` DSL v2)** stored in `strategy_versions` with locked `spec_sha256`. **No profitability or performance numbers are claimed prior to independent testing.** All numeric thresholds below are configurable bounded parameters, never magic hardcoded numbers, and all position sizes use Java risk caps (`maxRiskPerTradePct` <= 0.50%, `maxDailyLossPct` = 2.00%, `maxDrawdownPct` = 8.00%, `maxLeverage` <= 5.00x).

### Common Position Sizing & Execution Guardrails Across All Five Strategies
- **Execution Timing:** Signal computed strictly on closed candle `t` close; execution simulated at `NEXT_BAR_OPEN` (`t+1` open) with maker/taker fee bps, slippage bps, and 8h funding accruals.
- **Position Sizing Inputs:** Equity `E`, risk-per-trade fraction `r` (default `0.0050`), stop distance `d = |entry - stopLoss|`, contract multiplier `M`, lot size `L`, min order qty `Q_min`, leverage cap `Lev_max`, and instrument/correlation exposure caps (40% single-instrument, 60% combined BTC+ETH). Raw qty `Q_raw = (E * r) / (d * M)`, floored to `L`, clamped by margin/leverage limits, rejected if `< Q_min` or `d <= 0`.
- **Mandatory Invalid Signal Conditions (Shared):** Missing/non-closed candles, `QUALITY_FLAG != CLEAN`, stale feed, active risk lock / daily loss breach / emergency halt, warm-up bars unsatisfied, `ATR == 0` or `stopDistance <= 0`, or insufficient available margin.

---

### Strategy 1 — Trend Following

- **Trading Hypothesis:** Sustained directional moves in crypto futures persist due to institutional accumulation, funding-driven trend cascades, and slow narrative repricing; capturing the core middle of medium-to-long trends with trailing ATR stops and asymmetric winners offsets frequent small whipsaw losses in sideways markets.
- **Market Conditions:** Strong directional expansion regimes (`ADX >= threshold`, cleanly ordered fast/slow moving averages); performs poorly in tight mean-reverting chop.
- **Required Indicators:** Fast `EMA` (e.g., `20`), Slow `EMA` (e.g., `50`), Trend Regime `EMA` on `HTF_REGIME` (`200`), `ADX(14)` (`adx`, `plus_di`, `minus_di`), `ATR(14)`, `RVOL(20)`.
- **Entry Conditions:**
  - *LONG:* `close > htf_ema200`, `ema_fast > ema_slow` (with fresh crossover or sustained separation), `adx14.adx >= minAdxEntry` (e.g. `22`), `adx14.plus_di > adx14.minus_di`, `rvol20 >= minRvol` (e.g. `1.0`).
  - *SHORT:* Symmetric inverse (`close < htf_ema200`, `ema_fast < ema_slow`, `adx14.adx >= minAdxEntry`, `adx14.minus_di > adx14.plus_di`, `rvol20 >= minRvol`).
- **Exit Conditions:** Opposite EMA trend cross (`ema_fast CROSSES_BELOW ema_slow` for LONG), OR trailing stop hit, OR HTF regime flip (`close < htf_ema200`).
- **Stop-Loss Logic:** Initial stop `entry +/- atrStopMult * ATR(14)` (bounded `[1.5, 4.0]`); after `+1.0R` unrealized gain, activate Chandelier/ATR trailing stop tracking favorable excursion `highest_close - trailAtrMult * ATR(14)` (never widens).
- **Position Sizing Inputs:** Equity, risk fraction (`0.25%`–`0.50%`), initial `atrStopMult * ATR(14)`, `contractMultiplier`, `lotSize`, leverage limit.
- **Strategy-Specific Invalid Signal Conditions:** Over-extended bar (`|close - ema_fast| > maxExtensionAtr * ATR(14)` chasing parabolic blow-off), or `ADX` collapsing below `minAdxExit`.
- **Supported Timeframes:** Primary `1h`, `4h`, `1d`; optional `HTF_REGIME` (`4h` or `1d` strictly higher than primary).
- **Required Historical Data:** Continuous closed OHLCV candles across both primary TF (`>= 250` warm-up bars + full test window) and `HTF_REGIME` (`>= 250` HTF bars), plus historical funding rates.
- **Expected Weaknesses:** High whipsaw rate and consecutive small losses during multi-month range-bound compression; delayed exits giving back peak unrealized profit during V-reversals.
- **Potential Overfitting Risks:** Over-tuning dual EMA periods `(fast, slow)` and `ADX` cutoffs to specific 2023–2025 BTC rallies; fitting `trailAtrMult` too tightly to historical volatility clusters.
- **Backtesting Requirements:** Multi-year coverage across both bull expansion and sideways chop; zero-gap HTF/LTF alignment; funding-rate sensitivity (holding multi-day leveraged longs in high-funding regimes).

---

### Strategy 2 — Trend Pullback

- **Trading Hypothesis:** Within an established higher-timeframe trend, short-term profit-taking creates temporary counter-trend retracements toward dynamic moving-average value zones; entering when momentum turns back in the primary trend direction yields tighter stops and higher reward-to-risk than chasing breakouts.
- **Market Conditions:** Established primary trend (`HTF_REGIME` directional bias + `ADX >= minAdx`) accompanied by temporary 2–8 bar counter-trend pullback (`RSI` dip without structural breakdown).
- **Required Indicators:** `HTF_REGIME` `EMA(50)` & `EMA(200)`, Primary `EMA(21)`, `EMA(50)`, `RSI(14)`, `ADX(14)`, `ATR(14)`, `SWING(10)` (`swing.high`, `swing.low`), `RVOL(20)`.
- **Entry Conditions:**
  - *LONG:* `htf_ema50 > htf_ema200` and `primary close > ema50`; prior bar(s) `[t-lookback .. t-1]` pulled back into value (`low <= ema21 * (1 + bandTol)` and `rsi14 <= pullbackRsiHigh` e.g. `45` while remaining `> invalidationRsi` e.g. `30`); bar `t` confirms resumption (`close > ema21`, `close > open`, `rsi14 > rsi14[t-1]`, `rvol20 >= 0.9`).
  - *SHORT:* Symmetric inverse (`htf_ema50 < htf_ema200`, rally into `ema21` with `rsi14 >= 55`, bearish rejection close `< ema21`).
- **Exit Conditions:** Primary target `entry +/- targetRR * stopDistance` (bounded `[1.5, 4.0]`), OR trend invalidation (`close < ema50` for LONG), OR trailing ATR stop once `+1R` reached.
- **Stop-Loss Logic:** `min(swing10.low - bufferAtr * ATR(14), entry - minStopAtr * ATR(14))` (capped at `maxStopAtr * ATR(14)` to prevent oversized risk); inverse for SHORT.
- **Position Sizing Inputs:** Equity, risk fraction, swing/ATR stop distance, `contractMultiplier`, `lotSize`, leverage limit.
- **Strategy-Specific Invalid Signal Conditions:** Pullback penetrates deep structural support (`close < ema50` or `rsi14 < 30` indicating trend reversal rather than pullback), or pullback occurs on climactic spike volume (`rvol20 > maxPullbackRvol`, capitulation warning).
- **Supported Timeframes:** Primary `15m`, `30m`, `1h`, `4h`; `HTF_REGIME` `4h` or `1d`.
- **Required Historical Data:** Synchronized closed OHLCV on primary and HTF timeframes (`>= 250` HTF bars warm-up) + funding history.
- **Expected Weaknesses:** Missing runaway trends that never pull back cleanly; catching falling knives when a macro regime shift starts as what initially looks like a normal pullback.
- **Potential Overfitting Risks:** Over-constraining RSI pullback band (`[min, max]`) and EMA tolerances per asset (`BTC` vs `PAXG` have very different pullback depths).
- **Backtesting Requirements:** Strict next-bar-open fill simulation (`15m`/`1h` pullbacks often gap across news candles); verification across low-volatility (`PAXG`) and high-beta (`ETH`) pairs separately.

---

### Strategy 3 — Breakout

- **Trading Hypothesis:** Prolonged volatility compression builds resting stop-loss liquidity and pent-up directional order flow outside clear support/resistance ranges (`SWING` / Donchian / narrow Bollinger Bandwidth); high-relative-volume expansion beyond the range signals regime transition from balance to directional imbalance.
- **Market Conditions:** Transition from low-volatility consolidation (`BBANDS.bandwidth` below historical percentile/threshold) to volume-confirmed range expansion.
- **Required Indicators:** `SWING(20)` (strictly prior `[t-20 .. t-1]` `swing.high` & `swing.low`), `BBANDS(20, 2.0)` (`bandwidth`, `upper`, `lower`), `RVOL(20)`, `ATR(14)`, `ADX(14)`.
- **Entry Conditions:**
  - *LONG:* Recent prior bars exhibited range compression (`bb.bandwidth <= maxBandwidthPreBreakout` or prior `ATR` muted), bar `t` closes decisively above prior swing high (`close > swing20.high + breakBufferAtr * ATR(14)`), volume confirms (`rvol20 >= minBreakoutRvol` e.g. `1.5`), and directional momentum confirms (`adx14.plus_di > adx14.minus_di`).
  - *SHORT:* Symmetric breakdown (`close < swing20.low - breakBufferAtr * ATR(14)`, `rvol20 >= minBreakoutRvol`, `adx14.minus_di > adx14.plus_di`).
- **Exit Conditions:** Trailing ATR stop (`highest_close - trailAtrMult * ATR`), OR failed-breakout re-entry invalidation (close falls back inside range midpoint `bb.middle` within `N` bars), OR optional target `R:R`.
- **Stop-Loss Logic:** Tighter of `entry - stopAtrMult * ATR(14)` and structural opposite pivot / mid-range (`bb.middle`), bounded `[1.0, 3.0] * ATR(14)`.
- **Position Sizing Inputs:** Equity, risk fraction, volatility-scaled stop distance, `contractMultiplier`, `lotSize`, liquidity/slippage bps budget.
- **Strategy-Specific Invalid Signal Conditions:** Wide breakout candle exceeding `maxBreakoutBarAtr * ATR(14)` (poor fill R:R / exhaustion wick), OR breakout without relative volume expansion (`rvol20 < minBreakoutRvol`, high fakeout probability).
- **Supported Timeframes:** Primary `15m`, `30m`, `1h`, `4h` (avoid `1m`/`5m` due to fee/slippage drag overwhelming breakout expectancy).
- **Required Historical Data:** High-integrity closed OHLCV (`CLEAN` candles mandatory; missing bars invalidate `SWING` lookback boundaries) and realistic slippage stress assumptions.
- **Expected Weaknesses:** Frequent stop-hunts and fakeouts in crypto liquidity sweeps (`wick-and-reverse` bars); higher effective slippage on breakout open bar `t+1`.
- **Potential Overfitting Risks:** Tuning `swing` lookback (`15` vs `20` vs `30`), `bandwidth` cutoff, and `rvol` threshold on specific historical breakout clusters.
- **Backtesting Requirements:** Stress-test at 2x baseline slippage (`6 bps+`) and conservative intrabar stop-first policy (`CONSERVATIVE_STOP_FIRST`) since breakout bars exhibit large intrabar volatility.

---

### Strategy 4 — Mean Reversion

- **Trading Hypothesis:** In non-trending, range-bound regimes, short-term liquidity shocks and retail overreactions push price to statistical extremes outside dynamic equilibrium (`BBANDS` / `SMA` distance + extreme `RSI`); when directional trend strength (`ADX`) is low, price tends to revert toward the mean (`BBANDS.middle` / `SMA`).
- **Market Conditions:** Sideways/ranging market (`ADX < maxAdxRange`, e.g. `< 22`) with stable volatility; **explicitly disabled during strong trend expansion**.
- **Required Indicators:** `BBANDS(20, 2.0)` (`upper`, `middle`, `lower`, `percent_b`, `bandwidth`), `SMA(20)`, `RSI(14)`, `ADX(14)`, `ATR(14)`, `RVOL(20)`.
- **Entry Conditions:**
  - *LONG:* Range regime confirmed (`adx14.adx <= maxAdxRange`), oversold statistical extension (`close < bb.lower` or `bb.percent_b <= minPercentB`), oscillator exhaustion (`rsi14 <= oversoldRsi` e.g. `30`), and stabilization sign (`close > open` or `rsi14 > rsi14[t-1]`) without macro volatility blowout (`bb.bandwidth <= maxBandwidth`).
  - *SHORT:* Symmetric overbought extension (`adx14.adx <= maxAdxRange`, `close > bb.upper` or `bb.percent_b >= maxPercentB`, `rsi14 >= overboughtRsi` e.g. `70`, bearish stabilization).
- **Exit Conditions:** Mean target reached (`close >= bb.middle` for LONG, `close <= bb.middle` for SHORT), OR **time stop** (`holdingBars >= maxHoldingBars` e.g. `12`–`24` bars if reversion stalls), OR regime escape (`adx14.adx > regimeInvalidAdx` indicating trend breakout against position).
- **Stop-Loss Logic:** Catastrophe ATR stop `entry +/- stopAtrMult * ATR(14)` (bounded `[1.5, 3.5]`) — **never grid/martingale average down**.
- **Position Sizing Inputs:** Equity, reduced risk fraction (`0.25%`–`0.40%` recommended due to fat-tail breakout risk), ATR catastrophe stop distance, `contractMultiplier`, `lotSize`.
- **Strategy-Specific Invalid Signal Conditions:** Trending market (`adx14.adx > maxAdxRange`), volatility spike (`ATR` jump / extreme `rvol20 > panicRvolCap` suggesting news shock rather than normal range oscillation), or gap/incomplete candles.
- **Supported Timeframes:** Primary `15m`, `30m`, `1h`, `4h` (ideally `PAXGUSD` and range phases of `BTCUSD`/`ETHUSD`; lower TFs checked carefully against fee hurdle).
- **Required Historical Data:** Continuous closed OHLCV covering both range periods and sudden trend breakouts (`CLEAN` required so Bollinger/SMA dispersion isn't distorted by missing bars).
- **Expected Weaknesses:** Severe tail risk when a range abruptly transitions into a strong directional trend ("picking up pennies in front of a steamroller" if `ADX` gate lags); capped upside vs. stop distance reduces payoff ratio (relies on win rate).
- **Potential Overfitting Risks:** Optimizing `RSI` extreme cutoffs (`28` vs `32`) and `maxHoldingBars` on calm historical quarters; ignoring asymmetric crash tail risk in crypto.
- **Backtesting Requirements:** Must span sharp trend-breakout events (e.g., macro CPI/crash candles), disallow averaging down, test fee sensitivity (frequent round-trips), and enforce `CONSERVATIVE_STOP_FIRST`.

---

### Strategy 5 — Momentum

- **Trading Hypothesis:** Following significant price impulse and strong directional alignment across short-to-medium horizons, continuing order-flow imbalance and benchmark-chasing drive multi-bar follow-through even without waiting for a deep pullback; disciplined momentum decay exits capture acceleration legs while cutting stall-outs rapidly.
- **Market Conditions:** High-momentum directional regime with strong relative strength (`ROC` / `EMA` slope, elevated `ADX`, strong directional index spread, above-average participation `RVOL`).
- **Required Indicators:** Fast `EMA(12)`, Medium `EMA(26)`, `RSI(14)` (used as *momentum strength zone*, e.g. `55..78`, not overbought fade), `ADX(14)` (`adx`, `plus_di`, `minus_di`), `ATR(14)`, `RVOL(20)`, and `ROC` (Rate of Change — additive deterministic indicator `(close[t] - close[t-n]) / close[t-n] * 100`, or ratio vs `SMA`/`EMA`).
- **Entry Conditions:**
  - *LONG:* Positive momentum alignment (`ema12 > ema26` and `ema12 > ema12[t-1]`), positive directional impulse (`roc > minRocPct`), momentum strength confirmation (`rsi14 >= 55` and `rsi14 <= maxRsiExhaustion` e.g. `78`), strong trend velocity (`adx14.adx >= 25` and `adx14.plus_di > adx14.minus_di`), and volume surge (`rvol20 >= 1.25`).
  - *SHORT:* Symmetric downside momentum (`ema12 < ema26` and falling, `roc < -minRocPct`, `rsi14 <= 45` and `>= minRsiExhaustion` e.g. `22`, `adx14.adx >= 25` & `minus_di > plus_di`, `rvol20 >= 1.25`).
- **Exit Conditions:** Momentum exhaustion / fast-trend break (`close < ema12` or `ema12 CROSSES_BELOW ema26`), OR trailing ATR stop, OR `maxHoldingBars` velocity decay stop if P&L `< 0.5R` after `K` bars.
- **Stop-Loss Logic:** Initial stop `entry +/- atrStopMult * ATR(14)` (`[1.2, 2.5]` tighter than slow Trend Following), stepping up via trailing `ema12` / `ATR` trail once `+1.0R` is reached.
- **Position Sizing Inputs:** Equity, volatility-adjusted risk fraction (`ATR`-normalized), `contractMultiplier`, `lotSize`, max exposure & correlation guardrails (`BTC+ETH <= 60%`).
- **Strategy-Specific Invalid Signal Conditions:** Parabolic exhaustion (`rsi14 > maxRsiExhaustion` or `close - ema12 > climaxAtr * ATR(14)`), low volume divergence (`rvol20 < 1.0`), or active daily loss limit warning.
- **Supported Timeframes:** Primary `15m`, `30m`, `1h`, `4h`.
- **Required Historical Data:** Closed OHLCV + volume (`CLEAN` required for `RVOL` and `ROC`), funding rates.
- **Expected Weaknesses:** Sharp mean-reverting snapbacks ("whipsaw spikes") after macro announcements; sensitivity to taker fees and slippage during fast bars.
- **Potential Overfitting Risks:** Jointly optimizing `ROC` lookback, `RVOL` spike cutoff, and `RSI` upper exhaustion cap (`75` vs `80`) to filter out a handful of historical losing trades.
- **Backtesting Requirements:** High slippage sensitivity test (`+50%`/`+100%` taker slippage), no-lookahead verification on `ema12 > ema12[t-1]` and `RVOL`, strict separation of IS/OOS regimes.

---

## 5. External Strategy Registry & Discovery Design

### 5.1 Core Quarantine & Skepticism Principle

External strategies (whether shared on TradingView, GitHub, research blogs, or submitted internally from third parties — e.g., an **externally advertised XRP directional strategy**) enter AlgoForge in **strict `UNVERIFIED` quarantine**.

- **Zero Trust in External Claims:** Screenshots, marketer PnL tables, copied TradingView strategy-tester reports, or unverified "live track records" are stored strictly as `claimed_*` metadata with mandatory `claim_trust_status = 'UNVERIFIED'`. They can **never** unlock qualification gates, appear as verified metrics, or influence paper/live promotion.
- **Non-Executable Code Safety:** AlgoForge does **not** dynamically `eval()` or execute arbitrary uploaded Python/PineScript blobs inside production or research processes. External rules must be translated into reviewed, validated AlgoForge **DSL v2 specs** (or reviewed typed Python adapters registered inside a signed compile-time/release-controlled module), storing both the original source text/reference and the reviewed AlgoForge translation with SHA-256 checksums.

### 5.2 Stored Discovery & Verification Metadata

For every external candidate (`external_strategy_candidates`):
- **Identity & Provenance:** `candidate_uuid`, `strategy_name`, `description`, `developer_provider`, `source_type` (`GITHUB`, `TRADINGVIEW`, `PAPER`, `VENDOR`, `COMMUNITY`), `source_url_or_repo`, `source_commit_or_ref`, `imported_by`, `imported_at_utc`.
- **Rules & Mapping:** `original_rules_text` / `original_rules_format` (`PINE`, `PYTHON`, `PSEUDOCODE`, `JSON`), `exact_source_version`, `extracted_parameters_json`, `mapped_strategy_version_id` (nullable until translated/registered in `strategy_versions`), `supported_instruments_json`, `supported_exchanges_json`, `supported_timeframes_json`.
- **Quarantined External Claims (Always Marked `UNVERIFIED`):** `claimed_historical_metrics_json` (gross/net return, PF, DD, win rate, trade count, claimed dates), `claimed_live_metrics_json`, `claimed_fee_slippage_funding_json` (frequently missing/zero in marketing materials — explicitly flagged!), `evidence_documents_json` (immutable SHA-256 refs/hashes of archived PDFs/screenshots/exports), `data_provenance_note`.
- **Verification State & Decision:** `verification_status` (`DISCOVERED_UNVERIFIED`, `INSTRUMENT_BLOCKED`, `MAPPING_IN_PROGRESS`, `SPEC_LOCKED_PENDING_AUDIT`, `BIAS_AUDIT_FAILED`, `REPRODUCING`, `REPRODUCED_MATCHES_TOLERANCE`, `REPRODUCED_DIVERGED`, `REJECTED`), `rejection_reason`, `verified_by`, `verified_at_utc`.

### 5.3 Mandatory Independent Verification Pipeline (`DISCOVERED_UNVERIFIED` -> `REPRODUCED_*`)

An external candidate cannot move past verification unless ALL nine requirements pass:
1. **Complete Rule Extraction:** Exact entry, exit, stop, sizing, and timeframe rules extracted with zero discretionary "eyeballed" conditions.
2. **Reproducible Parameters:** Every tunable parameter declared explicitly in `strategy_parameters` with exact types/bounds and locked `spec_sha256`.
3. **Instrument & Exchange Eligibility Check:** All target instruments verified active and approved on Delta Exchange India (`BTCUSD`, `ETHUSD`, `PAXGUSD`; otherwise enters `INSTRUMENT_BLOCKED` — see Section 6).
4. **Historical Data Provenance Check:** Only verified AlgoForge `CLEAN` persisted `historical_candles` (with documented Delta Exchange India product ID, source, gap audit, and UTC timestamps) may be used — never user-uploaded unverified CSVs.
5. **No-Lookahead Static & Dynamic Audit:**
   - Static check: DSL validator forbids negative offsets, future bar fields, unclosed candle `allowIncompleteCandles=true`, or same-bar close fills (`executionTiming` must be `NEXT_BAR_OPEN`).
   - Dynamic prefix-invariance test: Run Python evaluator on candle prefixes `[0..k]` vs `[0..N]` and assert signals at bar `k` are bit-identical (proves zero future leakage).
6. **Repainting Check:** Verify closed-bar stability, `SWING`/`RVOL` strictly use `[t-period .. t-1]` baselines, and HTF indicators never peek into partially formed HTF candles.
7. **Fee, Slippage & Funding Accounting:** Re-simulate using AlgoForge realistic Delta India fee bps, slippage bps, contract multipliers, tick/lot rounding, and funding rates (exposing gross-only marketing illusions).
8. **Disjoint Out-of-Sample & Walk-Forward Validation:** Mandatory OOS test after claimed sample window + multi-fold Walk-Forward (`>= 2` folds).
9. **Independent Reproduction Report:** Persists delta between `claimed_*` and `reproduced_*` metrics (`REPRODUCED_MATCHES_TOLERANCE` vs `REPRODUCED_DIVERGED` if reproduced net PF/return collapses or rules were unreproducible -> `REJECTED`).

---

## 6. Instrument & Exchange Policy — XRP Onboarding Process

Current approved production/research universe: **`BTCUSD` (Product ID 27)**, **`ETHUSD` (Product ID 3136)**, **`PAXGUSD` (Product ID 123006)** on **Delta Exchange India**. **`XRP` / `XRPUSD` is NOT currently approved.**

No automated or silent expansion is allowed. Evaluating an external **XRP directional strategy** follows this strict gated workflow:

```mermaid
flowchart LR
    A["1. Register External XRP Candidate\n(status = INSTRUMENT_BLOCKED)"] --> B["2. Unauthenticated Public Delta API Check\nGET /v2/products for exact XRP contract"]
    B -->|Not active / missing| R["Reject or Keep Quarantined"]
    B -->|Found active contract| C["3. Verify Contract Specs\nproduct_id, tick_size, lot_size,\nmin_order_qty, settlement, margin, status"]
    C --> D["4. Controlled Instrument Onboarding Proposal\n+ Risk/Admin Governance Approval\n(V2 instruments + exchange_contract_specs)"]
    D --> E["5. Historical Backfill & Gap Audit\n(historical_data_jobs CLEAN dataset)"]
    E --> F["6. Permit Historical Research & Backtesting\n(Private APIs & Live Trading stay DISABLED)"]
```

Specifically:
1. **Quarantined Registration:** Register the external XRP strategy in `external_strategy_candidates` with `verification_status = 'INSTRUMENT_BLOCKED'` and `supported_instruments_json = ["XRPUSD"]`. Research/backtest execution APIs reject `XRPUSD` until onboarding completes.
2. **Delta Exchange India Public Product Verification:** Using read-only public REST `GET /v2/products` (only when public market-data inspection is explicitly enabled, never private endpoints), confirm whether an active XRP perpetual/futures symbol (e.g., exact verified symbol/product ID, never assumed) exists and is `operational_status = 'operational'`.
3. **Contract Specification Verification:** Verify and persist `exchange_symbol`, `delta_product_id`, `contract_type` (`LINEAR`/`INVERSE`), `settlement_currency`, `fee_denomination`, `funding_denomination`, `contract_multiplier`, `tick_size`, `lot_size`, `min_order_qty`, `initial_margin_rate`, `maintenance_margin_rate`, `max_exchange_leverage`, and `spec_verified = true` in `exchange_contract_specs`.
4. **Controlled Allowlist Governance:** Add `XRP` to `instruments` / `exchange_contract_specs` and explicitly update both Java (`MarketDataInstrumentCatalog` / DB-backed verified-catalog check) and Python (`ApprovedInstrument` synchronized with verified active contract specs) via reviewed code/migration change requiring dual approval (`ADMIN` + `RISK_OFFICER` / `MARKET_DATA_MANAGE`).
5. **Historical Research Only After Clean Backfill:** Execute bounded historical backfill (`historical_data_jobs`) and gap audit (`HistoricalGapTrackingService`) before permitting XRP backtests/OOS/WF runs. Private exchange APIs and live execution remain disabled.

---

## 7. Complete Strategy Lifecycle State Machine

To avoid breaking existing `V3`/`V11` database triggers and `StrategyLifecycleService` contracts, the 13 conceptual stages map cleanly onto the existing **version lifecycle states (`strategy_versions.lifecycle_state`)**, **candidate discovery states (`external_strategy_candidates.verification_status`)**, and **qualification states (`validation_runs.qualification_status`)**, enforced end-to-end with zero stage skipping:

```mermaid
stateDiagram-v2
    [*] --> DISCOVERED_UNVERIFIED: 1. External Discovery
    DISCOVERED_UNVERIFIED --> INSTRUMENT_BLOCKED: Unsupported symbol e.g. XRP
    INSTRUMENT_BLOCKED --> SPEC_LOCKED_PENDING_AUDIT: Controlled Instrument Approval
    DISCOVERED_UNVERIFIED --> SPEC_LOCKED_PENDING_AUDIT: Approved symbols + DSL mapping
    SPEC_LOCKED_PENDING_AUDIT --> BIAS_AUDIT_FAILED: Lookahead / Repainting detected
    SPEC_LOCKED_PENDING_AUDIT --> DEVELOPMENT: 2. Registered Native / Mapped External

    [*] --> DEVELOPMENT: 2-3. Native Registration & Spec Draft
    DEVELOPMENT --> BACKTESTING: 4. Lock Immutable Version & SHA-256 -> 5. Backtest Gate
    BACKTESTING --> VALIDATION: 5. Historical Passed -> 6-8. OOS, WF & Ranking
    VALIDATION --> PAPER_TRADING: 6-7. OOS & WF Passed -> 9-10. Forward Paper Ops
    PAPER_TRADING --> MANUAL_APPROVAL_PENDING: 11. 60d + 50 trades + Gates Passed -> Risk Review
    MANUAL_APPROVAL_PENDING --> LIVE_APPROVED: 12. Independent Risk Officer Approval + 2FA
    LIVE_APPROVED --> LIVE_ACTIVE: 13. Separate Real-Money Deployment Auth (Currently Blocked)

    DEVELOPMENT --> RETIRED
    BACKTESTING --> PAUSED
    VALIDATION --> PAUSED
    PAPER_TRADING --> PAUSED
    MANUAL_APPROVAL_PENDING --> PAUSED: Rejected / Suspended Qualification
    LIVE_APPROVED --> PAUSED: Suspended / Halted
    PAUSED --> VALIDATION: Re-evaluate under new Validation Run
    PAUSED --> RETIRED
```

**Stage-Skip Prevention & Rejection/Suspension Controls:**
- **Immutable Lock Gate (`DEVELOPMENT -> BACKTESTING`):** Requires valid `dsl_spec_json` (DSL v2), parameters within bounds, and `is_immutable = true` + `locked_at_utc != null` + unique `spec_sha256`. Any edit requires a brand-new immutable version (`v1.0.1` / `version_number + 1`) inheriting lineage via `parent_version_id`.
- **Historical Gate (`BACKTESTING -> VALIDATION`):** Requires `>= 1` `COMPLETED`, non-degraded (`is_degraded = false`) Historical Backtest matching `spec_sha256` with `PF >= 1.5000`, `DD <= 8.0000%`, `expectancy > 0`, `trades >= 50`, `0` critical risk events.
- **OOS & WF Gate (`VALIDATION -> PAPER_TRADING`):** Requires both `OUT_OF_SAMPLE` and `WALK_FORWARD` validation stages `PASS` inside `ValidationRunEntity` (`PAPER_TRADING_IN_PROGRESS` / `PENDING_PAPER_TRADING`).
- **Qualification & Anti-Self-Approval Gate (`PAPER_TRADING -> MANUAL_APPROVAL_PENDING -> LIVE_APPROVED`):** Requires `ValidationRunEntity` in `READY_FOR_INDEPENDENT_REVIEW` -> `APPROVED_FOR_DEPLOYMENT_REVIEW` by an independent `STRATEGY_VALIDATION_REVIEW` user (author/owner/initiator blocked by `SELF_REVIEW_FORBIDDEN`) with `twoFactorVerified = true`.
- **Rejection & Suspension States:** Failed validation transitions `validation_runs.qualification_status` to `*_FAILED` or `REJECTED`; post-approval anomalies/risk breaches transition to `SUSPENDED` (`validation_runs`) and `PAUSED` (`strategy_versions`), appending immutable records to `strategy_lifecycle_events` and `validation_state_transitions`.
- **Separate Deployment Gate (`LIVE_APPROVED -> LIVE_ACTIVE`):** Permanently blocked while `algoforge.exchange.delta-india.enabled=false` and `LIVE_EXECUTION_CONTROL` remains unassigned.

---

## 8. Strategy Versioning & Hashing Design

Reuses `strategy_versions.spec_sha256` and `PortfolioLedgerService.normalizeJsonValue` canonical JSON principles:

1. **Canonical Specification Envelope (`dsl_spec_json` v2):**
   - Contains sorted-key canonical JSON of: `dslSchemaVersion` (`"2.0"`), `strategyArchetype`, `originType`, `externalCandidateUuid` (optional), `allowedInstruments`, `supportedTimeframes` (`PRIMARY_EXECUTION` + optional `HTF_REGIME`), `allowedDirections`, `executionTiming` (`"NEXT_BAR_OPEN"`), `indicators`, `longEntryRules`, `shortEntryRules`, `longExitRules`, `shortExitRules`, `riskAndSizingPolicy` (stop/trail/time-stop bounds, leverage cap), and resolved `parameters` map.
2. **Deterministic Hash Verification (`SHA-256`):**
   - Computed in Java upon version creation/lock using recursive `TreeMap` canonical key ordering (`BigDecimal` serialized via `stripTrailingZeros().toPlainString()`), stored in `strategy_versions.spec_sha256` (`CHAR(64)`).
   - Verified before every Backtest, OOS, Walk-Forward, Ranking computation, Qualification Run, and Paper Session execution (`BacktestRunEntity.strategySpecHash == StrategyVersionEntity.specSha256`, `ValidationRunEntity.strategySpecHash == StrategyVersionEntity.specSha256`), failing closed on any mismatch.
3. **Lineage & Tuning Discipline:**
   - Every parameter sweep or rule refinement creates a new `strategy_versions` row linked via `parent_version_id` with a mandatory `change_summary`, preventing silent parameter drift on an already-tested version.

---

## 9. Backtesting, Validation & Cost/Bias Controls

Extends `BacktestExecutionService` (Java) and `BacktestSimulatorService` / `StrategyEvaluator` (Python) cleanly:

| Risk / Bias Factor | Architectural Enforcement |
|---|---|
| **Trading Fees** | Maker/taker bps per contract spec (`fee_denomination`), deducted explicitly from cash ledger & included in `totalNetPnl` / `expectancyPerTrade` (`Decimal`). |
| **Slippage** | Entry/exit adverse slippage bps (plus configurable breakout/stress multiplier scenario runs in verification). |
| **Funding** | 8-hour funding settlements applied over open futures positions across holding duration (`funding_cost_accrued`, `posted_funding_signed`). |
| **Contract Multipliers & Precision** | Exact `exchange_contract_specs.contract_multiplier`, `tick_size` price rounding, `lot_size` floor quantization (`_quantize_to_lot`), `min_order_qty` enforcement. |
| **Execution Timing & Conflicts** | Mandatory `NEXT_BAR_OPEN` for qualification; `CONSERVATIVE_STOP_FIRST` if intrabar low/high hits both stop and target on the same candle. |
| **Missing / Duplicate / Gap Candles** | Strictly closed candles only; `HistoricalGapTrackingService` & `MarketDataQualityValidator` reject `SUSPECT`, duplicate timestamps, out-of-order series, or `INTERPOLATED_DISABLED_GAP` intervals (`incompleteDataPolicy = REJECT` for qualification runs; `MARK_DEGRADED` flags run `is_degraded = true` and disqualifies from `READY_FOR_INDEPENDENT_REVIEW`). |
| **Lookahead Bias** | `StrategyEvaluator` excludes trailing incomplete bar; indicators use strictly closed bars `[0..t]`; `SWING`/`RVOL` use `[t-period..t-1]`; `HTF_REGIME` alignment filters `htf.closeTimeUtc <= primary.closeTimeUtc`; external verification runs prefix-invariance replay `[0..k]` vs `[0..N]`. |
| **Survivorship / Selection Bias** | All versions created under parameter exploration are persisted (`strategy_versions` + `backtest_runs`); ranking and qualification audit trails record failed/discarded siblings (`multiple_testing_trial_count`) so cherry-picked winners cannot hide failed variants. |
| **Financial Precision & Chart Policy** | `BigDecimal` / Python `Decimal` exclusively (`MONEY_QUANT = 1e-8`, `RATIO_QUANT = 1e-4`, `QTY_QUANT = 1e-12`); **Net P&L and Drawdown equity curves ONLY — zero candlestick/OHLC charts.** |

---

## 10. Fair Strategy Comparison & Ranking Methodology

### 10.1 Strict Separation of Metric Provenance

Every strategy row in the Comparison & Ranking output separates six distinct provenance columns (never mixing them):
1. `claimedMetrics` (External only, permanently labeled **`UNVERIFIED`**)
2. `reproducedHistoricalMetrics` (IS / Full backtest)
3. `outOfSampleMetrics` (Disjoint chronological OOS)
4. `walkForwardMetrics` (Fold pass ratio, stability score, worst-fold DD, outlier concentration)
5. `forwardPaperMetrics` (60d+ live-simulated INR ₹10,000 paper evidence)
6. `qualificationStatus` (`QualificationStatus` from `ValidationRunEntity` — ranking **never** implies approval)

### 10.2 Multi-Factor Composite Research Score (Analytical Only, 0–100 Scale)

Only **non-degraded, reproduced** runs participate in numeric scoring. A strategy **cannot** be ranked solely by gross return; any strategy with `netExpectancy <= 0`, `reproducedTrades < 50`, unresolved `CRITICAL` risk violations, `FAILED` verification/bias audit, or missing OOS/WF evidence is placed in a **Disqualified / Incomplete** tier below eligible candidates regardless of gross P&L.

For eligible candidates with IS + OOS + Walk-Forward evidence, the weighted research score (`BigDecimal`, scale `4`) evaluates:

| Dimension | Weight | Underlying Inputs | Guardrail / Penalty |
|---|---:|---|---|
| **Risk-Adjusted Edge** | 25% | OOS & IS Net Profit Factor, Payoff Ratio, Net Expectancy after fees/slippage/funding | Capped at `PF = 3.5` to avoid rewarding sparse outlier luck; zero/negative expectancy -> disqualified. |
| **Drawdown & Tail Control** | 25% | Max Drawdown % (IS, OOS, Paper), Worst WF Fold DD %, Consecutive Loss Streak | Hard penalty above `6%` DD; `> 8%` DD disqualifies for qualification progression. |
| **Out-of-Sample Generalization** | 20% | OOS Net Return %, OOS-to-IS Profit Factor retention ratio, Win Rate stability | Penalizes severe IS-to-OOS decay (`OOS_PF / IS_PF < 0.65`). |
| **Walk-Forward Consistency** | 15% | WF Pass Ratio (`>= 60%`), WF Stability Score (`>= 0.50`), Anti-Outlier Top-Fold Share (`<= 70%`) | Penalizes single-window profit concentration. |
| **Cost Resilience & Sample Depth** | 15% | Cost Drag Ratio `(fees + slippage + funding) / grossProfit`, Trade Count (`>= 50` IS, `>= 15` OOS), Paper Progress (`days / 60`, `trades / 50`) | Strategies where costs consume `> 45%` of gross profit or stress-test slippage turns expectancy negative are flagged `COST_FRAGILE`. |

**Hard Governance Rule:** `rank == 1` only surfaces the top candidate for human review / forward paper scheduling. **Qualification approval strictly requires `AcceptanceGateEvaluator` `PASS` across all stages + independent `STRATEGY_VALIDATION_REVIEW` + 2FA.**

---

## 11. Preservation of Approved Qualification Gates

Phase 17 adds **zero relaxation** to existing `AcceptanceGateEvaluator` rules:
- **Historical Stage:** `PF >= 1.5000`, `MaxDD <= 8.0000%`, `expectancy > 0` after costs, `trades >= 50`, `0` critical risk events, clean data, immutable hash match.
- **Out-of-Sample Stage:** Disjoint chronological `oosStart >= isEnd`, `NEXT_BAR_OPEN`, `trades >= 15`, `expectancy > 0`, `PF > 1.0`, `MaxDD <= 8.0000%`, clean data, hash match.
- **Walk-Forward Stage:** `>= 2` complete windows, `>= 60%` profitable folds, no single-fold outlier skew (`<= 70%` positive PnL when losing folds exist), `stabilityScore >= 0.50`, `worstFoldDD <= 12.0000%`.
- **Forward Paper Stage:** **Both** `>= 60` real elapsed calendar days **and** `>= 50` attributable `CLOSED` paper trades, `PF >= 1.5000`, `MaxDD <= 8.0000%`, positive net expectancy after fees/slippage/funding, `BALANCED` dual-ledger reconciliation, `0` unresolved `CRITICAL` risk violations, verified `>= ₹10,000.00` server-marked INR capital, and `REPEATABLE_READ` MVCC snapshot consistency.

---

## 12. Additive Database Schema Proposal (Future `V20+` — Design Only)

Existing `V1`–`V19` tables remain unchanged. Future Phase 17 phases will introduce **additive-only** tables and non-breaking nullable/defaulted columns:

### 12.1 Extend Existing Strategy Metadata (Additive `ALTER TABLE`)
- `strategies`: add `strategy_origin ENUM('NATIVE','EXTERNAL_IMPORT') NOT NULL DEFAULT 'NATIVE'`, `strategy_archetype VARCHAR(40) NOT NULL DEFAULT 'CUSTOM'`, `native_template_code VARCHAR(64) NULL`.
- `strategy_versions`: add `dsl_schema_version VARCHAR(16) NOT NULL DEFAULT '1.0'`, `parameter_bounds_json JSON NULL`, `multiple_testing_trial_count INT UNSIGNED NOT NULL DEFAULT 1`.

### 12.2 New Native Template Catalog (`native_strategy_templates`)
- `id`, `external_uuid BINARY(16) UNIQUE`, `template_code VARCHAR(64) UNIQUE`, `archetype VARCHAR(40)`, `display_name`, `trading_hypothesis TEXT`, `default_dsl_spec_json JSON`, `parameter_schema_json JSON`, `supported_timeframes_json JSON`, `is_active BOOLEAN`, `created_at_utc`.

### 12.3 New External Discovery & Quarantine Tables
- `external_strategy_candidates`:
  - `id`, `external_uuid BINARY(16) UNIQUE`, `owner_user_id BIGINT UNSIGNED FK`, `mapped_strategy_id BIGINT UNSIGNED NULL FK`, `mapped_strategy_version_id BIGINT UNSIGNED NULL FK`
  - `strategy_name`, `description TEXT`, `developer_provider`, `source_type`, `source_url VARCHAR(512)`, `exact_source_version VARCHAR(64)`
  - `original_rules_format VARCHAR(24)`, `original_rules_text MEDIUMTEXT`, `original_rules_sha256 CHAR(64)`
  - `extracted_params_json JSON`, `supported_instruments_json JSON`, `supported_exchanges_json JSON`, `supported_timeframes_json JSON`
  - `claimed_historical_json JSON NULL`, `claimed_live_json JSON NULL`, `claimed_costs_json JSON NULL`, `claim_trust_status ENUM('UNVERIFIED') NOT NULL DEFAULT 'UNVERIFIED'`
  - `evidence_documents_json JSON NULL`, `data_provenance_note VARCHAR(500) NULL`
  - `verification_status VARCHAR(40) NOT NULL DEFAULT 'DISCOVERED_UNVERIFIED'`, `rejection_reason VARCHAR(500) NULL`
  - `imported_at_utc DATETIME(6)`, `verified_by BIGINT UNSIGNED NULL FK`, `verified_at_utc DATETIME(6) NULL`.
- `external_verification_runs`:
  - Links `external_strategy_candidate_id` + `strategy_version_id` -> reproduced `historical_backtest_run_id`, `oos_backtest_run_id`, `walk_forward_run_id`, `no_lookahead_passed BOOLEAN`, `repaint_check_passed BOOLEAN`, `cost_stress_passed BOOLEAN`, `claim_vs_repro_delta_json JSON`, `outcome VARCHAR(32)`, `audit_hash CHAR(64)`, `verified_at_utc`.

### 12.4 New Strategy Ranking Snapshots (`strategy_ranking_snapshots`, `strategy_ranking_entries`)
- Immutable point-in-time ranking snapshots: `ranking_run_uuid`, `requested_by`, `instrument_filter`, `timeframe_filter`, `scoring_weights_json`, `snapshot_sha256`, `created_at_utc`.
- Entries per version: `strategy_version_id`, `external_candidate_id NULL`, `eligibility_tier` (`QUALIFIED_READY`, `PAPER_IN_PROGRESS`, `RESEARCH_ELIGIBLE`, `DISQUALIFIED_OR_INCOMPLETE`), `rank_position NULL`, `composite_score DECIMAL(10,4) NULL`, `metrics_breakdown_json` (strictly separated provenance blocks), `disqualification_reasons_json`.

### 12.5 Controlled Instrument Onboarding Request Table (`instrument_onboarding_requests`)
- Tracks requests for non-allowlisted instruments (e.g., `XRPUSD` on `DELTA_INDIA`): `requested_symbol`, `exchange_id`, `delta_product_id`, `verified_contract_payload_json`, `status` (`PENDING_EXCHANGE_CHECK`, `PENDING_GOVERNANCE_APPROVAL`, `APPROVED_FOR_RESEARCH`, `REJECTED`), `requested_by`, `approved_by` (anti-self-approval constraint), `two_factor_verified`, `decided_at_utc`.

---

## 13. API Endpoint Proposal (Java Spring Boot Authoritative Surface)

All endpoints follow existing `/api/v1/...` `ApiResponse<T>` envelopes, `PagedData<T>`, `@Valid` DTOs, UUIDv7 external IDs, `X-Correlation-Id`, and RBAC `@PreAuthorize`:

| Domain | Method & Path | Authority | Responsibility |
|---|---|---|---|
| **Native Templates & Builder** | `GET /api/v1/strategies/native-templates` | `STRATEGY_READ` | List five canonical native templates, parameter bounds, and DSL schemas. |
| | `POST /api/v1/strategies/from-template` | `STRATEGY_WRITE` | Create `Strategy` + initial `StrategyVersion` from a native template with parameter validation & canonical `spec_sha256`. |
| **External Discovery** | `POST /api/v1/external-strategies` | `STRATEGY_WRITE` | Register external candidate (`UNVERIFIED` claim quarantine; marks `INSTRUMENT_BLOCKED` if symbol like `XRP` is unapproved). |
| | `GET /api/v1/external-strategies` / `/{candidateId}` | `STRATEGY_READ` | Paginated discovery queue showing `UNVERIFIED` claims separately from independent verification status. |
| | `POST /api/v1/external-strategies/{candidateId}/map-version` | `STRATEGY_WRITE` | Map external candidate rules to an immutable DSL v2 `StrategyVersionEntity`. |
| | `POST /api/v1/external-strategies/{candidateId}/verify` | `RESEARCH_EXECUTE` | Trigger independent verification pipeline (no-lookahead prefix test, repaint check, cost-adjusted historical, OOS, WF reproduction). |
| | `POST /api/v1/external-strategies/{candidateId}/reject` | `STRATEGY_VALIDATION_REVIEW` or owner `STRATEGY_WRITE` | Explicitly reject candidate with immutable audit reason. |
| **Instrument Onboarding** | `POST /api/v1/market-data/onboarding-requests` | `MARKET_DATA_MANAGE` | Submit external contract verification record (e.g., `XRPUSD` public `/v2/products` evidence) for governance review. |
| | `POST /api/v1/market-data/onboarding-requests/{reqId}/review` | `RISK_EDIT` + `MARKET_DATA_MANAGE` (dual/non-self) | Approve/reject research instrument onboarding (never enables live execution). |
| **Comparison & Ranking** | `POST /api/v1/research/rankings` | `RESEARCH_EXECUTE` | Compute and persist immutable multi-stage ranking snapshot across selected/all user-accessible strategy versions. |
| | `GET /api/v1/research/rankings/{rankingId}` | `RESEARCH_READ` | Retrieve ranked table with separated Claimed (`UNVERIFIED`) vs IS vs OOS vs WF vs Paper columns and disqualification reasons. |

**Python FastAPI Internal Endpoints (`python-engine/app/api/`, never publicly exposed):**
- Extend `/api/v1/strategies/evaluate` & `/api/v1/backtesting/simulate` to accept DSL v2 exit rules, trailing ATR / time-stop policies, `ROC`, and optional closed `htfCandles` arrays.
- Add `POST /api/v1/verification/bias-audit` for deterministic prefix-invariance lookahead checks and repaint stability verification.

---

## 14. Java, Python & Frontend Module Boundaries

- **Java (`backend/src/main/java/com/algoforge/`):** Sole authority for ownership/RBAC, immutable version locking, `spec_sha256` computation & verification, historical candle fetching (`CLEAN` enforcement), instrument allowlist governance, external claim quarantine, ranking persistence, qualification evaluation, paper trading, and audit trails. Never trusts Python metrics without hash + ledger verification.
- **Python (`python-engine/app/`):** Stateless quantitative computation only (`IndicatorService`, `StrategyEvaluator` DSL v2, `BiasAuditService`, `BacktestSimulatorService`, `WalkForwardSimulatorService`). Zero DB write access, zero exchange credentials, zero live execution endpoints.
- **Frontend (`src/`):**
  - `StrategiesPage.tsx`: Add "Create from Native Strategy Template" drawer with archetype selector (1–5), bounded parameter sliders/inputs, and version lineage viewer.
  - New/Extended `ExternalDiscoveryPage.tsx` (or dedicated tab in `ResearchLabPage.tsx`): Quarantine intake form, permanent `UNVERIFIED` badge on claimed metrics, side-by-side "Claimed vs. Independently Reproduced" comparison, and XRP `INSTRUMENT_BLOCKED` onboarding status banner.
  - New `StrategyRankingPanel.tsx` in `ResearchLabPage.tsx` / `BacktestingPage.tsx`: Multi-stage ranking table (`Claimed [UNVERIFIED]`, `Historical`, `OOS`, `Walk-Forward`, `Paper`, `Qualification Status`) + **Net P&L and Drawdown chart overlays ONLY (strictly no candlestick/OHLC charts)**.

---

## 15. Security, Audit & Evidence Model

1. **RBAC Preservation:** Uses existing fine-grained authorities (`STRATEGY_READ`, `STRATEGY_WRITE`, `RESEARCH_READ`, `RESEARCH_EXECUTE`, `STRATEGY_VALIDATION_REVIEW`, `MARKET_DATA_MANAGE`); `LIVE_EXECUTION_CONTROL` stays unassigned.
2. **External Code & URL Isolation:** No execution of untrusted external scripts; URLs stored purely as metadata (never server-side fetched blindly without SSRF protection / public-Delta-only allowlist).
3. **Immutable Evidence & Audit Trails:** Every external import, mapping, verification outcome, ranking snapshot, instrument onboarding decision, lifecycle transition, and qualification run writes SHA-256 checksummed records + `security_audit_logs` entries with `correlation_id` and `actor_user_id`.
4. **Anti-Self-Approval:** Preserved for both `StrategyQualificationService.reviewRun` (`READY_FOR_INDEPENDENT_REVIEW -> APPROVED_FOR_DEPLOYMENT_REVIEW`) and future `instrument_onboarding_requests`.

---

## 16. Testing Strategy (Across Future Implementation Phases)

- **Python (`pytest`):** Unit + property tests for DSL v2 exit/trailing/time-stop rules, HTF closed-bar alignment (explicit future-bar leak tests), all 5 native archetypes (`TrendFollowing`, `TrendPullback`, `Breakout`, `MeanReversion`, `Momentum`) determinism, prefix-invariance lookahead failure injection, cost/slippage stress checks, and `XRP` rejection when unapproved.
- **Java (`JUnit 5` + Disposable MySQL 8.0.46):** Flyway additive migration validation (`V20+`), SHA-256 canonical spec hash parity between Java and Python, external candidate `UNVERIFIED` quarantine & `INSTRUMENT_BLOCKED` XRP gate, ranking fairness & anti-gross-only tests, zero stage-skip enforcement, cross-user/IDOR negative tests, and qualification threshold non-regression.
- **Frontend (`Vitest` + `tsc`):** Claimed `UNVERIFIED` badge rendering, disabled promotion controls for unverified/unqualified #1 ranked strategies, and verification that zero candlestick/OHLC charts exist anywhere.

---

## 17. Phased Implementation Dependency Graph & Roadmap

### Dependency Rationale & Recommended Order Adjustments

The prompt's baseline phase numbers (`17.1`–`17.10`) identify all required workstreams. However, **Phase 17.6 (Independent Strategy Verification)** requires running cost-adjusted Historical Backtesting, OOS validation, Walk-Forward validation, and bias audits, and **Phase 17.7 (Strategy Comparison & Ranking)** requires aggregating completed Historical, OOS, and Walk-Forward results across versions. Therefore, executing **Integrated Historical/OOS (17.8) and Walk-Forward (17.9)** *before* **Independent Verification (17.6) and Comparison/Ranking (17.7)** eliminates throwaway stubs and allows every phase to be tested end-to-end against real engines:

```mermaid
flowchart TD
    P1["Phase 17.1: Architecture & Design (Current)"] --> P2["Phase 17.2: Strategy Registry, Metadata & Hash v2 (V20)"]
    P2 --> P3["Phase 17.3: Native Strategy Framework (DSL v2 Exits, HTF Alignment, ROC)"]
    P3 --> P4["Phase 17.4: Five Native Strategy Implementations & Tests"]
    P2 --> P5["Phase 17.5: External Strategy Registry, Discovery & XRP Onboarding Gate"]
    P3 --> P8["Phase 17.8*: Multi-Strategy Historical & OOS Validation Integration"]
    P8 --> P9["Phase 17.9*: Multi-Strategy Walk-Forward Evaluation Integration"]
    P4 --> P8
    P5 --> P6["Phase 17.6*: Independent Strategy Verification & Bias/Repaint Auditor"]
    P9 --> P6
    P4 --> P7["Phase 17.7*: Multi-Stage Strategy Comparison & Ranking Engine"]
    P6 --> P7
    P9 --> P7
    P7 --> P10["Phase 17.10: Qualification & Forward Paper Selection Integration"]
```

### Sequenced Execution Plan (`*` denotes recommended dependency ordering)

1. **Phase 17.1 (Current — Complete):** Architecture & Design only.
2. **Phase 17.2 — Strategy Registry & Immutable Versioning v2:** Additive `V20` migration (`native_strategy_templates`, archetype/origin columns), canonical DSL v2 SHA-256 hashing parity, controller/service updates.
3. **Phase 17.3 — Native Strategy Framework (Java + Python):** Add `longExitRules`/`shortExitRules`, trailing ATR stop, `maxHoldingBars` time stop, `ROC` indicator, `OR`-group rule conditions, and zero-lookahead HTF closed-bar alignment to Python `StrategyEvaluator` + `BacktestSimulatorService` + Java DTOs.
4. **Phase 17.4 — Five Native Strategy Implementations:** Author, bind parameters, and unit/backtest-verify Trend Following, Trend Pullback, Breakout, Mean Reversion, and Momentum templates (synthetic/disposable tests only; zero profitability claims).
5. **Phase 17.5 — External Strategy Registry, Discovery & Instrument Onboarding Gate:** Add `external_strategy_candidates` + `instrument_onboarding_requests`, `UNVERIFIED` quarantine UI/API, and fail-closed `XRP` `INSTRUMENT_BLOCKED` workflow.
6. **Phase 17.8 (Recommended before 17.6/17.7) — Integrated Historical & OOS Validation:** Wire multi-strategy batch/individual historical + disjoint OOS execution across all 5 native + mapped external specs with strict `CLEAN` data & cost modeling.
7. **Phase 17.9 (Recommended before 17.6/17.7) — Walk-Forward Evaluation:** Integrate automated rolling/anchored WF studies with DSL v2 exit/HTF configs and outlier diagnostics.
8. **Phase 17.6 (Recommended after 17.8/17.9) — Independent Strategy Verification:** Implement prefix-invariance lookahead audit, repaint checks, slippage stress reproduction, and `Claimed vs. Reproduced` delta persistence.
9. **Phase 17.7 (Recommended after 17.6/17.9) — Strategy Comparison & Ranking:** Implement weighted multi-stage ranking snapshots, disqualification rules, and frontend ranking + Net P&L overlay panel.
10. **Phase 17.10 — Strategy Qualification Integration:** Connect top ranked/verified native & external candidates cleanly into existing `StrategyQualificationService` + `AcceptanceGateEvaluator` + controlled 60-day forward paper workflow (no rule changes).

---

## 18. Risks & Unresolved Design Decisions (For User Review Before Phase 17.2)

1. **HTF Alignment Mechanics in Backtesting:** Confirm whether multi-timeframe strategies (`Trend Following`, `Trend Pullback`) should fetch pre-synced closed HTF candles from `historical_candles` (using `historical_candles` across both TFs) rather than synthesizing HTF bars from LTF candles (recommended: fetch verified `CLEAN` `historical_candles` for both TFs to ensure exact Delta Exchange bar boundaries).
2. **External Rule Mapping Workflow:** Confirm keeping external rules strictly non-executable (`PINE`/`PSEUDOCODE` reviewed and mapped manually/semi-automatically into DSL v2 or reviewed Python classes) vs. adding any automated Pine-to-DSL parser (recommended: strict declarative DSL v2 mapping + human review, zero dynamic execution of untrusted scripts).
3. **XRP Instrument Onboarding Timing:** Decide whether Phase 17.5 should build only the governance gate (`INSTRUMENT_BLOCKED` -> request -> approval) while keeping `BTC`/`ETH`/`PAXG` as the sole active symbols, or also verify live Delta Exchange India `/v2/products` XRP contract availability at that time.
4. **Multiple-Testing Bias Adjustment:** Confirm whether Phase 17.7 ranking should include a Deflated Sharpe / trial-count penalty (`multiple_testing_trial_count`) when users run large parameter grids on `strategies`.

---

## 19. Non-Modification & Safety Confirmation

Confirmed upon completion of Phase 17.1:
- **Zero strategy code implemented.**
- **Zero database migrations created or applied; `V1`–`V19` unchanged.**
- **`algoforge_dev` untouched.**
- **Zero paper sessions, portfolios, deposits, orders, or positions created.**
- **Qualification clock remains stopped.**
- **Delta Exchange private APIs, Delta public market data, Redis, and LIVE execution remain disabled.**
- **Zero Git commits or pushes made.**
