package com.algoforge.service.research;

import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.entity.StrategyIndicatorEntity;
import com.algoforge.entity.StrategyTimeframeEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.service.research.dto.ResearchDtos.ResearchExperimentResponse;
import com.algoforge.service.research.dto.ResearchDtos.ResearchWorkspaceResponse;
import com.algoforge.service.research.dto.ResearchDtos.StrategyIndicatorResponse;
import com.algoforge.service.research.dto.ResearchDtos.StrategyTimeframeResponse;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.hibernate.Hibernate;
import org.slf4j.MDC;

/** Shared package helper enforcing research ownership and initializing lazy proxies safely before DTO conversion. */
final class ResearchMapper {

    private ResearchMapper() {
    }

    static void enforceOwner(Long ownerUserId, Long actorUserId, String errorCode, String message) {
        if (!ownerUserId.equals(actorUserId)) {
            throw new UnauthorizedOperationException(errorCode, message);
        }
    }

    static void enforceReadable(Long ownerUserId, Long actorUserId, boolean canAuditRead, String message) {
        if (!canAuditRead && !ownerUserId.equals(actorUserId)) {
            throw new UnauthorizedOperationException("RESEARCH_ACCESS_DENIED", message);
        }
    }

    static ResearchExperimentEntity initializeExperiment(ResearchExperimentEntity exp) {
        Hibernate.initialize(exp.getUser());
        Hibernate.initialize(exp.getInstrument());
        Hibernate.initialize(exp.getMarketDataSource());
        if (exp.getStrategyVersion() != null) {
            Hibernate.initialize(exp.getStrategyVersion());
            Hibernate.initialize(exp.getStrategyVersion().getStrategy());
        }
        return exp;
    }

    static StrategyIndicatorEntity initializeIndicator(StrategyIndicatorEntity indicator) {
        Hibernate.initialize(indicator.getStrategyTimeframe());
        return indicator;
    }

    static ResearchExperimentResponse toExperimentResponse(
        ResearchExperimentEntity exp,
        ResearchFeatureConfigValidator validator
    ) {
        var owner = MappingSupport.requireInitialized(exp.getUser(), "user");
        var instrument = MappingSupport.requireInitialized(exp.getInstrument(), "instrument");
        var mds = MappingSupport.requireInitialized(exp.getMarketDataSource(), "marketDataSource");

        String strategyUuid = null;
        String versionUuid = null;
        Integer versionNumber = null;
        String versionSemver = null;
        String versionSpecSha256 = null;
        StrategyVersionEntity sv = exp.getStrategyVersion();
        if (sv != null) {
            StrategyVersionEntity initializedSv = MappingSupport.requireInitialized(sv, "strategyVersion");
            var strategy = MappingSupport.requireInitialized(initializedSv.getStrategy(), "strategy");
            strategyUuid = MappingSupport.toUuidString(strategy.getExternalUuid());
            versionUuid = MappingSupport.toUuidString(initializedSv.getExternalUuid());
            versionNumber = initializedSv.getVersionNumber();
            versionSemver = initializedSv.getVersionSemver();
            versionSpecSha256 = initializedSv.getSpecSha256();
        }

        return new ResearchExperimentResponse(
            MappingSupport.toUuidString(exp.getExternalUuid()),
            MappingSupport.toUuidString(owner.getExternalUuid()),
            owner.getUsername(),
            MappingSupport.toUuidString(instrument.getExternalUuid()),
            instrument.getSymbol(),
            MappingSupport.toUuidString(mds.getExternalUuid()),
            mds.getSourceCode(),
            strategyUuid,
            versionUuid,
            versionNumber,
            versionSemver,
            versionSpecSha256,
            exp.getTitle(),
            exp.getTimeframe(),
            MappingSupport.preserveUtc(exp.getDateFromUtc()),
            MappingSupport.preserveUtc(exp.getDateToUtc()),
            exp.getFeatureConfigJson(),
            validator.sha256Hex(exp.getFeatureConfigJson()),
            exp.getStatus(),
            exp.getResultSummaryJson(),
            MappingSupport.preserveUtc(exp.getCreatedAtUtc()),
            MappingSupport.preserveUtc(exp.getUpdatedAtUtc())
        );
    }

    static ResearchWorkspaceResponse toWorkspaceResponse(UserEntity user, List<Object[]> groupedCounts) {
        Map<AsyncJobStatus, Long> counts = new EnumMap<>(AsyncJobStatus.class);
        for (AsyncJobStatus st : AsyncJobStatus.values()) {
            counts.put(st, 0L);
        }
        if (groupedCounts != null) {
            for (Object[] row : groupedCounts) {
                if (row != null && row.length >= 2 && row[0] instanceof AsyncJobStatus st && row[1] instanceof Number n) {
                    counts.put(st, n.longValue());
                }
            }
        }
        long queued = counts.get(AsyncJobStatus.QUEUED);
        long running = counts.get(AsyncJobStatus.RUNNING);
        long completed = counts.get(AsyncJobStatus.COMPLETED);
        long failed = counts.get(AsyncJobStatus.FAILED);
        return new ResearchWorkspaceResponse(
            MappingSupport.toUuidString(user.getExternalUuid()),
            user.getUsername(),
            user.getDisplayName(),
            user.getPreferredTimezone(),
            queued + running + completed + failed,
            queued,
            running,
            completed,
            failed,
            false,
            MappingSupport.preserveUtc(user.getCreatedAtUtc()),
            MappingSupport.preserveUtc(user.getUpdatedAtUtc())
        );
    }

    static StrategyTimeframeResponse toTimeframeResponse(StrategyTimeframeEntity entity) {
        return new StrategyTimeframeResponse(
            entity.getTimeframe().getCode(),
            entity.getTfRole(),
            entity.getLookbackBars(),
            MappingSupport.preserveUtc(entity.getCreatedAtUtc()),
            MappingSupport.preserveUtc(entity.getUpdatedAtUtc())
        );
    }

    static StrategyIndicatorResponse toIndicatorResponse(StrategyIndicatorEntity entity) {
        var tf = MappingSupport.requireInitialized(entity.getStrategyTimeframe(), "strategyTimeframe");
        return new StrategyIndicatorResponse(
            entity.getIndicatorAlias(),
            entity.getIndicatorCode(),
            tf.getTimeframe().getCode(),
            tf.getTfRole(),
            entity.getParamsJson(),
            MappingSupport.preserveUtc(entity.getCreatedAtUtc()),
            MappingSupport.preserveUtc(entity.getUpdatedAtUtc())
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
