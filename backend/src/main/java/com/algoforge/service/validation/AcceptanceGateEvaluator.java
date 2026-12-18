package com.algoforge.service.validation;

import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRiskEventEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.QualificationGateStage;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationSeverity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.springframework.stereotype.Component;

/**
 * Deterministic, Decimal-only acceptance gate evaluator across Stage A (Historical Backtest),
 * Stage B (Out-of-Sample), Stage C (Walk-Forward), and Stage D (Forward Paper Trading).
 */
@Component
public class AcceptanceGateEvaluator {

    public static final BigDecimal MIN_PROFIT_FACTOR = new BigDecimal("1.5000");
    public static final BigDecimal MAX_DRAWDOWN_PCT = new BigDecimal("8.0000");
    public static final int MIN_BACKTEST_TRADES = 50;
    public static final int MIN_OOS_TRADES = 15;
    public static final int MIN_WALK_FORWARD_FOLDS = 2;
    public static final BigDecimal MIN_WF_PASS_RATIO = new BigDecimal("0.6000");
    public static final BigDecimal MAX_WF_OUTLIER_CONTRIBUTION = new BigDecimal("0.7000");
    public static final BigDecimal MIN_WF_STABILITY = new BigDecimal("0.5000");
    public static final int MIN_PAPER_DAYS = 60;
    public static final int MIN_PAPER_TRADES = 50;
    public static final BigDecimal MIN_PAPER_STARTING_CAPITAL = new BigDecimal("10000.00000000");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal ZERO_8 = new BigDecimal("0.00000000");

    public record PaperEvidenceInput(
        boolean hasPaperPortfolio,
        boolean capitalValid,
        String capitalValidationCode,
        String capitalValidationDetail,
        BigDecimal startingCapital,
        boolean snapshotConsistent,
        String snapshotDetail,
        Instant firstActivityUtc,
        List<PaperPositionEntity> positions,
        boolean reconciledWithLedger,
        String reconciliationNote,
        int unresolvedCriticalRiskViolations
    ) {
        public PaperEvidenceInput(
            boolean hasPaperPortfolio,
            BigDecimal startingCapital,
            Instant firstActivityUtc,
            List<PaperPositionEntity> positions,
            boolean reconciledWithLedger,
            String reconciliationNote,
            int unresolvedCriticalRiskViolations
        ) {
            this(
                hasPaperPortfolio,
                startingCapital != null && startingCapital.compareTo(MIN_PAPER_STARTING_CAPITAL) >= 0,
                startingCapital == null || startingCapital.compareTo(MIN_PAPER_STARTING_CAPITAL) < 0 ? "PAPER_CAPITAL_INVALID" : null,
                startingCapital == null || startingCapital.compareTo(MIN_PAPER_STARTING_CAPITAL) < 0
                    ? "Authoritative initial INR PAPER capital must be >= 10000.00."
                    : null,
                startingCapital,
                true,
                null,
                firstActivityUtc,
                positions,
                reconciledWithLedger,
                reconciliationNote,
                unresolvedCriticalRiskViolations
            );
        }
    }

    public record QualificationEvidenceInput(
        StrategyVersionEntity version,
        BacktestRunEntity backtestRun,
        BacktestConfigurationEntity backtestConfig,
        BacktestMetricsEntity backtestMetrics,
        List<BacktestRiskEventEntity> backtestRiskEvents,
        boolean backtestCriticalDataQualityIssue,
        BacktestRunEntity oosRun,
        BacktestConfigurationEntity oosConfig,
        BacktestMetricsEntity oosMetrics,
        List<BacktestRiskEventEntity> oosRiskEvents,
        boolean oosCriticalDataQualityIssue,
        WalkForwardRunEntity walkForwardRun,
        List<OutOfSampleResultEntity> walkForwardFolds,
        PaperEvidenceInput paperEvidence,
        Instant evaluatedAtUtc
    ) {
    }

    public record GateDecision(
        String code,
        String name,
        QualificationGateStage stage,
        ValidationOutcome outcome,
        String observedValue,
        String requiredThreshold,
        String evidenceSource,
        String detail
    ) {
    }

    public record FailureSpec(
        String failureCode,
        ValidationSeverity severity,
        String gateCode,
        String detail
    ) {
    }

    public record PaperComputedStats(
        int actualDays,
        int actualCompletedTrades,
        BigDecimal profitFactor,
        BigDecimal maxDrawdownPct,
        BigDecimal expectancyAfterCosts,
        BigDecimal totalNetPnl,
        BigDecimal netReturnPct
    ) {
        public PaperComputedStats(
            int actualDays,
            int actualCompletedTrades,
            BigDecimal profitFactor,
            BigDecimal maxDrawdownPct,
            BigDecimal expectancyAfterCosts
        ) {
            this(actualDays, actualCompletedTrades, profitFactor, maxDrawdownPct, expectancyAfterCosts, null, null);
        }
    }

    public record QualificationEvaluationOutput(
        QualificationStatus qualificationStatus,
        ValidationOutcome overallOutcome,
        boolean eligibleForManualLiveReview,
        String summaryDetail,
        PaperComputedStats paperStats,
        List<GateDecision> gates,
        List<FailureSpec> failures
    ) {
    }

    public QualificationEvaluationOutput evaluate(QualificationEvidenceInput input) {
        List<GateDecision> gates = new ArrayList<>();
        List<FailureSpec> failures = new ArrayList<>();
        StrategyVersionEntity version = input.version();

        // Version integrity invariant
        boolean versionImmutable = Boolean.TRUE.equals(version.getIsImmutable());
        gates.add(new GateDecision(
            "VERSION_IMMUTABILITY",
            "Immutable Strategy Version Lock",
            QualificationGateStage.HISTORICAL_BACKTEST,
            versionImmutable ? ValidationOutcome.PASS : ValidationOutcome.FAIL,
            String.valueOf(versionImmutable),
            "true",
            "strategy_versions:" + version.getExternalUuid(),
            versionImmutable
                ? "Strategy version is locked and immutable."
                : "Mutable draft strategy versions cannot enter qualification."
        ));
        if (!versionImmutable) {
            failures.add(new FailureSpec(
                "MUTABLE_STRATEGY_VERSION",
                ValidationSeverity.BLOCKER,
                "VERSION_IMMUTABILITY",
                "Strategy version must be locked before qualification."
            ));
        }

        // Stage A: Historical Backtest
        boolean stageAPassed = evaluateBacktestStage(input, gates, failures);

        // Stage B: Out-of-Sample
        StageStatus stageBStatus = evaluateOutOfSampleStage(input, gates, failures);

        // Stage C: Walk-Forward
        StageStatus stageCStatus = evaluateWalkForwardStage(input, gates, failures);

        // Stage D: Paper Trading
        PaperComputedStats paperStats = computePaperStats(input.paperEvidence(), input.evaluatedAtUtc());
        StageStatus stageDStatus = evaluatePaperTradingStage(input.paperEvidence(), paperStats, gates, failures);

        QualificationStatus nextStatus;
        ValidationOutcome overallOutcome;
        boolean eligible = false;
        String summary;

        if (!versionImmutable || !stageAPassed) {
            nextStatus = QualificationStatus.BACKTEST_FAILED;
            overallOutcome = ValidationOutcome.FAIL;
            summary = "Historical backtest acceptance gates failed.";
        } else if (stageBStatus == StageStatus.FAIL) {
            nextStatus = QualificationStatus.OUT_OF_SAMPLE_FAILED;
            overallOutcome = ValidationOutcome.FAIL;
            summary = "Out-of-sample acceptance gates failed.";
        } else if (stageBStatus == StageStatus.PENDING) {
            nextStatus = QualificationStatus.PENDING_OUT_OF_SAMPLE;
            overallOutcome = ValidationOutcome.INCOMPLETE;
            summary = "Historical backtest passed; awaiting out-of-sample evidence.";
        } else if (stageCStatus == StageStatus.FAIL) {
            nextStatus = QualificationStatus.WALK_FORWARD_FAILED;
            overallOutcome = ValidationOutcome.FAIL;
            summary = "Walk-forward consistency acceptance gates failed.";
        } else if (stageCStatus == StageStatus.PENDING) {
            nextStatus = QualificationStatus.PENDING_WALK_FORWARD;
            overallOutcome = ValidationOutcome.INCOMPLETE;
            summary = "Backtest & OOS passed; awaiting walk-forward evaluation.";
        } else if (stageDStatus == StageStatus.FAIL) {
            nextStatus = QualificationStatus.PAPER_TRADING_FAILED;
            overallOutcome = ValidationOutcome.FAIL;
            summary = "Paper-trading qualification gates failed (risk, reconciliation, or matured thresholds).";
        } else if (stageDStatus == StageStatus.PENDING) {
            boolean hasAnyPaperSession = input.paperEvidence() != null
                && input.paperEvidence().hasPaperPortfolio()
                && input.paperEvidence().firstActivityUtc() != null;
            nextStatus = hasAnyPaperSession
                ? QualificationStatus.PAPER_TRADING_IN_PROGRESS
                : QualificationStatus.PENDING_PAPER_TRADING;
            overallOutcome = ValidationOutcome.INCOMPLETE;
            summary = "Paper qualification requires >= 60 elapsed calendar days and >= 50 completed trades.";
        } else {
            nextStatus = QualificationStatus.READY_FOR_INDEPENDENT_REVIEW;
            overallOutcome = ValidationOutcome.PASS;
            eligible = true;
            summary = "All four qualification stages passed; awaiting independent reviewer decision.";
        }

        return new QualificationEvaluationOutput(
            nextStatus,
            overallOutcome,
            eligible,
            summary,
            paperStats,
            gates,
            failures
        );
    }

    private boolean evaluateBacktestStage(
        QualificationEvidenceInput input,
        List<GateDecision> gates,
        List<FailureSpec> failures
    ) {
        BacktestRunEntity bt = input.backtestRun();
        String source = bt != null ? "backtest_runs:" + bt.getExternalUuid() : "backtest_runs:NONE";
        if (bt == null) {
            gates.add(failGate("BT_COMPLETED_STATUS", "Backtest Completed Status",
                QualificationGateStage.HISTORICAL_BACKTEST, "NONE", "COMPLETED", source,
                "No historical backtest run was provided or found.", failures, "BT_MISSING"));
            return false;
        }

        boolean statusOk = bt.getStatus() == BacktestStatus.COMPLETED;
        gates.add(statusOk
            ? passGate("BT_COMPLETED_STATUS", "Backtest Completed Status", QualificationGateStage.HISTORICAL_BACKTEST, bt.getStatus().name(), "COMPLETED", source, "Backtest completed cleanly.")
            : failGate("BT_COMPLETED_STATUS", "Backtest Completed Status", QualificationGateStage.HISTORICAL_BACKTEST, bt.getStatus().name(), "COMPLETED", source, "Backtest status must be COMPLETED.", failures, "BT_NOT_COMPLETED"));

        boolean sameVersion = Objects.equals(bt.getStrategyVersion().getId(), input.version().getId());
        boolean hashOk = sameVersion
            && bt.getStrategySpecHash() != null
            && bt.getStrategySpecHash().equals(input.version().getSpecSha256());
        gates.add(hashOk
            ? passGate("BT_HASH_INTEGRITY", "Backtest Strategy Version & Hash Integrity", QualificationGateStage.HISTORICAL_BACKTEST, "MATCH", "EXACT_SHA256_MATCH", source, "Version ID and specSha256 match exactly.")
            : failGate("BT_HASH_INTEGRITY", "Backtest Strategy Version & Hash Integrity", QualificationGateStage.HISTORICAL_BACKTEST, sameVersion ? "HASH_MISMATCH" : "WRONG_VERSION", "EXACT_SHA256_MATCH", source, "Backtest run does not match immutable strategy version/specSha256.", failures, "BT_HASH_MISMATCH"));

        boolean qualityOk = !Boolean.TRUE.equals(bt.getIsDegraded()) && !input.backtestCriticalDataQualityIssue();
        gates.add(qualityOk
            ? passGate("BT_DATA_QUALITY", "Historical Data Quality Cleanliness", QualificationGateStage.HISTORICAL_BACKTEST, "CLEAN", "NO_CRITICAL_ISSUES", source, "Closed-candle coverage has zero unresolved quality or gap flags.")
            : failGate("BT_DATA_QUALITY", "Historical Data Quality Cleanliness", QualificationGateStage.HISTORICAL_BACKTEST, "DEGRADED_OR_GAPS", "NO_CRITICAL_ISSUES", source, "Backtest contains degraded data quality or critical missing intervals.", failures, "BT_DATA_QUALITY_CRITICAL"));

        BacktestMetricsEntity m = input.backtestMetrics();
        if (m == null) {
            gates.add(failGate("BT_METRICS_PRESENT", "Backtest Metrics Snapshot", QualificationGateStage.HISTORICAL_BACKTEST, "MISSING", "PRESENT", source, "Missing persisted backtest metrics snapshot.", failures, "BT_METRICS_MISSING"));
            return false;
        }

        boolean pfOk = m.getProfitFactor() != null && m.getProfitFactor().compareTo(MIN_PROFIT_FACTOR) >= 0;
        gates.add(pfOk
            ? passGate("BT_PROFIT_FACTOR", "Backtest Profit Factor", QualificationGateStage.HISTORICAL_BACKTEST, scale4(m.getProfitFactor()), ">= 1.5000", source, "Profit factor meets minimum threshold.")
            : failGate("BT_PROFIT_FACTOR", "Backtest Profit Factor", QualificationGateStage.HISTORICAL_BACKTEST, m.getProfitFactor() == null ? "UNDEFINED" : scale4(m.getProfitFactor()), ">= 1.5000", source, "Profit factor must be defined and >= 1.50.", failures, "BT_PROFIT_FACTOR_LOW"));

        boolean ddOk = m.getMaxDrawdownPct() != null && m.getMaxDrawdownPct().compareTo(MAX_DRAWDOWN_PCT) <= 0;
        gates.add(ddOk
            ? passGate("BT_MAX_DRAWDOWN", "Backtest Maximum Drawdown", QualificationGateStage.HISTORICAL_BACKTEST, scale4(m.getMaxDrawdownPct()) + "%", "<= 8.0000%", source, "Maximum drawdown is within 8% bound.")
            : failGate("BT_MAX_DRAWDOWN", "Backtest Maximum Drawdown", QualificationGateStage.HISTORICAL_BACKTEST, m.getMaxDrawdownPct() == null ? "UNDEFINED" : scale4(m.getMaxDrawdownPct()) + "%", "<= 8.0000%", source, "Maximum drawdown exceeds 8% cap or is missing.", failures, "BT_DRAWDOWN_EXCEEDED"));

        boolean expOk = m.getExpectancyPerTrade() != null && m.getExpectancyPerTrade().compareTo(BigDecimal.ZERO) > 0
            && m.getNetPnl() != null && m.getNetPnl().compareTo(BigDecimal.ZERO) > 0;
        gates.add(expOk
            ? passGate("BT_POSITIVE_EXPECTANCY", "Backtest Net Expectancy After Costs", QualificationGateStage.HISTORICAL_BACKTEST, scale2(m.getExpectancyPerTrade()), "> 0.00", source, "Expectancy and net P&L after fees, slippage, and funding are positive.")
            : failGate("BT_POSITIVE_EXPECTANCY", "Backtest Net Expectancy After Costs", QualificationGateStage.HISTORICAL_BACKTEST, m.getExpectancyPerTrade() == null ? "UNDEFINED" : scale2(m.getExpectancyPerTrade()), "> 0.00", source, "Net expectancy after trading costs must be strictly positive.", failures, "BT_EXPECTANCY_NON_POSITIVE"));

        int totalTrades = m.getTotalTrades() != null ? m.getTotalTrades() : 0;
        boolean tradesOk = totalTrades >= MIN_BACKTEST_TRADES;
        gates.add(tradesOk
            ? passGate("BT_MIN_TRADES", "Backtest Minimum Completed Trades", QualificationGateStage.HISTORICAL_BACKTEST, String.valueOf(totalTrades), ">= 50", source, "Completed trade sample size meets minimum threshold.")
            : failGate("BT_MIN_TRADES", "Backtest Minimum Completed Trades", QualificationGateStage.HISTORICAL_BACKTEST, String.valueOf(totalTrades), ">= 50", source, "At least 50 completed backtest trades are required.", failures, "BT_INSUFFICIENT_TRADES"));

        long criticalRiskCount = countCriticalBacktestRiskEvents(input.backtestRiskEvents());
        boolean riskOk = criticalRiskCount == 0;
        gates.add(riskOk
            ? passGate("BT_RISK_VIOLATIONS", "Backtest Critical Risk Violations", QualificationGateStage.HISTORICAL_BACKTEST, "0", "0", source, "No critical risk halts occurred in historical backtest.")
            : failGate("BT_RISK_VIOLATIONS", "Backtest Critical Risk Violations", QualificationGateStage.HISTORICAL_BACKTEST, String.valueOf(criticalRiskCount), "0", source, "Unresolved critical risk violation/halt occurred during backtest.", failures, "BT_RISK_VIOLATION"));

        return statusOk && hashOk && qualityOk && pfOk && ddOk && expOk && tradesOk && riskOk;
    }

    private StageStatus evaluateOutOfSampleStage(
        QualificationEvidenceInput input,
        List<GateDecision> gates,
        List<FailureSpec> failures
    ) {
        BacktestRunEntity oos = input.oosRun();
        if (oos == null) {
            gates.add(pendingGate("OOS_EVIDENCE_PRESENT", "Out-of-Sample Run Present",
                QualificationGateStage.OUT_OF_SAMPLE, "NONE", "DISJOINT_OOS_RUN", "backtest_runs:OOS_NONE",
                "Awaiting chronologically separated out-of-sample evaluation run."));
            return StageStatus.PENDING;
        }

        String source = "backtest_runs:" + oos.getExternalUuid();
        boolean distinctRun = input.backtestRun() == null
            || !Objects.equals(oos.getId(), input.backtestRun().getId());
        boolean chronoOk = false;
        if (distinctRun && input.backtestConfig() != null && input.oosConfig() != null) {
            Instant isEnd = input.backtestConfig().getEndDateUtc();
            Instant oosStart = input.oosConfig().getStartDateUtc();
            chronoOk = oosStart != null && isEnd != null && !oosStart.isBefore(isEnd);
        }
        gates.add(distinctRun && chronoOk
            ? passGate("OOS_CHRONOLOGICAL_SEPARATION", "Out-of-Sample Chronological Separation", QualificationGateStage.OUT_OF_SAMPLE, "DISJOINT", "OOS_START >= IS_END", source, "Out-of-sample period cleanly follows in-sample window with zero overlap.")
            : failGate("OOS_CHRONOLOGICAL_SEPARATION", "Out-of-Sample Chronological Separation", QualificationGateStage.OUT_OF_SAMPLE, distinctRun ? "OVERLAPPING_WINDOW" : "DUPLICATE_IS_RUN", "OOS_START >= IS_END", source, "Out-of-sample period must not reuse or overlap the in-sample window.", failures, "OOS_OVERLAP_OR_DUPLICATE"));

        boolean noLookahead = input.oosConfig() != null
            && input.oosConfig().getExecutionTiming() == BacktestExecutionTiming.NEXT_BAR_OPEN
            && (input.oosConfig().getRunMode() == BacktestRunMode.OUT_OF_SAMPLE || input.oosConfig().getRunMode() == BacktestRunMode.WALK_FORWARD || chronoOk);
        boolean hashOk = Objects.equals(oos.getStrategyVersion().getId(), input.version().getId())
            && oos.getStrategySpecHash() != null
            && oos.getStrategySpecHash().equals(input.version().getSpecSha256());
        boolean statusAndQuality = oos.getStatus() == BacktestStatus.COMPLETED
            && !Boolean.TRUE.equals(oos.getIsDegraded())
            && !input.oosCriticalDataQualityIssue();

        gates.add(hashOk && noLookahead && statusAndQuality
            ? passGate("OOS_REPRODUCIBILITY_NO_LOOKAHEAD", "OOS Reproducibility & Lookahead Guard", QualificationGateStage.OUT_OF_SAMPLE, "VERIFIED", "NEXT_BAR_OPEN+MATCH_HASH", source, "Spec hash matched and leakage-free NEXT_BAR_OPEN enforced.")
            : failGate("OOS_REPRODUCIBILITY_NO_LOOKAHEAD", "OOS Reproducibility & Lookahead Guard", QualificationGateStage.OUT_OF_SAMPLE, "VIOLATION_OR_INCOMPLETE", "NEXT_BAR_OPEN+MATCH_HASH", source, "OOS run failed hash match, data cleanliness, or NEXT_BAR_OPEN lookahead policy.", failures, "OOS_LOOKAHEAD_OR_HASH"));

        BacktestMetricsEntity m = input.oosMetrics();
        if (m == null) {
            gates.add(failGate("OOS_METRICS_PRESENT", "Out-of-Sample Metrics", QualificationGateStage.OUT_OF_SAMPLE, "MISSING", "PRESENT", source, "Missing OOS metrics snapshot.", failures, "OOS_METRICS_MISSING"));
            return StageStatus.FAIL;
        }

        boolean expOk = m.getExpectancyPerTrade() != null && m.getExpectancyPerTrade().compareTo(BigDecimal.ZERO) > 0
            && m.getNetPnl() != null && m.getNetPnl().compareTo(BigDecimal.ZERO) > 0;
        gates.add(expOk
            ? passGate("OOS_POSITIVE_EXPECTANCY", "Out-of-Sample Expectancy After Costs", QualificationGateStage.OUT_OF_SAMPLE, scale2(m.getExpectancyPerTrade()), "> 0.00", source, "Out-of-sample expectancy and net P&L are positive.")
            : failGate("OOS_POSITIVE_EXPECTANCY", "Out-of-Sample Expectancy After Costs", QualificationGateStage.OUT_OF_SAMPLE, m.getExpectancyPerTrade() == null ? "UNDEFINED" : scale2(m.getExpectancyPerTrade()), "> 0.00", source, "Out-of-sample expectancy after costs must be positive.", failures, "OOS_EXPECTANCY_NON_POSITIVE"));

        int oosTrades = m.getTotalTrades() != null ? m.getTotalTrades() : 0;
        boolean tradesOk = oosTrades >= MIN_OOS_TRADES;
        gates.add(tradesOk
            ? passGate("OOS_MIN_TRADES", "Out-of-Sample Completed Trades", QualificationGateStage.OUT_OF_SAMPLE, String.valueOf(oosTrades), ">= 15", source, "Out-of-sample trade count is sufficient.")
            : failGate("OOS_MIN_TRADES", "Out-of-Sample Completed Trades", QualificationGateStage.OUT_OF_SAMPLE, String.valueOf(oosTrades), ">= 15", source, "Out-of-sample requires >= 15 completed trades.", failures, "OOS_INSUFFICIENT_TRADES"));

        boolean ddOk = m.getMaxDrawdownPct() != null && m.getMaxDrawdownPct().compareTo(MAX_DRAWDOWN_PCT) <= 0
            && m.getProfitFactor() != null && m.getProfitFactor().compareTo(BigDecimal.ONE) > 0;
        gates.add(ddOk
            ? passGate("OOS_DRAWDOWN_AND_PF", "Out-of-Sample Drawdown & Profit Factor", QualificationGateStage.OUT_OF_SAMPLE, "DD=" + scale4(m.getMaxDrawdownPct()) + "%, PF=" + scale4(m.getProfitFactor()), "DD<=8% & PF>1.0", source, "OOS drawdown and profit factor within acceptable tolerances.")
            : failGate("OOS_DRAWDOWN_AND_PF", "Out-of-Sample Drawdown & Profit Factor", QualificationGateStage.OUT_OF_SAMPLE, m.getProfitFactor() == null ? "UNDEFINED_PF" : "DD=" + scale4(m.getMaxDrawdownPct()) + "%", "DD<=8% & PF>1.0", source, "OOS drawdown exceeded 8% or profit factor invalid/<= 1.0.", failures, "OOS_DRAWDOWN_OR_PF_FAIL"));

        return (distinctRun && chronoOk && hashOk && noLookahead && statusAndQuality && expOk && tradesOk && ddOk)
            ? StageStatus.PASS
            : StageStatus.FAIL;
    }

    private StageStatus evaluateWalkForwardStage(
        QualificationEvidenceInput input,
        List<GateDecision> gates,
        List<FailureSpec> failures
    ) {
        WalkForwardRunEntity wf = input.walkForwardRun();
        if (wf == null) {
            gates.add(pendingGate("WF_RUN_PRESENT", "Walk-Forward Study Present",
                QualificationGateStage.WALK_FORWARD, "NONE", "COMPLETED_WF_RUN", "walk_forward_runs:NONE",
                "Awaiting chronological walk-forward evaluation."));
            return StageStatus.PENDING;
        }
        String source = "walk_forward_runs:" + wf.getExternalUuid();
        List<OutOfSampleResultEntity> folds = input.walkForwardFolds() == null ? List.of() : input.walkForwardFolds();
        int declaredFolds = wf.getFoldCount() != null ? wf.getFoldCount() : 0;

        boolean versionOk = Objects.equals(wf.getStrategyVersion().getId(), input.version().getId());
        boolean completeOk = versionOk
            && wf.getStatus() == AsyncJobStatus.COMPLETED
            && declaredFolds >= MIN_WALK_FORWARD_FOLDS
            && folds.size() == declaredFolds;
        gates.add(completeOk
            ? passGate("WF_WINDOWS_COMPLETE", "Walk-Forward Chronological Windows Complete", QualificationGateStage.WALK_FORWARD, folds.size() + "/" + declaredFolds, ">= 2 COMPLETE", source, "All walk-forward folds executed and match strategy version.")
            : failGate("WF_WINDOWS_COMPLETE", "Walk-Forward Chronological Windows Complete", QualificationGateStage.WALK_FORWARD, folds.size() + "/" + declaredFolds, ">= 2 COMPLETE", source, "Walk-forward windows are incomplete, insufficient, or wrong strategy version.", failures, "WF_INCOMPLETE_WINDOWS"));

        if (folds.isEmpty()) {
            return StageStatus.FAIL;
        }

        // Consistency & anti-outlier check:
        // Pass requires >= 60% folds passing (oosNetPnl > 0 && oosMaxDD <= 8% && trades > 0)
        // AND no single fold contributes > 70% of gross positive OOS P&L while losing folds outnumber/offset it.
        int passedFolds = 0;
        int losingFolds = 0;
        BigDecimal totalPositiveOosPnl = BigDecimal.ZERO;
        BigDecimal maxSinglePositiveFoldPnl = BigDecimal.ZERO;
        BigDecimal netAggregateOosPnl = BigDecimal.ZERO;
        BigDecimal worstFoldDd = BigDecimal.ZERO;

        for (OutOfSampleResultEntity f : folds) {
            BigDecimal pnl = f.getOosNetPnl() != null ? f.getOosNetPnl() : BigDecimal.ZERO;
            BigDecimal dd = f.getOosMaxDrawdownPct() != null ? f.getOosMaxDrawdownPct() : MAX_DRAWDOWN_PCT.add(BigDecimal.ONE);
            netAggregateOosPnl = netAggregateOosPnl.add(pnl);
            if (dd.compareTo(worstFoldDd) > 0) {
                worstFoldDd = dd;
            }
            if (pnl.compareTo(BigDecimal.ZERO) > 0) {
                totalPositiveOosPnl = totalPositiveOosPnl.add(pnl);
                if (pnl.compareTo(maxSinglePositiveFoldPnl) > 0) {
                    maxSinglePositiveFoldPnl = pnl;
                }
            } else {
                losingFolds++;
            }
            if (Boolean.TRUE.equals(f.getPassedFold()) && pnl.compareTo(BigDecimal.ZERO) > 0 && dd.compareTo(MAX_DRAWDOWN_PCT) <= 0) {
                passedFolds++;
            }
        }

        BigDecimal passRatio = BigDecimal.valueOf(passedFolds)
            .divide(BigDecimal.valueOf(folds.size()), 4, RoundingMode.HALF_UP);
        boolean passRatioOk = passRatio.compareTo(MIN_WF_PASS_RATIO) >= 0 && netAggregateOosPnl.compareTo(BigDecimal.ZERO) > 0;

        BigDecimal topFoldShare = totalPositiveOosPnl.compareTo(BigDecimal.ZERO) > 0
            ? maxSinglePositiveFoldPnl.divide(totalPositiveOosPnl, 4, RoundingMode.HALF_UP)
            : BigDecimal.ONE;
        boolean noSingleOutlierSkew = !(losingFolds > passedFolds || (losingFolds >= 1 && topFoldShare.compareTo(MAX_WF_OUTLIER_CONTRIBUTION) > 0));

        gates.add(passRatioOk && noSingleOutlierSkew
            ? passGate("WF_CONSISTENCY_RATIO", "Walk-Forward Multi-Window Consistency", QualificationGateStage.WALK_FORWARD, passedFolds + "/" + folds.size() + " (" + passRatio + ")", ">= 0.6000 & no outlier skew", source, "Majority of windows profitable with bounded single-window concentration.")
            : failGate("WF_CONSISTENCY_RATIO", "Walk-Forward Multi-Window Consistency", QualificationGateStage.WALK_FORWARD, passedFolds + "/" + folds.size() + " (topShare=" + topFoldShare + ")", ">= 0.6000 & no outlier skew", source, "Failed windows too frequent or net result driven by a single outlier window.", failures, "WF_CONSISTENCY_FAILED"));

        BigDecimal stability = wf.getStabilityScore();
        boolean stabilityOk = stability != null && stability.compareTo(MIN_WF_STABILITY) >= 0 && worstFoldDd.compareTo(new BigDecimal("12.0000")) <= 0;
        gates.add(stabilityOk
            ? passGate("WF_STABILITY_AND_DRAWDOWN", "Walk-Forward Parameter Stability & Worst DD", QualificationGateStage.WALK_FORWARD, "stab=" + scale4(stability) + ", worstDD=" + scale4(worstFoldDd) + "%", "stab>=0.50 & worstDD<=12%", source, "IS-to-OOS parameter stability and window drawdown acceptable.")
            : failGate("WF_STABILITY_AND_DRAWDOWN", "Walk-Forward Parameter Stability & Worst DD", QualificationGateStage.WALK_FORWARD, stability == null ? "UNDEFINED" : "stab=" + scale4(stability) + ", worstDD=" + scale4(worstFoldDd) + "%", "stab>=0.50 & worstDD<=12%", source, "Parameter instability or excessive window drawdown detected.", failures, "WF_STABILITY_FAILED"));

        return (completeOk && passRatioOk && noSingleOutlierSkew && stabilityOk)
            ? StageStatus.PASS
            : StageStatus.FAIL;
    }

    public PaperComputedStats computePaperStats(PaperEvidenceInput paper, Instant evaluatedAtUtc) {
        if (paper == null || !paper.hasPaperPortfolio()) {
            return new PaperComputedStats(0, 0, null, BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP), null, null, null);
        }
        int actualDays = 0;
        if (paper.firstActivityUtc() != null && !evaluatedAtUtc.isBefore(paper.firstActivityUtc())) {
            actualDays = (int) Duration.between(paper.firstActivityUtc(), evaluatedAtUtc).toDays();
        }

        List<PaperPositionEntity> closed = paper.positions() == null
            ? List.of()
            : paper.positions().stream()
                .filter(p -> p.getStatus() == PositionStatus.CLOSED && p.getClosedAtUtc() != null)
                .sorted(Comparator.comparing(PaperPositionEntity::getClosedAtUtc).thenComparing(PaperPositionEntity::getId))
                .toList();

        if (!paper.capitalValid()
            || !paper.snapshotConsistent()
            || paper.startingCapital() == null
            || paper.startingCapital().compareTo(BigDecimal.ZERO) <= 0) {
            return new PaperComputedStats(actualDays, closed.size(), null, null, null, null, null);
        }

        BigDecimal startingCap = paper.startingCapital();

        BigDecimal sumWin = ZERO_8;
        BigDecimal sumLossAbs = ZERO_8;
        BigDecimal totalNet = ZERO_8;
        BigDecimal equity = startingCap;
        BigDecimal peak = startingCap;
        BigDecimal maxDdPct = BigDecimal.ZERO;

        for (PaperPositionEntity pos : closed) {
            BigDecimal net = pos.getNetPnlCumulative() != null
                ? pos.getNetPnlCumulative()
                : safeZero(pos.getRealizedGrossPnl())
                    .subtract(safeZero(pos.getPostedFees()))
                    .add(safeZero(pos.getPostedFundingSigned()))
                    .subtract(safeZero(pos.getAnalyticalSlippageVsReq()));
            totalNet = totalNet.add(net);
            if (net.compareTo(BigDecimal.ZERO) > 0) {
                sumWin = sumWin.add(net);
            } else if (net.compareTo(BigDecimal.ZERO) < 0) {
                sumLossAbs = sumLossAbs.add(net.abs());
            }
            equity = equity.add(net);
            if (equity.compareTo(peak) > 0) {
                peak = equity;
            }
            if (peak.compareTo(BigDecimal.ZERO) > 0) {
                BigDecimal dd = peak.subtract(equity).multiply(HUNDRED).divide(peak, 4, RoundingMode.HALF_UP);
                if (dd.compareTo(maxDdPct) > 0) {
                    maxDdPct = dd;
                }
            }
        }

        BigDecimal pf = (closed.size() > 0 && sumLossAbs.compareTo(BigDecimal.ZERO) > 0)
            ? sumWin.divide(sumLossAbs, 4, RoundingMode.HALF_UP)
            : null;
        BigDecimal expectancy = closed.isEmpty()
            ? null
            : totalNet.divide(BigDecimal.valueOf(closed.size()), 8, RoundingMode.HALF_UP);
        BigDecimal netReturnPct = totalNet.multiply(HUNDRED).divide(startingCap, 4, RoundingMode.HALF_UP);

        return new PaperComputedStats(
            actualDays,
            closed.size(),
            pf,
            maxDdPct.setScale(4, RoundingMode.HALF_UP),
            expectancy,
            totalNet.setScale(8, RoundingMode.HALF_UP),
            netReturnPct
        );
    }

    private StageStatus evaluatePaperTradingStage(
        PaperEvidenceInput paper,
        PaperComputedStats stats,
        List<GateDecision> gates,
        List<FailureSpec> failures
    ) {
        String source = "paper_trading_evidence";
        if (paper == null || !paper.hasPaperPortfolio()) {
            gates.add(pendingGate("PAPER_CALENDAR_DAYS", "Paper Trading Elapsed Calendar Days",
                QualificationGateStage.PAPER_TRADING, "0 days", ">= 60 days", source,
                "Awaiting active attributed paper-trading sessions."));
            gates.add(pendingGate("PAPER_COMPLETED_TRADES", "Paper Completed Trades Count",
                QualificationGateStage.PAPER_TRADING, "0 trades", ">= 50 trades", source,
                "Awaiting >= 50 closed paper trades."));
            return StageStatus.PENDING;
        }

        boolean snapshotOk = paper.snapshotConsistent();
        if (!snapshotOk) {
            gates.add(failGate(
                "PAPER_SNAPSHOT_CONSISTENCY",
                "Paper Evidence Snapshot Consistency",
                QualificationGateStage.PAPER_TRADING,
                "INCONSISTENT",
                "CONSISTENT_SNAPSHOT",
                source,
                paper.snapshotDetail() != null ? paper.snapshotDetail()
                    : "Concurrent mutation detected during paginated qualification evidence collection.",
                failures,
                "PAPER_SNAPSHOT_INCONSISTENT"
            ));
        }

        boolean capitalOk = paper.capitalValid()
            && paper.startingCapital() != null
            && paper.startingCapital().compareTo(MIN_PAPER_STARTING_CAPITAL) >= 0;
        String capitalObserved = paper.startingCapital() != null
            ? scale2(paper.startingCapital()) + " INR"
            : "UNVERIFIED";
        gates.add(capitalOk
            ? passGate("PAPER_STARTING_CAPITAL", "Authoritative Initial INR Paper Capital",
                QualificationGateStage.PAPER_TRADING, capitalObserved, ">= 10000.00 INR", source,
                "Verified initial eligible INR PAPER DEPOSIT ledger entry.")
            : failGate("PAPER_STARTING_CAPITAL", "Authoritative Initial INR Paper Capital",
                QualificationGateStage.PAPER_TRADING, capitalObserved, ">= 10000.00 INR", source,
                paper.capitalValidationDetail() != null ? paper.capitalValidationDetail()
                    : "Missing or invalid initial eligible INR PAPER deposit ledger evidence.",
                failures,
                paper.capitalValidationCode() != null ? paper.capitalValidationCode() : "PAPER_CAPITAL_INVALID"));

        boolean reconOk = paper.reconciledWithLedger();
        gates.add(reconOk
            ? passGate("PAPER_LEDGER_RECONCILIATION", "Dual-Ledger Paper Reconciliation", QualificationGateStage.PAPER_TRADING, "BALANCED", "BALANCED", source, "Paper orders, fills, positions, and cash transactions reconcile.")
            : failGate("PAPER_LEDGER_RECONCILIATION", "Dual-Ledger Paper Reconciliation", QualificationGateStage.PAPER_TRADING, "DISCREPANCY", "BALANCED", source, "Paper ledger reconciliation discrepancy: " + (paper.reconciliationNote() == null ? "Check discrepancy notes." : paper.reconciliationNote()), failures, "PAPER_RECONCILIATION_FAIL"));

        boolean riskOk = paper.unresolvedCriticalRiskViolations() == 0;
        gates.add(riskOk
            ? passGate("PAPER_RISK_VIOLATIONS", "Paper Critical Risk Violations", QualificationGateStage.PAPER_TRADING, "0", "0", source, "No unresolved critical risk violations attributed to this strategy version.")
            : failGate("PAPER_RISK_VIOLATIONS", "Paper Critical Risk Violations", QualificationGateStage.PAPER_TRADING, String.valueOf(paper.unresolvedCriticalRiskViolations()), "0", source, "Unresolved critical risk violation exists for strategy version.", failures, "PAPER_RISK_VIOLATION"));

        boolean ddOk;
        if (capitalOk && snapshotOk && stats.maxDrawdownPct() != null) {
            ddOk = stats.maxDrawdownPct().compareTo(MAX_DRAWDOWN_PCT) <= 0;
            gates.add(ddOk
                ? passGate("PAPER_MAX_DRAWDOWN", "Paper Maximum Drawdown", QualificationGateStage.PAPER_TRADING, scale4(stats.maxDrawdownPct()) + "%", "<= 8.0000%", source, "Forward paper drawdown within 8% limit.")
                : failGate("PAPER_MAX_DRAWDOWN", "Paper Maximum Drawdown", QualificationGateStage.PAPER_TRADING, scale4(stats.maxDrawdownPct()) + "%", "<= 8.0000%", source, "Paper trading exceeded 8% maximum drawdown limit.", failures, "PAPER_DRAWDOWN_EXCEEDED"));
        } else {
            ddOk = false;
            gates.add(failGate("PAPER_MAX_DRAWDOWN", "Paper Maximum Drawdown", QualificationGateStage.PAPER_TRADING,
                "UNVERIFIED", "<= 8.0000%", source,
                "Maximum drawdown cannot be verified without consistent evidence and valid initial INR capital.",
                failures, "PAPER_DRAWDOWN_UNVERIFIED"));
        }

        boolean daysOk = stats.actualDays() >= MIN_PAPER_DAYS;
        gates.add(daysOk
            ? passGate("PAPER_CALENDAR_DAYS", "Paper Trading Elapsed Calendar Days", QualificationGateStage.PAPER_TRADING, stats.actualDays() + " days", ">= 60 days", source, "Minimum 60 real calendar days elapsed since attributed paper activity.")
            : pendingGate("PAPER_CALENDAR_DAYS", "Paper Trading Elapsed Calendar Days", QualificationGateStage.PAPER_TRADING, stats.actualDays() + " days", ">= 60 days", source, "Elapsed calendar duration < 60 days; continues collecting live paper evidence."));

        boolean tradesOk = stats.actualCompletedTrades() >= MIN_PAPER_TRADES;
        gates.add(tradesOk
            ? passGate("PAPER_COMPLETED_TRADES", "Paper Completed Trades Count", QualificationGateStage.PAPER_TRADING, stats.actualCompletedTrades() + " trades", ">= 50 trades", source, "At least 50 completed paper trades recorded.")
            : pendingGate("PAPER_COMPLETED_TRADES", "Paper Completed Trades Count", QualificationGateStage.PAPER_TRADING, stats.actualCompletedTrades() + " trades", ">= 50 trades", source, "Fewer than 50 completed paper trades; continues collecting evidence."));

        boolean matured = daysOk && tradesOk;

        // Hard blockers fail immediately even if under 60d / 50 trades
        if (!snapshotOk || !capitalOk || !reconOk || !riskOk || !ddOk) {
            return StageStatus.FAIL;
        }

        if (!matured) {
            // Do not fail PF / expectancy prematurely before 60 days AND 50 trades are both reached!
            gates.add(pendingGate("PAPER_PROFIT_FACTOR", "Paper Profit Factor", QualificationGateStage.PAPER_TRADING,
                stats.profitFactor() == null ? "PENDING_SAMPLE" : scale4(stats.profitFactor()), ">= 1.5000", source,
                "Evaluated upon completing both 60 calendar days and 50 completed trades."));
            gates.add(pendingGate("PAPER_EXPECTANCY", "Paper Expectancy After Fees/Slippage/Funding", QualificationGateStage.PAPER_TRADING,
                stats.expectancyAfterCosts() == null ? "PENDING_SAMPLE" : scale2(stats.expectancyAfterCosts()), "> 0.00", source,
                "Evaluated upon completing both 60 calendar days and 50 completed trades."));
            return StageStatus.PENDING;
        }

        boolean pfOk = stats.profitFactor() != null && stats.profitFactor().compareTo(MIN_PROFIT_FACTOR) >= 0;
        gates.add(pfOk
            ? passGate("PAPER_PROFIT_FACTOR", "Paper Profit Factor", QualificationGateStage.PAPER_TRADING, scale4(stats.profitFactor()), ">= 1.5000", source, "Paper profit factor meets minimum threshold.")
            : failGate("PAPER_PROFIT_FACTOR", "Paper Profit Factor", QualificationGateStage.PAPER_TRADING, stats.profitFactor() == null ? "UNDEFINED" : scale4(stats.profitFactor()), ">= 1.5000", source, "Paper profit factor must be defined and >= 1.50.", failures, "PAPER_PROFIT_FACTOR_FAIL"));

        boolean expOk = stats.expectancyAfterCosts() != null && stats.expectancyAfterCosts().compareTo(BigDecimal.ZERO) > 0;
        gates.add(expOk
            ? passGate("PAPER_EXPECTANCY", "Paper Expectancy After Fees/Slippage/Funding", QualificationGateStage.PAPER_TRADING, scale2(stats.expectancyAfterCosts()), "> 0.00", source, "Paper expectancy after costs is strictly positive.")
            : failGate("PAPER_EXPECTANCY", "Paper Expectancy After Fees/Slippage/Funding", QualificationGateStage.PAPER_TRADING, stats.expectancyAfterCosts() == null ? "UNDEFINED" : scale2(stats.expectancyAfterCosts()), "> 0.00", source, "Paper expectancy after fees, slippage, and funding must be positive.", failures, "PAPER_EXPECTANCY_NON_POSITIVE"));

        return (pfOk && expOk) ? StageStatus.PASS : StageStatus.FAIL;
    }

    private long countCriticalBacktestRiskEvents(List<BacktestRiskEventEntity> events) {
        if (events == null || events.isEmpty()) {
            return 0L;
        }
        return events.stream()
            .filter(ev -> {
                String t = ev.getEventType() == null ? "" : ev.getEventType().toUpperCase();
                String r = ev.getReasonCode() == null ? "" : ev.getReasonCode().toUpperCase();
                return t.contains("HALT") || t.contains("CRITICAL") || r.contains("EMERGENCY") || r.contains("DRAWDOWN_HALT") || r.contains("LOOKAHEAD");
            })
            .count();
    }

    private GateDecision passGate(
        String code, String name, QualificationGateStage stage,
        String observed, String required, String source, String detail
    ) {
        return new GateDecision(code, name, stage, ValidationOutcome.PASS, observed, required, source, detail);
    }

    private GateDecision pendingGate(
        String code, String name, QualificationGateStage stage,
        String observed, String required, String source, String detail
    ) {
        return new GateDecision(code, name, stage, ValidationOutcome.INCOMPLETE, observed, required, source, detail);
    }

    private GateDecision failGate(
        String code, String name, QualificationGateStage stage,
        String observed, String required, String source, String detail,
        List<FailureSpec> failures, String failureCode
    ) {
        failures.add(new FailureSpec(failureCode, ValidationSeverity.BLOCKER, code, detail));
        return new GateDecision(code, name, stage, ValidationOutcome.FAIL, observed, required, source, detail);
    }

    private static BigDecimal safeZero(BigDecimal val) {
        return val == null ? BigDecimal.ZERO : val;
    }

    private static String scale4(BigDecimal val) {
        return val == null ? "0.0000" : val.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    private static String scale2(BigDecimal val) {
        return val == null ? "0.00" : val.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private enum StageStatus {
        PASS, FAIL, PENDING
    }
}
