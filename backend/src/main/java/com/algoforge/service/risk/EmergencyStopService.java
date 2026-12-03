package com.algoforge.service.risk;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.risk.EmergencyExecutionControlPort.EmergencyControlDispatchResult;
import com.algoforge.service.risk.dto.RiskDtos.EmergencyStopResponse;
import com.algoforge.service.risk.dto.RiskDtos.ResetEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.TriggerEmergencyStopRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manual trigger, inspection, and strict {@code KILL_SWITCH_RESET}-gated clearing of emergency
 * risk locks. Persistent emergency locks never auto-clear and cannot be bypassed by operators or ADMIN.
 */
@Service
public class EmergencyStopService {

    private final EmergencyStopEventRepository emergencyStopRepository;
    private final PortfolioRepository portfolioRepository;
    private final UserRepository userRepository;
    private final EmergencyExecutionControlPort emergencyControlPort;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public EmergencyStopService(
        EmergencyStopEventRepository emergencyStopRepository,
        PortfolioRepository portfolioRepository,
        UserRepository userRepository,
        EmergencyExecutionControlPort emergencyControlPort,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.emergencyStopRepository = emergencyStopRepository;
        this.portfolioRepository = portfolioRepository;
        this.userRepository = userRepository;
        this.emergencyControlPort = emergencyControlPort;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('KILL_SWITCH_TRIGGER')")
    public EmergencyStopResponse triggerEmergencyStop(
        TriggerEmergencyStopRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor user account not found."));

        PortfolioEntity portfolio = null;
        if (request.portfolioUuid() != null && !request.portfolioUuid().isBlank()) {
            UUID pUuid = MappingSupport.parseUuid(request.portfolioUuid(), "portfolioUuid");
            portfolio = portfolioRepository.findByExternalUuidForUpdate(pUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
        } else if (request.scope() == EmergencyStopScope.PORTFOLIO) {
            throw new BusinessRuleViolationException(
                "PORTFOLIO_REQUIRED_FOR_PORTFOLIO_SCOPE",
                "portfolioUuid is required when EmergencyStopScope is PORTFOLIO."
            );
        }

        EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
        stop.setExternalUuid(UuidV7Generator.generate());
        stop.setTriggeredByUser(actor);
        stop.setPortfolio(portfolio);
        stop.setTriggerSource(request.triggerSource());
        stop.setScope(request.scope());
        stop.setIsActive(Boolean.TRUE);
        stop.setCancelledOrdersCount(0);
        stop.setReason(RiskCalculationSupport.truncate(request.reason().trim(), 500));
        stop.setTriggeredAtUtc(nowUtc);
        EmergencyStopEventEntity saved = emergencyStopRepository.saveAndFlush(stop);

        if (portfolio != null) {
            EmergencyControlDispatchResult cancelRes = emergencyControlPort.requestPendingEntriesCancellation(
                portfolio, saved, corrId, nowUtc
            );
            emergencyControlPort.requestEmergencyPositionClose(portfolio, saved, corrId, nowUtc);
            saved.setCancelledOrdersCount(cancelRes.affectedPendingOrdersCount());
            saved = emergencyStopRepository.saveAndFlush(saved);
        }

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "EMERGENCY_STOP_TRIGGERED", SecurityEventSeverity.CRITICAL, SecurityEventOutcome.BLOCKED,
            "EMERGENCY_STOP", saved.getExternalUuid().toString(),
            "Manual emergency stop triggered (" + saved.getScope() + "): " + saved.getReason(),
            null,
            Map.of(
                "scope", saved.getScope().name(),
                "triggerSource", saved.getTriggerSource().name(),
                "portfolioUuid", portfolio == null ? "GLOBAL" : portfolio.getExternalUuid().toString()
            ),
            sourceIp, corrId
        );
        return toResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAuthority('KILL_SWITCH_RESET')")
    public EmergencyStopResponse resetEmergencyStop(
        UUID stopUuid,
        ResetEmergencyStopRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        Instant nowUtc = utcClock.instant();
        String corrId = RiskCalculationSupport.resolveCorrelationId(correlationId);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Actor user account not found."));
        EmergencyStopEventEntity stop = emergencyStopRepository.findByExternalUuidForUpdate(stopUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Emergency stop event was not found."));

        if (!Boolean.TRUE.equals(stop.getIsActive())) {
            throw new BusinessRuleViolationException(
                "EMERGENCY_STOP_ALREADY_CLEARED",
                "Emergency stop lock is already cleared."
            );
        }
        if (!Boolean.TRUE.equals(request.clearanceConfirmed()) || !Boolean.TRUE.equals(request.exposureReconciled())) {
            throw new BusinessRuleViolationException(
                "EMERGENCY_CLEARANCE_AND_RECONCILIATION_REQUIRED",
                "Clearing an emergency lock requires clearanceConfirmed=true and exposureReconciled=true."
            );
        }

        stop.setIsActive(Boolean.FALSE);
        stop.setResetByUser(actor);
        stop.setResetAtUtc(nowUtc);
        EmergencyStopEventEntity saved = emergencyStopRepository.saveAndFlush(stop);

        securityAuditService.recordSecurityAndAudit(
            actor, AuditActorType.USER, null,
            "EMERGENCY_STOP_MANUALLY_CLEARED", SecurityEventSeverity.WARNING, SecurityEventOutcome.SUCCESS,
            "EMERGENCY_STOP", saved.getExternalUuid().toString(),
            "Authorized clearance of emergency lock: " + request.clearanceNote().trim(),
            Map.of("isActive", true),
            Map.of("isActive", false, "clearanceNote", request.clearanceNote().trim()),
            sourceIp, corrId
        );
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RISK_READ')")
    public PagedData<EmergencyStopResponse> listEmergencyStops(
        UUID portfolioUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Page<EmergencyStopEventEntity> page;
        if (portfolioUuid != null) {
            PortfolioEntity portfolio = portfolioRepository.findByExternalUuid(portfolioUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Portfolio was not found."));
            RiskCalculationSupport.enforceReadable(
                portfolio, actorUserId, canAuditRead, "You do not have permission to view this portfolio's emergency stops."
            );
            page = emergencyStopRepository.findByPortfolio_IdOrderByTriggeredAtUtcDescIdDesc(portfolio.getId(), pageable);
        } else if (canAuditRead) {
            page = emergencyStopRepository.findAllByOrderByTriggeredAtUtcDescIdDesc(pageable);
        } else {
            throw new UnauthorizedOperationException(
                "AUDIT_READ_REQUIRED",
                "Platform-wide emergency stop inspection requires AUDIT_READ or portfolioUuid filter."
            );
        }
        return PagedData.fromPage(page, this::toResponse);
    }

    private EmergencyStopResponse toResponse(EmergencyStopEventEntity e) {
        if (e.getPortfolio() != null) {
            Hibernate.initialize(e.getPortfolio());
        }
        if (e.getTriggeredByUser() != null) {
            Hibernate.initialize(e.getTriggeredByUser());
        }
        if (e.getResetByUser() != null) {
            Hibernate.initialize(e.getResetByUser());
        }
        return new EmergencyStopResponse(
            MappingSupport.toUuidString(e.getExternalUuid()),
            e.getPortfolio() == null ? null : MappingSupport.toUuidString(e.getPortfolio().getExternalUuid()),
            e.getScope(),
            e.getTriggerSource(),
            Boolean.TRUE.equals(e.getIsActive()),
            e.getCancelledOrdersCount() == null ? 0 : e.getCancelledOrdersCount(),
            e.getReason(),
            e.getTriggeredByUser() == null ? null : e.getTriggeredByUser().getUsername(),
            e.getResetByUser() == null ? null : e.getResetByUser().getUsername(),
            MappingSupport.preserveUtc(e.getTriggeredAtUtc()),
            MappingSupport.preserveUtc(e.getResetAtUtc())
        );
    }
}
