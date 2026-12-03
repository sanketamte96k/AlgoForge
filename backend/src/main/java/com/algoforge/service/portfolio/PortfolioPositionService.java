package com.algoforge.service.portfolio;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioExposureSummaryResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioPositionSummaryResponse;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Strictly read-side portfolio position and exposure aggregation service maintaining complete
 * {@code PAPER} vs {@code LIVE} table separation and deduplicated bounded aggregation.
 */
@Service
public class PortfolioPositionService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final int STREAM_PAGE_SIZE = 200;

    private final PortfolioRepository portfolioRepository;
    private final PaperPositionRepository paperPositionRepository;
    private final PositionRepository positionRepository;

    public PortfolioPositionService(
        PortfolioRepository portfolioRepository,
        PaperPositionRepository paperPositionRepository,
        PositionRepository positionRepository
    ) {
        this.portfolioRepository = portfolioRepository;
        this.paperPositionRepository = paperPositionRepository;
        this.positionRepository = positionRepository;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PagedData<PortfolioPositionSummaryResponse> listPositions(
        UUID portfolioUuid,
        AccountScope expectedScope,
        boolean openOnly,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's positions."
        );
        PortfolioAccountingSupport.enforceScope(portfolio, expectedScope);

        Pageable bounded = PageRequest.of(
            Math.max(0, pageable.getPageNumber()),
            Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE))
        );

        if (portfolio.getAccountScope() == AccountScope.PAPER) {
            Page<PaperPositionEntity> page = openOnly
                ? paperPositionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                    portfolio.getId(), PositionStatus.OPEN, bounded)
                : paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(portfolio.getId(), bounded);
            return PagedData.fromPage(page, PortfolioPositionService::toPaperResponse);
        }

        Page<PositionEntity> page = openOnly
            ? positionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                portfolio.getId(), LivePositionStatus.OPEN, bounded)
            : positionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(portfolio.getId(), bounded);
        return PagedData.fromPage(page, PortfolioPositionService::toLiveResponse);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PortfolioExposureSummaryResponse getExposureSummary(
        UUID portfolioUuid,
        AccountScope expectedScope,
        Long actorUserId,
        boolean canAuditRead
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view portfolio exposure."
        );
        PortfolioAccountingSupport.enforceScope(portfolio, expectedScope);

        BigDecimal grossExposure = PortfolioAccountingSupport.ZERO_8;
        BigDecimal netSigned = PortfolioAccountingSupport.ZERO_8;
        BigDecimal realized = PortfolioAccountingSupport.ZERO_8;
        BigDecimal unrealized = PortfolioAccountingSupport.ZERO_8;
        BigDecimal fees = PortfolioAccountingSupport.ZERO_8;
        BigDecimal funding = PortfolioAccountingSupport.ZERO_8;
        Set<Long> seenPositionIds = new HashSet<>();

        int pageIdx = 0;
        if (portfolio.getAccountScope() == AccountScope.PAPER) {
            while (true) {
                Page<PaperPositionEntity> page = paperPositionRepository
                    .findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                        portfolio.getId(), PositionStatus.OPEN, PageRequest.of(pageIdx++, STREAM_PAGE_SIZE)
                    );
                for (PaperPositionEntity pp : page.getContent()) {
                    if (!seenPositionIds.add(pp.getId())) {
                        continue;
                    }
                    BigDecimal notional = pp.getQuantity().multiply(pp.getMarkPrice()).setScale(8, RoundingMode.HALF_UP);
                    grossExposure = grossExposure.add(notional);
                    netSigned = netSigned.add(pp.getDirection() == TradeSide.LONG ? notional : notional.negate());
                    realized = realized.add(pp.getRealizedGrossPnl());
                    unrealized = unrealized.add(pp.getUnrealizedGrossPnl());
                    fees = fees.add(pp.getPostedFees());
                    funding = funding.add(pp.getPostedFundingSigned());
                }
                if (!page.hasNext()) {
                    break;
                }
            }
            return new PortfolioExposureSummaryResponse(
                portfolio.getExternalUuid().toString(),
                AccountScope.PAPER,
                "paper_positions",
                seenPositionIds.size(),
                grossExposure.setScale(8, RoundingMode.UNNECESSARY),
                netSigned.setScale(8, RoundingMode.UNNECESSARY),
                realized.setScale(8, RoundingMode.UNNECESSARY),
                unrealized.setScale(8, RoundingMode.UNNECESSARY),
                fees.setScale(8, RoundingMode.UNNECESSARY),
                funding.setScale(8, RoundingMode.UNNECESSARY),
                "SIMULATED_PAPER_EXPOSURE"
            );
        }

        while (true) {
            Page<PositionEntity> page = positionRepository
                .findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                    portfolio.getId(), LivePositionStatus.OPEN, PageRequest.of(pageIdx++, STREAM_PAGE_SIZE)
                );
            for (PositionEntity pos : page.getContent()) {
                if (!seenPositionIds.add(pos.getId())) {
                    continue;
                }
                BigDecimal notional = pos.getOpenQuantity()
                    .multiply(pos.getCurrentMarkPrice())
                    .multiply(pos.getContractMultiplier())
                    .setScale(8, RoundingMode.HALF_UP);
                grossExposure = grossExposure.add(notional);
                netSigned = netSigned.add(pos.getDirection() == TradeSide.LONG ? notional : notional.negate());
                realized = realized.add(pos.getRealizedGrossPnl());
                unrealized = unrealized.add(pos.getUnrealizedGrossPnl());
                fees = fees.add(pos.getPostedFeesSettlement());
                funding = funding.add(pos.getPostedFundingSignedSettlement());
            }
            if (!page.hasNext()) {
                break;
            }
        }
        return new PortfolioExposureSummaryResponse(
            portfolio.getExternalUuid().toString(),
            AccountScope.LIVE,
            "positions",
            seenPositionIds.size(),
            grossExposure.setScale(8, RoundingMode.UNNECESSARY),
            netSigned.setScale(8, RoundingMode.UNNECESSARY),
            realized.setScale(8, RoundingMode.UNNECESSARY),
            unrealized.setScale(8, RoundingMode.UNNECESSARY),
            fees.setScale(8, RoundingMode.UNNECESSARY),
            funding.setScale(8, RoundingMode.UNNECESSARY),
            "ESTIMATED_LOCAL_NOT_EXCHANGE_VERIFIED"
        );
    }

    private static PortfolioPositionSummaryResponse toPaperResponse(PaperPositionEntity pp) {
        Hibernate.initialize(pp.getInstrument());
        BigDecimal grossNotional = pp.getQuantity().multiply(pp.getMarkPrice()).setScale(8, RoundingMode.HALF_UP);
        return new PortfolioPositionSummaryResponse(
            MappingSupport.toUuidString(pp.getExternalUuid()),
            AccountScope.PAPER,
            MappingSupport.toUuidString(pp.getInstrument().getExternalUuid()),
            pp.getInstrument().getSymbol(),
            pp.getDirection(),
            pp.getStatus().name(),
            pp.getSettlementCurrency(),
            pp.getQuantity(),
            pp.getEntryPrice(),
            pp.getMarkPrice(),
            pp.getLeverage(),
            grossNotional,
            pp.getRealizedGrossPnl(),
            pp.getUnrealizedGrossPnl(),
            pp.getPostedFees(),
            pp.getPostedFundingSigned(),
            pp.getNetPnlCumulative(),
            MappingSupport.preserveUtc(pp.getOpenedAtUtc())
        );
    }

    private static PortfolioPositionSummaryResponse toLiveResponse(PositionEntity pos) {
        Hibernate.initialize(pos.getInstrument());
        BigDecimal grossNotional = pos.getOpenQuantity()
            .multiply(pos.getCurrentMarkPrice())
            .multiply(pos.getContractMultiplier())
            .setScale(8, RoundingMode.HALF_UP);
        return new PortfolioPositionSummaryResponse(
            MappingSupport.toUuidString(pos.getExternalUuid()),
            AccountScope.LIVE,
            MappingSupport.toUuidString(pos.getInstrument().getExternalUuid()),
            pos.getInstrument().getSymbol(),
            pos.getDirection(),
            pos.getStatus().name(),
            pos.getSettlementCurrency(),
            pos.getOpenQuantity(),
            pos.getAvgEntryPrice(),
            pos.getCurrentMarkPrice(),
            pos.getEffectiveLeverage(),
            grossNotional,
            pos.getRealizedGrossPnl(),
            pos.getUnrealizedGrossPnl(),
            pos.getPostedFeesSettlement(),
            pos.getPostedFundingSignedSettlement(),
            pos.getNetPnlCumulative(),
            MappingSupport.preserveUtc(pos.getOpenedAtUtc())
        );
    }
}
