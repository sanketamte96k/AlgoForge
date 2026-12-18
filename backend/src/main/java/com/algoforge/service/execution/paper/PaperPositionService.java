package com.algoforge.service.execution.paper;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.FundingRecordEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RealizedPnlRecordEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.FundingRecordRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RealizedPnlRecordRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.ApplyPaperFundingRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CaptureMarkToMarketRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperPositionResponse;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.portfolio.PortfolioLedgerService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PostPortfolioTransactionRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Simulated paper position manager operating strictly on {@code paper_positions} (never live
 * {@code positions}), handling openings, weighted-average scaling, partial/full closing,
 * realized/unrealized P&amp;L, explicit funding settlements, and portfolio/paper dual-ledger sync.
 */
@Service
public class PaperPositionService {

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository balanceRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PaperTransactionRepository paperTransactionRepository;
    private final RealizedPnlRecordRepository realizedPnlRepository;
    private final UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository;
    private final FundingRecordRepository fundingRecordRepository;
    private final PortfolioLedgerService portfolioLedgerService;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final Clock utcClock;
    private final long maxMarketDataAgeSeconds;

    public PaperPositionService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository balanceRepository,
        PaperPositionRepository paperPositionRepository,
        PaperTransactionRepository paperTransactionRepository,
        RealizedPnlRecordRepository realizedPnlRepository,
        UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository,
        FundingRecordRepository fundingRecordRepository,
        PortfolioLedgerService portfolioLedgerService,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        Clock utcClock,
        @Value("${algoforge.paper.max-market-data-age-seconds:60}") long maxMarketDataAgeSeconds
    ) {
        this.portfolioRepository = portfolioRepository;
        this.balanceRepository = balanceRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.paperTransactionRepository = paperTransactionRepository;
        this.realizedPnlRepository = realizedPnlRepository;
        this.unrealizedSnapshotRepository = unrealizedSnapshotRepository;
        this.fundingRecordRepository = fundingRecordRepository;
        this.portfolioLedgerService = portfolioLedgerService;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.utcClock = utcClock;
        this.maxMarketDataAgeSeconds = maxMarketDataAgeSeconds;
    }

    /**
     * Applies a validated simulated fill to {@code paper_positions} inside the caller's locked
     * transaction, posting margin lock/release and realized P&amp;L to both {@code portfolio_transactions}
     * and {@code paper_transactions}.
     */
    @Transactional
    public PositionFillOutcome applyFillToPosition(
        PaperOrderEntity order,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal slippageDollarVsReq,
        String fillIdempotencyKey,
        Instant filledAtUtc,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return applyFillToPositionInternal(
            order, fillQty, fillPrice, simulatedFee, slippageDollarVsReq,
            fillIdempotencyKey, filledAtUtc, actorUserId, authorities, sourceIp, correlationId, false
        );
    }

    @Transactional
    public PositionFillOutcome applyEmergencyExitFillToPosition(
        PaperOrderEntity order,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal slippageDollarVsReq,
        String fillIdempotencyKey,
        Instant filledAtUtc,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        return applyFillToPositionInternal(
            order, fillQty, fillPrice, simulatedFee, slippageDollarVsReq,
            fillIdempotencyKey, filledAtUtc, actorUserId, authorities, sourceIp, correlationId, true
        );
    }

    private PositionFillOutcome applyFillToPositionInternal(
        PaperOrderEntity order,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal slippageDollarVsReq,
        String fillIdempotencyKey,
        Instant filledAtUtc,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId,
        boolean emergencyPaperClose
    ) {
        PaperTradingSessionEntity session = order.getPaperTradingSession();
        PortfolioEntity portfolio = session.getPortfolio();
        String currency = portfolio.getReportingCurrency();

        List<PaperPositionEntity> openList = paperPositionRepository
            .findByStatusAndInstrumentIdAndPortfolioIdForUpdate(
                PositionStatus.OPEN, order.getInstrument().getId(), portfolio.getId(),
                org.springframework.data.domain.PageRequest.of(0, 5)
            );
        PaperPositionEntity position = order.getPaperPosition();
        if (position == null && !openList.isEmpty()) {
            position = openList.get(0);
        }

        if (order.getIntent() == OrderIntent.EXIT || order.getIntent() == OrderIntent.PROTECTIVE_STOP) {
            if (position == null || position.getStatus() != PositionStatus.OPEN) {
                throw new BusinessRuleViolationException(
                    "NO_OPEN_PAPER_POSITION",
                    "Cannot close paper position because no OPEN paper position exists."
                );
            }
            if (position.getDirection() == order.getDirection()) {
                throw new BusinessRuleViolationException(
                    "EXIT_DIRECTION_MUST_OPPOSE_POSITION",
                    "Exit order direction must oppose open paper position direction."
                );
            }
            return reduceOrClosePosition(
                position, order, fillQty, fillPrice, simulatedFee, slippageDollarVsReq,
                fillIdempotencyKey, filledAtUtc, actorUserId, authorities, sourceIp, correlationId, emergencyPaperClose
            );
        }

        // Entry fill
        if (position == null) {
            position = new PaperPositionEntity();
            position.setExternalUuid(UuidV7Generator.generate());
            position.setPaperTradingSession(session);
            position.setStrategyVersion(session.getStrategyVersion());
            position.setInstrument(order.getInstrument());
            position.setPortfolio(portfolio);
            position.setDirection(order.getDirection());
            position.setStatus(PositionStatus.OPEN);
            position.setSettlementCurrency(currency);
            position.setQuantity(fillQty.setScale(12, RoundingMode.UNNECESSARY));
            position.setEntryPrice(fillPrice.setScale(8, RoundingMode.HALF_UP));
            position.setMarkPrice(fillPrice.setScale(8, RoundingMode.HALF_UP));
            position.setLeverage(session.getLeverage());
            position.setRealizedGrossPnl(PaperTradingSupport.ZERO_8);
            position.setUnrealizedGrossPnl(PaperTradingSupport.ZERO_8);
            position.setPostedFees(simulatedFee.setScale(8, RoundingMode.HALF_UP));
            position.setPostedFundingSigned(PaperTradingSupport.ZERO_8);
            position.setAccruedUnpostedFunding(PaperTradingSupport.ZERO_8);
            position.setAnalyticalSlippageVsReq(slippageDollarVsReq.setScale(8, RoundingMode.HALF_UP));
            position.setNetPnlCumulative(simulatedFee.negate().setScale(8, RoundingMode.HALF_UP));
            position.setOpenedAtUtc(filledAtUtc);
            position = paperPositionRepository.saveAndFlush(position);

            order.setPaperPosition(position);

            BigDecimal lockMargin = fillQty.multiply(fillPrice)
                .divide(session.getLeverage(), 8, RoundingMode.HALF_UP);
            if (lockMargin.compareTo(BigDecimal.ZERO) > 0) {
                portfolioLedgerService.postTransactionForLockedPortfolio(
                    portfolio,
                    new PostPortfolioTransactionRequest(
                        AccountScope.PAPER,
                        "ptran-mlock:" + fillIdempotencyKey,
                        PortfolioTransactionEntryType.MARGIN_LOCK,
                        currency,
                        PaperTradingSupport.ZERO_8,
                        lockMargin,
                        null,
                        "PAPER_POSITION",
                        position.getId(),
                        filledAtUtc
                    ),
                    actorUserId, authorities, sourceIp, correlationId
                );
            }
            return new PositionFillOutcome(position, PaperTradingSupport.ZERO_8);
        }

        // Same-direction entry scaling -> weighted average entry price
        if (position.getDirection() == order.getDirection()) {
            BigDecimal oldQty = position.getQuantity();
            BigDecimal newQty = oldQty.add(fillQty).setScale(12, RoundingMode.UNNECESSARY);
            BigDecimal totalCost = oldQty.multiply(position.getEntryPrice()).add(fillQty.multiply(fillPrice));
            BigDecimal weightedAvg = totalCost.divide(newQty, 8, RoundingMode.HALF_UP);

            position.setQuantity(newQty);
            position.setEntryPrice(weightedAvg);
            position.setMarkPrice(fillPrice.setScale(8, RoundingMode.HALF_UP));
            position.setPostedFees(position.getPostedFees().add(simulatedFee).setScale(8, RoundingMode.HALF_UP));
            position.setAnalyticalSlippageVsReq(
                position.getAnalyticalSlippageVsReq().add(slippageDollarVsReq).setScale(8, RoundingMode.HALF_UP)
            );
            position.setUnrealizedGrossPnl(computeUnrealized(position.getDirection(), newQty, weightedAvg, fillPrice));
            position.setNetPnlCumulative(
                position.getRealizedGrossPnl()
                    .subtract(position.getPostedFees())
                    .add(position.getPostedFundingSigned())
                    .setScale(8, RoundingMode.HALF_UP)
            );
            position = paperPositionRepository.saveAndFlush(position);
            order.setPaperPosition(position);

            BigDecimal lockMargin = fillQty.multiply(fillPrice)
                .divide(position.getLeverage(), 8, RoundingMode.HALF_UP);
            if (lockMargin.compareTo(BigDecimal.ZERO) > 0) {
                portfolioLedgerService.postTransactionForLockedPortfolio(
                    portfolio,
                    new PostPortfolioTransactionRequest(
                        AccountScope.PAPER,
                        "ptran-mlock:" + fillIdempotencyKey,
                        PortfolioTransactionEntryType.MARGIN_LOCK,
                        currency,
                        PaperTradingSupport.ZERO_8,
                        lockMargin,
                        null,
                        "PAPER_POSITION",
                        position.getId(),
                        filledAtUtc
                    ),
                    actorUserId, authorities, sourceIp, correlationId
                );
            }
            return new PositionFillOutcome(position, PaperTradingSupport.ZERO_8);
        }

        // Opposite-direction ENTRY (netting / reducing existing position)
        return reduceOrClosePosition(
            position, order, fillQty, fillPrice, simulatedFee, slippageDollarVsReq,
            fillIdempotencyKey, filledAtUtc, actorUserId, authorities, sourceIp, correlationId, emergencyPaperClose
        );
    }

    private PositionFillOutcome reduceOrClosePosition(
        PaperPositionEntity position,
        PaperOrderEntity order,
        BigDecimal fillQty,
        BigDecimal fillPrice,
        BigDecimal simulatedFee,
        BigDecimal slippageDollarVsReq,
        String fillIdempotencyKey,
        Instant filledAtUtc,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId,
        boolean emergencyPaperClose
    ) {
        if (fillQty.compareTo(position.getQuantity()) > 0) {
            throw new BusinessRuleViolationException(
                "CLOSE_QUANTITY_EXCEEDS_POSITION",
                "Close fill quantity " + fillQty + " exceeds open position quantity " + position.getQuantity() + "."
            );
        }

        PortfolioEntity portfolio = position.getPortfolio();
        String currency = position.getSettlementCurrency();
        BigDecimal oldQty = position.getQuantity();
        BigDecimal remainingQty = oldQty.subtract(fillQty).setScale(12, RoundingMode.UNNECESSARY);

        BigDecimal priceDiff = position.getDirection() == TradeSide.LONG
            ? fillPrice.subtract(position.getEntryPrice())
            : position.getEntryPrice().subtract(fillPrice);
        BigDecimal realizedGrossDelta = priceDiff.multiply(fillQty).setScale(8, RoundingMode.HALF_UP);

        position.setQuantity(remainingQty);
        position.setMarkPrice(fillPrice.setScale(8, RoundingMode.HALF_UP));
        position.setRealizedGrossPnl(position.getRealizedGrossPnl().add(realizedGrossDelta).setScale(8, RoundingMode.HALF_UP));
        position.setPostedFees(position.getPostedFees().add(simulatedFee).setScale(8, RoundingMode.HALF_UP));
        position.setAnalyticalSlippageVsReq(
            position.getAnalyticalSlippageVsReq().add(slippageDollarVsReq).setScale(8, RoundingMode.HALF_UP)
        );
        position.setNetPnlCumulative(
            position.getRealizedGrossPnl()
                .subtract(position.getPostedFees())
                .add(position.getPostedFundingSigned())
                .setScale(8, RoundingMode.HALF_UP)
        );
        if (remainingQty.compareTo(BigDecimal.ZERO) == 0) {
            position.setStatus(PositionStatus.CLOSED);
            position.setExitPrice(fillPrice.setScale(8, RoundingMode.HALF_UP));
            position.setUnrealizedGrossPnl(PaperTradingSupport.ZERO_8);
            position.setClosedAtUtc(filledAtUtc);
        } else {
            position.setUnrealizedGrossPnl(
                computeUnrealized(position.getDirection(), remainingQty, position.getEntryPrice(), fillPrice)
            );
        }
        position = paperPositionRepository.saveAndFlush(position);
        order.setPaperPosition(position);

        // Release only the closing portion's locked margin (or remaining dust if portfolio has 0 open positions left)
        PortfolioBalanceEntity currentBal = balanceRepository
            .findByPortfolioIdAndCurrencyForUpdate(portfolio.getId(), currency)
            .orElse(null);
        BigDecimal currentLocked = currentBal == null ? PaperTradingSupport.ZERO_8 : currentBal.getLockedMargin();
        BigDecimal positionMarginSlice = fillQty.multiply(position.getEntryPrice())
            .divide(position.getLeverage(), 8, RoundingMode.HALF_UP)
            .min(currentLocked);
        boolean noOpenPositionsLeft = remainingQty.compareTo(BigDecimal.ZERO) == 0
            && paperPositionRepository.countByPortfolio_IdAndStatusIn(portfolio.getId(), List.of(PositionStatus.OPEN)) == 0;
        BigDecimal proportionalRelease = noOpenPositionsLeft ? currentLocked : positionMarginSlice;

        if (proportionalRelease.compareTo(BigDecimal.ZERO) > 0) {
            PostPortfolioTransactionRequest marginReleaseReq = new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                "ptran-mrel:" + fillIdempotencyKey,
                PortfolioTransactionEntryType.MARGIN_RELEASE,
                currency,
                PaperTradingSupport.ZERO_8,
                proportionalRelease.negate(),
                null,
                "PAPER_POSITION",
                position.getId(),
                filledAtUtc
            );
            if (emergencyPaperClose) {
                portfolioLedgerService.postPaperEmergencySettlementTransactionForLockedPortfolio(
                    portfolio, marginReleaseReq, actorUserId, authorities, sourceIp, correlationId
                );
            } else {
                portfolioLedgerService.postTransactionForLockedPortfolio(
                    portfolio, marginReleaseReq, actorUserId, authorities, sourceIp, correlationId
                );
            }
        }

        // Post REALIZED_GROSS_PNL to portfolio ledger + paper ledger + realized_pnl_records
        PostPortfolioTransactionRequest realizedReq = new PostPortfolioTransactionRequest(
            AccountScope.PAPER,
            "ptran-rgp:" + fillIdempotencyKey,
            PortfolioTransactionEntryType.REALIZED_GROSS_PNL,
            currency,
            realizedGrossDelta,
            PaperTradingSupport.ZERO_8,
            null,
            "PAPER_POSITION",
            position.getId(),
            filledAtUtc
        );
        if (emergencyPaperClose) {
            portfolioLedgerService.postPaperEmergencySettlementTransactionForLockedPortfolio(
                portfolio, realizedReq, actorUserId, authorities, sourceIp, correlationId
            );
        } else {
            portfolioLedgerService.postTransactionForLockedPortfolio(
                portfolio, realizedReq, actorUserId, authorities, sourceIp, correlationId
            );
        }

        PaperTransactionEntity ptx = new PaperTransactionEntity();
        ptx.setExternalUuid(UuidV7Generator.generate());
        ptx.setPortfolio(portfolio);
        ptx.setPaperTradingSession(order.getPaperTradingSession());
        ptx.setPaperOrder(order);
        ptx.setPaperPosition(position);
        ptx.setIdempotencyKey(PaperTradingSupport.truncate("ptx-rgp:" + fillIdempotencyKey, 128));
        ptx.setTxType(PaperTransactionType.REALIZED_GROSS_PNL);
        ptx.setCountsTowardTradingPnl(Boolean.TRUE);
        ptx.setSettlementCurrency(currency);
        ptx.setSignedAmountSettlement(realizedGrossDelta);
        ptx.setOccurredAtUtc(filledAtUtc);
        paperTransactionRepository.saveAndFlush(ptx);

        RealizedPnlRecordEntity rpr = new RealizedPnlRecordEntity();
        rpr.setExternalUuid(UuidV7Generator.generate());
        rpr.setPortfolio(portfolio);
        rpr.setInstrument(position.getInstrument());
        rpr.setPaperPosition(position);
        rpr.setIdempotencyKey(PaperTradingSupport.truncate("rpr:" + fillIdempotencyKey, 128));
        rpr.setSettlementCurrency(currency);
        rpr.setClosedQty(fillQty.setScale(12, RoundingMode.UNNECESSARY));
        rpr.setGrossRealizedPnl(realizedGrossDelta);
        rpr.setAllocatedFeeCost(simulatedFee.setScale(8, RoundingMode.HALF_UP));
        rpr.setAllocatedFundingSigned(PaperTradingSupport.ZERO_8);
        rpr.setAnalyticalSlippageVsReq(slippageDollarVsReq.setScale(8, RoundingMode.HALF_UP));
        rpr.setNetRealizedPnlLifetime(position.getNetPnlCumulative());
        rpr.setReportingCurrency(portfolio.getReportingCurrency());
        rpr.setNetRealizedPnlReporting(position.getNetPnlCumulative());
        rpr.setRealizedAtUtc(filledAtUtc);
        realizedPnlRepository.saveAndFlush(rpr);

        // Keep unrealized_pnl_snapshots accurate on partial/full close so DailyPnlService does not retain stale open unrealized P&L
        recordUnrealizedSnapshot(
            position,
            fillPrice.setScale(8, RoundingMode.HALF_UP),
            position.getUnrealizedGrossPnl(),
            filledAtUtc
        );

        if (position.getStatus() == PositionStatus.CLOSED) {
            notificationService.createNotification(new CreateNotificationCommand(
                portfolio.getUser().getId(),
                "PAPER_POSITION_CLOSED",
                null,
                "PAPER",
                null,
                null,
                null,
                Map.of(
                    "portfolioUuid", portfolio.getExternalUuid().toString(),
                    "positionUuid", position.getExternalUuid().toString(),
                    "sessionUuid", order.getPaperTradingSession().getExternalUuid().toString(),
                    "orderUuid", order.getExternalUuid().toString(),
                    "symbol", position.getInstrument().getSymbol(),
                    "direction", position.getDirection().name(),
                    "netPnlCumulative", position.getNetPnlCumulative().toPlainString()
                ),
                "paper-pos-closed:" + position.getExternalUuid(),
                correlationId,
                null,
                null,
                order.getPaperTradingSession().getExternalUuid(),
                order.getExternalUuid(),
                null
            ));
        }

        return new PositionFillOutcome(position, realizedGrossDelta);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperPositionResponse applyFundingSettlement(
        ApplyPaperFundingRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        UUID posUuid = MappingSupport.parseUuid(request.positionUuid(), "positionUuid");
        Long portfolioId = paperPositionRepository.findPortfolioIdByExternalUuid(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        PortfolioEntity portfolio = portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperPositionEntity position = paperPositionRepository.findByExternalUuidForUpdate(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        PaperTradingSupport.enforcePortfolioOwner(portfolio, actorUserId, "Only the owner may settle paper funding.");

        if (position.getStatus() != PositionStatus.OPEN) {
            throw new BusinessRuleViolationException("POSITION_NOT_OPEN", "Funding applies only to OPEN paper positions.");
        }
        BigDecimal signedFunding = MappingSupport.requireScaleAtMost(request.signedFundingAmount(), 8, "signedFundingAmount");
        BigDecimal fundingRate = MappingSupport.requireScaleAtMost(request.fundingRate(), 8, "fundingRate");
        String cleanKey = request.idempotencyKey().trim();
        String fundKey = PaperTradingSupport.truncate("fund:" + cleanKey, 128);
        var existingFundOpt = fundingRecordRepository.findByIdempotencyKey(fundKey);
        if (existingFundOpt.isPresent()) {
            FundingRecordEntity existing = existingFundOpt.get();
            if (existing.getPaperPosition() != null
                && existing.getPaperPosition().getId().equals(position.getId())
                && existing.getSignedFundingAmount().compareTo(signedFunding) == 0
                && existing.getAppliedRate().compareTo(fundingRate) == 0) {
                return PaperTradingSupport.toPositionResponse(position);
            }
            throw new DuplicateResourceException(
                "DUPLICATE_FUNDING_SETTLEMENT",
                "Funding settlement idempotencyKey already applied with different payload."
            );
        }

        BigDecimal notional = position.getQuantity().multiply(position.getMarkPrice()).setScale(8, RoundingMode.HALF_UP);
        Instant settledAt = MappingSupport.preserveUtc(request.settledAtUtc());
        String corrId = PaperTradingSupport.resolveCorrelationId(correlationId);

        portfolioLedgerService.postTransactionForLockedPortfolio(
            portfolio,
            new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                "ptran-fund:" + cleanKey,
                PortfolioTransactionEntryType.FUNDING,
                position.getSettlementCurrency(),
                signedFunding,
                PaperTradingSupport.ZERO_8,
                null,
                "PAPER_POSITION",
                position.getId(),
                settledAt
            ),
            actorUserId, authorities, sourceIp, corrId
        );

        PaperTransactionEntity ptx = new PaperTransactionEntity();
        ptx.setExternalUuid(UuidV7Generator.generate());
        ptx.setPortfolio(portfolio);
        ptx.setPaperTradingSession(position.getPaperTradingSession());
        ptx.setPaperPosition(position);
        ptx.setIdempotencyKey(PaperTradingSupport.truncate("ptx-fund:" + cleanKey, 128));
        ptx.setTxType(PaperTransactionType.FUNDING);
        ptx.setCountsTowardTradingPnl(Boolean.TRUE);
        ptx.setSettlementCurrency(position.getSettlementCurrency());
        ptx.setSignedAmountSettlement(signedFunding);
        ptx.setOccurredAtUtc(settledAt);
        paperTransactionRepository.saveAndFlush(ptx);

        FundingRecordEntity fundRec = new FundingRecordEntity();
        fundRec.setExternalUuid(UuidV7Generator.generate());
        fundRec.setPortfolio(portfolio);
        fundRec.setInstrument(position.getInstrument());
        fundRec.setPaperPosition(position);
        fundRec.setIdempotencyKey(PaperTradingSupport.truncate("fund:" + cleanKey, 128));
        fundRec.setFundingCurrency(position.getSettlementCurrency());
        fundRec.setPositionNotional(notional);
        fundRec.setAppliedRate(fundingRate);
        fundRec.setSignedFundingAmount(signedFunding);
        fundRec.setReportingCurrency(portfolio.getReportingCurrency());
        fundRec.setFundingReportingEquiv(signedFunding);
        fundRec.setSettledAtUtc(settledAt);
        fundingRecordRepository.saveAndFlush(fundRec);

        position.setPostedFundingSigned(position.getPostedFundingSigned().add(signedFunding).setScale(8, RoundingMode.HALF_UP));
        position.setNetPnlCumulative(
            position.getRealizedGrossPnl()
                .subtract(position.getPostedFees())
                .add(position.getPostedFundingSigned())
                .setScale(8, RoundingMode.HALF_UP)
        );
        PaperPositionEntity saved = paperPositionRepository.saveAndFlush(position);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(), AuditActorType.USER, null,
            "PAPER_FUNDING_SETTLED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_POSITION", saved.getExternalUuid().toString(),
            "Settled explicit paper funding " + signedFunding.toPlainString() + " " + saved.getSettlementCurrency(),
            null,
            Map.of("signedFunding", signedFunding.toPlainString(), "rate", fundingRate.toPlainString()),
            sourceIp, corrId
        );
        return PaperTradingSupport.toPositionResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('PAPER_TRADE_EXECUTE')")
    public PaperPositionResponse captureMarkToMarket(
        CaptureMarkToMarketRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        PaperTradingSupport.validateMarketObservation(request.marketObservation(), nowUtc, maxMarketDataAgeSeconds, null);

        UUID posUuid = MappingSupport.parseUuid(request.positionUuid(), "positionUuid");
        Long portfolioId = paperPositionRepository.findPortfolioIdByExternalUuid(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        portfolioRepository.findByIdForUpdate(portfolioId)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        PaperPositionEntity position = paperPositionRepository.findByExternalUuidForUpdate(posUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper position was not found."));
        PaperTradingSupport.enforcePortfolioOwner(position.getPortfolio(), actorUserId, "Only the owner may mark paper positions.");
        if (position.getStatus() != PositionStatus.OPEN) {
            throw new BusinessRuleViolationException("POSITION_NOT_OPEN", "Only OPEN paper positions can be marked to market.");
        }

        BigDecimal markPrice = MappingSupport.requireScaleAtMost(request.marketObservation().markPrice(), 8, "markPrice");
        BigDecimal unrealizedGross = computeUnrealized(
            position.getDirection(), position.getQuantity(), position.getEntryPrice(), markPrice
        );

        position.setMarkPrice(markPrice);
        position.setUnrealizedGrossPnl(unrealizedGross);
        PaperPositionEntity saved = paperPositionRepository.saveAndFlush(position);

        recordUnrealizedSnapshot(
            saved,
            markPrice,
            unrealizedGross,
            MappingSupport.preserveUtc(request.marketObservation().observedAtUtc())
        );

        securityAuditService.recordSecurityAndAudit(
            position.getPortfolio().getUser(), AuditActorType.SYSTEM, null,
            "PAPER_POSITION_MARKED_TO_MARKET", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "PAPER_POSITION", saved.getExternalUuid().toString(),
            "Captured unrealized P&L snapshot " + unrealizedGross.toPlainString() + " at mark " + markPrice.toPlainString(),
            null,
            Map.of("markPrice", markPrice.toPlainString(), "unrealizedGross", unrealizedGross.toPlainString()),
            sourceIp, PaperTradingSupport.resolveCorrelationId(correlationId)
        );
        return PaperTradingSupport.toPositionResponse(saved);
    }

    private void recordUnrealizedSnapshot(
        PaperPositionEntity position,
        BigDecimal markPrice,
        BigDecimal unrealizedGross,
        Instant capturedAtUtc
    ) {
        BigDecimal advisoryFeesAndFunding = position.getPostedFees().negate().add(position.getPostedFundingSigned());
        BigDecimal unrealizedNetDisplay = unrealizedGross.add(advisoryFeesAndFunding).setScale(8, RoundingMode.HALF_UP);

        UnrealizedPnlSnapshotEntity snap = new UnrealizedPnlSnapshotEntity();
        snap.setPortfolio(position.getPortfolio());
        snap.setInstrument(position.getInstrument());
        snap.setPaperPosition(position);
        snap.setSettlementCurrency(position.getSettlementCurrency());
        snap.setMarkPrice(markPrice);
        snap.setUnrealizedGrossPnl(unrealizedGross);
        snap.setPostedFeesAndFundingAdvisory(advisoryFeesAndFunding.setScale(8, RoundingMode.HALF_UP));
        snap.setAccruedUnpostedFunding(PaperTradingSupport.ZERO_8);
        snap.setUnrealizedNetDisplay(unrealizedNetDisplay);
        snap.setCapturedAtUtc(capturedAtUtc);
        unrealizedSnapshotRepository.saveAndFlush(snap);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PAPER_READ')")
    public PagedData<PaperPositionResponse> listPositions(
        UUID portfolioUuid,
        boolean openOnly,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Paper portfolio was not found."));
        if (portfolio.getAccountScope() != AccountScope.PAPER) {
            throw new BusinessRuleViolationException("PAPER_SCOPE_REQUIRED", "Endpoint is strictly for PAPER portfolios.");
        }
        PaperTradingSupport.enforcePortfolioReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view these paper positions."
        );
        Page<PaperPositionEntity> page = openOnly
            ? paperPositionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), PositionStatus.OPEN, pageable)
            : paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(portfolio.getId(), pageable);
        return PagedData.fromPage(page, PaperTradingSupport::toPositionResponse);
    }

    private static BigDecimal computeUnrealized(
        TradeSide direction,
        BigDecimal qty,
        BigDecimal entryPrice,
        BigDecimal markPrice
    ) {
        BigDecimal diff = direction == TradeSide.LONG
            ? markPrice.subtract(entryPrice)
            : entryPrice.subtract(markPrice);
        return diff.multiply(qty).setScale(8, RoundingMode.HALF_UP);
    }

    record PositionFillOutcome(PaperPositionEntity position, BigDecimal realizedGrossPnlDelta) {
    }
}
