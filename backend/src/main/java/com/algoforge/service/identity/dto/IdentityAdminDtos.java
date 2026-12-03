package com.algoforge.service.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;

/** Admin role-assignment or account-lifecycle command DTOs. */
public final class IdentityAdminDtos {

    private IdentityAdminDtos() {
    }

    public record AssignRoleRequest(
        @NotBlank @Size(min = 2, max = 40)
        @Pattern(regexp = "^[A-Z0-9_]+$", message = "roleCode must be uppercase alphanumeric/underscore")
        String roleCode
    ) {
    }

    public record AccountLifecycleRequest(
        @NotBlank @Size(min = 3, max = 255) String reason,
        Instant lockUntilUtc
    ) {
    }
}
