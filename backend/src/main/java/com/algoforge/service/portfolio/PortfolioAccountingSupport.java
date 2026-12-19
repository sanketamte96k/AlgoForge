package com.algoforge.service.portfolio;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioTransactionResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.slf4j.MDC;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;

/**
 * Shared Phase 16.2 BigDecimal accounting helpers, Asia/Kolkata (00:00 IST) boundary helpers,
 * strict paper/live scope validation, bounded ledger streaming, and DTO mappers.
 */
final class PortfolioAccountingSupport {

    static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    static final BigDecimal ZERO_8 = BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY);
    static final BigDecimal ONE_HUNDRED_4 = new BigDecimal("100.0000");
    static final int LEDGER_STREAM_BATCH = 200;

    private static final Set<String> VALID_PAPER_REF_TYPES = Set.of(
        "PAPER_ORDER", "PAPER_POSITION", "PAPER_TRADING_SESSION", "PAPER_TRANSACTION",
        "FEE_RECORD", "FUNDING_RECORD", "REALIZED_PNL_RECORD", "MANUAL_ADJUSTMENT",
        "INITIAL_CAPITAL"
    );
    private static final Set<String> VALID_LIVE_REF_TYPES = Set.of(
        "ORDER", "ORDER_FILL", "POSITION", "TRADING_SESSION", "TRADE_TRANSACTION",
        "FEE_RECORD", "FUNDING_RECORD", "REALIZED_PNL_RECORD", "MANUAL_ADJUSTMENT"
    );

    private PortfolioAccountingSupport() {
    }

    static void enforceOwner(PortfolioEntity portfolio, Long actorUserId, String message) {
        if (!portfolio.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("PORTFOLIO_OWNERSHIP_REQUIRED", message);
        }
    }

    static void enforceReadable(PortfolioEntity portfolio, Long actorUserId, boolean canAuditRead, String message) {
        if (!canAuditRead && !portfolio.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("PORTFOLIO_ACCESS_DENIED", message);
        }
    }

    static void enforceScope(PortfolioEntity portfolio, AccountScope expectedScope) {
        if (expectedScope != null && portfolio.getAccountScope() != expectedScope) {
            throw new BusinessRuleViolationException(
                "CROSS_SCOPE_MUTATION_FORBIDDEN",
                "Operation scope " + expectedScope + " does not match portfolio scope " + portfolio.getAccountScope() + "."
            );
        }
    }

    static void validateReferenceIntegrity(
        AccountScope scope,
        String refType,
        Long refId
    ) {
        boolean hasType = refType != null && !refType.isBlank();
        boolean hasId = refId != null;
        if (hasType != hasId) {
            throw new BusinessRuleViolationException(
                "INCOMPLETE_LEDGER_REFERENCE",
                "referenceEntityType and referenceEntityId must both be supplied or both omitted."
            );
        }
        if (!hasType) {
            return;
        }
        if (refId <= 0) {
            throw new BusinessRuleViolationException(
                "INVALID_LEDGER_REFERENCE_ID",
                "referenceEntityId must be positive."
            );
        }
        String upper = refType.trim().toUpperCase(Locale.ROOT);
        Set<String> allowed = scope == AccountScope.PAPER ? VALID_PAPER_REF_TYPES : VALID_LIVE_REF_TYPES;
        if (!allowed.contains(upper)) {
            throw new BusinessRuleViolationException(
                "CROSS_SCOPE_REFERENCE_FORBIDDEN",
                "Reference type '" + upper + "' is invalid for " + scope + " portfolio scope."
            );
        }
    }

    static String normalizeCurrency(String rawCurrency) {
        if (rawCurrency == null || rawCurrency.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_CURRENCY", "Currency must not be blank.");
        }
        String normalized = rawCurrency.trim().toUpperCase(Locale.ROOT);
        if (!normalized.matches("^[A-Z0-9]{2,16}$")) {
            throw new BusinessRuleViolationException("INVALID_CURRENCY", "Unsupported currency code '" + normalized + "'.");
        }
        return normalized;
    }

    static BigDecimal scaleMoney(BigDecimal val, String fieldName) {
        return MappingSupport.requireScaleAtMost(val, 8, fieldName);
    }

    static BigDecimal scaleWeight(BigDecimal val, String fieldName) {
        return MappingSupport.requireScaleAtMost(val, 4, fieldName);
    }

    static Instant istDayStartUtc(LocalDate istDate) {
        return istDate.atStartOfDay(IST_ZONE).toInstant();
    }

    static Instant istDayEndExclusiveUtc(LocalDate istDate) {
        return istDate.plusDays(1).atStartOfDay(IST_ZONE).toInstant();
    }

    static LedgerTotals deriveLedgerTotals(
        PortfolioTransactionRepository txRepository,
        Long portfolioId,
        String currency
    ) {
        BigDecimal cash = ZERO_8;
        BigDecimal locked = ZERO_8;
        BigDecimal realizedPnl = ZERO_8;
        long count = 0;
        long afterId = 0L;
        Long latestTxId = null;
        UUID latestTxUuid = null;

        while (true) {
            Slice<PortfolioTransactionEntity> slice = txRepository
                .findByPortfolio_IdAndSettlementCurrencyAndIdGreaterThanOrderByIdAsc(
                    portfolioId, currency, afterId, PageRequest.of(0, LEDGER_STREAM_BATCH)
                );
            List<PortfolioTransactionEntity> batch = slice.getContent();
            if (batch.isEmpty()) {
                break;
            }
            for (PortfolioTransactionEntity tx : batch) {
                cash = cash.add(tx.getSignedAmountSettlement());
                locked = locked.add(tx.getMarginDeltaSettlement());
                if (Boolean.TRUE.equals(tx.getCountsTowardTradingPnl())) {
                    realizedPnl = realizedPnl.add(tx.getSignedAmountSettlement());
                }
                latestTxId = tx.getId();
                latestTxUuid = tx.getExternalUuid();
                afterId = tx.getId();
                count++;
            }
            if (!slice.hasNext()) {
                break;
            }
        }
        BigDecimal available = cash.subtract(locked);
        return new LedgerTotals(
            cash.setScale(8, RoundingMode.UNNECESSARY),
            locked.setScale(8, RoundingMode.UNNECESSARY),
            available.setScale(8, RoundingMode.UNNECESSARY),
            realizedPnl.setScale(8, RoundingMode.UNNECESSARY),
            latestTxId,
            latestTxUuid,
            count
        );
    }

    static PortfolioEntity initializePortfolio(PortfolioEntity p) {
        Hibernate.initialize(p.getUser());
        if (p.getExchangeAccount() != null) {
            Hibernate.initialize(p.getExchangeAccount());
        }
        return p;
    }

    static PortfolioTransactionEntity initializeTransaction(PortfolioTransactionEntity tx) {
        Hibernate.initialize(tx.getPortfolio());
        if (tx.getReversalOfTx() != null) {
            Hibernate.initialize(tx.getReversalOfTx());
        }
        return tx;
    }

    static PortfolioResponse toPortfolioResponse(PortfolioEntity entity, boolean hasFinancialRecords) {
        var user = MappingSupport.requireInitialized(entity.getUser(), "user");
        String exchAcctUuid = entity.getExchangeAccount() == null
            ? null
            : MappingSupport.toUuidString(
                MappingSupport.requireInitialized(entity.getExchangeAccount(), "exchangeAccount").getExternalUuid()
            );
        return new PortfolioResponse(
            MappingSupport.toUuidString(entity.getExternalUuid()),
            MappingSupport.toUuidString(user.getExternalUuid()),
            user.getUsername(),
            entity.getAccountScope(),
            exchAcctUuid,
            entity.getPortfolioName(),
            entity.getReportingCurrency(),
            Boolean.TRUE.equals(entity.getIsActive()),
            !hasFinancialRecords,
            MappingSupport.preserveUtc(entity.getCreatedAtUtc()),
            MappingSupport.preserveUtc(entity.getUpdatedAtUtc())
        );
    }

    static PortfolioTransactionResponse toTransactionResponse(PortfolioTransactionEntity tx) {
        var portfolio = MappingSupport.requireInitialized(tx.getPortfolio(), "portfolio");
        String revUuid = tx.getReversalOfTx() == null
            ? null
            : MappingSupport.toUuidString(
                MappingSupport.requireInitialized(tx.getReversalOfTx(), "reversalOfTx").getExternalUuid()
            );
        return new PortfolioTransactionResponse(
            MappingSupport.toUuidString(tx.getExternalUuid()),
            MappingSupport.toUuidString(portfolio.getExternalUuid()),
            portfolio.getAccountScope(),
            revUuid,
            tx.getIdempotencyKey(),
            tx.getCorrelationId(),
            tx.getEntryType(),
            tx.getReversedEntryType(),
            Boolean.TRUE.equals(tx.getCountsTowardTradingPnl()),
            tx.getSettlementCurrency(),
            tx.getSignedAmountSettlement(),
            tx.getMarginDeltaSettlement(),
            tx.getCashBalanceAfter(),
            tx.getLockedMarginAfter(),
            tx.getAvailableBalanceAfter(),
            tx.getReportingCurrency(),
            tx.getFxRateToReporting(),
            tx.getAmountReportingEquiv(),
            tx.getReferenceEntityType(),
            tx.getReferenceEntityId(),
            MappingSupport.preserveUtc(tx.getOccurredAtUtc())
        );
    }

    static String resolveCorrelationId(String correlationId) {
        String candidate = correlationId;
        if (candidate == null || candidate.isBlank()) {
            candidate = MDC.get("correlationId");
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = UUID.randomUUID().toString();
        }
        String trimmed = candidate.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }

    static boolean countsTowardTradingPnl(PortfolioTransactionEntryType entryType, ReversiblePortfolioEntryType reversedType) {
        PortfolioTransactionEntryType effective = entryType == PortfolioTransactionEntryType.CORRECTION_REVERSAL
            ? PortfolioTransactionEntryType.valueOf(reversedType.name())
            : entryType;
        return effective == PortfolioTransactionEntryType.REALIZED_GROSS_PNL
            || effective == PortfolioTransactionEntryType.FEE
            || effective == PortfolioTransactionEntryType.FUNDING;
    }

    record LedgerTotals(
        BigDecimal cashBalance,
        BigDecimal lockedMargin,
        BigDecimal availableBalance,
        BigDecimal realizedNetPnl,
        Long latestTxId,
        UUID latestTxUuid,
        long transactionCount
    ) {
    }
}
