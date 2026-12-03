package com.algoforge.service.research.dto;

import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.TimeframeRole;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** Immutable REST and service DTO contracts for Domain D research management services. */
public final class ResearchDtos {

    private ResearchDtos() {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ResearchWorkspaceResponse(
        String workspaceUuid,
        String ownerUsername,
        String displayName,
        String preferredTimezone,
        long totalExperiments,
        long queuedCount,
        long runningCount,
        long completedCount,
        long failedCount,
        boolean supportsMultiWorkspace,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record UpdateWorkspaceSettingsRequest(
        @NotBlank(message = "preferredTimezone is required.")
        @Size(max = 64, message = "preferredTimezone must not exceed 64 characters.")
        String preferredTimezone,

        @NotBlank(message = "Change reason is required.")
        @Size(min = 3, max = 255, message = "Change reason must be between 3 and 255 characters.")
        String reason,

        Boolean twoFactorVerified
    ) {
    }

    public record CreateStandaloneWorkspaceRequest(
        @NotBlank(message = "Workspace name is required.")
        @Size(max = 120, message = "Workspace name must not exceed 120 characters.")
        String name,

        @Size(max = 500, message = "Description must not exceed 500 characters.")
        String description
    ) {
    }

    public record FeatureParamInput(
        @NotBlank(message = "Parameter key is required.")
        @Size(max = 64, message = "Parameter key must not exceed 64 characters.")
        @Pattern(
            regexp = "^[A-Za-z][A-Za-z0-9_.-]{0,63}$",
            message = "Parameter key must start with a letter and use only letters, digits, '_', '.', or '-'."
        )
        String key,

        @NotNull(message = "Parameter type is required.")
        StrategyParamType type,

        @NotBlank(message = "Parameter value is required.")
        @Size(max = 255, message = "Parameter value must not exceed 255 characters.")
        String value,

        BigDecimal minValue,

        BigDecimal maxValue
    ) {
    }

    public record FeatureDefinitionInput(
        @NotBlank(message = "featureKey is required.")
        @Size(max = 64, message = "featureKey must not exceed 64 characters.")
        @Pattern(
            regexp = "^[A-Za-z][A-Za-z0-9_.-]{0,63}$",
            message = "featureKey must start with a letter and use only letters, digits, '_', '.', or '-'."
        )
        String featureKey,

        @NotBlank(message = "indicatorCode is required.")
        @Size(max = 32, message = "indicatorCode must not exceed 32 characters.")
        @Pattern(
            regexp = "^[A-Za-z0-9_.-]{1,32}$",
            message = "indicatorCode contains invalid characters."
        )
        String indicatorCode,

        @NotBlank(message = "Feature timeframe is required.")
        @Size(max = 16, message = "Feature timeframe must not exceed 16 characters.")
        String timeframe,

        List<@Valid FeatureParamInput> parameters
    ) {
    }

    public record ResearchFeatureConfigInput(
        @Size(max = 64, message = "configVersion must not exceed 64 characters.")
        String configVersion,

        @NotEmpty(message = "At least one feature configuration entry is required.")
        List<@Valid FeatureDefinitionInput> features
    ) {
    }

    public record CreateResearchExperimentRequest(
        @NotBlank(message = "Experiment title is required.")
        @Size(min = 2, max = 140, message = "Experiment title must be between 2 and 140 characters.")
        String title,

        @NotBlank(message = "instrumentUuid is required.")
        @ValidUuid
        String instrumentUuid,

        @NotBlank(message = "marketDataSourceUuid is required.")
        @ValidUuid
        String marketDataSourceUuid,

        @ValidUuid
        String strategyVersionUuid,

        @NotBlank(message = "timeframe is required.")
        @Size(max = 16, message = "timeframe must not exceed 16 characters.")
        String timeframe,

        @NotNull(message = "dateFromUtc is required.")
        Instant dateFromUtc,

        @NotNull(message = "dateToUtc is required.")
        Instant dateToUtc,

        @NotNull(message = "featureConfig is required.")
        @Valid
        ResearchFeatureConfigInput featureConfig
    ) {
    }

    public record UpdateResearchExperimentRequest(
        @NotBlank(message = "Experiment title is required.")
        @Size(min = 2, max = 140, message = "Experiment title must be between 2 and 140 characters.")
        String title,

        @NotBlank(message = "timeframe is required.")
        @Size(max = 16, message = "timeframe must not exceed 16 characters.")
        String timeframe,

        @NotNull(message = "dateFromUtc is required.")
        Instant dateFromUtc,

        @NotNull(message = "dateToUtc is required.")
        Instant dateToUtc,

        @NotNull(message = "featureConfig is required.")
        @Valid
        ResearchFeatureConfigInput featureConfig
    ) {
    }

    public record CancelResearchExperimentRequest(
        @NotBlank(message = "Cancellation reason is required.")
        @Size(min = 3, max = 255, message = "Cancellation reason must be between 3 and 255 characters.")
        String reason
    ) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ResearchExperimentResponse(
        String externalUuid,
        String workspaceUuid,
        String ownerUsername,
        String instrumentUuid,
        String instrumentSymbol,
        String marketDataSourceUuid,
        String marketDataSourceCode,
        String strategyUuid,
        String strategyVersionUuid,
        Integer strategyVersionNumber,
        String strategyVersionSemver,
        String strategyVersionSpecSha256,
        String title,
        String timeframe,
        Instant dateFromUtc,
        Instant dateToUtc,
        String featureConfigJson,
        String featureConfigSha256,
        AsyncJobStatus status,
        String resultSummaryJson,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record ConfigureStrategyTimeframeRequest(
        @NotBlank(message = "timeframe is required.")
        @Size(max = 16, message = "timeframe must not exceed 16 characters.")
        String timeframe,

        @NotNull(message = "tfRole is required.")
        TimeframeRole tfRole,

        @NotNull(message = "lookbackBars is required.")
        @Min(value = 1, message = "lookbackBars must be at least 1.")
        Integer lookbackBars
    ) {
    }

    public record StrategyTimeframeResponse(
        String timeframe,
        TimeframeRole tfRole,
        Integer lookbackBars,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }

    public record ConfigureStrategyIndicatorRequest(
        @NotBlank(message = "indicatorAlias is required.")
        @Size(max = 64, message = "indicatorAlias must not exceed 64 characters.")
        @Pattern(
            regexp = "^[A-Za-z][A-Za-z0-9_.-]{0,63}$",
            message = "indicatorAlias must start with a letter and use only letters, digits, '_', '.', or '-'."
        )
        String indicatorAlias,

        @NotBlank(message = "indicatorCode is required.")
        @Size(max = 32, message = "indicatorCode must not exceed 32 characters.")
        @Pattern(
            regexp = "^[A-Za-z0-9_.-]{1,32}$",
            message = "indicatorCode contains invalid characters."
        )
        String indicatorCode,

        @NotBlank(message = "timeframe is required.")
        @Size(max = 16, message = "timeframe must not exceed 16 characters.")
        String timeframe,

        @NotNull(message = "tfRole is required.")
        TimeframeRole tfRole,

        @NotEmpty(message = "Indicator parameters must not be empty.")
        List<@Valid FeatureParamInput> parameters
    ) {
    }

    public record StrategyIndicatorResponse(
        String indicatorAlias,
        String indicatorCode,
        String timeframe,
        TimeframeRole tfRole,
        String paramsJson,
        Instant createdAtUtc,
        Instant updatedAtUtc
    ) {
    }
}
