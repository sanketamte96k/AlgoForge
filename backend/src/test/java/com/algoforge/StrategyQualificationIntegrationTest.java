package com.algoforge;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.WalkForwardSplitMethod;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.ValidationCheckRepository;
import com.algoforge.repository.ValidationEvidenceRepository;
import com.algoforge.repository.ValidationResultRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.repository.ValidationStateTransitionRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.notification.NotificationService;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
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
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated disposable MySQL 8.0.46 verification for Phase 16.4.3.7 Strategy Validation & Qualification Engine:
 * - Flyway V16 -> V17 checksum preservation, STRATEGY_VALIDATION_REVIEW RBAC, V17 immutability triggers
 * - Full 4-stage qualification (Backtest, OOS, Walk-Forward, 60-day/50-trade Paper Trading)
 * - Cross-strategy isolation, anti-self-approval, 2FA, suspend with preserved evidence, & notification outbox
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class StrategyQualificationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_qual";
    private static final String DISPOSABLE_INC_DB = "algoforge_disposable_qual_inc";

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
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestConfigurationRepository backtestConfigRepository;
    @Autowired private BacktestMetricsRepository backtestMetricsRepository;
    @Autowired private WalkForwardRunRepository walkForwardRunRepository;
    @Autowired private OutOfSampleResultRepository oosResultRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private ValidationCheckRepository validationCheckRepository;
    @Autowired private ValidationResultRepository validationResultRepository;
    @Autowired private ValidationEvidenceRepository validationEvidenceRepository;
    @Autowired private ValidationStateTransitionRepository stateTransitionRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private MockMvc mockMvc;
    private String viewerJwt;
    private String operatorJwt;
    private String riskOfficerJwt;
    private UserEntity operatorUser;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-qual-");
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
        Runtime.getRuntime().addShutdownHook(new Thread(StrategyQualificationIntegrationTest::cleanupDisposableMySql));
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "10");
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
        registry.add("algoforge.quant-engine.enabled", () -> "false");
    }

    @BeforeEach
    void setupEach() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        this.viewerJwt = ensureUserAndLogin("qual_viewer_1", RbacConstants.ROLE_VIEWER);
        this.operatorJwt = ensureUserAndLogin("qual_operator_1", RbacConstants.ROLE_OPERATOR);
        this.riskOfficerJwt = ensureUserAndLogin("qual_risk_1", RbacConstants.ROLE_RISK_OFFICER);
        this.operatorUser = userRepository.findByUsername("qual_operator_1").orElseThrow();
    }

    @Test
    void shouldValidateIncrementalV16ToV17MigrationChecksumsAndZeroFloatColumns() throws Exception {
        try (
            Connection conn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            PreparedStatement ps = conn.prepareStatement("""
                SELECT COLUMN_NAME, DATA_TYPE
                  FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_SCHEMA = ?
                   AND TABLE_NAME IN ('validation_runs','validation_checks','validation_results','validation_state_transitions')
                   AND DATA_TYPE IN ('float', 'double')
                """)
        ) {
            ps.setString(1, DISPOSABLE_DB);
            try (ResultSet rs = ps.executeQuery()) {
                assertFalse(rs.next(), "V17 validation tables must not contain FLOAT or DOUBLE");
            }
        }

        String incUrl = jdbcUrl(DISPOSABLE_INC_DB);
        Flyway toV16 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("16")
            .load();
        assertEquals(16, toV16.migrate().migrationsExecuted);
        Map<String, Integer> v16Checksums = readChecksums(incUrl);
        assertEquals(16, v16Checksums.size());

        Flyway toV17 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("17")
            .load();
        assertEquals(1, toV17.migrate().migrationsExecuted);
        Map<String, Integer> v17Checksums = readChecksums(incUrl);
        assertEquals(17, v17Checksums.size());
        for (Map.Entry<String, Integer> entry : v16Checksums.entrySet()) {
            assertEquals(entry.getValue(), v17Checksums.get(entry.getKey()), "Checksum drifted for V" + entry.getKey());
        }
    }

    @Test
    void shouldEnforceFourStageQualificationIndependentReviewImmutabilitySuspensionAndIsolation() throws Exception {
        StrategyVersionEntity verA = createStrategyVersion(operatorUser, "qual-strat-a", "1.0.0");
        StrategyVersionEntity verB = createStrategyVersion(operatorUser, "qual-strat-b", "1.0.0");

        BacktestRunEntity btA = seedCompletedBacktest(verA, operatorUser, BacktestRunMode.IN_SAMPLE,
            Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), "1.8000", "4.0000", "15.00", "900.00", 60);
        BacktestRunEntity oosA = seedCompletedBacktest(verA, operatorUser, BacktestRunMode.OUT_OF_SAMPLE,
            Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"), "1.6500", "3.5000", "12.00", "240.00", 20);
        BacktestRunEntity btOther = seedCompletedBacktest(verB, operatorUser, BacktestRunMode.FULL,
            Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"), "1.8000", "4.0000", "15.00", "900.00", 60);
        WalkForwardRunEntity wfA = seedCompletedWalkForward(verA, operatorUser);

        // 1. Unauthenticated 401 & VIEWER 403 on POST
        mockMvc.perform(get("/api/v1/strategy-validation/runs")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s"}
                    """.formatted(verA.getExternalUuid(), btA.getExternalUuid())))
            .andExpect(status().isForbidden());

        // 2. Cross-strategy isolation: referencing verB's backtest for verA must fail cleanly (422)
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s"}
                    """.formatted(verA.getExternalUuid(), btOther.getExternalUuid())))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("CROSS_STRATEGY_EVIDENCE_REJECTED"));

        // 3. Seed paper portfolio + risk config with ONLY 30 days & 50 trades -> PAPER_TRADING_IN_PROGRESS
        MvcResult initCfgRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + operatorUser.getId())
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"QUAL_PAPER_SIM","profileName":"Qual Paper Defaults","reason":"Init risk config for qualification test"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        UUID riskCfgUuid = UUID.fromString(objectMapper.readTree(initCfgRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString());

        MvcResult portRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Qual Paper INR","reportingCurrency":"INR"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        UUID paperPortfolioUuid = UUID.fromString(objectMapper.readTree(portRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString());

        mockMvc.perform(post("/api/v1/portfolios/{portfolioUuid}/transactions", paperPortfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"qual-init-inr-10000",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"INR",
                      "signedAmountSettlement":10000.00000000,
                      "marginDeltaSettlement":0.00000000,
                      "referenceEntityType":"MANUAL_ADJUSTMENT",
                      "referenceEntityId":1
                    }
                    """))
            .andExpect(status().isCreated());

        PortfolioEntity paperPortfolio = portfolioRepository.findByExternalUuid(paperPortfolioUuid).orElseThrow();
        RiskConfigurationEntity riskCfg = riskConfigurationRepository.findByExternalUuid(riskCfgUuid).orElseThrow();

        Instant thirtyDaysAgo = Instant.now().minus(30, ChronoUnit.DAYS);
        PaperTradingSessionEntity session30d = seedPaperSessionAndPositions(operatorUser, verA, paperPortfolio, riskCfg, thirtyDaysAgo, 50);

        MvcResult pendingRes = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s",
                      "idempotencyKey": "qual-run-30d"
                    }
                    """.formatted(verA.getExternalUuid(), btA.getExternalUuid(), oosA.getExternalUuid(), wfA.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PAPER_TRADING_IN_PROGRESS"))
            .andExpect(jsonPath("$.data.overallOutcome").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false))
            .andReturn();
        String pendingRunUuid = objectMapper.readTree(pendingRes.getResponse().getContentAsString()).path("data").path("runUuid").asString();

        // Attempting to approve while PAPER_TRADING_IN_PROGRESS is rejected cleanly
        mockMvc.perform(post("/api/v1/strategy-validation/runs/{runId}/review", pendingRunUuid)
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"Attempt early approve"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("QUALIFICATION_NOT_READY_FOR_REVIEW"));

        // 4. Advance paper session started_at_utc to 61 calendar days ago & re-evaluate -> brand new run READY_FOR_INDEPENDENT_REVIEW
        Instant sixtyOneDaysAgo = Instant.now().minus(61, ChronoUnit.DAYS);
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            jdbcTemplate.update("UPDATE paper_trading_sessions SET started_at_utc = ? WHERE id = ?",
                java.sql.Timestamp.from(sixtyOneDaysAgo), session30d.getId())
        );

        MvcResult readyRes = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s",
                      "idempotencyKey": "qual-run-61d"
                    }
                    """.formatted(verA.getExternalUuid(), btA.getExternalUuid(), oosA.getExternalUuid(), wfA.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("READY_FOR_INDEPENDENT_REVIEW"))
            .andExpect(jsonPath("$.data.overallOutcome").value("PASS"))
            .andExpect(jsonPath("$.data.summary.eligibleForDeploymentReview").value(true))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false))
            .andReturn();
        String readyRunUuid = objectMapper.readTree(readyRes.getResponse().getContentAsString()).path("data").path("runUuid").asString();
        assertNotEquals(pendingRunUuid, readyRunUuid);

        // Idempotency retry returns exact same run
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s",
                      "idempotencyKey": "qual-run-61d"
                    }
                    """.formatted(verA.getExternalUuid(), btA.getExternalUuid(), oosA.getExternalUuid(), wfA.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.runUuid").value(readyRunUuid));

        // 5. OPERATOR (author/initiator, lacks STRATEGY_VALIDATION_REVIEW) cannot review -> 403
        mockMvc.perform(post("/api/v1/strategy-validation/runs/{runId}/review", readyRunUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"Self approve"}
                    """))
            .andExpect(status().isForbidden());

        // Independent RISK_OFFICER without 2FA rejected (422), then WITH 2FA approves cleanly
        mockMvc.perform(post("/api/v1/strategy-validation/runs/{runId}/review", readyRunUuid)
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":false,"reason":"Missing 2FA"}
                    """))
            .andExpect(status().is(422))
            .andExpect(jsonPath("$.code").value("TWO_FACTOR_REQUIRED"));

        mockMvc.perform(post("/api/v1/strategy-validation/runs/{runId}/review", readyRunUuid)
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"Independent review verified all 4 stages."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.qualificationStatus").value("APPROVED_FOR_DEPLOYMENT_REVIEW"))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false))
            .andExpect(jsonPath("$.data.transitions", hasSize(2)))
            .andExpect(jsonPath("$.data.approvals", hasSize(1)));

        // Verify isolated notifications & audit records created
        assertTrue(outboxEventRepository.count() > 0);
        assertTrue(outboxEventRepository.findAll().stream()
            .anyMatch(o -> NotificationService.AGGREGATE_NOTIFICATION_DISPATCH.equals(o.getAggregateType())));
        assertTrue(notificationRepository.count() > 0);
        assertTrue(auditLogRepository.count() > 0);

        // 6. V17 Immutability triggers block modifying terminal validation_checks or validation_evidence
        Long runInternalId = validationRunRepository.findByExternalUuid(UUID.fromString(readyRunUuid)).orElseThrow().getId();
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("UPDATE validation_checks SET check_outcome = 'FAIL' WHERE validation_run_id = ?", runInternalId)
        );
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("UPDATE validation_evidence SET evidence_type = 'TAMPERED' WHERE validation_run_id = ?", runInternalId)
        );

        // 7. Suspend revokes deployment-review eligibility while preserving evidence, gates, and transitions
        mockMvc.perform(post("/api/v1/strategy-validation/runs/{runId}/suspend", readyRunUuid)
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Post-qualification volatility regime shift detected."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.qualificationStatus").value("SUSPENDED"))
            .andExpect(jsonPath("$.data.summary.eligibleForDeploymentReview").value(false))
            .andExpect(jsonPath("$.data.transitions", hasSize(3)));

        assertFalse(validationEvidenceRepository.findByValidationRun_Id(runInternalId).isEmpty());
        assertFalse(validationCheckRepository.findByValidationRun_IdOrderByIdAsc(runInternalId).isEmpty());
    }

    private PaperTradingSessionEntity seedPaperSessionAndPositions(
        UserEntity owner, StrategyVersionEntity ver, PortfolioEntity portfolio, RiskConfigurationEntity riskCfg,
        Instant startedAtUtc, int closedTradesCount
    ) {
        InstrumentEntity btc = instrumentRepository.findBySymbol("BTC").orElseThrow();
        return new TransactionTemplate(transactionManager).execute(status -> {
            PaperTradingSessionEntity s = new PaperTradingSessionEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setUser(owner);
            s.setStrategyVersion(ver);
            s.setRiskConfiguration(riskCfg);
            s.setPortfolio(portfolio);
            s.setSessionStatus(PaperSessionStatus.RUNNING);
            s.setLeverage(new BigDecimal("2.0000"));
            s.setRiskPerTradePct(new BigDecimal("0.5000"));
            s.setStartedAtUtc(startedAtUtc);
            PaperTradingSessionEntity savedSession = paperSessionRepository.saveAndFlush(s);

            for (int i = 0; i < closedTradesCount; i++) {
                PaperPositionEntity p = new PaperPositionEntity();
                p.setExternalUuid(UuidV7Generator.generate());
                p.setPaperTradingSession(savedSession);
                p.setStrategyVersion(ver);
                p.setInstrument(btc);
                p.setPortfolio(portfolio);
                p.setDirection(TradeSide.LONG);
                p.setStatus(PositionStatus.CLOSED);
                p.setSettlementCurrency("INR");
                p.setQuantity(new BigDecimal("0.010000000000"));
                p.setEntryPrice(new BigDecimal("85000.00000000"));
                p.setMarkPrice(new BigDecimal("86000.00000000"));
                p.setExitPrice(new BigDecimal("86000.00000000"));
                p.setLeverage(new BigDecimal("2.0000"));
                BigDecimal gross = (i % 4 == 3) ? new BigDecimal("-90.00000000") : new BigDecimal("110.00000000");
                p.setRealizedGrossPnl(gross);
                p.setPostedFees(BigDecimal.ZERO);
                p.setPostedFundingSigned(BigDecimal.ZERO);
                p.setAnalyticalSlippageVsReq(BigDecimal.ZERO);
                p.setNetPnlCumulative(gross);
                p.setOpenedAtUtc(startedAtUtc.plus(i + 1L, ChronoUnit.HOURS));
                p.setClosedAtUtc(startedAtUtc.plus(i + 2L, ChronoUnit.HOURS));
                paperPositionRepository.saveAndFlush(p);
            }
            return savedSession;
        });
    }

    private BacktestRunEntity seedCompletedBacktest(
        StrategyVersionEntity ver, UserEntity requester, BacktestRunMode mode,
        Instant startUtc, Instant endUtc, String pf, String dd, String exp, String netPnl, int trades
    ) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            MarketDataSourceEntity src = marketDataSourceRepository.findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST).orElseThrow();
            BacktestRunEntity bt = new BacktestRunEntity();
            bt.setExternalUuid(UuidV7Generator.generate());
            bt.setStrategyVersion(ver);
            bt.setRequestedBy(requester);
            bt.setMarketDataSource(src);
            bt.setStatus(BacktestStatus.COMPLETED);
            bt.setStrategySpecHash(ver.getSpecSha256());
            bt.setIsDegraded(false);
            bt.setCorrelationId("bt-seed-" + UUID.randomUUID().toString().substring(0, 8));
            bt.setStartedAtUtc(Instant.now().minusSeconds(10));
            bt.setCompletedAtUtc(Instant.now());
            BacktestRunEntity savedBt = backtestRunRepository.saveAndFlush(bt);

            BacktestConfigurationEntity cfg = new BacktestConfigurationEntity();
            cfg.setBacktestRun(savedBt);
            cfg.setTimeframe(StrategyTimeframe.H1);
            cfg.setInstrumentsJson("[\"BTCUSD\"]");
            cfg.setRunMode(mode);
            cfg.setExecutionTiming(BacktestExecutionTiming.NEXT_BAR_OPEN);
            cfg.setStartDateUtc(startUtc);
            cfg.setEndDateUtc(endUtc);
            cfg.setSimulatedStartingEquity(new BigDecimal("10000.00000000"));
            cfg.setSettlementCurrency("INR");
            cfg.setMakerFeeBps(new BigDecimal("2.000000"));
            cfg.setTakerFeeBps(new BigDecimal("5.000000"));
            cfg.setSlippageBps(new BigDecimal("3.000000"));
            cfg.setIncludeFunding(true);
            cfg.setRiskPerTradePct(new BigDecimal("0.5000"));
            cfg.setMaxLeverage(new BigDecimal("5.0000"));
            cfg.setStrategyVersionSemver(ver.getVersionSemver());
            cfg.setStrategySpecHash(ver.getSpecSha256());
            backtestConfigRepository.saveAndFlush(cfg);

            BacktestMetricsEntity m = new BacktestMetricsEntity();
            m.setBacktestRun(savedBt);
            m.setGrossPnl(new BigDecimal(netPnl));
            m.setFinalEquity(new BigDecimal("10000").add(new BigDecimal(netPnl)));
            m.setGrossProfit(new BigDecimal(netPnl));
            m.setGrossLoss(BigDecimal.ZERO);
            m.setTotalFees(BigDecimal.TEN);
            m.setTotalFunding(BigDecimal.ZERO);
            m.setTotalSlippage(BigDecimal.TEN);
            m.setNetPnl(new BigDecimal(netPnl));
            m.setNetReturnPct(new BigDecimal("9.0000"));
            m.setProfitFactor(new BigDecimal(pf));
            m.setMaxDrawdownPct(new BigDecimal(dd));
            m.setExpectancyPerTrade(new BigDecimal(exp));
            m.setTotalTrades(trades);
            int wins = Math.max(0, (trades * 2) / 3);
            m.setWinningTrades(wins);
            m.setLosingTrades(trades - wins);
            backtestMetricsRepository.saveAndFlush(m);
            return savedBt;
        });
    }

    private WalkForwardRunEntity seedCompletedWalkForward(StrategyVersionEntity ver, UserEntity requester) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            WalkForwardRunEntity wf = new WalkForwardRunEntity();
            wf.setExternalUuid(UuidV7Generator.generate());
            wf.setStrategyVersion(ver);
            wf.setRequestedBy(requester);
            wf.setSplitMethod(WalkForwardSplitMethod.ROLLING);
            wf.setFoldCount((short) 3);
            wf.setInSampleDays((short) 20);
            wf.setOutOfSampleDays((short) 10);
            wf.setStabilityScore(new BigDecimal("0.8200"));
            wf.setStatus(AsyncJobStatus.COMPLETED);
            WalkForwardRunEntity savedWf = walkForwardRunRepository.saveAndFlush(wf);

            Instant base = Instant.parse("2026-02-01T00:00:00Z");
            for (short i = 1; i <= 3; i++) {
                OutOfSampleResultEntity f = new OutOfSampleResultEntity();
                f.setWalkForwardRun(savedWf);
                f.setFoldIndex(i);
                f.setOosStartUtc(base.plus(i * 10L, ChronoUnit.DAYS));
                f.setOosEndUtc(base.plus((i + 1) * 10L, ChronoUnit.DAYS));
                f.setOosNetPnl(new BigDecimal("150.00000000"));
                f.setOosSharpe(new BigDecimal("1.4000"));
                f.setOosProfitFactor(new BigDecimal("1.7000"));
                f.setOosMaxDrawdownPct(new BigDecimal("3.0000"));
                f.setOosTradesCount(18);
                f.setPassedFold(true);
                oosResultRepository.saveAndFlush(f);
            }
            return savedWf;
        });
    }

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug, String semver) throws Exception {
        String dsl = "{\"indicators\":[{\"alias\":\"sma_2\",\"indicator\":\"SMA\",\"period\":2}]}";
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((dsl + slug + semver).getBytes(StandardCharsets.UTF_8)));
        return new TransactionTemplate(transactionManager).execute(status -> {
            StrategyEntity strat = new StrategyEntity();
            strat.setExternalUuid(UuidV7Generator.generate());
            strat.setOwnerUser(owner);
            strat.setSlug(slug);
            strat.setName("Qual Strategy " + slug);
            StrategyEntity savedStrat = strategyRepository.saveAndFlush(strat);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(savedStrat);
            v.setCreatedBy(owner);
            v.setVersionSemver(semver);
            v.setVersionNumber(1);
            v.setSpecSha256(sha);
            v.setDslSpecJson(dsl);
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(true);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPass = "QualPass!2026#Aa";
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            if (userRepository.findByUsername(username).isEmpty()) {
                UserEntity u = new UserEntity();
                u.setExternalUuid(UuidV7Generator.generate());
                u.setUsername(username);
                u.setEmail(username + "@algoforge.test");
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
        MvcResult login = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(username, rawPass)))
            .andExpect(status().isOk())
            .andReturn();
        return objectMapper.readTree(login.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }

    private static Map<String, Integer> readChecksums(String jdbcUrl) throws SQLException {
        Map<String, Integer> map = new HashMap<>();
        try (
            Connection c = DriverManager.getConnection(jdbcUrl, "algoforge_migrator", disposableMigratorPassword);
            Statement s = c.createStatement();
            ResultSet rs = s.executeQuery("SELECT version, checksum FROM flyway_schema_history WHERE success = 1 ORDER BY installed_rank")
        ) {
            while (rs.next()) {
                map.put(rs.getString("version"), rs.getInt("checksum"));
            }
        }
        return map;
    }

    private static String jdbcUrl(String schema) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + schema
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
    }

    private static void waitUntilReadyAndProvisionAccounts(int port, Path logFile) throws Exception {
        String rootUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        Exception lastError = null;
        for (int attempt = 0; attempt < 120; attempt++) {
            try (Connection conn = DriverManager.getConnection(rootUrl, "root", ""); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE `" + DISPOSABLE_DB + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE DATABASE `" + DISPOSABLE_INC_DB + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                for (String db : List.of(DISPOSABLE_DB, DISPOSABLE_INC_DB)) {
                    stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON " + db + ".* TO 'algoforge_migrator'@'127.0.0.1'");
                }
                stmt.execute("CREATE USER 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(250L);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed: " + readLogTail(logFile), lastError);
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static Path resolveMysqldExecutable() {
        String mysqlHome = System.getenv("MYSQL_HOME");
        if (mysqlHome != null && !mysqlHome.isBlank()) {
            Path p = Path.of(mysqlHome, "bin", "mysqld.exe");
            if (Files.isExecutable(p)) return p;
        }
        return Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");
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
            try (Connection conn = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""); Statement stmt = conn.createStatement()) {
                stmt.execute("SHUTDOWN");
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

    private static String readLogTail(Path logFile) {
        try {
            return Files.exists(logFile) ? Files.readString(logFile) : "<none>";
        } catch (IOException ex) {
            return "<err>";
        }
    }
}
