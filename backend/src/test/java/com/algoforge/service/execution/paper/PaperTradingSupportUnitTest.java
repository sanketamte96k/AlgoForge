package com.algoforge.service.execution.paper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class PaperTradingSupportUnitTest {

    @Test
    void shouldAllowOnlySupportedBtcEthPaxgPaperInstruments() {
        assertTrue(PaperTradingSupport.isSupportedPaperAsset(instrument("BTCUSD", true)));
        assertTrue(PaperTradingSupport.isSupportedPaperAsset(instrument("ETHUSD", true)));
        assertTrue(PaperTradingSupport.isSupportedPaperAsset(instrument("PAXGUSD", true)));

        assertFalse(PaperTradingSupport.isSupportedPaperAsset(instrument("SOLUSD", true)));
        assertFalse(PaperTradingSupport.isSupportedPaperAsset(instrument("BTCUSD", false)));
        assertFalse(PaperTradingSupport.isSupportedPaperAsset(null));

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.enforcePaperInstrument(instrument("DOGEUSD", true))
        );
    }

    @Test
    void shouldEnforceOrderStateTransitionMatrixStrictly() {
        PaperTradingSupport.validateOrderTransition(OrderStatus.CREATED, OrderStatus.SUBMITTED);
        PaperTradingSupport.validateOrderTransition(OrderStatus.SUBMITTED, OrderStatus.ACKNOWLEDGED);
        PaperTradingSupport.validateOrderTransition(OrderStatus.ACKNOWLEDGED, OrderStatus.PARTIALLY_FILLED);
        PaperTradingSupport.validateOrderTransition(OrderStatus.PARTIALLY_FILLED, OrderStatus.FILLED);

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateOrderTransition(OrderStatus.CREATED, OrderStatus.FILLED)
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateOrderTransition(OrderStatus.FILLED, OrderStatus.CANCELLED)
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateOrderTransition(OrderStatus.CANCELLED, OrderStatus.SUBMITTED)
        );
    }

    @Test
    void shouldRejectStaleFutureAndInvalidSpreadMarketObservations() {
        Instant now = Instant.parse("2026-12-03T10:00:00Z");
        Instant orderCreated = Instant.parse("2026-12-03T09:59:50Z");

        SimulatedMarketObservationInput fresh = new SimulatedMarketObservationInput(
            new BigDecimal("50000.00"),
            new BigDecimal("50010.00"),
            new BigDecimal("50005.00"),
            new BigDecimal("2.0"),
            Instant.parse("2026-12-03T09:59:55Z")
        );
        PaperTradingSupport.validateMarketObservation(fresh, now, 60L, orderCreated);

        // Future look-ahead observation rejected
        SimulatedMarketObservationInput future = new SimulatedMarketObservationInput(
            new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
            BigDecimal.ONE, now.plusSeconds(5)
        );
        BusinessRuleViolationException futureEx = assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateMarketObservation(future, now, 60L, orderCreated)
        );
        assertEquals("FUTURE_MARKET_DATA_FORBIDDEN", futureEx.getErrorCode());

        // Stale beyond max age rejected
        SimulatedMarketObservationInput stale = new SimulatedMarketObservationInput(
            new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
            BigDecimal.ONE, now.minusSeconds(120)
        );
        BusinessRuleViolationException staleEx = assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateMarketObservation(stale, now, 60L, null)
        );
        assertEquals("STALE_MARKET_DATA", staleEx.getErrorCode());

        // Pre-order timestamp look-back rejected
        SimulatedMarketObservationInput beforeOrder = new SimulatedMarketObservationInput(
            new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
            BigDecimal.ONE, orderCreated.minusSeconds(10)
        );
        BusinessRuleViolationException preOrderEx = assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateMarketObservation(beforeOrder, now, 60L, orderCreated)
        );
        assertEquals("STALE_MARKET_DATA_FOR_ORDER", preOrderEx.getErrorCode());

        // Inverted spread (ask < bid) rejected
        SimulatedMarketObservationInput inverted = new SimulatedMarketObservationInput(
            new BigDecimal("50020"), new BigDecimal("50010"), new BigDecimal("50015"),
            BigDecimal.ONE, now.minusSeconds(1)
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.validateMarketObservation(inverted, now, 60L, orderCreated)
        );
    }

    @Test
    void shouldRequireImmutablePaperTradingStrategyVersionOwnedByActor() {
        UserEntity owner = new UserEntity();
        ReflectionTestUtils.setField(owner, "id", 101L);

        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(owner);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setIsImmutable(Boolean.FALSE);
        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.enforceStrategyEligibleForPaper(ver, 101L)
        );

        ver.setIsImmutable(Boolean.TRUE);
        ver.setLifecycleState(StrategyLifecycleState.DEVELOPMENT);
        assertThrows(
            BusinessRuleViolationException.class,
            () -> PaperTradingSupport.enforceStrategyEligibleForPaper(ver, 101L)
        );

        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
        assertThrows(
            UnauthorizedOperationException.class,
            () -> PaperTradingSupport.enforceStrategyEligibleForPaper(ver, 999L)
        );

        PaperTradingSupport.enforceStrategyEligibleForPaper(ver, 101L);

        PortfolioEntity p = new PortfolioEntity();
        p.setReportingCurrency("USDT");
        assertEquals("USDT", PaperTradingSupport.resolveCurrency(" ", p));
        assertEquals("USDC", PaperTradingSupport.resolveCurrency("usdc", p));
    }

    private static InstrumentEntity instrument(String symbol, boolean supported) {
        InstrumentEntity e = new InstrumentEntity();
        e.setSymbol(symbol);
        e.setIsSupported(supported);
        return e;
    }
}
