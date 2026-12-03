package com.algoforge.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Environment-driven authentication, JWT, password hashing, session, and lockout settings
 * under {@code algoforge.security.*}.
 */
@Validated
@ConfigurationProperties(prefix = "algoforge.security")
public class AuthSecurityProperties {

    @Min(4)
    @Max(31)
    private int bcryptStrength = 12;

    @Valid
    @NotNull
    private Jwt jwt = new Jwt();

    @Valid
    @NotNull
    private RefreshToken refreshToken = new RefreshToken();

    @Valid
    @NotNull
    private Lockout lockout = new Lockout();

    @Valid
    @NotNull
    private Registration registration = new Registration();

    public int getBcryptStrength() {
        return bcryptStrength;
    }

    public void setBcryptStrength(int bcryptStrength) {
        this.bcryptStrength = bcryptStrength;
    }

    public Jwt getJwt() {
        return jwt;
    }

    public void setJwt(Jwt jwt) {
        this.jwt = jwt;
    }

    public RefreshToken getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(RefreshToken refreshToken) {
        this.refreshToken = refreshToken;
    }

    public Lockout getLockout() {
        return lockout;
    }

    public void setLockout(Lockout lockout) {
        this.lockout = lockout;
    }

    public Registration getRegistration() {
        return registration;
    }

    public void setRegistration(Registration registration) {
        this.registration = registration;
    }

    public static class Jwt {

        @NotBlank
        private String issuer = "algoforge-backend";

        @NotBlank
        private String audience = "algoforge-api";

        @Min(30)
        private long accessTokenTtlSeconds = 900L;

        /** Supplied via environment (JWT_SECRET); never hardcoded in defaults. */
        private String signingSecret = "";

        public String getIssuer() {
            return issuer;
        }

        public void setIssuer(String issuer) {
            this.issuer = issuer;
        }

        public String getAudience() {
            return audience;
        }

        public void setAudience(String audience) {
            this.audience = audience;
        }

        public long getAccessTokenTtlSeconds() {
            return accessTokenTtlSeconds;
        }

        public void setAccessTokenTtlSeconds(long accessTokenTtlSeconds) {
            this.accessTokenTtlSeconds = accessTokenTtlSeconds;
        }

        public String getSigningSecret() {
            return signingSecret;
        }

        public void setSigningSecret(String signingSecret) {
            this.signingSecret = signingSecret;
        }
    }

    public static class RefreshToken {

        @Min(60)
        private long ttlSeconds = 604800L;

        public long getTtlSeconds() {
            return ttlSeconds;
        }

        public void setTtlSeconds(long ttlSeconds) {
            this.ttlSeconds = ttlSeconds;
        }
    }

    public static class Lockout {

        @Min(1)
        @Max(20)
        private int maxFailedAttempts = 5;

        @Min(1)
        private long lockDurationMinutes = 15L;

        public int getMaxFailedAttempts() {
            return maxFailedAttempts;
        }

        public void setMaxFailedAttempts(int maxFailedAttempts) {
            this.maxFailedAttempts = maxFailedAttempts;
        }

        public long getLockDurationMinutes() {
            return lockDurationMinutes;
        }

        public void setLockDurationMinutes(long lockDurationMinutes) {
            this.lockDurationMinutes = lockDurationMinutes;
        }
    }

    public static class Registration {

        @NotBlank
        private String defaultRole = "VIEWER";

        public String getDefaultRole() {
            return defaultRole;
        }

        public void setDefaultRole(String defaultRole) {
            this.defaultRole = defaultRole;
        }
    }
}
