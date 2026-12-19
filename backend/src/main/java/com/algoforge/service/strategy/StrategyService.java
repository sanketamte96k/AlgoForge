package com.algoforge.service.strategy;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ExternalStrategyMetadataEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ExternalSourceFormat;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyCategory;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyOrigin;
import com.algoforge.enums.StrategyVerificationStatus;
import com.algoforge.repository.ExternalStrategyMetadataRepository;
import com.algoforge.repository.StrategyLifecycleEventRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.strategy.NativeStrategyIdentityCatalog.NativeStrategyIdentity;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.ExternalStrategyMetadataInput;
import com.algoforge.service.strategy.dto.StrategyDtos.NativeStrategyIdentityResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.UpdateStrategyMetadataRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Strategy registry metadata CRUD, native logical identity bootstrap, quarantined external
 * candidate registration, filtered search, and retirement/archive lifecycle service enforcing
 * ownership, uniqueness per owner, bounded pagination, UUIDv7 external IDs, and audit logging.
 */
@Service
public class StrategyService {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern VALID_SLUG = Pattern.compile("^[a-z0-9]+(?:-[a-z0-9]+)*$");
    private static final Pattern VALID_SYMBOL = Pattern.compile("^[A-Z0-9._-]{2,24}$");

    private final StrategyRepository strategyRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyLifecycleEventRepository lifecycleEventRepository;
    private final ExternalStrategyMetadataRepository externalMetadataRepository;
    private final UserRepository userRepository;
    private final SecurityAuditService securityAuditService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public StrategyService(
        StrategyRepository strategyRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyLifecycleEventRepository lifecycleEventRepository,
        ExternalStrategyMetadataRepository externalMetadataRepository,
        UserRepository userRepository,
        SecurityAuditService securityAuditService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.strategyRepository = strategyRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.lifecycleEventRepository = lifecycleEventRepository;
        this.externalMetadataRepository = externalMetadataRepository;
        this.userRepository = userRepository;
        this.securityAuditService = securityAuditService;
        this.objectMapper = objectMapper;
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

        StrategyOrigin origin = request.strategyOrigin() != null ? request.strategyOrigin() : StrategyOrigin.NATIVE;
        StrategyCategory category = request.strategyCategory() != null
            ? request.strategyCategory()
            : StrategyCategory.CUSTOM;

        if (origin == StrategyOrigin.EXTERNAL_IMPORT && request.externalMetadata() == null) {
            throw new BusinessRuleViolationException(
                "EXTERNAL_METADATA_REQUIRED",
                "External strategy registration requires provider, repository/URL, version, and provenance metadata."
            );
        }
        if (origin == StrategyOrigin.NATIVE && request.externalMetadata() != null) {
            throw new BusinessRuleViolationException(
                "EXTERNAL_METADATA_NOT_ALLOWED_FOR_NATIVE",
                "Native strategies must not include external provider metadata."
            );
        }

        if (strategyRepository.existsByOwnerUser_IdAndSlug(owner.getId(), slug)) {
            throw new DuplicateResourceException(
                "STRATEGY_SLUG_EXISTS",
                "You already own a strategy with slug '" + slug + "'."
            );
        }

        String proposedInstrumentsJson = serializeProposedInstruments(request.proposedInstruments());
        String safeCorr = StrategyMapper.resolveCorrelationId(correlationId);

        StrategyEntity entity = new StrategyEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setOwnerUser(owner);
        entity.setSlug(slug);
        entity.setName(cleanName);
        entity.setDescription(cleanDesc);
        entity.setStrategyOrigin(origin);
        entity.setStrategyCategory(category);
        // Both new native and imported external strategies always initialize UNVERIFIED.
        entity.setVerificationStatus(StrategyVerificationStatus.UNVERIFIED);
        entity.setProposedInstrumentsJson(proposedInstrumentsJson);
        StrategyEntity saved = strategyRepository.saveAndFlush(entity);

        ExternalStrategyMetadataEntity savedExternal = null;
        if (origin == StrategyOrigin.EXTERNAL_IMPORT) {
            savedExternal = persistExternalMetadata(saved, request.externalMetadata(), utcClock.instant());
        }

        Map<String, Object> auditAfter = new LinkedHashMap<>();
        auditAfter.put("slug", saved.getSlug());
        auditAfter.put("name", saved.getName());
        auditAfter.put("strategyOrigin", origin.name());
        auditAfter.put("strategyCategory", category.name());
        auditAfter.put("verificationStatus", saved.getVerificationStatus().name());
        if (savedExternal != null) {
            auditAfter.put("providerName", savedExternal.getProviderName());
            auditAfter.put("claimTrustLabel", savedExternal.getClaimTrustLabel());
        }

        securityAuditService.recordSecurityAndAudit(
            owner,
            AuditActorType.USER,
            null,
            origin == StrategyOrigin.EXTERNAL_IMPORT ? "EXTERNAL_STRATEGY_REGISTERED" : "STRATEGY_CREATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "Strategy",
            saved.getExternalUuid().toString(),
            "Registered " + origin.name() + " strategy '" + saved.getSlug() + "' (" + category.name() + ")",
            null,
            auditAfter,
            sourceIp,
            safeCorr
        );
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved), savedExternal);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public List<NativeStrategyIdentityResponse> listNativeIdentities(Long actorUserId) {
        List<NativeStrategyIdentity> catalog = NativeStrategyIdentityCatalog.all();
        List<NativeStrategyIdentityResponse> result = new ArrayList<>(catalog.size());
        for (NativeStrategyIdentity item : catalog) {
            var existing = actorUserId == null
                ? java.util.Optional.<StrategyEntity>empty()
                : strategyRepository.findByOwnerUser_IdAndSlug(actorUserId, item.defaultSlug());
            result.add(new NativeStrategyIdentityResponse(
                item.category(),
                item.defaultSlug(),
                item.displayName(),
                item.description(),
                existing.isPresent(),
                existing.map(s -> s.getExternalUuid().toString()).orElse(null)
            ));
        }
        return List.copyOf(result);
    }

    @Transactional
    @PreAuthorize("hasAuthority('STRATEGY_WRITE')")
    public List<StrategyResponse> bootstrapNativeIdentities(
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        UserEntity owner = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        String safeCorr = StrategyMapper.resolveCorrelationId(correlationId);
        List<StrategyResponse> responses = new ArrayList<>(NativeStrategyIdentityCatalog.all().size());

        for (NativeStrategyIdentity item : NativeStrategyIdentityCatalog.all()) {
            StrategyEntity entity = strategyRepository.findByOwnerUser_IdAndSlug(owner.getId(), item.defaultSlug())
                .orElse(null);
            if (entity == null) {
                StrategyEntity created = new StrategyEntity();
                created.setExternalUuid(UuidV7Generator.generate());
                created.setOwnerUser(owner);
                created.setSlug(item.defaultSlug());
                created.setName(item.displayName());
                created.setDescription(item.description());
                created.setStrategyOrigin(StrategyOrigin.NATIVE);
                created.setStrategyCategory(item.category());
                created.setVerificationStatus(StrategyVerificationStatus.UNVERIFIED);
                entity = strategyRepository.saveAndFlush(created);

                securityAuditService.recordSecurityAndAudit(
                    owner,
                    AuditActorType.USER,
                    null,
                    "STRATEGY_CREATED",
                    SecurityEventSeverity.INFO,
                    SecurityEventOutcome.SUCCESS,
                    "Strategy",
                    entity.getExternalUuid().toString(),
                    "Registered native logical identity '" + entity.getSlug() + "' (" + item.category().name() + ")",
                    null,
                    Map.of(
                        "slug", entity.getSlug(),
                        "strategyOrigin", StrategyOrigin.NATIVE.name(),
                        "strategyCategory", item.category().name(),
                        "verificationStatus", StrategyVerificationStatus.UNVERIFIED.name()
                    ),
                    sourceIp,
                    safeCorr
                );
            }
            responses.add(StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(entity), null));
        }
        return List.copyOf(responses);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public StrategyResponse getStrategy(UUID strategyUuid, Long actorUserId, boolean canAuditRead) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        StrategyMapper.enforceReadable(strategy, actorUserId, canAuditRead);
        ExternalStrategyMetadataEntity ext = externalMetadataRepository.findByStrategy_Id(strategy.getId()).orElse(null);
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(strategy), ext);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyResponse> listStrategies(
        Long actorUserId,
        boolean canAuditRead,
        boolean includeArchived,
        Pageable pageable
    ) {
        return listStrategiesFiltered(
            actorUserId, canAuditRead, includeArchived, null, null, null, null, null, pageable
        );
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('STRATEGY_READ')")
    public PagedData<StrategyResponse> listStrategiesFiltered(
        Long actorUserId,
        boolean canAuditRead,
        boolean includeArchived,
        StrategyOrigin origin,
        StrategyCategory category,
        StrategyVerificationStatus verificationStatus,
        StrategyLifecycleState lifecycleState,
        String search,
        Pageable pageable
    ) {
        Pageable bounded = clampPageable(pageable);
        String searchPattern = (search == null || search.isBlank())
            ? null
            : "%" + search.trim().toLowerCase(Locale.ROOT) + "%";

        Page<StrategyEntity> page = strategyRepository.searchRegistry(
            actorUserId,
            canAuditRead,
            includeArchived,
            origin,
            category,
            verificationStatus,
            lifecycleState,
            searchPattern,
            bounded
        );

        List<Long> ids = page.getContent().stream().map(StrategyEntity::getId).toList();
        Map<Long, ExternalStrategyMetadataEntity> extByStrategyId = new LinkedHashMap<>();
        if (!ids.isEmpty()) {
            for (ExternalStrategyMetadataEntity ext : externalMetadataRepository.findByStrategy_IdIn(ids)) {
                extByStrategyId.put(ext.getStrategy().getId(), ext);
            }
        }

        return PagedData.fromPage(page, s -> StrategyMapper.toStrategyResponse(
            StrategyMapper.initializeStrategy(s),
            extByStrategyId.get(s.getId())
        ));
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

        Map<String, Object> beforeState = new LinkedHashMap<>();
        beforeState.put("name", strategy.getName());
        beforeState.put("description", strategy.getDescription() == null ? "" : strategy.getDescription());
        beforeState.put("strategyCategory", strategy.getStrategyCategory().name());

        strategy.setName(request.name().trim());
        strategy.setDescription(request.description() == null ? null : request.description().trim());
        if (request.strategyCategory() != null) {
            strategy.setStrategyCategory(request.strategyCategory());
        }
        if (request.proposedInstruments() != null) {
            strategy.setProposedInstrumentsJson(serializeProposedInstruments(request.proposedInstruments()));
        }
        StrategyEntity saved = strategyRepository.saveAndFlush(strategy);
        ExternalStrategyMetadataEntity ext = externalMetadataRepository.findByStrategy_Id(saved.getId()).orElse(null);

        Map<String, Object> afterState = new LinkedHashMap<>();
        afterState.put("name", saved.getName());
        afterState.put("description", saved.getDescription() == null ? "" : saved.getDescription());
        afterState.put("strategyCategory", saved.getStrategyCategory().name());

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
            afterState,
            sourceIp,
            StrategyMapper.resolveCorrelationId(correlationId)
        );
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved), ext);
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
        ExternalStrategyMetadataEntity ext = externalMetadataRepository.findByStrategy_Id(saved.getId()).orElse(null);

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
        return StrategyMapper.toStrategyResponse(StrategyMapper.initializeStrategy(saved), ext);
    }

    private ExternalStrategyMetadataEntity persistExternalMetadata(
        StrategyEntity strategy,
        ExternalStrategyMetadataInput input,
        Instant nowUtc
    ) {
        String claimedMetaJson = null;
        if (input.claimedMetadataJson() != null && !input.claimedMetadataJson().isBlank()) {
            try {
                claimedMetaJson = objectMapper.writeValueAsString(objectMapper.readTree(input.claimedMetadataJson()));
            } catch (JacksonException ex) {
                throw new BusinessRuleViolationException(
                    "INVALID_CLAIMED_METADATA_JSON",
                    "claimedMetadataJson must be valid JSON."
                );
            }
        }
        String rawCode = input.rawSourceCode();
        String rawSha256 = (rawCode == null || rawCode.isEmpty()) ? null : sha256Hex(rawCode);

        ExternalStrategyMetadataEntity ext = new ExternalStrategyMetadataEntity();
        ext.setExternalUuid(UuidV7Generator.generate());
        ext.setStrategy(strategy);
        ext.setProviderName(input.providerName().trim());
        ext.setSourceUrlOrRepo(input.sourceUrlOrRepo().trim());
        ext.setOriginalStrategyName(input.originalStrategyName().trim());
        ext.setOriginalVersion(input.originalVersion().trim());
        ext.setSourceProvenance(input.sourceProvenance().trim());
        ext.setRawSourceFormat(input.rawSourceFormat() != null ? input.rawSourceFormat() : ExternalSourceFormat.PSEUDOCODE);
        ext.setRawSourceCode(rawCode);
        ext.setRawSourceSha256(rawSha256);
        ext.setClaimedReturnPct(input.claimedReturnPct());
        ext.setClaimedProfitFactor(input.claimedProfitFactor());
        ext.setClaimedMaxDrawdownPct(input.claimedMaxDrawdownPct());
        ext.setClaimedWinRatePct(input.claimedWinRatePct());
        ext.setClaimedTimeframe(input.claimedTimeframe() == null ? null : input.claimedTimeframe().trim());
        ext.setClaimedNotes(input.claimedNotes() == null ? null : input.claimedNotes().trim());
        ext.setClaimedMetadataJson(claimedMetaJson);
        ext.setImportedAtUtc(nowUtc);
        return externalMetadataRepository.saveAndFlush(ext);
    }

    private String serializeProposedInstruments(List<String> rawInstruments) {
        if (rawInstruments == null || rawInstruments.isEmpty()) {
            return null;
        }
        Set<String> normalized = new LinkedHashSet<>();
        for (String item : rawInstruments) {
            if (item == null || item.isBlank()) {
                continue;
            }
            String sym = item.trim().toUpperCase(Locale.ROOT);
            if (!VALID_SYMBOL.matcher(sym).matches()) {
                throw new BusinessRuleViolationException(
                    "INVALID_INSTRUMENT_SYMBOL",
                    "Proposed instrument symbol '" + sym + "' has invalid format."
                );
            }
            normalized.add(sym);
        }
        if (normalized.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(List.copyOf(normalized));
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize proposed instruments JSON.", ex);
        }
    }

    private static String sha256Hex(String raw) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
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
