package com.algoforge.web.identity;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.service.identity.RbacService;
import com.algoforge.service.identity.dto.RbacDtos.PermissionCatalogResponse;
import com.algoforge.service.identity.dto.RbacDtos.RoleCatalogResponse;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Read-only administrative RBAC catalogue inspection endpoints. */
@RestController
@RequestMapping("/api/v1/admin/rbac")
public class RbacAdminController {

    private final RbacService rbacService;

    public RbacAdminController(RbacService rbacService) {
        this.rbacService = rbacService;
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('USER_READ')")
    public ResponseEntity<ApiResponse<List<RoleCatalogResponse>>> listRoles(HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.ok(
            rbacService.listRolesCatalog(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/permissions")
    @PreAuthorize("hasAuthority('USER_READ')")
    public ResponseEntity<ApiResponse<List<PermissionCatalogResponse>>> listPermissions(HttpServletRequest httpRequest) {
        return ResponseEntity.ok(ApiResponse.ok(
            rbacService.listPermissionsCatalog(),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }
}
