package com.algoforge;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.audit.StrategyDeploymentAuditService;
import com.algoforge.service.audit.SystemMonitoringService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordServiceHealthCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordStrategyDeploymentAuditCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordSystemEventCommand;
import com.algoforge.config.WebSocketNotificationProperties;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationDeliveryTransport;
import com.algoforge.service.notification.NotificationOutboxDispatcher;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.UnavailableWebSocketNotificationTransport;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.websocket.WebSocketNotificationSessionRegistry;
import com.algoforge.service.notification.websocket.WebSocketNotificationTransport;
import com.algoforge.web.audit.AuditController;
import com.algoforge.web.audit.MonitoringController;
import org.springframework.context.ApplicationContext;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated disposable MySQL 8.0.46 MockMvc + JWT verification for Phase 16.4.2.9.2.4:
 * /api/v1/notifications/**, /api/v1/audit/**, and /api/v1/monitoring/** REST APIs,
 * V12 RBAC matrix across VIEWER/OPERATOR/RISK_OFFICER/ADMIN, strict user ownership,
 * validation error envelopes, non-mutating GET monitoring guarantee, and zero audit mutations.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationAuditMonitoringApiIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_api_rbac_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private DataSource dataSource;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationService notificationService;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private ConfigurationChangeLogRepository configChangeLogRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeConnectionEventRepository exchangeConnectionEventRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository deploymentRecordRepository;
    @Autowired private StrategyDeploymentAuditService deploymentAuditService;
    @Autowired private SystemMonitoringService systemMonitoringService;
    @Autowired private ApplicationContext applicationContext;
    @Autowired private WebSocketNotificationProperties webSocketProperties;
    @Autowired private NotificationDeliveryTransport deliveryTransport;
    @Autowired private NotificationOutboxDispatcher outboxDispatcher;

    @Value("${algoforge.exchange.delta-india.enabled:false}")
    private boolean deltaExchangeEnabled;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-api-");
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
            new Thread(NotificationAuditMonitoringApiIntegrationTest::cleanupDisposableMySql)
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "10");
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
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.security.lockout.max-failed-attempts", () -> "5");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    void verifiesNotificationAuditAndMonitoringRestApisRbacOwnershipAndValidationEnvelopes() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", conn.getCatalog());
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
        }
        assertFalse(deltaExchangeEnabled);

        String pass = "ApiRbac!2026";
        UserEntity viewer = createVerifiedUserWithRole("api_viewer", "api.viewer@algoforge.test", pass, RbacConstants.ROLE_VIEWER);
        UserEntity operator1 = createVerifiedUserWithRole("api_op1", "api.op1@algoforge.test", pass, RbacConstants.ROLE_OPERATOR);
        UserEntity operator2 = createVerifiedUserWithRole("api_op2", "api.op2@algoforge.test", pass, RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = createVerifiedUserWithRole("api_risk", "api.risk@algoforge.test", pass, RbacConstants.ROLE_RISK_OFFICER);
        UserEntity admin = createVerifiedUserWithRole("api_admin", "api.admin@algoforge.test", pass, RbacConstants.ROLE_ADMIN);

        String viewerJwt = loginJwt("api_viewer", pass);
        String op1Jwt = loginJwt("api_op1", pass);
        String op2Jwt = loginJwt("api_op2", pass);
        String riskJwt = loginJwt("api_risk", pass);
        String adminJwt = loginJwt("api_admin", pass);

        // Seed inbox items for VIEWER and OPERATOR 1
        NotificationResponse viewerNotif = notificationService.createNotification(new CreateNotificationCommand(
            viewer.getId(), "AUTH_SECURITY_ALERT", null, "AUTH", null, null,
            Map.of(), Map.of("event", "login"), "api-viewer-1", "corr-v1", null, null, null, null, null
        ));
        NotificationResponse op1Notif1 = notificationService.createNotification(new CreateNotificationCommand(
            operator1.getId(), "PAPER_FILL", null, "PAPER", null, null,
            Map.of(), null, "api-op1-1", "corr-op1-1", null, null, null, null, null
        ));
        NotificationResponse op1Notif2 = notificationService.createNotification(new CreateNotificationCommand(
            operator1.getId(), "RISK_LIMIT_BREACH", null, "RISK", null, null,
            Map.of(), null, "api-op1-2", "corr-op1-2", null, null, null, null, null
        ));

        // Seed Audit, Security, Config, Deployment Audit, Exchange Connection, System Event, and Health Snapshot
        AuditLogEntity seededAudit = seedAuditLog(operator1, "PAPER_ORDER_CREATED", "PaperOrder", "po-1", "corr-aud-1");
        SecurityEventEntity seededSec = seedSecurityEvent(operator1, "LOGIN_SUCCESS", SecurityEventSeverity.INFO, SecurityEventOutcome.SUCCESS);
        ConfigurationChangeLogEntity seededCfg = seedConfigChange(riskOfficer, ConfigChangeDomain.RISK, "risk_configurations", 1L);
        StrategyVersionEntity ver = createStrategyVersion(operator1, "api-audit-strat");
        StrategyDeploymentRecordEntity depRec = createDeploymentRecord(ver, operator1);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                "seed_op", null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_STRATEGY_DEPLOY_PAPER))
            )
        );
        deploymentAuditService.recordDeploymentAudit(new RecordStrategyDeploymentAuditCommand(
            ver.getExternalUuid(), depRec.getExternalUuid(), operator1.getId(),
            DeploymentAuditAction.REQUESTED, false, "API audit test request", "corr-dep-api", "127.0.0.1"
        ));
        SecurityContextHolder.clearContext();

        seedExchangeConnectionEvent();
        systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
            "algoforge-paper-engine", "API_TEST_EVENT", SystemEventSeverity.INFO, "corr-sys-api", Map.of("ok", true)
        ));
        systemMonitoringService.recordServiceHealthEvent(new RecordServiceHealthCommand(
            SystemMonitoringService.COMPONENT_DELTA_EXCHANGE,
            ServiceHealthStatus.STANDBY,
            0,
            "Delta Exchange integration disabled"
        ));

        // 1. Unauthenticated requests rejected with 401 and ApiErrorResponse envelope
        for (String getPath : List.of(
            "/api/v1/notifications",
            "/api/v1/notifications/unread-count",
            "/api/v1/audit/logs",
            "/api/v1/monitoring/system-events",
            "/api/v1/monitoring/service-health/latest"
        )) {
            mockMvc.perform(get(getPath))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.status").value(401));
        }
        mockMvc.perform(patch("/api/v1/notifications/" + viewerNotif.externalUuid() + "/read"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.success").value(false));

        // 2. VIEWER notification READ endpoints allowed (GET)
        mockMvc.perform(get("/api/v1/notifications/")
                .header("Authorization", "Bearer " + viewerJwt)
                .header("X-Correlation-Id", "corr-view-feed"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.success").value(true))
            .andExpect(jsonPath("$.meta.correlationId").value("corr-view-feed"))
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].externalUuid").value(viewerNotif.externalUuid().toString()))
            .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unreadCount").value(1));

        mockMvc.perform(get("/api/v1/notifications/" + viewerNotif.externalUuid())
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.templateCode").value("AUTH_SECURITY_ALERT"));

        mockMvc.perform(get("/api/v1/notifications/preferences")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data").isArray());

        // 3. VIEWER notification MUTATIONS + AUDIT + MONITORING denied with 403 Forbidden
        mockMvc.perform(patch("/api/v1/notifications/" + viewerNotif.externalUuid() + "/read")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.success").value(false))
            .andExpect(jsonPath("$.status").value(403));

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/notifications/" + viewerNotif.externalUuid())
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/notifications/preferences/RISK")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"inAppEnabled":true,"websocketToastEnabled":false,"minSeverity":"WARNING"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/audit/logs").header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/monitoring/system-events").header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/monitoring/service-health/latest").header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());

        // 4. OPERATOR notification management allowed, audit/monitoring denied
        mockMvc.perform(patch("/api/v1/notifications/" + op1Notif1.externalUuid() + "/read")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.isRead").value(true))
            .andExpect(jsonPath("$.data.readAtUtc").isNotEmpty());

        mockMvc.perform(get("/api/v1/notifications/unread-count")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unreadCount").value(1));

        mockMvc.perform(put("/api/v1/notifications/preferences/RISK")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"inAppEnabled":true,"websocketToastEnabled":false,"minSeverity":"CRITICAL","muteUntilUtc":null}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.eventSource").value("RISK"))
            .andExpect(jsonPath("$.data.websocketToastEnabled").value(false))
            .andExpect(jsonPath("$.data.minSeverity").value("CRITICAL"));

        mockMvc.perform(patch("/api/v1/notifications/read-all")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.markedCount").value(1));

        mockMvc.perform(delete("/api/v1/notifications/" + op1Notif2.externalUuid())
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.deletedAtUtc").isNotEmpty());

        mockMvc.perform(get("/api/v1/notifications")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalElements").value(1));

        // 5. OPERATOR audit & monitoring access denied (403)
        mockMvc.perform(get("/api/v1/audit/logs").header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit/security-events").header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/audit/config-changes").header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/monitoring/system-events").header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/monitoring/service-health").header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isForbidden());

        // 6. Cross-user notification ownership rejection (OPERATOR 2 -> OPERATOR 1)
        mockMvc.perform(get("/api/v1/notifications/" + op1Notif1.externalUuid())
                .header("Authorization", "Bearer " + op2Jwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("NOTIFICATION_OWNERSHIP_DENIED"));

        mockMvc.perform(patch("/api/v1/notifications/" + op1Notif1.externalUuid() + "/read")
                .header("Authorization", "Bearer " + op2Jwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("NOTIFICATION_OWNERSHIP_DENIED"));

        mockMvc.perform(delete("/api/v1/notifications/" + op1Notif1.externalUuid())
                .header("Authorization", "Bearer " + op2Jwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("NOTIFICATION_OWNERSHIP_DENIED"));

        // Verify op1Notif1 was NOT soft-deleted by intruder op2
        assertTrue(notificationRepository.findByExternalUuidAndUser_IdAndDeletedAtUtcIsNull(
            op1Notif1.externalUuid(), operator1.getId()
        ).isPresent());

        // 7. RISK_OFFICER and ADMIN audit & monitoring access allowed
        for (String privilegedJwt : List.of(riskJwt, adminJwt)) {
            mockMvc.perform(get("/api/v1/audit/logs")
                    .param("correlationId", "corr-aud-1")
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.items[0].externalUuid").value(seededAudit.getExternalUuid().toString()));

            mockMvc.perform(get("/api/v1/audit/logs/" + seededAudit.getExternalUuid())
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eventType").value("PAPER_ORDER_CREATED"));

            mockMvc.perform(get("/api/v1/audit/security-events")
                    .param("severity", "INFO")
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[*].externalUuid", hasItem(seededSec.getExternalUuid().toString())));

            mockMvc.perform(get("/api/v1/audit/config-changes")
                    .param("configDomain", "RISK")
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].externalUuid").value(seededCfg.getExternalUuid().toString()));

            mockMvc.perform(get("/api/v1/audit/deployment-audits")
                    .param("strategyVersionUuid", ver.getExternalUuid().toString())
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].auditAction").value("REQUESTED"));

            mockMvc.perform(get("/api/v1/audit/exchange-connection-events")
                    .param("exchangeCode", "DELTA_INDIA")
                    .header("Authorization", "Bearer " + privilegedJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items[0].connectionState").value("DISCONNECTED"));
        }

        // MonitoringController: read-only GETs never invoke active writes or invent healthy status
        long healthRowsBeforeReads = serviceHealthEventRepository.count();
        mockMvc.perform(get("/api/v1/monitoring/system-events")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].eventCode").value("API_TEST_EVENT"));

        mockMvc.perform(get("/api/v1/monitoring/service-health")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].componentName").value(SystemMonitoringService.COMPONENT_DELTA_EXCHANGE));

        mockMvc.perform(get("/api/v1/monitoring/service-health/latest")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[0].healthStatus").value("STANDBY"));

        mockMvc.perform(get("/api/v1/monitoring/service-health/" + SystemMonitoringService.COMPONENT_DELTA_EXCHANGE)
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.healthStatus").value("STANDBY"));

        mockMvc.perform(get("/api/v1/monitoring/service-health/UNCHECKED_COMPONENT")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.code").value("COMPONENT_HEALTH_NOT_FOUND"));

        assertEquals(healthRowsBeforeReads, serviceHealthEventRepository.count());

        // 8. Validation: invalid pagination, invalid UUID, invalid date range, invalid body
        mockMvc.perform(get("/api/v1/notifications?page=-1&size=20")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/audit/logs?page=0&size=500")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/monitoring/service-health?page=0&size=0")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/notifications/not-a-uuid")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(get("/api/v1/audit/logs")
                .param("fromUtc", "2026-12-04T10:00:00Z")
                .param("toUtc", "2026-12-03T10:00:00Z")
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

        mockMvc.perform(put("/api/v1/notifications/preferences/RISK")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        mockMvc.perform(put("/api/v1/notifications/preferences/invalid$source!")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"inAppEnabled":true,"websocketToastEnabled":true,"minSeverity":"WARNING"}
                    """))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));

        // 9. Verify AuditController and MonitoringController expose ZERO write/delete endpoints
        for (Class<?> readOnlyController : List.of(AuditController.class, MonitoringController.class)) {
            for (Method method : readOnlyController.getDeclaredMethods()) {
                assertFalse(method.isAnnotationPresent(PostMapping.class));
                assertFalse(method.isAnnotationPresent(PutMapping.class));
                assertFalse(method.isAnnotationPresent(PatchMapping.class));
                assertFalse(method.isAnnotationPresent(DeleteMapping.class));
                RequestMapping rm = method.getAnnotation(RequestMapping.class);
                if (rm != null) {
                    for (RequestMethod httpMethod : rm.method()) {
                        assertEquals(RequestMethod.GET, httpMethod);
                    }
                }
            }
        }

        // HTTP write attempts against audit/monitoring endpoints do not succeed
        mockMvc.perform(delete("/api/v1/audit/logs/" + seededAudit.getExternalUuid())
                .header("Authorization", "Bearer " + adminJwt))
            .andExpect(status().is4xxClientError());
        mockMvc.perform(post("/api/v1/audit/logs")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
            .andExpect(status().is4xxClientError());

        // 10. WebSocket disabled by default; Unavailable transport active and REST inbox remains intact
        assertFalse(webSocketProperties.isEnabled());
        assertTrue(applicationContext.getBeansOfType(WebSocketNotificationTransport.class).isEmpty());
        assertTrue(applicationContext.getBeansOfType(WebSocketNotificationSessionRegistry.class).isEmpty());
        assertTrue(deliveryTransport instanceof UnavailableWebSocketNotificationTransport);
        outboxDispatcher.dispatchPendingBatch(50);
        mockMvc.perform(get("/api/v1/notifications/unread-count")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unreadCount").value(1));
    }

    private UserEntity createVerifiedUserWithRole(
        String username,
        String email,
        String rawPassword,
        String roleCode
    ) {
        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setUsername(username);
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(rawPassword));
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
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"%s","password":"%s"}
                    """.formatted(username, password)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
            .path("data").path("accessToken").asString();
    }

    private AuditLogEntity seedAuditLog(
        UserEntity actor,
        String eventType,
        String entityType,
        String entityId,
        String correlationId
    ) {
        AuditLogEntity entity = new AuditLogEntity();
        entity.setActorUser(actor);
        entity.setActorType(AuditActorType.USER);
        entity.setEventType(eventType);
        entity.setEntityType(entityType);
        entity.setEntityId(entityId);
        entity.setActionSummary("Seeded " + eventType);
        entity.setCorrelationId(correlationId);
        entity.setIpAddress("127.0.0.1");
        entity.setOccurredAtUtc(Instant.now());
        return auditLogRepository.saveAndFlush(entity);
    }

    private SecurityEventEntity seedSecurityEvent(
        UserEntity user,
        String eventType,
        SecurityEventSeverity severity,
        SecurityEventOutcome outcome
    ) {
        SecurityEventEntity entity = new SecurityEventEntity();
        entity.setUser(user);
        entity.setSecurityEventType(eventType);
        entity.setSeverity(severity);
        entity.setOutcome(outcome);
        entity.setSourceIp("127.0.0.1");
        entity.setDetail("API integration test security event");
        entity.setOccurredAtUtc(Instant.now());
        return securityEventRepository.saveAndFlush(entity);
    }

    private ConfigurationChangeLogEntity seedConfigChange(
        UserEntity actor,
        ConfigChangeDomain domain,
        String targetTable,
        Long targetRecordId
    ) {
        ConfigurationChangeLogEntity entity = new ConfigurationChangeLogEntity();
        entity.setChangedByUser(actor);
        entity.setConfigDomain(domain);
        entity.setTargetTable(targetTable);
        entity.setTargetRecordId(targetRecordId);
        entity.setNewJson("{\"verified\":true}");
        entity.setChangeReason("API integration test config change");
        entity.setTwoFactorVerified(Boolean.FALSE);
        entity.setChangedAtUtc(Instant.now());
        return configChangeLogRepository.saveAndFlush(entity);
    }

    private void seedExchangeConnectionEvent() {
        ExchangeEntity exchange = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseGet(() -> {
            ExchangeEntity ex = new ExchangeEntity();
            ex.setExternalUuid(UuidV7Generator.generate());
            ex.setExchangeCode("DELTA_INDIA");
            ex.setDisplayName("Delta Exchange India");
            ex.setRestBaseUrl("https://api.india.delta.exchange");
            ex.setWsBaseUrl("wss://socket.india.delta.exchange");
            ex.setIsActive(Boolean.FALSE);
            return exchangeRepository.saveAndFlush(ex);
        });
        com.algoforge.entity.ExchangeConnectionEventEntity event = new com.algoforge.entity.ExchangeConnectionEventEntity();
        event.setExchange(exchange);
        event.setChannelType(ExchangeChannelType.REST);
        event.setConnectionState(ExchangeChannelConnectionState.DISCONNECTED);
        event.setReasonDetail("Delta disabled");
        event.setOccurredAtUtc(Instant.now());
        exchangeConnectionEventRepository.saveAndFlush(event);
    }

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug) {
        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(owner);
        strat.setSlug(slug);
        strat.setName("Strategy " + slug);
        strat = strategyRepository.saveAndFlush(strat);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setCreatedBy(owner);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("f".repeat(64));
        ver.setDslSpecJson("{\"name\":\"" + slug + "\"}");
        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
        ver.setIsImmutable(Boolean.TRUE);
        ver.setLockedAtUtc(Instant.now());
        return strategyVersionRepository.saveAndFlush(ver);
    }

    private StrategyDeploymentRecordEntity createDeploymentRecord(StrategyVersionEntity ver, UserEntity actor) {
        StrategyDeploymentRecordEntity rec = new StrategyDeploymentRecordEntity();
        rec.setExternalUuid(UuidV7Generator.generate());
        rec.setStrategyVersion(ver);
        rec.setRequestedBy(actor);
        rec.setTargetMode(DeploymentTargetMode.PAPER);
        rec.setDeploymentStatus(DeploymentStatus.REQUESTED);
        rec.setNotes("API test deployment record");
        return deploymentRecordRepository.saveAndFlush(rec);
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
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(150);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to become ready: " + readLogTail(logFile), lastError);
    }

    private static String generateEphemeralSecret(int byteLength) {
        byte[] buf = new byte[byteLength];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static Path resolveMysqldExecutable() {
        List<Path> candidates = new ArrayList<>();
        String mysqlHome = System.getenv("MYSQL_HOME");
        if (mysqlHome != null && !mysqlHome.isBlank()) {
            candidates.add(Path.of(mysqlHome, "bin", "mysqld.exe"));
        }
        candidates.add(Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe"));
        for (Path candidate : candidates) {
            if (Files.isExecutable(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 instance");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void cleanupDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (
                Connection conn = DriverManager.getConnection(
                    "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true",
                    "root",
                    ""
                );
                Statement stmt = conn.createStatement()
            ) {
                stmt.execute("SHUTDOWN");
            } catch (Exception ignored) {
                // Fall back to process termination
            }
            try {
                if (!proc.waitFor(10, TimeUnit.SECONDS)) {
                    proc.destroy();
                    if (!proc.waitFor(5, TimeUnit.SECONDS)) {
                        proc.destroyForcibly();
                        proc.waitFor(5, TimeUnit.SECONDS);
                    }
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempRoot != null) {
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

    private static String readLogTail(Path logFile) {
        if (!Files.exists(logFile)) {
            return "<no log>";
        }
        try {
            List<String> lines = Files.readAllLines(logFile);
            int from = Math.max(0, lines.size() - 20);
            return String.join("\n", lines.subList(from, lines.size()));
        } catch (IOException ex) {
            return "<unreadable log: " + ex.getMessage() + ">";
        }
    }
}
