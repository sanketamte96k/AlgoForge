package com.algoforge.service.identity;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.identity.AuthTransactionService.FailureReason;
import com.algoforge.service.identity.AuthTransactionService.LoginOutcome;
import com.algoforge.service.identity.AuthTransactionService.RefreshOutcome;
import com.algoforge.service.identity.AuthTransactionService.TokenLookupIds;
import com.algoforge.service.identity.JwtTokenService.VerifiedJwtClaims;
import com.algoforge.service.identity.dto.AuthTokensResponse;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import com.algoforge.service.identity.dto.LoginRequest;
import com.algoforge.service.identity.dto.LogoutRequest;
import com.algoforge.service.identity.dto.RefreshTokenRequest;
import com.algoforge.service.identity.dto.RegisterRequest;
import com.algoforge.service.identity.dto.UserSessionResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Identity authentication orchestration facade separating committed failure/audit persistence
 * ({@link AuthTransactionService}) from HTTP-safe authentication exceptions.
 */
@Service
public class AuthService {

    private final AuthTransactionService txService;
    private final UserRepository userRepository;
    private final UserSessionRepository userSessionRepository;
    private final RbacService rbacService;
    private final Clock utcClock;

    public AuthService(
        AuthTransactionService txService,
        UserRepository userRepository,
        UserSessionRepository userSessionRepository,
        RbacService rbacService,
        Clock utcClock
    ) {
        this.txService = txService;
        this.userRepository = userRepository;
        this.userSessionRepository = userSessionRepository;
        this.rbacService = rbacService;
        this.utcClock = utcClock;
    }

    public UserProfileResponse register(RegisterRequest request, String sourceIp, String correlationId) {
        return txService.registerTx(request, sourceIp, correlationId);
    }

    public AuthTokensResponse login(
        LoginRequest request,
        String sourceIp,
        String userAgent,
        String correlationId
    ) {
        LoginOutcome outcome = txService.loginTx(
            request.identifier(),
            request.password(),
            sourceIp,
            userAgent,
            correlationId
        );
        if (outcome.authenticated()) {
            return outcome.tokens();
        }
        throw switch (outcome.failureReason()) {
            case INVALID_CREDENTIALS -> new BadCredentialsException("Invalid credentials.");
            case ACCOUNT_LOCKED -> new UnauthorizedOperationException(
                "ACCOUNT_LOCKED",
                "Account is temporarily or administratively locked."
            );
            case ACCOUNT_DISABLED -> new UnauthorizedOperationException(
                "ACCOUNT_DISABLED",
                "Account is not active for authentication."
            );
            default -> new BadCredentialsException("Authentication failed.");
        };
    }

    public AuthTokensResponse refresh(
        RefreshTokenRequest request,
        String sourceIp,
        String correlationId
    ) {
        String tokenHash = TokenCryptoSupport.sha256Hex(request.refreshToken());
        Optional<TokenLookupIds> lookup = txService.lookupRefreshTokenIds(tokenHash);
        if (lookup.isEmpty()) {
            txService.recordUnknownRefreshFailure(sourceIp, correlationId);
            throw new BadCredentialsException("Invalid or expired refresh token.");
        }

        RefreshOutcome outcome = txService.rotateRefreshTokenTx(
            lookup.get().userId(),
            lookup.get().sessionId(),
            tokenHash,
            sourceIp,
            correlationId
        );
        if (outcome.rotated()) {
            return outcome.tokens();
        }
        throw switch (outcome.failureReason()) {
            case REFRESH_TOKEN_REUSE -> new UnauthorizedOperationException(
                "REFRESH_TOKEN_REUSE_DETECTED",
                "Refresh token reuse detected; token family and session have been revoked."
            );
            case ACCOUNT_DISABLED, ACCOUNT_LOCKED -> new UnauthorizedOperationException(
                "ACCOUNT_DISABLED",
                "Account is not active for token refresh."
            );
            default -> new BadCredentialsException("Invalid or expired refresh token.");
        };
    }

    public void logout(
        AuthenticatedUserPrincipal principal,
        LogoutRequest request,
        String sourceIp,
        String correlationId
    ) {
        String optionalRefreshHash = (request != null && request.refreshToken() != null && !request.refreshToken().isBlank())
            ? TokenCryptoSupport.sha256Hex(request.refreshToken())
            : null;
        txService.logoutSessionTx(
            principal.userId(),
            principal.sessionJti(),
            optionalRefreshHash,
            sourceIp,
            correlationId
        );
    }

    @Transactional(readOnly = true)
    public UserProfileResponse getCurrentUserProfile(Long userId) {
        UserEntity user = userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("Authenticated user record was not found."));
        return IdentityMappingHelper.toUserProfile(user, rbacService.loadRolesAndPermissions(user.getId()));
    }

    @Transactional(readOnly = true)
    public PagedData<UserSessionResponse> listActiveSessions(Long userId, Pageable pageable) {
        Slice<UserSessionEntity> slice =
            userSessionRepository.findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfterOrderByExpiresAtUtcDescIdDesc(
                userId,
                utcClock.instant(),
                pageable
            );
        return PagedData.fromSlice(slice, IdentityMappingHelper::toSessionResponse);
    }

    @Transactional(readOnly = true)
    public AuthenticatedUserPrincipal resolveActivePrincipal(VerifiedJwtClaims claims) {
        Instant now = utcClock.instant();
        UserEntity user = userRepository.findByExternalUuid(claims.userExternalUuid())
            .orElseThrow(() -> new BadCredentialsException("Authenticated user not found."));
        if (user.getAccountStatus() != AccountStatus.ACTIVE) {
            throw new BadCredentialsException("Authenticated account is not active.");
        }

        UserSessionEntity session = userSessionRepository.findBySessionJti(claims.sessionJti())
            .orElseThrow(() -> new BadCredentialsException("Authenticated session not found."));
        if (!session.getUser().getId().equals(user.getId())
            || session.getRevokedAtUtc() != null
            || !session.getExpiresAtUtc().isAfter(now)) {
            throw new BadCredentialsException("Authenticated session has been revoked or expired.");
        }

        List<GrantedAuthority> authorities = rbacService.loadAuthoritiesForUser(user.getId());
        return new AuthenticatedUserPrincipal(
            user.getId(),
            user.getExternalUuid(),
            user.getUsername(),
            session.getSessionJti(),
            authorities
        );
    }
}
