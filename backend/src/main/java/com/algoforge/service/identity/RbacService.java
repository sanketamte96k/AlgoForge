package com.algoforge.service.identity;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.mapping.MappingSupport;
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
import com.algoforge.repository.PermissionRepository;
import com.algoforge.repository.RefreshTokenRepository;
import com.algoforge.repository.RolePermissionRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.identity.dto.RbacDtos.PermissionCatalogResponse;
import com.algoforge.service.identity.dto.RbacDtos.RoleCatalogResponse;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Database-backed RBAC resolution and role-governance service. Enforces least-privilege role
 * assignment/revocation, blocks self-escalation, validates active account state, and invalidates
 * target sessions/refresh tokens immediately upon authorization changes.
 */
@Service
public class RbacService {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PermissionRepository permissionRepository;
    private final UserRoleRepository userRoleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final UserSessionRepository userSessionRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final SecurityAuditService securityAuditService;
    private final AuthSecurityProperties properties;
    private final Clock utcClock;

    public RbacService(
        UserRepository userRepository,
        RoleRepository roleRepository,
        PermissionRepository permissionRepository,
        UserRoleRepository userRoleRepository,
        RolePermissionRepository rolePermissionRepository,
        UserSessionRepository userSessionRepository,
        RefreshTokenRepository refreshTokenRepository,
        SecurityAuditService securityAuditService,
        AuthSecurityProperties properties,
        Clock utcClock
    ) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.userRoleRepository = userRoleRepository;
        this.rolePermissionRepository = rolePermissionRepository;
        this.userSessionRepository = userSessionRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.securityAuditService = securityAuditService;
        this.properties = properties;
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    public RoleAndPermissionSnapshot loadRolesAndPermissions(Long userId) {
        List<String> roleCodes = userRoleRepository.findRoleCodesByUserId(userId);
        List<String> permCodes = rolePermissionRepository.findPermissionCodesByUserId(userId);
        return new RoleAndPermissionSnapshot(List.copyOf(roleCodes), List.copyOf(permCodes));
    }

    @Transactional(readOnly = true)
    public List<GrantedAuthority> loadAuthoritiesForUser(Long userId) {
        RoleAndPermissionSnapshot snapshot = loadRolesAndPermissions(userId);
        Set<GrantedAuthority> authorities = new LinkedHashSet<>();
        for (String roleCode : snapshot.roles()) {
            authorities.add(new SimpleGrantedAuthority("ROLE_" + roleCode));
        }
        for (String permCode : snapshot.permissions()) {
            authorities.add(new SimpleGrantedAuthority(permCode));
        }
        return List.copyOf(authorities);
    }

    @Transactional(readOnly = true)
    public RoleEntity resolveDefaultRegistrationRole() {
        String configuredRole = properties.getRegistration().getDefaultRole();
        String normalized = configuredRole == null ? "" : configuredRole.trim().toUpperCase(Locale.ROOT);
        if (!RbacConstants.ALLOWED_SELF_REGISTRATION_ROLES.contains(normalized)) {
            throw new BusinessRuleViolationException(
                "PRIVILEGED_REGISTRATION_ROLE_FORBIDDEN",
                "Self-registration may only assign a non-privileged default role."
            );
        }
        return roleRepository.findByRoleCode(normalized)
            .orElseThrow(() -> new BusinessRuleViolationException(
                "DEFAULT_ROLE_NOT_SEEDED",
                "Configured default role is not initialized in the RBAC catalog."
            ));
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('USER_READ')")
    public List<RoleCatalogResponse> listRolesCatalog() {
        return roleRepository.findAllByOrderByIdAsc().stream()
            .map(role -> new RoleCatalogResponse(
                MappingSupport.toUuidString(role.getExternalUuid()),
                role.getRoleCode(),
                role.getRoleName(),
                role.getDescription(),
                Boolean.TRUE.equals(role.getIsSystemRole()),
                rolePermissionRepository.findPermissionCodesByRoleId(role.getId())
            ))
            .toList();
    }

    @Transactional(readOnly = true)
    @PreAuthorize("hasAuthority('USER_READ')")
    public List<PermissionCatalogResponse> listPermissionsCatalog() {
        return permissionRepository.findAllByOrderByCategoryAscPermCodeAsc().stream()
            .map(p -> new PermissionCatalogResponse(
                MappingSupport.toUuidString(p.getExternalUuid()),
                p.getPermCode(),
                p.getCategory(),
                p.getDescription()
            ))
            .toList();
    }

    @Transactional
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public RoleAndPermissionSnapshot assignRole(
        UUID targetUserUuid,
        String requestedRoleCode,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String roleCode = normalizeRoleCode(requestedRoleCode);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Acting administrator account was not found."));
        UserEntity target = userRepository.findByExternalUuidForUpdate(targetUserUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Target user was not found."));

        if (actor.getId().equals(target.getId())) {
            throw new UnauthorizedOperationException(
                "SELF_ROLE_ASSIGNMENT_FORBIDDEN",
                "Users cannot assign roles to their own account."
            );
        }
        if (target.getAccountStatus() == AccountStatus.DISABLED) {
            throw new BusinessRuleViolationException(
                "DISABLED_ACCOUNT_ROLE_MUTATION_FORBIDDEN",
                "Cannot assign roles to a disabled user account."
            );
        }

        RoleEntity role = roleRepository.findByRoleCode(roleCode)
            .orElseThrow(() -> new ResourceNotFoundException("Requested RBAC role was not found."));

        List<String> beforeRoles = userRoleRepository.findRoleCodesByUserId(target.getId());
        UserRoleId id = new UserRoleId(target.getId(), role.getId());
        if (!userRoleRepository.existsById(id)) {
            UserRoleEntity grant = new UserRoleEntity();
            grant.setId(id);
            grant.setUser(target);
            grant.setRole(role);
            grant.setGrantedBy(actor);
            grant.setGrantedAtUtc(utcClock.instant());
            userRoleRepository.saveAndFlush(grant);

            int revokedSessions = invalidateTargetSessionsAndRefreshTokens(target.getId());
            List<String> afterRoles = userRoleRepository.findRoleCodesByUserId(target.getId());

            securityAuditService.recordSecurityAndAudit(
                actor,
                AuditActorType.USER,
                null,
                "RBAC_ROLE_ASSIGNED",
                RbacConstants.PRIVILEGED_ROLES.contains(roleCode)
                    ? SecurityEventSeverity.WARNING
                    : SecurityEventSeverity.INFO,
                SecurityEventOutcome.SUCCESS,
                "User",
                target.getExternalUuid().toString(),
                "Assigned role " + roleCode + " to user " + target.getUsername()
                    + " and invalidated " + revokedSessions + " active session(s)",
                Map.of("roles", beforeRoles),
                Map.of("roles", afterRoles, "invalidatedSessions", revokedSessions),
                sourceIp,
                correlationId
            );
        }
        return loadRolesAndPermissions(target.getId());
    }

    @Transactional
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public RoleAndPermissionSnapshot revokeRole(
        UUID targetUserUuid,
        String requestedRoleCode,
        Long actorUserId,
        String sourceIp,
        String correlationId
    ) {
        String roleCode = normalizeRoleCode(requestedRoleCode);
        UserEntity actor = userRepository.findById(actorUserId)
            .orElseThrow(() -> new UnauthorizedOperationException("Acting administrator account was not found."));
        UserEntity target = userRepository.findByExternalUuidForUpdate(targetUserUuid)
            .orElseThrow(() -> new ResourceNotFoundException("Target user was not found."));

        if (actor.getId().equals(target.getId())) {
            throw new UnauthorizedOperationException(
                "SELF_ROLE_REVOCATION_FORBIDDEN",
                "Users cannot revoke roles from their own account."
            );
        }

        RoleEntity role = roleRepository.findByRoleCode(roleCode)
            .orElseThrow(() -> new ResourceNotFoundException("Requested RBAC role was not found."));

        UserRoleId id = new UserRoleId(target.getId(), role.getId());
        if (!userRoleRepository.existsById(id)) {
            throw new ResourceNotFoundException("Target user does not hold role " + roleCode + ".");
        }

        List<String> beforeRoles = userRoleRepository.findRoleCodesByUserId(target.getId());
        userRoleRepository.deleteById(id);
        userRoleRepository.flush();

        // Authorization downgrade policy: revoke all active sessions & refresh tokens immediately.
        int revokedSessions = invalidateTargetSessionsAndRefreshTokens(target.getId());
        List<String> afterRoles = userRoleRepository.findRoleCodesByUserId(target.getId());

        securityAuditService.recordSecurityAndAudit(
            actor,
            AuditActorType.USER,
            null,
            "RBAC_ROLE_REVOKED",
            SecurityEventSeverity.WARNING,
            SecurityEventOutcome.SUCCESS,
            "User",
            target.getExternalUuid().toString(),
            "Revoked role " + roleCode + " from user " + target.getUsername()
                + " and invalidated " + revokedSessions + " active session(s)",
            Map.of("roles", beforeRoles),
            Map.of("roles", afterRoles, "invalidatedSessions", revokedSessions),
            sourceIp,
            correlationId
        );
        return loadRolesAndPermissions(target.getId());
    }

    /**
     * Enforces canonical lock order ({@code users -> user_sessions -> refresh_tokens(id ASC)})
     * after target user row lock has already been acquired.
     */
    private int invalidateTargetSessionsAndRefreshTokens(Long targetUserId) {
        Instant now = utcClock.instant();
        List<UserSessionEntity> sessions =
            userSessionRepository.findActiveByUserIdForUpdateOrderByIdAsc(targetUserId);
        for (UserSessionEntity s : sessions) {
            s.setRevokedAtUtc(now);
        }
        if (!sessions.isEmpty()) {
            userSessionRepository.saveAll(sessions);
        }

        List<RefreshTokenEntity> tokens =
            refreshTokenRepository.findActiveByUserIdForUpdateOrderByIdAsc(targetUserId);
        for (RefreshTokenEntity rt : tokens) {
            rt.setRevokedAtUtc(now);
        }
        if (!tokens.isEmpty()) {
            refreshTokenRepository.saveAll(tokens);
        }
        return sessions.size();
    }

    private static String normalizeRoleCode(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            throw new BusinessRuleViolationException("INVALID_ROLE_CODE", "roleCode must not be blank.");
        }
        return roleCode.trim().toUpperCase(Locale.ROOT);
    }

    public record RoleAndPermissionSnapshot(List<String> roles, List<String> permissions) {
    }
}
