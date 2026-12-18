package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import jakarta.servlet.Filter;
import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.16 LOW-15-ADVISORY-TEST-SCOPE verification:
 * Spawns genuinely separate OS JVM processes ({@link PaperAdvisoryLockWorkerProcess}) against one
 * shared disposable MySQL 8.0.46 server (Flyway V1..V19), verifies distinct OS PIDs and exact
 * MySQL {@code CONNECTION_ID()} / {@code IS_USED_LOCK} ownership, abruptly terminates Process A's
 * lock-owning MySQL session via {@code KILL CONNECTION}, verifies Process B failover + confirmation
 * reset + fresh-observation unlock, verifies fenced Process A reconnect behavior, inspects Hikari
 * connection retention, and verifies fail-closed Redis coordination outage handling across processes.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_16MultiProcessAdvisoryLockIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_remediation_164316_mp";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private PaperMarketDataHealthRepository marketDataHealthRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-164316-mp-");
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
        waitUntilReadyAndProvision(ephemeralPort);
    }

    @AfterAll
    static void tearDownDisposableMySql() {
        try {
            cleanupDisposableMySql();
        } finally {
            SecurityContextHolder.clearContext();
            if (previousDefaultTimeZone != null) {
                TimeZone.setDefault(previousDefaultTimeZone);
            }
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String url = runtimeJdbcUrl();
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "algoforge_runtime");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "6");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        // Parent harness does not compete for the schema advisory lock; Process A and Process B do.
        registry.add("algoforge.paper.single-instance-enforcement.enabled", () -> "false");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
        registry.add("algoforge.notification.dispatcher.enabled", () -> "false");
    }

    @Test
    void separateOsProcessesEnforceSingleActiveCoordinatorKillConnectionFailoverConfirmationResetAndRedisFailClosed()
        throws Exception {

        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        UserEntity op = ensureOperator("mp_op16");
        String jwtOp = loginJwt(mockMvc, "mp_op16");
        String portUuid = createAndSeedPaperPortfolio(mockMvc, jwtOp, "MP16 Port");
        ensureInstrument("BTC", "Bitcoin");

        Path cpArgFile = buildClasspathArgFile();
        WorkerClient procA = null;
        WorkerClient procB = null;
        WorkerClient procC = null;
        LoopbackRespMockServer redisMock = null;

        try {
            // 1. Launch real OS Process A -> MUST become sole active leader
            procA = WorkerClient.spawn("procA", cpArgFile, portUuid, op.getUsername(), false, "127.0.0.1", 0);
            String[] readyA = procA.awaitReady();
            long pidA = Long.parseLong(readyA[1]);
            assertTrue(Boolean.parseBoolean(readyA[3]), "Process A must become active leader on startup");

            String[] lockInfoA = procA.command("LOCK_CONN_ID", "LOCK_CONN_ID|");
            long connIdA = Long.parseLong(lockInfoA[2]);
            String lockName = lockInfoA[3];
            assertTrue(lockName.startsWith("af:pmd:"));

            // 2. Launch real OS Process B against the SAME disposable MySQL -> MUST fence as STANDBY
            procB = WorkerClient.spawn("procB", cpArgFile, portUuid, op.getUsername(), false, "127.0.0.1", 0);
            String[] readyB = procB.awaitReady();
            long pidB = Long.parseLong(readyB[1]);
            assertNotEquals(pidA, pidB, "Process A and Process B must have genuinely distinct OS PIDs");
            assertNotEquals(ProcessHandle.current().pid(), pidA);
            assertNotEquals(ProcessHandle.current().pid(), pidB);
            assertFalse(Boolean.parseBoolean(readyB[3]), "Process B must start fenced in STANDBY");

            String[] statusB0 = procB.command("STATUS", "STATUS|");
            assertEquals("false", statusB0[2]);
            assertEquals("false", statusB0[3]);
            assertTrue(statusB0[9].contains("SINGLE-INSTANCE STANDBY"), "Standby banner expected: " + statusB0[9]);
            String[] assertBStandby = procB.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|");
            assertEquals("ERR", assertBStandby[1]);
            assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertBStandby[2]);

            // Independently verify MySQL server view via raw root connection
            try (Connection rootConn = openRootDbConnection()) {
                Long ownerId = queryIsUsedLock(rootConn, lockName);
                assertEquals(connIdA, ownerId, "MySQL IS_USED_LOCK must match Process A lease CONNECTION_ID()");
                assertTrue(isConnectionAliveInProcesslist(rootConn, connIdA));

                // 3. Process A records a committed BTC observation -> A permits entry, B stays fenced
                String[] recA = procA.command("RECORD_OBS|BTCUSD|50000.00|50010.00|50005.00|" + Instant.now(), "RECORD_OBS|");
                assertEquals("OK", recA[1]);
                assertEquals("true", recA[2]);
                assertEquals("OK", procA.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|")[1]);
                assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", procB.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|")[2]);

                // Confirm persisted DB state is HEALTHY before crash simulation
                PaperFeedHealthStatus persistedStatusBeforeKill = new TransactionTemplate(transactionManager).execute(st ->
                    marketDataHealthRepository.findAll().stream()
                        .filter(h -> "BTC".equals(h.getInstrument().getSymbol()))
                        .findFirst()
                        .map(PaperMarketDataHealthEntity::getHealthStatus)
                        .orElseThrow()
                );
                assertEquals(PaperFeedHealthStatus.HEALTHY, persistedStatusBeforeKill);

                // 4. Abruptly kill Process A's lock-owning MySQL session ONLY on the disposable MySQL server!
                Instant killAt = Instant.now();
                try (Statement st = rootConn.createStatement()) {
                    st.execute("KILL CONNECTION " + connIdA);
                }
                waitUntilLockReleasedOrCleared(rootConn, lockName);
                assertFalse(isConnectionAliveInProcesslist(rootConn, connIdA));

                // 5. Process B inspects status -> promotes to active leader, BUT blocks entries until fresh observation
                String[] statusBPromoted = procB.command("STATUS", "STATUS|");
                assertEquals("true", statusBPromoted[2], "Process B should acquire leadership after Process A DB session killed");
                assertEquals("true", statusBPromoted[3]);
                assertEquals("false", statusBPromoted[5], "BTC entry MUST remain unconfirmed in Process B after takeover");
                String[] assertBReset = procB.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|");
                assertEquals("ERR", assertBReset[1]);
                assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertBReset[2]);

                String[] lockInfoB = procB.command("LOCK_CONN_ID", "LOCK_CONN_ID|");
                long connIdB = Long.parseLong(lockInfoB[2]);
                assertNotEquals(connIdA, connIdB);
                assertEquals(connIdB, queryIsUsedLock(rootConn, lockName));

                // 6. Process A checks status/entry AFTER its killed lease session -> MUST reconnect into STANDBY & stay fenced!
                String[] statusAAfterKill = procA.command("STATUS", "STATUS|");
                assertEquals("false", statusAAfterKill[2], "Process A reconnect must remain fenced in STANDBY");
                assertEquals("false", statusAAfterKill[3]);
                assertEquals("false", statusAAfterKill[5], "Process A runtime confirmations must clear on lease loss");
                String[] assertAAfterKill = procA.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|");
                assertEquals("ERR", assertAAfterKill[1]);
                assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertAAfterKill[2]);

                // 7. Process B records a fresh committed observation -> unlocks BTC entries cleanly on Process B
                Instant obsB = Instant.now();
                String[] recB = procB.command("RECORD_OBS|BTCUSD|50100.00|50110.00|50105.00|" + obsB, "RECORD_OBS|");
                assertEquals("OK", recB[1]);
                assertEquals("true", recB[2]);
                assertEquals("OK", procB.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|")[1]);
                // Process A STILL remains fenced while B is leader
                assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", procA.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|")[2]);

                // 8. Inspect Hikari pool retention across repeated checks on A & B after exceeding leak-detection-threshold=1500ms
                Thread.sleep(2_000L);
                String[] statusBFinal = procB.command("STATUS", "STATUS|");
                String[] statusAFinal = procA.command("STATUS", "STATUS|");
                int bTotal = Integer.parseInt(statusBFinal[6]);
                int bActive = Integer.parseInt(statusBFinal[7]);
                int aTotal = Integer.parseInt(statusAFinal[6]);
                int aActive = Integer.parseInt(statusAFinal[7]);
                assertTrue(bTotal >= 1 && bTotal <= 4, "Process B Hikari totalConnections bounded: " + bTotal);
                assertEquals(0, bActive, "Process B dedicated advisory-lock session must not pin any pooled Hikari connection: " + bActive);
                assertTrue(aTotal >= 1 && aTotal <= 4, "Process A Hikari totalConnections bounded: " + aTotal);
                assertEquals(0, aActive, "Fenced Process A must not pin any pooled Hikari connection: " + aActive);
                assertFalse(procB.hasLogContaining("Apparent connection leak"), "Process B must not emit false Hikari leak warnings");
                assertFalse(procA.hasLogContaining("Apparent connection leak"), "Process A must not emit false Hikari leak warnings");

                System.out.printf(
                    "MULTI_PROCESS_EVIDENCE pidA=%d connIdA=%d pidB=%d connIdB=%d lockName=%s killAt=%s "
                        + "hikariA=(total=%d,active=%d) hikariB=(total=%d,active=%d)%n",
                    pidA, connIdA, pidB, connIdB, lockName, killAt, aTotal, aActive, bTotal, bActive
                );
            }

            // Shut down A and B cleanly before testing Redis outage fail-closed behavior in Process C
            procA.command("QUIT", "QUIT|");
            procA.awaitExit();
            procA = null;
            procB.command("QUIT", "QUIT|");
            procB.awaitExit();
            procB = null;

            // 9. Launch Process C with real TCP RESP Redis coordination enabled -> healthy while Redis PONGs,
            //    immediately blocks fail-closed with MARKET_DATA_COORDINATION_UNAVAILABLE once Redis drops.
            redisMock = new LoopbackRespMockServer();
            procC = WorkerClient.spawn("procC", cpArgFile, portUuid, op.getUsername(), true, "127.0.0.1", redisMock.getPort());
            String[] readyC = procC.awaitReady();
            assertTrue(Boolean.parseBoolean(readyC[3]), "Process C should acquire leadership while loopback Redis responds PONG");
            String[] recC = procC.command("RECORD_OBS|BTCUSD|50200.00|50210.00|50205.00|" + Instant.now(), "RECORD_OBS|");
            assertEquals("OK", recC[1]);
            assertEquals("OK", procC.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|")[1]);

            redisMock.close();
            String[] statusCDeadRedis = procC.command("STATUS", "STATUS|");
            assertEquals("false", statusCDeadRedis[2]);
            assertEquals("true", statusCDeadRedis[4], "redisCoordinationBlocked must flip true when Redis stops responding");
            assertTrue(statusCDeadRedis[9].contains("REDIS COORDINATION UNAVAILABLE"));
            String[] assertCDeadRedis = procC.command("ASSERT_ENTRY|BTC", "ASSERT_ENTRY|");
            assertEquals("ERR", assertCDeadRedis[1]);
            assertEquals("MARKET_DATA_COORDINATION_UNAVAILABLE", assertCDeadRedis[2]);

            procC.command("QUIT", "QUIT|");
            procC.awaitExit();
            procC = null;
        } finally {
            if (redisMock != null) redisMock.close();
            if (procA != null) procA.destroy();
            if (procB != null) procB.destroy();
            if (procC != null) procC.destroy();
        }
    }

    private UserEntity ensureOperator(String username) {
        return new TransactionTemplate(transactionManager).execute(st -> userRepository.findByUsername(username).orElseGet(() -> {
            UserEntity u = new UserEntity();
            u.setExternalUuid(UuidV7Generator.generate());
            u.setUsername(username);
            u.setEmail(username + "@algoforge.local");
            u.setDisplayName(username);
            u.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
            u.setAccountStatus(AccountStatus.ACTIVE);
            u.setPreferredTimezone("Asia/Kolkata");
            u.setFailedLoginAttempts(0);
            UserEntity saved = userRepository.saveAndFlush(u);
            RoleEntity role = roleRepository.findByRoleCode(RbacConstants.ROLE_OPERATOR).orElseThrow();
            UserRoleEntity ur = new UserRoleEntity();
            ur.setId(new UserRoleId(saved.getId(), role.getId()));
            ur.setUser(saved);
            ur.setRole(role);
            ur.setGrantedAtUtc(Instant.now());
            userRoleRepository.saveAndFlush(ur);
            return saved;
        }));
    }

    private String loginJwt(MockMvc mockMvc, String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"StrongPass#2026\"}".formatted(username)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }

    private String createAndSeedPaperPortfolio(MockMvc mockMvc, String jwt, String name) throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"PAPER\",\"portfolioName\":\"%s\",\"reportingCurrency\":\"INR\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
    }

    private InstrumentEntity ensureInstrument(String sym, String name) {
        return new TransactionTemplate(transactionManager).execute(st -> instrumentRepository.findBySymbol(sym).orElseGet(() -> {
            InstrumentEntity inst = new InstrumentEntity();
            inst.setExternalUuid(UuidV7Generator.generate());
            inst.setSymbol(sym);
            inst.setAssetName(name);
            inst.setAssetClass(AssetClass.CRYPTO);
            inst.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(inst);
        }));
    }

    private static Connection openRootDbConnection() throws Exception {
        return DriverManager.getConnection(
            "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
            "root", ""
        );
    }

    private static Long queryIsUsedLock(Connection conn, String lockName) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT IS_USED_LOCK(?)")) {
            ps.setString(1, lockName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Number n = (Number) rs.getObject(1);
                    return n == null ? null : n.longValue();
                }
                return null;
            }
        }
    }

    private static boolean isConnectionAliveInProcesslist(Connection conn, long id) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM information_schema.processlist WHERE ID = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        }
    }

    private static void waitUntilLockReleasedOrCleared(Connection rootConn, String lockName) throws Exception {
        long deadline = System.currentTimeMillis() + 5_000L;
        while (System.currentTimeMillis() < deadline) {
            if (queryIsUsedLock(rootConn, lockName) == null) {
                return;
            }
            Thread.sleep(50L);
        }
        assertNull(queryIsUsedLock(rootConn, lockName), "Advisory lock was not freed after KILL CONNECTION");
    }

    private static Path buildClasspathArgFile() throws Exception {
        Set<String> cpEntries = new LinkedHashSet<>();
        cpEntries.add(Path.of("target", "test-classes").toAbsolutePath().toString().replace('\\', '/'));
        cpEntries.add(Path.of("target", "classes").toAbsolutePath().toString().replace('\\', '/'));
        for (String entry : System.getProperty("java.class.path").split(java.util.regex.Pattern.quote(File.pathSeparator))) {
            if (entry.isBlank()) {
                continue;
            }
            if (entry.contains("surefirebooter") && entry.endsWith(".jar") && Files.exists(Path.of(entry))) {
                try (JarFile jf = new JarFile(entry)) {
                    String manifestCp = jf.getManifest().getMainAttributes().getValue(Attributes.Name.CLASS_PATH);
                    if (manifestCp != null) {
                        for (String uriToken : manifestCp.split("\\s+")) {
                            if (!uriToken.isBlank()) {
                                cpEntries.add(Path.of(URI.create(uriToken)).toAbsolutePath().toString().replace('\\', '/'));
                            }
                        }
                    }
                }
            }
            cpEntries.add(Path.of(entry).toAbsolutePath().toString().replace('\\', '/'));
        }
        Path argFile = tempRoot.resolve("worker-classpath.args");
        String joined = String.join(File.pathSeparator, cpEntries);
        Files.writeString(argFile, "-cp\n\"" + joined + "\"\n", StandardCharsets.UTF_8);
        return argFile;
    }

    private static String runtimeJdbcUrl() {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
    }

    private static void waitUntilReadyAndProvision(int port) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadline) {
            try (Connection c = DriverManager.getConnection(adminUrl, "root", ""); Statement s = c.createStatement()) {
                s.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'localhost' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'localhost' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'localhost'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'127.0.0.1'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'localhost'");
                s.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                Thread.sleep(500);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to start.");
    }

    private static void cleanupDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""); Statement s = c.createStatement()) {
                s.execute("SHUTDOWN");
            } catch (Exception ignored) {
            }
            try {
                if (!proc.waitFor(15, TimeUnit.SECONDS)) {
                    proc.destroyForcibly();
                }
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
            } catch (IOException ignored) {
            }
        }
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }

    private static final class WorkerClient {
        private final String label;
        private final Process process;
        private final BufferedWriter stdin;
        private final BufferedReader stdout;
        private final List<String> capturedLogs = java.util.Collections.synchronizedList(new ArrayList<>());

        private WorkerClient(String label, Process process) {
            this.label = label;
            this.process = process;
            this.stdin = new BufferedWriter(new OutputStreamWriter(process.getOutputStream(), StandardCharsets.UTF_8));
            this.stdout = new BufferedReader(new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8));
        }

        static WorkerClient spawn(
            String label,
            Path cpArgFile,
            String portfolioUuid,
            String username,
            boolean redisEnabled,
            String redisHost,
            int redisPort
        ) throws IOException {
            String javaExe = Path.of(System.getProperty("java.home"), "bin", "java.exe").toString();
            if (!Files.exists(Path.of(javaExe))) {
                javaExe = Path.of(System.getProperty("java.home"), "bin", "java").toString();
            }
            ProcessBuilder pb = new ProcessBuilder(
                javaExe,
                "-Xmx512m",
                "@" + cpArgFile.toAbsolutePath(),
                PaperAdvisoryLockWorkerProcess.class.getName(),
                "--jdbcUrl=" + runtimeJdbcUrl(),
                "--dbUser=algoforge_runtime",
                "--dbPass=" + disposableRuntimePassword,
                "--jwtSecret=" + ephemeralJwtSecret,
                "--portfolioUuid=" + portfolioUuid,
                "--username=" + username,
                "--redisEnabled=" + redisEnabled,
                "--redisHost=" + redisHost,
                "--redisPort=" + redisPort
            );
            pb.redirectErrorStream(true);
            return new WorkerClient(label, pb.start());
        }

        String[] awaitReady() throws Exception {
            return readUntilPrefix("READY|", 90_000L);
        }

        String[] command(String cmd, String expectedPrefix) throws Exception {
            stdin.write(cmd);
            stdin.newLine();
            stdin.flush();
            return readUntilPrefix(expectedPrefix, 30_000L);
        }

        boolean hasLogContaining(String needle) {
            synchronized (capturedLogs) {
                return capturedLogs.stream().anyMatch(line -> line.contains(needle));
            }
        }

        void awaitExit() throws InterruptedException {
            assertTrue(process.waitFor(20, TimeUnit.SECONDS), label + " did not exit cleanly");
            assertEquals(0, process.exitValue(), label + " non-zero exit code");
        }

        void destroy() {
            if (process.isAlive()) {
                process.destroyForcibly();
            }
        }

        private String[] readUntilPrefix(String prefix, long timeoutMs) throws Exception {
            List<String> recentLogs = new ArrayList<>();
            CompletableFuture<String[]> future = CompletableFuture.supplyAsync(() -> {
                try {
                    String line;
                    while ((line = stdout.readLine()) != null) {
                        capturedLogs.add(line);
                        if (line.startsWith(prefix)) {
                            return line.split("\\|", -1);
                        }
                        if (!prefix.startsWith("ERR|") && line.startsWith("ERR|EXCEPTION|")) {
                            throw new IllegalStateException(label + " worker command error: " + line);
                        }
                        if (recentLogs.size() > 80) {
                            recentLogs.remove(0);
                        }
                        recentLogs.add(line);
                    }
                    throw new IllegalStateException(label + " stdout EOF before " + prefix + ". Logs:\n" + String.join("\n", recentLogs));
                } catch (IOException ex) {
                    throw new RuntimeException(ex);
                }
            });
            try {
                return future.get(timeoutMs, TimeUnit.MILLISECONDS);
            } catch (Exception ex) {
                throw new AssertionError(label + " failed waiting for " + prefix + ". Recent logs:\n" + String.join("\n", recentLogs), ex);
            }
        }
    }

    private static final class LoopbackRespMockServer implements AutoCloseable {
        private final ServerSocket server;
        private volatile boolean closed;

        LoopbackRespMockServer() throws IOException {
            this.server = new ServerSocket(0, 16, InetAddress.getLoopbackAddress());
            Thread t = new Thread(this::serveLoop, "loopback-resp-mock");
            t.setDaemon(true);
            t.start();
        }

        int getPort() {
            return server.getLocalPort();
        }

        private void serveLoop() {
            while (!closed) {
                try (Socket client = server.accept()) {
                    BufferedInputStream in = new BufferedInputStream(client.getInputStream());
                    byte[] buf = new byte[512];
                    int read = in.read(buf);
                    if (read > 0) {
                        String payload = new String(buf, 0, read, StandardCharsets.US_ASCII);
                        OutputStream out = client.getOutputStream();
                        if (payload.contains("PING")) {
                            out.write("+PONG\r\n".getBytes(StandardCharsets.US_ASCII));
                        } else {
                            out.write("+OK\r\n".getBytes(StandardCharsets.US_ASCII));
                        }
                        out.flush();
                    }
                } catch (IOException ignored) {
                    if (closed) {
                        return;
                    }
                }
            }
        }

        @Override
        public void close() {
            closed = true;
            try {
                server.close();
            } catch (IOException ignored) {
            }
        }
    }
}
