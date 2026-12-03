package com.algoforge.web.identity;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.service.identity.AccountLifecycleService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacService;
import com.algoforge.service.identity.RbacService.RoleAndPermissionSnapshot;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import com.algoforge.service.identity.dto.IdentityAdminDtos.AccountLifecycleRequest;
import com.algoforge.service.identity.dto.IdentityAdminDtos.AssignRoleRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Thin administrative RBAC and account-lifecycle controller protected by permission-based authorization checks. */
@Validated
@RestController
@RequestMapping("/api/v1/admin/users")
public class IdentityAdminController {

    private final RbacService rbacService;
    private final AccountLifecycleService accountLifecycleService;

    public IdentityAdminController(
        RbacService rbacService,
        AccountLifecycleService accountLifecycleService
    ) {
        this.rbacService = rbacService;
        this.accountLifecycleService = accountLifecycleService;
    }

    @PostMapping("/{userUuid}/roles")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<ApiResponse<RoleAndPermissionSnapshot>> assignRole(
        @PathVariable @ValidUuid String userUuid,
        @Valid @RequestBody AssignRoleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
        HttpServletRequest httpRequest
    ) {
        UUID targetUuid = MappingSupport.parseUuid(userUuid, "userUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        RoleAndPermissionSnapshot result = rbacService.assignRole(
            targetUuid,
            request.roleCode(),
            actor.userId(),
            httpRequest.getRemoteAddr(),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(result, correlationId));
    }

    @DeleteMapping("/{userUuid}/roles/{roleCode}")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<ApiResponse<RoleAndPermissionSnapshot>> revokeRole(
        @PathVariable @ValidUuid String userUuid,
        @PathVariable @NotBlank @Size(max = 50) String roleCode,
        @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
        HttpServletRequest httpRequest
    ) {
        UUID targetUuid = MappingSupport.parseUuid(userUuid, "userUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        RoleAndPermissionSnapshot result = rbacService.revokeRole(
            targetUuid,
            roleCode,
            actor.userId(),
            httpRequest.getRemoteAddr(),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(result, correlationId));
    }

    @PostMapping("/{userUuid}/activate")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<ApiResponse<UserProfileResponse>> activate(
        @PathVariable @ValidUuid String userUuid,
        @Valid @RequestBody AccountLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
        HttpServletRequest httpRequest
    ) {
        UUID targetUuid = MappingSupport.parseUuid(userUuid, "userUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        UserProfileResponse profile = accountLifecycleService.activateAccount(
            targetUuid,
            actor.userId(),
            request.reason(),
            httpRequest.getRemoteAddr(),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(profile, correlationId));
    }

    @PostMapping("/{userUuid}/disable")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<ApiResponse<UserProfileResponse>> disable(
        @PathVariable @ValidUuid String userUuid,
        @Valid @RequestBody AccountLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
        HttpServletRequest httpRequest
    ) {
        UUID targetUuid = MappingSupport.parseUuid(userUuid, "userUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        UserProfileResponse profile = accountLifecycleService.disableAccount(
            targetUuid,
            actor.userId(),
            request.reason(),
            httpRequest.getRemoteAddr(),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(profile, correlationId));
    }

    @PostMapping("/{userUuid}/lock")
    @PreAuthorize("hasAuthority('USER_MANAGE')")
    public ResponseEntity<ApiResponse<UserProfileResponse>> lock(
        @PathVariable @ValidUuid String userUuid,
        @Valid @RequestBody AccountLifecycleRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal actor,
        HttpServletRequest httpRequest
    ) {
        UUID targetUuid = MappingSupport.parseUuid(userUuid, "userUuid");
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        UserProfileResponse profile = accountLifecycleService.lockAccount(
            targetUuid,
            actor.userId(),
            request.reason(),
            request.lockUntilUtc(),
            httpRequest.getRemoteAddr(),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(profile, correlationId));
    }
}
