package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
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
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Priority G: Disposable MySQL 8.0.46 migration verification proving:
 * 1) Clean sequential V1..V19 migration validation & checksums (with zero skipped versions)
 * 2) Populated incremental upgrade V1..V17 -> V18 -> V19 preserving legacy rows, zero FLOAT/DOUBLE
 *    on new/altered columns, V19 immutability triggers, RBAC seeds, and LIVE_EXECUTION_CONTROL
 *    unassigned invariant.
 */
class Phase16_4_3_10IncrementalMigrationTest {

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static String migratorPassword;
    private static String runtimePassword;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        byte[] buf = new byte[24];
        new SecureRandom().nextBytes(buf);
        migratorPassword = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
        new SecureRandom().nextBytes(buf);
        runtimePassword = Base64.getUrlEncoder().withoutPadding().encodeToString(buf);

        tempRoot = Files.createTempDirectory("algoforge-mysql-mig-164310-");
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);
        ephemeralPort = allocateEphemeralPort();
        Path mysqldExe = Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");

        Process initProc = new ProcessBuilder(
            mysqldExe.toString(),
            "--initialize-insecure",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath()
        ).redirectErrorStream(true).start();
        if (!initProc.waitFor(90, TimeUnit.SECONDS) || initProc.exitValue() != 0) {
            throw new IllegalStateException("mysqld --initialize-insecure failed.");
        }

        mysqldProcess = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--basedir=" + mysqldExe.getParent().getParent(),
            "--port=" + ephemeralPort,
            "--bind-address=127.0.0.1",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath(),
            "--log-bin-trust-function-creators=1",
            "--mysqlx=0",
            "--console"
        ).redirectErrorStream(true).start();
        provisionUsers();
    }

    @AfterAll
    static void shutdownDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""); Statement s = c.createStatement()) {
                s.execute("SHUTDOWN");
            } catch (Exception ignored) {
            }
            try {
                if (!proc.waitFor(15, TimeUnit.SECONDS)) proc.destroyForcibly();
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempRoot != null) {
            try (var walk = Files.walk(tempRoot)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }

    @Test
    void shouldValidateCleanV1ToV19AndIncrementalPopulatedV17ToV18ToV19Upgrades() throws Exception {
        String cleanUrl = jdbcUrl("algoforge_clean_v19");
        String incUrl = jdbcUrl("algoforge_inc_v17_v18_v19");

        // 1. Clean sequential V1 -> V19 validation
        Flyway cleanFlyway = Flyway.configure()
            .dataSource(cleanUrl, "algoforge_migrator", migratorPassword)
            .locations("classpath:db/migration")
            .target("19")
            .load();
        var cleanRes = cleanFlyway.migrate();
        assertEquals(19, cleanRes.migrationsExecuted);
        cleanFlyway.validate();

        try (Connection c = DriverManager.getConnection(cleanUrl, "algoforge_migrator", migratorPassword)) {
            verifySchemaConstraintsAndSafety(c, "algoforge_clean_v19");
        }

        // 2. Populated Incremental Upgrade: V1..V17 -> seed live/legacy V17 domain data -> V18 -> V19
        Flyway step17 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", migratorPassword)
            .locations("classpath:db/migration")
            .target("17")
            .load();
        assertEquals(17, step17.migrate().migrationsExecuted);

        long seededSessionId;
        long seededNotifId;
        long seededUserId;
        long seededPortfolioId;
        try (Connection c = DriverManager.getConnection(incUrl, "algoforge_migrator", migratorPassword)) {
            c.setAutoCommit(false);
            seededUserId = insertSeedUser(c, "legacy_v17_trader");
            seededPortfolioId = insertSeedPaperPortfolio(c, seededUserId);
            long strategyVerId = insertSeedStrategyVersion(c, seededUserId);
            seededSessionId = insertSeedPaperSession(c, seededUserId, seededPortfolioId, strategyVerId);
            seededNotifId = insertSeedNotification(c, seededUserId);
            c.commit();
        }

        // Upgrade V17 -> V18
        Flyway step18 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", migratorPassword)
            .locations("classpath:db/migration")
            .target("18")
            .load();
        assertEquals(1, step18.migrate().migrationsExecuted);
        step18.validate();

        // Seed a V18 operational report prior to V19 upgrade
        try (Connection c = DriverManager.getConnection(incUrl, "algoforge_migrator", migratorPassword);
             PreparedStatement ps = c.prepareStatement("""
                 INSERT INTO paper_operation_reports
                 (external_uuid, report_type, portfolio_id, paper_trading_session_id, report_date_ist,
                  correlation_id, summary_json, report_sha256, generated_by_user_id, generated_at_utc)
                 VALUES (UUID_TO_BIN(UUID()), 'DAILY', ?, ?, '2026-12-09', 'corr-v18-seed', '{}', ?, ?, NOW(6))
                 """)) {
            ps.setLong(1, seededPortfolioId);
            ps.setLong(2, seededSessionId);
            ps.setString(3, "b".repeat(64));
            ps.setLong(4, seededUserId);
            ps.executeUpdate();
        }

        // Upgrade V18 -> V19
        Flyway step19 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", migratorPassword)
            .locations("classpath:db/migration")
            .target("19")
            .load();
        assertEquals(1, step19.migrate().migrationsExecuted);
        step19.validate();

        try (Connection migratorConn = DriverManager.getConnection(incUrl, "algoforge_migrator", migratorPassword)) {
            verifySchemaConstraintsAndSafety(migratorConn, "algoforge_inc_v17_v18_v19");
        }
        try (Connection c = DriverManager.getConnection(incUrl, "algoforge_runtime", runtimePassword)) {

            // Confirm pre-V18 legacy rows remain intact and config_snapshot_json can be populated once if NULL,
            // then cannot be tampered once set!
            try (PreparedStatement updSetOnce = c.prepareStatement(
                "UPDATE paper_trading_sessions SET config_snapshot_json = '{\"legacyBackfilled\":true}' WHERE id = ?")) {
                updSetOnce.setLong(1, seededSessionId);
                assertEquals(1, updSetOnce.executeUpdate());
            }
            assertThrows(SQLException.class, () -> {
                try (PreparedStatement updTamper = c.prepareStatement(
                    "UPDATE paper_trading_sessions SET config_snapshot_json = '{\"tampered\":true}' WHERE id = ?")) {
                    updTamper.setLong(1, seededSessionId);
                    updTamper.executeUpdate();
                }
            });
            // Operational report created under V18 is now protected against UPDATE and DELETE by V19 triggers
            assertThrows(SQLException.class, () -> {
                try (Statement st = c.createStatement()) {
                    st.executeUpdate("UPDATE paper_operation_reports SET report_sha256 = 'deadbeef'");
                }
            });
            assertThrows(SQLException.class, () -> {
                try (Statement st = c.createStatement()) {
                    st.executeUpdate("DELETE FROM paper_operation_reports");
                }
            });
            // Notification dispatch rejects non-IN_APP channel at DB trigger level
            assertThrows(SQLException.class, () -> {
                try (PreparedStatement badChannel = c.prepareStatement("""
                    INSERT INTO paper_notification_dispatches
                    (external_uuid, notification_id, user_id, channel, severity, dispatch_status, idempotency_key, correlation_id, dispatched_at_utc)
                    VALUES (UUID_TO_BIN(UUID()), ?, ?, 'BROWSER', 'CRITICAL', 'DELIVERED', 'bad-browser-chan', 'corr-1', NOW(6))
                    """)) {
                    badChannel.setLong(1, seededNotifId);
                    badChannel.setLong(2, seededUserId);
                    badChannel.executeUpdate();
                }
            });
        }
    }

    private static void verifySchemaConstraintsAndSafety(Connection c, String schema) throws SQLException {
        // Zero FLOAT/DOUBLE columns anywhere in schema
        try (PreparedStatement ps = c.prepareStatement("""
            SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = ? AND DATA_TYPE IN ('float', 'double')
            """)) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1), "Zero FLOAT/DOUBLE financial columns allowed");
            }
        }
        // V19 tables exist
        List<String> expectedTables = List.of(
            "paper_portfolio_risk_watermarks",
            "paper_emergency_close_executions",
            "paper_operation_evidence",
            "paper_operation_reports"
        );
        for (String tbl : expectedTables) {
            try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema = ? AND table_name = ?")) {
                ps.setString(1, schema);
                ps.setString(2, tbl);
                try (ResultSet rs = ps.executeQuery()) {
                    assertTrue(rs.next());
                    assertEquals(1, rs.getInt(1), "Expected table missing: " + tbl);
                }
            }
        }
        // V19 triggers present
        List<String> triggers = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
            "SELECT TRIGGER_NAME FROM information_schema.triggers WHERE trigger_schema = ?")) {
            ps.setString(1, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) triggers.add(rs.getString(1));
            }
        }
        assertTrue(triggers.containsAll(List.of(
            "trg_pts_config_snapshot_immutable",
            "trg_por_no_update",
            "trg_por_no_delete",
            "trg_pnd_enforce_supported_channel",
            "trg_poe_no_update",
            "trg_poe_no_delete"
        )));
        // LIVE_EXECUTION_CONTROL must remain unassigned across all seeded roles
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("""
            SELECT COUNT(*) FROM role_permissions rp
            JOIN permissions p ON rp.permission_id = p.id
            WHERE p.perm_code = 'LIVE_EXECUTION_CONTROL'
            """)) {
            assertTrue(rs.next());
            assertEquals(0, rs.getInt(1), "LIVE_EXECUTION_CONTROL must remain unassigned in migrations.");
        }
    }

    private static long insertSeedUser(Connection c, String username) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO users (external_uuid, username, email, password_hash, display_name, account_status, preferred_timezone, failed_login_attempts, created_at_utc, updated_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, ?, 'hash', ?, 'ACTIVE', 'Asia/Kolkata', 0, NOW(6), NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, username);
            ps.setString(2, username + "@algoforge.local");
            ps.setString(3, username);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getLong(1);
            }
        }
    }

    private static long insertSeedPaperPortfolio(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO portfolios (external_uuid, user_id, account_scope, portfolio_name, reporting_currency, is_active, created_at_utc, updated_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, 'PAPER', 'Legacy V17 Paper Portfolio', 'INR', TRUE, NOW(6), NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getLong(1);
            }
        }
    }

    private static long insertSeedStrategyVersion(Connection c, long userId) throws SQLException {
        long stratId;
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO strategies (external_uuid, owner_user_id, slug, name, created_at_utc, updated_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, 'v17-legacy-strat', 'Legacy V17 Strat', NOW(6), NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                stratId = rs.getLong(1);
            }
        }
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO strategy_versions (external_uuid, strategy_id, created_by, version_semver, version_number, spec_sha256, dsl_spec_json, lifecycle_state, is_immutable, created_at_utc, locked_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, ?, '1.0.0', 1, ?, '{}', 'PAPER_TRADING', TRUE, NOW(6), NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, stratId);
            ps.setLong(2, userId);
            ps.setString(3, "c".repeat(64));
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getLong(1);
            }
        }
    }

    private static long insertSeedPaperSession(Connection c, long userId, long portfolioId, long strategyVersionId) throws SQLException {
        long riskProfId;
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO risk_profiles (external_uuid, user_id, profile_code, profile_name, trading_mode, is_default)
            VALUES (UUID_TO_BIN(UUID()), ?, 'V17_PROF', 'V17 Legacy Paper Prof', 'PAPER', TRUE)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                riskProfId = rs.getLong(1);
            }
        }
        long riskCfgId;
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO risk_configurations (external_uuid, risk_profile_id, updated_by_user_id, config_version, is_active,
                trading_day_timezone, daily_cutoff_local_time, risk_per_trade_pct, max_leverage, dynamic_leverage_enabled,
                daily_loss_limit_pct, emergency_loss_limit_pct, max_portfolio_drawdown_pct, max_margin_utilization_pct,
                min_liquidation_buffer_pct, correlation_threshold, max_correlated_exposure_pct)
            VALUES (UUID_TO_BIN(UUID()), ?, ?, 1, TRUE, 'Asia/Kolkata', '00:00:00', 0.5000, 5.0000, TRUE,
                2.0000, 3.0000, 8.0000, 30.0000, 10.0000, 0.7000, 40.0000)
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, riskProfId);
            ps.setLong(2, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                riskCfgId = rs.getLong(1);
            }
        }
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO paper_trading_sessions (external_uuid, user_id, strategy_version_id, risk_configuration_id, portfolio_id, session_status, leverage, risk_per_trade_pct, started_at_utc, created_at_utc, updated_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, ?, ?, ?, 'PAUSED', 2.0000, 0.5000, NOW(6), NOW(6), NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.setLong(2, strategyVersionId);
            ps.setLong(3, riskCfgId);
            ps.setLong(4, portfolioId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getLong(1);
            }
        }
    }

    private static long insertSeedNotification(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
            INSERT INTO notifications (external_uuid, user_id, category, event_source, title, message, correlation_id, is_read, created_at_utc)
            VALUES (UUID_TO_BIN(UUID()), ?, 'INFORMATIONAL', 'LEGACY_V17', 'V17 Notice', 'Legacy V17 row', 'corr-v17', FALSE, NOW(6))
            """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, userId);
            ps.executeUpdate();
            try (ResultSet rs = ps.getGeneratedKeys()) {
                assertTrue(rs.next());
                return rs.getLong(1);
            }
        }
    }

    private static String jdbcUrl(String dbName) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + dbName
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
    }

    private static void provisionUsers() throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadline) {
            try (Connection c = DriverManager.getConnection(adminUrl, "root", ""); Statement s = c.createStatement()) {
                s.execute("CREATE DATABASE IF NOT EXISTS algoforge_clean_v19 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                s.execute("CREATE DATABASE IF NOT EXISTS algoforge_inc_v17_v18_v19 CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + migratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'localhost' IDENTIFIED BY '" + migratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'127.0.0.1' IDENTIFIED BY '" + runtimePassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'localhost' IDENTIFIED BY '" + runtimePassword + "'");
                s.execute("GRANT ALL PRIVILEGES ON algoforge_clean_v19.* TO 'algoforge_migrator'@'127.0.0.1'");
                s.execute("GRANT ALL PRIVILEGES ON algoforge_clean_v19.* TO 'algoforge_migrator'@'localhost'");
                s.execute("GRANT ALL PRIVILEGES ON algoforge_inc_v17_v18_v19.* TO 'algoforge_migrator'@'127.0.0.1'");
                s.execute("GRANT ALL PRIVILEGES ON algoforge_inc_v17_v18_v19.* TO 'algoforge_migrator'@'localhost'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_clean_v19.* TO 'algoforge_runtime'@'127.0.0.1'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_clean_v19.* TO 'algoforge_runtime'@'localhost'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_inc_v17_v18_v19.* TO 'algoforge_runtime'@'127.0.0.1'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON algoforge_inc_v17_v18_v19.* TO 'algoforge_runtime'@'localhost'");
                s.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                Thread.sleep(500);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to start.");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
