package com.algoforge.service.strategy;

import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyParameterEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyLifecycleEventResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyVersionResponse;
import java.util.List;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.slf4j.MDC;

/** Shared package helper mapping strategy entities to DTOs and enforcing ownership boundaries. */
final class StrategyMapper {

    private StrategyMapper() {
    }

    static StrategyEntity initializeStrategy(StrategyEntity entity) {
        Hibernate.initialize(entity.getOwnerUser());
        return entity;
    }

    static StrategyVersionEntity initializeVersion(StrategyVersionEntity version) {
        Hibernate.initialize(version.getStrategy());
        if (version.getStrategy() != null) {
            Hibernate.initialize(version.getStrategy().getOwnerUser());
        }
        Hibernate.initialize(version.getCreatedBy());
        if (version.getParentVersion() != null) {
            Hibernate.initialize(version.getParentVersion());
        }
        return version;
    }

    static StrategyLifecycleEventEntity initializeLifecycleEvent(StrategyLifecycleEventEntity event) {
        Hibernate.initialize(event.getStrategyVersion());
        if (event.getActorUser() != null) {
            Hibernate.initialize(event.getActorUser());
        }
        return event;
    }

    static void enforceOwner(StrategyEntity strategy, Long actorUserId) {
        if (!strategy.getOwnerUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "STRATEGY_OWNERSHIP_REQUIRED",
                "Only the strategy owner may modify this strategy."
            );
        }
    }

    static void enforceReadable(StrategyEntity strategy, Long actorUserId, boolean canAuditRead) {
        if (!canAuditRead && !strategy.getOwnerUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "STRATEGY_OWNERSHIP_REQUIRED",
                "You do not have permission to view another user's strategy."
            );
        }
    }

    static StrategyResponse toStrategyResponse(StrategyEntity entity) {
        var owner = MappingSupport.requireInitialized(entity.getOwnerUser(), "ownerUser");
        return new StrategyResponse(
            MappingSupport.toUuidString(entity.getExternalUuid()),
            MappingSupport.toUuidString(owner.getExternalUuid()),
            owner.getUsername(),
            entity.getSlug(),
            entity.getName(),
            entity.getDescription(),
            entity.getArchivedAtUtc() != null,
            MappingSupport.preserveUtc(entity.getArchivedAtUtc()),
            MappingSupport.preserveUtc(entity.getCreatedAtUtc()),
            MappingSupport.preserveUtc(entity.getUpdatedAtUtc())
        );
    }

    static StrategyParameterResponse toParameterResponse(StrategyParameterEntity param) {
        return new StrategyParameterResponse(
            param.getParamKey(),
            param.getParamLabel(),
            param.getParamType(),
            param.getParamValue(),
            MappingSupport.preserveUtc(param.getCreatedAtUtc()),
            MappingSupport.preserveUtc(param.getUpdatedAtUtc())
        );
    }

    static StrategyVersionResponse toVersionResponse(
        StrategyVersionEntity version,
        List<StrategyParameterEntity> sortedParameters
    ) {
        var strategy = MappingSupport.requireInitialized(version.getStrategy(), "strategy");
        var creator = MappingSupport.requireInitialized(version.getCreatedBy(), "createdBy");
        String parentUuid = version.getParentVersion() == null
            ? null
            : MappingSupport.toUuidString(
                MappingSupport.requireInitialized(version.getParentVersion(), "parentVersion").getExternalUuid()
            );
        List<StrategyParameterResponse> paramDtos = sortedParameters == null
            ? List.of()
            : sortedParameters.stream().map(StrategyMapper::toParameterResponse).toList();
        return new StrategyVersionResponse(
            MappingSupport.toUuidString(version.getExternalUuid()),
            MappingSupport.toUuidString(strategy.getExternalUuid()),
            parentUuid,
            creator.getUsername(),
            version.getVersionSemver(),
            version.getVersionNumber(),
            version.getSpecSha256(),
            version.getDslSpecJson(),
            version.getLifecycleState(),
            Boolean.TRUE.equals(version.getIsImmutable()),
            MappingSupport.preserveUtc(version.getLockedAtUtc()),
            version.getChangeSummary(),
            paramDtos,
            MappingSupport.preserveUtc(version.getCreatedAtUtc()),
            MappingSupport.preserveUtc(version.getUpdatedAtUtc())
        );
    }

    static StrategyLifecycleEventResponse toLifecycleEventResponse(StrategyLifecycleEventEntity event) {
        var version = MappingSupport.requireInitialized(event.getStrategyVersion(), "strategyVersion");
        String actorUsername = event.getActorUser() == null
            ? null
            : MappingSupport.requireInitialized(event.getActorUser(), "actorUser").getUsername();
        return new StrategyLifecycleEventResponse(
            MappingSupport.toUuidString(event.getExternalUuid()),
            MappingSupport.toUuidString(version.getExternalUuid()),
            version.getVersionNumber(),
            version.getVersionSemver(),
            actorUsername,
            event.getFromState(),
            event.getToState(),
            event.getReason(),
            event.getCorrelationId(),
            MappingSupport.preserveUtc(event.getOccurredAtUtc())
        );
    }

    static String resolveCorrelationId(String correlationId) {
        String candidate = correlationId;
        if (candidate == null || candidate.isBlank()) {
            candidate = MDC.get("correlationId");
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = UUID.randomUUID().toString();
        }
        String trimmed = candidate.trim();
        return trimmed.length() <= 64 ? trimmed : trimmed.substring(0, 64);
    }
}
