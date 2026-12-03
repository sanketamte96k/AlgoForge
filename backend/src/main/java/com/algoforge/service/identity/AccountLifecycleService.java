package com.algoforge.service.identity;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.RefreshTokenEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.repository.RefreshTokenRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Account lifecycle management (activation, disablement, administrative lock/unlock) preserving
 * non-destructive identity records required by audit and financial foreign keys.
 */
@Service
public class AccountLifecycleService {

    private final UserRepository userRepository;
    private final UserSessionRepository userSessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final RbacService rbacService;
    private final SecurityAuditService securityAuditService;
    private final Clock utcClock;

    public AccountLifecycleService(
        UserRepository userRepository,
        UserSessionRepository userSessionRepository,
        RefreshTokenRepository refreshTokenRepository,
        RbacService rbacService,
        SecurityAuditService securityAuditService,
        Clock utcClock
    ) {
        this.userRepository = userRepository;
        this.userSessionRepository = userSessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.rbacService = rbacService;
        this.securityAuditService = securityAuditService;
        this.utcClock = utcClock;
    }

    @Transactional
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserProfileResponse activateAccount(
        UUID targetUserUuid,
        Long actorUserId,
        String reason,
        String sourceIp,
        String correlationId
    ) {
        return transitionAccountStatus(
            targetUserUuid,
            actorUserId,
            AccountStatus.ACTIVE,
            null,
            "ACCOUNT_ACTIVATED",
            SecurityEventSeverity.INFO,
            reason,
            false,
            sourceIp,
            correlationId
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserProfileResponse disableAccount(
        UUID targetUserUuid,
        Long actorUserId,
        String reason,
        String sourceIp,
        String correlationId
    ) {
        return transitionAccountStatus(
            targetUserUuid,
            actorUserId,
            AccountStatus.DISABLED,
            null,
            "ACCOUNT_DISABLED",
            SecurityEventSeverity.WARNING,
            reason,
            true,
            sourceIp,
            correlationId
        );
    }

    @Transactional
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public UserProfileResponse lockAccount(
        UUID targetUserUuid,
        Long actorUserId,
        String reason,
        Instant lockUntilUtc,
        String sourceIp,
        String correlationId
    ) {
        if (lockUntilUtc != null && !lockUntilUtc.isAfter(utcClock.instant())) {
            throw new BusinessRuleViolationException("lockUntilUtc must be in the future.");
        }
        return transitionAccountStatus(
            targetUserUuid,
            actorUserId,
            AccountStatus.LOCKED,
            lockUntilUtc,
            "ACCOUNT_LOCKED_ADMIN",
            SecurityEventSeverity.WARNING,
            reason,
            true,
            sourceIp,
            correlationId
        );
    }

    private UserProfileResponse transitionAccountStatus(
        UUID targetUserUuid,
        Long actorUserId,
        AccountStatus nextStatus,
        Instant lockedUntilUtc,
        String eventType,
        SecurityEventSeverity severity,
        String reason,
        boolean revokeActiveSessions,
        String sourceIp,
        String correlationId
    ) {
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Acting administrator account was not found."));
        UserEntity target = userRepository.findByExternalUuidForUpdate(targetUserUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Target user was not found."));
        if (actor.getId().equals(target.getId()) && nextStatus != AccountStatus.ACTIVE) {
            throw new BusinessRuleViolationException(
                "SELF_LOCK_OR_DISABLE_FORBIDDEN",
                "Administrators cannot disable or lock their own active account."
            );
        }

        AccountStatus previousStatus = target.getAccountStatus();
        Instant now = utcClock.instant();
        if (revokeActiveSessions) {
            // Canonical lock order: users -> user_sessions -> refresh_tokens.
            List<UserSessionEntity> sessions =
                userSessionRepository.findActiveByUserIdForUpdateOrderByIdAsc(target.getId());
            for (UserSessionEntity s : sessions) {
                s.setRevokedAtUtc(now);
            }
            if (!sessions.isEmpty()) {
                userSessionRepository.saveAll(sessions);
            }
            List<RefreshTokenEntity> tokens =
                refreshTokenRepository.findActiveByUserIdForUpdateOrderByIdAsc(target.getId());
            for (RefreshTokenEntity rt : tokens) {
                rt.setRevokedAtUtc(now);
            }
            if (!tokens.isEmpty()) {
                refreshTokenRepository.saveAll(tokens);
            }
        }

        target.setAccountStatus(nextStatus);
        target.setLockedUntilUtc(lockedUntilUtc);
        if (nextStatus == AccountStatus.ACTIVE) {
            target.setFailedLoginAttempts(0);
        }
        target = userRepository.saveAndFlush(target);

        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            eventType,
            severity,
            SecurityEventOutcome.SUCCESS,
            "User",
            target.getExternalUuid().toString(),
            reason + " [" + previousStatus.name() + " -> " + nextStatus.name() + "]",
            Map.of("accountStatus", previousStatus.name()),
            Map.of("accountStatus", nextStatus.name()),
            sourceIp,
            correlationId
        );

        return IdentityMappingHelper.toUserProfile(target, rbacService.loadRolesAndPermissions(target.getId()));
    }
}
