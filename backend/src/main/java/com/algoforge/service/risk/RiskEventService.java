package com.algoforge.service.risk;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RiskViolationEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RiskViolationRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.risk.dto.RiskDtos.AcknowledgeRiskEventRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEventResponse;
import com.algoforge.service.risk.dto.RiskDtos.RiskViolationResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Bounded query and acknowledgement service for Domain I risk events and rule violations. */
@Service
public class RiskEventService {

    private final RiskEventRepository riskEventRepository;
    private final RiskViolationRepository riskViolationRepository;
    private final PortfolioRepository portfolioRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public RiskEventService(
        RiskEventRepository riskEventRepository,
        RiskViolationRepository riskViolationRepository,
        PortfolioRepository portfolioRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.riskEventRepository = riskEventRepository;
        this.riskViolationRepository = riskViolationRepository;
        this.portfolioRepository = portfolioRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RISK_READ')")
    public PagedData<RiskEventResponse> listRiskEvents(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Page<RiskEventEntity> page;
        if (portfolioUuid != null) {
            PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
            RiskCalculationSupport.enforceReadable(
                portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's risk events."
            );
            page = riskEventRepository.findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(portfolio.getId(), pageable);
        } else if (canAuditRead) {
            page = riskEventRepository.findAllByOrderByOccurredAtUtcDescIdDesc(pageable);
        } else {
            throw new UnauthorizedOperationException(
                "AUDIT_READ_REQUIRED",
                "Listing risk events across portfolios requires AUDIT_READ or portfolioUuid filter."
            );
        }
        return PagedData.fromPage(page, this::toResponse);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RISK_EVENT_ACKNOWLEDGE')")
    public RiskEventResponse acknowledgeRiskEvent(
        UUID eventUuid,
        AcknowledgeRiskEventRequest request,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor account not found."));
        RiskEventEntity event = riskEventRepository.findByExternalUuidForUpdate(eventUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Risk event was not found."));

        if (event.getPortfolio() != null) {
            Hibernate.initialize(event.getPortfolio());
            RiskCalculationSupport.enforceReadable(
                event.getPortfolio(), actorUserId, canAuditRead, "Cannot acknowledge another user's risk event."
            );
        }
        if (event.getResolvedAtUtc() != null) {
            throw new BusinessRuleViolationException("RISK_EVENT_ALREADY_ACKNOWLEDGED", "Risk event is already acknowledged.");
        }

        event.setAcknowledgedByUser(actor);
        event.setResolvedAtUtc(nowUtc);
        RiskEventEntity saved = riskEventRepository.saveAndFlush(event);

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "RISK_EVENT_ACKNOWLEDGED", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS,
            "RISK_EVENT", saved.getExternalUuid().toString(),
            "Acknowledged risk event: " + request.note().trim(),
            Map.of("resolved", false),
            Map.of("resolved", true, "note", request.note().trim()),
            sourceIp, RiskCalculationSupport.resolveCorrelationId(correlationId)
        );
        return toResponse(saved);
    }

    private RiskEventResponse toResponse(RiskEventEntity e) {
        if (e.getPortfolio() != null) {
            Hibernate.initialize(e.getPortfolio());
        }
        if (e.getRiskConfiguration() != null) {
            Hibernate.initialize(e.getRiskConfiguration());
        }
        if (e.getAcknowledgedByUser() != null) {
            Hibernate.initialize(e.getAcknowledgedByUser());
        }
        List<RiskViolationResponse> violations = riskViolationRepository
            .findByRiskEvent_IdOrderByIdAsc(e.getId(), PageRequest.of(0, 50))
            .getContent()
            .stream()
            .map(this::toViolationResponse)
            .toList();

        return new RiskEventResponse(
            MappingSupport.toUuidString(e.getExternalUuid()),
            e.getPortfolio() == null ? null : MappingSupport.toUuidString(e.getPortfolio().getExternalUuid()),
            MappingSupport.toUuidString(e.getRiskConfiguration().getExternalUuid()),
            e.getEventCategory(),
            e.getSeverity(),
            e.getActionTaken(),
            e.getCorrelationId(),
            e.getDetail(),
            e.getAcknowledgedByUser() == null ? null : e.getAcknowledgedByUser().getUsername(),
            MappingSupport.preserveUtc(e.getOccurredAtUtc()),
            MappingSupport.preserveUtc(e.getResolvedAtUtc()),
            violations
        );
    }

    private RiskViolationResponse toViolationResponse(RiskViolationEntity v) {
        String svUuid = null;
        if (v.getStrategyVersion() != null) {
            Hibernate.initialize(v.getStrategyVersion());
            svUuid = MappingSupport.toUuidString(v.getStrategyVersion().getExternalUuid());
        }
        return new RiskViolationResponse(
            v.getRuleCode(),
            v.getConfiguredLimit(),
            v.getObservedValue(),
            v.getBreachDelta(),
            svUuid,
            MappingSupport.preserveUtc(v.getCreatedAtUtc())
        );
    }
}
