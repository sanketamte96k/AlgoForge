package com.algoforge.service.identity;

import com.algoforge.common.exception.DuplicateResourceException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.AuthSecurityProperties;
import com.algoforge.entity.RefreshTokenEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.RefreshTokenRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.JwtTokenService.IssuedJwt;
import com.algoforge.service.identity.RbacService.RoleAndPermissionSnapshot;
import com.algoforge.service.identity.dto.AuthTokensResponse;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import com.algoforge.service.identity.dto.RegisterRequest;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Transactional identity persistence boundary enforcing canonical lock ordering
 * ({@code users -> user_sessions -> refresh_tokens(id ASC)}) and committed audit trails
 * for failed logins, lockouts, and refresh-token reuse detection.
 */
@Service
public class AuthTransactionService {

    /**
     * Dummy BCrypt hash used exclusively to keep failed-login CPU timing comparable
     * when a principal does not exist.
     */
    private static final String DUMMY_BCRYPT_HASH = new BCryptPasswordEncoder(10)
        .encode("dummy-constant-time-verification-secret");

    private final UserRepository userRepository;
    private final UserRoleRepository userRoleRepository;
    private final UserSessionRepository userSessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RbacService rbacService;
    private final JwtTokenService jwtTokenService;
    private final SecurityAuditService securityAuditService;
    private final PasswordEncoder passwordEncoder;
    private final AuthSecurityProperties properties;
    private final Clock utcClock;

    public AuthTransactionService(
        UserRepository userRepository,
        UserRoleRepository userRoleRepository,
        UserSessionRepository userSessionRepository,
        RefreshTokenRepository refreshTokenRepository,
        RbacService rbacService,
        JwtTokenService jwtTokenService,
        SecurityAuditService securityAuditService,
        PasswordEncoder passwordEncoder,
        AuthSecurityProperties properties,
        Clock utcClock
    ) {
        this.userRepository = userRepository;
        this.userRoleRepository = userRoleRepository;
        this.userSessionRepository = userSessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.rbacService = rbacService;
        this.jwtTokenService = jwtTokenService;
        this.securityAuditService = securityAuditService;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.utcClock = utcClock;
    }

    @Transactional
    public UserProfileResponse registerTx(RegisterRequest request, String sourceIp, String correlationId) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        String normalizedUsername = request.username().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByEmail(normalizedEmail) || userRepository.existsByUsername(normalizedUsername)) {
            throw new DuplicateResourceException("An account with the provided email or username already exists.");
        }

        RoleEntity defaultRole = rbacService.resolveDefaultRegistrationRole();

        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setEmail(normalizedEmail);
        user.setUsername(normalizedUsername);
        user.setPasswordHash(passwordEncoder.encode(request.password()));
        user.setDisplayName(request.displayName().trim());
        user.setPreferredTimezone(
            (request.preferredTimezone() == null || request.preferredTimezone().isBlank())
                ? "Asia/Kolkata"
                : request.preferredTimezone().trim()
        );
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setFailedLoginAttempts(0);

        try {
            user = userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateResourceException(
                "An account with the provided email or username already exists.",
                ex
            );
        }

        UserRoleEntity userRole = new UserRoleEntity();
        userRole.setId(new UserRoleId(user.getId(), defaultRole.getId()));
        userRole.setUser(user);
        userRole.setRole(defaultRole);
        userRole.setGrantedBy(null);
        userRole.setGrantedAtUtc(utcClock.instant());
        userRoleRepository.saveAndFlush(userRole);

        RoleAndPermissionSnapshot rbac = rbacService.loadRolesAndPermissions(user.getId());
        securityAuditService.recordSecurityAndAudit(
            user,
            AuditActorType.USER,
            null,
            "USER_REGISTERED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "User",
            user.getExternalUuid().toString(),
            "Registered user account " + user.getUsername() + " with role " + defaultRole.getRoleCode(),
            null,
            Map.of(
                "externalUuid", user.getExternalUuid().toString(),
                "username", user.getUsername(),
                "assignedRole", defaultRole.getRoleCode(),
                "accountStatus", AccountStatus.ACTIVE.name()
            ),
            sourceIp,
            correlationId
        );

        return IdentityMappingHelper.toUserProfile(user, rbac);
    }

    @Transactional
    public LoginOutcome loginTx(
        String rawIdentifier,
        String rawPassword,
        String sourceIp,
        String userAgent,
        String correlationId
    ) {
        Instant now = utcClock.instant();
        String normalizedIdentifier = rawIdentifier.trim().toLowerCase(Locale.ROOT);
        Optional<UserEntity> found = userRepository.findByUsernameOrEmailForUpdate(
            normalizedIdentifier,
            normalizedIdentifier
        );

        if (found.isEmpty()) {
            passwordEncoder.matches(rawPassword, DUMMY_BCRYPT_HASH);
            securityAuditService.recordSecurityAndAudit(
                null,
                AuditActorType.SYSTEM,
                null,
                "LOGIN_FAILURE",
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.FAILURE,
                "User",
                "unknown",
                "Failed authentication attempt for unrecognized principal",
                null,
                null,
                sourceIp,
                correlationId
            );
            return LoginOutcome.failure(FailureReason.INVALID_CREDENTIALS);
        }

        UserEntity user = found.get();
        boolean passwordValid = passwordEncoder.matches(rawPassword, user.getPasswordHash());
        if (!passwordValid) {
            int nextAttempts = (user.getFailedLoginAttempts() == null ? 0 : user.getFailedLoginAttempts()) + 1;
            user.setFailedLoginAttempts(nextAttempts);
            boolean thresholdReached = nextAttempts >= properties.getLockout().getMaxFailedAttempts()
                && user.getAccountStatus() == AccountStatus.ACTIVE;
            if (thresholdReached) {
                user.setAccountStatus(AccountStatus.LOCKED);
                user.setLockedUntilUtc(
                    now.plusSeconds(properties.getLockout().getLockDurationMinutes() * 60L)
                );
            }
            userRepository.saveAndFlush(user);

            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                null,
                thresholdReached ? "ACCOUNT_LOCKED" : "LOGIN_FAILURE",
                thresholdReached ? SecurityEventSeverity.CRITICAL : SecurityEventSeverity.WARNING,
                thresholdReached ? SecurityEventOutcome.BLOCKED : SecurityEventOutcome.FAILURE,
                "User",
                user.getExternalUuid().toString(),
                thresholdReached
                    ? "Account temporarily locked after repeated invalid login attempts"
                    : "Invalid login credentials",
                null,
                Map.of("failedLoginAttempts", nextAttempts, "accountStatus", user.getAccountStatus().name()),
                sourceIp,
                correlationId
            );
            return LoginOutcome.failure(FailureReason.INVALID_CREDENTIALS);
        }

        if (user.getAccountStatus() == AccountStatus.LOCKED) {
            Instant lockedUntil = user.getLockedUntilUtc();
            if (lockedUntil != null && !lockedUntil.isAfter(now)) {
                user.setAccountStatus(AccountStatus.ACTIVE);
                user.setLockedUntilUtc(null);
                user.setFailedLoginAttempts(0);
            } else {
                securityAuditService.recordSecurityAndAudit(
                    user,
                    AuditActorType.USER,
                    null,
                    "LOGIN_BLOCKED",
                    SecurityEventSeverity.WARNING,
                    SecurityEventOutcome.BLOCKED,
                    "User",
                    user.getExternalUuid().toString(),
                    "Blocked login attempt for locked account",
                    null,
                    Map.of("accountStatus", AccountStatus.LOCKED.name()),
                    sourceIp,
                    correlationId
                );
                return LoginOutcome.failure(FailureReason.ACCOUNT_LOCKED);
            }
        }

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                null,
                "LOGIN_BLOCKED",
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.BLOCKED,
                "User",
                user.getExternalUuid().toString(),
                "Blocked login attempt for non-active account status " + user.getAccountStatus().name(),
                null,
                Map.of("accountStatus", user.getAccountStatus().name()),
                sourceIp,
                correlationId
            );
            return LoginOutcome.failure(FailureReason.ACCOUNT_DISABLED);
        }

        user.setFailedLoginAttempts(0);
        user.setLockedUntilUtc(null);
        user.setLastLoginAtUtc(now);
        user = userRepository.saveAndFlush(user);

        Instant refreshExpiresAt = now.plusSeconds(properties.getRefreshToken().getTtlSeconds());
        UserSessionEntity session = new UserSessionEntity();
        session.setExternalUuid(UuidV7Generator.generate());
        session.setUser(user);
        session.setSessionJti(UuidV7Generator.generate().toString());
        session.setTwoFaVerified(Boolean.FALSE);
        session.setIpAddress(normalizeIp(sourceIp));
        session.setUserAgentHash(TokenCryptoSupport.sha256Hex(userAgent == null ? "unknown" : userAgent));
        session.setExpiresAtUtc(refreshExpiresAt);
        session = userSessionRepository.saveAndFlush(session);

        String rawRefreshToken = TokenCryptoSupport.generateOpaqueToken();
        String tokenFamilyId = UuidV7Generator.generate().toString();
        RefreshTokenEntity refreshToken = new RefreshTokenEntity();
        refreshToken.setExternalUuid(UuidV7Generator.generate());
        refreshToken.setUser(user);
        refreshToken.setUserSession(session);
        refreshToken.setTokenHash(TokenCryptoSupport.sha256Hex(rawRefreshToken));
        refreshToken.setTokenFamilyId(tokenFamilyId);
        refreshToken.setExpiresAtUtc(refreshExpiresAt);
        refreshToken = refreshTokenRepository.saveAndFlush(refreshToken);

        RoleAndPermissionSnapshot rbac = rbacService.loadRolesAndPermissions(user.getId());
        IssuedJwt accessJwt = jwtTokenService.issueAccessToken(
            user.getExternalUuid(),
            session.getSessionJti(),
            rbac.roles()
        );

        securityAuditService.recordSecurityAndAudit(
            user,
            AuditActorType.USER,
            session,
            "LOGIN_SUCCESS",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "UserSession",
            session.getExternalUuid().toString(),
            "Authenticated user session started for " + user.getUsername(),
            null,
            Map.of(
                "sessionExternalUuid", session.getExternalUuid().toString(),
                "refreshTokenExternalUuid", refreshToken.getExternalUuid().toString()
            ),
            sourceIp,
            correlationId
        );

        AuthTokensResponse payload = new AuthTokensResponse(
            "Bearer",
            accessJwt.token(),
            accessJwt.expiresAtUtc(),
            rawRefreshToken,
            refreshToken.getExpiresAtUtc(),
            session.getExternalUuid().toString(),
            refreshToken.getExternalUuid().toString(),
            IdentityMappingHelper.toUserProfile(user, rbac)
        );
        return LoginOutcome.success(payload);
    }

    @Transactional(readOnly = true)
    public Optional<TokenLookupIds> lookupRefreshTokenIds(String tokenHash) {
        return refreshTokenRepository.findByTokenHash(tokenHash)
            .map(rt -> new TokenLookupIds(rt.getUser().getId(), rt.getUserSession().getId()));
    }

    @Transactional
    public RefreshOutcome rotateRefreshTokenTx(
        Long userId,
        Long sessionId,
        String tokenHash,
        String sourceIp,
        String correlationId
    ) {
        Instant now = utcClock.instant();
        // Canonical lock order: users -> user_sessions -> refresh_tokens (id ASC).
        UserEntity user = userRepository.findByIdForUpdate(userId).orElse(null);
        UserSessionEntity session = userSessionRepository.findByIdForUpdate(sessionId).orElse(null);
        RefreshTokenEntity currentToken = refreshTokenRepository.findByTokenHashForUpdate(tokenHash).orElse(null);

        if (user == null || session == null || currentToken == null) {
            recordUnknownRefreshFailure(sourceIp, correlationId);
            return RefreshOutcome.failure(FailureReason.INVALID_REFRESH_TOKEN);
        }

        if (currentToken.getReplacedBy() != null) {
            revokeFamilyAndSessionOnReuse(user, session, currentToken.getTokenFamilyId(), now, sourceIp, correlationId);
            return RefreshOutcome.failure(FailureReason.REFRESH_TOKEN_REUSE);
        }

        if (currentToken.getRevokedAtUtc() != null) {
            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                session,
                "REFRESH_REVOKED_REJECTED",
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.BLOCKED,
                "RefreshToken",
                currentToken.getExternalUuid().toString(),
                "Rejected already-revoked refresh token",
                null,
                null,
                sourceIp,
                correlationId
            );
            return RefreshOutcome.failure(FailureReason.INVALID_REFRESH_TOKEN);
        }

        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            revokeFamilyTokensOnly(currentToken.getTokenFamilyId(), now);
            session.setRevokedAtUtc(now);
            userSessionRepository.saveAndFlush(session);
            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                session,
                "REFRESH_BLOCKED",
                SecurityEventSeverity.WARNING,
                SecurityEventOutcome.BLOCKED,
                "RefreshToken",
                currentToken.getExternalUuid().toString(),
                "Blocked refresh for non-active user account",
                null,
                Map.of("accountStatus", user.getAccountStatus().name()),
                sourceIp,
                correlationId
            );
            return RefreshOutcome.failure(FailureReason.ACCOUNT_DISABLED);
        }

        if (session.getRevokedAtUtc() != null
            || !session.getExpiresAtUtc().isAfter(now)
            || !currentToken.getExpiresAtUtc().isAfter(now)) {
            currentToken.setRevokedAtUtc(now);
            refreshTokenRepository.saveAndFlush(currentToken);
            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                session,
                "REFRESH_EXPIRED",
                SecurityEventSeverity.INFO,
                SecurityEventOutcome.FAILURE,
                "RefreshToken",
                currentToken.getExternalUuid().toString(),
                "Rejected expired or revoked-session refresh token",
                null,
                null,
                sourceIp,
                correlationId
            );
            return RefreshOutcome.failure(FailureReason.INVALID_REFRESH_TOKEN);
        }

        String nextRawRefresh = TokenCryptoSupport.generateOpaqueToken();
        Instant nextRefreshExpiry = now.plusSeconds(properties.getRefreshToken().getTtlSeconds());
        RefreshTokenEntity nextToken = new RefreshTokenEntity();
        nextToken.setExternalUuid(UuidV7Generator.generate());
        nextToken.setUser(user);
        nextToken.setUserSession(session);
        nextToken.setTokenHash(TokenCryptoSupport.sha256Hex(nextRawRefresh));
        nextToken.setTokenFamilyId(currentToken.getTokenFamilyId());
        nextToken.setExpiresAtUtc(nextRefreshExpiry);
        nextToken = refreshTokenRepository.saveAndFlush(nextToken);

        currentToken.setReplacedBy(nextToken);
        currentToken.setRevokedAtUtc(now);
        refreshTokenRepository.saveAndFlush(currentToken);

        session.setExpiresAtUtc(nextRefreshExpiry);
        userSessionRepository.saveAndFlush(session);

        RoleAndPermissionSnapshot rbac = rbacService.loadRolesAndPermissions(user.getId());
        IssuedJwt nextAccessJwt = jwtTokenService.issueAccessToken(
            user.getExternalUuid(),
            session.getSessionJti(),
            rbac.roles()
        );

        securityAuditService.recordSecurityAndAudit(
            user,
            AuditActorType.USER,
            session,
            "TOKEN_REFRESHED",
            SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS,
            "RefreshToken",
            nextToken.getExternalUuid().toString(),
            "Rotated refresh token safely within token family",
            Map.of("previousTokenUuid", currentToken.getExternalUuid().toString()),
            Map.of("nextTokenUuid", nextToken.getExternalUuid().toString()),
            sourceIp,
            correlationId
        );

        AuthTokensResponse payload = new AuthTokensResponse(
            "Bearer",
            nextAccessJwt.token(),
            nextAccessJwt.expiresAtUtc(),
            nextRawRefresh,
            nextToken.getExpiresAtUtc(),
            session.getExternalUuid().toString(),
            nextToken.getExternalUuid().toString(),
            IdentityMappingHelper.toUserProfile(user, rbac)
        );
        return RefreshOutcome.success(payload);
    }

    @Transactional
    public void recordUnknownRefreshFailure(String sourceIp, String correlationId) {
        securityAuditService.recordSecurityAndAudit(
            null,
            AuditActorType.SYSTEM,
            null,
            "REFRESH_FAILURE",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.FAILURE,
            "RefreshToken",
            "unknown",
            "Rejected unrecognized refresh token",
            null,
            null,
            sourceIp,
            correlationId
        );
    }

    @Transactional
    public void logoutSessionTx(
        Long userId,
        String sessionJti,
        String optionalRefreshTokenHash,
        String sourceIp,
        String correlationId
    ) {
        Instant now = utcClock.instant();
        UserEntity user = userRepository.findByIdForUpdate(userId).orElse(null);
        UserSessionEntity session = sessionJti == null
            ? null
            : userSessionRepository.findBySessionJtiForUpdate(sessionJti).orElse(null);

        if (session != null && session.getRevokedAtUtc() == null) {
            session.setRevokedAtUtc(now);
            userSessionRepository.saveAndFlush(session);
        }

        if (session != null) {
            List<RefreshTokenEntity> activeSessionTokens =
                refreshTokenRepository.findActiveByUserSessionIdForUpdateOrderByIdAsc(session.getId());
            for (RefreshTokenEntity token : activeSessionTokens) {
                token.setRevokedAtUtc(now);
            }
            if (!activeSessionTokens.isEmpty()) {
                refreshTokenRepository.saveAll(activeSessionTokens);
            }
        } else if (optionalRefreshTokenHash != null) {
            refreshTokenRepository.findByTokenHashForUpdate(optionalRefreshTokenHash).ifPresent(token -> {
                if (token.getRevokedAtUtc() == null) {
                    token.setRevokedAtUtc(now);
                    refreshTokenRepository.saveAndFlush(token);
                }
            });
        }

        if (user != null) {
            securityAuditService.recordSecurityAndAudit(
                user,
                AuditActorType.USER,
                session,
                "LOGOUT",
                SecurityEventSeverity.INFO,
                SecurityEventOutcome.SUCCESS,
                "UserSession",
                session == null ? user.getExternalUuid().toString() : session.getExternalUuid().toString(),
                "Revoked authenticated session and associated active refresh tokens",
                null,
                null,
                sourceIp,
                correlationId
            );
        }
    }

    private void revokeFamilyAndSessionOnReuse(
        UserEntity user,
        UserSessionEntity session,
        String tokenFamilyId,
        Instant now,
        String sourceIp,
        String correlationId
    ) {
        revokeFamilyTokensOnly(tokenFamilyId, now);
        if (session.getRevokedAtUtc() == null) {
            session.setRevokedAtUtc(now);
            userSessionRepository.saveAndFlush(session);
        }
        securityAuditService.recordSecurityAndAudit(
            user,
            AuditActorType.SYSTEM,
            session,
            "REFRESH_TOKEN_REUSE_DETECTED",
            SecurityEventSeverity.CRITICAL,
            SecurityEventOutcome.BLOCKED,
            "RefreshTokenFamily",
            tokenFamilyId,
            "Detected reuse of already-rotated/revoked refresh token; revoked entire token family and session",
            null,
            Map.of("tokenFamilyId", tokenFamilyId, "sessionExternalUuid", session.getExternalUuid().toString()),
            sourceIp,
            correlationId
        );
    }

    private void revokeFamilyTokensOnly(String tokenFamilyId, Instant now) {
        List<RefreshTokenEntity> activeTokens =
            refreshTokenRepository.findActiveByTokenFamilyIdForUpdateOrderByIdAsc(tokenFamilyId);
        for (RefreshTokenEntity rt : activeTokens) {
            rt.setRevokedAtUtc(now);
        }
        if (!activeTokens.isEmpty()) {
            refreshTokenRepository.saveAll(activeTokens);
        }
    }

    private static String normalizeIp(String sourceIp) {
        if (sourceIp == null || sourceIp.isBlank()) {
            return "0.0.0.0";
        }
        String trimmed = sourceIp.trim();
        return trimmed.length() <= 45 ? trimmed : trimmed.substring(0, 45);
    }

    public enum FailureReason {
        INVALID_CREDENTIALS,
        ACCOUNT_LOCKED,
        ACCOUNT_DISABLED,
        INVALID_REFRESH_TOKEN,
        REFRESH_TOKEN_REUSE
    }

    public record TokenLookupIds(Long userId, Long sessionId) {
    }

    public record LoginOutcome(boolean authenticated, AuthTokensResponse tokens, FailureReason failureReason) {
        static LoginOutcome success(AuthTokensResponse tokens) {
            return new LoginOutcome(true, tokens, null);
        }

        static LoginOutcome failure(FailureReason reason) {
            return new LoginOutcome(false, null, reason);
        }
    }

    public record RefreshOutcome(boolean rotated, AuthTokensResponse tokens, FailureReason failureReason) {
        static RefreshOutcome success(AuthTokensResponse tokens) {
            return new RefreshOutcome(true, tokens, null);
        }

        static RefreshOutcome failure(FailureReason reason) {
            return new RefreshOutcome(false, null, reason);
        }
    }
}
