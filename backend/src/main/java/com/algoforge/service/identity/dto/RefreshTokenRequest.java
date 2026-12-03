package com.algoforge.service.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Refresh-token rotation request DTO with raw token secret redacted in logs. */
public record RefreshTokenRequest(
    @NotBlank @Size(min = 16, max = 256) String refreshToken
) {

    @Override
    public String toString() {
        return "RefreshTokenRequest{refreshToken=[REDACTED]}";
    }
}
