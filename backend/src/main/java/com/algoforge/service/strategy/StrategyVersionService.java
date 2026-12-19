package com.algoforge.service.strategy;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyParameterEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.repository.StrategyLifecycleEventRepository;
import com.algoforge.repository.StrategyParameterRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.strategy.StrategyParameterValidator.ValidatedParameter;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyVersionRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyLifecycleEventResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyVersionResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.UpsertStrategyParametersRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.VersionHashVerificationResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Immutable strategy versioning and version-scoped parameter management service.
 * Enforces canonical locking ({@code strategies -> strategy_versions}), version uniqueness,
 * atomic rollback on parameter/spec failures, and V11 trigger alignment.
 */
@Service
public class StrategyVersionService {

    private static final int MAX_PAGE_SIZE = 100;

    private final StrategyRepository strategyRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyParameterRepository strategyParameterRepository;
    private final StrategyLifecycleEventRepository lifecycleEventRepository;
    private final UserRepository userRepository;
    private final StrategyParameterValidator parameterValidator;
    private final SecurityAuditService securityAuditService;
    private final TransactionTemplate readOnlyTxTemplate;
    private final Clock utcClock;

    public StrategyVersionService(
        StrategyRepository strategyRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyParameterRepository strategyParameterRepository,
        StrategyLifecycleEventRepository lifecycleEventRepository,
        UserRepository userRepository,
        StrategyParameterValidator parameterValidator,
        SecurityAuditService securityAuditService,
        PlatformTransactionManager transactionManager,
        Clock utcClock
    ) {
        this.strategyRepository = strategyRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.strategyParameterRepository = strategyParameterRepository;
        this.lifecycleEventRepository = lifecycleEventRepository;
        this.userRepository = userRepository;
        this.parameterValidator = parameterValidator;
        this.securityAuditService = securityAuditService;
        this.readOnlyTxTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTxTemplate.setReadOnly(true);
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyVersionResponse createVersion(
        UUID strategyUuid,
        CreateStrategyVersionRequest request,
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
                "STRATEGY_ARCHIVED",
                "Cannot create new versions for an archived strategy."
            );
        }

        UserEntity creator = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));

        List<StrategyVersionEntity> existingVersions =
            strategyVersionRepository.findAllByStrategyIdForUpdateOrderByVersionNumberDesc(strategy.getId());
        int nextVersionNumber = existingVersions.isEmpty() ? 1 : existingVersions.get(0).getVersionNumber() + 1;

        String semver = (request.versionSemver() == null || request.versionSemver().isBlank())
            ? nextVersionNumber + ".0.0"
            : request.versionSemver().trim();

        if (strategyVersionRepository.findByStrategy_IdAndVersionSemver(strategy.getId(), semver).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_STRATEGY_SEMVER",
                "Strategy already has version '" + semver + "'."
            );
        }

        StrategyVersionEntity parentVersion = resolveParentVersion(strategy.getId(), request.parentVersionUuid());

        String canonicalDsl = parameterValidator.canonicalizeDslSpec(request.dslSpecJson());
        List<ValidatedParameter> validatedParams = parameterValidator.validateParameters(request.parameters());
        String specSha256 = parameterValidator.computeSpecSha256(canonicalDsl, validatedParams);

        if (strategyVersionRepository.findByStrategy_IdAndSpecSha256(strategy.getId(), specSha256).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_STRATEGY_SPEC",
                "An identical strategy specification and parameter set already exists for this strategy."
            );
        }

        Instant now = utcClock.instant();
        String changeSummary = request.changeSummary() == null ? null : request.changeSummary().trim();
        boolean lockOnCreate = !Boolean.FALSE.equals(request.immutable());

        // Insert initially unlocked in DEVELOPMENT so V11 parameter INSERT triggers permit child records cleanly.
        StrategyVersionEntity version = new StrategyVersionEntity();
        version.setExternalUuid(UuidV7Generator.generate());
        version.setStrategy(strategy);
        version.setParentVersion(parentVersion);
        version.setCreatedBy(creator);
        version.setVersionSemver(semver);
        version.setVersionNumber(nextVersionNumber);
        version.setSpecSha256(specSha256);
        version.setDslSpecJson(canonicalDsl);
        version.setLifecycleState(StrategyLifecycleState.DEVELOPMENT);
        version.setIsImmutable(Boolean.FALSE);
        version.setLockedAtUtc(null);
        version.setChangeSummary(changeSummary);
        StrategyVersionEntity persistedVersion = strategyVersionRepository.saveAndFlush(version);

        List<StrategyParameterEntity> savedParams = persistParameters(persistedVersion, validatedParams);

        if (lockOnCreate) {
            persistedVersion.setIsImmutable(Boolean.TRUE);
            persistedVersion.setLockedAtUtc(now);
            persistedVersion = strategyVersionRepository.saveAndFlush(persistedVersion);
        }

        strategy.setCurrentVersion(persistedVersion);
        strategyRepository.saveAndFlush(strategy);

        String safeCorrelationId = StrategyMapper.resolveCorrelationId(correlationId);
        StrategyLifecycleEventEntity initEvent = new StrategyLifecycleEventEntity();
        initEvent.setExternalUuid(UuidV7Generator.generate());
        initEvent.setStrategyVersion(persistedVersion);
        initEvent.setActorUser(creator);
        initEvent.setFromState(null);
        initEvent.setToState(StrategyLifecycleState.DEVELOPMENT.name());
        initEvent.setReason(changeSummary == null || changeSummary.isBlank()
            ? "Initial version creation"
            : changeSummary);
        initEvent.setCorrelationId(safeCorrelationId);
        initEvent.setOccurredAtUtc(now);
        lifecycleEventRepository.saveAndFlush(initEvent);

        securityAuditService.recordSecurityAndAudit(
            creator,
            AuditActorType.USER,
            null,
            "STRATEGY_VERSION_CREATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            persistedVersion.getExternalUuid().toString(),
            "Created strategy version " + semver + " (#" + nextVersionNumber + ", immutable=" + lockOnCreate + ")",
            null,
            Map.of(
                "strategyUuid", strategy.getExternalUuid().toString(),
                "versionNumber", nextVersionNumber,
                "versionSemver", semver,
                "specSha256", specSha256,
                "immutable", lockOnCreate,
                "parameterCount", savedParams.size()
            ),
            sourceIp,
            safeCorrelationId
        );

        if (!savedParams.isEmpty()) {
            securityAuditService.recordSecurityAndAudit(
                creator,
                AuditActorType.USER,
                null,
                "STRATEGY_PARAMETERS_SAVED",
                SecurityEventSeverity.INFO,
                SecurityEventOutcome.SUCCESS,
                "StrategyVersion",
                persistedVersion.getExternalUuid().toString(),
                "Saved " + savedParams.size() + " parameter(s) for version " + semver,
                null,
                Map.of(
                    "parameterKeys", savedParams.stream().map(StrategyParameterEntity::getParamKey).toList()
                ),
                sourceIp,
                safeCorrelationId
            );
        }

        return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(persistedVersion), savedParams);
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyVersionResponse lockVersion(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceOwner(strategy, actorUserId);

        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException("STRATEGY_ARCHIVED", "Archived strategy cannot be modified.");
        }

        StrategyVersionEntity version = lockVersionForStrategy(strategy.getId(), versionUuid);
        if (Boolean.TRUE.equals(version.getIsImmutable())
            || version.getLifecycleState() != StrategyLifecycleState.DEVELOPMENT) {
            throw new BusinessRuleViolationException(
                "STRATEGY_VERSION_IMMUTABLE",
                "Strategy version " + version.getVersionSemver() + " is already immutable."
            );
        }

        Instant now = utcClock.instant();
        version.setIsImmutable(Boolean.TRUE);
        version.setLockedAtUtc(now);
        StrategyVersionEntity saved = strategyVersionRepository.saveAndFlush(version);
        List<StrategyParameterEntity> params =
            strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(saved.getId());

        securityAuditService.recordSecurityAndAudit(
            strategy.getOwnerUser(),
            AuditActorType.USER,
            null,
            "STRATEGY_VERSION_LOCKED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            saved.getExternalUuid().toString(),
            "Locked strategy version " + saved.getVersionSemver() + " as immutable",
            Map.of("immutable", false),
            Map.of("immutable", true, "lockedAtUtc", now.toString()),
            sourceIp,
            correlationId
        );
        return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(saved), params);
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public StrategyVersionResponse replaceDraftParameters(
        UUID strategyUuid,
        UUID versionUuid,
        UpsertStrategyParametersRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceOwner(strategy, actorUserId);

        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException("STRATEGY_ARCHIVED", "Archived strategy cannot be modified.");
        }

        StrategyVersionEntity version = lockVersionForStrategy(strategy.getId(), versionUuid);
        if (Boolean.TRUE.equals(version.getIsImmutable())
            || version.getLifecycleState() != StrategyLifecycleState.DEVELOPMENT) {
            throw new BusinessRuleViolationException(
                "STRATEGY_VERSION_IMMUTABLE",
                "Cannot modify parameters on an immutable strategy version; create a new version instead."
            );
        }

        List<ValidatedParameter> validatedParams = parameterValidator.validateParameters(request.parameters());
        String newSha256 = parameterValidator.computeSpecSha256(version.getDslSpecJson(), validatedParams);

        strategyVersionRepository.findByStrategy_IdAndSpecSha256(strategy.getId(), newSha256)
            .filter(other -> !other.getId().equals(version.getId()))
            .ifPresent(other -> {
                throw new DuplicateResourceException(
                    "DUPLICATE_STRATEGY_SPEC",
                    "Updated parameters match existing version " + other.getVersionSemver() + "."
                );
            });

        List<StrategyParameterEntity> existingParams =
            strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(version.getId());
        List<String> oldKeys = existingParams.stream().map(StrategyParameterEntity::getParamKey).toList();
        if (!existingParams.isEmpty()) {
            strategyParameterRepository.deleteAllInBatch(existingParams);
            strategyParameterRepository.flush();
        }

        List<StrategyParameterEntity> savedParams = persistParameters(version, validatedParams);
        version.setSpecSha256(newSha256);
        StrategyVersionEntity savedVersion = strategyVersionRepository.saveAndFlush(version);

        securityAuditService.recordSecurityAndAudit(
            strategy.getOwnerUser(),
            AuditActorType.USER,
            null,
            "STRATEGY_PARAMETERS_SAVED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            savedVersion.getExternalUuid().toString(),
            "Replaced parameters on draft version " + savedVersion.getVersionSemver(),
            Map.of("parameterKeys", oldKeys),
            Map.of("parameterKeys", savedParams.stream().map(StrategyParameterEntity::getParamKey).toList()),
            sourceIp,
            correlationId
        );
        return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(savedVersion), savedParams);
    }

    /**
     * Recomputes canonical SHA-256 over persisted DSL JSON and sorted parameters, writes an audit event,
     * and fails closed with {@code STRATEGY_HASH_MISMATCH} if tampering or drift is detected.
     */
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public VersionHashVerificationResponse verifyVersionHash(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead,
        String sourceIp,
        String correlationId
    ) {
        String safeCorr = StrategyMapper.resolveCorrelationId(correlationId);
        Instant nowUtc = utcClock.instant();
        HashVerificationSnapshot snapshot = readOnlyTxTemplate.execute(status -> {
            StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
            StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);

            StrategyVersionEntity version = strategyVersionRepository
                .findByStrategy_IdAndExternalUuid(strategy.getId(), versionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
            List<StrategyParameterEntity> params =
                strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(version.getId());
            String recomputed = parameterValidator.recomputeSpecSha256FromPersisted(version.getDslSpecJson(), params);
            String stored = version.getSpecSha256() == null ? "" : version.getSpecSha256().trim();
            boolean match = !stored.isBlank() && stored.equalsIgnoreCase(recomputed);
            UserEntity actor = actorUserId == null
                ? strategy.getOwnerUser()
                : userRepository.findById(actorUserId).orElse(strategy.getOwnerUser());
            return new HashVerificationSnapshot(
                strategy.getExternalUuid().toString(),
                version.getExternalUuid().toString(),
                version.getVersionSemver(),
                Boolean.TRUE.equals(version.getIsImmutable()),
                stored,
                recomputed,
                match,
                actor
            );
        });

        securityAuditService.recordSecurityAndAudit(
            snapshot.actor(),
            AuditActorType.USER,
            null,
            "STRATEGY_VERSION_HASH_VERIFIED",
            snapshot.match() ? SecurityEventSeverity.INFO : SecurityEventSeverity.CRITICAL,
            snapshot.match() ? SecurityEventOutcome.SUCCESS : SecurityEventOutcome.FAILURE,
            "StrategyVersion",
            snapshot.versionUuid(),
            snapshot.match()
                ? "Verified SHA-256 integrity for version " + snapshot.versionSemver()
                : "SHA-256 integrity mismatch detected for version " + snapshot.versionSemver(),
            null,
            Map.of(
                "strategyUuid", snapshot.strategyUuid(),
                "versionUuid", snapshot.versionUuid(),
                "storedSpecSha256", snapshot.storedSha256(),
                "recomputedSpecSha256", snapshot.recomputedSha256(),
                "hashVerified", snapshot.match()
            ),
            sourceIp,
            safeCorr
        );

        if (!snapshot.match()) {
            throw new BusinessRuleViolationException(
                "STRATEGY_HASH_MISMATCH",
                "Strategy version SHA-256 verification failed: persisted spec or parameters do not match stored hash."
            );
        }

        return new VersionHashVerificationResponse(
            snapshot.strategyUuid(),
            snapshot.versionUuid(),
            snapshot.versionSemver(),
            true,
            snapshot.storedSha256(),
            snapshot.recomputedSha256(),
            snapshot.immutable(),
            nowUtc
        );
    }

    private record HashVerificationSnapshot(
        String strategyUuid,
        String versionUuid,
        String versionSemver,
        boolean immutable,
        String storedSha256,
        String recomputedSha256,
        boolean match,
        UserEntity actor
    ) {
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public StrategyVersionResponse getVersion(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);

        StrategyVersionEntity version = strategyVersionRepository
            .findByStrategy_IdAndExternalUuid(strategy.getId(), versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        List<StrategyParameterEntity> params =
            strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(version.getId());
        return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(version), params);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyVersionResponse> listVersions(
        UUID strategyUuid,
        StrategyLifecycleState stateFilter,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);

        Pageable bounded = clampPageable(pageable);
        Page<StrategyVersionEntity> page = stateFilter == null
            ? strategyVersionRepository.findByStrategy_IdOrderByVersionNumberDescIdDesc(strategy.getId(), bounded)
            : strategyVersionRepository.findByLifecycleStateAndStrategy_IdOrderByVersionNumberDescIdDesc(
                stateFilter, strategy.getId(), bounded);

        return PagedData.fromPage(page, version -> {
            List<StrategyParameterEntity> params =
                strategyParameterRepository.findByStrategyVersion_IdOrderByParamKeyAscIdAsc(version.getId());
            return StrategyMapper.toVersionResponse(StrategyMapper.initializeVersion(version), params);
        });
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public List<StrategyParameterResponse> listParameters(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        return getVersion(strategyUuid, versionUuid, actorUserId, canAuditRead).parameters();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyLifecycleEventResponse> listVersionLifecycleEvents(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);

        StrategyVersionEntity version = strategyVersionRepository
            .findByStrategy_IdAndExternalUuid(strategy.getId(), versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        Page<StrategyLifecycleEventEntity> page = lifecycleEventRepository
            .findByStrategyVersion_IdOrderByOccurredAtUtcDescIdDesc(version.getId(), clampPageable(pageable));
        return PagedData.fromPage(
            page,
            e -> StrategyMapper.toLifecycleEventResponse(StrategyMapper.initializeLifecycleEvent(e))
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyLifecycleEventResponse> listStrategyLifecycleEvents(
        UUID strategyUuid,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);

        Page<StrategyLifecycleEventEntity> page = lifecycleEventRepository
            .findByStrategyVersion_Strategy_IdOrderByOccurredAtUtcDescIdDesc(strategy.getId(), clampPageable(pageable));
        return PagedData.fromPage(
            page,
            e -> StrategyMapper.toLifecycleEventResponse(StrategyMapper.initializeLifecycleEvent(e))
        );
    }

    private StrategyVersionEntity resolveParentVersion(Long strategyId, String rawParentUuid) {
        if (rawParentUuid == null || rawParentUuid.isBlank()) {
            return null;
        }
        UUID parentUuid;
        try {
            parentUuid = UUID.fromString(rawParentUuid.trim());
        } catch (IllegalArgumentException ex) {
            throw new BusinessRuleViolationException("INVALID_UUID", "parentVersionUuid must be a valid UUID.");
        }
        return strategyVersionRepository.findByStrategy_IdAndExternalUuid(strategyId, parentUuid)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "INVALID_PARENT_VERSION",
                "Referenced parent version does not belong to this strategy."
            ));
    }

    private StrategyVersionEntity lockVersionForStrategy(Long strategyId, UUID versionUuid) {
        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuidForUpdate(versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        if (!version.getStrategy().getId().equals(strategyId)) {
            throw new ResourceNotFoundException("Strategy version does not belong to the requested strategy.");
        }
        return version;
    }

    private List<StrategyParameterEntity> persistParameters(
        StrategyVersionEntity version,
        List<ValidatedParameter> validatedParams
    ) {
        if (validatedParams.isEmpty()) {
            return List.of();
        }
        List<StrategyParameterEntity> entities = new ArrayList<>(validatedParams.size());
        for (ValidatedParameter item : validatedParams) {
            StrategyParameterEntity entity = new StrategyParameterEntity();
            entity.setStrategyVersion(version);
            entity.setParamKey(item.paramKey());
            entity.setParamLabel(item.paramLabel());
            entity.setParamType(item.paramType());
            entity.setParamValue(item.paramValue());
            entities.add(entity);
        }
        List<StrategyParameterEntity> saved = strategyParameterRepository.saveAll(entities);
        strategyParameterRepository.flush();
        return saved;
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
