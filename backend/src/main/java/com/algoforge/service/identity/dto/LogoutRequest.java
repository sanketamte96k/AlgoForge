package com.algoforge.service.identity.dto;

import jakarta.validation.constraints.Size;

/** Logout revocation request DTO optionally carrying the current refresh token. */
public record LogoutRequest(
    @Size(min = 16, max = 256) String refreshToken
) {

    @Override
    public String toString() {
        return "LogoutRequest{refreshToken=[REDACTED]}";
    }
}
