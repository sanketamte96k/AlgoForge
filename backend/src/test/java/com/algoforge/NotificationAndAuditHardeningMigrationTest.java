package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.NotificationPreferenceEntity;
import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.SystemEventEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.ExchangeChannelConnectionState;
import com.algoforge.enums.ExchangeChannelType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.ServiceHealthStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.NotificationPreferenceRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.NotificationTemplateRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyDeploymentAuditRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.SystemEventRepository;
import com.algoforge.repository.UserRepository;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated disposable MySQL 8.0.46 verification for Phase 16.4.2.9.2.1:
 * V1-V12 -> V13 migration upgrade, notification per-user idempotency, paper-order FK isolation,
 * 12 new append-only audit triggers alongside preserved V11 audit_logs triggers,
 * outbox aggregate isolation + SKIP LOCKED concurrency, and ownership-scoped notification repositories.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationAndAuditHardeningMigrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_v13_test";
    private static final String UPGRADE_DB = "algoforge_disposable_v12_to_v13";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private UserRepository userRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private RiskProfileRepository riskProfileRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository strategyDeploymentRecordRepository;
    @Autowired private PaperTradingSessionRepository paperTradingSessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;

    @Autowired private NotificationTemplateRepository notificationTemplateRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationPreferenceRepository notificationPreferenceRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private SystemEventRepository systemEventRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired private ConfigurationChangeLogRepository configurationChangeLogRepository;
    @Autowired private StrategyDeploymentAuditRepository strategyDeploymentAuditRepository;
    @Autowired private ExchangeConnectionEventRepository exchangeConnectionEventRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-v13-");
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
            new Thread(NotificationAndAuditHardeningMigrationTest::cleanupDisposableMySql)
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
        String runtimeUrl = jdbcUrl(DISPOSABLE_DB);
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
    void v12ToV13UpgradeAndDefaultTemplatesAreValidAndNonDestructive() throws Exception {
        // 1 & 2. Verify main disposable database migrated cleanly through V1-V13
        try (
            Connection migConn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            Statement stmt = migConn.createStatement()
        ) {
            try (ResultSet rs = stmt.executeQuery(
                "SELECT COUNT(*), MAX(CAST(version AS UNSIGNED)) FROM flyway_schema_history WHERE success = 1"
            )) {
                assertTrue(rs.next());
                assertTrue(rs.getInt(1) >= 13);
                assertTrue(rs.getInt(2) >= 13);
            }
        }

        // Verify all 8 default templates seeded by V13
        List<String> expectedTemplates = List.of(
            "RISK_KILL_SWITCH",
            "RISK_LIMIT_BREACH",
            "PAPER_ORDER_UNKNOWN",
            "PAPER_FILL",
            "PAPER_POSITION_CLOSED",
            "AUTH_SECURITY_ALERT",
            "STRATEGY_VALIDATION_FAILED",
            "STRATEGY_DEPLOYMENT_FAILED"
        );
        assertEquals(24, notificationTemplateRepository.count());
        for (String code : expectedTemplates) {
            NotificationTemplateEntity tpl = notificationTemplateRepository.findByTemplateCode(code).orElseThrow();
            assertTrue(tpl.getIsActive());
            assertFalse(tpl.getTitlePattern().isBlank());
            assertFalse(tpl.getBodyPattern().isBlank());
        }

        // Explicit V1-V12 -> V13 upgrade path on an isolated second disposable database
        // containing legacy NULL-idempotency notifications and domain outbox records.
        String upgradeUrl = jdbcUrl(UPGRADE_DB);
        Flyway v12Flyway = Flyway.configure()
            .dataSource(upgradeUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(UPGRADE_DB)
            .target("12")
            .cleanDisabled(true)
            .load();
        assertEquals(12, v12Flyway.migrate().migrationsExecuted);

        try (
            Connection appConn = DriverManager.getConnection(upgradeUrl, "algoforge_app", disposableRuntimePassword);
            Statement stmt = appConn.createStatement()
        ) {
            stmt.execute("""
                INSERT INTO users (external_uuid, email, username, password_hash, display_name, account_status)
                VALUES (UUID_TO_BIN('01938900-0000-7000-8000-000000000001'), 'legacy@algoforge.test', 'legacy_user', '$argon2id$x', 'Legacy User', 'ACTIVE')
                """);
            stmt.execute("""
                INSERT INTO notifications (external_uuid, user_id, category, event_source, title, message, is_read)
                VALUES
                  (UUID_TO_BIN('01938900-0000-7000-8000-000000000002'), 1, 'INFORMATIONAL', 'SYSTEM', 'Legacy 1', 'First legacy row', FALSE),
                  (UUID_TO_BIN('01938900-0000-7000-8000-000000000003'), 1, 'WARNING', 'RISK', 'Legacy 2', 'Second legacy row', TRUE)
                """);
            stmt.execute("""
                INSERT INTO outbox_events (aggregate_type, aggregate_id, event_type, idempotency_key, correlation_id, payload_json, publish_status)
                VALUES ('RISK_RESERVATION', 1, 'MARGIN_RESERVED', 'res-legacy-1', 'corr-legacy', '{"reserved":"100.00"}', 'PENDING')
                """);
        }

        Flyway v13UpgradeFlyway = Flyway.configure()
            .dataSource(upgradeUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(UPGRADE_DB)
            .target("13")
            .cleanDisabled(true)
            .load();
        assertEquals(1, v13UpgradeFlyway.migrate().migrationsExecuted);

        try (
            Connection appConn = DriverManager.getConnection(upgradeUrl, "algoforge_app", disposableRuntimePassword);
            Statement stmt = appConn.createStatement()
        ) {
            try (ResultSet rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM notifications WHERE idempotency_key IS NULL AND paper_order_id IS NULL"
            )) {
                assertTrue(rs.next());
                assertEquals(2, rs.getInt(1));
            }
            try (ResultSet rs = stmt.executeQuery(
                "SELECT aggregate_type, publish_status FROM outbox_events WHERE idempotency_key = 'res-legacy-1'"
            )) {
                assertTrue(rs.next());
                assertEquals("RISK_RESERVATION", rs.getString(1));
                assertEquals("PENDING", rs.getString(2));
            }
        }
    }

    @Test
    void notificationIdempotencyAndPaperOrderForeignKeyConstraintsAreEnforced() throws Exception {
        UserEntity userA = createUser("v13_idem_a");
        UserEntity userB = createUser("v13_idem_b");
        PaperTradingSessionEntity session = createPaperSession(userA, "v13-paper-strat");
        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        PaperOrderEntity paperOrder = createPaperOrder(session, btc, "v13-client-ord-1", "v13-po-idem-1");

        try (Connection conn = dataSource.getConnection()) {
            // 3 & 4. Multiple NULL idempotency keys remain valid for same user
            insertNotificationSql(conn, userA.getId(), null, null, null, null, "Null Key 1");
            insertNotificationSql(conn, userA.getId(), null, null, null, null, "Null Key 2");

            // Valid non-null per-user idempotency key succeeds once per user
            insertNotificationSql(conn, userA.getId(), "fill:order-1", null, session.getId(), paperOrder.getId(), "User A Fill");
            insertNotificationSql(conn, userB.getId(), "fill:order-1", null, null, null, "User B Fill");

            // Duplicate (user_id, idempotency_key) rejected
            SQLException dupEx = assertThrows(
                SQLException.class,
                () -> insertNotificationSql(conn, userA.getId(), "fill:order-1", null, null, null, "Duplicate A")
            );
            assertEquals(1062, dupEx.getErrorCode());

            // 5. Paper-order FK validation: invalid paper_order_id rejected by fk_notif_paper_order
            // Note: MySQL 8.0 returns 1216 (or 1452 if REFERENCES granted) with SQLSTATE 23000.
            SQLException badPaperFk = assertThrows(
                SQLException.class,
                () -> insertNotificationSql(conn, userA.getId(), "bad-po-fk", null, session.getId(), 999_999L, "Bad Paper FK")
            );
            assertEquals("23000", badPaperFk.getSQLState());
            assertTrue(badPaperFk.getErrorCode() == 1452 || badPaperFk.getErrorCode() == 1216);

            // Putting paper_orders.id into live order_id fails fk_notif_order when no live order holds that ID
            SQLException badLiveFk = assertThrows(
                SQLException.class,
                () -> insertNotificationSql(conn, userA.getId(), "bad-live-fk", paperOrder.getId(), null, null, "Wrong Live FK")
            );
            assertEquals("23000", badLiveFk.getSQLState());
            assertTrue(badLiveFk.getErrorCode() == 1452 || badLiveFk.getErrorCode() == 1216);

            // Verify fk_notif_paper_session and fk_notif_paper_order constraints point to paper tables
            try (
                PreparedStatement ps = conn.prepareStatement(
                    "SELECT CONSTRAINT_NAME, REFERENCED_TABLE_NAME "
                        + "FROM information_schema.REFERENTIAL_CONSTRAINTS "
                        + "WHERE CONSTRAINT_SCHEMA = ? AND TABLE_NAME = 'notifications' "
                        + "AND CONSTRAINT_NAME IN ('fk_notif_paper_session', 'fk_notif_paper_order', 'fk_notif_order') "
                        + "ORDER BY CONSTRAINT_NAME"
                )
            ) {
                ps.setString(1, DISPOSABLE_DB);
                try (ResultSet rs = ps.executeQuery()) {
                    List<String> mappings = new ArrayList<>();
                    while (rs.next()) {
                        mappings.add(rs.getString(1) + "->" + rs.getString(2));
                    }
                    assertEquals(
                        List.of(
                            "fk_notif_order->orders",
                            "fk_notif_paper_order->paper_orders",
                            "fk_notif_paper_session->paper_trading_sessions"
                        ),
                        mappings
                    );
                }
            }
        }
    }

    @Test
    void appendOnlyAuditTriggersRejectUpdateAndDeleteOnAllSixNewTablesAndPreserveAuditLogsTriggers()
        throws Exception {
        // Verify 55 total triggers (24 V11 + 12 V13 + 3 V16 + 10 V17 + 2 V18 + 4 V19) all owned by algoforge_migrator@127.0.0.1
        try (
            Connection migConn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            Statement stmt = migConn.createStatement()
        ) {
            try (ResultSet rs = stmt.executeQuery(
                "SELECT COUNT(*), COUNT(DISTINCT DEFINER), MIN(DEFINER) "
                    + "FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + DISPOSABLE_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(55, rs.getInt(1));
                assertEquals(1, rs.getInt(2));
                assertEquals("algoforge_migrator@127.0.0.1", rs.getString(3));
            }

            try (ResultSet rs = stmt.executeQuery(
                "SELECT TRIGGER_NAME FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + DISPOSABLE_DB
                    + "' AND EVENT_OBJECT_TABLE = 'audit_logs' ORDER BY TRIGGER_NAME"
            )) {
                List<String> auditLogTriggers = new ArrayList<>();
                while (rs.next()) {
                    auditLogTriggers.add(rs.getString(1));
                }
                assertEquals(List.of("trg_al_no_delete", "trg_al_no_update"), auditLogTriggers);
            }
        }

        // Seed 1 valid row into each of the 6 new protected tables + audit_logs
        UserEntity actor = createUser("v13_audit_actor");
        ExchangeEntity exchange = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        StrategyVersionEntity strategyVer = createStrategyVersion(actor, "v13-audit-strat");

        StrategyDeploymentRecordEntity depRecord = new StrategyDeploymentRecordEntity();
        depRecord.setExternalUuid(UuidV7Generator.generate());
        depRecord.setStrategyVersion(strategyVer);
        depRecord.setRequestedBy(actor);
        depRecord.setTargetMode(DeploymentTargetMode.PAPER);
        depRecord.setDeploymentStatus(DeploymentStatus.REQUESTED);
        depRecord.setNotes("Seeded deployment record");
        depRecord = strategyDeploymentRecordRepository.saveAndFlush(depRecord);

        Instant now = Instant.now();

        AuditLogEntity auditLog = new AuditLogEntity();
        auditLog.setActorUser(actor);
        auditLog.setActorType(AuditActorType.USER);
        auditLog.setEventType("V13_AUDIT_SEED");
        auditLog.setEntityType("User");
        auditLog.setEntityId(actor.getId().toString());
        auditLog.setActionSummary("Seed audit row");
        auditLog.setCorrelationId("corr-v13-al");
        auditLog = auditLogRepository.saveAndFlush(auditLog);

        SecurityEventEntity secEvent = new SecurityEventEntity();
        secEvent.setUser(actor);
        secEvent.setSecurityEventType("LOGIN_ATTEMPT");
        secEvent.setSeverity(SecurityEventSeverity.INFO);
        secEvent.setOutcome(SecurityEventOutcome.SUCCESS);
        secEvent.setSourceIp("127.0.0.1");
        secEvent.setDetail("Seeded security event");
        secEvent.setOccurredAtUtc(now);
        secEvent = securityEventRepository.saveAndFlush(secEvent);

        SystemEventEntity sysEvent = new SystemEventEntity();
        sysEvent.setServiceName("algoforge-backend");
        sysEvent.setEventCode("STARTUP_CHECK");
        sysEvent.setSeverity(SystemEventSeverity.INFO);
        sysEvent.setCorrelationId("corr-v13-sys");
        sysEvent.setOccurredAtUtc(now);
        sysEvent = systemEventRepository.saveAndFlush(sysEvent);

        ServiceHealthEventEntity healthEvent = new ServiceHealthEventEntity();
        healthEvent.setComponentName("mysql");
        healthEvent.setHealthStatus(ServiceHealthStatus.UP);
        healthEvent.setLatencyMs(4);
        healthEvent.setCheckedAtUtc(now);
        healthEvent = serviceHealthEventRepository.saveAndFlush(healthEvent);

        ConfigurationChangeLogEntity cfgLog = new ConfigurationChangeLogEntity();
        cfgLog.setChangedByUser(actor);
        cfgLog.setConfigDomain(ConfigChangeDomain.RISK);
        cfgLog.setTargetTable("risk_configurations");
        cfgLog.setTargetRecordId(1L);
        cfgLog.setNewJson("{\"maxRisk\":\"0.5000\"}");
        cfgLog.setChangeReason("V13 trigger verification");
        cfgLog.setTwoFactorVerified(Boolean.FALSE);
        cfgLog.setChangedAtUtc(now);
        cfgLog = configurationChangeLogRepository.saveAndFlush(cfgLog);

        StrategyDeploymentAuditEntity depAudit = new StrategyDeploymentAuditEntity();
        depAudit.setStrategyVersion(strategyVer);
        depAudit.setStrategyDeploymentRecord(depRecord);
        depAudit.setActorUser(actor);
        depAudit.setAuditAction(DeploymentAuditAction.REQUESTED);
        depAudit.setTwoFactorVerified(Boolean.FALSE);
        depAudit.setComment("Requested paper deployment");
        depAudit.setOccurredAtUtc(now);
        depAudit = strategyDeploymentAuditRepository.saveAndFlush(depAudit);

        ExchangeConnectionEventEntity exchConnEvent = new ExchangeConnectionEventEntity();
        exchConnEvent.setExchange(exchange);
        exchConnEvent.setChannelType(ExchangeChannelType.REST);
        exchConnEvent.setConnectionState(ExchangeChannelConnectionState.DISCONNECTED);
        exchConnEvent.setReasonDetail("Delta disabled");
        exchConnEvent.setOccurredAtUtc(now);
        exchConnEvent = exchangeConnectionEventRepository.saveAndFlush(exchConnEvent);

        // 6, 7 & 8. Verify CRUD-only runtime user (algoforge_app) cannot UPDATE or DELETE any of the 7 tables
        try (Connection appConn = dataSource.getConnection(); Statement stmt = appConn.createStatement()) {
            assertSqlState45000(stmt, "UPDATE security_events SET detail = 'tampered' WHERE id = " + secEvent.getId());
            assertSqlState45000(stmt, "DELETE FROM security_events WHERE id = " + secEvent.getId());

            assertSqlState45000(stmt, "UPDATE system_events SET event_code = 'TAMPERED' WHERE id = " + sysEvent.getId());
            assertSqlState45000(stmt, "DELETE FROM system_events WHERE id = " + sysEvent.getId());

            assertSqlState45000(stmt, "UPDATE service_health_events SET health_status = 'DOWN' WHERE id = " + healthEvent.getId());
            assertSqlState45000(stmt, "DELETE FROM service_health_events WHERE id = " + healthEvent.getId());

            assertSqlState45000(stmt, "UPDATE configuration_change_logs SET change_reason = 'tampered' WHERE id = " + cfgLog.getId());
            assertSqlState45000(stmt, "DELETE FROM configuration_change_logs WHERE id = " + cfgLog.getId());

            assertSqlState45000(stmt, "UPDATE strategy_deployment_audit SET comment = 'tampered' WHERE id = " + depAudit.getId());
            assertSqlState45000(stmt, "DELETE FROM strategy_deployment_audit WHERE id = " + depAudit.getId());

            assertSqlState45000(stmt, "UPDATE exchange_connection_events SET reason_detail = 'tampered' WHERE id = " + exchConnEvent.getId());
            assertSqlState45000(stmt, "DELETE FROM exchange_connection_events WHERE id = " + exchConnEvent.getId());

            assertSqlState45000(stmt, "UPDATE audit_logs SET action_summary = 'tampered' WHERE id = " + auditLog.getId());
            assertSqlState45000(stmt, "DELETE FROM audit_logs WHERE id = " + auditLog.getId());
        }
    }

    @Test
    void outboxClaimsOnlyRequestedAggregateTypeInOrderAndSkipsLockedRows() throws Exception {
        Instant base = Instant.parse("2026-12-03T10:00:00Z");

        // Unrelated domain rows that MUST NEVER be claimed by NOTIFICATION_DISPATCH
        saveOutbox("RISK_RESERVATION", 101L, "MARGIN_RESERVED", "iso-risk-1", OutboxPublishStatus.PENDING, base);
        saveOutbox("EMERGENCY_EXECUTION_CONTROL", 102L, "STOP_CONTROL", "iso-emg-1", OutboxPublishStatus.PENDING, base.plusSeconds(1));
        saveOutbox("PAPER_ORDER_RECOVERY", 103L, "ORDER_UNKNOWN", "iso-po-rec-1", OutboxPublishStatus.PENDING, base.plusSeconds(2));
        saveOutbox("PAPER_FILL_IDEMPOTENCY", 104L, "FILL_POSTED", "iso-pf-1", OutboxPublishStatus.PUBLISHED, base.plusSeconds(3));

        // Published / failed NOTIFICATION_DISPATCH rows must also be skipped
        saveOutbox("NOTIFICATION_DISPATCH", 200L, "DISPATCH", "iso-notif-pub", OutboxPublishStatus.PUBLISHED, base.plusSeconds(4));
        saveOutbox("NOTIFICATION_DISPATCH", 201L, "DISPATCH", "iso-notif-fail", OutboxPublishStatus.FAILED, base.plusSeconds(5));

        // Pending NOTIFICATION_DISPATCH rows inserted out of chronological order to verify ORDER BY created_at_utc ASC, id ASC
        OutboxEventEntity ndSecond = saveOutbox("NOTIFICATION_DISPATCH", 202L, "DISPATCH", "iso-notif-2", OutboxPublishStatus.PENDING, base.plusSeconds(20));
        OutboxEventEntity ndFirst = saveOutbox("NOTIFICATION_DISPATCH", 203L, "DISPATCH", "iso-notif-1", OutboxPublishStatus.PENDING, base.plusSeconds(10));

        // 9. Aggregate isolation & deterministic ordering
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.executeWithoutResult(status -> {
            List<OutboxEventEntity> claimed = outboxEventRepository.claimPendingBatchByAggregateTypeForUpdateSkipLocked(
                "NOTIFICATION_DISPATCH",
                10
            );
            assertEquals(2, claimed.size());
            assertEquals(ndFirst.getId(), claimed.get(0).getId());
            assertEquals(ndSecond.getId(), claimed.get(1).getId());
            assertTrue(claimed.stream().allMatch(e -> "NOTIFICATION_DISPATCH".equals(e.getAggregateType())));
            assertTrue(claimed.stream().allMatch(e -> e.getPublishStatus() == OutboxPublishStatus.PENDING));
            status.setRollbackOnly();
        });

        // Verify EXPLAIN plans use the V13 composite aggregate index
        try (
            Connection conn = dataSource.getConnection();
            PreparedStatement ps = conn.prepareStatement(
                "EXPLAIN SELECT * FROM outbox_events WHERE aggregate_type = 'NOTIFICATION_DISPATCH' "
                    + "AND publish_status = 'PENDING' ORDER BY created_at_utc ASC, id ASC LIMIT 10"
            );
            ResultSet rs = ps.executeQuery()
        ) {
            assertTrue(rs.next());
            assertEquals("idx_outbox_agg_status_created", rs.getString("key"));
        }

        // 10. Concurrent SKIP LOCKED verification: Tx1 locks ndFirst; Tx2 skips locked ndFirst and claims ndSecond
        CountDownLatch tx1Locked = new CountDownLatch(1);
        CountDownLatch releaseTx1 = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Future<Long> f1 = pool.submit(() -> txTemplate.execute(status -> {
                List<OutboxEventEntity> batch = outboxEventRepository.claimPendingBatchByAggregateTypeForUpdateSkipLocked(
                    "NOTIFICATION_DISPATCH",
                    1
                );
                assertEquals(1, batch.size());
                tx1Locked.countDown();
                try {
                    assertTrue(releaseTx1.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                status.setRollbackOnly();
                return batch.get(0).getId();
            }));

            assertTrue(tx1Locked.await(10, TimeUnit.SECONDS));

            Future<Long> f2 = pool.submit(() -> {
                TransactionTemplate tx2 = new TransactionTemplate(transactionManager);
                tx2.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
                return tx2.execute(status -> {
                    List<OutboxEventEntity> batch = outboxEventRepository.claimPendingBatchByAggregateTypeForUpdateSkipLocked(
                        "NOTIFICATION_DISPATCH",
                        1
                    );
                    assertEquals(1, batch.size());
                    status.setRollbackOnly();
                    return batch.get(0).getId();
                });
            });

            Long claimedBy2 = f2.get(10, TimeUnit.SECONDS);
            releaseTx1.countDown();
            Long claimedBy1 = f1.get(10, TimeUnit.SECONDS);

            assertEquals(ndFirst.getId(), claimedBy1);
            assertEquals(ndSecond.getId(), claimedBy2);
        }
    }

    @Test
    void notificationAndPreferenceOwnershipScopedRepositoryQueriesBehaveCorrectly() {
        UserEntity owner = createUser("v13_repo_owner");
        UserEntity other = createUser("v13_repo_other");

        Instant now = Instant.now();
        NotificationEntity ownerUnreadWarn = saveNotification(
            owner,
            NotificationCategory.WARNING,
            "STRATEGY",
            "Owner Warning",
            false,
            null
        );
        NotificationEntity ownerReadCrit = saveNotification(
            owner,
            NotificationCategory.CRITICAL,
            "RISK",
            "Owner Read Critical",
            true,
            null
        );
        NotificationEntity ownerUnreadInfo = saveNotification(
            owner,
            NotificationCategory.INFORMATIONAL,
            "PAPER",
            "Owner Unread Info",
            false,
            null
        );
        NotificationEntity ownerSoftDeleted = saveNotification(
            owner,
            NotificationCategory.CRITICAL,
            "RISK",
            "Owner Soft Deleted",
            false,
            now
        );
        NotificationEntity otherUnread = saveNotification(
            other,
            NotificationCategory.CRITICAL,
            "RISK",
            "Other Unread",
            false,
            null
        );

        // Unread count excludes read, soft-deleted, and other users
        assertEquals(2L, notificationRepository.countByUser_IdAndDeletedAtUtcIsNullAndIsReadFalse(owner.getId()));
        assertEquals(1L, notificationRepository.countByUser_IdAndDeletedAtUtcIsNullAndIsReadFalse(other.getId()));

        // Active ownership lookup denies other users and soft-deleted items
        assertTrue(
            notificationRepository.findByExternalUuidAndUser_IdAndDeletedAtUtcIsNull(
                ownerUnreadWarn.getExternalUuid(),
                owner.getId()
            ).isPresent()
        );
        assertTrue(
            notificationRepository.findByExternalUuidAndUser_IdAndDeletedAtUtcIsNull(
                ownerSoftDeleted.getExternalUuid(),
                owner.getId()
            ).isEmpty()
        );
        assertTrue(
            notificationRepository.findByExternalUuidAndUser_IdAndDeletedAtUtcIsNull(
                otherUnread.getExternalUuid(),
                owner.getId()
            ).isEmpty()
        );

        // Feed queries exclude soft-deleted and maintain deterministic DESC order
        Page<NotificationEntity> allOwnerActive = notificationRepository.findActiveFeedByUser(
            owner.getId(),
            null,
            null,
            PageRequest.of(0, 10)
        );
        assertEquals(
            List.of(ownerUnreadInfo.getId(), ownerReadCrit.getId(), ownerUnreadWarn.getId()),
            allOwnerActive.getContent().stream().map(NotificationEntity::getId).toList()
        );

        Page<NotificationEntity> unreadCritOwner = notificationRepository.findActiveFeedByUser(
            owner.getId(),
            false,
            NotificationCategory.CRITICAL,
            PageRequest.of(0, 10)
        );
        assertEquals(0, unreadCritOwner.getTotalElements());

        Page<NotificationEntity> unreadByMethod = notificationRepository
            .findByUser_IdAndDeletedAtUtcIsNullAndIsReadOrderByCreatedAtUtcDescIdDesc(
                owner.getId(),
                Boolean.FALSE,
                PageRequest.of(0, 10)
            );
        assertEquals(
            List.of(ownerUnreadInfo.getId(), ownerUnreadWarn.getId()),
            unreadByMethod.getContent().stream().map(NotificationEntity::getId).toList()
        );

        Page<NotificationEntity> byCatMethod = notificationRepository
            .findByUser_IdAndDeletedAtUtcIsNullAndCategoryOrderByCreatedAtUtcDescIdDesc(
                owner.getId(),
                NotificationCategory.CRITICAL,
                PageRequest.of(0, 10)
            );
        assertEquals(
            List.of(ownerReadCrit.getId()),
            byCatMethod.getContent().stream().map(NotificationEntity::getId).toList()
        );

        // Pessimistic lock ownership lookups and ordered unread lock slice
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        txTemplate.executeWithoutResult(status -> {
            Optional<NotificationEntity> lockedOwned = notificationRepository.findByExternalUuidAndUserIdForUpdate(
                ownerUnreadWarn.getExternalUuid(),
                owner.getId()
            );
            assertTrue(lockedOwned.isPresent());
            assertTrue(
                notificationRepository.findByExternalUuidAndUserIdForUpdate(
                    otherUnread.getExternalUuid(),
                    owner.getId()
                ).isEmpty()
            );

            Slice<NotificationEntity> unreadSlice = notificationRepository.findUnreadActiveSliceByUserIdForUpdate(
                owner.getId(),
                PageRequest.of(0, 10)
            );
            assertEquals(
                List.of(ownerUnreadWarn.getId(), ownerUnreadInfo.getId()),
                unreadSlice.getContent().stream().map(NotificationEntity::getId).toList()
            );
            status.setRollbackOnly();
        });

        // Preferences: deterministic ordering & pessimistic lock lookup by user + event source
        NotificationPreferenceEntity riskPref = new NotificationPreferenceEntity();
        riskPref.setUser(owner);
        riskPref.setEventSource("RISK");
        riskPref.setMinSeverity(NotificationCategory.WARNING);
        notificationPreferenceRepository.saveAndFlush(riskPref);

        NotificationPreferenceEntity authPref = new NotificationPreferenceEntity();
        authPref.setUser(owner);
        authPref.setEventSource("AUTH");
        authPref.setMinSeverity(NotificationCategory.CRITICAL);
        notificationPreferenceRepository.saveAndFlush(authPref);

        List<NotificationPreferenceEntity> orderedPrefs = notificationPreferenceRepository
            .findByUser_IdOrderByEventSourceAscIdAsc(owner.getId());
        assertEquals(List.of("AUTH", "RISK"), orderedPrefs.stream().map(NotificationPreferenceEntity::getEventSource).toList());

        txTemplate.executeWithoutResult(status -> {
            assertTrue(notificationPreferenceRepository.findByUserIdAndEventSourceForUpdate(owner.getId(), "RISK").isPresent());
            assertTrue(notificationPreferenceRepository.findByUserIdAndEventSourceForUpdate(other.getId(), "RISK").isEmpty());
            status.setRollbackOnly();
        });
    }

    private void insertNotificationSql(
        Connection conn,
        Long userId,
        String idempotencyKey,
        Long liveOrderId,
        Long paperSessionId,
        Long paperOrderId,
        String title
    ) throws SQLException {
        String sql = """
            INSERT INTO notifications (
                external_uuid,
                user_id,
                order_id,
                paper_trading_session_id,
                paper_order_id,
                category,
                event_source,
                title,
                message,
                idempotency_key
            )
            VALUES (UUID_TO_BIN(?), ?, ?, ?, ?, 'INFORMATIONAL', 'PAPER', ?, 'Test notification body', ?)
            """;
        try (PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, UuidV7Generator.generate().toString());
            ps.setLong(2, userId);
            if (liveOrderId == null) {
                ps.setNull(3, java.sql.Types.BIGINT);
            } else {
                ps.setLong(3, liveOrderId);
            }
            if (paperSessionId == null) {
                ps.setNull(4, java.sql.Types.BIGINT);
            } else {
                ps.setLong(4, paperSessionId);
            }
            if (paperOrderId == null) {
                ps.setNull(5, java.sql.Types.BIGINT);
            } else {
                ps.setLong(5, paperOrderId);
            }
            ps.setString(6, title);
            if (idempotencyKey == null) {
                ps.setNull(7, java.sql.Types.VARCHAR);
            } else {
                ps.setString(7, idempotencyKey);
            }
            ps.executeUpdate();
        }
    }

    private static void assertSqlState45000(Statement stmt, String sql) {
        SQLException ex = assertThrows(SQLException.class, () -> stmt.executeUpdate(sql), () -> "Expected rejection for: " + sql);
        assertEquals("45000", ex.getSQLState(), () -> "Expected SQLSTATE 45000 for " + sql + " but got: " + ex.getMessage());
    }

    private OutboxEventEntity saveOutbox(
        String aggregateType,
        Long aggregateId,
        String eventType,
        String idempKey,
        OutboxPublishStatus status,
        Instant createdAtUtc
    ) throws SQLException {
        String sql = """
            INSERT INTO outbox_events (
                aggregate_type,
                aggregate_id,
                event_type,
                idempotency_key,
                correlation_id,
                payload_json,
                publish_status,
                retry_count,
                created_at_utc,
                published_at_utc
            )
            VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?)
            """;
        try (
            Connection conn = dataSource.getConnection();
            PreparedStatement ps = conn.prepareStatement(sql)
        ) {
            ps.setString(1, aggregateType);
            ps.setLong(2, aggregateId);
            ps.setString(3, eventType);
            ps.setString(4, idempKey);
            ps.setString(5, "corr-" + idempKey);
            ps.setString(6, "{\"aggregateType\":\"" + aggregateType + "\"}");
            ps.setString(7, status.name());
            ps.setTimestamp(8, java.sql.Timestamp.from(createdAtUtc));
            if (status == OutboxPublishStatus.PUBLISHED) {
                ps.setTimestamp(9, java.sql.Timestamp.from(createdAtUtc.plusSeconds(1)));
            } else {
                ps.setNull(9, java.sql.Types.TIMESTAMP);
            }
            ps.executeUpdate();
        }
        return outboxEventRepository.findByIdempotencyKey(idempKey).orElseThrow();
    }

    private NotificationEntity saveNotification(
        UserEntity user,
        NotificationCategory category,
        String eventSource,
        String title,
        boolean isRead,
        Instant deletedAtUtc
    ) {
        NotificationEntity n = new NotificationEntity();
        n.setUser(user);
        n.setCategory(category);
        n.setEventSource(eventSource);
        n.setTitle(title);
        n.setMessage("Message for " + title);
        n.setIsRead(isRead);
        if (isRead) {
            n.setReadAtUtc(Instant.now());
        }
        n.setDeletedAtUtc(deletedAtUtc);
        return notificationRepository.saveAndFlush(n);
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

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug) {
        StrategyEntity strategy = new StrategyEntity();
        strategy.setOwnerUser(owner);
        strategy.setSlug(slug);
        strategy.setName("Strategy " + slug);
        strategy = strategyRepository.saveAndFlush(strategy);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strategy);
        ver.setCreatedBy(owner);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("b".repeat(64));
        ver.setDslSpecJson("{\"entry\":\"breakout\"}");
        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
        ver.setIsImmutable(Boolean.TRUE);
        ver.setLockedAtUtc(Instant.now());
        return strategyVersionRepository.saveAndFlush(ver);
    }

    private PaperTradingSessionEntity createPaperSession(UserEntity user, String slug) {
        StrategyVersionEntity ver = createStrategyVersion(user, slug);

        PortfolioEntity portfolio = new PortfolioEntity();
        portfolio.setExternalUuid(UuidV7Generator.generate());
        portfolio.setUser(user);
        portfolio.setAccountScope(AccountScope.PAPER);
        portfolio.setPortfolioName("Paper " + slug);
        portfolio.setReportingCurrency("USDT");
        portfolio = portfolioRepository.saveAndFlush(portfolio);

        RiskProfileEntity profile = new RiskProfileEntity();
        profile.setExternalUuid(UuidV7Generator.generate());
        profile.setUser(user);
        profile.setProfileCode("PROFILE_" + slug.toUpperCase());
        profile.setProfileName("Profile " + slug);
        profile.setTradingMode(TradingMode.PAPER);
        profile.setIsDefault(Boolean.TRUE);
        profile = riskProfileRepository.saveAndFlush(profile);

        RiskConfigurationEntity riskCfg = new RiskConfigurationEntity();
        riskCfg.setExternalUuid(UuidV7Generator.generate());
        riskCfg.setRiskProfile(profile);
        riskCfg.setUpdatedByUser(user);
        riskCfg.setConfigVersion(1);
        riskCfg.setIsActive(Boolean.TRUE);
        riskCfg.setRiskPerTradePct(new BigDecimal("0.5000"));
        riskCfg.setMaxLeverage(new BigDecimal("5.0000"));
        riskCfg.setDailyLossLimitPct(new BigDecimal("2.0000"));
        riskCfg.setEmergencyLossLimitPct(new BigDecimal("3.0000"));
        riskCfg.setMaxPortfolioDrawdownPct(new BigDecimal("10.0000"));
        riskCfg.setMaxMarginUtilizationPct(new BigDecimal("50.0000"));
        riskCfg.setMinLiquidationBufferPct(new BigDecimal("10.0000"));
        riskCfg.setMaxCorrelatedExposurePct(new BigDecimal("30.0000"));
        riskCfg = riskConfigurationRepository.saveAndFlush(riskCfg);

        PaperTradingSessionEntity session = new PaperTradingSessionEntity();
        session.setUser(user);
        session.setStrategyVersion(ver);
        session.setRiskConfiguration(riskCfg);
        session.setPortfolio(portfolio);
        session.setSessionStatus(PaperSessionStatus.RUNNING);
        session.setLeverage(new BigDecimal("2.0000"));
        session.setRiskPerTradePct(new BigDecimal("0.5000"));
        session.setStartedAtUtc(Instant.now());
        return paperTradingSessionRepository.saveAndFlush(session);
    }

    private PaperOrderEntity createPaperOrder(
        PaperTradingSessionEntity session,
        InstrumentEntity instrument,
        String clientOrderId,
        String idempotencyKey
    ) {
        PaperOrderEntity order = new PaperOrderEntity();
        order.setPaperTradingSession(session);
        order.setInstrument(instrument);
        order.setClientOrderId(clientOrderId);
        order.setIdempotencyKey(idempotencyKey);
        order.setCorrelationId("corr-" + clientOrderId);
        order.setDirection(TradeSide.LONG);
        order.setIntent(OrderIntent.ENTRY);
        order.setOrderType(OrderType.MARKET);
        order.setQuantity(new BigDecimal("0.010000000000"));
        order.setFilledQuantity(BigDecimal.ZERO);
        order.setRemainingQuantity(new BigDecimal("0.010000000000"));
        order.setRequestedPrice(new BigDecimal("95000.00000000"));
        order.setStatus(OrderStatus.CREATED);
        return paperOrderRepository.saveAndFlush(order);
    }

    private InstrumentEntity ensureInstrument(String symbol, String name) {
        return instrumentRepository.findBySymbol(symbol).orElseGet(() -> {
            InstrumentEntity entity = new InstrumentEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setSymbol(symbol);
            entity.setAssetName(name);
            entity.setAssetClass(AssetClass.CRYPTO);
            entity.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(entity);
        });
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

    private static String jdbcUrl(String dbName) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + dbName
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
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
                for (String db : List.of(DISPOSABLE_DB, UPGRADE_DB)) {
                    stmt.execute("CREATE DATABASE IF NOT EXISTS " + db + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                }
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                for (String db : List.of(DISPOSABLE_DB, UPGRADE_DB)) {
                    stmt.execute(
                        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                            + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + db + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                    );
                }
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                for (String db : List.of(DISPOSABLE_DB, UPGRADE_DB)) {
                    stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + db + ".* TO 'algoforge_app'@'127.0.0.1'");
                }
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
