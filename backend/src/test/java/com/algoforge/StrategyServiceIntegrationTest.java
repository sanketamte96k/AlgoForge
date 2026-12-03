package com.algoforge;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.ValidationResultEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.MarketDataSourceType;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.ValidationStage;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.StrategyParameterRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.ValidationResultRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.strategy.StrategyLifecycleService;
import com.algoforge.service.strategy.StrategyVersionService;
import com.algoforge.service.strategy.dto.StrategyDtos.CreateStrategyVersionRequest;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyParameterInput;
import com.algoforge.service.strategy.dto.StrategyDtos.StrategyVersionResponse;
import com.algoforge.service.strategy.dto.StrategyDtos.TransitionLifecycleRequest;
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
import java.util.Set;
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
 * End-to-end isolated MySQL 8.0.46 verification of Phase 16.4.2.4 Strategy Management Services
 * covering all 20 required functional, immutability, BigDecimal precision, lifecycle gating,
 * concurrency, V11 trigger, RBAC, ownership, rollback, and sanitized audit-trail requirements.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StrategyServiceIntegrationTest {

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
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyParameterRepository strategyParameterRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private ValidationResultRepository validationResultRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private StrategyVersionService strategyVersionService;
    @Autowired private StrategyLifecycleService strategyLifecycleService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-strat-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(StrategyServiceIntegrationTest::cleanupDisposableMySql));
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
    void shouldEnforceFullStrategyCrudVersioningParametersLifecycleTriggerRbacOwnershipAndAudit() throws Exception {
        String opAPass = "OpAlpha!2026";
        String opBPass = "OpBeta!2026";
        String adminPass = "AdminStrat!2026";
        String riskPass = "RiskStrat!2026";
        String viewerPass = "ViewerStrat!2026";

        UserEntity opA = createVerifiedUserWithRole("strat_op_a", "op.a@algoforge.test", opAPass, RbacConstants.ROLE_OPERATOR);
        UserEntity opB = createVerifiedUserWithRole("strat_op_b", "op.b@algoforge.test", opBPass, RbacConstants.ROLE_OPERATOR);
        UserEntity admin = createVerifiedUserWithRole("strat_admin", "strat.admin@algoforge.test", adminPass, RbacConstants.ROLE_ADMIN);
        UserEntity riskOfficer = createVerifiedUserWithRole("strat_risk", "strat.risk@algoforge.test", riskPass, RbacConstants.ROLE_RISK_OFFICER);
        UserEntity viewer = createVerifiedUserWithRole("strat_viewer", "strat.viewer@algoforge.test", viewerPass, RbacConstants.ROLE_VIEWER);

        String opAJwt = loginJwt("strat_op_a", opAPass);
        String opBJwt = loginJwt("strat_op_b", opBPass);
        String adminJwt = loginJwt("strat_admin", adminPass);
        String riskJwt = loginJwt("strat_risk", riskPass);
        String viewerJwt = loginJwt("strat_viewer", viewerPass);

        // 17. Unauthenticated & RBAC rejections on strategy endpoints
        mockMvc.perform(get("/api/v1/strategies"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.code").value("AUTHENTICATION_REQUIRED"));

        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Viewer Forbidden","slug":"viewer-forbidden"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Admin Cannot Author","slug":"admin-no-write"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // 1. Strategy creation (UUIDv7, no numeric DB ID exposed)
        MvcResult createRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-strat-create-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Momentum Breakout Alpha","slug":"momentum-breakout","description":"Initial description"}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.id").doesNotExist())
            .andExpect(jsonPath("$.data.slug").value("momentum-breakout"))
            .andExpect(jsonPath("$.data.archived").value(false))
            .andReturn();
        String strategyUuid = objectMapper.readTree(createRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();
        assertEquals(7, UUID.fromString(strategyUuid).version());

        // 2. Duplicate strategy slug rejection for same owner (409), allowed for distinct owner
        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Duplicate Momentum","slug":"momentum-breakout"}
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("STRATEGY_SLUG_EXISTS"));

        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opBJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Beta Momentum","slug":"momentum-breakout"}
                    """))
            .andExpect(status().isCreated());

        // Extra strategies for bounded pagination check
        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Mean Reversion Beta","slug":"mean-reversion-beta"}
                    """))
            .andExpect(status().isCreated());
        mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Vol Harvest Gamma","slug":"vol-harvest-gamma"}
                    """))
            .andExpect(status().isCreated());

        // 3 & 4. Retrieval by external UUID & bounded pagination (page=0&size=2 + oversized clamp)
        mockMvc.perform(get("/api/v1/strategies/" + strategyUuid)
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.externalUuid").value(strategyUuid))
            .andExpect(jsonPath("$.data.ownerUsername").value("strat_op_a"));

        mockMvc.perform(get("/api/v1/strategies?page=0&size=2")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items.length()").value(2))
            .andExpect(jsonPath("$.data.size").value(2))
            .andExpect(jsonPath("$.data.totalElements").value(3))
            .andExpect(jsonPath("$.data.hasNext").value(true));

        mockMvc.perform(get("/api/v1/strategies?page=0&size=500")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.size").value(100));

        // 18. Ownership enforcement across different OPERATOR accounts (403)
        mockMvc.perform(get("/api/v1/strategies/" + strategyUuid)
                .header("Authorization", "Bearer " + opBJwt))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("STRATEGY_OWNERSHIP_REQUIRED"));

        mockMvc.perform(put("/api/v1/strategies/" + strategyUuid)
                .header("Authorization", "Bearer " + opBJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Hijack","description":"Nope"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("STRATEGY_OWNERSHIP_REQUIRED"));

        // 5. Metadata update on owned strategy
        mockMvc.perform(put("/api/v1/strategies/" + strategyUuid)
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-strat-meta-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Momentum Breakout Alpha vNext","description":"Updated metadata description"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.name").value("Momentum Breakout Alpha vNext"))
            .andExpect(jsonPath("$.data.description").value("Updated metadata description"));

        // 6 & 9. Create immutable version 1.0.0 with exact BigDecimal precision & deterministic parameter ordering
        MvcResult v1Res = mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-ver-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.0",
                      "changeSummary": "Initial immutable baseline",
                      "dslSpecJson": "{\\"timeframe\\":\\"15m\\",\\"entry\\":\\"ema_cross\\"}",
                      "parameters": [
                        {
                          "paramKey": "riskPerTradePct",
                          "paramLabel": "Risk Per Trade",
                          "paramType": "DECIMAL",
                          "paramValue": "0.000012345678901234",
                          "minValue": 0.000001,
                          "maxValue": 0.05
                        },
                        {
                          "paramKey": "fastEma",
                          "paramLabel": "Fast EMA Period",
                          "paramType": "INT",
                          "paramValue": "12",
                          "minValue": 2,
                          "maxValue": 100
                        }
                      ]
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.versionNumber").value(1))
            .andExpect(jsonPath("$.data.versionSemver").value("1.0.0"))
            .andExpect(jsonPath("$.data.immutable").value(true))
            .andExpect(jsonPath("$.data.lifecycleState").value("DEVELOPMENT"))
            .andExpect(jsonPath("$.data.parameters[0].paramKey").value("fastEma"))
            .andExpect(jsonPath("$.data.parameters[1].paramKey").value("riskPerTradePct"))
            .andExpect(jsonPath("$.data.parameters[1].paramValue").value("0.000012345678901234"))
            .andReturn();
        JsonNode v1Json = objectMapper.readTree(v1Res.getResponse().getContentAsString()).path("data");
        String v1Uuid = v1Json.path("externalUuid").asString();
        String v1Sha = v1Json.path("specSha256").asString();

        // Identical spec + parameters on same strategy rejected with 409 DUPLICATE_STRATEGY_SPEC
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.1",
                      "dslSpecJson": "{\\"entry\\":\\"ema_cross\\",\\"timeframe\\":\\"15m\\"}",
                      "parameters": [
                        {"paramKey":"fastEma","paramLabel":"Fast EMA","paramType":"INT","paramValue":"12"},
                        {"paramKey":"riskPerTradePct","paramLabel":"Risk","paramType":"DECIMAL","paramValue":"0.000012345678901234"}
                      ]
                    }
                    """))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_STRATEGY_SPEC"));

        // 8. Parameter & immutable update validations
        mockMvc.perform(put("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/parameters")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"parameters":[{"paramKey":"fastEma","paramLabel":"Fast EMA","paramType":"INT","paramValue":"21"}]}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("STRATEGY_VERSION_IMMUTABLE"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "dslSpecJson": "{\\"entry\\":\\"rsi\\"}",
                      "parameters": [{"paramKey":"bad","paramLabel":"Bad","paramType":"FLOAT","paramValue":"1.5"}]
                    }
                    """))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "dslSpecJson": "{\\"entry\\":\\"rsi\\"}",
                      "parameters": [{"paramKey":"fastEma","paramLabel":"Fast EMA","paramType":"INT","paramValue":"200","minValue":2,"maxValue":50}]
                    }
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("PARAMETER_OUT_OF_RANGE"));

        // Draft (immutable=false) allows parameter update until explicitly locked via POST /lock
        MvcResult draftRes = mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "2.0.0",
                      "parentVersionUuid": "%s",
                      "immutable": false,
                      "changeSummary": "Mutable development fork",
                      "dslSpecJson": "{\\"timeframe\\":\\"1h\\",\\"entry\\":\\"ema_cross_v2\\"}",
                      "parameters": [
                        {"paramKey":"fastEma","paramLabel":"Fast EMA","paramType":"INT","paramValue":"9"},
                        {"paramKey":"trailFactor","paramLabel":"Trail Factor","paramType":"DECIMAL","paramValue":"1.2500"}
                      ]
                    }
                    """.formatted(v1Uuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.versionNumber").value(2))
            .andExpect(jsonPath("$.data.parentVersionUuid").value(v1Uuid))
            .andExpect(jsonPath("$.data.immutable").value(false))
            .andReturn();
        String v2Uuid = objectMapper.readTree(draftRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();

        mockMvc.perform(put("/api/v1/strategies/" + strategyUuid + "/versions/" + v2Uuid + "/parameters")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "parameters": [
                        {"paramKey":"fastEma","paramLabel":"Fast EMA","paramType":"INT","paramValue":"14"},
                        {"paramKey":"trailFactor","paramLabel":"Trail Factor","paramType":"DECIMAL","paramValue":"1.5000"}
                      ]
                    }
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.parameters[0].paramValue").value("14"))
            .andExpect(jsonPath("$.data.parameters[1].paramValue").value("1.5000"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v2Uuid + "/lock")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.immutable").value(true));

        // 7. Previous version v1 remains completely preserved & unchanged
        mockMvc.perform(get("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid)
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.specSha256").value(v1Sha))
            .andExpect(jsonPath("$.data.parameters[0].paramValue").value("12"))
            .andExpect(jsonPath("$.data.parameters[1].paramValue").value("0.000012345678901234"));

        // 16. Transaction rollback on partial failure: invalid 2nd parameter rolls back version + 1st parameter
        long versionsBeforeRollback = strategyVersionRepository.count();
        long paramsBeforeRollback = strategyParameterRepository.count();
        runWithAuthorities(opA, Set.of(RbacConstants.PERM_STRATEGY_WRITE), () ->
            assertThrows(BusinessRuleViolationException.class, () ->
                strategyVersionService.createVersion(
                    UUID.fromString(strategyUuid),
                    new CreateStrategyVersionRequest(
                        "2.9.0",
                        "Should rollback completely",
                        "{\"entry\":\"rollback_test\"}",
                        null,
                        List.of(
                            new StrategyParameterInput("validFirst", "Valid First", StrategyParamType.INT, "10", null, null),
                            new StrategyParameterInput("invalidSecond", "Invalid Second", StrategyParamType.DECIMAL, "not-a-decimal", null, null)
                        ),
                        true
                    ),
                    opA.getId(),
                    "127.0.0.1",
                    "corr-rollback-check"
                )
            )
        );
        assertEquals(versionsBeforeRollback, strategyVersionRepository.count());
        assertEquals(paramsBeforeRollback, strategyParameterRepository.count());

        // 15. Direct SQL tampering on immutable v1 blocked by V11 database triggers via CRUD-only algoforge_app
        StrategyVersionEntity v1Entity = strategyVersionRepository.findByExternalUuid(UUID.fromString(v1Uuid)).orElseThrow();
        try (
            Connection appConn = DriverManager.getConnection(runtimeUrl(), "algoforge_app", disposableRuntimePassword);
            Statement stmt = appConn.createStatement()
        ) {
            SQLException verTriggerEx = assertThrows(SQLException.class, () ->
                stmt.executeUpdate("UPDATE strategy_versions SET spec_sha256 = '" + "f".repeat(64)
                    + "' WHERE id = " + v1Entity.getId())
            );
            assertEquals("45000", verTriggerEx.getSQLState());

            SQLException paramTriggerEx = assertThrows(SQLException.class, () ->
                stmt.executeUpdate("UPDATE strategy_parameters SET param_value = '999' WHERE strategy_version_id = "
                    + v1Entity.getId())
            );
            assertEquals("45000", paramTriggerEx.getSQLState());
        }

        // 10, 11, 12. Full lifecycle workflow, validation gates, anti-self-approval, & non-automatic live gate
        // Cannot skip from DEVELOPMENT straight to PAPER_TRADING or LIVE_ACTIVE
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"Attempt skip"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("INVALID_LIFECYCLE_TRANSITION"));

        // DEVELOPMENT -> BACKTESTING
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-lc-bt")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"BACKTESTING","reason":"Ready for historical backtesting"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("BACKTESTING"));

        // BACKTESTING -> VALIDATION blocked without COMPLETED backtest run
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"VALIDATION","reason":"No backtest yet"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("BACKTEST_REQUIRED_FOR_VALIDATION"));

        BacktestRunEntity completedBt = seedCompletedBacktest(v1Entity, opA);

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-lc-val")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"VALIDATION","reason":"Backtest completed"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("VALIDATION"));

        // VALIDATION -> PAPER_TRADING blocked without PASS validation run
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"No validation PASS"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("VALIDATION_PASS_REQUIRED"));

        ValidationRunEntity passValidation = seedPassingValidation(v1Entity, completedBt, opA);

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-lc-paper")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"Quant gate passed"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("PAPER_TRADING"));

        // RISK_OFFICER can pause via KILL_SWITCH_TRIGGER, owner resumes to PAPER_TRADING
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAUSED","reason":"Risk review pause"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("PAUSED"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"Cleared to resume paper"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("PAPER_TRADING"));

        // PAPER_TRADING -> MANUAL_APPROVAL_PENDING gated by eligible validation result
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"MANUAL_APPROVAL_PENDING","reason":"Missing qualification result"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("LIVE_REVIEW_ELIGIBILITY_REQUIRED"));

        seedEligibleValidationResult(v1Entity, passValidation);

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-lc-pending")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"MANUAL_APPROVAL_PENDING","reason":"Eligible for independent manual live review"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("MANUAL_APPROVAL_PENDING"));

        // OPERATOR & RISK_OFFICER denied LIVE_APPROVE (403 ACCESS_DENIED)
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/approve-live")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"justification":"Operator self approve attempt","twoFactorVerified":true}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/approve-live")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"justification":"Risk officer lacks LIVE_APPROVE","twoFactorVerified":true}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Even if an author holds LIVE_APPROVE at service level, self-approval is blocked (403 SELF_APPROVAL_FORBIDDEN)
        runWithAuthorities(opA, Set.of(RbacConstants.PERM_LIVE_APPROVE), () ->
            assertThrows(com.algoforge.common.exception.UnauthorizedOperationException.class, () ->
                strategyLifecycleService.transitionLifecycle(
                    UUID.fromString(strategyUuid),
                    UUID.fromString(v1Uuid),
                    new TransitionLifecycleRequest(StrategyLifecycleState.LIVE_APPROVED, "Self-approval attempt", true),
                    opA.getId(),
                    List.of(new SimpleGrantedAuthority(RbacConstants.PERM_LIVE_APPROVE)),
                    "127.0.0.1",
                    "corr-self-approve"
                )
            )
        );

        // ADMIN with LIVE_APPROVE cannot approve without 2FA
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/approve-live")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"justification":"Missing two factor verification","twoFactorVerified":false}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("TWO_FACTOR_APPROVAL_REQUIRED"));

        // Independent ADMIN approves with 2FA -> LIVE_APPROVED
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/approve-live")
                .header("Authorization", "Bearer " + adminJwt)
                .header("X-Correlation-Id", "corr-live-approve")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"justification":"Independent two-person signoff complete","twoFactorVerified":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("LIVE_APPROVED"));

        // Live deployment cannot occur automatically or for ADMIN (missing LIVE_EXECUTION_CONTROL -> 403)
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"LIVE_ACTIVE","reason":"Attempt live activation"}
                    """))
            .andExpect(status().isForbidden())
            .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        // Even with synthetic LIVE_EXECUTION_CONTROL permission, Delta Exchange disabled guard blocks LIVE_ACTIVE
        runWithAuthorities(admin, Set.of(RbacConstants.PERM_LIVE_EXECUTION_CONTROL), () -> {
            BusinessRuleViolationException ex = assertThrows(BusinessRuleViolationException.class, () ->
                strategyLifecycleService.transitionLifecycle(
                    UUID.fromString(strategyUuid),
                    UUID.fromString(v1Uuid),
                    new TransitionLifecycleRequest(StrategyLifecycleState.LIVE_ACTIVE, "Delta disabled check", null),
                    admin.getId(),
                    List.of(new SimpleGrantedAuthority(RbacConstants.PERM_LIVE_EXECUTION_CONTROL)),
                    "127.0.0.1",
                    "corr-delta-disabled"
                )
            );
            assertEquals("LIVE_EXCHANGE_DISABLED", ex.getErrorCode());
        });

        // 14. Concurrent version creation (2 parallel threads with distinct specs -> zero collisions, sequential version numbers)
        int maxBeforeConcurrent = strategyVersionRepository
            .findByStrategy_IdOrderByVersionNumberDescIdDesc(v1Entity.getStrategy().getId(), PageRequest.of(0, 1))
            .getContent().get(0).getVersionNumber();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try {
            Callable<StrategyVersionResponse> task1 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return callCreateVersionAs(opA, UUID.fromString(strategyUuid), "3.0.0", "{\"concurrent\":\"c1\"}");
            };
            Callable<StrategyVersionResponse> task2 = () -> {
                ready.countDown();
                start.await(5, TimeUnit.SECONDS);
                return callCreateVersionAs(opA, UUID.fromString(strategyUuid), "3.1.0", "{\"concurrent\":\"c2\"}");
            };
            Future<StrategyVersionResponse> f1 = pool.submit(task1);
            Future<StrategyVersionResponse> f2 = pool.submit(task2);
            assertTrue(ready.await(5, TimeUnit.SECONDS));
            start.countDown();

            StrategyVersionResponse r1 = f1.get(15, TimeUnit.SECONDS);
            StrategyVersionResponse r2 = f2.get(15, TimeUnit.SECONDS);
            Set<Integer> createdNumbers = Set.of(r1.versionNumber(), r2.versionNumber());
            assertEquals(Set.of(maxBeforeConcurrent + 1, maxBeforeConcurrent + 2), createdNumbers);
            assertNotEquals(r1.externalUuid(), r2.externalUuid());
        } finally {
            pool.shutdownNow();
            pool.awaitTermination(5, TimeUnit.SECONDS);
        }

        // 13. Retirement & archive restrictions: archive strategy -> versions RETIRED -> cannot reactivate or edit
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/archive")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "corr-archive-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Retiring strategy after testing"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.archived").value(true))
            .andExpect(jsonPath("$.data.archivedAtUtc").isNotEmpty());

        mockMvc.perform(put("/api/v1/strategies/" + strategyUuid)
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Modify Archived","description":"Fail"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("STRATEGY_ARCHIVED"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"DEVELOPMENT","reason":"Reactivate attempt"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("STRATEGY_ARCHIVED"));

        // Verify another strategy's directly retired version cannot be reactivated either
        MvcResult retStratRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"Retire Version Check","slug":"retire-version-check"}
                    """))
            .andExpect(status().isCreated()).andReturn();
        String retStratUuid = objectMapper.readTree(retStratRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();
        MvcResult retVerRes = mockMvc.perform(post("/api/v1/strategies/" + retStratUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"dslSpecJson":"{\\"entry\\":\\"retire_test\\"}"}
                    """))
            .andExpect(status().isCreated()).andReturn();
        String retVerUuid = objectMapper.readTree(retVerRes.getResponse().getContentAsString())
            .path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/strategies/" + retStratUuid + "/versions/" + retVerUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"RETIRED","reason":"Decommissioned"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("RETIRED"));

        mockMvc.perform(post("/api/v1/strategies/" + retStratUuid + "/versions/" + retVerUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"BACKTESTING","reason":"Silent reactivation must fail"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("RETIRED_STRATEGY_STATE_FINAL"));

        // Governance read access (RISK_OFFICER holding AUDIT_READ + STRATEGY_READ) sees lifecycle history
        mockMvc.perform(get("/api/v1/strategies/" + strategyUuid + "/versions/" + v1Uuid + "/lifecycle-events?page=0&size=20")
                .header("Authorization", "Bearer " + riskJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items[*].toState", hasItem("LIVE_APPROVED")))
            .andExpect(jsonPath("$.data.items[*].toState", hasItem("RETIRED")));

        // 19 & 20. Audit & security logs recorded across all lifecycle events with zero secret/JWT leakage
        for (String expectedEvent : List.of(
            "STRATEGY_CREATED",
            "STRATEGY_METADATA_UPDATED",
            "STRATEGY_VERSION_CREATED",
            "STRATEGY_PARAMETERS_SAVED",
            "STRATEGY_VERSION_LOCKED",
            "STRATEGY_LIFECYCLE_TRANSITIONED",
            "STRATEGY_VERSION_RETIRED",
            "STRATEGY_RETIRED",
            "ACCESS_DENIED"
        )) {
            assertFalse(
                auditLogRepository.findByEventTypeOrderByOccurredAtUtcDescIdDesc(
                    expectedEvent, PageRequest.of(0, 10)
                ).isEmpty(),
                "Expected audit_logs entry for " + expectedEvent
            );
        }

        List<String> secrets = List.of(
            opAPass, opBPass, adminPass, riskPass, viewerPass,
            opAJwt, opBJwt, adminJwt, riskJwt, viewerJwt
        );
        for (AuditLogEntity al : auditLogRepository.findAll(PageRequest.of(0, 200)).getContent()) {
            String combined = al.getActionSummary() + "|" + al.getBeforeStateJson() + "|" + al.getAfterStateJson();
            for (String s : secrets) {
                assertFalse(combined.contains(s), "Sensitive credential or JWT leaked into audit_logs!");
            }
        }
        for (SecurityEventEntity se : securityEventRepository.findAll(PageRequest.of(0, 200)).getContent()) {
            for (String s : secrets) {
                assertFalse(String.valueOf(se.getDetail()).contains(s), "Sensitive credential or JWT leaked into security_events!");
            }
        }
    }

    private StrategyVersionResponse callCreateVersionAs(
        UserEntity actor,
        UUID strategyUuid,
        String semver,
        String dslJson
    ) {
        var auth = new UsernamePasswordAuthenticationToken(
            actor.getUsername(),
            null,
            List.of(new SimpleGrantedAuthority(RbacConstants.PERM_STRATEGY_WRITE))
        );
        SecurityContextHolder.setContext(new org.springframework.security.core.context.SecurityContextImpl(auth));
        try {
            return strategyVersionService.createVersion(
                strategyUuid,
                new CreateStrategyVersionRequest(
                    semver,
                    "Concurrent version " + semver,
                    dslJson,
                    null,
                    List.of(new StrategyParameterInput("lookback", "Lookback", StrategyParamType.INT, "20", null, null)),
                    true
                ),
                actor.getId(),
                "127.0.0.1",
                "corr-conc-" + semver
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void runWithAuthorities(UserEntity actor, Set<String> perms, Runnable action) {
        var auth = new UsernamePasswordAuthenticationToken(
            actor.getUsername(),
            null,
            perms.stream().map(SimpleGrantedAuthority::new).toList()
        );
        SecurityContextHolder.setContext(new org.springframework.security.core.context.SecurityContextImpl(auth));
        try {
            action.run();
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private BacktestRunEntity seedCompletedBacktest(StrategyVersionEntity version, UserEntity requester) {
        MarketDataSourceEntity mds = marketDataSourceRepository.findBySourceCode("TEST_PARQUET")
            .orElseGet(() -> {
                MarketDataSourceEntity entity = new MarketDataSourceEntity();
                entity.setExternalUuid(UuidV7Generator.generate());
                entity.setSourceCode("TEST_PARQUET");
                entity.setSourceType(MarketDataSourceType.PARQUET_LOCAL);
                entity.setPriority((byte) 1);
                entity.setIsActive(true);
                return marketDataSourceRepository.saveAndFlush(entity);
            });
        BacktestRunEntity bt = new BacktestRunEntity();
        bt.setExternalUuid(UuidV7Generator.generate());
        bt.setStrategyVersion(version);
        bt.setRequestedBy(requester);
        bt.setMarketDataSource(mds);
        bt.setStatus(BacktestStatus.COMPLETED);
        bt.setCorrelationId("bt-" + UUID.randomUUID());
        bt.setStartedAtUtc(Instant.now().minusSeconds(60));
        bt.setCompletedAtUtc(Instant.now());
        return backtestRunRepository.saveAndFlush(bt);
    }

    private ValidationRunEntity seedPassingValidation(
        StrategyVersionEntity version,
        BacktestRunEntity backtestRun,
        UserEntity initiator
    ) {
        ValidationRunEntity run = new ValidationRunEntity();
        run.setExternalUuid(UuidV7Generator.generate());
        run.setStrategyVersion(version);
        run.setBacktestRun(backtestRun);
        run.setInitiatedBy(initiator);
        run.setValidationStage(ValidationStage.QUANT_GATE);
        run.setOverallOutcome(ValidationOutcome.PASS);
        run.setCompletedAtUtc(Instant.now());
        return validationRunRepository.saveAndFlush(run);
    }

    private void seedEligibleValidationResult(StrategyVersionEntity version, ValidationRunEntity validationRun) {
        ValidationResultEntity result = new ValidationResultEntity();
        result.setValidationRun(validationRun);
        result.setStrategyVersion(version);
        result.setOverallOutcome(ValidationOutcome.PASS);
        result.setActualPaperDays(65);
        result.setActualPaperTrades(75);
        result.setActualProfitFactor(new BigDecimal("1.8500"));
        result.setActualMaxDrawdownPct(new BigDecimal("4.2500"));
        result.setMonteCarloP95DdPct(new BigDecimal("6.1000"));
        result.setEligibleForManualLiveReview(Boolean.TRUE);
        validationResultRepository.saveAndFlush(result);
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
            throw new IllegalStateException("Interrupted during strategy integration test", e);
        }
    }
}
