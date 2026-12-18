package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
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
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.QualificationStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.enums.WalkForwardSplitMethod;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.ValidationEvidenceRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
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
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.22 isolated MySQL 8.0.46 regression suite verifying:
 * - AUDIT-21-01: Authoritative initial eligible INR PAPER DEPOSIT resolution (no cash-balance or default fallback)
 * - AUDIT-21-02: Keyset cursor pagination (>1,000 closed & open positions), cross-page dual-ledger reconciliation,
 *                concurrent snapshot consistency, and fail-closed snapshot mismatch detection.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_22QualificationRemediationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_p22";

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
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private ValidationEvidenceRepository validationEvidenceRepository;
    @Autowired private StrategyQualificationService qualificationService;

    private MockMvc mockMvc;
    private String operatorJwt;
    private String riskOfficerJwt;
    private String adminJwt;
    private UserEntity operatorUser;
    private UserEntity adminUser;
    private RiskConfigurationEntity sharedRiskCfg;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-p22-");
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
            new Thread(Phase16_4_3_22QualificationRemediationIntegrationTest::cleanupDisposableMySql)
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
        registry.add("algoforge.market-data.redis.enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
    }

    @BeforeEach
    void setupEach() throws Exception {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        this.operatorJwt = ensureUserAndLogin("p22_op_1", RbacConstants.ROLE_OPERATOR);
        this.riskOfficerJwt = ensureUserAndLogin("p22_risk_1", RbacConstants.ROLE_RISK_OFFICER);
        this.adminJwt = ensureUserAndLogin("p22_admin_1", RbacConstants.ROLE_ADMIN);
        this.operatorUser = userRepository.findByUsername("p22_op_1").orElseThrow();
        this.adminUser = userRepository.findByUsername("p22_admin_1").orElseThrow();
        this.sharedRiskCfg = ensureRiskConfig(this.operatorUser);
    }

    // =========================================================================
    // AUDIT-21-01: Authoritative Initial INR PAPER Capital Tests
    // =========================================================================

    @Test
    void audit2101_positiveAndNegativePnlAnchorReturnsAndDrawdownToOriginalDepositNotCurrentCash() throws Exception {
        // Case A: +4,000 profit pushed current cashBalance from 10,000 -> 14,000 INR.
        // Authoritative starting capital MUST stay 10,000.00 (netReturnPct = +40.0000%, NOT 4000/14000).
        QualifiedStageAbcFixture gainFix = createStageAbcFixture("p22-pos-pnl");
        UUID gainPortfolioUuid = createPaperPortfolio("P22 Gain Vault " + UUID.randomUUID(), "INR");
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        postLedgerTx(gainPortfolioUuid, operatorJwt, "p22-pos-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        postLedgerTx(gainPortfolioUuid, operatorJwt, "p22-pos-pnl-1", "REALIZED_GROSS_PNL", "INR", "4250.00000000", "PAPER_POSITION", start62d.plus(1, ChronoUnit.HOURS));
        postLedgerTx(gainPortfolioUuid, operatorJwt, "p22-pos-fee-1", "FEE", "INR", "-250.00000000", "FEE_RECORD", start62d.plus(2, ChronoUnit.HOURS));

        PortfolioEntity gainPortfolio = portfolioRepository.findByExternalUuid(gainPortfolioUuid).orElseThrow();
        PaperTradingSessionEntity gainSession = createPaperSession(operatorUser, gainFix.ver(), gainPortfolio, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        // 50 closed trades: 38 wins (+150 gross, -6.25 fee -> +143.75? Easier: 40 wins of +106.25 gross / -6.25 fee = +100 -> +4000? Let's make exact 4250 gross, 250 fee:
        // 40 wins * (+130 gross - 5 fee = +125 net) = +5000 net; 10 losses * (-95 gross - 5 fee = -100 net) = -1000 net => totalNet=+4000, gross=+4250, fee=250!)
        seedClosedPatternTrades(gainFix.ver(), gainPortfolio, gainSession, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("130.00000000"), 10, new BigDecimal("-95.00000000"), new BigDecimal("5.00000000"));
        seedPaperLedgerAggregate(gainPortfolio, gainSession, "gain-agg", new BigDecimal("4250.00000000"), new BigDecimal("-250.00000000"));

        JsonNode gainRun = executeValidationRun(gainFix, gainPortfolioUuid);
        assertEquals("READY_FOR_INDEPENDENT_REVIEW", gainRun.path("qualificationStatus").asString());
        assertEquals("PASS", gainRun.path("overallOutcome").asString());
        JsonNode gainSnap = readEvidenceJson(UUID.fromString(gainRun.path("runUuid").asString()));
        assertEquals(0, new BigDecimal("10000.00000000").compareTo(new BigDecimal(gainSnap.path("paperStartingCapitalInr").asString())));
        assertEquals(0, new BigDecimal("4000.00000000").compareTo(new BigDecimal(gainSnap.path("paperNetPnlInr").asString())));
        assertEquals(0, new BigDecimal("40.0000").compareTo(new BigDecimal(gainSnap.path("paperNetReturnPct").asString())));

        // Case B: Drawdown check anchored to original 10,000.00 (even when net is negative pushing cash < 10,000 -> 9,100 cash!)
        // Wait: 10,000 - 900 = 9,100 (9% drawdown > 8% max DD) -> MUST fail PAPER_DRAWDOWN_EXCEEDED even if post-loss cash or positive peak differed;
        // Let's also verify a -500.00 net P&L (cash 9,500) -> netReturnPct = -5.0000% (anchored to 10,000, NOT 9,500).
        QualifiedStageAbcFixture lossFix = createStageAbcFixture("p22-neg-pnl");
        UUID lossPortfolioUuid = createPaperPortfolio("P22 Loss Vault " + UUID.randomUUID(), "INR");
        postLedgerTx(lossPortfolioUuid, operatorJwt, "p22-neg-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        postLedgerTx(lossPortfolioUuid, operatorJwt, "p22-neg-pnl-1", "REALIZED_GROSS_PNL", "INR", "-250.00000000", "PAPER_POSITION", start62d.plus(1, ChronoUnit.HOURS));
        postLedgerTx(lossPortfolioUuid, operatorJwt, "p22-neg-fee-1", "FEE", "INR", "-250.00000000", "FEE_RECORD", start62d.plus(2, ChronoUnit.HOURS));

        PortfolioEntity lossPortfolio = portfolioRepository.findByExternalUuid(lossPortfolioUuid).orElseThrow();
        PaperTradingSessionEntity lossSession = createPaperSession(operatorUser, lossFix.ver(), lossPortfolio, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        // 25 wins * (+40 gross - 5 fee = +35) = +875 net; 25 losses * (-50 gross - 5 fee = -55) = -1375 net => totalNet = -500, gross = -250, fee = 250!
        seedClosedPatternTrades(lossFix.ver(), lossPortfolio, lossSession, start62d.plus(10, ChronoUnit.MINUTES),
            25, new BigDecimal("40.00000000"), 25, new BigDecimal("-50.00000000"), new BigDecimal("5.00000000"));
        seedPaperLedgerAggregate(lossPortfolio, lossSession, "loss-agg", new BigDecimal("-250.00000000"), new BigDecimal("-250.00000000"));

        JsonNode lossRun = executeValidationRun(lossFix, lossPortfolioUuid);
        assertEquals("PAPER_TRADING_FAILED", lossRun.path("qualificationStatus").asString());
        JsonNode lossSnap = readEvidenceJson(UUID.fromString(lossRun.path("runUuid").asString()));
        assertEquals(0, new BigDecimal("10000.00000000").compareTo(new BigDecimal(lossSnap.path("paperStartingCapitalInr").asString())));
        assertEquals(0, new BigDecimal("-500.00000000").compareTo(new BigDecimal(lossSnap.path("paperNetPnlInr").asString())));
        assertEquals(0, new BigDecimal("-5.0000").compareTo(new BigDecimal(lossSnap.path("paperNetReturnPct").asString())));
    }

    @Test
    void audit2101_initialDepositBelowTenThousandFailsClosed() throws Exception {
        QualifiedStageAbcFixture fix = createStageAbcFixture("p22-low-cap");
        UUID portUuid = createPaperPortfolio("P22 LowCap " + UUID.randomUUID(), "INR");
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        postLedgerTx(portUuid, operatorJwt, "p22-low-init", "DEPOSIT", "INR", "9999.99000000", "MANUAL_ADJUSTMENT", start62d);
        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sess = createPaperSession(operatorUser, fix.ver(), port, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        seedClosedPatternTrades(fix.ver(), port, sess, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("100.00000000"), 10, new BigDecimal("-80.00000000"), BigDecimal.ZERO);

        JsonNode run = executeValidationRun(fix, portUuid);
        assertEquals("PAPER_TRADING_FAILED", run.path("qualificationStatus").asString());
        assertEquals("FAIL", run.path("overallOutcome").asString());
        assertTrue(hasFailureCode(run, "PAPER_CAPITAL_BELOW_MINIMUM"));
    }

    @Test
    void audit2101_laterAdditionalDepositAfterTradingIsIgnoredAndCannotRescueSubMinimumInitialCapital() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);

        // Case A: Valid 10,000 initial + 50,000 later top-up -> starting capital MUST stay 10,000.00
        QualifiedStageAbcFixture topUpFix = createStageAbcFixture("p22-later-topup");
        UUID portA = createPaperPortfolio("P22 LaterAdd " + UUID.randomUUID(), "INR");
        postLedgerTx(portA, operatorJwt, "p22-later-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        postLedgerTx(portA, operatorJwt, "p22-later-pnl", "REALIZED_GROSS_PNL", "INR", "1000.00000000", "PAPER_POSITION", start62d.plus(1, ChronoUnit.HOURS));
        postLedgerTx(portA, operatorJwt, "p22-later-add", "DEPOSIT", "INR", "50000.00000000", "MANUAL_ADJUSTMENT", start62d.plus(5, ChronoUnit.DAYS));
        PortfolioEntity portEntityA = portfolioRepository.findByExternalUuid(portA).orElseThrow();
        PaperTradingSessionEntity sessA = createPaperSession(operatorUser, topUpFix.ver(), portEntityA, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        // 40 wins (+30) + 10 losses (-20) = +1,000 net on 10,000 = +10.0000% (NOT 1000/60000)
        seedClosedPatternTrades(topUpFix.ver(), portEntityA, sessA, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("30.00000000"), 10, new BigDecimal("-20.00000000"), BigDecimal.ZERO);
        seedPaperLedgerAggregate(portEntityA, sessA, "later-agg", new BigDecimal("1000.00000000"), BigDecimal.ZERO);

        JsonNode runA = executeValidationRun(topUpFix, portA);
        assertEquals("READY_FOR_INDEPENDENT_REVIEW", runA.path("qualificationStatus").asString());
        JsonNode snapA = readEvidenceJson(UUID.fromString(runA.path("runUuid").asString()));
        assertEquals(0, new BigDecimal("10000.00000000").compareTo(new BigDecimal(snapA.path("paperStartingCapitalInr").asString())));
        assertEquals(0, new BigDecimal("10.0000").compareTo(new BigDecimal(snapA.path("paperNetReturnPct").asString())));

        // Case B: Sub-minimum 6,000 initial + 20,000 later top-up -> MUST STILL FAIL closed (PAPER_CAPITAL_BELOW_MINIMUM)
        QualifiedStageAbcFixture rescueAttemptFix = createStageAbcFixture("p22-rescue-topup");
        UUID portB = createPaperPortfolio("P22 RescueFail " + UUID.randomUUID(), "INR");
        postLedgerTx(portB, operatorJwt, "p22-resc-init", "DEPOSIT", "INR", "6000.00000000", "MANUAL_ADJUSTMENT", start62d);
        postLedgerTx(portB, operatorJwt, "p22-resc-pnl", "REALIZED_GROSS_PNL", "INR", "100.00000000", "PAPER_POSITION", start62d.plus(1, ChronoUnit.HOURS));
        postLedgerTx(portB, operatorJwt, "p22-resc-add", "DEPOSIT", "INR", "20000.00000000", "MANUAL_ADJUSTMENT", start62d.plus(5, ChronoUnit.DAYS));
        PortfolioEntity portEntityB = portfolioRepository.findByExternalUuid(portB).orElseThrow();
        PaperTradingSessionEntity sessB = createPaperSession(operatorUser, rescueAttemptFix.ver(), portEntityB, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        seedClosedPatternTrades(rescueAttemptFix.ver(), portEntityB, sessB, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("30.00000000"), 10, new BigDecimal("-20.00000000"), BigDecimal.ZERO);

        JsonNode runB = executeValidationRun(rescueAttemptFix, portB);
        assertEquals("PAPER_TRADING_FAILED", runB.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(runB, "PAPER_CAPITAL_BELOW_MINIMUM"));
    }

    @Test
    void audit2101_missingInitialDepositFailsClosedWithoutFallbackDefault() throws Exception {
        QualifiedStageAbcFixture fix = createStageAbcFixture("p22-missing-dep");
        UUID portUuid = createPaperPortfolio("P22 NoDeposit " + UUID.randomUUID(), "INR");
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sess = createPaperSession(operatorUser, fix.ver(), port, sharedRiskCfg, start62d);
        seedClosedPatternTrades(fix.ver(), port, sess, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("100.00000000"), 10, new BigDecimal("-80.00000000"), BigDecimal.ZERO);

        JsonNode run = executeValidationRun(fix, portUuid);
        assertEquals("PAPER_TRADING_FAILED", run.path("qualificationStatus").asString());
        assertEquals("FAIL", run.path("overallOutcome").asString());
        assertTrue(hasFailureCode(run, "PAPER_CAPITAL_MISSING"));
    }

    @Test
    void audit2101_duplicateOrAmbiguousInitializationFailsClosed() throws Exception {
        QualifiedStageAbcFixture fix = createStageAbcFixture("p22-dup-init");
        UUID portUuid = createPaperPortfolio("P22 DupInit " + UUID.randomUUID(), "INR");
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        postLedgerTx(portUuid, operatorJwt, "paper-init-inr-10000:dup1", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        postLedgerTx(portUuid, operatorJwt, "paper-init-inr-10000:dup2", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d.plusSeconds(10));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sess = createPaperSession(operatorUser, fix.ver(), port, sharedRiskCfg, start62d.plus(5, ChronoUnit.MINUTES));
        seedClosedPatternTrades(fix.ver(), port, sess, start62d.plus(10, ChronoUnit.MINUTES),
            40, new BigDecimal("100.00000000"), 10, new BigDecimal("-80.00000000"), BigDecimal.ZERO);

        JsonNode run = executeValidationRun(fix, portUuid);
        assertEquals("PAPER_TRADING_FAILED", run.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(run, "PAPER_CAPITAL_AMBIGUOUS"));
    }

    @Test
    void audit2101_currencyAndScopeIsolationRejectUsdAndLivePortfolios() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);

        // Case A: USD reportingCurrency portfolio
        QualifiedStageAbcFixture usdPortFix = createStageAbcFixture("p22-usd-port");
        UUID usdPortUuid = createPaperPortfolio("P22 USD Vault " + UUID.randomUUID(), "USD");
        postLedgerTx(usdPortUuid, operatorJwt, "p22-usd-1", "DEPOSIT", "USD", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        JsonNode usdPortRun = executeValidationRun(usdPortFix, usdPortUuid);
        assertEquals("PAPER_TRADING_FAILED", usdPortRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(usdPortRun, "PAPER_CURRENCY_INVALID"));

        // Case B: INR portfolio containing only a USD deposit
        QualifiedStageAbcFixture inrWithUsdDepFix = createStageAbcFixture("p22-usd-dep");
        UUID inrPortUuid = createPaperPortfolio("P22 INR-OnlyUsdDep " + UUID.randomUUID(), "INR");
        postLedgerTx(inrPortUuid, operatorJwt, "p22-usd-dep-1", "DEPOSIT", "USD", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        JsonNode inrUsdRun = executeValidationRun(inrWithUsdDepFix, inrPortUuid);
        assertEquals("PAPER_TRADING_FAILED", inrUsdRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(inrUsdRun, "PAPER_CAPITAL_CURRENCY_INVALID"));

        // Case C: LIVE portfolio strictly rejected (422 PAPER_SCOPE_REQUIRED)
        QualifiedStageAbcFixture liveFix = createStageAbcFixture("p22-live-iso");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA).orElseThrow();
        ExchangeAccountEntity adminExch = new TransactionTemplate(transactionManager).execute(st -> {
            ExchangeAccountEntity ea = new ExchangeAccountEntity();
            ea.setExternalUuid(UuidV7Generator.generate());
            ea.setUser(adminUser);
            ea.setExchange(delta);
            ea.setAccountLabel("p22-live-exch-" + UUID.randomUUID());
            ea.setEnvironmentMode(EnvironmentMode.SANDBOX);
            ea.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
            return exchangeAccountRepository.saveAndFlush(ea);
        });
        MvcResult liveRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"LIVE\",\"portfolioName\":\"P22 Live Iso " + UUID.randomUUID()
                    + "\",\"reportingCurrency\":\"INR\",\"exchangeAccountUuid\":\"" + adminExch.getExternalUuid() + "\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        String liveUuid = objectMapper.readTree(liveRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"strategyVersionUuid\":\"" + liveFix.ver().getExternalUuid()
                    + "\",\"backtestRunUuid\":\"" + liveFix.bt().getExternalUuid()
                    + "\",\"oosBacktestRunUuid\":\"" + liveFix.oos().getExternalUuid()
                    + "\",\"walkForwardRunUuid\":\"" + liveFix.wf().getExternalUuid()
                    + "\",\"paperPortfolioUuid\":\"" + liveUuid + "\"}"))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PAPER_SCOPE_REQUIRED"));
    }

    @Test
    void audit2101_reversedDepositAndTransferDepositAreRejected() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);

        // Case A: Initial deposit reversed via CORRECTION_REVERSAL
        QualifiedStageAbcFixture revFix = createStageAbcFixture("p22-rev-dep");
        UUID revPortUuid = createPaperPortfolio("P22 Reversed " + UUID.randomUUID(), "INR");
        String depositTxUuid = postLedgerTx(revPortUuid, operatorJwt, "p22-rev-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        mockMvc.perform(post("/api/v1/portfolios/transactions/{txUuid}/reverse", depositTxUuid)
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"idempotencyKey\":\"p22-rev-tx\",\"reason\":\"Reverse invalid test seed deposit\"}"))
            .andExpect(status().isCreated());
        JsonNode revRun = executeValidationRun(revFix, revPortUuid);
        assertEquals("PAPER_TRADING_FAILED", revRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(revRun, "PAPER_CAPITAL_MISSING"));

        // Case B: Transfer-tagged deposit rejected
        QualifiedStageAbcFixture xferFix = createStageAbcFixture("p22-xfer-dep");
        UUID xferPortUuid = createPaperPortfolio("P22 Transfer " + UUID.randomUUID(), "INR");
        postLedgerTx(xferPortUuid, operatorJwt, "transfer:internal-01", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        JsonNode xferRun = executeValidationRun(xferFix, xferPortUuid);
        assertEquals("PAPER_TRADING_FAILED", xferRun.path("qualificationStatus").asString());
        assertTrue(hasFailureCode(xferRun, "PAPER_CAPITAL_UNRELATED_ONLY"));
    }

    // =========================================================================
    // AUDIT-21-02: Pagination, Scoping, Dual-Ledger & Snapshot Consistency
    // =========================================================================

    @Test
    void audit2102_overOneThousandClosedPositionsAndOpenPositionsAreFullyCollectedReconciledAndIsolated() throws Exception {
        Instant start65d = Instant.now().minus(65, ChronoUnit.DAYS);

        // 1. > 1,000 CLOSED positions (1,250 closed across 7 batches of 200) + 1,050 OPEN positions seeded FIRST
        //    (verifies old PageRequest(0, 1000) truncation is completely eliminated, and open positions never count as completed).
        QualifiedStageAbcFixture fixA = createStageAbcFixture("p22-pag-a");
        QualifiedStageAbcFixture fixOther = createStageAbcFixture("p22-pag-other");
        UUID portUuid = createPaperPortfolio("P22 Over1K " + UUID.randomUUID(), "INR");
        postLedgerTx(portUuid, operatorJwt, "p22-over1k-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start65d);

        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sessA = createPaperSession(operatorUser, fixA.ver(), port, sharedRiskCfg, start65d);
        PaperTradingSessionEntity sessOther = createPaperSession(operatorUser, fixOther.ver(), port, sharedRiskCfg, start65d);

        // Seed 1,050 OPEN positions first so the first 1,000 IDs for fixA are ALL OPEN
        seedOpenPositions(fixA.ver(), port, sessA, start65d.plusSeconds(60), 1050);

        // Seed 200 CLOSED positions for a different strategy version (fixOther) to verify strict strategyVersion filtering
        seedClosedPatternTrades(fixOther.ver(), port, sessOther, start65d.plusSeconds(120),
            150, new BigDecimal("5.00000000"), 50, new BigDecimal("-3.00000000"), BigDecimal.ZERO);

        // Seed 1,250 CLOSED positions for fixA with identical opened_at_utc at boundaries to test stable ordering:
        // 1000 wins * (+3.00 gross - 0.50 fee = +2.50 net) = +2500 net
        // 250 losses * (-3.50 gross - 0.50 fee = -4.00 net) = -1000 net
        // => net = +1500.00, gross = +2125.00, fee = -625.00, PF = 2500/1000 = 2.5000 >= 1.5000
        seedClosedPatternTradesSameOpenedTimestamp(fixA.ver(), port, sessA, start65d.plusSeconds(180),
            1000, new BigDecimal("3.00000000"), 250, new BigDecimal("-3.50000000"), new BigDecimal("0.50000000"));

        // Match dual ledger across BOTH fixA + fixOther closed positions in port:
        // fixOther gross = 150*5 - 50*3 = +600.00, fees = 0
        // fixA gross = +2125.00, fees = -625.00 => portfolio gross = +2725.00, fees = -625.00
        postLedgerTx(portUuid, operatorJwt, "p22-1k-gross", "REALIZED_GROSS_PNL", "INR", "2725.00000000", "PAPER_POSITION", start65d.plus(1, ChronoUnit.DAYS));
        postLedgerTx(portUuid, operatorJwt, "p22-1k-fees", "FEE", "INR", "-625.00000000", "FEE_RECORD", start65d.plus(1, ChronoUnit.DAYS));
        seedPaperLedgerAggregate(port, sessA, "p22-1k", new BigDecimal("2725.00000000"), new BigDecimal("-625.00000000"));

        JsonNode run = executeValidationRun(fixA, portUuid);
        assertEquals("READY_FOR_INDEPENDENT_REVIEW", run.path("qualificationStatus").asString());
        assertEquals("PASS", run.path("overallOutcome").asString());
        JsonNode progress = run.path("summary").path("paperProgress");
        assertEquals(1250, progress.path("actualCompletedTrades").asInt());
        assertTrue(progress.path("reconciledWithLedger").asBoolean());

        JsonNode snap = readEvidenceJson(UUID.fromString(run.path("runUuid").asString()));
        assertEquals(1250, snap.path("paperTrades").asInt());
        assertTrue(snap.path("paperSnapshotConsistent").asBoolean());
        assertEquals(0, new BigDecimal("1500.00000000").compareTo(new BigDecimal(snap.path("paperNetPnlInr").asString())));
        assertEquals(0, new BigDecimal("15.0000").compareTo(new BigDecimal(snap.path("paperNetReturnPct").asString())));
    }

    @Test
    void audit2102_concurrentWriterAndInconsistentSnapshotDetection() throws Exception {
        Instant start62d = Instant.now().minus(62, ChronoUnit.DAYS);
        QualifiedStageAbcFixture fix = createStageAbcFixture("p22-conc");
        UUID portUuid = createPaperPortfolio("P22 Concurrent " + UUID.randomUUID(), "INR");
        postLedgerTx(portUuid, operatorJwt, "p22-conc-init", "DEPOSIT", "INR", "10000.00000000", "MANUAL_ADJUSTMENT", start62d);
        PortfolioEntity port = portfolioRepository.findByExternalUuid(portUuid).orElseThrow();
        PaperTradingSessionEntity sess = createPaperSession(operatorUser, fix.ver(), port, sharedRiskCfg, start62d);

        // Seed 600 initial closed positions (3 pages)
        seedClosedPatternTrades(fix.ver(), port, sess, start62d.plus(1, ChronoUnit.HOURS),
            450, new BigDecimal("2.00000000"), 150, new BigDecimal("-1.50000000"), BigDecimal.ZERO);

        // 1. Concurrent writer inserting rows while createAndEvaluateRun runs in another thread under MySQL REPEATABLE READ
        ExecutorService exec = Executors.newFixedThreadPool(2);
        CountDownLatch started = new CountDownLatch(1);
        Future<?> writer = exec.submit(() -> {
            started.countDown();
            for (int b = 0; b < 5; b++) {
                seedClosedPatternTrades(fix.ver(), port, sess, start62d.plus(2 + b, ChronoUnit.HOURS),
                    20, new BigDecimal("2.00000000"), 0, BigDecimal.ZERO, BigDecimal.ZERO);
            }
        });

        Future<QualificationRunResponse> reader = exec.submit((Callable<QualificationRunResponse>) () -> {
            assertTrue(started.await(5, TimeUnit.SECONDS));
            SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(
                    operatorUser.getId(),
                    null,
                    List.of(new SimpleGrantedAuthority(RbacConstants.PERM_RESEARCH_EXECUTE))
                )
            );
            try {
                TransactionTemplate rrTx = new TransactionTemplate(transactionManager);
                rrTx.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
                return rrTx.execute(st -> qualificationService.createAndEvaluateRun(
                    new CreateQualificationRunRequest(
                        fix.ver().getExternalUuid(),
                        fix.bt().getExternalUuid(),
                        fix.oos().getExternalUuid(),
                        fix.wf().getExternalUuid(),
                        portUuid,
                        30,
                        "p22-conc-read"
                    ),
                    operatorUser.getId(),
                    "127.0.0.1",
                    "p22-conc-corr"
                ));
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        writer.get(30, TimeUnit.SECONDS);
        QualificationRunResponse concResp = reader.get(30, TimeUnit.SECONDS);
        exec.shutdownNow();

        // Snapshot remains internally consistent (multiples of 20 committed before snapshot, >= 600, zero mid-batch tear)
        assertTrue(concResp.summary().paperProgress().actualCompletedTrades() >= 600);
        assertEquals(0, (concResp.summary().paperProgress().actualCompletedTrades() - 600) % 20);
        ValidationEvidenceEntity concEv = validationEvidenceRepository
            .findByValidationRun_Id(validationRunRepository.findByExternalUuid(concResp.runUuid()).orElseThrow().getId())
            .get(0);
        JsonNode concSnap = objectMapper.readTree(concEv.getPayloadJson());
        assertTrue(concSnap.path("paperSnapshotConsistent").asBoolean());

        // 2. Direct snapshot watermark drift verification fails closed cleanly (count/watermark mismatch)
        entityManager.clear();
        var preWatermarks = new com.algoforge.service.validation.StrategyQualificationService.SnapshotWatermarks(
            1L, 1L, Instant.now(), 600L, 600L, Instant.now(), 1L, 1L
        );
        var driftedPost = new com.algoforge.service.validation.StrategyQualificationService.SnapshotWatermarks(
            1L, 1L, Instant.now(), 601L, 601L, Instant.now().plusSeconds(1), 1L, 1L
        );
        var consistencyResult = StrategyQualificationService.verifySnapshotConsistency(
            preWatermarks, driftedPost, List.of(), List.of(), List.of(), port.getId(), fix.ver().getId()
        );
        assertFalse(consistencyResult.consistent());
        assertTrue(consistencyResult.detail().contains("watermark mismatch"));
    }

    // =========================================================================
    // Test helpers
    // =========================================================================

    private UUID createPaperPortfolio(String name, String currency) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"%s","reportingCurrency":"%s"}
                    """.formatted(name, currency)))
            .andExpect(status().isCreated())
            .andReturn();
        return UUID.fromString(objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("externalUuid").asString());
    }

    private String postLedgerTx(
        UUID portfolioUuid,
        String jwt,
        String idempKey,
        String entryType,
        String currency,
        String signedAmount,
        String refType,
        Instant occurredAtUtc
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

    private JsonNode executeValidationRun(QualifiedStageAbcFixture fix, UUID paperPortfolioUuid) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s"
                    }
                    """.formatted(
                    fix.ver().getExternalUuid(),
                    fix.bt().getExternalUuid(),
                    fix.oos().getExternalUuid(),
                    fix.wf().getExternalUuid(),
                    paperPortfolioUuid
                )))
            .andExpect(status().isCreated())
            .andReturn();
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data");
    }

    private JsonNode readEvidenceJson(UUID runUuid) throws Exception {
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
        UserEntity owner,
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        RiskConfigurationEntity riskCfg,
        Instant startedAtUtc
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

    private void seedOpenPositions(
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        Instant openedAtUtc,
        int openCount
    ) {
        InstrumentEntity btc = instrumentRepository.findBySymbol("BTC").orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            for (int i = 0; i < openCount; i++) {
                PaperPositionEntity p = new PaperPositionEntity();
                p.setExternalUuid(UuidV7Generator.generate());
                p.setPaperTradingSession(session);
                p.setStrategyVersion(ver);
                p.setInstrument(btc);
                p.setPortfolio(portfolio);
                p.setDirection(TradeSide.LONG);
                p.setStatus(PositionStatus.OPEN);
                p.setSettlementCurrency("INR");
                p.setQuantity(new BigDecimal("0.010000000000"));
                p.setEntryPrice(new BigDecimal("85000.00000000"));
                p.setMarkPrice(new BigDecimal("85100.00000000"));
                p.setLeverage(new BigDecimal("2.0000"));
                p.setRealizedGrossPnl(BigDecimal.ZERO);
                p.setPostedFees(BigDecimal.ZERO);
                p.setPostedFundingSigned(BigDecimal.ZERO);
                p.setAnalyticalSlippageVsReq(BigDecimal.ZERO);
                p.setNetPnlCumulative(BigDecimal.ZERO);
                p.setOpenedAtUtc(openedAtUtc);
                paperPositionRepository.save(p);
            }
            paperPositionRepository.flush();
        });
    }

    private void seedClosedPatternTrades(
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        Instant startTime,
        int winCount,
        BigDecimal winGross,
        int lossCount,
        BigDecimal lossGross,
        BigDecimal feePerTrade
    ) {
        seedClosedPatternTradesInternal(ver, portfolio, session, startTime, winCount, winGross, lossCount, lossGross, feePerTrade, false);
    }

    private void seedClosedPatternTradesSameOpenedTimestamp(
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        Instant startTime,
        int winCount,
        BigDecimal winGross,
        int lossCount,
        BigDecimal lossGross,
        BigDecimal feePerTrade
    ) {
        seedClosedPatternTradesInternal(ver, portfolio, session, startTime, winCount, winGross, lossCount, lossGross, feePerTrade, true);
    }

    private void seedClosedPatternTradesInternal(
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        Instant startTime,
        int winCount,
        BigDecimal winGross,
        int lossCount,
        BigDecimal lossGross,
        BigDecimal feePerTrade,
        boolean fixedOpenedAt
    ) {
        InstrumentEntity btc = instrumentRepository.findBySymbol("BTC").orElseThrow();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            int total = winCount + lossCount;
            int placedWins = 0;
            int placedLosses = 0;
            for (int i = 0; i < total; i++) {
                boolean isLoss;
                if (placedLosses < lossCount && (placedWins >= winCount || i % 5 == 4)) {
                    isLoss = true;
                    placedLosses++;
                } else {
                    isLoss = false;
                    placedWins++;
                }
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
                p.setOpenedAtUtc(fixedOpenedAt ? startTime : startTime.plus(i + 1L, ChronoUnit.SECONDS));
                p.setClosedAtUtc(startTime.plus(i + 2L, ChronoUnit.SECONDS));
                paperPositionRepository.save(p);
            }
            paperPositionRepository.flush();
        });
    }

    private void seedPaperLedgerAggregate(
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        String tag,
        BigDecimal totalGross,
        BigDecimal totalFees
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

    private QualifiedStageAbcFixture createStageAbcFixture(String prefix) throws Exception {
        String uniq = prefix + "-" + UUID.randomUUID().toString().substring(0, 8);
        String dsl = "{\"indicators\":[{\"alias\":\"sma_2\",\"indicator\":\"SMA\",\"period\":2}]}";
        String sha = HexFormat.of().formatHex(
            MessageDigest.getInstance("SHA-256").digest((dsl + uniq).getBytes(StandardCharsets.UTF_8))
        );
        StrategyVersionEntity ver = new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setOwnerUser(operatorUser);
            s.setSlug(uniq);
            s.setName("P22 Strategy " + uniq);
            StrategyEntity savedS = strategyRepository.saveAndFlush(s);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(savedS);
            v.setCreatedBy(operatorUser);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setSpecSha256(sha);
            v.setDslSpecJson(dsl);
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(true);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });

        BacktestRunEntity bt = seedCompletedBacktest(ver, BacktestRunMode.IN_SAMPLE,
            Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"));
        BacktestRunEntity oos = seedCompletedBacktest(ver, BacktestRunMode.OUT_OF_SAMPLE,
            Instant.parse("2026-06-01T00:00:00Z"), Instant.parse("2026-08-01T00:00:00Z"));
        WalkForwardRunEntity wf = seedCompletedWalkForward(ver);
        return new QualifiedStageAbcFixture(ver, bt, oos, wf);
    }

    private BacktestRunEntity seedCompletedBacktest(
        StrategyVersionEntity ver,
        BacktestRunMode mode,
        Instant startUtc,
        Instant endUtc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            MarketDataSourceEntity src = marketDataSourceRepository
                .findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST)
                .orElseThrow();
            BacktestRunEntity bt = new BacktestRunEntity();
            bt.setExternalUuid(UuidV7Generator.generate());
            bt.setStrategyVersion(ver);
            bt.setRequestedBy(operatorUser);
            bt.setMarketDataSource(src);
            bt.setStatus(BacktestStatus.COMPLETED);
            bt.setStrategySpecHash(ver.getSpecSha256());
            bt.setIsDegraded(false);
            bt.setCorrelationId("p22-bt-" + UUID.randomUUID().toString().substring(0, 8));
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

    private WalkForwardRunEntity seedCompletedWalkForward(StrategyVersionEntity ver) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            WalkForwardRunEntity wf = new WalkForwardRunEntity();
            wf.setExternalUuid(UuidV7Generator.generate());
            wf.setStrategyVersion(ver);
            wf.setRequestedBy(operatorUser);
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
                .content("{\"profileCode\":\"P22_SIM_DEFAULT\",\"profileName\":\"P22 Paper Defaults\",\"reason\":\"Init P22 risk defaults\"}"))
            .andExpect(status().isCreated())
            .andReturn();
        UUID cfgUuid = UUID.fromString(objectMapper.readTree(initCfgRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString());
        return riskConfigurationRepository.findByExternalUuid(cfgUuid).orElseThrow();
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPass = "P22QualPass!2026#Aa";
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

    private record QualifiedStageAbcFixture(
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
            if (Files.isExecutable(p)) {
                return p;
            }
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
                    try {
                        Files.deleteIfExists(p);
                    } catch (IOException ignored) {
                    }
                });
            } catch (IOException ignored) {
            }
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
