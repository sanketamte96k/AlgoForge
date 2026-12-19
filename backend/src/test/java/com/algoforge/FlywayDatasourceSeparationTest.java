package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.config.FlywayDatasourceSeparationConfig;
import jakarta.persistence.EntityManagerFactory;
import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.flyway.autoconfigure.FlywayProperties;
import org.springframework.boot.jdbc.autoconfigure.DataSourceProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Isolated verification of Flyway vs runtime datasource separation, fail-safe
 * credential enforcement, V13 failure reproduction under least-privilege DML account,
 * and V1->V12->V13->V20 recovery on a uniquely named disposable MySQL 8.0.46 database.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class FlywayDatasourceSeparationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_v13_audit";
    private static final String INCREMENTAL_DB = "algoforge_disposable_v13_recovery";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired
    private DataSource runtimeDataSource;

    @Autowired
    private Flyway flyway;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-v13-audit-");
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
        Runtime.getRuntime().addShutdownHook(new Thread(FlywayDatasourceSeparationTest::cleanupDisposableMySql));

        waitUntilReadyAndProvisionDatabases(ephemeralPort, logFile);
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
    void flywayUsesDedicatedMigratorDatasourceAndHibernateValidatesAll20Migrations() throws Exception {
        DataSource migrationDataSource = flyway.getConfiguration().getDataSource();
        assertNotNull(migrationDataSource);
        assertNotSame(runtimeDataSource, migrationDataSource);

        try (Connection runtimeConn = runtimeDataSource.getConnection();
             var runtimeStmt = runtimeConn.createStatement();
             var rs = runtimeStmt.executeQuery("SELECT CURRENT_USER()")) {
            assertTrue(rs.next());
            assertEquals("algoforge_app@127.0.0.1", rs.getString(1));
            assertEquals(DISPOSABLE_DB, runtimeConn.getCatalog());
            assertNotEquals("algoforge_dev", runtimeConn.getCatalog());
        }

        try (Connection migratorConn = migrationDataSource.getConnection();
             var migratorStmt = migratorConn.createStatement()) {
            try (var rs = migratorStmt.executeQuery("SELECT CURRENT_USER()")) {
                assertTrue(rs.next());
                assertEquals("algoforge_migrator@127.0.0.1", rs.getString(1));
            }
            try (var rs = migratorStmt.executeQuery("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1")) {
                assertTrue(rs.next());
                assertEquals(20, rs.getInt(1));
            }
        }

        assertEquals(106, entityManagerFactory.getMetamodel().getEntities().size());
    }

    @Test
    void guardRejectsMissingBlankOrRuntimeFlywayCredentialsBeforeAnyConnection() {
        DataSourceProperties dsProps = new DataSourceProperties();
        dsProps.setUsername("algoforge_app");

        FlywayProperties missingUser = new FlywayProperties();
        missingUser.setUrl("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB);
        missingUser.setUser("");
        missingUser.setPassword(disposableMigratorPassword);
        assertThrows(IllegalStateException.class, () -> invokeGuard(missingUser, dsProps));

        FlywayProperties missingPassword = new FlywayProperties();
        missingPassword.setUrl("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB);
        missingPassword.setUser("algoforge_migrator");
        missingPassword.setPassword("");
        assertThrows(IllegalStateException.class, () -> invokeGuard(missingPassword, dsProps));

        FlywayProperties runtimeFallbackUser = new FlywayProperties();
        runtimeFallbackUser.setUrl("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB);
        runtimeFallbackUser.setUser("algoforge_app");
        runtimeFallbackUser.setPassword(disposableRuntimePassword);
        assertThrows(IllegalStateException.class, () -> invokeGuard(runtimeFallbackUser, dsProps));

        // Full SpringApplication startup with FLYWAY_ENABLED=true and blank FLYWAY_USER must fail fast.
        SpringApplication app = new SpringApplication(AlgoForgeApplication.class);
        assertThrows(Exception.class, () -> {
            try (ConfigurableApplicationContext ctx = app.run(
                "--spring.main.web-application-type=none",
                "--spring.flyway.enabled=true",
                "--spring.flyway.schemas=" + DISPOSABLE_DB,
                "--spring.flyway.url=jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB,
                "--spring.flyway.user=",
                "--spring.flyway.password=",
                "--spring.datasource.url=jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB,
                "--spring.datasource.username=algoforge_app",
                "--spring.datasource.password=" + disposableRuntimePassword
            )) {
                ctx.isActive();
            }
        });

        // Runtime user supplied explicitly as FLYWAY_USER must also fail fast before connecting.
        SpringApplication runtimeAsFlywayApp = new SpringApplication(AlgoForgeApplication.class);
        assertThrows(Exception.class, () -> {
            try (ConfigurableApplicationContext ctx = runtimeAsFlywayApp.run(
                "--spring.main.web-application-type=none",
                "--spring.flyway.enabled=true",
                "--spring.flyway.schemas=" + DISPOSABLE_DB,
                "--spring.flyway.url=jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB,
                "--spring.flyway.user=algoforge_app",
                "--spring.flyway.password=" + disposableRuntimePassword,
                "--spring.datasource.url=jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB,
                "--spring.datasource.username=algoforge_app",
                "--spring.datasource.password=" + disposableRuntimePassword
            )) {
                ctx.isActive();
            }
        });
    }

    @Test
    void reproducesV13FailureUnderRuntimeAccountAndVerifiesIncrementalRecoveryThroughV20() throws Exception {
        String recoveryUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + INCREMENTAL_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";

        // 1. Migrator applies baseline V1..V12 cleanly.
        Flyway baselineMigrator = Flyway.configure()
            .dataSource(recoveryUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(INCREMENTAL_DB)
            .target("12")
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
        assertEquals(12, baselineMigrator.migrate().migrationsExecuted);

        // 2. Runtime DML-only user attempting V13 fails immediately on ALTER TABLE notifications.
        Flyway rogueRuntimeFlyway = Flyway.configure()
            .dataSource(recoveryUrl, "algoforge_app", disposableRuntimePassword)
            .locations("classpath:db/migration")
            .schemas(INCREMENTAL_DB)
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
        FlywayException ex = assertThrows(FlywayException.class, rogueRuntimeFlyway::migrate);
        assertTrue(ex.getMessage().contains("ALTER command denied") || ex.getMessage().contains("V13"));

        // Confirm V13 recorded success = 0 and ZERO partial columns/indexes/templates/triggers executed.
        try (Connection conn = DriverManager.getConnection(recoveryUrl, "algoforge_migrator", disposableMigratorPassword);
             Statement stmt = conn.createStatement()) {
            try (var rs = stmt.executeQuery(
                "SELECT success, installed_by FROM flyway_schema_history WHERE version = '13'"
            )) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt("success"));
                assertEquals("algoforge_app", rs.getString("installed_by"));
            }
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = '" + INCREMENTAL_DB
                    + "' AND TABLE_NAME = 'notifications' AND COLUMN_NAME IN ('paper_trading_session_id','paper_order_id','idempotency_key')"
            )) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM notification_templates")) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + INCREMENTAL_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(24, rs.getInt(1));
            }
        }

        // 3. Dedicated migrator repairs failed V13 entry, applies V13 explicitly, validates V13 objects, then advances V14..V20.
        Flyway v13Migrator = Flyway.configure()
            .dataSource(recoveryUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(INCREMENTAL_DB)
            .target("13")
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
        assertEquals(1, v13Migrator.repair().migrationsRemoved.size());
        assertEquals(1, v13Migrator.migrate().migrationsExecuted);

        try (Connection conn = DriverManager.getConnection(recoveryUrl, "algoforge_migrator", disposableMigratorPassword);
             Statement stmt = conn.createStatement()) {
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = '" + INCREMENTAL_DB
                    + "' AND TABLE_NAME = 'notifications' AND COLUMN_NAME IN ('paper_trading_session_id','paper_order_id','idempotency_key')"
            )) {
                assertTrue(rs.next());
                assertEquals(3, rs.getInt(1));
            }
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM notification_templates")) {
                assertTrue(rs.next());
                assertEquals(8, rs.getInt(1));
            }
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + INCREMENTAL_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(36, rs.getInt(1));
            }
        }

        // 4. Advance V14..V20 and validate full schema via migrator.
        Flyway fullMigrator = Flyway.configure()
            .dataSource(recoveryUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(INCREMENTAL_DB)
            .cleanDisabled(true)
            .validateOnMigrate(true)
            .load();
        assertEquals(7, fullMigrator.migrate().migrationsExecuted);
        try (Connection conn = DriverManager.getConnection(recoveryUrl, "algoforge_migrator", disposableMigratorPassword);
             Statement stmt = conn.createStatement()) {
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1"
            )) {
                assertTrue(rs.next());
                assertEquals(20, rs.getInt(1));
            }
            try (var rs = stmt.executeQuery(
                "SELECT COUNT(*) FROM information_schema.TRIGGERS WHERE TRIGGER_SCHEMA = '" + INCREMENTAL_DB + "'"
            )) {
                assertTrue(rs.next());
                assertEquals(55, rs.getInt(1));
            }
        }
    }

    private static void invokeGuard(FlywayProperties flywayProps, DataSourceProperties dsProps) {
        try {
            var method = FlywayDatasourceSeparationConfig.class.getDeclaredMethod(
                "validateSeparation", FlywayProperties.class, DataSourceProperties.class
            );
            method.setAccessible(true);
            method.invoke(null, flywayProps, dsProps);
        } catch (java.lang.reflect.InvocationTargetException ite) {
            if (ite.getCause() instanceof RuntimeException runtimeEx) {
                throw runtimeEx;
            }
            throw new RuntimeException(ite.getCause());
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException(e);
        }
    }

    private static void waitUntilReadyAndProvisionDatabases(int port, Path logFile) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        Exception lastError = null;
        while (System.currentTimeMillis() < deadline) {
            if (mysqldProcess != null && !mysqldProcess.isAlive()) {
                throw new IllegalStateException("Disposable mysqld exited prematurely: " + readLogTail(logFile));
            }
            try (Connection conn = DriverManager.getConnection(adminUrl, "root", "");
                 Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + INCREMENTAL_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + INCREMENTAL_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute("CREATE USER IF NOT EXISTS 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + INCREMENTAL_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(150);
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
            try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true",
                "root",
                ""
            ); Statement stmt = conn.createStatement()) {
                stmt.execute("SHUTDOWN");
            } catch (Exception ignored) {
                // Fall back to process destroy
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
            try (Stream<Path> walk = Files.walk(root)) {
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
}
