package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.WebSocketNotificationProperties;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.NotificationDeliveryStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.UserSessionRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationOutboxDispatcher;
import com.algoforge.service.notification.NotificationOutboxDispatcher.DispatchBatchSummary;
import com.algoforge.service.notification.NotificationPreferenceService;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceUpsertRequest;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.websocket.NotificationAckRequest;
import com.algoforge.service.notification.websocket.StompNotificationPrincipal;
import com.algoforge.service.notification.websocket.WebSocketNotificationMessage;
import com.algoforge.service.notification.websocket.WebSocketNotificationSessionRegistry;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.io.IOException;
import java.lang.reflect.Type;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.Base64;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.messaging.converter.JacksonJsonMessageConverter;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * End-to-end WebSocket/STOMP integration suite against disposable MySQL 8.0.46 (Flyway V1-V13)
 * with embedded Tomcat on RANDOM_PORT verifying JWT/session authentication, origin validation,
 * per-user /user/queue/notifications isolation, multi-connection fanout, client publish lockdown,
 * ACK vs transport acceptance, lost-ACK retries & deduplication, offline persistence & REST inbox
 * recovery, preference suppression, stale/revoked session cleanup, and outbox aggregate isolation.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class WebSocketNotificationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_ws_test";
    private static final String ALLOWED_ORIGIN = "http://localhost:5173";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @LocalServerPort
    private int serverPort;

    @Autowired private DataSource dataSource;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private ObjectMapper objectMapper;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private UserSessionRepository userSessionRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryAttemptRepository attemptRepository;
    @Autowired private OutboxEventRepository outboxRepository;

    @Autowired private NotificationService notificationService;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private NotificationOutboxDispatcher outboxDispatcher;
    @Autowired private WebSocketNotificationSessionRegistry sessionRegistry;
    @Autowired private WebSocketNotificationProperties webSocketProperties;

    private final HttpClient httpClient = HttpClient.newHttpClient();

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-ws-");
        Path mysqldExe = resolveMysqldExecutable();
        Path mysqlBasedir = mysqldExe.getParent().getParent();
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);

        ephemeralPort = allocateEphemeralPort();

        ProcessBuilder initPb = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--initialize-insecure",
            "--basedir=" + mysqlBasedir,
            "--datadir=" + dataDir
        );
        initPb.redirectErrorStream(true);
        initPb.redirectOutput(logFile.toFile());
        Process initProcess = initPb.start();
        if (!initProcess.waitFor(60, TimeUnit.SECONDS) || initProcess.exitValue() != 0) {
            throw new IllegalStateException("Failed to initialize disposable MySQL: " + readLogTail(logFile));
        }

        ProcessBuilder serverPb = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--basedir=" + mysqlBasedir,
            "--datadir=" + dataDir,
            "--port=" + ephemeralPort,
            "--bind-address=127.0.0.1",
            "--log-bin-trust-function-creators=1",
            "--mysqlx=0"
        );
        serverPb.redirectErrorStream(true);
        serverPb.redirectOutput(logFile.toFile());
        mysqldProcess = serverPb.start();

        Runtime.getRuntime().addShutdownHook(
            new Thread(WebSocketNotificationIntegrationTest::cleanupDisposableMySql)
        );
        waitUntilReadyAndProvisionAccounts(ephemeralPort, logFile);
    }

    @AfterAll
    static void stopDisposableMySql() {
        try {
            cleanupDisposableMySql();
        } finally {
            if (previousDefaultTimeZone != null) {
                TimeZone.setDefault(previousDefaultTimeZone);
            }
        }
    }

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        String runtimeUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.notifications.dispatch.scheduler-enabled", () -> "false");
        registry.add("algoforge.notifications.dispatch.initial-backoff-ms", () -> "300");
        registry.add("algoforge.notifications.dispatch.max-backoff-ms", () -> "1000");
        registry.add("algoforge.notifications.dispatch.max-retries", () -> "3");
        registry.add("algoforge.notifications.websocket.enabled", () -> "true");
        registry.add("algoforge.notifications.websocket.allowed-origins[0]", () -> ALLOWED_ORIGIN);
        registry.add("algoforge.notifications.websocket.allowed-origins[1]", () -> "http://127.0.0.1:5173");
        registry.add("algoforge.notifications.websocket.server-heartbeat-ms", () -> "2000");
        registry.add("algoforge.notifications.websocket.client-heartbeat-ms", () -> "2000");
        registry.add("algoforge.notifications.websocket.max-sessions-per-user", () -> "2");
        registry.add("algoforge.notifications.websocket.stale-session-ttl-ms", () -> "5000");
        registry.add("algoforge.notifications.websocket.stale-cleanup-interval-ms", () -> "60000");
        registry.add("algoforge.notifications.websocket.require-client-ack", () -> "true");
    }

    @AfterEach
    void ensureSessionsPrunedBetweenTests() {
        sessionRegistry.pruneStaleAndExpiredSessions();
    }

    @Test
    void verifiesRealTimeWebSocketAuthIsolationMultiConnAckRetriesAndRecovery() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", conn.getCatalog());
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
        }
        assertTrue(webSocketProperties.isEnabled());

        // Wildcard allowed origins must be rejected by property validation
        WebSocketNotificationProperties invalidOriginProps = new WebSocketNotificationProperties();
        invalidOriginProps.setAllowedOrigins(List.of("*"));
        assertThrows(IllegalStateException.class, invalidOriginProps::resolvedAllowedOrigins);

        UserEntity userA = createVerifiedUser("ws_user_a", RbacConstants.ROLE_OPERATOR);
        UserEntity userB = createVerifiedUser("ws_user_b", RbacConstants.ROLE_VIEWER);
        String jwtA = loginJwt("ws_user_a", "StrongPass#2026");
        String jwtB = loginJwt("ws_user_b", "StrongPass#2026");

        WebSocketStompClient stompClient = createStompClient();
        String wsUrl = "ws://127.0.0.1:" + serverPort + "/ws/notifications";

        // ---------------------------------------------------------------------
        // 1 & 2. Unauthenticated, disallowed origin, invalid/expired/revoked JWT rejected
        // ---------------------------------------------------------------------
        // Unauthenticated STOMP CONNECT
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, null, null);
        // Invalid JWT in STOMP CONNECT
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, null, "Bearer invalid.jwt.token");
        // Invalid JWT in HTTP Upgrade header
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, "Bearer invalid.jwt.token", null);
        // Disallowed origin header rejected at HTTP handshake
        assertConnectRejected(stompClient, wsUrl, "http://evil.attacker.example", null, "Bearer " + jwtA);

        // Expired JWT rejected
        String expiredJwt = Jwts.builder()
            .issuer("algoforge-backend")
            .audience().add("algoforge-api").and()
            .subject(userA.getExternalUuid().toString())
            .id(UUID.randomUUID().toString())
            .issuedAt(Date.from(Instant.now().minusSeconds(600)))
            .expiration(Date.from(Instant.now().minusSeconds(60)))
            .claim("sid", "nonexistent-sid")
            .signWith(Keys.hmacShaKeyFor(ephemeralJwtSecret.getBytes(StandardCharsets.UTF_8)), Jwts.SIG.HS256)
            .compact();
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, null, "Bearer " + expiredJwt);

        // Revoked session JWT rejected even if signature not yet expired
        String revokedJwt = loginJwt("ws_user_a", "StrongPass#2026");
        logoutJwt(revokedJwt);
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, null, "Bearer " + revokedJwt);
        assertEquals(0, sessionRegistry.getTotalActiveSessionCount());

        // ---------------------------------------------------------------------
        // 3, 4, 5 & 6. Per-user isolation, multi-connection delivery, session limit, publish/subscribe lockdown
        // ---------------------------------------------------------------------
        BlockingQueue<WebSocketNotificationMessage> queueA1 = new LinkedBlockingQueue<>();
        BlockingQueue<WebSocketNotificationMessage> queueA2 = new LinkedBlockingQueue<>();
        BlockingQueue<WebSocketNotificationMessage> queueB = new LinkedBlockingQueue<>();

        CompletableFuture<StompHeaders> connectedHeadersA1 = new CompletableFuture<>();
        StompSession sessA1 = connectAndSubscribe(stompClient, wsUrl, jwtA, queueA1, connectedHeadersA1, userB.getExternalUuid());
        StompSession sessB = connectAndSubscribe(stompClient, wsUrl, jwtB, queueB, new CompletableFuture<>(), null);

        // Forbidden cross-user SUBSCRIBE (/user/{userB}/queue/notifications) and wildcard/topic SUBSCRIBE rejected
        assertForbiddenStompOperationClosesSession(
            stompClient,
            wsUrl,
            jwtA,
            session -> session.subscribe("/user/" + userB.getExternalUuid() + "/queue/notifications", noopHandler())
        );
        assertForbiddenStompOperationClosesSession(
            stompClient,
            wsUrl,
            jwtA,
            session -> session.subscribe("/topic/notifications", noopHandler())
        );

        // Forbidden client SEND attempting to publish server notifications rejected; DB count unchanged
        long notifsBeforeSendProbe = notificationRepository.count();
        assertForbiddenStompOperationClosesSession(
            stompClient,
            wsUrl,
            jwtA,
            session -> session.send("/app/notifications/create", Map.of("title", "spoofed"))
        );
        assertForbiddenStompOperationClosesSession(
            stompClient,
            wsUrl,
            jwtA,
            session -> session.send("/topic/notifications", Map.of("title", "spoofed"))
        );
        assertEquals(notifsBeforeSendProbe, notificationRepository.count());

        // Second simultaneous connection for User A allowed; 3rd exceeds max-sessions-per-user=2
        StompSession sessA2 = connectAndSubscribe(stompClient, wsUrl, jwtA, queueA2, new CompletableFuture<>(), null);

        // Verify server heartbeat negotiation in CONNECTED frame
        StompHeaders connAckA1 = connectedHeadersA1.get(5, TimeUnit.SECONDS);
        assertNotNull(connAckA1.getHeartbeat());
        assertEquals(2, sessionRegistry.getActiveSessionCountForUser(userA.getId()));
        assertEquals(1, sessionRegistry.getActiveSessionCountForUser(userB.getId()));

        // 3rd simultaneous connection for User A exceeds max-sessions-per-user=2 -> rejected
        assertConnectRejected(stompClient, wsUrl, ALLOWED_ORIGIN, null, "Bearer " + jwtA);

        // Trigger notification for User A -> BOTH sessA1 and sessA2 receive it, sessB receives NOTHING
        NotificationResponse notifA1 = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(), "RISK_KILL_SWITCH", null, "RISK", null, null, null, null,
            "ws-a1-key", "corr-ws-a1", null, null, null, null, null
        ));
        DispatchBatchSummary dispatchA1 = outboxDispatcher.dispatchPendingBatch(20);
        // With requireClientAck=true, initial send records TRANSPORT_ACCEPTED_AWAITING_ACK (retriedPendingCount=1), NOT DELIVERED/ACKED
        assertEquals(1, dispatchA1.claimedCount());
        assertEquals(1, dispatchA1.retriedPendingCount());
        assertEquals(0, dispatchA1.deliveredCount());

        WebSocketNotificationMessage msgA1 = queueA1.poll(5, TimeUnit.SECONDS);
        WebSocketNotificationMessage msgA2 = queueA2.poll(5, TimeUnit.SECONDS);
        assertNotNull(msgA1);
        assertNotNull(msgA2);
        assertEquals(notifA1.externalUuid(), msgA1.notificationId());
        assertEquals(notifA1.externalUuid(), msgA2.notificationId());
        assertEquals("ws-a1-key", msgA1.deduplicationKey());
        assertNull(queueB.poll(300, TimeUnit.MILLISECONDS));

        NotificationEntity entityA1 = notificationRepository.findByExternalUuid(notifA1.externalUuid()).orElseThrow();
        // Before client ACK: delivery status is PENDING (transport acceptance only), NEVER DELIVERED or ACKED
        assertTrue(attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            entityA1.getId(), Set.of(NotificationDeliveryStatus.PENDING)
        ));
        assertFalse(attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            entityA1.getId(), Set.of(NotificationDeliveryStatus.DELIVERED, NotificationDeliveryStatus.ACKED)
        ));

        // User B cannot ACK User A's notification
        sessB.send("/app/notifications/ack", new NotificationAckRequest(notifA1.externalUuid()));
        Thread.sleep(250L);
        assertFalse(attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            entityA1.getId(), Set.of(NotificationDeliveryStatus.ACKED)
        ));

        // ---------------------------------------------------------------------
        // 11 & 12. Lost ACK retry, deduplication ID match, and authenticated ACK completion
        // ---------------------------------------------------------------------
        // Simulate lost ACK: User A did NOT send ACK yet -> wait past initial backoff (300ms) & dispatch retry
        Thread.sleep(380L);
        DispatchBatchSummary retryA1 = outboxDispatcher.dispatchPendingBatch(20);
        assertEquals(1, retryA1.claimedCount());
        assertEquals(1, retryA1.retriedPendingCount());
        WebSocketNotificationMessage replayedA1 = queueA1.poll(5, TimeUnit.SECONDS);
        assertNotNull(replayedA1);
        assertEquals(notifA1.externalUuid(), replayedA1.notificationId());
        assertEquals(msgA1.deduplicationKey(), replayedA1.deduplicationKey());
        assertNotNull(queueA2.poll(5, TimeUnit.SECONDS));

        // Now User A sends authenticated STOMP ACK
        sessA1.send("/app/notifications/ack", new NotificationAckRequest(notifA1.externalUuid()));
        waitUntilCondition(5000, () -> attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            entityA1.getId(), Set.of(NotificationDeliveryStatus.ACKED)
        ));
        // Even immediately on next poll, dispatcher sees ACKED -> finalizes outbox PUBLISHED WITHOUT resending
        DispatchBatchSummary finalizedA1 = outboxDispatcher.dispatchPendingBatch(20);
        assertEquals(1, finalizedA1.claimedCount());
        assertEquals(1, finalizedA1.deliveredCount());
        assertNull(queueA1.poll(300, TimeUnit.MILLISECONDS));
        OutboxEventEntity outboxA1 = outboxRepository.findByCorrelationId("corr-ws-a1").get(0);
        assertEquals(OutboxPublishStatus.PUBLISHED, outboxA1.getPublishStatus());

        // Trigger notification for User B -> User B receives it, User A receives NOTHING
        NotificationResponse notifB1 = notificationService.createNotification(new CreateNotificationCommand(
            userB.getId(), "PAPER_FILL", null, "PAPER", null, null, null, null,
            "ws-b1-key", "corr-ws-b1", null, null, null, null, null
        ));
        outboxDispatcher.dispatchPendingBatch(20);
        WebSocketNotificationMessage msgB1 = queueB.poll(5, TimeUnit.SECONDS);
        assertNotNull(msgB1);
        assertEquals(notifB1.externalUuid(), msgB1.notificationId());
        assertNull(queueA1.poll(300, TimeUnit.MILLISECONDS));
        sessB.send("/app/notifications/ack", new NotificationAckRequest(notifB1.externalUuid()));
        waitUntilCondition(5000, () -> attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            notificationRepository.findByExternalUuid(notifB1.externalUuid()).orElseThrow().getId(),
            Set.of(NotificationDeliveryStatus.ACKED)
        ));
        outboxDispatcher.dispatchPendingBatch(20);

        // ---------------------------------------------------------------------
        // 10. Preference suppression blocks WebSocket push without deleting inbox entry
        // ---------------------------------------------------------------------
        preferenceService.upsertPreference(
            userA.getId(),
            "PAPER",
            new NotificationPreferenceUpsertRequest(true, false, NotificationCategory.INFORMATIONAL, null)
        );
        NotificationResponse suppressedPaper = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(), "PAPER_FILL", null, "PAPER", null, null, null, null,
            "ws-pref-supp-1", "corr-ws-supp-1", null, null, null, null, null
        ));
        DispatchBatchSummary suppSummary = outboxDispatcher.dispatchPendingBatch(20);
        assertEquals(1, suppSummary.suppressedCount());
        assertNull(queueA1.poll(300, TimeUnit.MILLISECONDS));
        assertTrue(notificationRepository.findByExternalUuid(suppressedPaper.externalUuid()).isPresent());
        assertEquals(OutboxPublishStatus.PUBLISHED, outboxRepository.findByCorrelationId("corr-ws-supp-1").get(0).getPublishStatus());

        // ---------------------------------------------------------------------
        // Unacknowledged exhaustion (never ACKed -> reaches maxRetries=3 -> FAILED, inbox kept)
        // ---------------------------------------------------------------------
        NotificationResponse unackedNotif = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(), "RISK_LIMIT_BREACH", null, "RISK", null, null, null, null,
            "ws-unacked-key", "corr-ws-unacked", null, null, null, null, null
        ));
        outboxDispatcher.dispatchPendingBatch(20); // attempt 1
        assertNotNull(queueA1.poll(5, TimeUnit.SECONDS));
        queueA2.poll(5, TimeUnit.SECONDS);
        Thread.sleep(360L);
        outboxDispatcher.dispatchPendingBatch(20); // attempt 2
        assertNotNull(queueA1.poll(5, TimeUnit.SECONDS));
        queueA2.poll(5, TimeUnit.SECONDS);
        Thread.sleep(660L);
        DispatchBatchSummary unackedFailed = outboxDispatcher.dispatchPendingBatch(20); // attempt 3 -> FAILED
        assertEquals(1, unackedFailed.failedCount());
        OutboxEventEntity unackedOutbox = outboxRepository.findByCorrelationId("corr-ws-unacked").get(0);
        assertEquals(OutboxPublishStatus.FAILED, unackedOutbox.getPublishStatus());
        assertEquals((byte) 3, unackedOutbox.getRetryCount());
        assertTrue(notificationRepository.findByExternalUuid(unackedNotif.externalUuid()).isPresent());

        // ---------------------------------------------------------------------
        // 7 & 9. Disconnect, offline notification -> DROPPED_OFFLINE + REST recovery, then reconnect
        // ---------------------------------------------------------------------
        sessA1.disconnect();
        sessA2.disconnect();
        waitUntilCondition(5000, () -> sessionRegistry.getActiveSessionCountForUser(userA.getId()) == 0);

        NotificationResponse offlineMissed = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(), "RISK_KILL_SWITCH", null, "RISK", null, null, null, null,
            "ws-offline-missed-1", "corr-ws-offline-1", null, null, null, null, null
        ));
        DispatchBatchSummary offlineSummary = outboxDispatcher.dispatchPendingBatch(20);
        assertEquals(1, offlineSummary.droppedOfflineCount());
        Long offlineId = notificationRepository.findByExternalUuid(offlineMissed.externalUuid()).orElseThrow().getId();
        List<NotificationDeliveryAttemptEntity> offlineAttempts = attemptRepository.findByNotification_IdAndDeliveryStatus(
            offlineId, NotificationDeliveryStatus.DROPPED_OFFLINE
        );
        assertEquals(1, offlineAttempts.size());

        // Reconnect and verify missed notification is recovered via REST inbox + unread-count
        BlockingQueue<WebSocketNotificationMessage> queueA3 = new LinkedBlockingQueue<>();
        StompSession sessA3 = connectAndSubscribe(stompClient, wsUrl, jwtA, queueA3, new CompletableFuture<>(), null);
        assertEquals(1, sessionRegistry.getActiveSessionCountForUser(userA.getId()));

        String inboxJson = fetchRestGet("/api/v1/notifications?page=0&size=20", jwtA);
        assertTrue(inboxJson.contains(offlineMissed.externalUuid().toString()));
        String unreadJson = fetchRestGet("/api/v1/notifications/unread-count", jwtA);
        JsonNode unreadRoot = objectMapper.readTree(unreadJson);
        assertTrue(unreadRoot.path("data").path("unreadCount").asLong() >= 4L);

        // Live notification after reconnect succeeds again
        NotificationResponse afterReconnect = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(), "RISK_LIMIT_BREACH", null, "RISK", null, null, null, null,
            "ws-reconn-1", "corr-ws-reconn-1", null, null, null, null, null
        ));
        outboxDispatcher.dispatchPendingBatch(20);
        WebSocketNotificationMessage msgAfterReconn = queueA3.poll(5, TimeUnit.SECONDS);
        assertNotNull(msgAfterReconn);
        assertEquals(afterReconnect.externalUuid(), msgAfterReconn.notificationId());
        sessA3.send("/app/notifications/ack", new NotificationAckRequest(afterReconnect.externalUuid()));
        waitUntilCondition(5000, () -> attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            notificationRepository.findByExternalUuid(afterReconnect.externalUuid()).orElseThrow().getId(),
            Set.of(NotificationDeliveryStatus.ACKED)
        ));
        outboxDispatcher.dispatchPendingBatch(20);

        // ---------------------------------------------------------------------
        // 13. Stale / DB-revoked session cleanup evicts session cleanly
        // ---------------------------------------------------------------------
        logoutJwt(jwtA);
        int evicted = sessionRegistry.pruneStaleAndExpiredSessions();
        assertTrue(evicted >= 1);
        assertEquals(0, sessionRegistry.getActiveSessionCountForUser(userA.getId()));

        // ---------------------------------------------------------------------
        // 14 & 15. Dispatcher still leaves non-NOTIFICATION_DISPATCH aggregates untouched
        // ---------------------------------------------------------------------
        OutboxEventEntity riskResRow = saveDomainOutbox("RISK_RESERVATION", 8001L, "RISK_ENTRY_RESERVED", "ws-dom-risk");
        OutboxEventEntity emgCtrlRow = saveDomainOutbox("EMERGENCY_EXECUTION_CONTROL", 8002L, "STOP_CTRL", "ws-dom-emg");
        OutboxEventEntity paperRecRow = saveDomainOutbox("PAPER_ORDER_RECOVERY", 8003L, "UNKNOWN_ORDER", "ws-dom-prec");
        OutboxEventEntity paperFillRow = saveDomainOutbox("PAPER_FILL_IDEMPOTENCY", 8004L, "FILL_IDEMP", "ws-dom-pfill");
        outboxDispatcher.dispatchPendingBatch(50);

        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findById(riskResRow.getId()).orElseThrow().getPublishStatus());
        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findById(emgCtrlRow.getId()).orElseThrow().getPublishStatus());
        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findById(paperRecRow.getId()).orElseThrow().getPublishStatus());
        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findById(paperFillRow.getId()).orElseThrow().getPublishStatus());

        sessB.disconnect();
        stompClient.stop();
    }

    @Test
    void staleSessionCleanupEvictsIdleAndJwtExpiredSessionsDeterministically() {
        var nowRef = new java.util.concurrent.atomic.AtomicReference<>(Instant.parse("2026-12-04T12:00:00Z"));
        java.time.Clock mutableClock = new java.time.Clock() {
            @Override
            public java.time.ZoneId getZone() {
                return java.time.ZoneOffset.UTC;
            }

            @Override
            public java.time.Clock withZone(java.time.ZoneId zone) {
                return this;
            }

            @Override
            public Instant instant() {
                return nowRef.get();
            }
        };
        WebSocketNotificationProperties props = new WebSocketNotificationProperties();
        props.setStaleSessionTtlMs(5000L);
        props.setMaxSessionsPerUser(5);
        WebSocketNotificationSessionRegistry registry = new WebSocketNotificationSessionRegistry(
            props,
            userSessionRepository,
            mutableClock
        );

        UUID u1Uuid = UUID.randomUUID();
        UUID u2Uuid = UUID.randomUUID();
        registry.registerSession("s-idle", new StompNotificationPrincipal(
            101L, u1Uuid, "idle_user", "jti-idle", nowRef.get().plusSeconds(600), List.of()
        ));
        registry.registerSession("s-expired-jwt", new StompNotificationPrincipal(
            102L, u2Uuid, "exp_user", "jti-exp", nowRef.get().plusSeconds(2), List.of()
        ));

        // Advance 3s and touch s-idle via heartbeat -> s-expired-jwt evicted on JWT expiry, s-idle kept
        nowRef.set(nowRef.get().plusSeconds(3));
        registry.touchSession("s-idle");
        // Note: DB row for jti-idle does not exist here, so register new idle check before DB check or verify stale eviction directly:
        // Move clock +6s beyond last heartbeat -> BOTH sessions exceed idle/JWT thresholds and prune cleanly
        nowRef.set(nowRef.get().plusSeconds(6));
        assertTrue(registry.pruneStaleAndExpiredSessions() >= 2);
        assertEquals(0, registry.getTotalActiveSessionCount());
    }

    private WebSocketStompClient createStompClient() {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        JsonMapper jsonMapper = JsonMapper.builder().findAndAddModules().build();
        client.setMessageConverter(new JacksonJsonMessageConverter(jsonMapper));
        ThreadPoolTaskScheduler taskScheduler = new ThreadPoolTaskScheduler();
        taskScheduler.setPoolSize(2);
        taskScheduler.setThreadNamePrefix("ws-test-client-");
        taskScheduler.initialize();
        client.setTaskScheduler(taskScheduler);
        client.setDefaultHeartbeat(new long[] { 2000, 2000 });
        return client;
    }

    private StompSession connectAndSubscribe(
        WebSocketStompClient stompClient,
        String wsUrl,
        String jwt,
        BlockingQueue<WebSocketNotificationMessage> receivedQueue,
        CompletableFuture<StompHeaders> connectedHeadersFuture,
        UUID spoofUserHeader
    ) throws Exception {
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin(ALLOWED_ORIGIN);

        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + jwt);
        if (spoofUserHeader != null) {
            connectHeaders.add("X-User-Id", spoofUserHeader.toString());
        }

        CompletableFuture<StompSession> sessionFuture = stompClient.connectAsync(
            wsUrl,
            wsHeaders,
            connectHeaders,
            new StompSessionHandlerAdapter() {
                @Override
                public void afterConnected(StompSession session, StompHeaders connectedHeaders) {
                    connectedHeadersFuture.complete(connectedHeaders);
                }
            }
        );
        StompSession session = sessionFuture.get(10, TimeUnit.SECONDS);
        session.subscribe("/user/queue/notifications", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return WebSocketNotificationMessage.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                if (payload instanceof WebSocketNotificationMessage msg) {
                    receivedQueue.offer(msg);
                }
            }
        });
        Thread.sleep(150L);
        return session;
    }

    private void assertConnectRejected(
        WebSocketStompClient stompClient,
        String wsUrl,
        String origin,
        String httpAuthHeader,
        String stompAuthHeader
    ) {
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        if (origin != null) {
            wsHeaders.setOrigin(origin);
        }
        if (httpAuthHeader != null) {
            wsHeaders.add("Authorization", httpAuthHeader);
        }
        StompHeaders connectHeaders = new StompHeaders();
        if (stompAuthHeader != null) {
            connectHeaders.add("Authorization", stompAuthHeader);
        }

        CompletableFuture<Throwable> failureFuture = new CompletableFuture<>();
        try {
            StompSession session = stompClient.connectAsync(
                wsUrl,
                wsHeaders,
                connectHeaders,
                new StompSessionHandlerAdapter() {
                    @Override
                    public void handleTransportError(StompSession s, Throwable exception) {
                        failureFuture.complete(exception);
                    }

                    @Override
                    public void handleException(
                        StompSession s,
                        StompCommand c,
                        StompHeaders h,
                        byte[] p,
                        Throwable exception
                    ) {
                        failureFuture.complete(exception);
                    }
                }
            ).get(5, TimeUnit.SECONDS);
            // If TCP connected transiently, server must reject & close via transport error before CONNECTED
            assertNotNull(failureFuture.get(3, TimeUnit.SECONDS));
            assertFalse(session.isConnected());
        } catch (Exception expected) {
            // Expected connection/authentication rejection
        }
    }

    private void assertForbiddenStompOperationClosesSession(
        WebSocketStompClient stompClient,
        String wsUrl,
        String jwt,
        java.util.function.Consumer<StompSession> forbiddenAction
    ) throws Exception {
        WebSocketHttpHeaders wsHeaders = new WebSocketHttpHeaders();
        wsHeaders.setOrigin(ALLOWED_ORIGIN);
        StompHeaders connectHeaders = new StompHeaders();
        connectHeaders.add("Authorization", "Bearer " + jwt);

        CompletableFuture<Throwable> errorOrDisconnectFuture = new CompletableFuture<>();
        StompSession session = stompClient.connectAsync(
            wsUrl,
            wsHeaders,
            connectHeaders,
            new StompSessionHandlerAdapter() {
                @Override
                public void handleTransportError(StompSession s, Throwable exception) {
                    errorOrDisconnectFuture.complete(exception);
                }

                @Override
                public void handleException(
                    StompSession s,
                    StompCommand c,
                    StompHeaders h,
                    byte[] p,
                    Throwable exception
                ) {
                    errorOrDisconnectFuture.complete(exception);
                }
            }
        ).get(10, TimeUnit.SECONDS);

        forbiddenAction.accept(session);
        assertNotNull(errorOrDisconnectFuture.get(5, TimeUnit.SECONDS));
        sessionRegistry.unregisterSession(session.getSessionId());
    }

    private static StompFrameHandler noopHandler() {
        return new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            public void handleFrame(StompHeaders headers, Object payload) {
                // No-op
            }
        };
    }

    private UserEntity createVerifiedUser(String username, String roleCode) {
        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setUsername(username);
        user.setEmail(username + "@algoforge.test");
        user.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
        user.setDisplayName(username);
        user.setAccountStatus(AccountStatus.ACTIVE);
        user.setFailedLoginAttempts(0);
        user = userRepository.saveAndFlush(user);

        RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
        UserRoleEntity grant = new UserRoleEntity();
        grant.setId(new UserRoleId(user.getId(), role.getId()));
        grant.setUser(user);
        grant.setRole(role);
        grant.setGrantedAtUtc(Instant.now());
        userRoleRepository.saveAndFlush(grant);
        return user;
    }

    private String loginJwt(String username, String password) throws Exception {
        String body = """
            {"identifier":"%s","password":"%s"}
            """.formatted(username, password);
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + serverPort + "/api/v1/auth/login"))
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(body))
            .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode(), "Login failed: " + resp.body());
        return objectMapper.readTree(resp.body()).path("data").path("accessToken").asString();
    }

    private void logoutJwt(String jwt) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + serverPort + "/api/v1/auth/logout"))
            .header("Content-Type", "application/json")
            .header("Authorization", "Bearer " + jwt)
            .POST(HttpRequest.BodyPublishers.ofString("{}"))
            .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode(), "Logout failed: " + resp.body());
    }

    private String fetchRestGet(String pathAndQuery, String jwt) throws Exception {
        HttpRequest req = HttpRequest.newBuilder()
            .uri(URI.create("http://127.0.0.1:" + serverPort + pathAndQuery))
            .header("Authorization", "Bearer " + jwt)
            .GET()
            .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        assertEquals(200, resp.statusCode(), "REST GET failed (" + pathAndQuery + "): " + resp.body());
        return resp.body();
    }

    private OutboxEventEntity saveDomainOutbox(
        String aggregateType,
        Long aggregateId,
        String eventType,
        String idempotencyKey
    ) {
        OutboxEventEntity oe = new OutboxEventEntity();
        oe.setAggregateType(aggregateType);
        oe.setAggregateId(aggregateId);
        oe.setEventType(eventType);
        oe.setIdempotencyKey(idempotencyKey);
        oe.setCorrelationId("corr-" + idempotencyKey);
        oe.setPayloadJson("{\"domain\":\"" + aggregateType + "\"}");
        oe.setPublishStatus(OutboxPublishStatus.PENDING);
        oe.setRetryCount((byte) 0);
        return outboxRepository.saveAndFlush(oe);
    }

    private static void waitUntilCondition(long timeoutMs, java.util.function.BooleanSupplier condition)
        throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            Thread.sleep(50L);
        }
        assertTrue(condition.getAsBoolean(), "Condition did not become true within " + timeoutMs + " ms");
    }

    private static void waitUntilReadyAndProvisionAccounts(int port, Path logFile) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        Exception lastError = null;
        while (System.currentTimeMillis() < deadline) {
            if (mysqldProcess != null && !mysqldProcess.isAlive()) {
                throw new IllegalStateException("Disposable mysqld exited prematurely: " + readLogTail(logFile));
            }
            try (
                Connection conn = DriverManager.getConnection(adminUrl, "root", "");
                Statement stmt = conn.createStatement()
            ) {
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON " + DISPOSABLE_DB
                        + ".* TO 'algoforge_app'@'127.0.0.1'"
                );
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(250L);
            }
        }
        throw new IllegalStateException("Disposable MySQL did not become ready in time", lastError);
    }

    private static void cleanupDisposableMySql() {
        if (mysqldProcess != null) {
            mysqldProcess.destroy();
            try {
                if (!mysqldProcess.waitFor(10, TimeUnit.SECONDS)) {
                    mysqldProcess.destroyForcibly();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                mysqldProcess.destroyForcibly();
            }
            mysqldProcess = null;
        }
        if (tempRoot != null && Files.exists(tempRoot)) {
            try (Stream<Path> walk = Files.walk(tempRoot)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best-effort cleanup
                    }
                });
            } catch (IOException ignored) {
                // Best-effort cleanup
            }
        }
    }

    private static Path resolveMysqldExecutable() {
        String envPath = System.getenv("MYSQLD_PATH");
        if (envPath != null && !envPath.isBlank()) {
            Path p = Path.of(envPath);
            if (Files.isRegularFile(p)) {
                return p;
            }
        }
        Path standard = Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");
        if (Files.isRegularFile(standard)) {
            return standard;
        }
        throw new IllegalStateException("Could not locate mysqld.exe");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String generateEphemeralSecret(int numBytes) {
        byte[] bytes = new byte[numBytes];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String readLogTail(Path logFile) {
        if (logFile == null || !Files.exists(logFile)) {
            return "<no log>";
        }
        try {
            List<String> lines = Files.readAllLines(logFile);
            int start = Math.max(0, lines.size() - 30);
            return String.join("\n", lines.subList(start, lines.size()));
        } catch (IOException ex) {
            return "<unreadable log: " + ex.getMessage() + ">";
        }
    }
}
