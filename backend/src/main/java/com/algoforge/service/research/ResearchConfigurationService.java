package com.algoforge.service.research;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyIndicatorEntity;
import com.algoforge.entity.StrategyTimeframeEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.StrategyIndicatorRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyTimeframeRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.research.dto.ResearchDtos.ConfigureStrategyIndicatorRequest;
import com.algoforge.service.research.dto.ResearchDtos.ConfigureStrategyTimeframeRequest;
import com.algoforge.service.research.dto.ResearchDtos.StrategyIndicatorResponse;
import com.algoforge.service.research.dto.ResearchDtos.StrategyTimeframeResponse;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages strategy-version-scoped timeframes ({@code strategy_timeframes}) and indicator
 * configurations ({@code strategy_indicators}) strictly within unlocked {@code DEVELOPMENT}
 * versions prior to immutability locking (V11 triggers) or completed research dependencies.
 */
@Service
public class ResearchConfigurationService {

    private final StrategyRepository strategyRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final StrategyTimeframeRepository strategyTimeframeRepository;
    private final StrategyIndicatorRepository strategyIndicatorRepository;
    private final ResearchExperimentRepository researchExperimentRepository;
    private final ResearchFeatureConfigValidator configValidator;
    private final SecurityAuditService securityAuditService;

    public ResearchConfigurationService(
        StrategyRepository strategyRepository,
        StrategyVersionRepository strategyVersionRepository,
        StrategyTimeframeRepository strategyTimeframeRepository,
        StrategyIndicatorRepository strategyIndicatorRepository,
        ResearchExperimentRepository researchExperimentRepository,
        ResearchFeatureConfigValidator configValidator,
        SecurityAuditService securityAuditService
    ) {
        this.strategyRepository = strategyRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.strategyTimeframeRepository = strategyTimeframeRepository;
        this.strategyIndicatorRepository = strategyIndicatorRepository;
        this.researchExperimentRepository = researchExperimentRepository;
        this.configValidator = configValidator;
        this.securityAuditService = securityAuditService;
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('RESEARCH_EXECUTE','STRATEGY_WRITE')")
    public StrategyTimeframeResponse configureTimeframe(
        UUID strategyUuid,
        UUID versionUuid,
        ConfigureStrategyTimeframeRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        ResearchMapper.enforceOwner(
            strategy.getOwnerUser().getId(),
            actorUserId,
            "STRATEGY_OWNERSHIP_REQUIRED",
            "Only the strategy owner may configure timeframes on this version."
        );
        StrategyVersionEntity version = lockMutableDraftVersion(strategy, versionUuid);

        StrategyTimeframe tf = configValidator.parseTimeframe(request.timeframe());
        if (strategyTimeframeRepository.findByStrategyVersion_IdAndTimeframeAndTfRole(
            version.getId(), tf, request.tfRole()
        ).isPresent()) {
            throw new DuplicateResourceException(
                "DUPLICATE_STRATEGY_TIMEFRAME",
                "Timeframe " + tf.getCode() + " with role " + request.tfRole() + " already exists on this version."
            );
        }

        StrategyTimeframeEntity entity = new StrategyTimeframeEntity();
        entity.setStrategyVersion(version);
        entity.setTimeframe(tf);
        entity.setTfRole(request.tfRole());
        entity.setLookbackBars(request.lookbackBars());
        StrategyTimeframeEntity saved = strategyTimeframeRepository.saveAndFlush(entity);

        securityAuditService.recordSecurityAndAudit(
            strategy.getOwnerUser(),
            AuditActorType.USER,
            null,
            "RESEARCH_TIMEFRAME_CONFIGURED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            version.getExternalUuid().toString(),
            "Configured timeframe " + tf.getCode() + " (" + request.tfRole() + ") on version " + version.getVersionSemver(),
            null,
            Map.of("timeframe", tf.getCode(), "tfRole", request.tfRole().name(), "lookbackBars", request.lookbackBars()),
            sourceIp,
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toTimeframeResponse(saved);
    }

    @Transactional
    @PreAuthorize("hasAnyAuthority('RESEARCH_EXECUTE','STRATEGY_WRITE')")
    public StrategyIndicatorResponse configureIndicator(
        UUID strategyUuid,
        UUID versionUuid,
        ConfigureStrategyIndicatorRequest request,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuidForUpdate(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        ResearchMapper.enforceOwner(
            strategy.getOwnerUser().getId(),
            actorUserId,
            "STRATEGY_OWNERSHIP_REQUIRED",
            "Only the strategy owner may configure indicators on this version."
        );
        StrategyVersionEntity version = lockMutableDraftVersion(strategy, versionUuid);

        StrategyTimeframe tf = configValidator.parseTimeframe(request.timeframe());
        StrategyTimeframeEntity tfEntity = strategyTimeframeRepository
            .findByStrategyVersion_IdAndTimeframeAndTfRole(version.getId(), tf, request.tfRole())
            .orElseThrow(() -> new BusinessRuleViolationException(
                "TIMEFRAME_NOT_CONFIGURED",
                "Configure timeframe " + tf.getCode() + " (" + request.tfRole()
                    + ") on this strategy version before attaching indicators."
            ));

        String alias = request.indicatorAlias().trim();
        if (strategyIndicatorRepository.existsByStrategyVersion_IdAndIndicatorAlias(version.getId(), alias)) {
            throw new DuplicateResourceException(
                "DUPLICATE_INDICATOR_ALIAS",
                "Indicator alias '" + alias + "' already exists on version " + version.getVersionSemver() + "."
            );
        }

        String indicatorCode = request.indicatorCode().trim().toUpperCase(Locale.ROOT);
        String canonicalParamsJson = configValidator.canonicalizeIndicatorParams(request.parameters());

        StrategyIndicatorEntity indicator = new StrategyIndicatorEntity();
        indicator.setStrategyVersion(version);
        indicator.setStrategyTimeframe(tfEntity);
        indicator.setIndicatorAlias(alias);
        indicator.setIndicatorCode(indicatorCode);
        indicator.setParamsJson(canonicalParamsJson);
        StrategyIndicatorEntity saved = strategyIndicatorRepository.saveAndFlush(indicator);

        securityAuditService.recordSecurityAndAudit(
            strategy.getOwnerUser(),
            AuditActorType.USER,
            null,
            "RESEARCH_INDICATOR_CONFIGURED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "StrategyVersion",
            version.getExternalUuid().toString(),
            "Configured indicator '" + alias + "' (" + indicatorCode + ") on version " + version.getVersionSemver(),
            null,
            Map.of(
                "indicatorAlias", alias,
                "indicatorCode", indicatorCode,
                "timeframe", tf.getCode(),
                "tfRole", request.tfRole().name(),
                "paramsSha256", configValidator.sha256Hex(canonicalParamsJson)
            ),
            sourceIp,
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toIndicatorResponse(ResearchMapper.initializeIndicator(saved));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public List<StrategyTimeframeResponse> listTimeframes(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        StrategyVersionEntity version = resolveReadableVersion(strategyUuid, versionUuid, actorUserId, canAuditRead);
        return strategyTimeframeRepository
            .findByStrategyVersion_IdOrderByTimeframeAscTfRoleAscIdAsc(version.getId())
            .stream()
            .map(ResearchMapper::toTimeframeResponse)
            .toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('RESEARCH_READ')")
    public List<StrategyIndicatorResponse> listIndicators(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        StrategyVersionEntity version = resolveReadableVersion(strategyUuid, versionUuid, actorUserId, canAuditRead);
        return strategyIndicatorRepository
            .findByStrategyVersion_IdOrderByIndicatorAliasAscIdAsc(version.getId())
            .stream()
            .map(i -> ResearchMapper.toIndicatorResponse(ResearchMapper.initializeIndicator(i)))
            .toList();
    }

    private StrategyVersionEntity lockMutableDraftVersion(StrategyEntity strategy, UUID versionUuid) {
        if (strategy.getArchivedAtUtc() != null) {
            throw new BusinessRuleViolationException("STRATEGY_ARCHIVED", "Archived strategy cannot be modified.");
        }
        StrategyVersionEntity version = strategyVersionRepository.findByExternalUuidForUpdate(versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
        if (!version.getStrategy().getId().equals(strategy.getId())) {
            throw new ResourceNotFoundException("Strategy version does not belong to the requested strategy.");
        }
        if (Boolean.TRUE.equals(version.getIsImmutable())
            || version.getLifecycleState() != StrategyLifecycleState.DEVELOPMENT) {
            throw new BusinessRuleViolationException(
                "STRATEGY_VERSION_IMMUTABLE",
                "Cannot modify timeframes or indicators on an immutable strategy version."
            );
        }
        if (researchExperimentRepository.existsByStrategyVersion_IdAndStatus(version.getId(), AsyncJobStatus.COMPLETED)) {
            throw new BusinessRuleViolationException(
                "CONFIGURATION_REFERENCED_BY_COMPLETED_RUN",
                "Cannot modify strategy version configuration referenced by completed research experiments."
            );
        }
        return version;
    }

    private StrategyVersionEntity resolveReadableVersion(
        UUID strategyUuid,
        UUID versionUuid,
        Long actorUserId,
        boolean canAuditRead
    ) {
        StrategyEntity strategy = strategyRepository.findByExternalUuid(strategyUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy was not found."));
        ResearchMapper.enforceReadable(
            strategy.getOwnerUser().getId(),
            actorUserId,
            canAuditRead,
            "You do not have permission to view this strategy's indicator configuration."
        );
        return strategyVersionRepository.findByStrategy_IdAndExternalUuid(strategy.getId(), versionUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
    }
}
