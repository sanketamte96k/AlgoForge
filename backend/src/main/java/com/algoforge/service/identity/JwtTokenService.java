package com.algoforge.service.identity;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.AuthSecurityProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Service;

/**
 * Issues and validates HS256 JWT access tokens with strict issuer, audience, signature,
 * and UTC expiry verification via JJWT 0.12.x. Signing key material is read exclusively from
 * configured environment properties.
 */
@Service
public class JwtTokenService {

    private static final int MIN_HMAC_KEY_BYTES = 32;

    private final AuthSecurityProperties properties;
    private final Clock utcClock;

    public JwtTokenService(AuthSecurityProperties properties, Clock utcClock) {
        this.properties = properties;
        this.utcClock = utcClock;
    }

    public IssuedJwt issueAccessToken(
        UUID userExternalUuid,
        String sessionJti,
        List<String> roleCodes
    ) {
        SecretKey key = resolveSigningKey();
        Instant issuedAt = utcClock.instant();
        Instant expiresAt = issuedAt.plusSeconds(properties.getJwt().getAccessTokenTtlSeconds());
        String jti = UuidV7Generator.generate().toString();

        String token = Jwts.builder()
            .issuer(properties.getJwt().getIssuer())
            .audience().add(properties.getJwt().getAudience()).and()
            .subject(userExternalUuid.toString())
            .id(jti)
            .issuedAt(Date.from(issuedAt))
            .expiration(Date.from(expiresAt))
            .claim("sid", sessionJti)
            .claim("roles", List.copyOf(roleCodes))
            .signWith(key, Jwts.SIG.HS256)
            .compact();

        return new IssuedJwt(token, expiresAt, jti);
    }

    public VerifiedJwtClaims parseAndValidate(String token) {
        if (token == null || token.isBlank()) {
            throw new BadCredentialsException("Bearer access token is missing.");
        }
        try {
            SecretKey key = resolveSigningKey();
            Claims claims = Jwts.parser()
                .verifyWith(key)
                .requireIssuer(properties.getJwt().getIssuer())
                .requireAudience(properties.getJwt().getAudience())
                .clock(() -> Date.from(utcClock.instant()))
                .build()
                .parseSignedClaims(token)
                .getPayload();

            String subject = claims.getSubject();
            String sessionJti = claims.get("sid", String.class);
            if (subject == null || subject.isBlank() || sessionJti == null || sessionJti.isBlank()) {
                throw new BadCredentialsException("Access token is missing required identity claims.");
            }
            UUID userUuid = UUID.fromString(subject);
            Instant expiresAt = claims.getExpiration().toInstant();
            return new VerifiedJwtClaims(userUuid, sessionJti, claims.getId(), expiresAt);
        } catch (JwtException | IllegalArgumentException ex) {
            throw new BadCredentialsException("Invalid or expired access token.", ex);
        }
    }

    private SecretKey resolveSigningKey() {
        String rawSecret = properties.getJwt().getSigningSecret();
        if (rawSecret == null || rawSecret.isBlank()) {
            throw new IllegalStateException(
                "JWT signing secret is not configured; set JWT_SECRET (>= 32 bytes)."
            );
        }
        byte[] keyBytes = rawSecret.getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < MIN_HMAC_KEY_BYTES) {
            throw new IllegalStateException(
                "JWT signing secret must be at least 32 bytes (256 bits) for HS256."
            );
        }
        return Keys.hmacShaKeyFor(keyBytes);
    }

    public record IssuedJwt(String token, Instant expiresAtUtc, String jti) {
        @Override
        public String toString() {
            return "IssuedJwt{token=[REDACTED], jti='" + jti + "', expiresAtUtc=" + expiresAtUtc + "}";
        }
    }

    public record VerifiedJwtClaims(
        UUID userExternalUuid,
        String sessionJti,
        String tokenJti,
        Instant expiresAtUtc
    ) {
    }
}
