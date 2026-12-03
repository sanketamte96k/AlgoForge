package com.algoforge.web.identity;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.service.identity.AuthService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.dto.AuthTokensResponse;
import com.algoforge.service.identity.dto.AuthTokensResponse.UserProfileResponse;
import com.algoforge.service.identity.dto.LoginRequest;
import com.algoforge.service.identity.dto.LogoutRequest;
import com.algoforge.service.identity.dto.RefreshTokenRequest;
import com.algoforge.service.identity.dto.RegisterRequest;
import com.algoforge.service.identity.dto.UserSessionResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Thin REST controller for user registration, login, JWT/refresh rotation, logout, and sessions. */
@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private static final int MAX_SESSION_PAGE_SIZE = 50;

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<UserProfileResponse>> register(
        @Valid @RequestBody RegisterRequest request,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        UserProfileResponse profile = authService.register(
            request,
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.ok(profile, correlationId));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthTokensResponse>> login(
        @Valid @RequestBody LoginRequest request,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        AuthTokensResponse tokens = authService.login(
            request,
            resolveClientIp(httpRequest),
            httpRequest.getHeader("User-Agent"),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(tokens, correlationId));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<AuthTokensResponse>> refresh(
        @Valid @RequestBody RefreshTokenRequest request,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        AuthTokensResponse tokens = authService.refresh(
            request,
            resolveClientIp(httpRequest),
            correlationId
        );
        return ResponseEntity.ok(ApiResponse.ok(tokens, correlationId));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Map<String, String>>> logout(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @Valid @RequestBody(required = false) LogoutRequest request,
        HttpServletRequest httpRequest
    ) {
        String correlationId = httpRequest.getHeader("X-Correlation-Id");
        authService.logout(principal, request, resolveClientIp(httpRequest), correlationId);
        return ResponseEntity.ok(ApiResponse.ok(Map.of("status", "LOGGED_OUT"), correlationId));
    }

    @GetMapping("/me")
    @PreAuthorize("hasAuthority('PROFILE_READ')")
    public ResponseEntity<ApiResponse<UserProfileResponse>> me(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UserProfileResponse profile = authService.getCurrentUserProfile(principal.userId());
        return ResponseEntity.ok(ApiResponse.ok(profile, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/sessions")
    @PreAuthorize("hasAuthority('PROFILE_READ')")
    public ResponseEntity<ApiResponse<PagedData<UserSessionResponse>>> sessions(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        @RequestParam(defaultValue = "0") int page,
        @RequestParam(defaultValue = "20") int size,
        HttpServletRequest httpRequest
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.max(1, Math.min(size, MAX_SESSION_PAGE_SIZE));
        Pageable pageable = PageRequest.of(safePage, safeSize);
        PagedData<UserSessionResponse> sessions = authService.listActiveSessions(principal.userId(), pageable);
        return ResponseEntity.ok(ApiResponse.ok(sessions, httpRequest.getHeader("X-Correlation-Id")));
    }

    private static String resolveClientIp(HttpServletRequest request) {
        String remoteAddr = request.getRemoteAddr();
        return (remoteAddr == null || remoteAddr.isBlank()) ? "0.0.0.0" : remoteAddr;
    }
}
