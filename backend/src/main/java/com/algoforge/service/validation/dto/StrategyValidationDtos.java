package com.algoforge.service.validation.dto;

import com.algoforge.enums.ApprovalDecision;
import com.algoforge.enums.QualificationGateStage;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationSeverity;
import com.algoforge.enums.ValidationStage;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Immutable REST contracts for Phase 16.4.3.7 Strategy Validation & Qualification Engine. */
public final class StrategyValidationDtos {

    private StrategyValidationDtos() {
    }

    public record CreateQualificationRunRequest(
        @NotNull UUID strategyVersionUuid,
        UUID backtestRunUuid,
        UUID oosBacktestRunUuid,
        UUID walkForwardRunUuid,
        UUID paperPortfolioUuid,
        @Min(1) @Max(365) Integer expiresInDays,
        @Size(max = 128) String idempotencyKey
    ) {
    }

    public record ReviewQualificationRequest(
        @NotNull ApprovalDecision decision,
        Boolean twoFactorVerified,
        @NotBlank @Size(max = 500) String reason
    ) {
    }

    public record SuspendQualificationRequest(
        @NotBlank @Size(max = 500) String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record QualificationGateResponse(
        String gateCode,
        String gateName,
        QualificationGateStage gateStage,
        String status,
        String observedValue,
        String requiredThreshold,
        String evidenceSource,
        Instant evaluatedAtUtc,
        String detail
    ) {
    }

    public record ValidationFailureResponse(
        String failureCode,
        ValidationSeverity severity,
        String reasonDetail,
        Instant createdAtUtc
    ) {
    }

    public record ValidationEvidenceResponse(
        String evidenceType,
        String payloadJson,
        String payloadSha256,
        Instant createdAtUtc
    ) {
    }

    public record ValidationTransitionResponse(
        UUID transitionUuid,
        QualificationStatus fromStatus,
        QualificationStatus toStatus,
        String actorUsername,
        String reason,
        String evidenceHash,
        String correlationId,
        Instant transitionedAtUtc
    ) {
    }

    public record ValidationApprovalResponse(
        UUID approvalUuid,
        ApprovalDecision decision,
        boolean twoFactorVerified,
        String reviewerUsername,
        String justification,
        Instant decidedAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record PaperQualificationProgressResponse(
        int requiredDays,
        int actualDays,
        int requiredTrades,
        int actualCompletedTrades,
        BigDecimal profitFactor,
        BigDecimal maxDrawdownPct,
        BigDecimal expectancyAfterCosts,
        boolean reconciledWithLedger,
        int unresolvedRiskViolations,
        UUID paperPortfolioUuid
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StageResultSummaryResponse(
        BigDecimal btProfitFactor,
        BigDecimal btMaxDrawdownPct,
        BigDecimal btExpectancy,
        Integer btTotalTrades,
        BigDecimal oosProfitFactor,
        BigDecimal oosMaxDrawdownPct,
        BigDecimal oosExpectancy,
        Integer oosTotalTrades,
        BigDecimal wfStabilityScore,
        Integer wfPassedFolds,
        Integer wfTotalFolds,
        PaperQualificationProgressResponse paperProgress,
        boolean eligibleForDeploymentReview
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record QualificationRunResponse(
        UUID runUuid,
        UUID strategyUuid,
        UUID strategyVersionUuid,
        String strategyName,
        String strategyVersionSemver,
        String strategySpecHash,
        ValidationStage validationStage,
        ValidationOutcome overallOutcome,
        QualificationStatus qualificationStatus,
        String engineVersion,
        String correlationId,
        String idempotencyKey,
        UUID backtestRunUuid,
        UUID oosBacktestRunUuid,
        UUID walkForwardRunUuid,
        UUID paperPortfolioUuid,
        Instant evidenceStartUtc,
        Instant evidenceEndUtc,
        Instant expiresAtUtc,
        Instant suspendedAtUtc,
        String suspensionReason,
        String summaryDetail,
        Instant completedAtUtc,
        Instant createdAtUtc,
        Instant updatedAtUtc,
        boolean liveExecutionAuthorized,
        StageResultSummaryResponse summary,
        List<QualificationGateResponse> gates,
        List<ValidationFailureResponse> failures,
        List<ValidationTransitionResponse> transitions,
        List<ValidationApprovalResponse> approvals
    ) {
    }

    public record StrategyQualificationStatusResponse(
        UUID strategyUuid,
        String strategyName,
        boolean liveExecutionAuthorized,
        List<QualificationRunResponse> runs
    ) {
    }
}
