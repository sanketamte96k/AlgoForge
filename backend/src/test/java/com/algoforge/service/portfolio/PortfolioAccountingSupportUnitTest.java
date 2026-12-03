package com.algoforge.service.portfolio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/**
 * Pure unit tests for Domain H BigDecimal scaling, Asia/Kolkata (00:00 IST) UTC boundary math,
 * reference-type scope guards, and trading-P&L classification rules.
 */
class PortfolioAccountingSupportUnitTest {

    @Test
    void shouldComputeExactAsiaKolkataMidnightBoundariesInUtc() {
        LocalDate istDate = LocalDate.of(2026, 6, 10);
        Instant startUtc = PortfolioAccountingSupport.istDayStartUtc(istDate);
        Instant endUtc = PortfolioAccountingSupport.istDayEndExclusiveUtc(istDate);

        // 2026-06-10 00:00:00 IST == 2026-06-09 18:30:00 UTC
        assertEquals(Instant.parse("2026-06-09T18:30:00Z"), startUtc);
        // 2026-06-11 00:00:00 IST == 2026-06-10 18:30:00 UTC
        assertEquals(Instant.parse("2026-06-10T18:30:00Z"), endUtc);
        assertEquals(86_400L, endUtc.getEpochSecond() - startUtc.getEpochSecond());
    }

    @Test
    void shouldEnforceExactBigDecimalScalesWithoutRoundingSilentLoss() {
        BigDecimal scaledMoney = PortfolioAccountingSupport.scaleMoney(new BigDecimal("1234.56789012"), "amount");
        assertEquals("1234.56789012", scaledMoney.toPlainString());
        assertEquals(8, scaledMoney.scale());

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PortfolioAccountingSupport.scaleMoney(new BigDecimal("1.123456789"), "amount")
        );

        BigDecimal scaledWeight = PortfolioAccountingSupport.scaleWeight(new BigDecimal("33.3333"), "targetWeightPct");
        assertEquals("33.3333", scaledWeight.toPlainString());
        assertEquals(4, scaledWeight.scale());

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PortfolioAccountingSupport.scaleWeight(new BigDecimal("33.33335"), "targetWeightPct")
        );
    }

    @Test
    void shouldClassifyCountsTowardTradingPnlConsistentlyIncludingReversals() {
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.DEPOSIT, null));
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.WITHDRAWAL, null));
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.MARGIN_LOCK, null));
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.MARGIN_RELEASE, null));
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(
            PortfolioTransactionEntryType.CORRECTION_REVERSAL, ReversiblePortfolioEntryType.MARGIN_LOCK
        ));

        assertTrue(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.REALIZED_GROSS_PNL, null));
        assertTrue(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.FEE, null));
        assertTrue(PortfolioAccountingSupport.countsTowardTradingPnl(PortfolioTransactionEntryType.FUNDING, null));

        assertTrue(PortfolioAccountingSupport.countsTowardTradingPnl(
            PortfolioTransactionEntryType.CORRECTION_REVERSAL, ReversiblePortfolioEntryType.REALIZED_GROSS_PNL
        ));
        assertTrue(PortfolioAccountingSupport.countsTowardTradingPnl(
            PortfolioTransactionEntryType.CORRECTION_REVERSAL, ReversiblePortfolioEntryType.FEE
        ));
        assertFalse(PortfolioAccountingSupport.countsTowardTradingPnl(
            PortfolioTransactionEntryType.CORRECTION_REVERSAL, ReversiblePortfolioEntryType.DEPOSIT
        ));
    }

    @Test
    void shouldRejectCrossScopeReferenceTypesAndIncompleteReferencePairs() {
        PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.PAPER, "PAPER_POSITION", 42L);
        PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.LIVE, "POSITION", 42L);
        PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.PAPER, null, null);

        BusinessRuleViolationException paperMismatch = assertThrows(
            BusinessRuleViolationException.class,
            () -> PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.LIVE, "PAPER_POSITION", 42L)
        );
        assertEquals("CROSS_SCOPE_REFERENCE_FORBIDDEN", paperMismatch.getErrorCode());

        BusinessRuleViolationException liveMismatch = assertThrows(
            BusinessRuleViolationException.class,
            () -> PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.PAPER, "ORDER", 42L)
        );
        assertEquals("CROSS_SCOPE_REFERENCE_FORBIDDEN", liveMismatch.getErrorCode());

        assertThrows(
            BusinessRuleViolationException.class,
            () -> PortfolioAccountingSupport.validateReferenceIntegrity(AccountScope.PAPER, "PAPER_POSITION", null)
        );
    }

    @Test
    void shouldNormalizeCurrencyCodesOrRejectInvalidInputs() {
        assertEquals("USDT", PortfolioAccountingSupport.normalizeCurrency(" usdt "));
        assertEquals("INR", PortfolioAccountingSupport.normalizeCurrency("inr"));
        assertThrows(BusinessRuleViolationException.class, () -> PortfolioAccountingSupport.normalizeCurrency(" "));
        assertThrows(BusinessRuleViolationException.class, () -> PortfolioAccountingSupport.normalizeCurrency("USD-T"));
    }
}
