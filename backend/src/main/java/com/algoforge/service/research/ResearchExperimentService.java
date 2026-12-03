package com.algoforge.service.research;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.research.dto.ResearchDtos.CreateResearchExperimentRequest;
import com.algoforge.service.research.dto.ResearchDtos.ResearchExperimentResponse;
import com.algoforge.service.research.dto.ResearchDtos.UpdateResearchExperimentRequest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Research experiment &amp; queued run management service grounded strictly in V4
 * {@code research_experiments}. Enforces exact strategy-version provenance pinning,
 * immutable completed-run guards, bounded pagination, ownership, RBAC, and audit trails.
 */
@Service
public class ResearchExperimentService {

    private static final int MAX_PAGE_SIZE = 100;

    private final ResearchExperimentRepository experimentRepository;
    private final UserRepository userRepository;
    private final InstrumentRepository instrumentRepository;
    private final MarketDataSourceRepository marketDataSourceRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final ResearchFeatureConfigValidator configValidator;
    private final SecurityAuditService securityAuditService;

    public ResearchExperimentService(
        ResearchExperimentRepository experimentRepository,
        UserRepository userRepository,
        InstrumentRepository instrumentRepository,
        MarketDataSourceRepository marketDataSourceRepository,
        StrategyVersionRepository strategyVersionRepository,
        ResearchFeatureConfigValidator configValidator,
        SecurityAuditService securityAuditService
    ) {
        this.experimentRepository = experimentRepository;
        this.userRepository = userRepository;
        this.instrumentRepository = instrumentRepository;
        this.marketDataSourceRepository = marketDataSourceRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.configValidator = configValidator;
        this.securityAuditService = securityAuditService;
    }

    @Transactional
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchExperimentResponse createExperiment(
        CreateResearchExperimentRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        UserEntity owner = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Authenticated user account was not found."));
        validateDateWindow(request.dateFromUtc(), request.dateToUtc());

        StrategyTimeframe timeframe = configValidator.parseTimeframe(request.timeframe());
        String canonicalConfigJson = configValidator.canonicalizeFeatureConfig(request.featureConfig());

        InstrumentEntity instrument = instrumentRepository.findByExternalUuid(
            MappingSupport.parseUuid(request.instrumentUuid(), "instrumentUuid")
        ).orElseThrow(() -> new ResourceNotFoundException("Target instrument was not found."));
        if (!Boolean.TRUE.equals(instrument.getIsSupported())) {
            throw new BusinessRuleViolationException(
                "UNSUPPORTED_INSTRUMENT",
                "Instrument '" + instrument.getSymbol() + "' is not enabled for research."
            );
        }

        MarketDataSourceEntity mds = marketDataSourceRepository.findByExternalUuid(
            MappingSupport.parseUuid(request.marketDataSourceUuid(), "marketDataSourceUuid")
        ).orElseThrow(() -> new ResourceNotFoundException("Market data source was not found."));
        if (!Boolean.TRUE.equals(mds.getIsActive())) {
            throw new BusinessRuleViolationException(
                "INACTIVE_MARKET_DATA_SOURCE",
                "Market data source '" + mds.getSourceCode() + "' is not active."
            );
        }

        StrategyVersionEntity pinnedVersion = resolvePinnedStrategyVersion(request.strategyVersionUuid(), actorUserId);

        ResearchExperimentEntity exp = new ResearchExperimentEntity();
        exp.setExternalUuid(UuidV7Generator.generate());
        exp.setUser(owner);
        exp.setInstrument(instrument);
        exp.setMarketDataSource(mds);
        exp.setStrategyVersion(pinnedVersion);
        exp.setTitle(request.title().trim());
        exp.setTimeframe(timeframe.getCode());
        exp.setDateFromUtc(MappingSupport.preserveUtc(request.dateFromUtc()));
        exp.setDateToUtc(MappingSupport.preserveUtc(request.dateToUtc()));
        exp.setFeatureConfigJson(canonicalConfigJson);
        exp.setResultSummaryJson(null);
        exp.setStatus(AsyncJobStatus.QUEUED);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        String safeCorrelationId = ResearchMapper.resolveCorrelationId(correlationId);
        Map<String, Object> afterState = new LinkedHashMap<>();
        afterState.put("title", saved.getTitle());
        afterState.put("timeframe", saved.getTimeframe());
        afterState.put("status", saved.getStatus().name());
        afterState.put("featureConfigSha256", configValidator.sha256Hex(canonicalConfigJson));
        if (pinnedVersion != null) {
            afterState.put("strategyVersionUuid", pinnedVersion.getExternalUuid().toString());
            afterState.put("strategyVersionNumber", pinnedVersion.getVersionNumber());
        }

        securityAuditService.recordSecurityAndAudit(
            owner,
            AuditActorType.USER,
            null,
            "RESEARCH_EXPERIMENT_CREATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Created queued research experiment '" + saved.getTitle() + "'",
            null,
            afterState,
            sourceIp,
            safeCorrelationId
        );

        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public ResearchExperimentResponse getExperiment(
        UUID experimentUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        ResearchExperimentEntity exp = experimentRepository.findByExternalUuid(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));
        ResearchMapper.enforceReadable(
            exp.getUser().getId(),
            actorUserId,
            canAuditRead,
            "You do not have permission to inspect another user's research experiment."
        );
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(exp), configValidator);
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public PagedData<ResearchExperimentResponse> listExperiments(
        UUID strategyVersionUuid,
        AsyncJobStatus statusFilter,
        Long actorUserId,
        boolean canAuditRead,
        Pageable pageable
    ) {
        Pageable bounded = clampPageable(pageable);
        if (strategyVersionUuid != null) {
            StrategyVersionEntity version = strategyVersionRepository.findByExternalUuid(strategyVersionUuid)
                .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
            ResearchMapper.enforceReadable(
                version.getStrategy().getOwnerUser().getId(),
                actorUserId,
                canAuditRead,
                "You do not have permission to view experiments for another user's strategy version."
            );
            Page<ResearchExperimentEntity> page = experimentRepository
                .findByStrategyVersion_IdOrderByCreatedAtUtcDescIdDesc(version.getId(), bounded);
            return PagedData.fromPage(
                page,
                e -> ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(e), configValidator)
            );
        }

        Page<ResearchExperimentEntity> page;
        if (canAuditRead) {
            page = statusFilter == null
                ? experimentRepository.findAllByOrderByCreatedAtUtcDescIdDesc(bounded)
                : experimentRepository.findByStatusOrderByCreatedAtUtcDescIdDesc(statusFilter, bounded);
        } else {
            page = statusFilter == null
                ? experimentRepository.findByUser_IdOrderByCreatedAtUtcDescIdDesc(actorUserId, bounded)
                : experimentRepository.findByUser_IdAndStatusOrderByCreatedAtUtcDescIdDesc(actorUserId, statusFilter, bounded);
        }
        return PagedData.fromPage(
            page,
            e -> ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(e), configValidator)
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchExperimentResponse updateExperiment(
        UUID experimentUuid,
        UpdateResearchExperimentRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        ResearchExperimentEntity exp = experimentRepository.findByExternalUuidForUpdate(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));
        ResearchMapper.enforceOwner(
            exp.getUser().getId(),
            actorUserId,
            "RESEARCH_OWNERSHIP_REQUIRED",
            "Only the experiment owner may modify this research experiment."
        );

        if (exp.getStatus() != AsyncJobStatus.QUEUED) {
            throw new BusinessRuleViolationException(
                "RESEARCH_EXPERIMENT_IMMUTABLE",
                "Cannot modify research experiment in status " + exp.getStatus()
                    + "; configuration is frozen once execution starts or finishes."
            );
        }

        validateDateWindow(request.dateFromUtc(), request.dateToUtc());
        StrategyTimeframe timeframe = configValidator.parseTimeframe(request.timeframe());
        String canonicalConfigJson = configValidator.canonicalizeFeatureConfig(request.featureConfig());

        Map<String, Object> beforeState = Map.of(
            "title", exp.getTitle(),
            "timeframe", exp.getTimeframe(),
            "featureConfigSha256", configValidator.sha256Hex(exp.getFeatureConfigJson())
        );

        exp.setTitle(request.title().trim());
        exp.setTimeframe(timeframe.getCode());
        exp.setDateFromUtc(MappingSupport.preserveUtc(request.dateFromUtc()));
        exp.setDateToUtc(MappingSupport.preserveUtc(request.dateToUtc()));
        exp.setFeatureConfigJson(canonicalConfigJson);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        securityAuditService.recordSecurityAndAudit(
            saved.getUser(),
            AuditActorType.USER,
            null,
            "RESEARCH_EXPERIMENT_UPDATED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Updated queued research experiment metadata and configuration",
            beforeState,
            Map.of(
                "title", saved.getTitle(),
                "timeframe", saved.getTimeframe(),
                "featureConfigSha256", configValidator.sha256Hex(canonicalConfigJson)
            ),
            sourceIp,
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    @Transactional
    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchExperimentResponse cancelExperiment(
        UUID experimentUuid,
        String reason,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        ResearchExperimentEntity exp = experimentRepository.findByExternalUuidForUpdate(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));
        ResearchMapper.enforceOwner(
            exp.getUser().getId(),
            actorUserId,
            "RESEARCH_OWNERSHIP_REQUIRED",
            "Only the experiment owner may cancel this research experiment."
        );

        if (exp.getStatus() != AsyncJobStatus.QUEUED && exp.getStatus() != AsyncJobStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "INVALID_RESEARCH_STATE_TRANSITION",
                "Cannot cancel research experiment in terminal status " + exp.getStatus() + "."
            );
        }

        String previousStatus = exp.getStatus().name();
        exp.setStatus(AsyncJobStatus.FAILED);
        // Never fabricate completion metrics when cancelling a queued or active research experiment.
        exp.setResultSummaryJson(null);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        securityAuditService.recordSecurityAndAudit(
            saved.getUser(),
            AuditActorType.USER,
            null,
            "RESEARCH_EXPERIMENT_CANCELLED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Cancelled research experiment (mapped to FAILED per V4 status ENUM): " + reason.trim(),
            Map.of("status", previousStatus),
            Map.of("status", saved.getStatus().name(), "cancelled", true, "reason", reason.trim()),
            sourceIp,
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    @PreAuthorize("hasAuthority('RESEARCH_EXECUTE')")
    public ResearchExperimentResponse archiveExperiment(UUID experimentUuid) {
        throw new BusinessRuleViolationException(
            "EXPERIMENT_ARCHIVE_UNSUPPORTED",
            "V4 research_experiments schema does not define an archive timestamp or ARCHIVED status; experiments remain preserved for provenance."
        );
    }

    private StrategyVersionEntity resolvePinnedStrategyVersion(String rawVersionUuid, Long actorUserId) {
        if (rawVersionUuid == null || rawVersionUuid.isBlank()) {
            return null;
        }
        UUID versionUuid = MappingSupport.parseUuid(rawVersionUuid, "strategyVersionUuid");
        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuid(versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Referenced strategy version was not found."));
        ResearchMapper.enforceOwner(
            version.getStrategy().getOwnerUser().getId(),
            actorUserId,
            "STRATEGY_OWNERSHIP_REQUIRED",
            "You can only associate research experiments with strategy versions you own."
        );
        if (version.getStrategy().getArchivedAtUtc() != null
            || version.getLifecycleState() == StrategyLifecycleState.RETIRED) {
            throw new BusinessRuleViolationException(
                "STRATEGY_VERSION_RETIRED",
                "Cannot bind a new research experiment to an archived or retired strategy version."
            );
        }
        return version;
    }

    private static void validateDateWindow(Instant dateFromUtc, Instant dateToUtc) {
        if (dateFromUtc == null || dateToUtc == null || !dateToUtc.isAfter(dateFromUtc)) {
            throw new BusinessRuleViolationException(
                "INVALID_DATE_RANGE",
                "dateToUtc must be strictly after dateFromUtc."
            );
        }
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
