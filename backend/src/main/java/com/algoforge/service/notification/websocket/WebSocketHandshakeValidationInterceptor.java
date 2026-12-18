package com.algoforge.service.notification.websocket;

import com.algoforge.config.WebSocketNotificationProperties;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

/**
 * Validates HTTP WebSocket upgrade requests against explicit configured allowed origins
 * (never unrestricted wildcards) and carries forward any HTTP Bearer authentication verified
 * by {@code JwtAuthenticationFilter} without caching raw JWT strings.
 */
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class WebSocketHandshakeValidationInterceptor implements HandshakeInterceptor {

    public static final String ATTR_HTTP_PRINCIPAL = "ALGOFORGE_WS_HTTP_PRINCIPAL";
    private static final Logger log = LoggerFactory.getLogger(WebSocketHandshakeValidationInterceptor.class);

    private final WebSocketNotificationProperties properties;

    public WebSocketHandshakeValidationInterceptor(WebSocketNotificationProperties properties) {
        this.properties = properties;
    }

    @Override
    public boolean beforeHandshake(
        ServerHttpRequest request,
        ServerHttpResponse response,
        WebSocketHandler wsHandler,
        Map<String, Object> attributes
    ) {
        List<String> allowedOrigins = properties.resolvedAllowedOrigins();
        String origin = request.getHeaders().getOrigin();
        if (origin != null && !allowedOrigins.contains(origin)) {
            log.warn("Rejected WebSocket handshake from disallowed origin={}", origin);
            response.setStatusCode(HttpStatus.FORBIDDEN);
            return false;
        }

        // Plain non-WebSocket HTTP requests to the endpoint must be rejected.
        String upgrade = request.getHeaders().getFirst(HttpHeaders.UPGRADE);
        if (upgrade == null || !"websocket".equalsIgnoreCase(upgrade.trim())) {
            response.setStatusCode(HttpStatus.BAD_REQUEST);
            return false;
        }

        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null
            && auth.isAuthenticated()
            && auth.getPrincipal() instanceof AuthenticatedUserPrincipal userPrincipal) {
            boolean canReadNotifications = userPrincipal.authorities().stream()
                .anyMatch(a -> RbacConstants.PERM_NOTIFICATION_READ.equals(a.getAuthority()));
            if (!canReadNotifications) {
                response.setStatusCode(HttpStatus.FORBIDDEN);
                return false;
            }
            attributes.put(ATTR_HTTP_PRINCIPAL, userPrincipal);
        }
        return true;
    }

    @Override
    public void afterHandshake(
        ServerHttpRequest request,
        ServerHttpResponse response,
        WebSocketHandler wsHandler,
        Exception exception
    ) {
        // No-op; JWTs are never retained in attributes or logged.
    }
}
