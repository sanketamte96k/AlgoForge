package com.algoforge.service.execution.paper;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.service.identity.RbacConstants;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderFillResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperPositionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.slf4j.MDC;

/**
 * Shared validation, strict state transitions, supported-asset allowlist (BTC/ETH/PAXG),
 * market-observation freshness guards, BigDecimal helpers, and DTO mappers for paper trading.
 */
final class PaperTradingSupport {

    static final String SIMULATION_LABEL = "SIMULATED_PAPER_EXECUTION";
    static final BigDecimal ZERO_8 = BigDecimal.ZERO.setScale(8, RoundingMode.UNNECESSARY);
    static final BigDecimal ZERO_12 = BigDecimal.ZERO.setScale(12, RoundingMode.UNNECESSARY);
    static final BigDecimal TEN_THOUSAND = new BigDecimal("10000");
    static final int STREAM_BATCH = 200;

    static final Set<OrderStatus> OPEN_ORDER_STATUSES = Set.of(
        OrderStatus.CREATED,
        OrderStatus.SUBMITTED,
        OrderStatus.ACKNOWLEDGED,
        OrderStatus.PARTIALLY_FILLED
    );

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED_ORDER_TRANSITIONS = new EnumMap<>(OrderStatus.class);

    static {
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.CREATED,
            Set.of(OrderStatus.SUBMITTED, OrderStatus.CANCELLED, OrderStatus.REJECTED));
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.SUBMITTED,
            Set.of(OrderStatus.ACKNOWLEDGED, OrderStatus.PARTIALLY_FILLED, OrderStatus.FILLED,
                OrderStatus.REJECTED, OrderStatus.CANCELLED, OrderStatus.EXPIRED));
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.ACKNOWLEDGED,
            Set.of(OrderStatus.PARTIALLY_FILLED, OrderStatus.FILLED, OrderStatus.REJECTED,
                OrderStatus.CANCELLED, OrderStatus.EXPIRED));
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.PARTIALLY_FILLED,
            Set.of(OrderStatus.PARTIALLY_FILLED, OrderStatus.FILLED, OrderStatus.CANCELLED, OrderStatus.EXPIRED));
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.FILLED, Set.of());
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.REJECTED, Set.of());
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.CANCELLED, Set.of());
        ALLOWED_ORDER_TRANSITIONS.put(OrderStatus.EXPIRED, Set.of());
    }

    private PaperTradingSupport() {
    }

    private static final Set<String> APPROVED_PAPER_SYMBOLS = Set.of(
        "BTC", "BTCUSD",
        "ETH", "ETHUSD",
        "PAXG", "PAXGUSD"
    );

    private static final Set<String> APPROVED_EXCHANGE_CONTRACT_SYMBOLS = Set.of(
        "BTCUSD", "ETHUSD", "PAXGUSD"
    );

    static boolean isSupportedPaperAsset(InstrumentEntity instrument) {
        if (instrument == null || !Boolean.TRUE.equals(instrument.getIsSupported()) || instrument.getSymbol() == null) {
            return false;
        }
        String sym = instrument.getSymbol().trim().toUpperCase(Locale.ROOT);
        return APPROVED_PAPER_SYMBOLS.contains(sym);
    }

    static void enforcePaperInstrument(InstrumentEntity instrument) {
        if (!isSupportedPaperAsset(instrument)) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_PAPER_INSTRUMENT",
                "Paper trading supports only enabled BTCUSD, ETHUSD, or PAXGUSD (BTC/ETH/PAXG) instruments."
            );
        }
    }

    static void enforcePaperContractSpec(ExchangeContractSpecEntity contractSpec) {
        if (contractSpec == null || contractSpec.getExchangeSymbol() == null) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_PAPER_INSTRUMENT",
                "Exchange contract specification symbol is required for paper trading."
            );
        }
        String sym = contractSpec.getExchangeSymbol().trim().toUpperCase(Locale.ROOT);
        if (!APPROVED_EXCHANGE_CONTRACT_SYMBOLS.contains(sym)) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_PAPER_INSTRUMENT",
                "Paper trading contract symbol must be BTCUSD, ETHUSD, or PAXGUSD (actual=" + contractSpec.getExchangeSymbol() + ")."
            );
        }
    }

    static void enforceStrategyEligibleForPaper(StrategyVersionEntity version, Long actorUserId) {
        Hibernate.initialize(version.getStrategy());
        if (!version.getStrategy().getOwnerUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "STRATEGY_OWNERSHIP_REQUIRED",
                "Strategy version does not belong to the authenticated user."
            );
        }
        if (version.getStrategy().getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_ARCHIVED",
                "Cannot run paper trading on an archived strategy."
            );
        }
        if (!Boolean.TRUE.equals(version.getIsImmutable())) {
            throw new BusinessRuleViolationException(
                "MUTABLE_STRATEGY_VERSION_FORBIDDEN",
                "Paper trading requires an immutable strategy version."
            );
        }
        if (version.getLifecycleState() != StrategyLifecycleState.PAPER_TRADING) {
            throw new BusinessRuleViolationException(
                "STRATEGY_NOT_IN_PAPER_TRADING_STATE",
                "Strategy version lifecycle state must be PAPER_TRADING (actual=" + version.getLifecycleState() + ")."
            );
        }
    }

    static void enforcePortfolioOwner(PortfolioEntity portfolio, Long actorUserId, String message) {
        Authentication auth = requireAuthenticatedNonAnonymousContext(message);
        Long authUserId = extractAuthenticatedUserId(auth);
        if (authUserId != null && !authUserId.equals(actorUserId)) {
            throw new UnauthorizedOperationException("PAPER_ACTOR_MISMATCH", message);
        }
        if (actorUserId == null || !portfolio.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException("PAPER_PORTFOLIO_OWNERSHIP_REQUIRED", message);
        }
    }

    static void enforcePortfolioReadable(PortfolioEntity portfolio, Long actorUserId, boolean canAuditRead, String message) {
        Authentication auth = requireAuthenticatedNonAnonymousContext(message);
        Long authUserId = extractAuthenticatedUserId(auth);
        boolean effectiveAuditRead = resolveEffectiveAuditRead(canAuditRead);
        if (authUserId != null && !effectiveAuditRead && !authUserId.equals(actorUserId)) {
            throw new UnauthorizedOperationException("PAPER_ACCESS_DENIED", message);
        }
        if (!effectiveAuditRead && (actorUserId == null || !portfolio.getUser().getId().equals(actorUserId))) {
            throw new UnauthorizedOperationException("PAPER_ACCESS_DENIED", message);
        }
    }

    static Long resolveAuthenticatedUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!isNonAnonymousAuthenticatedWithAuthorities(auth)) {
            return null;
        }
        return extractAuthenticatedUserId(auth);
    }

    private static Authentication requireAuthenticatedNonAnonymousContext(String message) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!isNonAnonymousAuthenticatedWithAuthorities(auth)) {
            throw new UnauthorizedOperationException(
                "UNAUTHENTICATED",
                message != null ? message : "Authenticated non-anonymous security context with authorities is required."
            );
        }
        return auth;
    }

    private static boolean isNonAnonymousAuthenticatedWithAuthorities(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return false;
        }
        if (auth.getAuthorities() == null || auth.getAuthorities().isEmpty()) {
            return false;
        }
        return auth.getAuthorities().stream()
            .noneMatch(a -> "ROLE_ANONYMOUS".equals(a.getAuthority()));
    }

    private static Long extractAuthenticatedUserId(Authentication auth) {
        Object principal = auth.getPrincipal();
        if (principal instanceof com.algoforge.service.identity.AuthenticatedUserPrincipal p) {
            return p.userId();
        }
        if (principal instanceof Long id) {
            return id;
        }
        return null;
    }

    static boolean resolveEffectiveAuditRead(boolean requestedCanAuditRead) {
        if (!requestedCanAuditRead) {
            return false;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (!isNonAnonymousAuthenticatedWithAuthorities(auth)) {
            return false;
        }
        return auth.getAuthorities().stream()
            .anyMatch(a -> RbacConstants.PERM_AUDIT_READ.equals(a.getAuthority()));
    }

    static void validateMarketObservation(
        SimulatedMarketObservationInput obs,
        Instant nowUtc,
        long maxMarketDataAgeSeconds,
        Instant minimumOrderTimestampUtc
    ) {
        if (obs == null) {
            throw new BusinessRuleViolationException("INVALID_MARKET_DATA", "Simulated market observation is required.");
        }
        if (obs.bidPrice().compareTo(BigDecimal.ZERO) <= 0
            || obs.askPrice().compareTo(BigDecimal.ZERO) <= 0
            || obs.markPrice().compareTo(BigDecimal.ZERO) <= 0
            || obs.askPrice().compareTo(obs.bidPrice()) < 0) {
            throw new BusinessRuleViolationException(
                "INVALID_MARKET_DATA",
                "Market prices must be positive with askPrice >= bidPrice."
            );
        }
        Instant observedAt = MappingSupport.preserveUtc(obs.observedAtUtc());
        if (observedAt.isAfter(nowUtc)) {
            throw new BusinessRuleViolationException(
                "FUTURE_MARKET_DATA_FORBIDDEN",
                "Simulated market observation timestamp cannot be in the future relative to execution clock."
            );
        }
        long ageSeconds = Duration.between(observedAt, nowUtc).getSeconds();
        if (ageSeconds > maxMarketDataAgeSeconds) {
            throw new BusinessRuleViolationException(
                "STALE_MARKET_DATA",
                "Market observation is stale (" + ageSeconds + "s old > max " + maxMarketDataAgeSeconds + "s)."
            );
        }
        if (minimumOrderTimestampUtc != null && observedAt.isBefore(minimumOrderTimestampUtc)) {
            throw new BusinessRuleViolationException(
                "STALE_MARKET_DATA_FOR_ORDER",
                "Market observation precedes target order creation timestamp."
            );
        }
    }

    static void validateOrderTransition(OrderStatus from, OrderStatus to) {
        Set<OrderStatus> allowed = ALLOWED_ORDER_TRANSITIONS.getOrDefault(from, Set.of());
        if (!allowed.contains(to)) {
            throw new BusinessRuleViolationException(
                "INVALID_ORDER_STATE_TRANSITION",
                "Invalid paper order state transition from " + from + " to " + to + "."
            );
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

    static String resolveCurrency(String rawCurrency, PortfolioEntity portfolio) {
        if (rawCurrency == null || rawCurrency.isBlank()) {
            return portfolio.getReportingCurrency();
        }
        return rawCurrency.trim().toUpperCase(Locale.ROOT);
    }

    static String truncate(String s, int max) {
        if (s == null) {
            return null;
        }
        return s.length() <= max ? s : s.substring(0, max);
    }

    static PaperTradingSessionResponse toSessionResponse(PaperTradingSessionEntity s) {
        Hibernate.initialize(s.getPortfolio());
        Hibernate.initialize(s.getStrategyVersion());
        Hibernate.initialize(s.getRiskConfiguration());
        return new PaperTradingSessionResponse(
            MappingSupport.toUuidString(s.getExternalUuid()),
            MappingSupport.toUuidString(s.getPortfolio().getExternalUuid()),
            MappingSupport.toUuidString(s.getStrategyVersion().getExternalUuid()),
            MappingSupport.toUuidString(s.getRiskConfiguration().getExternalUuid()),
            s.getSessionStatus(),
            s.getLeverage(),
            s.getRiskPerTradePct(),
            MappingSupport.preserveUtc(s.getStartedAtUtc()),
            MappingSupport.preserveUtc(s.getStoppedAtUtc()),
            MappingSupport.preserveUtc(s.getUpdatedAtUtc())
        );
    }

    static PaperOrderResponse toOrderResponse(PaperOrderEntity o, boolean ambiguousPending) {
        Hibernate.initialize(o.getPaperTradingSession());
        Hibernate.initialize(o.getPaperTradingSession().getPortfolio());
        Hibernate.initialize(o.getInstrument());
        if (o.getPaperPosition() != null) {
            Hibernate.initialize(o.getPaperPosition());
        }
        return new PaperOrderResponse(
            MappingSupport.toUuidString(o.getExternalUuid()),
            MappingSupport.toUuidString(o.getPaperTradingSession().getExternalUuid()),
            MappingSupport.toUuidString(o.getPaperTradingSession().getPortfolio().getExternalUuid()),
            o.getPaperPosition() == null ? null : MappingSupport.toUuidString(o.getPaperPosition().getExternalUuid()),
            MappingSupport.toUuidString(o.getInstrument().getExternalUuid()),
            o.getInstrument().getSymbol(),
            o.getClientOrderId(),
            o.getIdempotencyKey(),
            o.getCorrelationId(),
            o.getDirection(),
            o.getIntent(),
            o.getOrderType(),
            o.getStatus(),
            ambiguousPending,
            o.getQuantity(),
            o.getFilledQuantity(),
            o.getRemainingQuantity(),
            o.getRequestedPrice(),
            o.getSimulatedAvgFillPrice(),
            o.getRejectionReason(),
            SIMULATION_LABEL,
            MappingSupport.preserveUtc(o.getCreatedAtUtc()),
            MappingSupport.preserveUtc(o.getUpdatedAtUtc())
        );
    }

    static PaperOrderFillResponse toFillResponse(PaperOrderFillEntity f) {
        PaperOrderEntity order = f.getPaperOrder();
        Hibernate.initialize(order);
        if (order.getPaperPosition() != null) {
            Hibernate.initialize(order.getPaperPosition());
        }
        return new PaperOrderFillResponse(
            MappingSupport.toUuidString(f.getExternalUuid()),
            MappingSupport.toUuidString(order.getExternalUuid()),
            order.getPaperPosition() == null ? null : MappingSupport.toUuidString(order.getPaperPosition().getExternalUuid()),
            f.getFillSequence(),
            f.getFillQty(),
            f.getFillPrice(),
            f.getSimulatedFee(),
            f.getSimulatedSlippageBps(),
            order.getStatus(),
            order.getRemainingQuantity(),
            SIMULATION_LABEL,
            MappingSupport.preserveUtc(f.getFilledAtUtc())
        );
    }

    static PaperPositionResponse toPositionResponse(PaperPositionEntity p) {
        Hibernate.initialize(p.getPaperTradingSession());
        Hibernate.initialize(p.getPortfolio());
        Hibernate.initialize(p.getStrategyVersion());
        Hibernate.initialize(p.getInstrument());
        return new PaperPositionResponse(
            MappingSupport.toUuidString(p.getExternalUuid()),
            MappingSupport.toUuidString(p.getPaperTradingSession().getExternalUuid()),
            MappingSupport.toUuidString(p.getPortfolio().getExternalUuid()),
            MappingSupport.toUuidString(p.getStrategyVersion().getExternalUuid()),
            MappingSupport.toUuidString(p.getInstrument().getExternalUuid()),
            p.getInstrument().getSymbol(),
            p.getDirection(),
            p.getStatus(),
            p.getSettlementCurrency(),
            p.getQuantity(),
            p.getEntryPrice(),
            p.getMarkPrice(),
            p.getExitPrice(),
            p.getLeverage(),
            p.getRealizedGrossPnl(),
            p.getUnrealizedGrossPnl(),
            p.getPostedFees(),
            p.getPostedFundingSigned(),
            p.getAnalyticalSlippageVsReq(),
            p.getNetPnlCumulative(),
            MappingSupport.preserveUtc(p.getOpenedAtUtc()),
            MappingSupport.preserveUtc(p.getClosedAtUtc())
        );
    }
}
