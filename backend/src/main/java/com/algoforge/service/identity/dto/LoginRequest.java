package com.algoforge.service.identity.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Username or email login command DTO with password redacted from string representations. */
public record LoginRequest(
    @NotBlank @Size(max = 255) String identifier,
    @NotBlank @Size(min = 1, max = 72) String password
) {

    @Override
    public String toString() {
        return "LoginRequest{identifier='" + identifier + "', password=[REDACTED]}";
    }
}
