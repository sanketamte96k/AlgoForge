package com.algoforge.service.strategy;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.repository.StrategyLifecycleEventRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.UpdateStrategyMetadataRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Strategy metadata CRUD and retirement/archive lifecycle service enforcing ownership,
 * uniqueness per owner, bounded pagination, UUIDv7 external IDs, and audit logging.
 */
@Service
public class StrategyService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern VALID_SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");

    private final StrategyRepository strategyRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyLifecycleEventRepository lifecycleEventRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public StrategyService(
        StrategyRepository strategyRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyLifecycleEventRepository lifecycleEventRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.strategyRepository = strategyRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.lifecycleEventRepository = lifecycleEventRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyResponse createStrategy(
        CreateStrategyRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        UserEntity owner = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        String cleanName = request.name().trim();
        String slug = resolveAndValidateSlug(request.slug(), cleanName);
        String cleanDesc = request.description() == null ? null : request.description().trim();

        if (strategyRepository.existsByOwnerUser_IdAndSlug(owner.getId(), slug)) {
            throw new DuplicateResourceException(
                "STRATEGY_SLUG_EXISTS",
                "You already own a strategy with slug '" + slug + "'."
            );
        }

        StrategyEntity entity = new StrategyEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setOwnerUser(owner);
        entity.setSlug(slug);
        entity.setName(cleanName);
        entity.setDescription(cleanDesc);
        StrategyEntity saved = strategyRepository.saveAndFlush(entity);

        securityAuditService.recordSecurityAndAudit(
            owner,
            AuditActorType.USER,
            null,
            "STRATEGY_CREATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Strategy",
            saved.getExternalUuid().toString(),
            "Created strategy '" + saved.getSlug() + "'",
            null,
            Map.of("slug", saved.getSlug(), "name", saved.getName()),
            sourceIp,
            correlationId
        );
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public StrategyResponse getStrategy(UUID strategyUuid, Long actorUserId, boolean canAuditRead) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(strategy));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyResponse> listStrategies(
        Long actorUserId,
        boolean canAuditRead,
        boolean includeArchived,
        Pageable pageable
    ) {
        Pageable bounded = clampPageable(pageable);
        Page<StrategyEntity> page;
        if (canAuditRead) {
            page = includeArchived
                ? strategyRepository.findAllByOrderByUpdatedAtUtcDescIdDesc(bounded)
                : strategyRepository.findByArchivedAtUtcIsNullOrderByUpdatedAtUtcDescIdDesc(bounded);
        } else {
            page = includeArchived
                ? strategyRepository.findByOwnerUser_IdOrderByUpdatedAtUtcDescIdDesc(actorUserId, bounded)
                : strategyRepository.findByOwnerUser_IdAndArchivedAtUtcIsNullOrderByUpdatedAtUtcDescIdDesc(actorUserId, bounded);
        }
        return PagedData.fromPage(page, s -> StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(s)));
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyResponse updateStrategyMetadata(
        UUID strategyUuid,
        UpdateStrategyMetadataRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceOwner(strategy, actorUserId);

        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_ARCHIVED",
                "Cannot update metadata of an archived strategy."
            );
        }

        Map<String, Object> beforeState = Map.of(
            "name", strategy.getName(),
            "description", strategy.getDescription() == null ? "" : strategy.getDescription()
        );

        strategy.setName(request.name().trim());
        strategy.setDescription(request.description() == null ? null : request.description().trim());
        StrategyEntity saved = strategyRepository.saveAndFlush(strategy);

        securityAuditService.recordSecurityAndAudit(
            saved.getOwnerUser(),
            AuditActorType.USER,
            null,
            "STRATEGY_METADATA_UPDATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Strategy",
            saved.getExternalUuid().toString(),
            "Updated metadata for strategy '" + saved.getSlug() + "'",
            beforeState,
            Map.of(
                "name", saved.getName(),
                "description", saved.getDescription() == null ? "" : saved.getDescription()
            ),
            sourceIp,
            correlationId
        );
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved));
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyResponse archiveStrategy(
        UUID strategyUuid,
        String reason,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        // Canonical lock order: strategies -> strategy_versions
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceOwner(strategy, actorUserId);

        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException(
                "STRATEGY_ALREADY_ARCHIVED",
                "Strategy is already archived and cannot be modified or reactivated."
            );
        }

        List<StrategyVersionEntity> versions =
            strategyVersionRepository.findAllByStrategyIdForUpdateOrderByVersionNumberDesc(strategy.getId());
        for (StrategyVersionEntity v : versions) {
            if (v.getLifecycleState() == StrategyLifecycleState.LIVE_ACTIVE) {
                throw new BusinessRuleViolationException(
                    "LIVE_VERSION_MUST_BE_PAUSED",
                    "Pause active live version " + v.getVersionSemver() + " before archiving the strategy."
                );
            }
        }

        Instant now = utcClock.instant();
        String safeCorrelationId = StrategyMapper.resolveCorrelationId(correlationId);
        int retiredVersionCount = 0;

        for (StrategyVersionEntity version : versions) {
            if (version.getLifecycleState() != StrategyLifecycleState.RETIRED) {
                String fromState = version.getLifecycleState().name();
                if (!Boolean.TRUE.equals(version.getIsImmutable())) {
                    version.setIsImmutable(Boolean.TRUE);
                    version.setLockedAtUtc(now);
                }
                version.setLifecycleState(StrategyLifecycleState.RETIRED);
                strategyVersionRepository.saveAndFlush(version);

                StrategyLifecycleEventEntity event = new StrategyLifecycleEventEntity();
                event.setExternalUuid(UuidV7Generator.generate());
                event.setStrategyVersion(version);
                event.setActorUser(strategy.getOwnerUser());
                event.setFromState(fromState);
                event.setToState(StrategyLifecycleState.RETIRED.name());
                event.setReason(reason.trim());
                event.setCorrelationId(safeCorrelationId);
                event.setOccurredAtUtc(now);
                lifecycleEventRepository.save(event);
                retiredVersionCount++;
            }
        }

        strategy.setArchivedAtUtc(now);
        StrategyEntity saved = strategyRepository.saveAndFlush(strategy);

        securityAuditService.recordSecurityAndAudit(
            saved.getOwnerUser(),
            AuditActorType.USER,
            null,
            "STRATEGY_RETIRED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "Strategy",
            saved.getExternalUuid().toString(),
            "Archived strategy '" + saved.getSlug() + "' and retired " + retiredVersionCount + " version(s)",
            Map.of("archived", false),
            Map.of("archived", true, "retiredVersions", retiredVersionCount, "reason", reason.trim()),
            sourceIp,
            safeCorrelationId
        );
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved));
    }

    private static String resolveAndValidateSlug(String rawSlug, String fallbackName) {
        String candidate = (rawSlug != null && !rawSlug.isBlank())
            ? rawSlug.trim().toLowerCase(Locale.ROOT)
            : fallbackName.toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("^-+|-+$", "");
        if (candidate.length() < 2 || candidate.length() > 80 || !VALID_SLUG.matcher(candidate).matches()) {
            throw new BusinessRuleViolationException(
                "INVALID_STRATEGY_SLUG",
                "Strategy slug must be 2..80 lowercase alphanumeric/hyphen characters."
            );
        }
        return candidate;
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
