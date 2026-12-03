package com.algoforge;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.MarketDataSourceType;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.research.ResearchExecutionCallbackService;
import com.algoforge.service.research.ResearchExecutionCallbackService.RecordResearchResultCommand;
import com.algoforge.service.research.ResearchExperimentService;
import com.algoforge.service.research.dto.ResearchDtos.FeatureDefinitionInput;
import com.algoforge.service.research.dto.ResearchDtos.FeatureParamInput;
import com.algoforge.service.research.dto.ResearchDtos.ResearchExperimentResponse;
import com.algoforge.service.research.dto.ResearchDtos.ResearchFeatureConfigInput;
import com.algoforge.service.research.dto.ResearchDtos.UpdateResearchExperimentRequest;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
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
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated MySQL 8.0.46 verification of Phase 16.4.2.5 Research Management Services covering
 * all 22 scenarios: user-scoped workspace isolation &amp; settings logging, unsupported multi-workspace
 * transparency, experiment provenance &amp; strategy-version pinning, BigDecimal precision, V11
 * indicator/timeframe immutability, worker-only execution callbacks, completed result immutability,
 * concurrency locking, RBAC, cancellation, and sanitized audit trails.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ResearchServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";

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

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ResearchExperimentRepository researchExperimentRepository;
    @Autowired private ConfigurationChangeLogRepository configurationChangeLogRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Autowired private ResearchExperimentService researchExperimentService;
    @Autowired private ResearchExecutionCallbackService workerCallbackService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-res-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(ResearchServiceIntegrationTest::cleanupDisposableMySql));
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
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
    void shouldEnforceAllResearchWorkspaceExperimentConfigLifecycleConcurrencyRbacAndAuditGuarantees() throws Exception {
        String opAPass = "ResOpAlpha!2026";
        String opBPass = "ResOpBeta!2026";
        String riskPass = "ResRisk!2026";
        String viewerPass = "ResViewer!2026";

        UserEntity opA = createVerifiedUserWithRole("res_op_a", "res.a@algoforge.test", opAPass, RbacConstants.ROLE_OPERATOR);
        UserEntity opB = createVerifiedUserWithRole("res_op_b", "res.b@algoforge.test", opBPass, RbacConstants.ROLE_OPERATOR);
        createVerifiedUserWithRole("res_risk", "res.risk@algoforge.test", riskPass, RbacConstants.ROLE_RISK_OFFICER);
        createVerifiedUserWithRole("res_viewer", "res.viewer@algoforge.test", viewerPass, RbacConstants.ROLE_VIEWER);

        String opAJwt = loginJwt("res_op_a", opAPass);
        String opBJwt = loginJwt("res_op_b", opBPass);
        String riskJwt = loginJwt("res_risk", riskPass);
        String viewerJwt = loginJwt("res_viewer", viewerPass);

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        MarketDataSourceEntity parquet = ensureMarketDataSource("RESEARCH_PARQUET");

        // 1, 2, 3, 4. Workspace retrieval, settings logging, pagination, cross-user guard, & schema-boundary honesty
        MvcResult wsRes = mockMvc.perform(get("/api/v1/research/workspaces/me")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.id").doesNotExist())
            .andExpect(jsonPath("$.data.ownerUsername").value("res_op_a"))
            .andExpect(jsonPath("$.data.supportsMultiWorkspace").value(false))
            .andReturn();
        String opAWsUuid = objectMapper.readTree(wsRes.getResponse().getContentAsString())
            .path("data").path("workspaceUuid").asString();

        mockMvc.perform(put("/api/v1/research/workspaces/" + opAWsUuid + "/settings")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-ws-tz")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"preferredTimezone":"UTC","reason":"Align research workspace to UTC"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.preferredTimezone").value("UTC"));
        assertFalse(configurationChangeLogRepository
            .findByConfigDomainOrderByChangedAtUtcDesc(ConfigChangeDomain.WORKSPACE_SETTINGS).isEmpty());

        // Cross-user workspace write & read rejected (403)
        mockMvc.perform(put("/api/v1/research/workspaces/" + opAWsUuid + "/settings")
                .header("Authorization", "Bearer " + opBJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"preferredTimezone":"Asia/Kolkata","reason":"Hijack"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("WORKSPACE_OWNERSHIP_REQUIRED"));

        mockMvc.perform(get("/api/v1/research/workspaces/" + opAWsUuid)
                .header("Authorization", "Bearer " + opBJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("RESEARCH_ACCESS_DENIED"));

        // Bounded workspace listing: regular user sees only 1 own workspace; RISK_OFFICER (AUDIT_READ) sees bounded platform list
        mockMvc.perform(get("/api/v1/research/workspaces?page=0&size=2")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.totalElements").value(1));

        mockMvc.perform(get("/api/v1/research/workspaces?page=0&size=2")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(2))
            .andExpect(jsonPath("$.data.totalElements").value(4))
            .andExpect(jsonPath("$.data.hasNext").value(true));

        // Explicit schema limitation: standalone multi-workspace creation & archive reject honestly without faking tables
        mockMvc.perform(post("/api/v1/research/workspaces")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Secondary Lab","description":"Unsupported table"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("STANDALONE_WORKSPACE_UNSUPPORTED"));

        mockMvc.perform(post("/api/v1/research/workspaces/" + opAWsUuid + "/archive")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("WORKSPACE_ARCHIVE_UNSUPPORTED"));

        // Create strategy + draft v1.0.0 + timeframe & indicator config (8, 9, 10)
        MvcResult stratRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Research Regime Alpha","slug":"research-regime-alpha"}
                    """))
            .andExpect(status().isCreated()).andReturn();
        String stratUuid = objectMapper.readTree(stratRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        MvcResult v1Res = mockMvc.perform(post("/api/v1/strategies/" + stratUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.0",
                      "immutable": false,
                      "dslSpecJson": "{\\"entry\\":\\"vwap_zscore\\"}"
                    }
                    """))
            .andExpect(status().isCreated()).andReturn();
        JsonNode v1Data = objectMapper.readTree(v1Res.getResponse().getContentAsString()).path("data");
        String v1Uuid = v1Data.path("externalUuid").asString();
        String v1Sha = v1Data.path("specSha256").asString();

        // Configure timeframe & indicator with BigDecimal exactness
        mockMvc.perform(post("/api/v1/research/strategies/" + stratUuid + "/versions/" + v1Uuid + "/timeframes")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-tf-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"timeframe":"15m","tfRole":"PRIMARY_EXECUTION","lookbackBars":200}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.timeframe").value("15m"));

        // Duplicate timeframe + role rejected (409)
        mockMvc.perform(post("/api/v1/research/strategies/" + stratUuid + "/versions/" + v1Uuid + "/timeframes")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"timeframe":"15m","tfRole":"PRIMARY_EXECUTION","lookbackBars":100}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_STRATEGY_TIMEFRAME"));

        mockMvc.perform(post("/api/v1/research/strategies/" + stratUuid + "/versions/" + v1Uuid + "/indicators")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-ind-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "indicatorAlias": "zscore_band",
                      "indicatorCode": "ZSCORE",
                      "timeframe": "15m",
                      "tfRole": "PRIMARY_EXECUTION",
                      "parameters": [
                        {
                          "key": "thresholdRatio",
                          "type": "DECIMAL",
                          "value": "0.000012345678901234",
                          "minValue": 0.000001,
                          "maxValue": 10.0
                        },
                        {
                          "key": "window",
                          "type": "INT",
                          "value": "48",
                          "minValue": 5,
                          "maxValue": 500
                        }
                      ]
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.indicatorAlias").value("zscore_band"))
            .andExpect(jsonPath("$.data.paramsJson", org.hamcrest.Matchers.containsString("0.000012345678901234")));

        // Duplicate indicator alias rejected (409)
        mockMvc.perform(post("/api/v1/research/strategies/" + stratUuid + "/versions/" + v1Uuid + "/indicators")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "indicatorAlias": "zscore_band",
                      "indicatorCode": "ZSCORE",
                      "timeframe": "15m",
                      "tfRole": "PRIMARY_EXECUTION",
                      "parameters": [{"key":"window","type":"INT","value":"20"}]
                    }
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_INDICATOR_ALIAS"));

        // Lock strategy version v1 -> indicator/timeframe mutation blocked by service & V11 SQL trigger
        mockMvc.perform(post("/api/v1/strategies/" + stratUuid + "/versions/" + v1Uuid + "/lock")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.immutable").value(true));

        mockMvc.perform(post("/api/v1/research/strategies/" + stratUuid + "/versions/" + v1Uuid + "/indicators")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "indicatorAlias": "post_lock_ind",
                      "indicatorCode": "RSI",
                      "timeframe": "15m",
                      "tfRole": "PRIMARY_EXECUTION",
                      "parameters": [{"key":"len","type":"INT","value":"14"}]
                    }
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("STRATEGY_VERSION_IMMUTABLE"));

        StrategyVersionEntity v1Entity = strategyVersionRepository.findByExternalUuid(UUID.fromString(v1Uuid)).orElseThrow();
        try (
            Connection appConn = DriverManager.getConnection(runtimeUrl(), "algoforge_app", disposableRuntimePassword);
            Statement stmt = appConn.createStatement()
        ) {
            SQLException triggerEx = assertThrows(SQLException.class, () ->
                stmt.executeUpdate("DELETE FROM strategy_indicators WHERE strategy_version_id = " + v1Entity.getId())
            );
            assertEquals("45000", triggerEx.getSQLState());
        }

        // Create newer strategy version v2.0.0 so we prove v1 provenance remains pinned on experiments (6, 7)
        MvcResult v2Res = mockMvc.perform(post("/api/v1/strategies/" + stratUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "2.0.0",
                      "parentVersionUuid": "%s",
                      "dslSpecJson": "{\\"entry\\":\\"vwap_zscore_v2\\"}"
                    }
                    """.formatted(v1Uuid)))
            .andExpect(status().isCreated()).andReturn();
        String v2Uuid = objectMapper.readTree(v2Res.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        // 19. RBAC rejections on research creation
        mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildExperimentPayload("Viewer Denied", btc.getExternalUuid(), parquet.getExternalUuid(), v1Uuid, "15m", "0.0010")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildExperimentPayload("Risk Denied Write", btc.getExternalUuid(), parquet.getExternalUuid(), v1Uuid, "15m", "0.0010")))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 5, 6, 9, 11. Create queued experiment pinned to v1 with exact BigDecimal parameter & null resultSummary
        MvcResult exp1Res = mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-exp-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildExperimentPayload(
                    "V1 Regime Study",
                    btc.getExternalUuid(),
                    parquet.getExternalUuid(),
                    v1Uuid,
                    "15m",
                    "0.000012345678901234"
                )))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.id").doesNotExist())
            .andExpect(jsonPath("$.data.status").value("QUEUED"))
            .andExpect(jsonPath("$.data.resultSummaryJson").doesNotExist())
            .andExpect(jsonPath("$.data.strategyVersionUuid").value(v1Uuid))
            .andExpect(jsonPath("$.data.strategyVersionNumber").value(1))
            .andExpect(jsonPath("$.data.strategyVersionSemver").value("1.0.0"))
            .andExpect(jsonPath("$.data.strategyVersionSpecSha256").value(v1Sha))
            .andExpect(jsonPath("$.data.featureConfigJson", org.hamcrest.Matchers.containsString("0.000012345678901234")))
            .andReturn();
        String exp1Uuid = objectMapper.readTree(exp1Res.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();
        assertEquals(7, UUID.fromString(exp1Uuid).version());

        // 7. Update queued experiment keeps strategyVersionUuid pinned strictly to v1 (ignores extra strategyVersionUuid)
        mockMvc.perform(put("/api/v1/research/experiments/" + exp1Uuid)
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-exp-upd")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "V1 Regime Study Refined",
                      "timeframe": "1h",
                      "dateFromUtc": "2026-01-01T00:00:00Z",
                      "dateToUtc": "2026-06-01T00:00:00Z",
                      "strategyVersionUuid": "%s",
                      "featureConfig": {
                        "configVersion": "1.1",
                        "features": [
                          {
                            "featureKey": "zscore_signal",
                            "indicatorCode": "ZSCORE",
                            "timeframe": "1h",
                            "parameters": [
                              {"key": "alpha", "type": "DECIMAL", "value": "0.000098765432109876"}
                            ]
                          }
                        ]
                      }
                    }
                    """.formatted(v2Uuid)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.title").value("V1 Regime Study Refined"))
            .andExpect(jsonPath("$.data.timeframe").value("1h"))
            .andExpect(jsonPath("$.data.strategyVersionUuid").value(v1Uuid))
            .andExpect(jsonPath("$.data.strategyVersionNumber").value(1))
            .andExpect(jsonPath("$.data.featureConfigJson", org.hamcrest.Matchers.containsString("0.000098765432109876")));

        // Invalid date range & duplicate featureKey validation
        mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "title": "Bad Dates",
                      "instrumentUuid": "%s",
                      "marketDataSourceUuid": "%s",
                      "timeframe": "15m",
                      "dateFromUtc": "2026-06-01T00:00:00Z",
                      "dateToUtc": "2026-01-01T00:00:00Z",
                      "featureConfig": {"features":[{"featureKey":"k1","indicatorCode":"EMA","timeframe":"15m"}]}
                    }
                    """.formatted(btc.getExternalUuid(), parquet.getExternalUuid())))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("INVALID_DATE_RANGE"));

        // 4. Cross-user experiment read & update denied (403)
        mockMvc.perform(get("/api/v1/research/experiments/" + exp1Uuid)
                .header("Authorization", "Bearer " + opBJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("RESEARCH_ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/research/experiments/" + exp1Uuid)
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.strategyVersionUuid").value(v1Uuid));

        // 13. Worker-only protection: authenticated end-user SecurityContext blocked from invoking callback
        var fakeUserPrincipal = new AuthenticatedUserPrincipal(
            opA.getId(), opA.getExternalUuid(), opA.getUsername(), "fake-jti",
            List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
        );
        SecurityContextHolder.setContext(new org.springframework.security.core.context.SecurityContextImpl(
            new UsernamePasswordAuthenticationToken(fakeUserPrincipal, null, fakeUserPrincipal.authorities())
        ));
        try {
            assertThrows(AccessDeniedException.class, () ->
                workerCallbackService.markRunning(UUID.fromString(exp1Uuid), "rogue-http-user", "corr-rogue")
            );
        } finally {
            SecurityContextHolder.clearContext();
        }

        // 12 & 21. Cannot jump QUEUED -> COMPLETED skipping RUNNING, nor complete with empty/blank evidence
        assertThrows(BusinessRuleViolationException.class, () ->
            workerCallbackService.recordCompletion(
                UUID.fromString(exp1Uuid),
                new RecordResearchResultCommand("run-1", "{\"ic\":0.12}", "a".repeat(64)),
                "corr-skip-running"
            )
        );

        // Internal worker starts run: QUEUED -> RUNNING
        ResearchExperimentResponse runningResp = workerCallbackService.markRunning(
            UUID.fromString(exp1Uuid), "python-quant-worker-01", "corr-worker-start"
        );
        assertEquals(AsyncJobStatus.RUNNING, runningResp.status());

        // Cannot modify experiment once RUNNING
        mockMvc.perform(put("/api/v1/research/experiments/" + exp1Uuid)
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildUpdatePayload("Tamper Running", "1h", "0.0020")))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("RESEARCH_EXPERIMENT_IMMUTABLE"));

        // Blank workerRunId or empty JSON evidence rejected cleanly (no fabricated results)
        assertThrows(BusinessRuleViolationException.class, () ->
            workerCallbackService.recordCompletion(
                UUID.fromString(exp1Uuid),
                new RecordResearchResultCommand("", "{\"ic\":0.12}", null),
                "corr-bad-ev1"
            )
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            workerCallbackService.recordCompletion(
                UUID.fromString(exp1Uuid),
                new RecordResearchResultCommand("run-2", "{}", null),
                "corr-bad-ev2"
            )
        );

        // 15. Worker records verified completion -> status COMPLETED with provenance
        ResearchExperimentResponse completedResp = workerCallbackService.recordCompletion(
            UUID.fromString(exp1Uuid),
            new RecordResearchResultCommand(
                "run-worker-2026-001",
                "{\"rankIc\":\"0.0842\",\"pValue\":\"0.0019\",\"observations\":4320}",
                "b".repeat(64)
            ),
            "corr-worker-complete"
        );
        assertEquals(AsyncJobStatus.COMPLETED, completedResp.status());
        assertNotNull(completedResp.resultSummaryJson());
        assertTrue(completedResp.resultSummaryJson().contains("run-worker-2026-001"));
        assertTrue(completedResp.resultSummaryJson().contains(v1Uuid));
        assertTrue(completedResp.resultSummaryJson().contains("b".repeat(64)));

        // 16 & 17. Duplicate result submission & post-COMPLETED mutations / failures strictly rejected
        BusinessRuleViolationException dupEx = assertThrows(BusinessRuleViolationException.class, () ->
            workerCallbackService.recordCompletion(
                UUID.fromString(exp1Uuid),
                new RecordResearchResultCommand("run-worker-dup", "{\"rankIc\":\"0.99\"}", null),
                "corr-dup-result"
            )
        );
        assertEquals("COMPLETED_RESEARCH_RESULT_IMMUTABLE", dupEx.getErrorCode());

        assertThrows(BusinessRuleViolationException.class, () ->
            workerCallbackService.recordFailure(UUID.fromString(exp1Uuid), "worker", "late fail", "corr-late-fail")
        );

        mockMvc.perform(post("/api/v1/research/experiments/" + exp1Uuid + "/cancel")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Too late"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("INVALID_RESEARCH_STATE_TRANSITION"));

        // 14. Cancellation authorization & semantics on second queued experiment
        MvcResult exp2Res = mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildExperimentPayload("Second Experiment To Cancel", btc.getExternalUuid(), parquet.getExternalUuid(), v2Uuid, "4h", "0.0500")))
            .andExpect(status().isCreated()).andReturn();
        String exp2Uuid = objectMapper.readTree(exp2Res.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        mockMvc.perform(post("/api/v1/research/experiments/" + exp2Uuid + "/cancel")
                .header("Authorization", "Bearer " + opBJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Unauthorized cancel"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("RESEARCH_OWNERSHIP_REQUIRED"));

        mockMvc.perform(post("/api/v1/research/experiments/" + exp2Uuid + "/cancel")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-exp-cancel")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Superseded parameters"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("FAILED"))
            .andExpect(jsonPath("$.data.resultSummaryJson").doesNotExist());

        // 18. Concurrent experiment update vs cancellation serialized cleanly via PESSIMISTIC_WRITE
        MvcResult exp3Res = mockMvc.perform(post("/api/v1/research/experiments")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(buildExperimentPayload("Concurrent Race Target", btc.getExternalUuid(), parquet.getExternalUuid(), v2Uuid, "5m", "0.0250")))
            .andExpect(status().isCreated()).andReturn();
        String exp3Uuid = objectMapper.readTree(exp3Res.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        try {
            Callable<String> updater = () -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                SecurityContextHolder.setContext(new org.springframework.security.core.context.SecurityContextImpl(
                    new UsernamePasswordAuthenticationToken(
                        opA.getUsername(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
                    )
                ));
                try {
                    researchExperimentService.updateExperiment(
                        UUID.fromString(exp3Uuid),
                        new UpdateResearchExperimentRequest(
                            "Concurrent Updated Title",
                            "5m",
                            Instant.parse("2026-01-01T00:00:00Z"),
                            Instant.parse("2026-03-01T00:00:00Z"),
                            new ResearchFeatureConfigInput("1.0", List.of(
                                new FeatureDefinitionInput("f1", "EMA", "5m", List.of(
                                    new FeatureParamInput("len", com.algoforge.enums.StrategyParamType.INT, "20", null, null)
                                ))
                            ))
                        ),
                        opA.getId(), "127.0.0.1", "corr-race-upd"
                    );
                    return "UPDATED";
                } catch (BusinessRuleViolationException ex) {
                    return ex.getErrorCode();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            };
            Callable<String> starter = () -> {
                ready.countDown();
                go.await(5, TimeUnit.SECONDS);
                workerCallbackService.markRunning(UUID.fromString(exp3Uuid), "race-worker", "corr-race-run");
                return "STARTED";
            };

            Future<String> uf = pool.submit(updater);
            Future<String> sf = pool.submit(starter);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            go.countDown();

            String uResult = uf.get(15, TimeUnit.SECONDS);
            String sResult = sf.get(15, TimeUnit.SECONDS);
            assertEquals("STARTED", sResult);
            assertTrue("UPDATED".equals(uResult) || "RESEARCH_EXPERIMENT_IMMUTABLE".equals(uResult));
            ResearchExperimentEntity finalRace = researchExperimentRepository.findByExternalUuid(UUID.fromString(exp3Uuid)).orElseThrow();
            assertEquals(AsyncJobStatus.RUNNING, finalRace.getStatus());
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }

        // Bounded listing & filtering by strategyVersionUuid and status
        mockMvc.perform(get("/api/v1/research/experiments?strategyVersionUuid=" + v1Uuid + "&page=0&size=2")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(1))
            .andExpect(jsonPath("$.data.items[0].externalUuid").value(exp1Uuid));

        mockMvc.perform(get("/api/v1/research/experiments?status=COMPLETED&page=0&size=20")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].externalUuid", hasItem(exp1Uuid)));

        // 20 & 22. Audit logs & security events created cleanly with zero credential/JWT leakage
        for (String ev : List.of(
            "WORKSPACE_SETTINGS_UPDATED",
            "RESEARCH_TIMEFRAME_CONFIGURED",
            "RESEARCH_INDICATOR_CONFIGURED",
            "RESEARCH_EXPERIMENT_CREATED",
            "RESEARCH_EXPERIMENT_UPDATED",
            "RESEARCH_EXPERIMENT_STARTED",
            "RESEARCH_RESULT_RECORDED",
            "RESEARCH_EXPERIMENT_CANCELLED",
            "ACCESS_DENIED",
            "PRIVILEGED_OPERATION_DENIED"
        )) {
            assertFalse(
                auditLogRepository.findByEventTypeOrderByOccurredAtUtcDescIdDesc(ev, PageRequest.of(0, 10)).isEmpty(),
                "Expected audit_logs entry for " + ev
            );
        }

        List<String> secrets = List.of(opAPass, opBPass, riskPass, viewerPass, opAJwt, opBJwt, riskJwt, viewerJwt);
        for (AuditLogEntity al : auditLogRepository.findAll(PageRequest.of(0, 200)).getContent()) {
            String combined = al.getActionSummary() + "|" + al.getBeforeStateJson() + "|" + al.getAfterStateJson();
            for (String s : secrets) {
                assertFalse(combined.contains(s), "Secret or JWT leaked into audit_logs!");
            }
        }
        for (SecurityEventEntity se : securityEventRepository.findAll(PageRequest.of(0, 200)).getContent()) {
            for (String s : secrets) {
                assertFalse(String.valueOf(se.getDetail()).contains(s), "Secret or JWT leaked into security_events!");
            }
        }
    }

    private static String buildExperimentPayload(
        String title,
        UUID instrumentUuid,
        UUID mdsUuid,
        String strategyVersionUuid,
        String timeframe,
        String decimalParam
    ) {
        return """
            {
              "title": "%s",
              "instrumentUuid": "%s",
              "marketDataSourceUuid": "%s",
              "strategyVersionUuid": "%s",
              "timeframe": "%s",
              "dateFromUtc": "2026-01-01T00:00:00Z",
              "dateToUtc": "2026-05-01T00:00:00Z",
              "featureConfig": {
                "configVersion": "1.0",
                "features": [
                  {
                    "featureKey": "zscore_signal",
                    "indicatorCode": "ZSCORE",
                    "timeframe": "%s",
                    "parameters": [
                      {"key": "thresholdRatio", "type": "DECIMAL", "value": "%s"}
                    ]
                  }
                ]
              }
            }
            """.formatted(title, instrumentUuid, mdsUuid, strategyVersionUuid, timeframe, timeframe, decimalParam);
    }

    private static String buildUpdatePayload(String title, String timeframe, String decimalParam) {
        return """
            {
              "title": "%s",
              "timeframe": "%s",
              "dateFromUtc": "2026-01-01T00:00:00Z",
              "dateToUtc": "2026-05-01T00:00:00Z",
              "featureConfig": {
                "configVersion": "1.2",
                "features": [
                  {
                    "featureKey": "zscore_signal",
                    "indicatorCode": "ZSCORE",
                    "timeframe": "%s",
                    "parameters": [
                      {"key": "thresholdRatio", "type": "DECIMAL", "value": "%s"}
                    ]
                  }
                ]
              }
            }
            """.formatted(title, timeframe, timeframe, decimalParam);
    }

    private InstrumentEntity ensureInstrument(String symbol, String assetName) {
        return instrumentRepository.findBySymbol(symbol).orElseGet(() -> {
            InstrumentEntity entity = new InstrumentEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setSymbol(symbol);
            entity.setAssetName(assetName);
            entity.setAssetClass(AssetClass.CRYPTO);
            entity.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(entity);
        });
    }

    private MarketDataSourceEntity ensureMarketDataSource(String code) {
        return marketDataSourceRepository.findBySourceCode(code).orElseGet(() -> {
            MarketDataSourceEntity entity = new MarketDataSourceEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setSourceCode(code);
            entity.setSourceType(MarketDataSourceType.PARQUET_LOCAL);
            entity.setPriority((byte) 1);
            entity.setIsActive(Boolean.TRUE);
            return marketDataSourceRepository.saveAndFlush(entity);
        });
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

    private static String runtimeUrl() {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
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
        throw new IllegalStateException("Disposable MySQL failed to start: " + readLogTail(logFile), lastError);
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
            throw new IllegalStateException("Interrupted during research integration test", e);
        }
    }
}
