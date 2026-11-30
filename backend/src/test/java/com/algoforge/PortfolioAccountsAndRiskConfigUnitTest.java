package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.DailyPnlEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioRiskLimitEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyRiskLimitEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.DailyPnlDayStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import com.algoforge.enums.TradingMode;
import java.math.BigDecimal;
import java.time.LocalTime;
import org.junit.jupiter.api.Test;

class PortfolioAccountsAndRiskConfigUnitTest {

    @Test
    void v6EnumsMatchDatabaseValuesExactly() {
        assertEquals(2, AccountScope.values().length);
        assertEquals(2, TradingMode.values().length);
        assertEquals(8, PortfolioTransactionEntryType.values().length);
        assertEquals(7, ReversiblePortfolioEntryType.values().length);
        assertEquals(2, DailyPnlDayStatus.values().length);
    }

    @Test
    void defaultsAndSafeEqualityPreservePortfolioAndRiskIntegrity() {
        PortfolioEntity portfolio = new PortfolioEntity();
        assertTrue(portfolio.getIsActive());
        portfolio.setAccountScope(AccountScope.PAPER);
        portfolio.setPortfolioName("Paper Core");
        portfolio.setReportingCurrency("USDT");
        assertTrue(portfolio.toString().contains("PAPER"));

        PortfolioBalanceEntity balance = new PortfolioBalanceEntity();
        assertEquals(BigDecimal.ZERO, balance.getRealizedNetPnlCumulative());
        assertEquals(BigDecimal.ZERO, balance.getUnrealizedGrossPnlCurrent());
        assertEquals(0L, balance.getVersion());

        PortfolioTransactionEntity tx = new PortfolioTransactionEntity();
        assertEquals(BigDecimal.ZERO, tx.getMarginDeltaSettlement());
        tx.setEntryType(PortfolioTransactionEntryType.DEPOSIT);
        tx.setIdempotencyKey("idem-1");
        assertTrue(tx.toString().contains("DEPOSIT"));

        DailyPnlEntity dailyPnl = new DailyPnlEntity();
        assertEquals(BigDecimal.ZERO, dailyPnl.getRealizedGrossPnl());
        assertEquals(BigDecimal.ZERO, dailyPnl.getNetCapitalFlows());
        assertEquals(0, dailyPnl.getTradesCount());

        RiskProfileEntity profile = new RiskProfileEntity();
        assertFalse(profile.getIsDefault());
        profile.setProfileCode("BALANCED");
        profile.setTradingMode(TradingMode.PAPER);
        RiskProfileEntity otherProfile = new RiskProfileEntity();
        otherProfile.setProfileCode("CONSERVATIVE");
        assertEquals(profile, profile);
        assertNotEquals(profile, otherProfile);

        RiskConfigurationEntity riskConfig = new RiskConfigurationEntity();
        assertTrue(riskConfig.getIsActive());
        assertEquals("Asia/Kolkata", riskConfig.getTradingDayTimezone());
        assertEquals(LocalTime.MIDNIGHT, riskConfig.getDailyCutoffLocalTime());
        assertTrue(riskConfig.getDynamicLeverageEnabled());
        assertEquals(new BigDecimal("0.7000"), riskConfig.getCorrelationThreshold());
        assertEquals(0L, riskConfig.getVersion());

        PortfolioRiskLimitEntity portLimits = new PortfolioRiskLimitEntity();
        assertFalse(portLimits.getAutoFlattenOnEmergency());

        StrategyRiskLimitEntity strategyLimits = new StrategyRiskLimitEntity();
        assertEquals(90, strategyLimits.getDuplicateCooldownSeconds());
    }
}
