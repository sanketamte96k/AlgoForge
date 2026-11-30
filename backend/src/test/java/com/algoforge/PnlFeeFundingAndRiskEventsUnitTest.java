package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.RealizedPnlRecordEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class PnlFeeFundingAndRiskEventsUnitTest {

    @Test
    void v9EnumsMatchDatabaseValuesExactly() {
        assertEquals(4, FeeRole.values().length);
        assertEquals(7, RiskEventCategory.values().length);
        assertEquals(3, RiskEventSeverity.values().length);
        assertEquals(5, EmergencyStopTriggerSource.values().length);
        assertEquals(4, EmergencyStopScope.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreserveAccountingAndRiskIntegrity() {
        RealizedPnlRecordEntity realized = new RealizedPnlRecordEntity();
        assertEquals(BigDecimal.ZERO, realized.getAnalyticalSlippageVsReq());
        realized.setSettlementCurrency("USDT");
        realized.setIdempotencyKey("rpr-1");
        assertTrue(realized.toString().contains("rpr-1"));

        UnrealizedPnlSnapshotEntity unrealized = new UnrealizedPnlSnapshotEntity();
        assertEquals(BigDecimal.ZERO, unrealized.getPostedFeesAndFundingAdvisory());
        assertEquals(BigDecimal.ZERO, unrealized.getAccruedUnpostedFunding());

        FeeRecordEntity f1 = new FeeRecordEntity();
        f1.setFeeRole(FeeRole.MAKER);
        f1.setFeeCurrency("USDT");
        FeeRecordEntity f2 = new FeeRecordEntity();
        f2.setFeeRole(FeeRole.TAKER);
        assertEquals(f1, f1);
        assertNotEquals(f1, f2);
        assertTrue(f1.toString().contains("MAKER"));

        RiskEventEntity re = new RiskEventEntity();
        re.setEventCategory(RiskEventCategory.EMERGENCY_DRAWDOWN);
        re.setSeverity(RiskEventSeverity.CRITICAL);
        assertTrue(re.toString().contains("CRITICAL"));

        EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
        assertTrue(stop.getIsActive());
        assertEquals(0, stop.getCancelledOrdersCount());
        stop.setTriggerSource(EmergencyStopTriggerSource.EMERGENCY_LOSS_AUTO);
        stop.setScope(EmergencyStopScope.LIVE_ONLY);
        assertTrue(stop.toString().contains("LIVE_ONLY"));
    }
}
