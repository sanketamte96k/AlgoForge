package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.audit.AuditQueryService;
import com.algoforge.service.audit.StrategyDeploymentAuditService;
import com.algoforge.service.audit.SystemMonitoringService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.AuditLogFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.AuditLogResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ConfigurationChangeFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ConfigurationChangeLogResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ExchangeConnectionEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ExchangeConnectionEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.PlatformHealthSummaryResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordServiceHealthCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordStrategyDeploymentAuditCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordSystemEventCommand;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SecurityEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SecurityEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthEventResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.ServiceHealthFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.StrategyDeploymentAuditResponse;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventFilter;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.SystemEventResponse;
import java.io.IOException;
import java.lang.reflect.Method;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Isolated disposable MySQL 8.0.46 verification for Phase 16.4.2.9.2.3:
 * AuditQueryService filters &amp; UTC date boundaries, StrategyDeploymentAuditService
 * append-only recording/retrieval, SystemMonitoringService measurable health probes &amp;
 * Delta Exchange disabled STANDBY reporting, append-only immutability, pagination, and RBAC checks.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class AuditAndMonitoringServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_audit_mon_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired private DataSource dataSource;
    @Autowired private AuditQueryService auditQueryService;
    @Autowired private StrategyDeploymentAuditService strategyDeploymentAuditService;
    @Autowired private SystemMonitoringService systemMonitoringService;

    @Autowired private UserRepository userRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private ExchangeConnectionEventRepository exchangeConnectionEventRepository;
    @Autowired private ConfigurationChangeLogRepository configurationChangeLogRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository deploymentRecordRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @Value("${algoforge.exchange.delta-india.enabled:false}")
    private boolean deltaExchangeEnabled;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-audit-mon-");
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
            throw new IllegalStateException(
                "Failed to initialize disposable MySQL data dir: " + readLogTail(logFile)
            );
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
            new Thread(AuditAndMonitoringServiceIntegrationTest::cleanupDisposableMySql)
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

    @AfterEach
    void clearSecurityContext() {
        SecurityContextHolder.clearContext();
    }

    @DynamicPropertySource
    static void overrideProperties(DynamicPropertyRegistry registry) {
        String runtimeUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
    }

    @Test
    void auditQueryFiltersUtcBoundariesPaginationOrderingAndImmutabilityWorkCorrectly() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", conn.getCatalog());
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
        }
        assertFalse(deltaExchangeEnabled);

        UserEntity alice = createUser("audit_alice");
        UserEntity bob = createUser("audit_bob");

        Instant t0 = Instant.parse("2026-12-01T00:00:00Z");
        Instant t1 = Instant.parse("2026-12-02T12:00:00Z");
        Instant t2 = Instant.parse("2026-12-03T18:30:00Z");

        // Record historical security + audit logs with controlled UTC timestamps
        insertHistoricalSecurityAndAudit(
            alice, AuditActorType.USER, "AUTH_LOGIN_SUCCESS", SecurityEventSeverity.INFO,
            SecurityEventOutcome.SUCCESS, "User", "user-" + alice.getId(), "Alice login", "corr-a-1", t0
        );
        insertHistoricalSecurityAndAudit(
            bob, AuditActorType.RISK_ENGINE, "RISK_LIMIT_BREACH", SecurityEventSeverity.CRITICAL,
            SecurityEventOutcome.BLOCKED, "Portfolio", "port-99", "Risk breach halted", "corr-b-1", t1
        );
        insertHistoricalSecurityAndAudit(
            alice, AuditActorType.USER, "AUTH_LOGIN_FAILED", SecurityEventSeverity.WARNING,
            SecurityEventOutcome.FAILURE, "User", "user-" + alice.getId(), "Bad password", "corr-a-2", t2
        );

        // Seed configuration change logs
        ConfigurationChangeLogEntity cfgRisk = saveConfigChange(
            alice, ConfigChangeDomain.RISK, "risk_configurations", 11L, false, "Init paper risk", t0
        );
        ConfigurationChangeLogEntity cfgNotif = saveConfigChange(
            bob, ConfigChangeDomain.NOTIFICATIONS, "notification_preferences", 22L, true, "Mute alerts", t2
        );

        // Seed exchange connection events (Delta disabled)
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeAccountEntity exchAcct = createExchangeAccount(bob, delta, "audit-sim-acct");
        saveExchangeConnectionEvent(
            delta, null, ExchangeChannelType.REST, ExchangeChannelConnectionState.DISCONNECTED, "Delta disabled", t0
        );
        saveExchangeConnectionEvent(
            delta, exchAcct, ExchangeChannelType.WEBSOCKET_PRIVATE, ExchangeChannelConnectionState.DISCONNECTED, "Private WS disabled", t2
        );

        authenticateAs("auditor", "AUDIT_READ");

        // 1. Audit log filters: actor, entityType, eventType, correlationId, UTC window
        PagedData<AuditLogResponse> byAlice = auditQueryService.queryAuditLogs(
            new AuditLogFilter(null, null, alice.getExternalUuid(), null, null, null, null, null),
            PageRequest.of(0, 10)
        );
        assertEquals(2, byAlice.items().size());
        // Deterministic descending order: t2 before t0
        assertEquals("corr-a-2", byAlice.items().get(0).correlationId());
        assertEquals("corr-a-1", byAlice.items().get(1).correlationId());

        PagedData<AuditLogResponse> byRiskWindow = auditQueryService.queryAuditLogs(
            new AuditLogFilter(
                "RISK_LIMIT_BREACH", AuditActorType.RISK_ENGINE, null, "Portfolio", "port-99", "corr-b-1", t1, t1
            ),
            PageRequest.of(0, 10)
        );
        assertEquals(1, byRiskWindow.items().size());
        AuditLogResponse fetchedByUuid = auditQueryService.getAuditLog(byRiskWindow.items().get(0).externalUuid());
        assertEquals("Risk breach halted", fetchedByUuid.actionSummary());

        // Null filter works safely with bounded pagination
        assertTrue(auditQueryService.queryAuditLogs(null, PageRequest.of(0, 10)).items().size() >= 3);

        // Pagination deterministic slicing across pages within isolated UTC window [t0, t2]
        AuditLogFilter windowFilter = new AuditLogFilter(null, null, null, null, null, null, t0, t2);
        PagedData<AuditLogResponse> page0 = auditQueryService.queryAuditLogs(windowFilter, PageRequest.of(0, 2));
        PagedData<AuditLogResponse> page1 = auditQueryService.queryAuditLogs(windowFilter, PageRequest.of(1, 2));
        assertEquals(2, page0.items().size());
        assertTrue(page0.hasNext());
        assertEquals(1, page1.items().size());
        assertEquals(t2, page0.items().get(0).occurredAtUtc());
        assertEquals(t1, page0.items().get(1).occurredAtUtc());
        assertEquals(t0, page1.items().get(0).occurredAtUtc());

        // Invalid date range rejected
        assertThrows(
            BusinessRuleViolationException.class,
            () -> auditQueryService.queryAuditLogs(
                new AuditLogFilter(null, null, null, null, null, null, t2, t0),
                PageRequest.of(0, 10)
            )
        );

        // 2. Security event filters
        PagedData<SecurityEventResponse> criticalSec = auditQueryService.querySecurityEvents(
            new SecurityEventFilter(null, SecurityEventSeverity.CRITICAL, SecurityEventOutcome.BLOCKED, null, t0, t2),
            PageRequest.of(0, 10)
        );
        assertEquals(1, criticalSec.items().size());
        assertEquals("RISK_LIMIT_BREACH", criticalSec.items().get(0).securityEventType());
        assertEquals(
            criticalSec.items().get(0).externalUuid(),
            auditQueryService.getSecurityEvent(criticalSec.items().get(0).externalUuid()).externalUuid()
        );

        // 3. Configuration change filters
        PagedData<ConfigurationChangeLogResponse> riskCfgs = auditQueryService.queryConfigurationChanges(
            new ConfigurationChangeFilter(ConfigChangeDomain.RISK, "risk_configurations", 11L, alice.getExternalUuid(), false, t0, t1),
            PageRequest.of(0, 10)
        );
        assertEquals(1, riskCfgs.items().size());
        assertEquals(
            cfgRisk.getExternalUuid(),
            auditQueryService.getConfigurationChange(riskCfgs.items().get(0).externalUuid()).externalUuid()
        );

        PagedData<ConfigurationChangeLogResponse> twoFaCfgs = auditQueryService.queryConfigurationChanges(
            new ConfigurationChangeFilter(null, null, null, null, true, null, null),
            PageRequest.of(0, 10)
        );
        assertEquals(1, twoFaCfgs.items().size());
        assertEquals(cfgNotif.getExternalUuid(), twoFaCfgs.items().get(0).externalUuid());

        // 4. Exchange connection event filters
        PagedData<ExchangeConnectionEventResponse> wsDisabled = auditQueryService.queryExchangeConnectionEvents(
            new ExchangeConnectionEventFilter(
                "DELTA_INDIA",
                exchAcct.getExternalUuid(),
                ExchangeChannelType.WEBSOCKET_PRIVATE,
                ExchangeChannelConnectionState.DISCONNECTED,
                t1,
                t2
            ),
            PageRequest.of(0, 10)
        );
        assertEquals(1, wsDisabled.items().size());
        assertEquals("DELTA_INDIA", wsDisabled.items().get(0).exchangeCode());

        // Append-only contract: zero update/delete methods on audit & monitoring services + DB triggers block DML tampering
        for (Class<?> svc : List.of(AuditQueryService.class, StrategyDeploymentAuditService.class, SystemMonitoringService.class)) {
            for (Method method : svc.getDeclaredMethods()) {
                String name = method.getName().toLowerCase();
                assertFalse(
                    name.startsWith("update") || name.startsWith("delete") || name.startsWith("remove") || name.startsWith("modify"),
                    "Unexpected mutating audit/monitoring service method: " + svc.getSimpleName() + "." + method.getName()
                );
            }
        }
        try (Connection appConn = dataSource.getConnection(); Statement stmt = appConn.createStatement()) {
            SQLException updEx = assertThrows(
                SQLException.class,
                () -> stmt.executeUpdate("UPDATE configuration_change_logs SET change_reason = 'tamper'")
            );
            assertEquals("45000", updEx.getSQLState());
        }
    }

    @Test
    void strategyDeploymentAuditAndServiceAuthorizationAssumptionsWorkProperly() {
        UserEntity owner = createUser("deploy_owner");
        UserEntity other = createUser("deploy_other");
        StrategyVersionEntity ver = createStrategyVersion(owner, "deploy-audit-strat");
        StrategyDeploymentRecordEntity depRec = createPaperDeploymentRecord(ver, owner);

        // Unauthorized VIEWER cannot record deployment audit or query AuditQueryService / SystemMonitoringService
        authenticateAs("viewer_user", "STRATEGY_READ", "NOTIFICATION_READ");
        assertThrows(
            AccessDeniedException.class,
            () -> strategyDeploymentAuditService.recordDeploymentAudit(new RecordStrategyDeploymentAuditCommand(
                ver.getExternalUuid(), depRec.getExternalUuid(), owner.getId(),
                DeploymentAuditAction.REQUESTED, false, "Should fail", "corr-dep-denied", "127.0.0.1"
            ))
        );
        assertThrows(
            AccessDeniedException.class,
            () -> auditQueryService.queryAuditLogs(null, PageRequest.of(0, 10))
        );
        assertThrows(
            AccessDeniedException.class,
            () -> systemMonitoringService.getLatestHealthStatuses(PageRequest.of(0, 10))
        );
        assertThrows(
            AccessDeniedException.class,
            () -> systemMonitoringService.checkAndRecordCoreComponentHealth()
        );

        // Non-owner with STRATEGY_READ (without AUDIT_READ) denied reading owner's deployment audits
        assertThrows(
            UnauthorizedOperationException.class,
            () -> strategyDeploymentAuditService.listForStrategyVersion(
                ver.getExternalUuid(), other.getId(), false, PageRequest.of(0, 10)
            )
        );

        // OPERATOR can record paper deployment audit & view own strategy deployment audit, denied AUDIT_READ
        authenticateAs("operator_user", "STRATEGY_DEPLOY_PAPER", "STRATEGY_READ");
        assertThrows(
            AccessDeniedException.class,
            () -> auditQueryService.querySecurityEvents(null, PageRequest.of(0, 10))
        );

        StrategyDeploymentAuditResponse requested = strategyDeploymentAuditService.recordDeploymentAudit(
            new RecordStrategyDeploymentAuditCommand(
                ver.getExternalUuid(), depRec.getExternalUuid(), owner.getId(),
                DeploymentAuditAction.REQUESTED, false, "Paper deployment requested", "corr-dep-1", "127.0.0.1"
            )
        );
        assertEquals(DeploymentAuditAction.REQUESTED, requested.auditAction());
        assertFalse(requested.twoFactorVerified());

        // MANUAL_APPROVED requires 2FA verification
        assertThrows(
            BusinessRuleViolationException.class,
            () -> strategyDeploymentAuditService.recordDeploymentAudit(
                new RecordStrategyDeploymentAuditCommand(
                    ver.getExternalUuid(), depRec.getExternalUuid(), owner.getId(),
                    DeploymentAuditAction.MANUAL_APPROVED, false, "Missing 2FA", "corr-dep-2", "127.0.0.1"
                )
            )
        );

        StrategyDeploymentAuditResponse deployed = strategyDeploymentAuditService.recordDeploymentAudit(
            new RecordStrategyDeploymentAuditCommand(
                ver.getExternalUuid(), depRec.getExternalUuid(), owner.getId(),
                DeploymentAuditAction.DEPLOYED, false, "Paper deployment active", "corr-dep-3", "127.0.0.1"
            )
        );

        // Owner with STRATEGY_READ can retrieve bounded ordered audit trail (DEPLOYED before REQUESTED)
        PagedData<StrategyDeploymentAuditResponse> ownerList = strategyDeploymentAuditService.listForDeploymentRecord(
            depRec.getExternalUuid(), owner.getId(), false, PageRequest.of(0, 10)
        );
        assertEquals(2, ownerList.items().size());
        assertEquals(deployed.externalUuid(), ownerList.items().get(0).externalUuid());
        assertEquals(requested.externalUuid(), ownerList.items().get(1).externalUuid());

        // RISK_OFFICER / ADMIN with AUDIT_READ can query across users and correlate in AuditLog
        authenticateAs("risk_officer", "AUDIT_READ");
        PagedData<StrategyDeploymentAuditResponse> filteredAudits = auditQueryService.queryStrategyDeploymentAudits(
            new StrategyDeploymentAuditFilter(
                ver.getExternalUuid(), depRec.getExternalUuid(), owner.getExternalUuid(),
                DeploymentAuditAction.DEPLOYED, null, null
            ),
            PageRequest.of(0, 10)
        );
        assertEquals(1, filteredAudits.items().size());
        assertEquals(deployed.externalUuid(), filteredAudits.items().get(0).externalUuid());

        PagedData<AuditLogResponse> correlated = auditQueryService.queryAuditLogs(
            new AuditLogFilter(null, null, null, null, null, "corr-dep-3", null, null),
            PageRequest.of(0, 10)
        );
        assertEquals(1, correlated.items().size());
        assertEquals("STRATEGY_DEPLOYMENT_DEPLOYED", correlated.items().get(0).eventType());
    }

    @Test
    void systemMonitoringProbesHealthHonestlyAndQueriesSystemEventsDeterministically() throws Exception {
        // Record system events across distinct services, severities, and correlation IDs
        SystemEventResponse ev1 = systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
            "algoforge-paper-engine", "SESSION_BOOT", SystemEventSeverity.INFO, "corr-sys-1", Map.of("mode", "PAPER")
        ));
        Thread.sleep(5);
        SystemEventResponse ev2 = systemMonitoringService.recordSystemEvent(new RecordSystemEventCommand(
            "algoforge-backend", "DELTA_DISABLED_CHECK", SystemEventSeverity.WARNING, "corr-sys-2", Map.of("deltaEnabled", false)
        ));

        // Explicit manual health history seed in the past to test history ordering & latest resolution
        Instant earlier = Instant.now().minus(1, ChronoUnit.HOURS).truncatedTo(ChronoUnit.MICROS);
        RecordServiceHealthCommand manualHealthCmd = new RecordServiceHealthCommand(
            "CUSTOM_WORKER", ServiceHealthStatus.DEGRADED, 125, "Warmup queue delayed"
        );
        ServiceHealthEventResponse manual1 = systemMonitoringService.recordServiceHealthEvent(manualHealthCmd);
        Thread.sleep(10);
        ServiceHealthEventResponse manual2 = systemMonitoringService.recordServiceHealthEvent(
            new RecordServiceHealthCommand("CUSTOM_WORKER", ServiceHealthStatus.UP, 14, null)
        );

        authenticateAs("monitor_admin", "SYSTEM_MONITOR_READ");

        // System event filters & deterministic descending order
        PagedData<SystemEventResponse> allSys = systemMonitoringService.querySystemEvents(null, PageRequest.of(0, 10));
        assertEquals(2, allSys.items().size());
        assertEquals(ev2.id(), allSys.items().get(0).id());
        assertEquals(ev1.id(), allSys.items().get(1).id());

        PagedData<SystemEventResponse> warnOnly = systemMonitoringService.querySystemEvents(
            new SystemEventFilter("algoforge-backend", "DELTA_DISABLED_CHECK", SystemEventSeverity.WARNING, "corr-sys-2", earlier, Instant.now().plusSeconds(10)),
            PageRequest.of(0, 10)
        );
        assertEquals(1, warnOnly.items().size());
        assertEquals(ev2.id(), warnOnly.items().get(0).id());

        // Real probe check while paper engine has zero blockers -> DB=UP, BACKEND=UP, PAPER=UP, DELTA=STANDBY
        PlatformHealthSummaryResponse healthySummary = systemMonitoringService.checkAndRecordCoreComponentHealth();
        assertFalse(healthySummary.deltaExchangeEnabled());
        assertEquals(4, healthySummary.components().size());

        Map<String, ServiceHealthEventResponse> byComp = healthySummary.components().stream()
            .collect(java.util.stream.Collectors.toMap(ServiceHealthEventResponse::componentName, c -> c));
        assertEquals(ServiceHealthStatus.UP, byComp.get(SystemMonitoringService.COMPONENT_DATABASE).healthStatus());
        assertNotNull(byComp.get(SystemMonitoringService.COMPONENT_DATABASE).latencyMs());
        assertEquals(ServiceHealthStatus.UP, byComp.get(SystemMonitoringService.COMPONENT_BACKEND).healthStatus());
        assertEquals(ServiceHealthStatus.UP, byComp.get(SystemMonitoringService.COMPONENT_PAPER_ENGINE).healthStatus());
        assertEquals(ServiceHealthStatus.STANDBY, byComp.get(SystemMonitoringService.COMPONENT_DELTA_EXCHANGE).healthStatus());
        assertTrue(byComp.get(SystemMonitoringService.COMPONENT_DELTA_EXCHANGE).errorMessage().contains("disabled"));

        // Introduce a real unresolved PAPER_ORDER_RECOVERY PENDING row -> paper engine probe MUST report DEGRADED
        OutboxEventEntity recMarker = new OutboxEventEntity();
        recMarker.setAggregateType("PAPER_ORDER_RECOVERY");
        recMarker.setAggregateId(777L);
        recMarker.setEventType("PAPER_ORDER_UNKNOWN");
        recMarker.setIdempotencyKey("mon-rec-777");
        recMarker.setCorrelationId("corr-mon-rec");
        recMarker.setPayloadJson("{\"status\":\"UNKNOWN\"}");
        recMarker.setPublishStatus(OutboxPublishStatus.PENDING);
        recMarker.setRetryCount((byte) 0);
        outboxEventRepository.saveAndFlush(recMarker);

        PlatformHealthSummaryResponse degradedSummary = systemMonitoringService.checkAndRecordCoreComponentHealth();
        ServiceHealthEventResponse paperDegraded = degradedSummary.components().stream()
            .filter(c -> SystemMonitoringService.COMPONENT_PAPER_ENGINE.equals(c.componentName()))
            .findFirst()
            .orElseThrow();
        assertEquals(ServiceHealthStatus.DEGRADED, paperDegraded.healthStatus());
        assertTrue(paperDegraded.errorMessage().contains("PAPER_ORDER_RECOVERY"));

        // Latest component health & health history checks
        ServiceHealthEventResponse latestCustom = systemMonitoringService.getComponentLatestHealth("CUSTOM_WORKER");
        assertEquals(manual2.id(), latestCustom.id());
        assertEquals(ServiceHealthStatus.UP, latestCustom.healthStatus());

        PagedData<ServiceHealthEventResponse> customHistory = systemMonitoringService.queryServiceHealthHistory(
            new ServiceHealthFilter("CUSTOM_WORKER", null, earlier, Instant.now().plusSeconds(10)),
            PageRequest.of(0, 10)
        );
        assertEquals(2, customHistory.items().size());
        assertEquals(manual2.id(), customHistory.items().get(0).id());
        assertEquals(manual1.id(), customHistory.items().get(1).id());

        PagedData<ServiceHealthEventResponse> latestAll = systemMonitoringService.getLatestHealthStatuses(PageRequest.of(0, 10));
        assertEquals(5, latestAll.items().size()); // 4 probed core components + CUSTOM_WORKER
        ServiceHealthEventResponse latestPaper = latestAll.items().stream()
            .filter(c -> SystemMonitoringService.COMPONENT_PAPER_ENGINE.equals(c.componentName()))
            .findFirst()
            .orElseThrow();
        assertEquals(ServiceHealthStatus.DEGRADED, latestPaper.healthStatus());
    }

    private void insertHistoricalSecurityAndAudit(
        UserEntity actor,
        AuditActorType actorType,
        String eventType,
        SecurityEventSeverity severity,
        SecurityEventOutcome outcome,
        String entityType,
        String entityId,
        String summary,
        String correlationId,
        Instant occurredAtUtc
    ) throws SQLException {
        try (Connection conn = dataSource.getConnection()) {
            try (
                PreparedStatement psSec = conn.prepareStatement("""
                    INSERT INTO security_events (
                        external_uuid, user_id, user_session_id, security_event_type,
                        severity, outcome, source_ip, detail, occurred_at_utc
                    ) VALUES (UUID_TO_BIN(?), ?, NULL, ?, ?, ?, '127.0.0.1', ?, ?)
                    """)
            ) {
                psSec.setString(1, UuidV7Generator.generate().toString());
                psSec.setLong(2, actor.getId());
                psSec.setString(3, eventType);
                psSec.setString(4, severity.name());
                psSec.setString(5, outcome.name());
                psSec.setString(6, summary);
                psSec.setTimestamp(7, java.sql.Timestamp.from(occurredAtUtc));
                psSec.executeUpdate();
            }
            try (
                PreparedStatement psAudit = conn.prepareStatement("""
                    INSERT INTO audit_logs (
                        external_uuid, actor_user_id, actor_type, event_type,
                        entity_type, entity_id, action_summary, correlation_id, ip_address, occurred_at_utc
                    ) VALUES (UUID_TO_BIN(?), ?, ?, ?, ?, ?, ?, ?, '127.0.0.1', ?)
                    """)
            ) {
                psAudit.setString(1, UuidV7Generator.generate().toString());
                psAudit.setLong(2, actor.getId());
                psAudit.setString(3, actorType.name());
                psAudit.setString(4, eventType);
                psAudit.setString(5, entityType);
                psAudit.setString(6, entityId);
                psAudit.setString(7, summary);
                psAudit.setString(8, correlationId);
                psAudit.setTimestamp(9, java.sql.Timestamp.from(occurredAtUtc));
                psAudit.executeUpdate();
            }
        }
    }

    private ConfigurationChangeLogEntity saveConfigChange(
        UserEntity user,
        ConfigChangeDomain domain,
        String targetTable,
        Long targetRecordId,
        boolean twoFactorVerified,
        String reason,
        Instant changedAtUtc
    ) {
        ConfigurationChangeLogEntity ccl = new ConfigurationChangeLogEntity();
        ccl.setChangedByUser(user);
        ccl.setConfigDomain(domain);
        ccl.setTargetTable(targetTable);
        ccl.setTargetRecordId(targetRecordId);
        ccl.setNewJson("{\"domain\":\"" + domain.name() + "\"}");
        ccl.setChangeReason(reason);
        ccl.setTwoFactorVerified(twoFactorVerified);
        ccl.setChangedAtUtc(changedAtUtc);
        return configurationChangeLogRepository.saveAndFlush(ccl);
    }

    private void saveExchangeConnectionEvent(
        ExchangeEntity exchange,
        ExchangeAccountEntity account,
        ExchangeChannelType channel,
        ExchangeChannelConnectionState state,
        String detail,
        Instant occurredAtUtc
    ) {
        ExchangeConnectionEventEntity ece = new ExchangeConnectionEventEntity();
        ece.setExchange(exchange);
        ece.setExchangeAccount(account);
        ece.setChannelType(channel);
        ece.setConnectionState(state);
        ece.setReasonDetail(detail);
        ece.setOccurredAtUtc(occurredAtUtc);
        exchangeConnectionEventRepository.saveAndFlush(ece);
    }

    private static void authenticateAs(String username, String... authorities) {
        List<SimpleGrantedAuthority> grants = java.util.Arrays.stream(authorities)
            .map(SimpleGrantedAuthority::new)
            .toList();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(username, null, grants)
        );
    }

    private UserEntity createUser(String username) {
        UserEntity user = new UserEntity();
        user.setEmail(username + "@algoforge.test");
        user.setUsername(username);
        user.setPasswordHash("$argon2id$test");
        user.setDisplayName(username);
        user.setAccountStatus(AccountStatus.ACTIVE);
        return userRepository.saveAndFlush(user);
    }

    private ExchangeEntity ensureExchange(String code, String displayName) {
        return exchangeRepository.findByExchangeCode(code).orElseGet(() -> {
            ExchangeEntity entity = new ExchangeEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setExchangeCode(code);
            entity.setDisplayName(displayName);
            entity.setRestBaseUrl("https://api.india.delta.exchange");
            entity.setWsBaseUrl("wss://socket.india.delta.exchange");
            entity.setIsActive(Boolean.FALSE);
            return exchangeRepository.saveAndFlush(entity);
        });
    }

    private ExchangeAccountEntity createExchangeAccount(UserEntity owner, ExchangeEntity exchange, String label) {
        ExchangeAccountEntity entity = new ExchangeAccountEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setUser(owner);
        entity.setExchange(exchange);
        entity.setAccountLabel(label);
        entity.setEnvironmentMode(EnvironmentMode.SANDBOX);
        entity.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
        entity.setLiveTradingEnabled(Boolean.FALSE);
        entity.setWithdrawalsDisabledVerified(Boolean.TRUE);
        return exchangeAccountRepository.saveAndFlush(entity);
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
        ver.setSpecSha256("e".repeat(64));
        ver.setDslSpecJson("{\"name\":\"" + slug + "\"}");
        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
        ver.setIsImmutable(Boolean.TRUE);
        ver.setLockedAtUtc(Instant.now());
        return strategyVersionRepository.saveAndFlush(ver);
    }

    private StrategyDeploymentRecordEntity createPaperDeploymentRecord(StrategyVersionEntity ver, UserEntity actor) {
        StrategyDeploymentRecordEntity rec = new StrategyDeploymentRecordEntity();
        rec.setExternalUuid(UuidV7Generator.generate());
        rec.setStrategyVersion(ver);
        rec.setRequestedBy(actor);
        rec.setTargetMode(DeploymentTargetMode.PAPER);
        rec.setDeploymentStatus(DeploymentStatus.REQUESTED);
        rec.setNotes("Paper deployment audit test");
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
        throw new IllegalStateException(
            "Disposable MySQL failed to become ready on port " + port + ": " + readLogTail(logFile),
            lastError
        );
    }

    private static String generateEphemeralSecret() {
        byte[] buf = new byte[24];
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
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 test instance");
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
