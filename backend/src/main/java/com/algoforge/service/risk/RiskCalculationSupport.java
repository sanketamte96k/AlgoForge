package com.algoforge.service.risk;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PortfolioEntity;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;
import org.slf4j.MDC;

/** Shared BigDecimal risk math, Asia/Kolkata (00:00 IST) helpers, F-05 retry bounds, and ownership helpers. */
final class RiskCalculationSupport {

    static final ZoneId IST_ZONE = ZoneId.of("Asia/Kolkata");
    static final BigDecimal ZERO_8 = BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY);
    static final BigDecimal ZERO_4 = BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
    static final BigDecimal ONE_HUNDRED = new BigDecimal("100");
    static final BigDecimal TEN_THOUSAND_BPS = new BigDecimal("10000");
    static final int STREAM_BATCH = 200;
    static final int MAX_OUTBOX_RETRY_COUNT = Byte.MAX_VALUE; // 127 (F-05 TINYINT UNSIGNED / Byte bound)

    private RiskCalculationSupport() {
    }

    static Instant istDayStartUtc(LocalDate istDate) {
        return istDate.atStartOfDay(IST_ZONE).toInstant();
    }

    static Instant istDayEndExclusiveUtc(LocalDate istDate) {
        return istDate.plusDays(1).atStartOfDay(IST_ZONE).toInstant();
    }

    static LocalDate istDateOf(Instant instant) {
        return instant.atZone(IST_ZONE).toLocalDate();
    }

    static BigDecimal pctOf(BigDecimal numerator, BigDecimal denominator) {
        if (denominator == null || denominator.compareTo(BigDecimal.ZERO) <= 0) {
            return ZERO_4;
        }
        return numerator.multiply(ONE_HUNDRED)
            .divide(denominator, 4, RoundingMode.HALF_UP);
    }

    static boolean isBtcOrEthSymbol(String symbol) {
        if (symbol == null) {
            return false;
        }
        String upper = symbol.trim().toUpperCase(Locale.ROOT);
        return upper.startsWith("BTC") || upper.startsWith("ETH");
    }

    static byte incrementRetryCountSafely(OutboxEventEntity outbox) {
        int current = outbox.getRetryCount() == null ? 0 : outbox.getRetryCount();
        if (current >= MAX_OUTBOX_RETRY_COUNT) {
            throw new BusinessRuleViolationException(
                "RETRY_LIMIT_EXCEEDED",
                "Outbox retry counter reached safe limit of " + MAX_OUTBOX_RETRY_COUNT + "."
            );
        }
        byte next = (byte) (current + 1);
        outbox.setRetryCount(next);
        return next;
    }

    static void enforceOwner(PortfolioEntity portfolio, Long actorUserId, String message) {
        if (!portfolio.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("RISK_OWNERSHIP_REQUIRED", message);
        }
    }

    static void enforceReadable(PortfolioEntity portfolio, Long actorUserId, boolean canAuditRead, String message) {
        if (!canAuditRead && !portfolio.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("RISK_ACCESS_DENIED", message);
        }
    }

    static String resolveCorrelationId(String candidate) {
        String value = candidate;
        if (value == null || value.isBlank()) {
            value = MDC.get("correlationId");
        }
        if (value == null || value.isBlank()) {
            value = UUID.randomUUID().toString();
        }
        String trimmed = value.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }
}
