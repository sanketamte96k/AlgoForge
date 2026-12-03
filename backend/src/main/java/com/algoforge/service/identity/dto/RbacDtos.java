package com.algoforge.service.identity.dto;

import java.util.List;

/** Read-only DTO representations of database RBAC roles and permissions. */
public final class RbacDtos {

    private RbacDtos() {
    }

    public record RoleCatalogResponse(
        String externalUuid,
        String roleCode,
        String roleName,
        String description,
        boolean systemRole,
        List<String> permissions
    ) {
        public RoleCatalogResponse {
            permissions = permissions == null ? List.of() : List.copyOf(permissions);
        }
    }

    public record PermissionCatalogResponse(
        String externalUuid,
        String permCode,
        String category,
        String description
    ) {
    }
}
