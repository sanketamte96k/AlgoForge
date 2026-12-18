package com.algoforge;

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
import org.flywaydb.core.Flyway;
import org.springframework.test.context.DynamicPropertyRegistry;

/**
 * Lazily provisions a single isolated disposable MySQL 8.0.46 instance per test JVM with Flyway
 * V1-V13 applied by {@code algoforge_migrator} and runtime access restricted to CRUD-only
 * {@code algoforge_app}. Used by read-only schema, locking, and pagination validation suites so
 * live {@code algoforge_dev} stays untouched at V1-V11.
 */
final class DisposableSchemaValidationMySqlSupport {

    static final String DISPOSABLE_DB = "algoforge_disposable_schema_val";

    private static final Object LOCK = new Object();

    private static boolean initialized;
    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static String runtimePassword;
    private static String migratorPassword;

    private DisposableSchemaValidationMySqlSupport() {
    }

    static void registerReadOnlySchemaValidationProperties(DynamicPropertyRegistry registry) {
        ensureStarted();
        String runtimeUrl = jdbcUrl(DISPOSABLE_DB);
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> runtimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "6");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "false");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
    }

    private static void ensureStarted() {
        synchronized (LOCK) {
            if (initialized) {
                return;
            }
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
            runtimePassword = generateEphemeralSecret();
            migratorPassword = generateEphemeralSecret();
            try {
                tempRoot = Files.createTempDirectory("algoforge-mysql-val-");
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
                        "Failed to initialize disposable validation MySQL: " + readLogTail(logFile)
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
                    new Thread(DisposableSchemaValidationMySqlSupport::cleanup)
                );

                waitUntilReadyAndProvisionAccounts(ephemeralPort, logFile);

                Flyway flyway = Flyway.configure()
                    .dataSource(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", migratorPassword)
                    .locations("classpath:db/migration")
                    .schemas(DISPOSABLE_DB)
                    .cleanDisabled(true)
                    .load();
                flyway.migrate();
                initialized = true;
            } catch (Exception ex) {
                cleanup();
                throw new IllegalStateException("Failed to start disposable validation MySQL", ex);
            }
        }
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
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + migratorPassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + runtimePassword + "'");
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
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 validation instance");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static void cleanup() {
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
