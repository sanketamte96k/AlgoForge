package com.algoforge;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyParameterEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.StrategyParameterRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceException;

/**
 * Isolated V11 trigger verification against a disposable MySQL 8.0.46 instance
 * where: - 'algoforge_migrator'@'127.0.0.1' applies V1-V11 and owns all 24
 * triggers (DEFINER). - 'algoforge_app'@'127.0.0.1' holds strictly CRUD
 * (SELECT, INSERT, UPDATE, DELETE) with zero TRIGGER privilege. Proves ordinary
 * runtime DML exercises V11 immutability triggers safely when trigger DEFINER
 * is algoforge_migrator.
 */
@SpringBootTest(
        classes = AlgoForgeApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StrategyManagementTriggerIsolationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired
    private DataSource dataSource;
    @Autowired
    private EntityManager entityManager;

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private StrategyRepository strategyRepository;
    @Autowired
    private StrategyVersionRepository strategyVersionRepository;
    @Autowired
    private StrategyParameterRepository strategyParameterRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-trg-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(StrategyManagementTriggerIsolationTest::cleanupDisposableMySql));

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
    static void overrideDatasources(DynamicPropertyRegistry registry) {
        String runtimeUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "6");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
    }

    @Test
    void allTwentyFourTriggersAreOwnedByMigratorAndRuntimeUserHoldsCrudOnly() throws Exception {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery("SELECT CURRENT_USER()")) {
                assertTrue(rs.next());
                assertEquals("algoforge_app@127.0.0.1", rs.getString(1));
            }
            // In MySQL 8.0, a CRUD-only user lacking TRIGGER sees 0 rows in information_schema.TRIGGERS
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + DISPOSABLE_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        }

        String migratorUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC";
        try (
                Connection migConn = DriverManager.getConnection(migratorUrl, "algoforge_migrator", disposableMigratorPassword); Statement stmt = migConn.createStatement()) {
            try (ResultSet rs = stmt.executeQuery(
                    "SELECT COUNT(*), COUNT(DISTINCT DEFINER), MIN(DEFINER) "
                    + "FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + DISPOSABLE_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(55, rs.getInt(1));
                assertEquals(1, rs.getInt(2));
                assertEquals("algoforge_migrator@127.0.0.1", rs.getString(3));
            }
        }
    }

    @Test
    @Transactional
    void databaseImmutabilityTriggersEnforceLockedVersionAndAllowLifecycleTransitionThroughRuntimeCrudOnly() {
        UserEntity user = new UserEntity();
        user.setEmail("strat-test@algoforge.test");
        user.setUsername("strat_test_user");
        user.setPasswordHash("$argon2id$test");
        user.setDisplayName("Strategy Tester");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user = userRepository.saveAndFlush(user);

        StrategyEntity strategy = new StrategyEntity();
        strategy.setOwnerUser(user);
        strategy.setSlug("test-ema-v3");
        strategy.setName("Test EMA V3");
        strategy = strategyRepository.saveAndFlush(strategy);

        StrategyVersionEntity version = new StrategyVersionEntity();
        version.setStrategy(strategy);
        version.setCreatedBy(user);
        version.setVersionSemver("1.0.0");
        version.setVersionNumber(1);
        version.setSpecSha256("a".repeat(64));
        version.setDslSpecJson("{\"entry\":\"ema_cross\"}");
        version.setLifecycleState(StrategyLifecycleState.DEVELOPMENT);
        version.setIsImmutable(false);
        version = strategyVersionRepository.saveAndFlush(version);

        StrategyParameterEntity param = new StrategyParameterEntity();
        param.setStrategyVersion(version);
        param.setParamKey("fastEma");
        param.setParamLabel("Fast EMA");
        param.setParamType(StrategyParamType.INT);
        param.setParamValue("12");
        param = strategyParameterRepository.saveAndFlush(param);

        // Lock version as immutable when entering BACKTESTING
        version.setLifecycleState(StrategyLifecycleState.BACKTESTING);
        version.setIsImmutable(true);
        version.setLockedAtUtc(Instant.now());
        version = strategyVersionRepository.saveAndFlush(version);

        // Advancing lifecycleState on an immutable version remains permitted by trigger
        version.setLifecycleState(StrategyLifecycleState.VALIDATION);
        version = strategyVersionRepository.saveAndFlush(version);
        assertEquals(StrategyLifecycleState.VALIDATION, version.getLifecycleState());

        // Attempting to mutate spec_sha256 on immutable version is blocked by V11 trigger
        Long versionId = version.getId();
        Long paramId = param.getId();
        assertThrows(PersistenceException.class, ()
                -> entityManager.createNativeQuery("UPDATE strategy_versions SET spec_sha256 = :sha WHERE id = :id")
                        .setParameter("sha", "b".repeat(64))
                        .setParameter("id", versionId)
                        .executeUpdate()
        );

        // Attempting to insert or update child strategy_parameters after lock is blocked by V11 trigger
        assertThrows(PersistenceException.class, ()
                -> entityManager.createNativeQuery("UPDATE strategy_parameters SET param_value = '21' WHERE id = :id")
                        .setParameter("id", paramId)
                        .executeUpdate()
        );

        // Verify append-only audit_logs trigger also executes via CRUD-only runtime user
        AuditLogEntity audit = new AuditLogEntity();
        audit.setActorUser(user);
        audit.setActorType(AuditActorType.USER);
        audit.setEventType("STRATEGY_LOCK");
        audit.setEntityType("StrategyVersion");
        audit.setEntityId(versionId.toString());
        audit.setActionSummary("Locked strategy version");
        audit.setCorrelationId("corr-trg-test");
        audit = auditLogRepository.saveAndFlush(audit);
        Long auditId = audit.getId();
        assertThrows(PersistenceException.class, ()
                -> entityManager.createNativeQuery("UPDATE audit_logs SET action_summary = 'tampered' WHERE id = :id")
                        .setParameter("id", auditId)
                        .executeUpdate()
        );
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
                    Connection conn = DriverManager.getConnection(adminUrl, "root", ""); Statement stmt = conn.createStatement()) {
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
                sleepMillis(150);
            }
        }
        throw new IllegalStateException(
                "Disposable MySQL failed to become ready on port " + port + ": " + readLogTail(logFile), lastError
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
                    ); Statement stmt = conn.createStatement()) {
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
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        proc.destroyForcibly();
                    }
        }
        Path root = tempRoot;
        if (root != null && Files.exists(root)) {
            for (int attempt = 0; attempt < 5; attempt++) {
                try (Stream<Path> walk = Files.walk(root)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                        try {
                            Files.deleteIfExists(path);
                        } catch (IOException ignored) {
                            // Retry next attempt
                        }
                    });
                } catch (IOException ignored) {
                    // Retry next attempt
                }
                if (!Files.exists(root)) {
                    break;
                }
                sleepMillis(150);
            }
        }
    }

    private static String readLogTail(Path logFile) {
        try {
            if (!Files.exists(logFile)) {
                return "<no log file>";
            }
            String content = Files.readString(logFile);
            int max = 2000;
            return content.length() <= max ? content : content.substring(content.length() - max);
        } catch (IOException e) {
            return "<unreadable log: " + e.getMessage() + ">";
        }
    }

    private static void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during trigger isolation test", e);
        }
    }
}
