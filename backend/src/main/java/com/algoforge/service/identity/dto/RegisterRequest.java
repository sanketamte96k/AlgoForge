package com.algoforge.service.identity.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Self-registration command DTO. Intentionally omits role/privilege fields so public callers
 * cannot supply privileged roles.
 */
public record RegisterRequest(
    @NotBlank @Email @Size(max = 255) String email,
    @NotBlank @Size(min = 3, max = 64)
    @Pattern(regexp = "^[A-Za-z0-9._-]+$", message = "username contains unsupported characters")
    String username,
    @NotBlank @Size(min = 12, max = 72) String password,
    @NotBlank @Size(min = 2, max = 120) String displayName,
    @Size(max = 64) String preferredTimezone
) {

    @Override
    public String toString() {
        return "RegisterRequest{email='" + email + "', username='" + username + "', password=[REDACTED]}";
    }
}
