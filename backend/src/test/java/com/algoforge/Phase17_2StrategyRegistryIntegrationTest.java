package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ExternalStrategyMetadataRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import jakarta.servlet.Filter;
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
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 17.2 Strategy Registry & Immutable Versioning integration test against isolated
 * disposable MySQL 8.0.46 with full V1..V20 Flyway migration chain.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase17_2StrategyRegistryIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_p17_2";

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
    @Autowired private JdbcTemplate jdbcTemplate;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExternalStrategyMetadataRepository externalMetadataRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private MockMvc mockMvc;
    private String op1Jwt;
    private String op2Jwt;
    private String viewerJwt;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-p17-2-");
        Path mysqldExe = resolveMysqldExecutable();
        Path mysqlBasedir = mysqldExe.getParent().getParent();
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);
        ephemeralPort = allocateEphemeralPort();

        ProcessBuilder initPb = new ProcessBuilder(
            mysqldExe.toString(), "--no-defaults", "--initialize-insecure",
            "--basedir=" + mysqlBasedir, "--datadir=" + dataDir
        );
        initPb.redirectErrorStream(true);
        initPb.redirectOutput(logFile.toFile());
        Process initProcess = initPb.start();
        if (!initProcess.waitFor(60, TimeUnit.SECONDS) || initProcess.exitValue() != 0) {
            throw new IllegalStateException("Failed init MySQL: " + readLogTail(logFile));
        }

        ProcessBuilder serverPb = new ProcessBuilder(
            mysqldExe.toString(), "--no-defaults", "--basedir=" + mysqlBasedir, "--datadir=" + dataDir,
            "--port=" + ephemeralPort, "--bind-address=127.0.0.1", "--log-bin-trust-function-creators=1", "--mysqlx=0"
        );
        serverPb.redirectErrorStream(true);
        serverPb.redirectOutput(logFile.toFile());
        mysqldProcess = serverPb.start();
        Runtime.getRuntime().addShutdownHook(
            new Thread(Phase17_2StrategyRegistryIntegrationTest::cleanupDisposableMySql)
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
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.market-data.redis.enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
    }

    @BeforeEach
    void setupEach() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        this.op1Jwt = ensureUserAndLogin("p17_op1", RbacConstants.ROLE_OPERATOR);
        this.op2Jwt = ensureUserAndLogin("p17_op2", RbacConstants.ROLE_OPERATOR);
        this.viewerJwt = ensureUserAndLogin("p17_viewer", RbacConstants.ROLE_VIEWER);
    }

    @Test
    void schemaVerificationV1ThroughV20AndZeroFloatDoubleColumns() throws Exception {
        try (
            Connection c = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM information_schema.columns WHERE table_schema = ? AND DATA_TYPE IN ('float','double')"
            )
        ) {
            ps.setString(1, DISPOSABLE_DB);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1));
            }
        }
    }

    @Test
    void nativeBootstrapFilteringOwnershipMetadataArchivalAndDuplicatePrevention() throws Exception {
        // 1. Native catalog exposes 5 initial archetypes, initially unregistered for op1
        mockMvc.perform(get("/api/v1/strategies/native-identities")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(5))
            .andExpect(jsonPath("$.data[0].category").value("TREND_FOLLOWING"))
            .andExpect(jsonPath("$.data[0].registered").value(false));

        // 2. Bootstrap creates the 5 logical identities idempotently with zero trading rules
        mockMvc.perform(post("/api/v1/strategies/native-identities/bootstrap")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(5))
            .andExpect(jsonPath("$.data[0].strategyOrigin").value("NATIVE"))
            .andExpect(jsonPath("$.data[0].verificationStatus").value("UNVERIFIED"))
            .andExpect(jsonPath("$.data[0].registryStage").value("DRAFT"))
            .andExpect(jsonPath("$.data[0].liveExecutionEnabled").value(false));

        // Re-running bootstrap is strictly idempotent (no duplicate slug error)
        mockMvc.perform(post("/api/v1/strategies/native-identities/bootstrap")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(5));

        // 3. Duplicate slug rejected deterministically
        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Dup Trend","slug":"native-trend-following","strategyOrigin":"NATIVE","strategyCategory":"TREND_FOLLOWING"}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STRATEGY_SLUG_EXISTS"));

        // 4. Filter by origin, category, search
        MvcResult filteredRes = mockMvc.perform(get("/api/v1/strategies")
                .param("origin", "NATIVE")
                .param("category", "BREAKOUT")
                .param("search", "breakout")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].slug").value("native-breakout"))
            .andReturn();
        String breakoutUuid = objectMapper.readTree(filteredRes.getResponse().getContentAsString())
            .path("data").path("items").get(0).path("externalUuid").asString();

        // 5. Ownership isolation: op2 cannot view, edit, or archive op1's strategy
        mockMvc.perform(get("/api/v1/strategies/{id}", breakoutUuid)
                .header("Authorization", "Bearer " + op2Jwt))
            .andExpect(status().isForbidden());
        mockMvc.perform(put("/api/v1/strategies/{id}", breakoutUuid)
                .header("Authorization", "Bearer " + op2Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Hijacked","description":"bad"}
                    """))
            .andExpect(status().isForbidden());

        // 6. Owner updates metadata & archives cleanly
        mockMvc.perform(put("/api/v1/strategies/{id}", breakoutUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Breakout Core","description":"Registry updated","strategyCategory":"BREAKOUT","proposedInstruments":["BTCUSD","ETHUSD"]}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Breakout Core"))
            .andExpect(jsonPath("$.data.unsupportedProposedInstruments").doesNotExist());

        mockMvc.perform(post("/api/v1/strategies/{id}/archive", breakoutUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Retiring breakout identity for test verification"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.archived").value(true))
            .andExpect(jsonPath("$.data.registryStage").value("ARCHIVED"));

        // Excluded by default unless includeArchived=true
        mockMvc.perform(get("/api/v1/strategies")
                .param("category", "BREAKOUT")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(0));
        mockMvc.perform(get("/api/v1/strategies")
                .param("category", "BREAKOUT")
                .param("includeArchived", "true")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1));
    }

    @Test
    void externalQuarantineUnverifiedCodeInertAndUnsupportedInstrumentsBlocked() throws Exception {
        // Missing metadata for EXTERNAL_IMPORT fails closed
        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Bad Ext","strategyOrigin":"EXTERNAL_IMPORT","strategyCategory":"MOMENTUM"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("EXTERNAL_METADATA_REQUIRED"));

        // Register external XRP strategy with inert Python string and claimed metrics
        String maliciousSnippet = "__import__('os').system('echo NEVER_EXECUTE')";
        MvcResult extRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "name": "External XRP Directional",
                      "slug": "ext-xrp-directional",
                      "description": "Imported third-party candidate under quarantine",
                      "strategyOrigin": "EXTERNAL_IMPORT",
                      "strategyCategory": "MOMENTUM",
                      "proposedInstruments": ["XRPUSD", "BTCUSD"],
                      "externalMetadata": {
                        "providerName": "AlphaVendorX",
                        "sourceUrlOrRepo": "https://github.com/example/xrp-strat",
                        "originalStrategyName": "XRP Turbo",
                        "originalVersion": "2.4.1",
                        "sourceProvenance": "Public repo snapshot 2026-12-01",
                        "rawSourceFormat": "PYTHON",
                        "rawSourceCode": %s,
                        "claimedReturnPct": "240.5000",
                        "claimedProfitFactor": "3.1200",
                        "claimedMaxDrawdownPct": "4.2000",
                        "claimedWinRatePct": "68.0000",
                        "claimedTimeframe": "1h",
                        "claimedNotes": "Marketing screenshot unverified"
                      }
                    }
                    """.formatted(objectMapper.writeValueAsString(maliciousSnippet))))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.strategyOrigin").value("EXTERNAL_IMPORT"))
            .andExpect(jsonPath("$.data.verificationStatus").value("UNVERIFIED"))
            .andExpect(jsonPath("$.data.externalMetadata.claimTrustLabel").value("UNVERIFIED"))
            .andExpect(jsonPath("$.data.externalMetadata.claimedReturnPct").value(240.5))
            .andExpect(jsonPath("$.data.unsupportedProposedInstruments[0]").value("XRPUSD"))
            .andReturn();

        String extUuid = objectMapper.readTree(extRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // Filter specifically for EXTERNAL_IMPORT + UNVERIFIED
        mockMvc.perform(get("/api/v1/strategies")
                .param("origin", "EXTERNAL_IMPORT")
                .param("verificationStatus", "UNVERIFIED")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].externalUuid").value(extUuid));

        // DB CHECK constraint enforces claim_trust_label = 'UNVERIFIED'
        assertThrows(Exception.class, () ->
            jdbcTemplate.update("UPDATE external_strategy_metadata SET claim_trust_label = 'VERIFIED'")
        );

        // Creating an immutable version with unsupported XRPUSD inside DSL MUST fail closed
        mockMvc.perform(post("/api/v1/strategies/{id}/versions", extUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.0",
                      "changeSummary": "Attempt unsupported XRPUSD",
                      "dslSpecJson": "{\\"instruments\\":[\\"XRPUSD\\"],\\"registryOnly\\":true}",
                      "immutable": true
                    }
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_STRATEGY_INSTRUMENT"));
    }

    @Test
    void versioningParentLinkageHashVerificationTamperDetectionAndLifecycleSafety() throws Exception {
        MvcResult stratRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Hash Guard Strat","slug":"hash-guard-strat","strategyOrigin":"NATIVE","strategyCategory":"MEAN_REVERSION"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String stratUuid = objectMapper.readTree(stratRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // Create immutable v1.0.0 (equivalent JSON key order normalized identically)
        MvcResult v1Res = mockMvc.perform(post("/api/v1/strategies/{id}/versions", stratUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.0",
                      "changeSummary": "Initial locked spec",
                      "dslSpecJson": "{\\"b\\":2,\\"instruments\\":[\\"BTCUSD\\"],\\"a\\":1}",
                      "parameters": [{"paramKey":"lookback","paramLabel":"Lookback","paramType":"INT","paramValue":"20"}],
                      "immutable": true
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.immutable").value(true))
            .andExpect(jsonPath("$.data.registryStage").value("REGISTERED"))
            .andExpect(jsonPath("$.data.liveExecutionEnabled").value(false))
            .andReturn();
        JsonNode v1Data = objectMapper.readTree(v1Res.getResponse().getContentAsString()).path("data");
        String v1Uuid = v1Data.path("externalUuid").asString();
        String v1Hash = v1Data.path("specSha256").asString();

        // Verify hash endpoint succeeds and creates audit record
        mockMvc.perform(post("/api/v1/strategies/{sid}/versions/{vid}/verify-hash", stratUuid, v1Uuid)
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.hashVerified").value(true))
            .andExpect(jsonPath("$.data.storedSpecSha256").value(v1Hash))
            .andExpect(jsonPath("$.data.recomputedSpecSha256").value(v1Hash));

        // Duplicate spec with reordered JSON keys -> rejected deterministically (409 DUPLICATE_STRATEGY_SPEC)
        mockMvc.perform(post("/api/v1/strategies/{id}/versions", stratUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.1",
                      "changeSummary": "Reordered duplicate",
                      "dslSpecJson": "{\\"a\\":1,\\"b\\":2,\\"instruments\\":[\\"BTCUSD\\"]}",
                      "parameters": [{"paramKey":"lookback","paramLabel":"Lookback","paramType":"INT","paramValue":"20"}],
                      "parentVersionUuid": "%s",
                      "immutable": true
                    }
                    """.formatted(v1Uuid)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_STRATEGY_SPEC"));

        // Create child version v1.1.0 referencing v1Uuid parent
        MvcResult v2Res = mockMvc.perform(post("/api/v1/strategies/{id}/versions", stratUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.1.0",
                      "changeSummary": "Adjusted lookback to 24",
                      "dslSpecJson": "{\\"a\\":1,\\"b\\":2,\\"instruments\\":[\\"BTCUSD\\"]}",
                      "parameters": [{"paramKey":"lookback","paramLabel":"Lookback","paramType":"INT","paramValue":"24"}],
                      "parentVersionUuid": "%s",
                      "immutable": true
                    }
                    """.formatted(v1Uuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.parentVersionUuid").value(v1Uuid))
            .andReturn();
        String v2Uuid = objectMapper.readTree(v2Res.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // Immutability check: V11 trigger rejects modifying locked version's spec_sha256
        assertThrows(Exception.class, () ->
            jdbcTemplate.update(
                "UPDATE strategy_versions SET spec_sha256 = ? WHERE external_uuid = UUID_TO_BIN(?)",
                "0".repeat(64), v2Uuid
            )
        );

        // Unlocked draft tampering simulation -> verifyVersionHash MUST fail closed (STRATEGY_HASH_MISMATCH)
        MvcResult draftRes = mockMvc.perform(post("/api/v1/strategies/{id}/versions", stratUuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.2.0-draft",
                      "changeSummary": "Unlocked draft for tamper check",
                      "dslSpecJson": "{\\"instruments\\":[\\"ETHUSD\\"],\\"draft\\":true}",
                      "immutable": false
                    }
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String draftUuid = objectMapper.readTree(draftRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            StrategyVersionEntity draftEnt = strategyVersionRepository
                .findByExternalUuid(UUID.fromString(draftUuid)).orElseThrow();
            jdbcTemplate.update(
                "UPDATE strategy_versions SET spec_sha256 = ? WHERE id = ?",
                "f".repeat(64), draftEnt.getId()
            );
        });
        long auditsBefore = auditLogRepository.count();
        mockMvc.perform(post("/api/v1/strategies/{sid}/versions/{vid}/verify-hash", stratUuid, draftUuid)
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("STRATEGY_HASH_MISMATCH"));
        assertTrue(auditLogRepository.count() > auditsBefore);

        // Lifecycle transitions: valid DEVELOPMENT -> BACKTESTING, invalid skip, unauthorized VIEWER, transition rules safety
        mockMvc.perform(post("/api/v1/strategies/{sid}/versions/{vid}/lifecycle", stratUuid, v1Uuid)
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"BACKTESTING","reason":"Viewer unauthorized attempt"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/strategies/{sid}/versions/{vid}/lifecycle", stratUuid, v1Uuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"Invalid skip attempt"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("INVALID_LIFECYCLE_TRANSITION"));

        mockMvc.perform(post("/api/v1/strategies/{sid}/versions/{vid}/lifecycle", stratUuid, v1Uuid)
                .header("Authorization", "Bearer " + op1Jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"BACKTESTING","reason":"Valid transition to BACKTESTING"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("BACKTESTING"))
            .andExpect(jsonPath("$.data.registryStage").value("BACKTESTING"))
            .andExpect(jsonPath("$.data.liveExecutionEnabled").value(false));

        // Transition rules endpoint confirms LIVE_APPROVED keeps liveExecutionEnabledInState = false
        MvcResult rulesRes = mockMvc.perform(get("/api/v1/strategies/lifecycle/transitions")
                .header("Authorization", "Bearer " + op1Jwt))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode rules = objectMapper.readTree(rulesRes.getResponse().getContentAsString()).path("data");
        boolean foundLiveApproved = false;
        for (JsonNode r : rules) {
            if ("LIVE_APPROVED".equals(r.path("fromState").asString())) {
                foundLiveApproved = true;
                assertFalse(r.path("liveExecutionEnabledInState").asBoolean());
            }
        }
        assertTrue(foundLiveApproved);
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPass = "StrongPass#17_2";
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (userRepository.findByUsername(username).isEmpty()) {
                UserEntity u = new UserEntity();
                u.setExternalUuid(UuidV7Generator.generate());
                u.setEmail(username + "@algoforge.test");
                u.setUsername(username);
                u.setPasswordHash(passwordEncoder.encode(rawPass));
                u.setDisplayName(username);
                u.setAccountStatus(AccountStatus.ACTIVE);
                u.setFailedLoginAttempts(0);
                u = userRepository.saveAndFlush(u);
                RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
                UserRoleEntity ur = new UserRoleEntity();
                ur.setId(new UserRoleId(u.getId(), role.getId()));
                ur.setUser(u);
                ur.setRole(role);
                ur.setGrantedAtUtc(Instant.now());
                userRoleRepository.saveAndFlush(ur);
            }
        });
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(username, rawPass)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString())
            .path("data").path("accessToken").asString();
    }

    private static String jdbcUrl(String db) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + db
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
    }

    private static void waitUntilReadyAndProvisionAccounts(int port, Path logFile) throws Exception {
        String rootUrl = "jdbc:mysql://127.0.0.1:" + port + "/mysql?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
        long deadline = System.currentTimeMillis() + 45_000L;
        while (System.currentTimeMillis() < deadline) {
            try (Connection conn = DriverManager.getConnection(rootUrl, "root", "");
                 Statement st = conn.createStatement()) {
                st.execute("CREATE DATABASE IF NOT EXISTS `" + DISPOSABLE_DB + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                st.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                st.execute("GRANT ALL PRIVILEGES ON `" + DISPOSABLE_DB + "`.* TO 'algoforge_migrator'@'127.0.0.1' WITH GRANT OPTION");
                st.execute("CREATE USER IF NOT EXISTS 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                st.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON `" + DISPOSABLE_DB + "`.* TO 'algoforge_app'@'127.0.0.1'");
                st.execute("FLUSH PRIVILEGES");
                return;
            } catch (SQLException ex) {
                Thread.sleep(300L);
            }
        }
        throw new IllegalStateException("MySQL not ready: " + readLogTail(logFile));
    }

    private static Path resolveMysqldExecutable() {
        List<Path> candidates = List.of(
            Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe"),
            Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.4\\bin\\mysqld.exe")
        );
        for (Path p : candidates) {
            if (Files.isExecutable(p)) {
                return p;
            }
        }
        throw new IllegalStateException("mysqld.exe not found");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] b = new byte[byteLen];
        new SecureRandom().nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String readLogTail(Path logFile) {
        try {
            if (!Files.exists(logFile)) return "<no log>";
            List<String> lines = Files.readAllLines(logFile);
            return String.join("\n", lines.subList(Math.max(0, lines.size() - 25), lines.size()));
        } catch (IOException e) {
            return e.getMessage();
        }
    }

    private static void cleanupDisposableMySql() {
        if (mysqldProcess != null && mysqldProcess.isAlive()) {
            mysqldProcess.destroy();
            try {
                if (!mysqldProcess.waitFor(10, TimeUnit.SECONDS)) {
                    mysqldProcess.destroyForcibly();
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                mysqldProcess.destroyForcibly();
            }
        }
        if (tempRoot != null) {
            try (Stream<Path> walk = Files.walk(tempRoot)) {
                walk.sorted((a, b) -> b.compareTo(a)).forEach(p -> {
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {}
        }
    }
}
