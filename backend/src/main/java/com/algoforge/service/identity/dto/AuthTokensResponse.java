package com.algoforge.service.identity.dto;

import java.time.Instant;
import java.util.List;

/** Issued JWT + rotated opaque refresh-token response DTO with secrets redacted from {@code toString()}. */
public record AuthTokensResponse(
    String tokenType,
    String accessToken,
    Instant accessExpiresAtUtc,
    String refreshToken,
    Instant refreshExpiresAtUtc,
    String sessionExternalUuid,
    String refreshTokenExternalUuid,
    UserProfileResponse user
) {

    public AuthTokensResponse {
        tokenType = (tokenType == null || tokenType.isBlank()) ? "Bearer" : tokenType;
    }

    @Override
    public String toString() {
        return "AuthTokensResponse{tokenType='" + tokenType
            + "', accessToken=[REDACTED], refreshToken=[REDACTED], user="
            + (user == null ? null : user.username()) + "}";
    }

    public record UserProfileResponse(
        String externalUuid,
        String email,
        String username,
        String displayName,
        String preferredTimezone,
        String accountStatus,
        List<String> roles,
        List<String> permissions,
        Instant lastLoginAtUtc,
        Instant createdAtUtc
    ) {

        public UserProfileResponse {
            roles = roles == null ? List.of() : List.copyOf(roles);
            permissions = permissions == null ? List.of() : List.copyOf(permissions);
        }
    }
}
