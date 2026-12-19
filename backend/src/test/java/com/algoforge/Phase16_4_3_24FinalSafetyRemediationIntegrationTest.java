package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.PaperOperationEvidenceEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.RiskViolationEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.ValidationEvidenceEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.WalkForwardSplitMethod;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.PaperOperationEvidenceRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RiskViolationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.ValidationEvidenceRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.execution.paper.PaperTradingReconciliationService;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.portfolio.PortfolioLedgerService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.ReversePortfolioTransactionRequest;
import com.algoforge.service.validation.StrategyQualificationService;
import com.algoforge.service.validation.dto.StrategyValidationDtos.CreateQualificationRunRequest;
import com.algoforge.service.validation.dto.StrategyValidationDtos.QualificationRunResponse;
import jakarta.persistence.EntityManager;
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
import java.sql.Statement;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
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
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.24 safety remediation integration suite (disposable MySQL 8.0.46, Flyway V1..V19):
 * - REAUDIT-23-01: Portfolio attribution, ambiguity, actor/owner & cross-strategy isolation
 * - REAUDIT-23-02: Server-authoritative initial INR capital chronology & immutable initialization markers
 * - REAUDIT-23-03: Explicit REPEATABLE_READ isolation enforcement, single-connection verification & concurrency
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_24FinalSafetyRemediationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_p24";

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
    @Autowired private EntityManager entityManager;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestConfigurationRepository backtestConfigRepository;
    @Autowired private BacktestMetricsRepository backtestMetricsRepository;
    @Autowired private WalkForwardRunRepository walkForwardRunRepository;
    @Autowired private OutOfSampleResultRepository oosResultRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private PaperOperationEvidenceRepository paperOperationEvidenceRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private RiskEventRepository riskEventRepository;
    @Autowired private RiskViolationRepository riskViolationRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private ValidationEvidenceRepository validationEvidenceRepository;
    @Autowired private PortfolioLedgerService portfolioLedgerService;
    @Autowired private PaperTradingReconciliationService reconciliationService;
    @Autowired private StrategyQualificationService qualificationService;

    private MockMvc mockMvc;
    private String ownerJwt;
    private String secondOpJwt;
    private String riskOfficerJwt;
    private String adminJwt;
    private UserEntity ownerUser;
    private UserEntity secondOpUser;
    private UserEntity adminUser;
    private RiskConfigurationEntity ownerRiskCfg;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-p24-");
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
            new Thread(Phase16_4_3_24FinalSafetyRemediationIntegrationTest::cleanupDisposableMySql)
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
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
        this.ownerJwt = ensureUserAndLogin("p24_owner", RbacConstants.ROLE_OPERATOR);
        this.secondOpJwt = ensureUserAndLogin("p24_other_op", RbacConstants.ROLE_OPERATOR);
        this.riskOfficerJwt = ensureUserAndLogin("p24_risk", RbacConstants.ROLE_RISK_OFFICER);
        this.adminJwt = ensureUserAndLogin("p24_admin", RbacConstants.ROLE_ADMIN);
        this.ownerUser = userRepository.findByUsername("p24_owner").orElseThrow();
        this.secondOpUser = userRepository.findByUsername("p24_other_op").orElseThrow();
        this.adminUser = userRepository.findByUsername("p24_admin").orElseThrow();
        this.ownerRiskCfg = ensureRiskConfig(this.ownerUser);
    }

    // =========================================================================
    // REAUDIT-23-01: Portfolio Attribution, Ambiguity, Owner/Actor & Isolation
    // =========================================================================

    @Test
    void reaudit2301_nullAndExplicitPortfolioAttributionAmbiguityAndIsolationRules() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);

        // 1. Null UUID with zero eligible portfolios (PAPER_TRADING state) -> fails closed 422 NO_ELIGIBLE_PAPER_PORTFOLIO
        QualifiedFixture noPortFix = createStageAbcFixture("p24-noport", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s"}
                    """.formatted(noPortFix.ver().getExternalUuid(), noPortFix.bt().getExternalUuid(),
                    noPortFix.oos().getExternalUuid(), noPortFix.wf().getExternalUuid())))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("NO_ELIGIBLE_PAPER_PORTFOLIO"));

        // 2. Null UUID in VALIDATION pre-paper state -> safely returns PENDING_PAPER_TRADING (INCOMPLETE, non-approvable)
        QualifiedFixture prePaperFix = createStageAbcFixture("p24-prep", ownerUser, StrategyLifecycleState.VALIDATION);
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s"}
                    """.formatted(prePaperFix.ver().getExternalUuid(), prePaperFix.bt().getExternalUuid(),
                    prePaperFix.oos().getExternalUuid(), prePaperFix.wf().getExternalUuid())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PENDING_PAPER_TRADING"))
            .andExpect(jsonPath("$.data.overallOutcome").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false));

        // 3. Null UUID with ONE unambiguous attributable portfolio -> passes cleanly
        QualifiedFixture onePortFix = createStageAbcFixture("p24-oneport", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID p1Uuid = createPaperPortfolio(ownerJwt, "P24 SingleVault " + UUID.randomUUID(), "INR");
        postLedgerTx(p1Uuid, ownerJwt, "p24-one-init", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", start62d);
        PortfolioEntity p1 = portfolioRepository.findByExternalUuid(p1Uuid).orElseThrow();
        PaperTradingSessionEntity s1 = createPaperSession(ownerUser, onePortFix.ver(), p1, ownerRiskCfg, start62d.plusSeconds(60));
        seedClosedPatternTrades(onePortFix.ver(), p1, s1, start62d.plusSeconds(120),
            40, new BigDecimal("25.00000000"), 10, new BigDecimal("-15.00000000"), BigDecimal.ZERO);
        postLedgerTx(p1Uuid, ownerJwt, "p24-one-gross", "REALIZED_GROSS_PNL", "INR", "850.00000000", "PAPER_POSITION", start62d.plusSeconds(180));
        seedPaperLedgerAggregate(p1, s1, "p24-one", new BigDecimal("850.00000000"), BigDecimal.ZERO);

        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s"}
                    """.formatted(onePortFix.ver().getExternalUuid(), onePortFix.bt().getExternalUuid(),
                    onePortFix.oos().getExternalUuid(), onePortFix.wf().getExternalUuid())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("READY_FOR_INDEPENDENT_REVIEW"))
            .andExpect(jsonPath("$.data.paperPortfolioUuid").value(p1Uuid.toString()));

        // 4. Null UUID with MULTIPLE eligible portfolios -> MUST FAIL CLOSED 422 PAPER_PORTFOLIO_AMBIGUOUS
        QualifiedFixture multiPortFix = createStageAbcFixture("p24-multi", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID pMultiA = createPaperPortfolio(ownerJwt, "P24 MultiA " + UUID.randomUUID(), "INR");
        UUID pMultiB = createPaperPortfolio(ownerJwt, "P24 MultiB " + UUID.randomUUID(), "INR");
        PortfolioEntity entMultiA = portfolioRepository.findByExternalUuid(pMultiA).orElseThrow();
        PortfolioEntity entMultiB = portfolioRepository.findByExternalUuid(pMultiB).orElseThrow();
        createPaperSession(ownerUser, multiPortFix.ver(), entMultiA, ownerRiskCfg, start62d);
        createPaperSession(ownerUser, multiPortFix.ver(), entMultiB, ownerRiskCfg, start62d.plusSeconds(60));

        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s"}
                    """.formatted(multiPortFix.ver().getExternalUuid(), multiPortFix.bt().getExternalUuid(),
                    multiPortFix.oos().getExternalUuid(), multiPortFix.wf().getExternalUuid())))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PAPER_PORTFOLIO_AMBIGUOUS"));

        // 5. Actor vs strategy owner mismatch -> 422 CROSS_ACCOUNT_EVIDENCE_REJECTED (even if secondOp passes their own portfolio)
        UUID secondOpPortUuid = createPaperPortfolio(secondOpJwt, "P24 OtherUser " + UUID.randomUUID(), "INR");
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + secondOpJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(onePortFix.ver().getExternalUuid(), onePortFix.bt().getExternalUuid(),
                    onePortFix.oos().getExternalUuid(), onePortFix.wf().getExternalUuid(), secondOpPortUuid)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("CROSS_ACCOUNT_EVIDENCE_REJECTED"));

        // 6. Explicit UUID belonging to another user (submitted by strategy owner) -> 422 CROSS_ACCOUNT_EVIDENCE_REJECTED
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(noPortFix.ver().getExternalUuid(), noPortFix.bt().getExternalUuid(),
                    noPortFix.oos().getExternalUuid(), noPortFix.wf().getExternalUuid(), secondOpPortUuid)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("CROSS_ACCOUNT_EVIDENCE_REJECTED"));

        // 7. Session & strategy mismatch (portfolio has sessions ONLY for otherVersion and 0 for requested version)
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(noPortFix.ver().getExternalUuid(), noPortFix.bt().getExternalUuid(),
                    noPortFix.oos().getExternalUuid(), noPortFix.wf().getExternalUuid(), p1Uuid)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("SESSION_STRATEGY_MISMATCH"));

        // 8. Cross-session contamination on shared portfolio: otherVersion trades MUST NOT contaminate this version's count
        QualifiedFixture cleanVer = createStageAbcFixture("p24-shared-clean", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        PaperTradingSessionEntity sClean = createPaperSession(ownerUser, cleanVer.ver(), p1, ownerRiskCfg, start62d.plusSeconds(300));
        seedClosedPatternTrades(cleanVer.ver(), p1, sClean, start62d.plusSeconds(400),
            5, new BigDecimal("25.00000000"), 0, BigDecimal.ZERO, BigDecimal.ZERO);
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(cleanVer.ver().getExternalUuid(), cleanVer.bt().getExternalUuid(),
                    cleanVer.oos().getExternalUuid(), cleanVer.wf().getExternalUuid(), p1Uuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PAPER_TRADING_IN_PROGRESS"))
            .andExpect(jsonPath("$.data.summary.paperProgress.actualCompletedTrades").value(5));

        // 9. PAPER vs LIVE isolation
        ExchangeEntity delta = exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA).orElseThrow();
        ExchangeAccountEntity adminExch = new TransactionTemplate(transactionManager).execute(st -> {
            ExchangeAccountEntity ea = new ExchangeAccountEntity();
            ea.setExternalUuid(UuidV7Generator.generate());
            ea.setUser(adminUser);
            ea.setExchange(delta);
            ea.setAccountLabel("p24-live-exch-" + UUID.randomUUID());
            ea.setEnvironmentMode(EnvironmentMode.SANDBOX);
            ea.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
            return exchangeAccountRepository.saveAndFlush(ea);
        });
        MvcResult liveRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"LIVE\",\"portfolioName\":\"P24 Live " + UUID.randomUUID()
                    + "\",\"reportingCurrency\":\"INR\",\"exchangeAccountUuid\":\"" + adminExch.getExternalUuid() + "\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String liveUuid = objectMapper.readTree(liveRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + ownerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","oosBacktestRunUuid":"%s","walkForwardRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(noPortFix.ver().getExternalUuid(), noPortFix.bt().getExternalUuid(),
                    noPortFix.oos().getExternalUuid(), noPortFix.wf().getExternalUuid(), liveUuid)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PAPER_SCOPE_REQUIRED"));
    }

    // =========================================================================
    // REAUDIT-23-02: Reliable Authoritative Initial Capital Chronology & Markers
    // =========================================================================

    @Test
    void reaudit2302_authoritativeChronologyResistsClientBackdatingFutureDatesAndMissingOrCorruptMarkers() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);

        // 1. Client occurredAtUtc on initial deposit deliberately LATER (+30 days in future!) than trading start,
        //    followed by a later deposit with deliberately EARLIER (-90 days) client timestamp ->
        //    server PAPER_INITIAL_CAPITAL marker keeps startingCapital = 10,000.00000000!
        QualifiedFixture chronoFix = createStageAbcFixture("p24-chrono", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID chronoPortUuid = createPaperPortfolio(ownerJwt, "P24 Chronology " + UUID.randomUUID(), "INR");
        Instant deliberateFuture = Instant.now().plus(30, ChronoUnit.DAYS);
        Instant deliberatePast = Instant.now().minus(90, ChronoUnit.DAYS);

        postLedgerTx(chronoPortUuid, ownerJwt, "p24-chrono-init", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", deliberateFuture);
        postLedgerTx(chronoPortUuid, ownerJwt, "p24-chrono-pnl", "REALIZED_GROSS_PNL", "INR", "2000.00000000", "PAPER_POSITION", start62d.plusSeconds(120));
        // Later top-up with deliberately earlier client occurredAtUtc than tx1 & trading!
        postLedgerTx(chronoPortUuid, ownerJwt, "p24-chrono-late-backdated", "DEPOSIT", "INR", "40000.00000000", "MANUAL_ADJUSTMENT", deliberatePast);

        PortfolioEntity chronoPort = portfolioRepository.findByExternalUuid(chronoPortUuid).orElseThrow();
        PaperTradingSessionEntity chronoSess = createPaperSession(ownerUser, chronoFix.ver(), chronoPort, ownerRiskCfg, start62d);
        seedClosedPatternTrades(chronoFix.ver(), chronoPort, chronoSess, start62d.plusSeconds(60),
            40, new BigDecimal("60.00000000"), 10, new BigDecimal("-40.00000000"), BigDecimal.ZERO);
        seedPaperLedgerAggregate(chronoPort, chronoSess, "p24-chrono", new BigDecimal("2000.00000000"), BigDecimal.ZERO);

        JsonNode chronoRun = executeRun(ownerJwt, chronoFix, chronoPortUuid, "p24-replay-run-key");
        assertEquals("READY_FOR_INDEPENDENT_REVIEW", chronoRun.path("qualificationStatus").asString());
        JsonNode chronoSnap = readEvidence(UUID.fromString(chronoRun.path("runUuid").asString()));
        assertEquals(0, new BigDecimal("10000.00000000").compareTo(new BigDecimal(chronoSnap.path("paperStartingCapitalInr").asString())));
        assertEquals(0, new BigDecimal("20.0000").compareTo(new BigDecimal(chronoSnap.path("paperNetReturnPct").asString())));

        // 2. Restart / replay idempotency: re-posting exact initial deposit idempotencyKey + re-submitting qualification idempotencyKey
        postLedgerTx(chronoPortUuid, ownerJwt, "p24-chrono-init", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", deliberateFuture);
        entityManager.clear();
        JsonNode replayedRun = executeRun(ownerJwt, chronoFix, chronoPortUuid, "p24-replay-run-key");
        assertEquals(chronoRun.path("runUuid").asString(), replayedRun.path("runUuid").asString());

        // 3. Raw DEPOSIT row in DB WITHOUT immutable PAPER_INITIAL_CAPITAL marker -> fails closed PAPER_CAPITAL_MARKER_MISSING
        QualifiedFixture rawMissingMarkerFix = createStageAbcFixture("p24-no-marker", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID noMarkerPortUuid = createPaperPortfolio(ownerJwt, "P24 MissingMarker " + UUID.randomUUID(), "INR");
        PortfolioEntity noMarkerPort = portfolioRepository.findByExternalUuid(noMarkerPortUuid).orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioTransactionEntity rawTx = new PortfolioTransactionEntity();
            rawTx.setExternalUuid(UuidV7Generator.generate());
            rawTx.setPortfolio(noMarkerPort);
            rawTx.setIdempotencyKey("raw-bypass-dep-" + UUID.randomUUID());
            rawTx.setCorrelationId("raw-corr");
            rawTx.setEntryType(PortfolioTransactionEntryType.DEPOSIT);
            rawTx.setCountsTowardTradingPnl(false);
            rawTx.setSettlementCurrency("INR");
            rawTx.setSignedAmountSettlement(new BigDecimal("10000.00000000"));
            rawTx.setMarginDeltaSettlement(BigDecimal.ZERO);
            rawTx.setCashBalanceAfter(new BigDecimal("10000.00000000"));
            rawTx.setLockedMarginAfter(BigDecimal.ZERO);
            rawTx.setAvailableBalanceAfter(new BigDecimal("10000.00000000"));
            rawTx.setOccurredAtUtc(start62d);
            portfolioTransactionRepository.saveAndFlush(rawTx);
        });
        JsonNode missingMarkerRun = executeRun(ownerJwt, rawMissingMarkerFix, noMarkerPortUuid, null);
        assertEquals("PAPER_TRADING_FAILED", missingMarkerRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(missingMarkerRun, "PAPER_CAPITAL_MARKER_MISSING"));

        // 4. Corrupt SHA-256 marker checksum in paper_operation_evidence -> fails closed PAPER_CAPITAL_MARKER_CORRUPT
        QualifiedFixture corruptFix = createStageAbcFixture("p24-corrupt-marker", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID corruptPortUuid = createPaperPortfolio(ownerJwt, "P24 CorruptMarker " + UUID.randomUUID(), "INR");
        String corruptTxUuid = postLedgerTx(corruptPortUuid, ownerJwt, "p24-corrupt-dep", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", start62d);
        PortfolioEntity corruptPort = portfolioRepository.findByExternalUuid(corruptPortUuid).orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperOperationEvidenceEntity dupCorrupt = new PaperOperationEvidenceEntity();
            dupCorrupt.setExternalUuid(UuidV7Generator.generate());
            dupCorrupt.setCorrelationId("corrupt-corr");
            dupCorrupt.setPortfolio(corruptPort);
            dupCorrupt.setEvidenceCategory(PortfolioLedgerService.EVIDENCE_PAPER_INITIAL_CAPITAL);
            dupCorrupt.setSourceRef(corruptTxUuid);
            dupCorrupt.setEventTimeUtc(Instant.now());
            dupCorrupt.setPayloadJson("{\"portfolioUuid\":\"" + corruptPortUuid + "\",\"initialAmount\":\"10000.00000000\"}");
            dupCorrupt.setPayloadSha256("0000000000000000000000000000000000000000000000000000000000000000");
            paperOperationEvidenceRepository.saveAndFlush(dupCorrupt);
        });
        JsonNode corruptRun = executeRun(ownerJwt, corruptFix, corruptPortUuid, null);
        assertEquals("PAPER_TRADING_FAILED", corruptRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(corruptRun, "PAPER_CAPITAL_MARKER_CORRUPT"));

        // 5. Duplicate initialization attempt -> fails closed PAPER_CAPITAL_AMBIGUOUS
        QualifiedFixture dupFix = createStageAbcFixture("p24-dup-init", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID dupPortUuid = createPaperPortfolio(ownerJwt, "P24 DupInit " + UUID.randomUUID(), "INR");
        postLedgerTx(dupPortUuid, ownerJwt, "paper-init-inr-10000:a", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", start62d);
        postLedgerTx(dupPortUuid, ownerJwt, "paper-init-inr-10000:b", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", start62d.plusSeconds(1));
        JsonNode dupRun = executeRun(ownerJwt, dupFix, dupPortUuid, null);
        assertEquals("PAPER_TRADING_FAILED", dupRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(dupRun, "PAPER_CAPITAL_AMBIGUOUS"));

        // 6. Initial deposit below INR 10,000.00 -> fails closed PAPER_CAPITAL_INSUFFICIENT
        QualifiedFixture smallFix = createStageAbcFixture("p24-small-init", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID smallPortUuid = createPaperPortfolio(ownerJwt, "P24 SmallInit " + UUID.randomUUID(), "INR");
        postLedgerTx(smallPortUuid, ownerJwt, "p24-small-9999", "DEPOSIT", "INR", "9999.99000000", "INITIAL_CAPITAL", start62d);
        JsonNode smallRun = executeRun(ownerJwt, smallFix, smallPortUuid, null);
        assertEquals("PAPER_TRADING_FAILED", smallRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(smallRun, "PAPER_CAPITAL_BELOW_MINIMUM"));

        // 7. Transfer-prefixed deposit only (no eligible initial capital DEPOSIT) -> fails closed PAPER_CAPITAL_UNRELATED_ONLY
        QualifiedFixture xferFix = createStageAbcFixture("p24-xfer-only", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID xferPortUuid = createPaperPortfolio(ownerJwt, "P24 XferOnly " + UUID.randomUUID(), "INR");
        postLedgerTx(xferPortUuid, ownerJwt, "transfer:p24-xfer-10000", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        JsonNode xferRun = executeRun(ownerJwt, xferFix, xferPortUuid, null);
        assertEquals("PAPER_TRADING_FAILED", xferRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(xferRun, "PAPER_CAPITAL_UNRELATED_ONLY"));
    }

    // =========================================================================
    // REAUDIT-23-03: Explicit Snapshot Isolation, Connection & Concurrency Tests
    // =========================================================================

    @Test
    void reaudit2303_enforcesRepeatableReadSingleConnectionAndHandlesConcurrentMutationsSafely() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        QualifiedFixture fix = createStageAbcFixture("p24-conc", ownerUser, StrategyLifecycleState.PAPER_TRADING);
        UUID portUuid = createPaperPortfolio(ownerJwt, "P24 Snapshot " + UUID.randomUUID(), "INR");
        String initTxUuid = postLedgerTx(portUuid, ownerJwt, "p24-snap-init", "DEPOSIT", "INR", "10000.00000000", "INITIAL_CAPITAL", start62d);
        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sess = createPaperSession(ownerUser, fix.ver(), port, ownerRiskCfg, start62d);
        seedClosedPatternTrades(fix.ver(), port, sess, start62d.plusSeconds(60),
            40, new BigDecimal("25.00000000"), 10, new BigDecimal("-15.00000000"), BigDecimal.ZERO);
        postLedgerTx(portUuid, ownerJwt, "p24-snap-gross", "REALIZED_GROSS_PNL", "INR", "850.00000000", "PAPER_POSITION", start62d.plusSeconds(120));
        seedPaperLedgerAggregate(port, sess, "p24-snap", new BigDecimal("850.00000000"), BigDecimal.ZERO);

        // Seed an OPEN position, a non-critical RiskEvent+Violation, and an ORDER for concurrent mutation scenarios
        InstrumentEntity btc = instrumentRepository.findBySymbol("BTC").orElseThrow();
        Long openPosId = new TransactionTemplate(transactionManager).execute(st -> {
            PaperPositionEntity open = new PaperPositionEntity();
            open.setExternalUuid(UuidV7Generator.generate());
            open.setPaperTradingSession(sess);
            open.setStrategyVersion(fix.ver());
            open.setInstrument(btc);
            open.setPortfolio(port);
            open.setDirection(TradeSide.LONG);
            open.setStatus(PositionStatus.OPEN);
            open.setSettlementCurrency("INR");
            open.setQuantity(new BigDecimal("0.010000000000"));
            open.setEntryPrice(new BigDecimal("85000.00000000"));
            open.setMarkPrice(new BigDecimal("85100.00000000"));
            open.setLeverage(new BigDecimal("2.0000"));
            open.setOpenedAtUtc(start62d.plusSeconds(300));
            return paperPositionRepository.saveAndFlush(open).getId();
        });
        Long orderId = new TransactionTemplate(transactionManager).execute(st -> {
            PaperOrderEntity o = new PaperOrderEntity();
            o.setExternalUuid(UuidV7Generator.generate());
            o.setPaperTradingSession(sess);
            o.setInstrument(btc);
            o.setClientOrderId("p24-ord-" + UUID.randomUUID().toString().substring(0, 8));
            o.setIdempotencyKey("p24-ord-idemp-" + UUID.randomUUID());
            o.setCorrelationId("p24-ord-corr");
            o.setDirection(TradeSide.LONG);
            o.setIntent(OrderIntent.ENTRY);
            o.setOrderType(OrderType.MARKET);
            o.setQuantity(new BigDecimal("0.010000000000"));
            o.setFilledQuantity(BigDecimal.ZERO);
            o.setRemainingQuantity(new BigDecimal("0.010000000000"));
            o.setRequestedPrice(new BigDecimal("85000.00000000"));
            o.setStatus(OrderStatus.SUBMITTED);
            return paperOrderRepository.saveAndFlush(o).getId();
        });
        Long riskEventId = new TransactionTemplate(transactionManager).execute(st -> {
            RiskEventEntity ev = new RiskEventEntity();
            ev.setExternalUuid(UuidV7Generator.generate());
            ev.setRiskConfiguration(ownerRiskCfg);
            ev.setPortfolio(port);
            ev.setEventCategory(RiskEventCategory.MARGIN_WARNING);
            ev.setSeverity(RiskEventSeverity.WARNING);
            ev.setActionTaken("ALERT");
            ev.setCorrelationId("p24-risk-corr");
            ev.setDetail("P24 non-critical alert");
            ev.setOccurredAtUtc(Instant.now());
            RiskEventEntity savedEv = riskEventRepository.saveAndFlush(ev);

            RiskViolationEntity rv = new RiskViolationEntity();
            rv.setRiskEvent(savedEv);
            rv.setRiskConfiguration(ownerRiskCfg);
            rv.setStrategyVersion(fix.ver());
            rv.setRuleCode("WARN_RULE");
            rv.setConfiguredLimit("1");
            rv.setObservedValue("1");
            riskViolationRepository.saveAndFlush(rv);
            return savedEv.getId();
        });

        // 1. READ_COMMITTED inherited outer transaction MUST FAIL CLOSED (SNAPSHOT_ISOLATION_REQUIRED) & persist ZERO runs!
        long runsBeforeFail = validationRunRepository.count();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                ownerUser.getId(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
            )
        );
        try {
            TransactionTemplate rcTx = new TransactionTemplate(transactionManager);
            rcTx.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
            BusinessRuleViolationException rcEx = assertThrows(BusinessRuleViolationException.class, () ->
                rcTx.execute(st -> qualificationService.createAndEvaluateRun(
                    new CreateQualificationRunRequest(
                        fix.ver().getExternalUuid(), fix.bt().getExternalUuid(),
                        fix.oos().getExternalUuid(), fix.wf().getExternalUuid(),
                        portUuid, 30, "p24-rc-fail"
                    ),
                    ownerUser.getId(), "127.0.0.1", "p24-rc-corr"
                ))
            );
            assertEquals("SNAPSHOT_ISOLATION_REQUIRED", rcEx.getErrorCode());
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertEquals(runsBeforeFail, validationRunRepository.count());

        // 2. Split-transaction / non-transactional call to reconciliation MUST FAIL CLOSED (Propagation.MANDATORY)
        assertThrows(IllegalTransactionStateException.class, () ->
            reconciliationService.computeReadOnlyReconciliationForQualification(portUuid)
        );

        // 3. Simulated mid-scan exception / rollback persists zero partial validation runs
        TransactionTemplate brokenTx = new TransactionTemplate(transactionManager);
        brokenTx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                ownerUser.getId(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
            )
        );
        try {
            assertThrows(RuntimeException.class, () ->
                brokenTx.execute(st -> {
                    qualificationService.createAndEvaluateRun(
                        new CreateQualificationRunRequest(
                            fix.ver().getExternalUuid(), fix.bt().getExternalUuid(),
                            fix.oos().getExternalUuid(), fix.wf().getExternalUuid(),
                            portUuid, 30, "p24-rollback-key"
                        ),
                        ownerUser.getId(), "127.0.0.1", "p24-rb-corr"
                    );
                    throw new IllegalStateException("Simulated connection/transaction interruption before commit");
                })
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertEquals(runsBeforeFail, validationRunRepository.count());

        // 4. Watermark drift on versionSum or riskViolationAcknowledgedCount detects updates/deletes even if count/maxId match!
        var baseWm = new StrategyQualificationService.SnapshotWatermarks(
            1L, 1L, start62d, 51L, 51L, start62d, 3L, 3L,
            10L, 51L, 51L, start62d, 10L, 1L, 1L, 0L, 2L, 2L, 1L, 1L, 1L, 1L, 0L
        );
        var versionChangedWm = new StrategyQualificationService.SnapshotWatermarks(
            1L, 1L, start62d, 51L, 51L, start62d, 3L, 3L,
            11L, 51L, 51L, start62d, 11L, 1L, 1L, 0L, 2L, 2L, 1L, 1L, 1L, 1L, 0L
        );
        var driftedRes = StrategyQualificationService.verifySnapshotConsistency(
            baseWm, versionChangedWm, List.of(), List.of(), List.of(), port.getId(), fix.ver().getId()
        );
        assertFalse(driftedRes.consistent());

        // 5. Concurrent writers performing insert, OPEN->CLOSED update, order status update, risk acknowledgement,
        //    reconciliation, and reversal while qualification runs in another REPEATABLE_READ transaction
        ExecutorService exec = Executors.newFixedThreadPool(2);
        CountDownLatch readerEntered = new CountDownLatch(1);
        Future<QualificationRunResponse> readerFuture = exec.submit((Callable<QualificationRunResponse>) () -> {
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                    ownerUser.getId(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
                )
            );
            try {
                TransactionTemplate rr = new TransactionTemplate(transactionManager);
                rr.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
                return rr.execute(st -> {
                    readerEntered.countDown();
                    return qualificationService.createAndEvaluateRun(
                        new CreateQualificationRunRequest(
                            fix.ver().getExternalUuid(), fix.bt().getExternalUuid(),
                            fix.oos().getExternalUuid(), fix.wf().getExternalUuid(),
                            portUuid, 30, "p24-conc-run"
                        ),
                        ownerUser.getId(), "127.0.0.1", "p24-conc-corr"
                    );
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        Future<?> writerFuture = exec.submit(() -> {
            try {
                assertTrue(readerEntered.await(5, TimeUnit.SECONDS));
                // Update OPEN -> CLOSED position, update order, acknowledge risk event, and run reconciliation
                new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
                    jdbcTemplate.update(
                        "UPDATE paper_positions SET status = 'CLOSED', closed_at_utc = ?, version = version + 1 WHERE id = ?",
                        java.sql.Timestamp.from(Instant.now()), openPosId
                    );
                    jdbcTemplate.update(
                        "UPDATE paper_orders SET status = 'CANCELLED', version = version + 1 WHERE id = ?",
                        orderId
                    );
                    jdbcTemplate.update(
                        "UPDATE risk_events SET acknowledged_by_user_id = ?, resolved_at_utc = ? WHERE id = ?",
                        ownerUser.getId(), java.sql.Timestamp.from(Instant.now()), riskEventId
                    );
                });
                SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(
                        ownerUser.getId(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_PAPER_READ))
                    )
                );
                reconciliationService.reconcilePortfolio(
                    portUuid, "INR", ownerUser.getId(), true, "127.0.0.1", "p24-conc-recon"
                );
            } catch (Exception ex) {
                throw new RuntimeException(ex);
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        QualificationRunResponse concResponse = readerFuture.get(30, TimeUnit.SECONDS);
        writerFuture.get(30, TimeUnit.SECONDS);
        exec.shutdownNow();

        // Consistent snapshot (either 50 before writer or 51 after writer; never broken) + verified snapshot consistent
        int tradesSeen = concResponse.summary().paperProgress().actualCompletedTrades();
        assertTrue(tradesSeen == 50 || tradesSeen == 51);
        ValidationEvidenceEntity evRow = validationEvidenceRepository
            .findByValidationRun_Id(validationRunRepository.findByExternalUuid(concResponse.runUuid()).orElseThrow().getId())
            .get(0);
        assertTrue(objectMapper.readTree(evRow.getPayloadJson()).path("paperSnapshotConsistent").asBoolean());

        // 6. Post-qualification reversal + position delete -> subsequent run sees reversal cleanly & fails closed
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                adminUser.getId(), null, List.of(new SimpleGrantedAuthority(RbacConstants.PERM_LEDGER_REVERSAL))
            )
        );
        try {
            portfolioLedgerService.reverseTransaction(
                UUID.fromString(initTxUuid),
                new ReversePortfolioTransactionRequest("p24-rev-after", "Concurrent reversal check"),
                adminUser.getId(), "127.0.0.1", "p24-rev-corr"
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            jdbcTemplate.update("DELETE FROM paper_positions WHERE id = ?", openPosId)
        );
        JsonNode postRevRun = executeRun(ownerJwt, fix, portUuid, "p24-post-rev-run");
        assertEquals("PAPER_TRADING_FAILED", postRevRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(postRevRun, "PAPER_CAPITAL_MISSING"));
    }

    // =========================================================================
    // Test Helpers
    // =========================================================================

    private UUID createPaperPortfolio(String jwt, String name, String currency) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"PAPER\",\"portfolioName\":\"%s\",\"reportingCurrency\":\"%s\"}".formatted(name, currency)))
            .andExpect(status().isCreated())
            .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("externalUuid").asString());
    }

    private String postLedgerTx(
        UUID portfolioUuid, String jwt, String idempKey, String entryType,
        String currency, String signedAmount, String refType, Instant occurredAtUtc
    ) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/portfolios/{portfolioUuid}/transactions", portfolioUuid)
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"%s",
                      "entryType":"%s",
                      "settlementCurrency":"%s",
                      "signedAmountSettlement":%s,
                      "marginDeltaSettlement":0.00000000,
                      "referenceEntityType":"%s",
                      "referenceEntityId":1,
                      "occurredAtUtc":"%s"
                    }
                    """.formatted(idempKey, entryType, currency, signedAmount, refType, occurredAtUtc)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
    }

    private JsonNode executeRun(String jwt, QualifiedFixture fix, UUID portfolioUuid, String idempKey) throws Exception {
        String idempField = idempKey == null ? "" : ",\"idempotencyKey\":\"" + idempKey + "\"";
        MvcResult res = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid":"%s",
                      "backtestRunUuid":"%s",
                      "oosBacktestRunUuid":"%s",
                      "walkForwardRunUuid":"%s",
                      "paperPortfolioUuid":"%s"%s
                    }
                    """.formatted(fix.ver().getExternalUuid(), fix.bt().getExternalUuid(),
                    fix.oos().getExternalUuid(), fix.wf().getExternalUuid(), portfolioUuid, idempField)))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    private JsonNode readEvidence(UUID runUuid) throws Exception {
        ValidationRunEntity run = validationRunRepository.findByExternalUuid(runUuid).orElseThrow();
        List<ValidationEvidenceEntity> evs = validationEvidenceRepository.findByValidationRun_Id(run.getId());
        assertFalse(evs.isEmpty());
        return objectMapper.readTree(evs.get(0).getPayloadJson());
    }

    private static boolean hasFailureCode(JsonNode runNode, String code) {
        for (JsonNode f : runNode.path("failures")) {
            if (code.equals(f.path("failureCode").asString())) {
                return true;
            }
        }
        return false;
    }

    private PaperTradingSessionEntity createPaperSession(
        UserEntity owner, StrategyVersionEntity ver, PortfolioEntity portfolio,
        RiskConfigurationEntity riskCfg, Instant startedAtUtc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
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
            return paperSessionRepository.saveAndFlush(s);
        });
    }

    private void seedClosedPatternTrades(
        StrategyVersionEntity ver, PortfolioEntity portfolio, PaperTradingSessionEntity session,
        Instant startTime, int winCount, BigDecimal winGross, int lossCount, BigDecimal lossGross, BigDecimal feePerTrade
    ) {
        InstrumentEntity btc = instrumentRepository.findBySymbol("BTC").orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            int total = winCount + lossCount;
            int placedWins = 0;
            int placedLosses = 0;
            for (int i = 0; i < total; i++) {
                boolean isLoss = placedLosses < lossCount && (placedWins >= winCount || i % 5 == 4);
                if (isLoss) placedLosses++; else placedWins++;
                BigDecimal gross = isLoss ? lossGross : winGross;
                BigDecimal net = gross.subtract(feePerTrade);

                PaperPositionEntity p = new PaperPositionEntity();
                p.setExternalUuid(UuidV7Generator.generate());
                p.setPaperTradingSession(session);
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
                p.setRealizedGrossPnl(gross);
                p.setPostedFees(feePerTrade);
                p.setPostedFundingSigned(BigDecimal.ZERO);
                p.setAnalyticalSlippageVsReq(BigDecimal.ZERO);
                p.setNetPnlCumulative(net);
                p.setOpenedAtUtc(startTime.plus(i + 1L, ChronoUnit.SECONDS));
                p.setClosedAtUtc(startTime.plus(i + 2L, ChronoUnit.SECONDS));
                paperPositionRepository.save(p);
            }
            paperPositionRepository.flush();
        });
    }

    private void seedPaperLedgerAggregate(
        PortfolioEntity portfolio, PaperTradingSessionEntity session,
        String tag, BigDecimal totalGross, BigDecimal totalFees
    ) {
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            if (totalGross.compareTo(BigDecimal.ZERO) != 0) {
                PaperTransactionEntity g = new PaperTransactionEntity();
                g.setExternalUuid(UuidV7Generator.generate());
                g.setPortfolio(portfolio);
                g.setPaperTradingSession(session);
                g.setIdempotencyKey("paper-gross-" + tag + "-" + UUID.randomUUID());
                g.setTxType(PaperTransactionType.REALIZED_GROSS_PNL);
                g.setCountsTowardTradingPnl(true);
                g.setSettlementCurrency("INR");
                g.setSignedAmountSettlement(totalGross);
                g.setOccurredAtUtc(Instant.now());
                paperTransactionRepository.save(g);
            }
            if (totalFees.compareTo(BigDecimal.ZERO) != 0) {
                PaperTransactionEntity f = new PaperTransactionEntity();
                f.setExternalUuid(UuidV7Generator.generate());
                f.setPortfolio(portfolio);
                f.setPaperTradingSession(session);
                f.setIdempotencyKey("paper-fee-" + tag + "-" + UUID.randomUUID());
                f.setTxType(PaperTransactionType.FEE);
                f.setCountsTowardTradingPnl(true);
                f.setSettlementCurrency("INR");
                f.setSignedAmountSettlement(totalFees);
                f.setOccurredAtUtc(Instant.now());
                paperTransactionRepository.save(f);
            }
            paperTransactionRepository.flush();
        });
    }

    private QualifiedFixture createStageAbcFixture(
        String prefix, UserEntity owner, StrategyLifecycleState state
    ) throws Exception {
        String uniq = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        String dsl = "{\"indicators\":[{\"alias\":\"sma_2\",\"indicator\":\"SMA\",\"period\":2}]}";
        String sha = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest((dsl + uniq).getBytes(StandardCharsets.UTF_8))
        );
        StrategyVersionEntity ver = new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setOwnerUser(owner);
            s.setSlug(uniq);
            s.setName("P24 Strategy " + uniq);
            StrategyEntity savedS = strategyRepository.saveAndFlush(s);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(savedS);
            v.setCreatedBy(owner);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setSpecSha256(sha);
            v.setDslSpecJson(dsl);
            v.setLifecycleState(state);
            v.setIsImmutable(true);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });

        BacktestRunEntity bt = seedCompletedBacktest(ver, owner, BacktestRunMode.IN_SAMPLE,
            Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"));
        BacktestRunEntity oos = seedCompletedBacktest(ver, owner, BacktestRunMode.OUT_OF_SAMPLE,
            Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"));
        WalkForwardRunEntity wf = seedCompletedWalkForward(ver, owner);
        return new QualifiedFixture(ver, bt, oos, wf);
    }

    private BacktestRunEntity seedCompletedBacktest(
        StrategyVersionEntity ver, UserEntity requester, BacktestRunMode mode, Instant startUtc, Instant endUtc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            MarketDataSourceEntity src = marketDataSourceRepository
                .findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST).orElseThrow();
            BacktestRunEntity bt = new BacktestRunEntity();
            bt.setExternalUuid(UuidV7Generator.generate());
            bt.setStrategyVersion(ver);
            bt.setRequestedBy(requester);
            bt.setMarketDataSource(src);
            bt.setStatus(BacktestStatus.COMPLETED);
            bt.setStrategySpecHash(ver.getSpecSha256());
            bt.setIsDegraded(false);
            bt.setCorrelationId("p24-bt-" + UUID.randomUUID().toString().substring(0, 8));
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
            m.setGrossPnl(new BigDecimal("500.00000000"));
            m.setFinalEquity(new BigDecimal("10500.00000000"));
            m.setGrossProfit(new BigDecimal("800.00000000"));
            m.setGrossLoss(new BigDecimal("300.00000000"));
            m.setTotalFees(new BigDecimal("20.00000000"));
            m.setTotalFunding(BigDecimal.ZERO);
            m.setTotalSlippage(new BigDecimal("10.00000000"));
            m.setNetPnl(new BigDecimal("470.00000000"));
            m.setNetReturnPct(new BigDecimal("4.7000"));
            m.setProfitFactor(new BigDecimal("1.8000"));
            m.setMaxDrawdownPct(new BigDecimal("4.0000"));
            m.setExpectancyPerTrade(new BigDecimal("12.00000000"));
            m.setTotalTrades(60);
            m.setWinningTrades(40);
            m.setLosingTrades(20);
            backtestMetricsRepository.saveAndFlush(m);
            return savedBt;
        });
    }

    private WalkForwardRunEntity seedCompletedWalkForward(StrategyVersionEntity ver, UserEntity requester) {
        return new TransactionTemplate(transactionManager).execute(st -> {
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

    private RiskConfigurationEntity ensureRiskConfig(UserEntity owner) throws Exception {
        List<RiskConfigurationEntity> existing = riskConfigurationRepository.findAll();
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        MvcResult initCfgRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + owner.getId())
                .header("Authorization", "Bearer " + riskOfficerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileCode\":\"P24_SIM_DEFAULT\",\"profileName\":\"P24 Paper Defaults\",\"reason\":\"Init P24 risk defaults\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID cfgUuid = UUID.fromString(objectMapper.readTree(initCfgRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString());
        return riskConfigurationRepository.findByExternalUuid(cfgUuid).orElseThrow();
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPass = "P24QualPass!2026#Aa";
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

    private record QualifiedFixture(
        StrategyVersionEntity ver,
        BacktestRunEntity bt,
        BacktestRunEntity oos,
        WalkForwardRunEntity wf
    ) {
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
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON "
                    + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'");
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
            try (Connection conn = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""
            ); Statement stmt = conn.createStatement()) {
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
