package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.service.validation.AcceptanceGateEvaluator;
import com.algoforge.service.validation.AcceptanceGateEvaluator.PaperEvidenceInput;
import com.algoforge.service.validation.AcceptanceGateEvaluator.QualificationEvaluationOutput;
import com.algoforge.service.validation.AcceptanceGateEvaluator.QualificationEvidenceInput;
import java.lang.reflect.Field;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * Deterministic Section 11 gate unit tests across Stage A (Backtest), Stage B (OOS),
 * Stage C (Walk-Forward), and Stage D (60-day / 50-trade Paper Qualification).
 */
class AcceptanceGateEvaluatorUnitTest {

    private static final Instant NOW = Instant.parse("2026-12-07T12:00:00Z");
    private static final String HASH = "a".repeat(64);
    private final AcceptanceGateEvaluator evaluator = new AcceptanceGateEvaluator();

    @Test
    void backtestStageRejectsFailedMissingMetricsWrongHashAndDegradedData() {
        StrategyVersionEntity ver = version(1L, true, HASH);
        BacktestRunEntity failedBt = btRun(10L, ver, HASH, BacktestStatus.FAILED, false);
        BacktestConfigurationEntity btCfg = btCfg(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), BacktestRunMode.FULL, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity btMetrics = metrics("1.8000", "4.0000", "12.00", "600.00", 60);

        QualificationEvaluationOutput out1 = evaluator.evaluate(baseInput(ver, failedBt, btCfg, btMetrics, false, null, null, null, false, null, null, null));
        assertEquals(QualificationStatus.BACKTEST_FAILED, out1.qualificationStatus());
        assertFalse(out1.eligibleForManualLiveReview());

        // Undefined profit factor cannot pass
        BacktestRunEntity okBt = btRun(11L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestMetricsEntity noPf = metrics(null, "4.0000", "12.00", "600.00", 60);
        QualificationEvaluationOutput out2 = evaluator.evaluate(baseInput(ver, okBt, btCfg, noPf, false, null, null, null, false, null, null, null));
        assertEquals(QualificationStatus.BACKTEST_FAILED, out2.qualificationStatus());
        assertTrue(out2.failures().stream().anyMatch(f -> f.failureCode().equals("BT_PROFIT_FACTOR_LOW")));

        // Hash mismatch
        BacktestRunEntity badHashBt = btRun(12L, ver, "b".repeat(64), BacktestStatus.COMPLETED, false);
        QualificationEvaluationOutput out3 = evaluator.evaluate(baseInput(ver, badHashBt, btCfg, btMetrics, false, null, null, null, false, null, null, null));
        assertEquals(QualificationStatus.BACKTEST_FAILED, out3.qualificationStatus());
        assertTrue(out3.failures().stream().anyMatch(f -> f.failureCode().equals("BT_HASH_MISMATCH")));

        // Degraded data quality cannot pass
        BacktestRunEntity degBt = btRun(13L, ver, HASH, BacktestStatus.COMPLETED, true);
        QualificationEvaluationOutput out4 = evaluator.evaluate(baseInput(ver, degBt, btCfg, btMetrics, false, null, null, null, false, null, null, null));
        assertEquals(QualificationStatus.BACKTEST_FAILED, out4.qualificationStatus());
        assertTrue(out4.failures().stream().anyMatch(f -> f.failureCode().equals("BT_DATA_QUALITY_CRITICAL")));
    }

    @Test
    void outOfSampleRejectsOverlappingPeriodsInsufficientTradesLookaheadAndNegativeExpectancy() {
        StrategyVersionEntity ver = version(1L, true, HASH);
        BacktestRunEntity isBt = btRun(10L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity isCfg = btCfg(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), BacktestRunMode.IN_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity isMetrics = metrics("1.8000", "4.0000", "12.00", "600.00", 60);

        // Overlapping window
        BacktestRunEntity oosBt = btRun(20L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity overlapCfg = btCfg(Instant.parse("2026-05-15T00:00:00Z"), Instant.parse("2026-07-01T00:00:00Z"), BacktestRunMode.OUT_OF_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity oosMetrics = metrics("1.6000", "3.0000", "10.00", "200.00", 20);
        QualificationEvaluationOutput overlapOut = evaluator.evaluate(baseInput(ver, isBt, isCfg, isMetrics, false, oosBt, overlapCfg, oosMetrics, false, null, null, null));
        assertEquals(QualificationStatus.OUT_OF_SAMPLE_FAILED, overlapOut.qualificationStatus());
        assertTrue(overlapOut.failures().stream().anyMatch(f -> f.failureCode().equals("OOS_OVERLAP_OR_DUPLICATE")));

        // Valid chronology, but lookahead timing (SIGNAL_BAR_CLOSE) + negative expectancy + insufficient trades
        BacktestConfigurationEntity lookaheadCfg = btCfg(Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"), BacktestRunMode.OUT_OF_SAMPLE, BacktestExecutionTiming.SIGNAL_BAR_CLOSE);
        BacktestMetricsEntity badOosMetrics = metrics("0.9000", "5.0000", "-2.00", "-10.00", 5);
        QualificationEvaluationOutput badOut = evaluator.evaluate(baseInput(ver, isBt, isCfg, isMetrics, false, oosBt, lookaheadCfg, badOosMetrics, false, null, null, null));
        assertEquals(QualificationStatus.OUT_OF_SAMPLE_FAILED, badOut.qualificationStatus());
        assertTrue(badOut.failures().stream().anyMatch(f -> f.failureCode().equals("OOS_LOOKAHEAD_OR_HASH")));
        assertTrue(badOut.failures().stream().anyMatch(f -> f.failureCode().equals("OOS_EXPECTANCY_NON_POSITIVE")));
        assertTrue(badOut.failures().stream().anyMatch(f -> f.failureCode().equals("OOS_INSUFFICIENT_TRADES")));
    }

    @Test
    void walkForwardRejectsSingleOutlierWindowMaskingMultipleFailuresMissingWindowsAndInstability() {
        StrategyVersionEntity ver = version(1L, true, HASH);
        BacktestRunEntity isBt = btRun(10L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity isCfg = btCfg(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), BacktestRunMode.IN_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity isMetrics = metrics("1.8000", "4.0000", "12.00", "600.00", 60);
        BacktestRunEntity oosBt = btRun(20L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity oosCfg = btCfg(Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"), BacktestRunMode.OUT_OF_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity oosMetrics = metrics("1.6500", "3.5000", "10.00", "200.00", 20);

        // Outlier case: 1 massive +5000 fold & 3 losing folds -> positive net aggregate but must FAIL
        WalkForwardRunEntity outlierWf = wfRun(ver, 4, "0.7500", AsyncJobStatus.COMPLETED);
        List<OutOfSampleResultEntity> outlierFolds = List.of(
            fold(1, "5000.00", "2.0000", true),
            fold(2, "-200.00", "5.0000", false),
            fold(3, "-150.00", "6.0000", false),
            fold(4, "-100.00", "4.0000", false)
        );
        QualificationEvaluationOutput outlierOut = evaluator.evaluate(baseInput(ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, outlierWf, outlierFolds, null));
        assertEquals(QualificationStatus.WALK_FORWARD_FAILED, outlierOut.qualificationStatus());
        assertTrue(outlierOut.failures().stream().anyMatch(f -> f.failureCode().equals("WF_CONSISTENCY_FAILED")));

        // Missing windows + low stability
        WalkForwardRunEntity missingWf = wfRun(ver, 3, "0.3500", AsyncJobStatus.COMPLETED);
        List<OutOfSampleResultEntity> partialFolds = List.of(
            fold(1, "100.00", "2.0000", true),
            fold(2, "120.00", "3.0000", true)
        );
        QualificationEvaluationOutput missingOut = evaluator.evaluate(baseInput(ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, missingWf, partialFolds, null));
        assertEquals(QualificationStatus.WALK_FORWARD_FAILED, missingOut.qualificationStatus());
        assertTrue(missingOut.failures().stream().anyMatch(f -> f.failureCode().equals("WF_INCOMPLETE_WINDOWS")));
        assertTrue(missingOut.failures().stream().anyMatch(f -> f.failureCode().equals("WF_STABILITY_FAILED")));
    }

    @Test
    void paperQualificationEnforcesBoth60DaysAnd50ClosedTradesReconciliationAndRisk() {
        StrategyVersionEntity ver = version(1L, true, HASH);
        BacktestRunEntity isBt = btRun(10L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity isCfg = btCfg(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), BacktestRunMode.IN_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity isMetrics = metrics("1.8000", "4.0000", "12.00", "600.00", 60);
        BacktestRunEntity oosBt = btRun(20L, ver, HASH, BacktestStatus.COMPLETED, false);
        BacktestConfigurationEntity oosCfg = btCfg(Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"), BacktestRunMode.OUT_OF_SAMPLE, BacktestExecutionTiming.NEXT_BAR_OPEN);
        BacktestMetricsEntity oosMetrics = metrics("1.6500", "3.5000", "10.00", "200.00", 20);
        WalkForwardRunEntity wf = wfRun(ver, 3, "0.8000", AsyncJobStatus.COMPLETED);
        List<OutOfSampleResultEntity> wfFolds = List.of(
            fold(1, "200.00", "2.0000", true),
            fold(2, "180.00", "3.0000", true),
            fold(3, "190.00", "2.5000", true)
        );

        // Case 1: 59 days + 55 closed trades -> remains PAPER_TRADING_IN_PROGRESS
        List<PaperPositionEntity> fiftyFiveClosed = buildClosedAndOpenPositions(55, 5, NOW.minus(59, ChronoUnit.DAYS));
        QualificationEvaluationOutput underDays = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(true, new BigDecimal("10000"), NOW.minus(59, ChronoUnit.DAYS), fiftyFiveClosed, true, null, 0)
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_IN_PROGRESS, underDays.qualificationStatus());
        assertEquals(59, underDays.paperStats().actualDays());
        assertEquals(55, underDays.paperStats().actualCompletedTrades());
        assertFalse(underDays.eligibleForManualLiveReview());

        // Case 2: 60 days + 49 closed trades (+ 3 open excluded) -> remains PAPER_TRADING_IN_PROGRESS
        List<PaperPositionEntity> fortyNineClosed = buildClosedAndOpenPositions(49, 3, NOW.minus(60, ChronoUnit.DAYS));
        QualificationEvaluationOutput underTrades = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(true, new BigDecimal("10000"), NOW.minus(60, ChronoUnit.DAYS), fortyNineClosed, true, null, 0)
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_IN_PROGRESS, underTrades.qualificationStatus());
        assertEquals(60, underTrades.paperStats().actualDays());
        assertEquals(49, underTrades.paperStats().actualCompletedTrades());
        assertFalse(underTrades.eligibleForManualLiveReview());

        // Case 3: Exactly 60 days + 50 closed trades + reconciled + 0 risk violations -> READY_FOR_INDEPENDENT_REVIEW
        List<PaperPositionEntity> exactFiftyClosed = buildClosedAndOpenPositions(50, 2, NOW.minus(60, ChronoUnit.DAYS));
        QualificationEvaluationOutput ready = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(true, new BigDecimal("10000"), NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, true, null, 0)
        ));
        assertEquals(QualificationStatus.READY_FOR_INDEPENDENT_REVIEW, ready.qualificationStatus());
        assertEquals(ValidationOutcome.PASS, ready.overallOutcome());
        assertTrue(ready.eligibleForManualLiveReview());
        assertNotNull(ready.paperStats().profitFactor());
        assertTrue(ready.paperStats().profitFactor().compareTo(new BigDecimal("1.5000")) >= 0);

        // Case 4: Reconciliation failure -> immediate PAPER_TRADING_FAILED
        QualificationEvaluationOutput badRecon = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(true, new BigDecimal("10000"), NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, false, "cash mismatch", 0)
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_FAILED, badRecon.qualificationStatus());
        assertTrue(badRecon.failures().stream().anyMatch(f -> f.failureCode().equals("PAPER_RECONCILIATION_FAIL")));

        // Case 5: Critical risk violation -> immediate PAPER_TRADING_FAILED
        QualificationEvaluationOutput riskFail = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(true, new BigDecimal("10000"), NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, true, null, 1)
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_FAILED, riskFail.qualificationStatus());
        assertTrue(riskFail.failures().stream().anyMatch(f -> f.failureCode().equals("PAPER_RISK_VIOLATION")));

        // Case 6: Initial capital < INR 10,000 fails closed without fabricated fallback math
        QualificationEvaluationOutput lowCapFail = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(
                true, false, "PAPER_CAPITAL_BELOW_MINIMUM",
                "Initial eligible INR PAPER DEPOSIT (9999.99 INR) is below required 10000.00 INR minimum.",
                new BigDecimal("9999.99000000"), true, null,
                NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, true, null, 0
            )
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_FAILED, lowCapFail.qualificationStatus());
        assertEquals(ValidationOutcome.FAIL, lowCapFail.overallOutcome());
        assertFalse(lowCapFail.eligibleForManualLiveReview());
        assertNull(lowCapFail.paperStats().maxDrawdownPct());
        assertNull(lowCapFail.paperStats().netReturnPct());
        assertTrue(lowCapFail.failures().stream().anyMatch(f -> f.failureCode().equals("PAPER_CAPITAL_BELOW_MINIMUM")));

        // Case 7: Snapshot inconsistency fails closed
        QualificationEvaluationOutput snapshotFail = evaluator.evaluate(baseInput(
            ver, isBt, isCfg, isMetrics, false, oosBt, oosCfg, oosMetrics, false, wf, wfFolds,
            new PaperEvidenceInput(
                true, true, null, null,
                new BigDecimal("10000.00000000"), false, "Pre/post watermark mismatch",
                NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, true, null, 0
            )
        ));
        assertEquals(QualificationStatus.PAPER_TRADING_FAILED, snapshotFail.qualificationStatus());
        assertFalse(snapshotFail.eligibleForManualLiveReview());
        assertTrue(snapshotFail.failures().stream().anyMatch(f -> f.failureCode().equals("PAPER_SNAPSHOT_INCONSISTENT")));

        // Case 8: Return and drawdown computed strictly against original starting capital (no default fallback on 0/null)
        assertEquals(new BigDecimal("26.0000"), ready.paperStats().netReturnPct());
        assertEquals(new BigDecimal("2600.00000000"), ready.paperStats().totalNetPnl());
        PaperEvidenceInput nullCapInput = new PaperEvidenceInput(
            true, false, "PAPER_CAPITAL_MISSING", "Missing deposit",
            null, true, null, NOW.minus(60, ChronoUnit.DAYS), exactFiftyClosed, true, null, 0
        );
        var noFallbackStats = evaluator.computePaperStats(nullCapInput, NOW);
        assertNull(noFallbackStats.maxDrawdownPct());
        assertNull(noFallbackStats.netReturnPct());
    }

    private static List<PaperPositionEntity> buildClosedAndOpenPositions(int closedCount, int openCount, Instant startUtc) {
        List<PaperPositionEntity> list = new ArrayList<>();
        // Pattern: 3 wins of +100 net after costs, 1 loss of -100 net -> PF = 300/100 = 3.00 >= 1.50
        for (int i = 0; i < closedCount; i++) {
            PaperPositionEntity p = new PaperPositionEntity();
            setId(p, (long) (i + 1));
            p.setStatus(PositionStatus.CLOSED);
            p.setOpenedAtUtc(startUtc.plus(i, ChronoUnit.HOURS));
            p.setClosedAtUtc(startUtc.plus(i + 1, ChronoUnit.HOURS));
            BigDecimal gross = (i % 4 == 3) ? new BigDecimal("-90.00") : new BigDecimal("110.00");
            p.setRealizedGrossPnl(gross);
            p.setPostedFees(new BigDecimal("6.00"));
            p.setPostedFundingSigned(new BigDecimal("-2.00"));
            p.setAnalyticalSlippageVsReq(new BigDecimal("2.00"));
            // Net = gross - fees + funding - slippage = -100 on loss, +100 on win
            p.setNetPnlCumulative(null);
            list.add(p);
        }
        for (int j = 0; j < openCount; j++) {
            PaperPositionEntity open = new PaperPositionEntity();
            setId(open, (long) (closedCount + j + 1));
            open.setStatus(PositionStatus.OPEN);
            open.setOpenedAtUtc(startUtc.plus(closedCount + j, ChronoUnit.HOURS));
            open.setRealizedGrossPnl(new BigDecimal("9999.00"));
            list.add(open);
        }
        return list;
    }

    private static QualificationEvidenceInput baseInput(
        StrategyVersionEntity ver,
        BacktestRunEntity btRun,
        BacktestConfigurationEntity btCfg,
        BacktestMetricsEntity btMetrics,
        boolean btCritQuality,
        BacktestRunEntity oosRun,
        BacktestConfigurationEntity oosCfg,
        BacktestMetricsEntity oosMetrics,
        boolean oosCritQuality,
        WalkForwardRunEntity wfRun,
        List<OutOfSampleResultEntity> wfFolds,
        PaperEvidenceInput paper
    ) {
        return new QualificationEvidenceInput(
            ver, btRun, btCfg, btMetrics, List.<BacktestRiskEventEntity>of(), btCritQuality,
            oosRun, oosCfg, oosMetrics, List.<BacktestRiskEventEntity>of(), oosCritQuality,
            wfRun, wfFolds, paper, NOW
        );
    }

    private static StrategyVersionEntity version(Long id, boolean immutable, String sha) {
        StrategyVersionEntity v = new StrategyVersionEntity();
        setId(v, id);
        v.setExternalUuid(UUID.randomUUID());
        v.setIsImmutable(immutable);
        v.setSpecSha256(sha);
        v.setVersionSemver("1.0.0");
        return v;
    }

    private static BacktestRunEntity btRun(Long id, StrategyVersionEntity ver, String hash, BacktestStatus status, boolean degraded) {
        BacktestRunEntity r = new BacktestRunEntity();
        setId(r, id);
        r.setExternalUuid(UUID.randomUUID());
        r.setStrategyVersion(ver);
        r.setStrategySpecHash(hash);
        r.setStatus(status);
        r.setIsDegraded(degraded);
        return r;
    }

    private static BacktestConfigurationEntity btCfg(Instant start, Instant end, BacktestRunMode mode, BacktestExecutionTiming timing) {
        BacktestConfigurationEntity c = new BacktestConfigurationEntity();
        c.setStartDateUtc(start);
        c.setEndDateUtc(end);
        c.setRunMode(mode);
        c.setExecutionTiming(timing);
        return c;
    }

    private static BacktestMetricsEntity metrics(String pf, String dd, String exp, String netPnl, int trades) {
        BacktestMetricsEntity m = new BacktestMetricsEntity();
        m.setProfitFactor(pf != null ? new BigDecimal(pf) : null);
        m.setMaxDrawdownPct(new BigDecimal(dd));
        m.setExpectancyPerTrade(new BigDecimal(exp));
        m.setNetPnl(new BigDecimal(netPnl));
        m.setTotalTrades(trades);
        return m;
    }

    private static WalkForwardRunEntity wfRun(StrategyVersionEntity ver, int folds, String stability, AsyncJobStatus status) {
        WalkForwardRunEntity w = new WalkForwardRunEntity();
        w.setExternalUuid(UUID.randomUUID());
        w.setStrategyVersion(ver);
        w.setFoldCount((short) folds);
        w.setStabilityScore(new BigDecimal(stability));
        w.setStatus(status);
        return w;
    }

    private static OutOfSampleResultEntity fold(int idx, String pnl, String dd, boolean passed) {
        OutOfSampleResultEntity f = new OutOfSampleResultEntity();
        f.setFoldIndex((short) idx);
        f.setOosNetPnl(new BigDecimal(pnl));
        f.setOosMaxDrawdownPct(new BigDecimal(dd));
        f.setPassedFold(passed);
        f.setOosTradesCount(10);
        return f;
    }

    private static void setId(Object entity, Long id) {
        try {
            Field f = entity.getClass().getDeclaredField("id");
            f.setAccessible(true);
            f.set(entity, id);
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
