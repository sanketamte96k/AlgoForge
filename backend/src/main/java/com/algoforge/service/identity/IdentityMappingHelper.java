package com.algoforge.service.identity;

import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.service.identity.RbacService.RoleAndPermissionSnapshot;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import com.algoforge.service.identity.dto.UserSessionResponse;

/** Explicit DTO mapper for identity entities (never returns JPA entities directly). */
final class IdentityMappingHelper {

    private IdentityMappingHelper() {
    }

    static UserProfileResponse toUserProfile(UserEntity user, RoleAndPermissionSnapshot rbac) {
        return new UserProfileResponse(
            MappingSupport.toUuidString(user.getExternalUuid()),
            user.getEmail(),
            user.getUsername(),
            user.getDisplayName(),
            user.getPreferredTimezone(),
            MappingSupport.toEnumName(user.getAccountStatus()),
            rbac.roles(),
            rbac.permissions(),
            MappingSupport.preserveUtc(user.getLastLoginAtUtc()),
            MappingSupport.preserveUtc(user.getCreatedAtUtc())
        );
    }

    static UserSessionResponse toSessionResponse(UserSessionEntity session) {
        return new UserSessionResponse(
            MappingSupport.toUuidString(session.getExternalUuid()),
            Boolean.TRUE.equals(session.getTwoFaVerified()),
            session.getIpAddress(),
            MappingSupport.preserveUtc(session.getExpiresAtUtc()),
            MappingSupport.preserveUtc(session.getCreatedAtUtc())
        );
    }
}
