package com.algoforge.service.strategy.dto;

import com.algoforge.enums.ExternalSourceFormat;
import com.algoforge.enums.StrategyCategory;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyOrigin;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.StrategyRegistryStage;
import com.algoforge.enums.StrategyVerificationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable REST and service DTO contracts for Domain C & Phase 17.2 Strategy Registry. */
public final class StrategyDtos {

    private StrategyDtos() {
    }

    public record ExternalStrategyMetadataInput(
        @NotBlank(message = "providerName is required for external strategies.")
        @Size(max = 120, message = "providerName must not exceed 120 characters.")
        String providerName,

        @NotBlank(message = "sourceUrlOrRepo is required for external strategies.")
        @Size(max = 512, message = "sourceUrlOrRepo must not exceed 512 characters.")
        String sourceUrlOrRepo,

        @NotBlank(message = "originalStrategyName is required for external strategies.")
        @Size(max = 160, message = "originalStrategyName must not exceed 160 characters.")
        String originalStrategyName,

        @NotBlank(message = "originalVersion is required for external strategies.")
        @Size(max = 64, message = "originalVersion must not exceed 64 characters.")
        String originalVersion,

        @NotBlank(message = "sourceProvenance is required for external strategies.")
        @Size(max = 500, message = "sourceProvenance must not exceed 500 characters.")
        String sourceProvenance,

        ExternalSourceFormat rawSourceFormat,

        @Size(max = 65000, message = "rawSourceCode exceeds maximum storage limit.")
        String rawSourceCode,

        BigDecimal claimedReturnPct,

        @DecimalMin(value = "0.0000", message = "claimedProfitFactor must be non-negative.")
        BigDecimal claimedProfitFactor,

        @DecimalMin(value = "0.0000", message = "claimedMaxDrawdownPct must be non-negative.")
        BigDecimal claimedMaxDrawdownPct,

        @DecimalMin(value = "0.0000", message = "claimedWinRatePct must be non-negative.")
        BigDecimal claimedWinRatePct,

        @Size(max = 32, message = "claimedTimeframe must not exceed 32 characters.")
        String claimedTimeframe,

        @Size(max = 1000, message = "claimedNotes must not exceed 1000 characters.")
        String claimedNotes,

        String claimedMetadataJson
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ExternalStrategyMetadataResponse(
        String externalUuid,
        String providerName,
        String sourceUrlOrRepo,
        String originalStrategyName,
        String originalVersion,
        String sourceProvenance,
        ExternalSourceFormat rawSourceFormat,
        String rawSourceCode,
        String rawSourceSha256,
        BigDecimal claimedReturnPct,
        BigDecimal claimedProfitFactor,
        BigDecimal claimedMaxDrawdownPct,
        BigDecimal claimedWinRatePct,
        String claimedTimeframe,
        String claimedNotes,
        String claimedMetadataJson,
        String claimTrustLabel,
        Instant importedAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record CreateStrategyRequest(
        @NotBlank(message = "Strategy name is required.")
        @Size(min = 2, max = 120, message = "Strategy name must be between 2 and 120 characters.")
        String name,

        @Size(min = 2, max = 80, message = "Strategy slug must be between 2 and 80 characters.")
        @Pattern(
            regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$",
            message = "Slug must contain lowercase alphanumeric segments separated by single hyphens."
        )
        String slug,

        @Size(max = 2000, message = "Description must not exceed 2000 characters.")
        String description,

        StrategyOrigin strategyOrigin,

        StrategyCategory strategyCategory,

        List<@Size(max = 24) String> proposedInstruments,

        @Valid
        ExternalStrategyMetadataInput externalMetadata
    ) {
    }

    public record UpdateStrategyMetadataRequest(
        @NotBlank(message = "Strategy name is required.")
        @Size(min = 2, max = 120, message = "Strategy name must be between 2 and 120 characters.")
        String name,

        @Size(max = 2000, message = "Description must not exceed 2000 characters.")
        String description,

        StrategyCategory strategyCategory,

        List<@Size(max = 24) String> proposedInstruments
    ) {
    }

    public record ArchiveStrategyRequest(
        @NotBlank(message = "Archive/retirement reason is required.")
        @Size(min = 3, max = 255, message = "Archive reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StrategyResponse(
        String externalUuid,
        String ownerUuid,
        String ownerUsername,
        String slug,
        String name,
        String description,
        StrategyOrigin strategyOrigin,
        StrategyCategory strategyCategory,
        StrategyVerificationStatus verificationStatus,
        StrategyRegistryStage registryStage,
        boolean liveExecutionEnabled,
        String currentVersionUuid,
        String currentVersionSemver,
        StrategyLifecycleState currentVersionLifecycleState,
        List<String> proposedInstruments,
        List<String> unsupportedProposedInstruments,
        ExternalStrategyMetadataResponse externalMetadata,
        boolean archived,
        Instant archivedAtUtc,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record StrategyParameterInput(
        @NotBlank(message = "paramKey is required.")
        @Size(max = 64, message = "paramKey must not exceed 64 characters.")
        @Pattern(
            regexp = "^[A-Za-z][A-Za-z0-9_.-]{0,63}$",
            message = "paramKey must start with a letter and contain only letters, digits, '_', '.', or '-'."
        )
        String paramKey,

        @NotBlank(message = "paramLabel is required.")
        @Size(max = 100, message = "paramLabel must not exceed 100 characters.")
        String paramLabel,

        @NotNull(message = "paramType is required.")
        StrategyParamType paramType,

        @NotBlank(message = "paramValue is required.")
        @Size(max = 255, message = "paramValue must not exceed 255 characters.")
        String paramValue,

        BigDecimal minValue,

        BigDecimal maxValue
    ) {
    }

    public record StrategyParameterResponse(
        String paramKey,
        String paramLabel,
        StrategyParamType paramType,
        String paramValue,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record CreateStrategyVersionRequest(
        @Size(max = 32, message = "versionSemver must not exceed 32 characters.")
        @Pattern(
            regexp = "^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)(?:-[0-9A-Za-z.-]+)?$",
            message = "versionSemver must follow semantic versioning (e.g. 1.0.0)."
        )
        String versionSemver,

        @Size(max = 255, message = "changeSummary must not exceed 255 characters.")
        String changeSummary,

        @NotBlank(message = "dslSpecJson is required.")
        String dslSpecJson,

        @Size(max = 36, message = "parentVersionUuid must be a valid UUID string.")
        String parentVersionUuid,

        List<@Valid StrategyParameterInput> parameters,

        Boolean immutable
    ) {
    }

    public record UpsertStrategyParametersRequest(
        @NotEmpty(message = "At least one parameter is required.")
        List<@Valid StrategyParameterInput> parameters
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StrategyVersionResponse(
        String externalUuid,
        String strategyUuid,
        String parentVersionUuid,
        String createdByUsername,
        String versionSemver,
        Integer versionNumber,
        String specSha256,
        String dslSpecJson,
        StrategyLifecycleState lifecycleState,
        StrategyRegistryStage registryStage,
        boolean liveExecutionEnabled,
        boolean immutable,
        Instant lockedAtUtc,
        String changeSummary,
        List<StrategyParameterResponse> parameters,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record TransitionLifecycleRequest(
        @NotNull(message = "targetState is required.")
        StrategyLifecycleState targetState,

        @NotBlank(message = "Transition reason is required.")
        @Size(min = 3, max = 255, message = "Transition reason must be between 3 and 255 characters.")
        String reason,

        Boolean twoFactorVerified
    ) {
    }

    public record ApproveLiveStrategyRequest(
        @NotBlank(message = "Approval justification is required.")
        @Size(min = 5, max = 500, message = "Justification must be between 5 and 500 characters.")
        String justification,

        boolean twoFactorVerified
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record StrategyLifecycleEventResponse(
        String externalUuid,
        String strategyVersionUuid,
        Integer versionNumber,
        String versionSemver,
        String actorUsername,
        String fromState,
        String toState,
        String reason,
        String correlationId,
        Instant occurredAtUtc
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record NativeStrategyIdentityResponse(
        StrategyCategory category,
        String defaultSlug,
        String displayName,
        String description,
        boolean registered,
        String registeredStrategyUuid
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record VersionHashVerificationResponse(
        String strategyUuid,
        String versionUuid,
        String versionSemver,
        boolean hashVerified,
        String storedSpecSha256,
        String recomputedSpecSha256,
        boolean immutable,
        Instant verifiedAtUtc
    ) {
    }

    public record LifecycleTransitionRuleResponse(
        StrategyLifecycleState fromState,
        List<StrategyLifecycleState> allowedTargetStates,
        boolean liveExecutionEnabledInState
    ) {
    }
}
