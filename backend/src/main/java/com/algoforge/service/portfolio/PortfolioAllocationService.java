package com.algoforge.service.portfolio;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.AssetAllocationEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioRiskLimitEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.AssetAllocationRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioRiskLimitRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.portfolio.dto.PortfolioDtos.AssetAllocationResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.UpsertAllocationRequest;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Manages bounded portfolio capital allocations ({@code asset_allocations}) within configured weights and limits. */
@Service
public class PortfolioAllocationService {

    private static final int MAX_PAGE_SIZE = 100;

    private final PortfolioRepository portfolioRepository;
    private final PortfolioBalanceRepository portfolioBalanceRepository;
    private final AssetAllocationRepository assetAllocationRepository;
    private final InstrumentRepository instrumentRepository;
    private final PortfolioRiskLimitRepository portfolioRiskLimitRepository;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public PortfolioAllocationService(
        PortfolioRepository portfolioRepository,
        PortfolioBalanceRepository portfolioBalanceRepository,
        AssetAllocationRepository assetAllocationRepository,
        InstrumentRepository instrumentRepository,
        PortfolioRiskLimitRepository portfolioRiskLimitRepository,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.portfolioRepository = portfolioRepository;
        this.portfolioBalanceRepository = portfolioBalanceRepository;
        this.assetAllocationRepository = assetAllocationRepository;
        this.instrumentRepository = instrumentRepository;
        this.portfolioRiskLimitRepository = portfolioRiskLimitRepository;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('PAPER_TRADE_EXECUTE','RISK_EDIT','CREDENTIAL_MANAGE')")
    public AssetAllocationResponse upsertAllocation(
        UUID portfolioUuid,
        UpsertAllocationRequest request,
        Long actorUserId,
        Collection<? extends GrantedAuthority> authorities,
        String sourceIp,
        String correlationId
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuidForUpdate(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceOwner(
            portfolio, actorUserId, "Only the portfolio owner may update capital allocations."
        );

        Set<String> perms = authorities == null
            ? Set.of()
            : authorities.stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        if (portfolio.getAccountScope() == AccountScope.PAPER) {
            if (!perms.contains(RbacConstants.PERM_PAPER_TRADE_EXECUTE)
                && !perms.contains(RbacConstants.PERM_RISK_EDIT)) {
                throw new AccessDeniedException("Updating PAPER allocations requires PAPER_TRADE_EXECUTE or RISK_EDIT.");
            }
        } else if (!perms.contains(RbacConstants.PERM_RISK_EDIT)
            && !perms.contains(RbacConstants.PERM_CREDENTIAL_MANAGE)) {
            throw new AccessDeniedException("Updating LIVE allocations requires RISK_EDIT or CREDENTIAL_MANAGE.");
        }

        if (!Boolean.TRUE.equals(portfolio.getIsActive())) {
            throw new BusinessRuleViolationException("PORTFOLIO_INACTIVE", "Cannot allocate capital on a disabled portfolio.");
        }

        PortfolioBalanceEntity repBal = portfolioBalanceRepository
            .findByPortfolioIdAndCurrencyForUpdate(portfolio.getId(), portfolio.getReportingCurrency())
            .orElse(null);

        UUID instUuid = MappingSupport.parseUuid(request.instrumentUuid(), "instrumentUuid");
        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(instUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Instrument was not found."));
        if (!Boolean.TRUE.equals(instrument.getIsSupported())) {
            throw new BusinessRuleViolationException("UNSUPPORTED_INSTRUMENT", "Instrument is not enabled for trading.");
        }

        BigDecimal targetWeight = PortfolioAccountingSupport.scaleWeight(request.targetWeightPct(), "targetWeightPct");
        BigDecimal allocatedCapital = PortfolioAccountingSupport.scaleMoney(
            request.allocatedCapitalReporting(), "allocatedCapitalReporting"
        );
        BigDecimal actualWeight = request.actualWeightPct() == null
            ? BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY)
            : PortfolioAccountingSupport.scaleWeight(request.actualWeightPct(), "actualWeightPct");

        List<AssetAllocationEntity> existingAll =
            assetAllocationRepository.findByPortfolioIdForUpdateOrderByIdAsc(portfolio.getId());
        BigDecimal totalOtherWeight = BigDecimal.ZERO.setScale(4, RoundingMode.UNNECESSARY);
        BigDecimal totalOtherCapital = PortfolioAccountingSupport.ZERO_8;
        AssetAllocationEntity target = null;
        for (AssetAllocationEntity aa : existingAll) {
            if (aa.getInstrument().getId().equals(instrument.getId())) {
                target = aa;
            } else {
                totalOtherWeight = totalOtherWeight.add(aa.getTargetWeightPct());
                totalOtherCapital = totalOtherCapital.add(aa.getAllocatedCapitalReporting());
            }
        }

        if (totalOtherWeight.add(targetWeight).compareTo(PortfolioAccountingSupport.ONE_HUNDRED_4) > 0) {
            throw new BusinessRuleViolationException(
                "ALLOCATION_WEIGHT_EXCEEDED",
                "Total portfolio target allocation weight across instruments cannot exceed 100.0000%."
            );
        }

        if (repBal != null && totalOtherCapital.add(allocatedCapital).compareTo(repBal.getTotalEquityCurrency()) > 0) {
            List<PortfolioRiskLimitEntity> limits = portfolioRiskLimitRepository.findByPortfolio_Id(portfolio.getId());
            if (limits.isEmpty()) {
                throw new BusinessRuleViolationException(
                    "ALLOCATED_CAPITAL_EXCEEDS_EQUITY",
                    "Total allocated capital exceeds portfolio total equity."
                );
            }
        }

        Instant now = utcClock.instant();
        if (target == null) {
            target = new AssetAllocationEntity();
            target.setPortfolio(portfolio);
            target.setInstrument(instrument);
        }
        target.setReportingCurrency(portfolio.getReportingCurrency());
        target.setTargetWeightPct(targetWeight);
        target.setAllocatedCapitalReporting(allocatedCapital);
        target.setActualWeightPct(actualWeight);
        target.setComputedAtUtc(now);
        AssetAllocationEntity saved = assetAllocationRepository.saveAndFlush(target);

        securityAuditService.recordSecurityAndAudit(
            portfolio.getUser(),
            AuditActorType.USER,
            null,
            "CAPITAL_ALLOCATION_UPDATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Portfolio",
            portfolio.getExternalUuid().toString(),
            "Configured allocation for " + instrument.getSymbol() + " (" + targetWeight + "%)",
            null,
            Map.of(
                "instrument", instrument.getSymbol(),
                "targetWeightPct", targetWeight.toPlainString(),
                "allocatedCapital", allocatedCapital.toPlainString(),
                "accountScope", portfolio.getAccountScope().name()
            ),
            sourceIp,
            PortfolioAccountingSupport.resolveCorrelationId(correlationId)
        );
        return toResponse(saved, portfolio, instrument);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('PORTFOLIO_READ')")
    public PagedData<AssetAllocationResponse> listAllocations(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        PortfolioAccountingSupport.enforceReadable(
            portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's allocations."
        );
        Pageable bounded = PageRequest.of(
            Math.max(0, pageable.getPageNumber()),
            Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE))
        );
        Page<AssetAllocationEntity> page = assetAllocationRepository.findByPortfolio_IdOrderByIdAsc(portfolio.getId(), bounded);
        return PagedData.fromPage(page, aa -> {
            Hibernate.initialize(aa.getInstrument());
            return toResponse(aa, portfolio, aa.getInstrument());
        });
    }

    private static AssetAllocationResponse toResponse(
        AssetAllocationEntity entity,
        PortfolioEntity portfolio,
        InstrumentEntity instrument
    ) {
        return new AssetAllocationResponse(
            portfolio.getExternalUuid().toString(),
            instrument.getExternalUuid().toString(),
            instrument.getSymbol(),
            entity.getReportingCurrency(),
            entity.getTargetWeightPct(),
            entity.getAllocatedCapitalReporting(),
            entity.getActualWeightPct(),
            MappingSupport.preserveUtc(entity.getComputedAtUtc())
        );
    }
}
