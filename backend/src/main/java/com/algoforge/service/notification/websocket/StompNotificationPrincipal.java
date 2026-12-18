package com.algoforge.service.notification.websocket;

import java.security.Principal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;

/**
 * Server-verified STOMP user principal bound exclusively from validated JWT claims and
 * authoritative database session/RBAC state. {@link #getName()} always returns
 * {@code userExternalUuid} for Spring user-destination routing.
 */
public final class StompNotificationPrincipal implements Principal {

    private final Long userId;
    private final UUID userExternalUuid;
    private final String username;
    private final String sessionJti;
    private final Instant jwtExpiresAtUtc;
    private final List<GrantedAuthority> authorities;

    public StompNotificationPrincipal(
        Long userId,
        UUID userExternalUuid,
        String username,
        String sessionJti,
        Instant jwtExpiresAtUtc,
        Collection<? extends GrantedAuthority> authorities
    ) {
        if (userId == null || userExternalUuid == null || sessionJti == null || sessionJti.isBlank()) {
            throw new IllegalArgumentException("Authenticated user ID, external UUID, and sessionJti are required.");
        }
        this.userId = userId;
        this.userExternalUuid = userExternalUuid;
        this.username = username;
        this.sessionJti = sessionJti;
        this.jwtExpiresAtUtc = jwtExpiresAtUtc;
        this.authorities = authorities == null ? List.of() : List.copyOf(authorities);
    }

    @Override
    public String getName() {
        return userExternalUuid.toString();
    }

    public Long userId() {
        return userId;
    }

    public UUID userExternalUuid() {
        return userExternalUuid;
    }

    public String username() {
        return username;
    }

    public String sessionJti() {
        return sessionJti;
    }

    public Instant jwtExpiresAtUtc() {
        return jwtExpiresAtUtc;
    }

    public List<GrantedAuthority> authorities() {
        return authorities;
    }

    public boolean hasAuthority(String authority) {
        if (authority == null) {
            return false;
        }
        for (GrantedAuthority ga : authorities) {
            if (authority.equals(ga.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    @Override
    public String toString() {
        return "StompNotificationPrincipal{userExternalUuid=" + userExternalUuid
            + ", username='" + username + "'}";
    }
}
