package com.algoforge.service.notification.websocket;

import com.algoforge.config.WebSocketNotificationProperties;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.repository.UserSessionRepository;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;

/**
 * Tracks active STOMP notification sessions per authenticated user, enforces bounded session
 * quotas, refreshes heartbeat timestamps, and evicts stale, JWT-expired, or DB-revoked sessions.
 * Does not act as durable notification storage; persistent MySQL tables remain authoritative.
 */
@Component
@ConditionalOnProperty(
    prefix = "algoforge.notifications.websocket",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = false
)
public class WebSocketNotificationSessionRegistry {

    private static final Logger log = LoggerFactory.getLogger(WebSocketNotificationSessionRegistry.class);

    private final WebSocketNotificationProperties properties;
    private final UserSessionRepository userSessionRepository;
    private final Clock utcClock;

    private final Map<String, RegisteredWsSession> sessionsByStompId = new ConcurrentHashMap<>();
    private final Map<Long, Set<String>> stompIdsByUserId = new ConcurrentHashMap<>();
    private final Map<UUID, Long> userIdByExternalUuid = new ConcurrentHashMap<>();
    private final Map<String, WebSocketSession> rawWebSocketSessionsById = new ConcurrentHashMap<>();

    public WebSocketNotificationSessionRegistry(
        WebSocketNotificationProperties properties,
        UserSessionRepository userSessionRepository,
        Clock utcClock
    ) {
        this.properties = properties;
        this.userSessionRepository = userSessionRepository;
        this.utcClock = utcClock;
    }

    public void bindRawSession(WebSocketSession session) {
        if (session != null && session.getId() != null) {
            rawWebSocketSessionsById.put(session.getId(), session);
        }
    }

    public void unbindRawSession(String sessionId) {
        if (sessionId != null) {
            rawWebSocketSessionsById.remove(sessionId);
        }
    }

    public synchronized void registerSession(String stompSessionId, StompNotificationPrincipal principal) {
        if (stompSessionId == null || stompSessionId.isBlank() || principal == null) {
            throw new AccessDeniedException("Valid WebSocket session identity is required.");
        }
        Instant now = utcClock.instant();
        pruneInMemoryExpiredOrStale(now);

        if (sessionsByStompId.size() >= properties.effectiveMaxTotalSessions()) {
            throw new AccessDeniedException("Server WebSocket notification session capacity reached.");
        }
        Set<String> userSessions = stompIdsByUserId.computeIfAbsent(
            principal.userId(),
            ignored -> ConcurrentHashMap.newKeySet()
        );
        if (!userSessions.contains(stompSessionId)
            && userSessions.size() >= properties.effectiveMaxSessionsPerUser()) {
            throw new AccessDeniedException(
                "Maximum concurrent WebSocket notification connections reached for user."
            );
        }

        RegisteredWsSession entry = new RegisteredWsSession(
            stompSessionId,
            principal.userId(),
            principal.userExternalUuid(),
            principal.sessionJti(),
            principal.jwtExpiresAtUtc(),
            now,
            now
        );
        sessionsByStompId.put(stompSessionId, entry);
        userSessions.add(stompSessionId);
        userIdByExternalUuid.put(principal.userExternalUuid(), principal.userId());
        log.debug("Registered WebSocket session={} user={}", stompSessionId, principal.userExternalUuid());
    }

    public void touchSession(String stompSessionId) {
        if (stompSessionId == null) {
            return;
        }
        sessionsByStompId.computeIfPresent(stompSessionId, (id, existing) ->
            existing.withLastActivityAtUtc(utcClock.instant())
        );
    }

    public synchronized void unregisterSession(String stompSessionId) {
        if (stompSessionId == null) {
            return;
        }
        RegisteredWsSession removed = sessionsByStompId.remove(stompSessionId);
        if (removed != null) {
            Set<String> userSessions = stompIdsByUserId.get(removed.userId());
            if (userSessions != null) {
                userSessions.remove(stompSessionId);
                if (userSessions.isEmpty()) {
                    stompIdsByUserId.remove(removed.userId());
                    userIdByExternalUuid.remove(removed.userExternalUuid());
                }
            }
            log.debug("Unregistered WebSocket session={} user={}", stompSessionId, removed.userExternalUuid());
        }
    }

    public Optional<Long> findUserIdByExternalUuid(UUID userExternalUuid) {
        if (userExternalUuid == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(userIdByExternalUuid.get(userExternalUuid));
    }

    public int getActiveSessionCountForUser(Long userId) {
        if (userId == null) {
            return 0;
        }
        Set<String> ids = stompIdsByUserId.get(userId);
        return ids == null ? 0 : ids.size();
    }

    public int getTotalActiveSessionCount() {
        return sessionsByStompId.size();
    }

    @Transactional(readOnly = true)
    public List<RegisteredWsSession> findActiveValidSessionsForUser(Long userId) {
        if (userId == null) {
            return List.of();
        }
        Instant now = utcClock.instant();
        Set<String> candidateIds = stompIdsByUserId.get(userId);
        if (candidateIds == null || candidateIds.isEmpty()) {
            return List.of();
        }

        List<RegisteredWsSession> valid = new ArrayList<>();
        for (String id : List.copyOf(candidateIds)) {
            RegisteredWsSession session = sessionsByStompId.get(id);
            if (session == null) {
                continue;
            }
            if (isSessionInvalidOrStale(session, now)) {
                evictAndCloseSession(session);
                continue;
            }
            valid.add(session);
        }
        return List.copyOf(valid);
    }

    @Transactional(readOnly = true)
    public int pruneStaleAndExpiredSessions() {
        Instant now = utcClock.instant();
        int removedCount = 0;
        for (RegisteredWsSession session : List.copyOf(sessionsByStompId.values())) {
            if (isSessionInvalidOrStale(session, now)) {
                evictAndCloseSession(session);
                removedCount++;
            }
        }
        return removedCount;
    }

    private void pruneInMemoryExpiredOrStale(Instant now) {
        for (RegisteredWsSession session : List.copyOf(sessionsByStompId.values())) {
            if (isStaleOrJwtExpired(session, now)) {
                evictAndCloseSession(session);
            }
        }
    }

    private boolean isStaleOrJwtExpired(RegisteredWsSession session, Instant now) {
        Instant staleCutoff = session.lastActivityAtUtc().plusMillis(properties.effectiveStaleSessionTtlMs());
        if (now.isAfter(staleCutoff)) {
            return true;
        }
        return session.jwtExpiresAtUtc() != null && !session.jwtExpiresAtUtc().isAfter(now);
    }

    private boolean isSessionInvalidOrStale(RegisteredWsSession session, Instant now) {
        if (isStaleOrJwtExpired(session, now)) {
            return true;
        }
        Optional<UserSessionEntity> dbSessionOpt = userSessionRepository.findBySessionJti(session.sessionJti());
        if (dbSessionOpt.isEmpty()) {
            return true;
        }
        UserSessionEntity dbSession = dbSessionOpt.get();
        if (dbSession.getRevokedAtUtc() != null || !dbSession.getExpiresAtUtc().isAfter(now)) {
            return true;
        }
        UserEntity user = dbSession.getUser();
        return user == null || user.getAccountStatus() != AccountStatus.ACTIVE;
    }

    private void evictAndCloseSession(RegisteredWsSession session) {
        unregisterSession(session.stompSessionId());
        WebSocketSession raw = rawWebSocketSessionsById.remove(session.stompSessionId());
        if (raw != null && raw.isOpen()) {
            try {
                raw.close(CloseStatus.POLICY_VIOLATION);
            } catch (IOException ignored) {
                // Best-effort disconnect on eviction
            }
        }
    }

    public record RegisteredWsSession(
        String stompSessionId,
        Long userId,
        UUID userExternalUuid,
        String sessionJti,
        Instant jwtExpiresAtUtc,
        Instant connectedAtUtc,
        Instant lastActivityAtUtc
    ) {
        RegisteredWsSession withLastActivityAtUtc(Instant newLastActivity) {
            return new RegisteredWsSession(
                stompSessionId,
                userId,
                userExternalUuid,
                sessionJti,
                jwtExpiresAtUtc,
                connectedAtUtc,
                newLastActivity
            );
        }
    }
}
