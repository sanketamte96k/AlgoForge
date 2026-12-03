package com.algoforge.service.research;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.research.dto.ResearchDtos.CreateStandaloneWorkspaceRequest;
import com.algoforge.service.research.dto.ResearchDtos.ResearchWorkspaceResponse;
import com.algoforge.service.research.dto.ResearchDtos.UpdateWorkspaceSettingsRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * User-scoped Research Workspace service backed strictly by the existing {@code users},
 * {@code research_experiments}, and {@code configuration_change_logs} ({@code WORKSPACE_SETTINGS})
 * tables without inventing separate multi-workspace schema tables.
 */
@Service
public class ResearchWorkspaceService {

    private static final int MAX_PAGE_SIZE = 100;

    private final UserRepository userRepository;
    private final ResearchExperimentRepository experimentRepository;
    private final ConfigurationChangeLogRepository configurationChangeLogRepository;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public ResearchWorkspaceService(
        UserRepository userRepository,
        ResearchExperimentRepository experimentRepository,
        ConfigurationChangeLogRepository configurationChangeLogRepository,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.userRepository = userRepository;
        this.experimentRepository = experimentRepository;
        this.configurationChangeLogRepository = configurationChangeLogRepository;
        this.securityAuditService = securityAuditService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResearchWorkspaceResponse getMyWorkspace(Long actorUserId) {
        UserEntity user = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        return ResearchMapper.toWorkspaceResponse(user, experimentRepository.countByStatusForUser(user.getId()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResearchWorkspaceResponse getWorkspaceByUuid(
        UUID workspaceUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        UserEntity target = userRepository.findByExternalUuid(workspaceUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research workspace was not found."));
        ResearchMapper.enforceReadable(
            target.getId(),
            actorUserId,
            canAuditRead,
            "You do not have permission to view another user's research workspace."
        );
        return ResearchMapper.toWorkspaceResponse(target, experimentRepository.countByStatusForUser(target.getId()));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public PagedData<ResearchWorkspaceResponse> listAccessibleWorkspaces(
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Pageable bounded = clampPageable(pageable);
        if (canAuditRead) {
            Page<UserEntity> users = userRepository.findAllByOrderByIdAsc(bounded);
            return PagedData.fromPage(
                users,
                u -> ResearchMapper.toWorkspaceResponse(u, experimentRepository.countByStatusForUser(u.getId()))
            );
        }
        UserEntity self = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        List<ResearchWorkspaceResponse> single = bounded.getPageNumber() == 0
            ? List.of(ResearchMapper.toWorkspaceResponse(self, experimentRepository.countByStatusForUser(self.getId())))
            : List.of();
        return PagedData.fromPage(new PageImpl<>(single, bounded, 1L), dto -> dto);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchWorkspaceResponse updateWorkspaceSettings(
        UUID workspaceUuid,
        UpdateWorkspaceSettingsRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        UserEntity target = userRepository.findByExternalUuidForUpdate(workspaceUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research workspace was not found."));
        ResearchMapper.enforceOwner(
            target.getId(),
            actorUserId,
            "WORKSPACE_OWNERSHIP_REQUIRED",
            "Only the workspace owner may update research workspace settings."
        );

        String validTimezone = validateZoneId(request.preferredTimezone());
        String previousTz = target.getPreferredTimezone();
        target.setPreferredTimezone(validTimezone);
        UserEntity saved = userRepository.saveAndFlush(target);

        Instant now = utcClock.instant();
        String safeReason = request.reason().trim();
        ConfigurationChangeLogEntity changeLog = new ConfigurationChangeLogEntity();
        changeLog.setExternalUuid(UuidV7Generator.generate());
        changeLog.setChangedByUser(saved);
        changeLog.setConfigDomain(ConfigChangeDomain.WORKSPACE_SETTINGS);
        changeLog.setTargetTable("users");
        changeLog.setTargetRecordId(saved.getId());
        changeLog.setPreviousJson(objectMapper.writeValueAsString(Map.of("preferredTimezone", previousTz)));
        changeLog.setNewJson(objectMapper.writeValueAsString(Map.of("preferredTimezone", validTimezone)));
        changeLog.setChangeReason(safeReason);
        changeLog.setTwoFactorVerified(Boolean.TRUE.equals(request.twoFactorVerified()));
        changeLog.setChangedAtUtc(now);
        configurationChangeLogRepository.saveAndFlush(changeLog);

        securityAuditService.recordSecurityAndAudit(
            saved,
            AuditActorType.USER,
            null,
            "WORKSPACE_SETTINGS_UPDATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "ResearchWorkspace",
            saved.getExternalUuid().toString(),
            "Updated research workspace timezone to " + validTimezone,
            Map.of("preferredTimezone", previousTz),
            Map.of("preferredTimezone", validTimezone, "reason", safeReason),
            sourceIp,
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toWorkspaceResponse(saved, experimentRepository.countByStatusForUser(saved.getId()));
    }

    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchWorkspaceResponse createStandaloneWorkspace(CreateStandaloneWorkspaceRequest request) {
        throw new BusinessRuleViolationException(
            "STANDALONE_WORKSPACE_UNSUPPORTED",
            "Existing V1-V11 schema scopes each user to a single personal research workspace on users/research_experiments; standalone multi-workspace entities are not supported without a schema migration."
        );
    }

    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchWorkspaceResponse archiveWorkspace(UUID workspaceUuid) {
        throw new BusinessRuleViolationException(
            "WORKSPACE_ARCHIVE_UNSUPPORTED",
            "Existing V1-V11 schema models research workspaces per active user account without a workspace archive column."
        );
    }

    private static String validateZoneId(String rawZoneId) {
        String trimmed = rawZoneId == null ? "" : rawZoneId.trim();
        if (!ZoneId.getAvailableZoneIds().contains(trimmed)) {
            throw new BusinessRuleViolationException(
                "INVALID_TIMEZONE",
                "Unsupported IANA timezone identifier '" + trimmed + "'."
            );
        }
        return ZoneId.of(trimmed).getId();
    }

    private static Pageable clampPageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, 20);
        }
        int safePage = Math.max(0, pageable.getPageNumber());
        int safeSize = Math.max(1, Math.min(pageable.getPageSize(), MAX_PAGE_SIZE));
        return PageRequest.of(safePage, safeSize);
    }
}
