package com.algoforge.service.notification.websocket;

import com.algoforge.service.identity.AuthService;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.JwtTokenService;
import com.algoforge.service.identity.JwtTokenService.VerifiedJwtClaims;
import com.algoforge.service.identity.RbacConstants;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

/**
 * Enforces zero-trust JWT + database-session authentication on STOMP {@code CONNECT}, binds an
 * authoritative {@link StompNotificationPrincipal} (ignoring client-supplied user IDs), locks
 * subscriptions strictly to {@code /user/queue/notifications}, and blocks client attempts to
 * publish arbitrary server notifications.
 */
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class StompNotificationSecurityInterceptor implements ChannelInterceptor {

    public static final String ALLOWED_SUBSCRIBE_DESTINATION = "/user/queue/notifications";
    public static final String ALLOWED_ACK_DESTINATION = "/app/notifications/ack";

    private static final String BEARER_PREFIX = "Bearer ";
    private static final Logger log = LoggerFactory.getLogger(StompNotificationSecurityInterceptor.class);

    private final JwtTokenService jwtTokenService;
    private final AuthService authService;
    private final WebSocketNotificationSessionRegistry sessionRegistry;

    public StompNotificationSecurityInterceptor(
        JwtTokenService jwtTokenService,
        AuthService authService,
        WebSocketNotificationSessionRegistry sessionRegistry
    ) {
        this.jwtTokenService = jwtTokenService;
        this.authService = authService;
        this.sessionRegistry = sessionRegistry;
    }

    @Override
    public Message<?> preSend(Message<?> message, MessageChannel channel) {
        StompHeaderAccessor accessor = MessageHeaderAccessor.getAccessor(message, StompHeaderAccessor.class);
        if (accessor == null) {
            return message;
        }

        if (accessor.getMessageType() == SimpMessageType.HEARTBEAT) {
            sessionRegistry.touchSession(accessor.getSessionId());
            return message;
        }

        StompCommand command = accessor.getCommand();
        if (command == null) {
            return message;
        }

        switch (command) {
            case CONNECT -> handleConnect(accessor);
            case SUBSCRIBE -> handleSubscribe(accessor);
            case SEND -> handleSend(accessor);
            case DISCONNECT -> sessionRegistry.unregisterSession(accessor.getSessionId());
            default -> {
                if (accessor.getUser() instanceof StompNotificationPrincipal) {
                    sessionRegistry.touchSession(accessor.getSessionId());
                }
            }
        }
        return message;
    }

    private void handleConnect(StompHeaderAccessor accessor) {
        String rawAuthHeader = accessor.getFirstNativeHeader("Authorization");
        AuthenticatedUserPrincipal activePrincipal = null;
        java.time.Instant expiresAtUtc = null;

        if (rawAuthHeader != null && !rawAuthHeader.isBlank()) {
            String token = extractBearerToken(rawAuthHeader);
            VerifiedJwtClaims claims = jwtTokenService.parseAndValidate(token);
            activePrincipal = authService.resolveActivePrincipal(claims);
            expiresAtUtc = claims.expiresAtUtc();
        } else {
            Map<String, Object> attrs = accessor.getSessionAttributes();
            Object httpPrincipalObj = attrs == null
                ? null
                : attrs.get(WebSocketHandshakeValidationInterceptor.ATTR_HTTP_PRINCIPAL);
            if (httpPrincipalObj instanceof AuthenticatedUserPrincipal httpPrincipal) {
                activePrincipal = httpPrincipal;
            }
        }

        if (activePrincipal == null) {
            throw new BadCredentialsException("Authenticated JWT Bearer token is required for WebSocket STOMP CONNECT.");
        }

        boolean hasReadPermission = activePrincipal.authorities().stream()
            .anyMatch(a -> RbacConstants.PERM_NOTIFICATION_READ.equals(a.getAuthority()));
        if (!hasReadPermission) {
            throw new AccessDeniedException("NOTIFICATION_READ permission is required for WebSocket notifications.");
        }

        StompNotificationPrincipal stompPrincipal = new StompNotificationPrincipal(
            activePrincipal.userId(),
            activePrincipal.userExternalUuid(),
            activePrincipal.username(),
            activePrincipal.sessionJti(),
            expiresAtUtc,
            activePrincipal.authorities()
        );
        accessor.setUser(stompPrincipal);
        sessionRegistry.registerSession(accessor.getSessionId(), stompPrincipal);
        log.debug("STOMP CONNECT authenticated user={} session={}", stompPrincipal.userExternalUuid(), accessor.getSessionId());
    }

    private void handleSubscribe(StompHeaderAccessor accessor) {
        StompNotificationPrincipal principal = requireAuthenticatedPrincipal(accessor);
        if (!principal.hasAuthority(RbacConstants.PERM_NOTIFICATION_READ)) {
            throw new AccessDeniedException("Missing NOTIFICATION_READ authority for subscription.");
        }
        String destination = accessor.getDestination();
        if (!ALLOWED_SUBSCRIBE_DESTINATION.equals(destination)) {
            log.warn(
                "STOMP SUBSCRIBE denied user={} destination={}",
                principal.userExternalUuid(),
                destination
            );
            throw new AccessDeniedException(
                "Only '" + ALLOWED_SUBSCRIBE_DESTINATION + "' subscriptions are permitted."
            );
        }
        sessionRegistry.touchSession(accessor.getSessionId());
    }

    private void handleSend(StompHeaderAccessor accessor) {
        StompNotificationPrincipal principal = requireAuthenticatedPrincipal(accessor);
        String destination = accessor.getDestination();
        if (!ALLOWED_ACK_DESTINATION.equals(destination)) {
            log.warn(
                "STOMP SEND denied user={} destination={}",
                principal.userExternalUuid(),
                destination
            );
            throw new AccessDeniedException(
                "Clients cannot publish server notifications; only '" + ALLOWED_ACK_DESTINATION + "' is permitted."
            );
        }
        sessionRegistry.touchSession(accessor.getSessionId());
    }

    private static StompNotificationPrincipal requireAuthenticatedPrincipal(StompHeaderAccessor accessor) {
        if (!(accessor.getUser() instanceof StompNotificationPrincipal principal)) {
            throw new AccessDeniedException("WebSocket STOMP frame requires an authenticated session.");
        }
        return principal;
    }

    private static String extractBearerToken(String headerValue) {
        if (!headerValue.startsWith(BEARER_PREFIX)) {
            throw new BadCredentialsException("Authorization header must use Bearer token scheme.");
        }
        String raw = headerValue.substring(BEARER_PREFIX.length()).trim();
        if (raw.isBlank()) {
            throw new BadCredentialsException("Bearer access token is empty.");
        }
        return raw;
    }
}
