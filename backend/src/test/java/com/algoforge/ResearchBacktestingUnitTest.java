package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.BacktestTradeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.DataQualityStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.WalkForwardSplitMethod;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class ResearchBacktestingUnitTest {

    @Test
    void v4EnumsMatchDatabaseValuesExactly() {
        assertEquals(4, AsyncJobStatus.values().length);
        assertEquals(4, DataQualityStatus.values().length);
        assertEquals(3, CandleQualityFlag.values().length);
        assertEquals(5, BacktestStatus.values().length);
        assertEquals(2, TradeSide.values().length);
        assertEquals(2, WalkForwardSplitMethod.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveReproducibility() {
        HistoricalCandleEntity candle = new HistoricalCandleEntity();
        assertTrue(candle.getIsClosed());
        assertEquals(CandleQualityFlag.CLEAN, candle.getQualityFlag());
        assertFalse(candle.getArchivedInParquet());

        BacktestConfigurationEntity config = new BacktestConfigurationEntity();
        assertTrue(config.getIncludeFunding());

        BacktestTradeEntity trade = new BacktestTradeEntity();
        assertEquals(BigDecimal.ZERO, trade.getAnalyticalSlippageVsReq());

        BacktestRunEntity r1 = new BacktestRunEntity();
        r1.setCorrelationId("corr-1");
        BacktestRunEntity r2 = new BacktestRunEntity();
        r2.setCorrelationId("corr-2");
        assertEquals(r1, r1);
        assertNotEquals(r1, r2);
        assertTrue(r1.toString().contains("corr-1"));
    }
}
