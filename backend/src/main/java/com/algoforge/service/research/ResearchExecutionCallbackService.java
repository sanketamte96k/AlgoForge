package com.algoforge.service.research;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.research.dto.ResearchDtos.ResearchExperimentResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

/**
 * Internal worker-only research execution lifecycle service. Not exposed through any public
 * HTTP controller: blocks interactive end-user {@link AuthenticatedUserPrincipal} callers,
 * validates {@code QUEUED -> RUNNING -> COMPLETED/FAILED} transitions under pessimistic locks,
 * requires verified execution output before completion, and keeps completed results immutable.
 */
@Service
public class ResearchExecutionCallbackService {

    private final ResearchExperimentRepository experimentRepository;
    private final ResearchFeatureConfigValidator configValidator;
    private final SecurityAuditService securityAuditService;
    private final NotificationService notificationService;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public ResearchExecutionCallbackService(
        ResearchExperimentRepository experimentRepository,
        ResearchFeatureConfigValidator configValidator,
        SecurityAuditService securityAuditService,
        NotificationService notificationService,
        ObjectMapper objectMapper,
        Clock utcClock
    ) {
        this.experimentRepository = experimentRepository;
        this.configValidator = configValidator;
        this.securityAuditService = securityAuditService;
        this.notificationService = notificationService;
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    @Transactional
    public ResearchExperimentResponse markRunning(
        UUID experimentUuid,
        String workerId,
        String correlationId
    ) {
        assertInternalWorkerCaller();
        if (workerId == null || workerId.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_WORKER_ID", "workerId must not be blank.");
        }

        ResearchExperimentEntity exp = experimentRepository.findByExternalUuidForUpdate(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));
        if (exp.getStatus() != AsyncJobStatus.QUEUED) {
            throw new BusinessRuleViolationException(
                "INVALID_RESEARCH_STATE_TRANSITION",
                "Only QUEUED experiments may transition to RUNNING (current: " + exp.getStatus() + ")."
            );
        }

        exp.setStatus(AsyncJobStatus.RUNNING);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        securityAuditService.recordSecurityAndAudit(
            null,
            AuditActorType.SYSTEM,
            null,
            "RESEARCH_EXPERIMENT_STARTED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Worker '" + workerId.trim() + "' started research experiment",
            Map.of("status", AsyncJobStatus.QUEUED.name()),
            Map.of("status", AsyncJobStatus.RUNNING.name(), "workerId", workerId.trim()),
            "127.0.0.1",
            ResearchMapper.resolveCorrelationId(correlationId)
        );
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    @Transactional
    public ResearchExperimentResponse recordCompletion(
        UUID experimentUuid,
        RecordResearchResultCommand command,
        String correlationId
    ) {
        assertInternalWorkerCaller();
        if (command == null || command.workerRunId() == null || command.workerRunId().isBlank()) {
            throw new BusinessRuleViolationException("INVALID_WORKER_EVIDENCE",
                "Verified workerRunId is required to complete a research experiment.");
        }

        ResearchExperimentEntity exp = experimentRepository.findByExternalUuidForUpdate(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));

        if (exp.getStatus() == AsyncJobStatus.COMPLETED) {
            throw new BusinessRuleViolationException(
                "COMPLETED_RESEARCH_RESULT_IMMUTABLE",
                "Research experiment results are immutable once COMPLETED and cannot be overwritten."
            );
        }
        if (exp.getStatus() != AsyncJobStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "INVALID_RESEARCH_STATE_TRANSITION",
                "Cannot record completion unless research experiment is RUNNING (current: " + exp.getStatus() + ")."
            );
        }

        String canonicalSummary = configValidator.canonicalizeNonEmptyJsonObject(
            command.executionSummaryJson(),
            "MISSING_EXECUTION_EVIDENCE",
            "Research completion requires non-empty execution output JSON."
        );

        Instant now = utcClock.instant();
        Map<String, Object> provenanceSummary = new LinkedHashMap<>();
        provenanceSummary.put("workerRunId", command.workerRunId().trim());
        provenanceSummary.put("completedAtUtc", now.toString());
        provenanceSummary.put("featureConfigSha256", configValidator.sha256Hex(exp.getFeatureConfigJson()));
        if (exp.getStrategyVersion() != null) {
            provenanceSummary.put("strategyVersionUuid", exp.getStrategyVersion().getExternalUuid().toString());
            provenanceSummary.put("strategyVersionNumber", exp.getStrategyVersion().getVersionNumber());
        }
        if (command.datasetSha256() != null && !command.datasetSha256().isBlank()) {
            provenanceSummary.put("datasetSha256", command.datasetSha256().trim());
        }
        provenanceSummary.put("metrics", objectMapper.readTree(canonicalSummary));

        String serializedProvenance = objectMapper.writeValueAsString(provenanceSummary);
        String resultSha256 = configValidator.sha256Hex(serializedProvenance);

        exp.setResultSummaryJson(serializedProvenance);
        exp.setStatus(AsyncJobStatus.COMPLETED);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        String safeCorr = ResearchMapper.resolveCorrelationId(correlationId);
        securityAuditService.recordSecurityAndAudit(
            null,
            AuditActorType.SYSTEM,
            null,
            "RESEARCH_RESULT_RECORDED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Recorded immutable execution result for workerRunId '" + command.workerRunId().trim() + "'",
            Map.of("status", AsyncJobStatus.RUNNING.name()),
            Map.of(
                "status", AsyncJobStatus.COMPLETED.name(),
                "workerRunId", command.workerRunId().trim(),
                "resultSha256", resultSha256
            ),
            "127.0.0.1",
            safeCorr
        );
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    @Transactional
    public ResearchExperimentResponse recordFailure(
        UUID experimentUuid,
        String workerId,
        String failureReason,
        String correlationId
    ) {
        assertInternalWorkerCaller();
        if (failureReason == null || failureReason.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_FAILURE_REASON", "failureReason must not be blank.");
        }

        ResearchExperimentEntity exp = experimentRepository.findByExternalUuidForUpdate(experimentUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Research experiment was not found."));
        if (exp.getStatus() == AsyncJobStatus.COMPLETED) {
            throw new BusinessRuleViolationException(
                "COMPLETED_RESEARCH_RESULT_IMMUTABLE",
                "Cannot mark an already COMPLETED research experiment as FAILED."
            );
        }
        if (exp.getStatus() != AsyncJobStatus.QUEUED && exp.getStatus() != AsyncJobStatus.RUNNING) {
            throw new BusinessRuleViolationException(
                "INVALID_RESEARCH_STATE_TRANSITION",
                "Research experiment is already in terminal status " + exp.getStatus() + "."
            );
        }

        String fromStatus = exp.getStatus().name();
        exp.setStatus(AsyncJobStatus.FAILED);
        exp.setResultSummaryJson(null);
        ResearchExperimentEntity saved = experimentRepository.saveAndFlush(exp);

        String safeCorrelationId = ResearchMapper.resolveCorrelationId(correlationId);
        securityAuditService.recordSecurityAndAudit(
            null,
            AuditActorType.SYSTEM,
            null,
            "RESEARCH_EXPERIMENT_FAILED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.FAILURE,
            "ResearchExperiment",
            saved.getExternalUuid().toString(),
            "Research worker reported failure: " + failureReason.trim(),
            Map.of("status", fromStatus),
            Map.of("status", AsyncJobStatus.FAILED.name(), "workerId", workerId == null ? "worker" : workerId.trim()),
            "127.0.0.1",
            safeCorrelationId
        );

        notificationService.createNotification(new CreateNotificationCommand(
            saved.getUser().getId(),
            "STRATEGY_VALIDATION_FAILED",
            null,
            "RESEARCH",
            null,
            null,
            null,
            Map.of(
                "experimentUuid", saved.getExternalUuid().toString(),
                "title", saved.getTitle(),
                "reason", failureReason.trim(),
                "workerId", workerId == null ? "worker" : workerId.trim()
            ),
            "research-failed:" + saved.getExternalUuid(),
            safeCorrelationId,
            saved.getStrategyVersion() != null ? saved.getStrategyVersion().getExternalUuid() : null,
            null,
            null,
            null,
            null
        ));
        return ResearchMapper.toExperimentResponse(ResearchMapper.initializeExperiment(saved), configValidator);
    }

    private static void assertInternalWorkerCaller() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AuthenticatedUserPrincipal) {
            throw new AccessDeniedException(
                "Worker-only research execution transitions cannot be invoked directly by interactive user sessions."
            );
        }
    }

    public record RecordResearchResultCommand(
        String workerRunId,
        String executionSummaryJson,
        String datasetSha256
    ) {
    }
}
