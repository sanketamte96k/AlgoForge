package com.algoforge;

import java.io.IOException;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.repository.UserRepository;

import jakarta.persistence.EntityManagerFactory;

/**
 * Verifies exact MySQL 8.0.46 privilege separation on an isolated disposable
 * MySQL instance: - Migration user ('algoforge_migrator'@'127.0.0.1') applies
 * V1-V11 & triggers cleanly, denied cross-DB access. - Runtime user
 * ('algoforge_app'@'127.0.0.1') passes Hibernate ddl-auto=validate and runtime
 * CRUD, while CREATE, ALTER, DROP, INDEX, TRIGGER, GRANT, and cross-DB queries
 * are denied with SQL access errors. Never prints secrets or touches
 * algoforge_dev.
 */
@SpringBootTest(
        classes = AlgoForgeApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PrivilegeSeparationIsolationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";
    private static final String UNRELATED_DB = "unrelated_other_db";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired
    private DataSource dataSource;
    @Autowired
    private EntityManagerFactory entityManagerFactory;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private UserRepository userRepository;

    @BeforeAll
    static void startDisposableMySqlAndConfigureAccounts() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-priv-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(PrivilegeSeparationIsolationTest::cleanupDisposableMySql));

        waitUntilReadyAndProvisionSeparatedAccounts(ephemeralPort, logFile);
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
    static void overrideDatasourcesWithLeastPrivilegeAccounts(DynamicPropertyRegistry registry) {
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
    void runtimeAccountValidatesHibernateSchemaAndPerformsCrudOnly() throws Exception {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
            assertTrue(conn.getMetaData().getURL().contains(":" + ephemeralPort + "/"));
            assertNotEquals("algoforge_dev", conn.getCatalog());

            try (var rs = stmt.executeQuery("SELECT CURRENT_USER()")) {
                assertTrue(rs.next());
                assertEquals("algoforge_app@127.0.0.1", rs.getString(1));
            }
        }

        // All 106 JPA entities loaded & validated under restricted runtime account (V1..V20)
        assertEquals(106, entityManagerFactory.getMetamodel().getEntities().size());

        // Positive CRUD (INSERT -> SELECT -> UPDATE -> DELETE) succeeds for runtime user
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        Long userId = tx.execute(status -> {
            UserEntity user = new UserEntity();
            user.setEmail("priv-crud@algoforge.test");
            user.setUsername("priv_crud_user");
            user.setPasswordHash("$argon2id$test");
            user.setDisplayName("Priv CRUD User");
            user.setAccountStatus(AccountStatus.ACTIVE);
            return userRepository.saveAndFlush(user).getId();
        });

        tx.executeWithoutResult(status -> {
            UserEntity loaded = userRepository.findById(userId).orElseThrow();
            loaded.setDisplayName("Updated Priv CRUD User");
            userRepository.saveAndFlush(loaded);
        });

        tx.executeWithoutResult(status -> {
            UserEntity reloaded = userRepository.findById(userId).orElseThrow();
            assertEquals("Updated Priv CRUD User", reloaded.getDisplayName());
            userRepository.deleteById(userId);
        });
        assertFalse(userRepository.existsById(userId));
    }

    @Test
    void runtimeAccountIsDeniedDdlTriggersGrantOptionAndCrossDatabaseAccess() throws Exception {
        try (Connection conn = dataSource.getConnection(); Statement stmt = conn.createStatement()) {
            assertPrivilegeDenied(stmt, "CREATE TABLE rogue_table (id INT PRIMARY KEY)");
            assertPrivilegeDenied(stmt, "ALTER TABLE roles ADD COLUMN rogue_col VARCHAR(16)");
            assertPrivilegeDenied(stmt, "DROP TABLE roles");
            assertPrivilegeDenied(stmt, "CREATE INDEX idx_rogue_role ON roles (role_name)");
            assertPrivilegeDenied(
                    stmt,
                    "CREATE TRIGGER trg_rogue BEFORE INSERT ON roles FOR EACH ROW SET @x = 1"
            );
            assertPrivilegeDenied(stmt, "DROP TRIGGER IF EXISTS trg_sp_before_insert_immutable");
            assertPrivilegeDenied(stmt, "GRANT SELECT ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
            assertPrivilegeDenied(stmt, "SELECT * FROM " + UNRELATED_DB + ".sentinel");
        }
    }

    @Test
    void migrationAccountCannotAccessUnrelatedDatabase() throws Exception {
        String migratorUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC";
        try (
                Connection conn = DriverManager.getConnection(migratorUrl, "algoforge_migrator", disposableMigratorPassword); Statement stmt = conn.createStatement()) {
            try (var rs = stmt.executeQuery("SELECT CURRENT_USER()")) {
                assertTrue(rs.next());
                assertEquals("algoforge_migrator@127.0.0.1", rs.getString(1));
            }
            try (var rs = stmt.executeQuery("SELECT COUNT(*) FROM flyway_schema_history WHERE success = 1")) {
                assertTrue(rs.next());
                assertEquals(20, rs.getInt(1));
            }
            assertPrivilegeDenied(stmt, "SELECT * FROM " + UNRELATED_DB + ".sentinel");
        }
    }

    private static void assertPrivilegeDenied(Statement stmt, String sql) {
        SQLException ex = assertThrows(SQLException.class, () -> stmt.execute(sql));
        assertTrue(
                ex.getErrorCode() == 1142 || ex.getErrorCode() == 1044 || ex.getErrorCode() == 1227,
                "Expected MySQL privilege denial error code (1142/1044/1227) but got "
                + ex.getErrorCode() + ": " + ex.getMessage()
        );
    }

    private static void waitUntilReadyAndProvisionSeparatedAccounts(int port, Path logFile) throws Exception {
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
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + UNRELATED_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE TABLE " + UNRELATED_DB + ".sentinel (id INT PRIMARY KEY)");
                stmt.execute("INSERT INTO " + UNRELATED_DB + ".sentinel (id) VALUES (1)");

                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute(
                        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );

                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("REVOKE ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* FROM 'algoforge_app'@'127.0.0.1'");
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
            throw new IllegalStateException("Interrupted during privilege isolation test", e);
        }
    }
}
