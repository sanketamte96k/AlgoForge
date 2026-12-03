package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.AuthSecurityProperties;
import com.algoforge.service.identity.JwtTokenService;
import com.algoforge.service.identity.JwtTokenService.IssuedJwt;
import com.algoforge.service.identity.JwtTokenService.VerifiedJwtClaims;
import com.algoforge.service.identity.TokenCryptoSupport;
import com.algoforge.service.identity.dto.AuthTokensResponse;
import com.algoforge.service.identity.dto.LoginRequest;
import com.algoforge.service.identity.dto.LogoutRequest;
import com.algoforge.service.identity.dto.RefreshTokenRequest;
import com.algoforge.service.identity.dto.RegisterRequest;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

/**
 * Verifies BCrypt configurable work factor, opaque CSPRNG refresh-token hashing, JWT signature/
 * issuer/audience/expiry validation, and DTO secret redaction.
 */
class JwtAndCryptoUnitTest {

    private static String generateTestSecret() {
        byte[] bytes = new byte[48];
        new SecureRandom().nextBytes(bytes);
        return Base64.getEncoder().encodeToString(bytes);
    }

    @Test
    void shouldUseConfigurableBcryptWorkFactorAndOpaqueTokenHashing() {
        BCryptPasswordEncoder encoder10 = new BCryptPasswordEncoder(10);
        String hash10 = encoder10.encode("StrongPassphrase!2026");
        assertTrue(hash10.startsWith("$2a$10$") || hash10.startsWith("$2b$10$"));
        assertTrue(encoder10.matches("StrongPassphrase!2026", hash10));
        assertFalse(encoder10.matches("WrongPassphrase!2026", hash10));

        BCryptPasswordEncoder encoder12 = new BCryptPasswordEncoder(12);
        String hash12 = encoder12.encode("StrongPassphrase!2026");
        assertTrue(hash12.startsWith("$2a$12$") || hash12.startsWith("$2b$12$"));
        assertNotEquals(hash10, hash12);

        String rawToken = TokenCryptoSupport.generateOpaqueToken();
        String hashHex = TokenCryptoSupport.sha256Hex(rawToken);
        assertEquals(64, hashHex.length());
        assertNotEquals(rawToken, hashHex);
        assertTrue(TokenCryptoSupport.constantTimeEquals(hashHex, TokenCryptoSupport.sha256Hex(rawToken)));
        assertFalse(TokenCryptoSupport.constantTimeEquals(hashHex, TokenCryptoSupport.sha256Hex("other")));
    }

    @Test
    void shouldValidateJwtSignatureIssuerAudienceAndExpiryUsingConfiguredSecret() {
        String secret = generateTestSecret();
        AuthSecurityProperties props = new AuthSecurityProperties();
        props.getJwt().setIssuer("algoforge-backend");
        props.getJwt().setAudience("algoforge-api");
        props.getJwt().setAccessTokenTtlSeconds(120L);
        props.getJwt().setSigningSecret(secret);

        Instant t0 = Instant.parse("2026-12-03T06:00:00Z");
        AtomicReference<Instant> currentInstant = new AtomicReference<>(t0);
        Clock mutableClock = new Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return ZoneOffset.UTC;
            }

            @Override
            public Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return currentInstant.get();
            }
        };

        JwtTokenService jwtService = new JwtTokenService(props, mutableClock);
        UUID userUuid = UuidV7Generator.generate();
        IssuedJwt issued = jwtService.issueAccessToken(userUuid, "sess-jti-1", List.of("VIEWER"));
        assertTrue(issued.toString().contains("[REDACTED]"));

        VerifiedJwtClaims verified = jwtService.parseAndValidate(issued.token());
        assertEquals(userUuid, verified.userExternalUuid());
        assertEquals("sess-jti-1", verified.sessionJti());
        assertEquals(t0.plusSeconds(120L), verified.expiresAtUtc());

        // Tampered signature must fail
        String tampered = issued.token().substring(0, issued.token().length() - 4) + "AAAA";
        assertThrows(BadCredentialsException.class, () -> jwtService.parseAndValidate(tampered));

        // Malformed token must fail
        assertThrows(BadCredentialsException.class, () -> jwtService.parseAndValidate("not.a.jwt"));

        // Different issuer/audience must fail
        AuthSecurityProperties otherIssuer = new AuthSecurityProperties();
        otherIssuer.getJwt().setIssuer("wrong-issuer");
        otherIssuer.getJwt().setAudience("algoforge-api");
        otherIssuer.getJwt().setSigningSecret(secret);
        assertThrows(
            BadCredentialsException.class,
            () -> new JwtTokenService(otherIssuer, mutableClock).parseAndValidate(issued.token())
        );

        // Missing or weak signing secret must fail loudly without fallback defaults
        AuthSecurityProperties weakProps = new AuthSecurityProperties();
        weakProps.getJwt().setSigningSecret("too-short");
        assertThrows(
            IllegalStateException.class,
            () -> new JwtTokenService(weakProps, mutableClock).issueAccessToken(userUuid, "s1", List.of())
        );

        // Expired token must fail after TTL
        currentInstant.set(t0.plusSeconds(125L));
        assertThrows(BadCredentialsException.class, () -> jwtService.parseAndValidate(issued.token()));
    }

    @Test
    void shouldRedactPasswordsAndTokensInDtoToString() {
        var reg = new RegisterRequest("u@algoforge.test", "user_one", "MyVerySecretPass123", "User One", "Asia/Kolkata");
        var login = new LoginRequest("user_one", "MyVerySecretPass123");
        var refresh = new RefreshTokenRequest("raw-refresh-secret-token-value");
        var logout = new LogoutRequest("raw-refresh-secret-token-value");
        var resp = new AuthTokensResponse("Bearer", "jwt.secret.token", Instant.now(), "raw.refresh", Instant.now(), "s", "r", null);

        assertFalse(reg.toString().contains("MyVerySecretPass123"));
        assertFalse(login.toString().contains("MyVerySecretPass123"));
        assertFalse(refresh.toString().contains("raw-refresh-secret-token-value"));
        assertFalse(logout.toString().contains("raw-refresh-secret-token-value"));
        assertFalse(resp.toString().contains("jwt.secret.token"));
        assertFalse(resp.toString().contains("raw.refresh"));
    }
}
