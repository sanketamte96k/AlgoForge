package com.algoforge.service.identity.dto;

import java.time.Instant;

/** Read-only view DTO for active authenticated user sessions (`user_sessions`). */
public record UserSessionResponse(
    String externalUuid,
    boolean twoFaVerified,
    String ipAddress,
    Instant expiresAtUtc,
    Instant createdAtUtc
) {
}
