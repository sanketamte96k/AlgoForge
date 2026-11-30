package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.SignalEntity;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.ReversiblePaperTransactionType;
import com.algoforge.enums.SignalIntent;
import com.algoforge.enums.SignalProcessingStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class SignalsAndPaperTradingUnitTest {

    @Test
    void v7EnumsMatchDatabaseValuesExactly() {
        assertEquals(2, SignalIntent.values().length);
        assertEquals(4, SignalProcessingStatus.values().length);
        assertEquals(4, PaperSessionStatus.values().length);
        assertEquals(3, PositionStatus.values().length);
        assertEquals(3, OrderIntent.values().length);
        assertEquals(4, OrderType.values().length);
        assertEquals(8, OrderStatus.values().length);
        assertEquals(5, PaperTransactionType.values().length);
        assertEquals(4, ReversiblePaperTransactionType.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveSimulationLedgerIntegrity() {
        PaperPositionEntity pos = new PaperPositionEntity();
        assertEquals(BigDecimal.ZERO, pos.getRealizedGrossPnl());
        assertEquals(BigDecimal.ZERO, pos.getUnrealizedGrossPnl());
        assertEquals(BigDecimal.ZERO, pos.getPostedFees());
        assertEquals(BigDecimal.ZERO, pos.getPostedFundingSigned());
        assertEquals(BigDecimal.ZERO, pos.getAccruedUnpostedFunding());
        assertEquals(BigDecimal.ZERO, pos.getAnalyticalSlippageVsReq());
        assertEquals(BigDecimal.ZERO, pos.getNetPnlCumulative());
        assertEquals(0L, pos.getVersion());

        PaperOrderEntity order = new PaperOrderEntity();
        assertEquals(BigDecimal.ZERO, order.getFilledQuantity());
        assertEquals(0L, order.getVersion());
        order.setClientOrderId("paper-cli-1");
        order.setStatus(OrderStatus.CREATED);
        order.setOrderType(OrderType.LIMIT);
        assertTrue(order.toString().contains("paper-cli-1"));

        SignalEntity s1 = new SignalEntity();
        s1.setTargetMode(TradingMode.PAPER);
        s1.setDirection(TradeSide.LONG);
        s1.setIntent(SignalIntent.ENTRY);
        s1.setProcessingStatus(SignalProcessingStatus.RECEIVED);
        SignalEntity s2 = new SignalEntity();
        s2.setProcessingStatus(SignalProcessingStatus.REJECTED);
        assertEquals(s1, s1);
        assertNotEquals(s1, s2);
        assertTrue(s1.toString().contains("PAPER"));

        PaperTransactionEntity tx = new PaperTransactionEntity();
        tx.setTxType(PaperTransactionType.VIRTUAL_SEED);
        tx.setSettlementCurrency("USDT");
        tx.setIdempotencyKey("ptx-seed-1");
        assertTrue(tx.toString().contains("VIRTUAL_SEED"));
    }
}
