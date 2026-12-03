package com.algoforge.service.identity;

import java.util.Collection;
import java.util.UUID;
import org.springframework.security.core.GrantedAuthority;

/** Authenticated JWT principal bound to the active {@code SecurityContext}. */
public record AuthenticatedUserPrincipal(
    Long userId,
    UUID userExternalUuid,
    String username,
    String sessionJti,
    Collection<? extends GrantedAuthority> authorities
) {
}
