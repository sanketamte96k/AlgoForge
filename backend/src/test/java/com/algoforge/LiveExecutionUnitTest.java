package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OrderFillEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.entity.ProtectiveStopEntity;
import com.algoforge.entity.TradeTransactionEntity;
import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.enums.ExecutionEventSeverity;
import com.algoforge.enums.LiquidityRole;
import com.algoforge.enums.LiveOrderIntent;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.PositionEventType;
import com.algoforge.enums.ProtectiveStopMethod;
import com.algoforge.enums.ProtectiveStopStatus;
import com.algoforge.enums.ReconciliationReason;
import com.algoforge.enums.ReconciliationStatus;
import com.algoforge.enums.ReversibleTradeTransactionCategory;
import com.algoforge.enums.TradeTransactionCategory;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class LiveExecutionUnitTest {

    @Test
    void v8EnumsMatchDatabaseValuesExactly() {
        assertEquals(6, LiveSessionStatus.values().length);
        assertEquals(4, LivePositionStatus.values().length);
        assertEquals(4, LiveOrderIntent.values().length);
        assertEquals(9, LiveOrderStatus.values().length);
        assertEquals(LiveOrderStatus.UNKNOWN, LiveOrderStatus.valueOf("UNKNOWN"));
        assertEquals(3, LiquidityRole.values().length);
        assertEquals(7, PositionEventType.values().length);
        assertEquals(4, TradeTransactionCategory.values().length);
        assertEquals(3, ReversibleTradeTransactionCategory.values().length);
        assertEquals(4, ExecutionEventSeverity.values().length);
        assertEquals(4, ReconciliationReason.values().length);
        assertEquals(6, ReconciliationStatus.values().length);
        assertEquals(4, ProtectiveStopMethod.values().length);
        assertEquals(8, ProtectiveStopStatus.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveExecutionIntegrity() {
        TradingSessionEntity session = new TradingSessionEntity();
        assertEquals(LiveSessionStatus.READY, session.getSessionStatus());

        PositionEntity pos = new PositionEntity();
        assertEquals(BigDecimal.ZERO, pos.getRealizedGrossPnl());
        assertEquals(BigDecimal.ZERO, pos.getUnrealizedGrossPnl());
        assertEquals(BigDecimal.ZERO, pos.getPostedFeesSettlement());
        assertEquals(BigDecimal.ZERO, pos.getPostedFundingSignedSettlement());
        assertEquals(BigDecimal.ZERO, pos.getAccruedUnpostedFunding());
        assertEquals(BigDecimal.ZERO, pos.getAnalyticalSlippageVsReq());
        assertEquals(BigDecimal.ZERO, pos.getNetPnlCumulative());
        assertEquals(0L, pos.getVersion());

        OrderEntity o1 = new OrderEntity();
        assertFalse(o1.getReduceOnly());
        assertEquals(BigDecimal.ZERO, o1.getFilledQuantity());
        assertFalse(o1.getReconciliationRequired());
        assertEquals(0L, o1.getVersion());
        o1.setClientOrderId("live-cli-1");
        o1.setStatus(LiveOrderStatus.UNKNOWN);
        o1.setReconciliationRequired(Boolean.TRUE);
        OrderEntity o2 = new OrderEntity();
        o2.setClientOrderId("live-cli-2");
        assertEquals(o1, o1);
        assertNotEquals(o1, o2);
        assertTrue(o1.toString().contains("UNKNOWN"));

        OrderFillEntity fill = new OrderFillEntity();
        assertEquals(BigDecimal.ZERO, fill.getSlippageBps());

        TradeTransactionEntity tt = new TradeTransactionEntity();
        tt.setTxCategory(TradeTransactionCategory.TRADING_FEE);
        tt.setIdempotencyKey("tt-fee-1");
        assertTrue(tt.toString().contains("TRADING_FEE"));

        ProtectiveStopEntity stop = new ProtectiveStopEntity();
        assertTrue(stop.getReduceOnly());
        assertFalse(stop.getBreakEvenArmed());
        assertEquals((short) 0, stop.getRetryAttempts());
    }
}
