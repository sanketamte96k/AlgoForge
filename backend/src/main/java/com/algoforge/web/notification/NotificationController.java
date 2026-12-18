package com.algoforge.web.notification;

import com.algoforge.common.api.ApiResponse;
import com.algoforge.common.api.PagedData;
import com.algoforge.common.mapping.MappingSupport;
import com.algoforge.common.validation.ValidUuid;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.notification.NotificationPreferenceService;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceUpsertRequest;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationUnreadCountResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Authenticated, ownership-enforced REST API for user notification inbox feeds, read/delete
 * transitions, and per-source notification preferences.
 */
@Validated
@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    private static final int MAX_PAGE_SIZE = 100;

    private final NotificationService notificationService;
    private final NotificationPreferenceService preferenceService;

    public NotificationController(
        NotificationService notificationService,
        NotificationPreferenceService preferenceService
    ) {
        this.notificationService = notificationService;
        this.preferenceService = preferenceService;
    }

    @GetMapping({"", "/"})
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public ResponseEntity<ApiResponse<PagedData<NotificationResponse>>> getFeed(
        @RequestParam(required = false) Boolean isRead,
        @RequestParam(required = false) NotificationCategory category,
        @RequestParam(defaultValue = "0") @Min(0) int page,
        @RequestParam(defaultValue = "20") @Min(1) @Max(MAX_PAGE_SIZE) int size,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        PagedData<NotificationResponse> feed = notificationService.getUserFeed(
            principal.userId(),
            isRead,
            category,
            PageRequest.of(page, size)
        );
        return ResponseEntity.ok(ApiResponse.ok(feed, httpRequest.getHeader("X-Correlation-Id")));
    }

    @GetMapping("/unread-count")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public ResponseEntity<ApiResponse<NotificationUnreadCountResponse>> getUnreadCount(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            notificationService.getUnreadCount(principal.userId()),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/{externalUuid}")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public ResponseEntity<ApiResponse<NotificationResponse>> getNotification(
        @PathVariable @ValidUuid String externalUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            notificationService.getNotificationDetail(principal.userId(), uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PatchMapping("/{externalUuid}/read")
    @PreAuthorize("hasAuthority('NOTIFICATION_MANAGE')")
    public ResponseEntity<ApiResponse<NotificationResponse>> markRead(
        @PathVariable @ValidUuid String externalUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            notificationService.markAsRead(principal.userId(), uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PatchMapping("/read-all")
    @PreAuthorize("hasAuthority('NOTIFICATION_MANAGE')")
    public ResponseEntity<ApiResponse<MarkAllNotificationsReadResponse>> markAllRead(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        int markedCount = notificationService.markAllAsRead(principal.userId());
        return ResponseEntity.ok(ApiResponse.ok(
            new MarkAllNotificationsReadResponse(markedCount),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @DeleteMapping("/{externalUuid}")
    @PreAuthorize("hasAuthority('NOTIFICATION_MANAGE')")
    public ResponseEntity<ApiResponse<NotificationResponse>> softDelete(
        @PathVariable @ValidUuid String externalUuid,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        UUID uuid = MappingSupport.parseUuid(externalUuid, "externalUuid");
        return ResponseEntity.ok(ApiResponse.ok(
            notificationService.softDelete(principal.userId(), uuid),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @GetMapping("/preferences")
    @PreAuthorize("hasAuthority('NOTIFICATION_READ')")
    public ResponseEntity<ApiResponse<List<NotificationPreferenceResponse>>> listPreferences(
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        return ResponseEntity.ok(ApiResponse.ok(
            preferenceService.listUserPreferences(principal.userId()),
            httpRequest.getHeader("X-Correlation-Id")
        ));
    }

    @PutMapping("/preferences/{eventSource}")
    @PreAuthorize("hasAuthority('NOTIFICATION_MANAGE')")
    public ResponseEntity<ApiResponse<NotificationPreferenceResponse>> upsertPreference(
        @PathVariable
        @NotBlank
        @Size(max = 64)
        @Pattern(regexp = "^[A-Za-z0-9_.-]+$", message = "eventSource contains unsupported characters.")
        String eventSource,
        @Valid @RequestBody UpdateNotificationPreferenceRequest request,
        @AuthenticationPrincipal AuthenticatedUserPrincipal principal,
        HttpServletRequest httpRequest
    ) {
        NotificationPreferenceResponse updated = preferenceService.upsertPreference(
            principal.userId(),
            eventSource,
            new NotificationPreferenceUpsertRequest(
                request.inAppEnabled(),
                request.websocketToastEnabled(),
                request.minSeverity(),
                request.muteUntilUtc()
            )
        );
        return ResponseEntity.ok(ApiResponse.ok(updated, httpRequest.getHeader("X-Correlation-Id")));
    }

    public record UpdateNotificationPreferenceRequest(
        @NotNull(message = "inAppEnabled is required.")
        Boolean inAppEnabled,
        @NotNull(message = "websocketToastEnabled is required.")
        Boolean websocketToastEnabled,
        @NotNull(message = "minSeverity is required.")
        NotificationCategory minSeverity,
        Instant muteUntilUtc
    ) {
    }

    public record MarkAllNotificationsReadResponse(int markedCount) {
    }
}
