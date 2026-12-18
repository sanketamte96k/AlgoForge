package com.algoforge;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioSnapshotEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.risk.PortfolioRiskManager;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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
import org.springframework.beans.factory.annotation.Value;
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
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Isolated MySQL 8.0.46 verification of Phase 16.4.2.7 Central Risk Management Services covering
 * all 26 required scenarios: DB risk config loading/validation/versioning, risk-per-trade (0.5%),
 * stop-loss checks, daily loss (2% IST) + position preservation + IST midnight reset, emergency loss
 * (3%) + persistent lock across IST reset + RBAC unlock rejection, max drawdown (8%), margin (30%),
 * single-instrument (40%), BTC+ETH (60%), strategy budgets, concurrent serialization + duplicate
 * reservation blocking, unverified contract spec rejection, NOT_IMPLEMENTED correlation reporting,
 * execution bypass gate, risk events, and sanitized audit logs.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class RiskServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_risk_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Value("${algoforge.exchange.delta-india.enabled:true}")
    private boolean deltaIndiaEnabled;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private PortfolioRiskManager portfolioRiskManager;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioSnapshotRepository snapshotRepository;
    @Autowired private RiskConfigurationRepository riskConfigRepository;
    @Autowired private RiskEventRepository riskEventRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private ConfigurationChangeLogRepository configChangeLogRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-risk-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(RiskServiceIntegrationTest::cleanupDisposableMySql));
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
    void shouldEnforceAllTwentySixCentralRiskPolicyEmergencyDrawdownConcurrencyAndAuditGuarantees()
        throws Exception {

        assertFalse(deltaIndiaEnabled);

        String opPass = "RiskOp!2026";
        String riskPass = "RiskOfficer!2026";
        String viewerPass = "RiskViewer!2026";
        String adminPass = "RiskAdmin!2026";

        UserEntity op = createVerifiedUserWithRole("risk_op", "risk.op@algoforge.test", opPass, RbacConstants.ROLE_OPERATOR);
        createVerifiedUserWithRole("risk_officer", "risk.off@algoforge.test", riskPass, RbacConstants.ROLE_RISK_OFFICER);
        createVerifiedUserWithRole("risk_viewer", "risk.view@algoforge.test", viewerPass, RbacConstants.ROLE_VIEWER);
        UserEntity admin = createVerifiedUserWithRole("risk_admin", "risk.adm@algoforge.test", adminPass, RbacConstants.ROLE_ADMIN);

        String opJwt = loginJwt("risk_op", opPass);
        String riskJwt = loginJwt("risk_officer", riskPass);
        String viewerJwt = loginJwt("risk_viewer", viewerPass);
        String adminJwt = loginJwt("risk_admin", adminPass);

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETHUSD", "Ethereum Perpetual");
        InstrumentEntity paxg = ensureInstrument("PAXGUSD", "Paxos Gold Perpetual");
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeAccountEntity adminExchAcct = ensureExchangeAccount(admin, delta, "risk-admin-live");

        ExchangeContractSpecEntity verifiedBtcSpec = createContractSpec(delta, btc, "BTCUSD", true);
        ExchangeContractSpecEntity unverifiedBtcSpec = createContractSpec(
            delta, btc, "BTCUSD", false, Instant.parse("2025-12-01T00:00:00Z")
        );
        ExchangeContractSpecEntity verifiedEthSpec = createContractSpec(delta, eth, "ETHUSD", true);
        ExchangeContractSpecEntity verifiedPaxgSpec = createContractSpec(delta, paxg, "PAXGUSD", true);

        StrategyVersionEntity strategyVer = createStrategyVersion(op, "risk-test-strat", "Risk Test Strategy");

        // Create PAPER portfolio funded with $10,000.00000000 USDT
        MvcResult paperPortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Risk Paper Account","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String paperUuid = extractDataField(paperPortRes, "externalUuid");
        PortfolioEntity paperPortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(paperUuid)).orElseThrow();

        // LIVE portfolio owned by ADMIN
        MvcResult livePortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"Risk Live Account","reportingCurrency":"USDT","exchangeAccountUuid":"%s"}
                    """.formatted(adminExchAcct.getExternalUuid())))
            .andExpect(status().isCreated())
            .andReturn();
        String liveUuid = extractDataField(livePortRes, "externalUuid");

        // Seed $10,000 before today's IST midnight so dayOpeningEquity == $10,000.00000000
        Instant currentIstStartUtc = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant();
        Instant yesterdayUtc = currentIstStartUtc.minusSeconds(3600);
        postLedger(paperUuid, opJwt, "PAPER", "seed-10k", "DEPOSIT", "10000.00000000", "0.00000000", yesterdayUtc);

        // Record historical snapshot at $10,000 for peak-equity drawdown baseline
        PortfolioSnapshotEntity snap10k = new PortfolioSnapshotEntity();
        snap10k.setPortfolio(paperPortfolio);
        snap10k.setReportingCurrency("USDT");
        snap10k.setCashBalanceReporting(new BigDecimal("10000.00000000"));
        snap10k.setRealizedNetPnlReporting(BigDecimal.ZERO);
        snap10k.setUnrealizedGrossPnlReporting(BigDecimal.ZERO);
        snap10k.setTotalEquityReporting(new BigDecimal("10000.00000000"));
        snap10k.setAvailableMarginReporting(new BigDecimal("10000.00000000"));
        snap10k.setUsedMarginReporting(BigDecimal.ZERO);
        snap10k.setCumulativeNetPnlReporting(BigDecimal.ZERO);
        snap10k.setSnapshotAtUtc(yesterdayUtc.plusSeconds(60));
        snapshotRepository.saveAndFlush(snap10k);

        // 1 & 2. Simulation defaults endpoint, missing-config fail-closed check, initialization, validation & versioning
        mockMvc.perform(get("/api/v1/risk/policies/simulation-defaults")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden()); // VIEWER lacks RISK_READ in V12

        mockMvc.perform(get("/api/v1/risk/policies/simulation-defaults")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.riskPerTradePct").value(0.5))
            .andExpect(jsonPath("$.data.dailyLossLimitPct").value(2.0))
            .andExpect(jsonPath("$.data.emergencyLossLimitPct").value(3.0))
            .andExpect(jsonPath("$.data.maxPortfolioDrawdownPct").value(8.0))
            .andExpect(jsonPath("$.data.maxMarginUtilizationPct").value(30.0))
            .andExpect(jsonPath("$.data.maxSingleInstrumentAllocationPct").value(40.0))
            .andExpect(jsonPath("$.data.maxBtcEthCombinedAllocationPct").value(60.0))
            .andExpect(jsonPath("$.data.correlationCapabilityStatus").value("NOT_IMPLEMENTED"));

        // Evaluation rejected before risk config exists (fail-closed)
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49500", "0.05", "5.0000", "0", "0", "missing-cfg-1", false)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("RISK_CONFIGURATION_MISSING"));

        // RISK_OFFICER initializes initial simulation defaults for operator (OPERATOR denied RISK_EDIT)
        mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + op.getId())
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"PAPER_SIM_DEFAULT","profileName":"Paper Sim","reason":"Unauthorized op init"}
                    """))
            .andExpect(status().isForbidden());

        MvcResult initCfgRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + op.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"PAPER_SIM_DEFAULT","profileName":"Paper Sim Defaults","reason":"Initialize approved paper defaults"}
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.configVersion").value(1))
            .andExpect(jsonPath("$.data.riskPerTradePct").value(0.5))
            .andExpect(jsonPath("$.data.policyDiscrepancies.length()").value(0))
            .andReturn();
        String profileUuid = extractDataField(initCfgRes, "profileUuid");
        String configV1Uuid = extractDataField(initCfgRes, "externalUuid");

        // Validate ordering (emergency < daily fails) & sensitive relaxation confirmation guard
        mockMvc.perform(put("/api/v1/risk/configurations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskProfileUuid":"%s",
                      "riskPerTradePct":0.5000,
                      "maxLeverage":5.0000,
                      "dynamicLeverageEnabled":true,
                      "dailyLossLimitPct":4.0000,
                      "emergencyLossLimitPct":3.0000,
                      "maxPortfolioDrawdownPct":8.0000,
                      "maxMarginUtilizationPct":30.0000,
                      "minLiquidationBufferPct":5.0000,
                      "correlationThreshold":0.7000,
                      "maxCorrelatedExposurePct":60.0000,
                      "confirmSensitiveChange":true,
                      "twoFactorVerified":true,
                      "changeReason":"Invalid inverted emergency limit"
                    }
                    """.formatted(profileUuid)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_RISK_THRESHOLD_ORDER"));

        mockMvc.perform(put("/api/v1/risk/configurations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskProfileUuid":"%s",
                      "riskPerTradePct":0.8000,
                      "maxLeverage":5.0000,
                      "dynamicLeverageEnabled":true,
                      "dailyLossLimitPct":2.0000,
                      "emergencyLossLimitPct":3.0000,
                      "maxPortfolioDrawdownPct":8.0000,
                      "maxMarginUtilizationPct":30.0000,
                      "minLiquidationBufferPct":5.0000,
                      "correlationThreshold":0.7000,
                      "maxCorrelatedExposurePct":60.0000,
                      "confirmSensitiveChange":false,
                      "twoFactorVerified":false,
                      "changeReason":"Relax risk without confirmation"
                    }
                    """.formatted(profileUuid)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("SENSITIVE_RISK_RELAXATION_CONFIRMATION_REQUIRED"));

        // Version v2 discrepancy check: temporarily relax to 0.7500 then restore 0.5000 v3; verify ConfigurationChangeLog & discrepancy report
        mockMvc.perform(put("/api/v1/risk/configurations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskProfileUuid":"%s",
                      "riskPerTradePct":0.7500,
                      "maxLeverage":5.0000,
                      "dynamicLeverageEnabled":true,
                      "dailyLossLimitPct":2.0000,
                      "emergencyLossLimitPct":3.0000,
                      "maxPortfolioDrawdownPct":8.0000,
                      "maxMarginUtilizationPct":30.0000,
                      "minLiquidationBufferPct":5.0000,
                      "correlationThreshold":0.7000,
                      "maxCorrelatedExposurePct":60.0000,
                      "confirmSensitiveChange":true,
                      "twoFactorVerified":true,
                      "changeReason":"Verify discrepancy audit reporting cleanly"
                    }
                    """.formatted(profileUuid)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.configVersion").value(2))
            .andExpect(jsonPath("$.data.policyDiscrepancies[0]", containsString("riskPerTradePct")));

        MvcResult v3Res = mockMvc.perform(put("/api/v1/risk/configurations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskProfileUuid":"%s",
                      "riskPerTradePct":0.5000,
                      "maxLeverage":5.0000,
                      "dynamicLeverageEnabled":true,
                      "dailyLossLimitPct":2.0000,
                      "emergencyLossLimitPct":3.0000,
                      "maxPortfolioDrawdownPct":8.0000,
                      "maxMarginUtilizationPct":30.0000,
                      "minLiquidationBufferPct":5.0000,
                      "correlationThreshold":0.7000,
                      "maxCorrelatedExposurePct":60.0000,
                      "confirmSensitiveChange":true,
                      "twoFactorVerified":true,
                      "changeReason":"Restore strict 0.5%% default simulation policy"
                    }
                    """.formatted(profileUuid)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.configVersion").value(3))
            .andReturn();
        String configV3Uuid = extractDataField(v3Res, "externalUuid");
        List<ConfigurationChangeLogEntity> cfgLogs = configChangeLogRepository.findAll();
        assertTrue(cfgLogs.size() >= 3);

        // 22 & 23. Unverified contract specification rejection & NOT_IMPLEMENTED correlation status
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, unverifiedBtcSpec,
                    "LONG", "50000", "49500", "0.05", "5.0000", "0", "0", "unver-spec-1", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("CONTRACT_SPEC_UNVERIFIED")))
            .andExpect(jsonPath("$.data.liquidationCalculationVerified").value(false))
            .andExpect(jsonPath("$.data.correlationCapabilityStatus").value("NOT_IMPLEMENTED"));

        // 4. Invalid stop-loss direction (LONG with stop >= entry) rejected
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "50100", "0.04", "4.0000", "0", "0", "bad-stop-1", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("INVALID_STOP_LOSS_DIRECTION")));

        // 3. Risk-per-trade calculation (0.5% of $10,000 = $50 max budget)
        // Allowed: qty=0.05 BTC, entry=50000, stop=49100 (diff=900 -> loss=45.00) + fee=3.00 + slip=1.00 = 49.00 <= 50.00
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49100", "0.05", "5.0000", "3.00", "4.00", "rpt-ok-1", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.proposedRiskAmount").value(49.0))
            .andExpect(jsonPath("$.data.maxRiskBudgetAmount").value(50.0));

        // Rejected: risk = 55.00 > 50.00
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "48900", "0.05", "5.0000", "0", "0", "rpt-fail-1", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("RISK_PER_TRADE_BUDGET_EXCEEDED")));

        // 15. Margin utilization boundary: lock $2,000 (20%); propose $1,000 margin -> 30.0000% (ALLOW); $1,100 -> 31% (REJECT)
        postLedger(paperUuid, opJwt, "PAPER", "lock-2k", "MARGIN_LOCK", "0.00000000", "2000.00000000", yesterdayUtc.plusSeconds(120));
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49500", "0.04", "2.0000", "0", "0", "margin-30-ok", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.projectedMarginUtilizationPct").value(30.0));

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49600", "0.044", "2.0000", "0", "0", "margin-31-reject", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("MAX_MARGIN_UTILIZATION_EXCEEDED")));

        // Release $2,000 margin lock cleanly before next limit checks
        postLedger(paperUuid, opJwt, "PAPER", "rel-2k", "MARGIN_RELEASE", "0.00000000", "-2000.00000000", yesterdayUtc.plusSeconds(180));

        // 16. Single-instrument 40% cap: notional $4,000 on $10k (ALLOW); notional $4,100 -> 41% (REJECT)
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.08", "4.0000", "0", "0", "inst-40-ok", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.projectedSingleInstrumentPct").value(40.0));

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.082", "4.0000", "0", "0", "inst-41-reject", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("SINGLE_INSTRUMENT_CAP_EXCEEDED")));

        // 17. BTC + ETH combined 60% cap: reserve $3,000 BTC (30%), propose $3,000 ETH -> 60% (ALLOW), $3,500 ETH -> 65% (REJECT), PAXG -> ALLOW
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.06", "4.0000", "0", "0", "btc-res-30", true)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true));

        // 20. Duplicate risk reservation key rejected (409) & execution bypass guard verified
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.06", "4.0000", "0", "0", "btc-res-30", true)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_RISK_RESERVATION"));

        // Execution gate accepts active reservation & rejects missing reservation key
        portfolioRiskManager.assertDecisionPermitsEntry(paperPortfolio, strategyVer, btc, "btc-res-30");
        assertThrows(
            BusinessRuleViolationException.class,
            () -> portfolioRiskManager.assertDecisionPermitsEntry(paperPortfolio, strategyVer, btc, "bypass-unapproved")
        );

        // ETH +$3,000 -> total BTC+ETH = 60.0000% (ALLOW)
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, eth, verifiedEthSpec,
                    "LONG", "3000", "2990", "1.0", "4.0000", "0", "0", "eth-30-ok", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.projectedBtcEthCombinedPct").value(60.0));

        // ETH +$3,500 -> single ETH=35% <= 40%, but BTC+ETH=65% > 60% (REJECT)
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, eth, verifiedEthSpec,
                    "LONG", "3500", "3490", "1.0", "4.0000", "0", "0", "eth-35-reject", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("BTC_ETH_COMBINED_CAP_EXCEEDED")));

        // PAXG +$3,500 -> unaffected by BTC+ETH cap (ALLOW)
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "1.4", "4.0000", "0", "0", "paxg-35-ok", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true));

        // Release BTC reservation explicitly
        mockMvc.perform(post("/api/v1/risk/reservations/release")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioUuid":"%s","idempotencyKey":"btc-res-30","reason":"Completed unit verification release"}
                    """.formatted(paperUuid)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.released").value(true));

        // 19. Concurrent entry evaluation: 4 simultaneous threads each reserving 25% single-inst / 25% BTC -> max 1 fits in 40% BTC cap!
        int threads = 4;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            final int idx = i;
            Callable<Boolean> task = () -> {
                ready.countDown();
                start.await(10, TimeUnit.SECONDS);
                MvcResult r = mockMvc.perform(post("/api/v1/risk/evaluate")
                        .header("Authorization", "Bearer " + opJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(evalJson(paperUuid, "PAPER", strategyVer, btc, verifiedBtcSpec,
                            "LONG", "50000", "49900", "0.05", "5.0000", "0", "0", "conc-res-" + idx, true)))
                    .andExpect(status().isOk())
                    .andReturn();
                return objectMapper.readTree(r.getResponse().getContentAsString()).path("data").path("allowed").asBoolean();
            };
            results.add(pool.submit(task));
        }
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        start.countDown();
        int allowedCount = 0;
        for (Future<Boolean> f : results) {
            if (Boolean.TRUE.equals(f.get(20, TimeUnit.SECONDS))) {
                allowedCount++;
            }
        }
        pool.shutdown();
        assertEquals(1, allowedCount);

        // Clean up the 1 winning concurrent reservation
        for (int i = 0; i < threads; i++) {
            String key = "risk-res:" + paperPortfolio.getId() + ":conc-res-" + i;
            if (outboxRepository.findByIdempotencyKey(key).isPresent()) {
                mockMvc.perform(post("/api/v1/risk/reservations/release")
                        .header("Authorization", "Bearer " + opJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"portfolioUuid":"%s","idempotencyKey":"conc-res-%d","reason":"Cleanup concurrent slot"}
                            """.formatted(paperUuid, i)))
                    .andExpect(status().isOk());
            }
        }

        // 21. Per-strategy risk budget & cooldown enforcement
        mockMvc.perform(put("/api/v1/risk/strategies/" + strategyVer.getExternalUuid() + "/limits")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskConfigurationUuid":"%s",
                      "maxStrategyAllocationPct":15.0000,
                      "maxStrategyLeverage":3.0000,
                      "maxOpenTrades":2,
                      "duplicateCooldownSeconds":60,
                      "changeReason":"Enforce per-strategy 15%% and 3x bounds"
                    }
                    """.formatted(configV3Uuid)))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2000", "1990", "1.0", "4.0000", "0", "0", "strat-budget-fail", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("STRATEGY_MAX_LEVERAGE_EXCEEDED")))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("STRATEGY_ALLOCATION_BUDGET_EXCEEDED")));

        // 18. Strict PAPER vs LIVE risk isolation & RBAC on LIVE evaluation
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "LIVE", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.01", "2.0000", "0", "0", "cross-scope-risk", false)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("CROSS_SCOPE_MUTATION_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(liveUuid, "LIVE", strategyVer, btc, verifiedBtcSpec,
                    "LONG", "50000", "49900", "0.01", "2.0000", "0", "0", "live-no-perm", false)))
            .andExpect(status().isForbidden());

        // 5, 6, 7, 8, 9. Create open PaperPosition + pending PaperOrder to verify preservation under 2% daily loss!
        RiskConfigurationEntity cfgV3 = riskConfigRepository.findByExternalUuid(UUID.fromString(configV3Uuid)).orElseThrow();
        PaperTradingSessionEntity pts = new PaperTradingSessionEntity();
        pts.setUser(op);
        pts.setStrategyVersion(strategyVer);
        pts.setRiskConfiguration(cfgV3);
        pts.setPortfolio(paperPortfolio);
        pts.setSessionStatus(PaperSessionStatus.RUNNING);
        pts.setLeverage(new BigDecimal("2.0000"));
        pts.setRiskPerTradePct(new BigDecimal("0.5000"));
        pts.setStartedAtUtc(yesterdayUtc.plusSeconds(300));
        pts = paperSessionRepository.saveAndFlush(pts);

        PaperPositionEntity openPaperPos = new PaperPositionEntity();
        openPaperPos.setPaperTradingSession(pts);
        openPaperPos.setStrategyVersion(strategyVer);
        openPaperPos.setInstrument(paxg);
        openPaperPos.setPortfolio(paperPortfolio);
        openPaperPos.setDirection(TradeSide.LONG);
        openPaperPos.setStatus(PositionStatus.OPEN);
        openPaperPos.setSettlementCurrency("USDT");
        openPaperPos.setQuantity(new BigDecimal("0.200000000000"));
        openPaperPos.setEntryPrice(new BigDecimal("2500.00000000"));
        openPaperPos.setMarkPrice(new BigDecimal("2500.00000000"));
        openPaperPos.setLeverage(new BigDecimal("2.0000"));
        openPaperPos.setOpenedAtUtc(yesterdayUtc.plusSeconds(320));
        openPaperPos = paperPositionRepository.saveAndFlush(openPaperPos);

        PaperOrderEntity pendingOrder = new PaperOrderEntity();
        pendingOrder.setPaperTradingSession(pts);
        pendingOrder.setInstrument(paxg);
        pendingOrder.setClientOrderId("pending-paper-1");
        pendingOrder.setIdempotencyKey("pending-paper-key-1");
        pendingOrder.setCorrelationId("corr-pending-1");
        pendingOrder.setDirection(TradeSide.LONG);
        pendingOrder.setIntent(OrderIntent.ENTRY);
        pendingOrder.setOrderType(OrderType.LIMIT);
        pendingOrder.setStatus(OrderStatus.SUBMITTED);
        pendingOrder.setQuantity(new BigDecimal("0.100000000000"));
        pendingOrder.setRemainingQuantity(new BigDecimal("0.100000000000"));
        pendingOrder.setRequestedPrice(new BigDecimal("2450.00000000"));
        paperOrderRepository.saveAndFlush(pendingOrder);

        // Daily loss 1.50% (-$150 today in IST window) -> ALLOWED (< 2%)
        Instant todayInIstUtc = currentIstStartUtc.plusSeconds(60);
        postLedger(paperUuid, opJwt, "PAPER", "loss-150", "REALIZED_GROSS_PNL", "-150.00000000", "0.00000000", todayInIstUtc);
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "loss-150-allow", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.dailyLossPct").value(1.5));

        // Additional -$50 today -> cumulative daily loss = -$200 / $10,000 = exact 2.0000% -> triggers DAILY_LOSS_AUTO!
        postLedger(paperUuid, opJwt, "PAPER", "loss-50-exact2", "REALIZED_GROSS_PNL", "-50.00000000", "0.00000000", todayInIstUtc.plusSeconds(30));
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "loss-200-block", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.dailyBlockActive").value(true))
            .andExpect(jsonPath("$.data.emergencyLockActive").value(false))
            .andExpect(jsonPath("$.data.pendingEntriesCancelRequestedCount").value(1))
            .andExpect(jsonPath("$.data.emergencyCloseRequested").value(false))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("DAILY_LOSS_LIMIT_BREACHED")));

        // Verify existing open paper position remains untouched & OPEN!
        assertEquals(PositionStatus.OPEN, paperPositionRepository.findById(openPaperPos.getId()).orElseThrow().getStatus());

        // Deposit inside IST day MUST be excluded from DailyNetPnl (stays blocked at > 2%)
        postLedger(paperUuid, opJwt, "PAPER", "dep-excl-today", "DEPOSIT", "5000.00000000", "0.00000000", todayInIstUtc.plusSeconds(60));
        // Add small fee (-$50 -> 2.50% loss still < 3% emergency)
        postLedger(paperUuid, opJwt, "PAPER", "fee-50-above2", "FEE", "-50.00000000", "0.00000000", todayInIstUtc.plusSeconds(90));
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "loss-250-still-blocked", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.dailyBlockActive").value(true))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("DAILY_ENTRY_BLOCK_ACTIVE")));

        // 10. IST midnight reset: create a dedicated clean paper account, simulate yesterday's DAILY_LOSS_AUTO, verify IST midnight reset allows entry today!
        MvcResult resetPortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Reset Test Paper","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String resetPortUuid = extractDataField(resetPortRes, "externalUuid");
        PortfolioEntity resetPortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(resetPortUuid)).orElseThrow();
        postLedger(resetPortUuid, opJwt, "PAPER", "reset-seed-10k", "DEPOSIT", "10000.00000000", "0.00000000", yesterdayUtc);

        EmergencyStopEventEntity staleDailyStop = new EmergencyStopEventEntity();
        staleDailyStop.setExternalUuid(UuidV7Generator.generate());
        staleDailyStop.setPortfolio(resetPortfolio);
        staleDailyStop.setTriggerSource(EmergencyStopTriggerSource.DAILY_LOSS_AUTO);
        staleDailyStop.setScope(EmergencyStopScope.PORTFOLIO);
        staleDailyStop.setIsActive(Boolean.TRUE);
        staleDailyStop.setCancelledOrdersCount(0);
        staleDailyStop.setReason("Prior IST day 2% daily loss stop");
        staleDailyStop.setTriggeredAtUtc(currentIstStartUtc.minusSeconds(60)); // 23:59:00 prior IST day
        staleDailyStop = emergencyStopRepository.saveAndFlush(staleDailyStop);

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(resetPortUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "ist-reset-allow", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(true))
            .andExpect(jsonPath("$.data.dailyBlockActive").value(false));
        assertFalse(emergencyStopRepository.findById(staleDailyStop.getId()).orElseThrow().getIsActive());

        // 11, 12, 13, 25. Emergency threshold at 3.0000%, persistence across IST day, unauthorized unlock rejection, RISK_OFFICER reset!
        // Reset daily stop on paperPortfolio? Wait: remember we deposited $5000 today (capital excluded!) and lost $250 so far; add -$50 -> -$300 / $10,000 = 3.0000%
        postLedger(paperUuid, opJwt, "PAPER", "loss-50-emg3", "REALIZED_GROSS_PNL", "-50.00000000", "0.00000000", todayInIstUtc.plusSeconds(120));
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(paperUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "loss-300-emg", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.emergencyLockActive").value(true))
            .andExpect(jsonPath("$.data.reconciliationRequired").value(true))
            .andExpect(jsonPath("$.data.emergencyCloseRequested").value(true))
            .andExpect(jsonPath("$.data.executionContractStatus").value("DEFERRED_CLOSE_REQUEST_RECONCILIATION_REQUIRED"))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("EMERGENCY_LOSS_LIMIT_BREACHED")));

        // Positions STILL open (never pretends closed when no execution engine ran!)
        assertEquals(PositionStatus.OPEN, paperPositionRepository.findById(openPaperPos.getId()).orElseThrow().getStatus());

        // Block relaxing risk thresholds while emergency lock is active (even RISK_OFFICER!)
        mockMvc.perform(put("/api/v1/risk/configurations")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "riskProfileUuid":"%s",
                      "riskPerTradePct":0.5000,
                      "maxLeverage":5.0000,
                      "dynamicLeverageEnabled":true,
                      "dailyLossLimitPct":5.0000,
                      "emergencyLossLimitPct":10.0000,
                      "maxPortfolioDrawdownPct":12.0000,
                      "maxMarginUtilizationPct":40.0000,
                      "minLiquidationBufferPct":5.0000,
                      "correlationThreshold":0.7000,
                      "maxCorrelatedExposurePct":60.0000,
                      "confirmSensitiveChange":true,
                      "twoFactorVerified":true,
                      "changeReason":"Attempt bypass during active lock"
                    }
                    """.formatted(profileUuid)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_LOCK_ACTIVE_CONFIG_CHANGE_FORBIDDEN"));

        // Verify yesterday's EMERGENCY_LOSS_AUTO persists across IST midnight on resetPortfolio too!
        EmergencyStopEventEntity persistedEmg = new EmergencyStopEventEntity();
        persistedEmg.setExternalUuid(UuidV7Generator.generate());
        persistedEmg.setPortfolio(resetPortfolio);
        persistedEmg.setTriggerSource(EmergencyStopTriggerSource.EMERGENCY_LOSS_AUTO);
        persistedEmg.setScope(EmergencyStopScope.PORTFOLIO);
        persistedEmg.setIsActive(Boolean.TRUE);
        persistedEmg.setCancelledOrdersCount(0);
        persistedEmg.setReason("Yesterday emergency 3% breach");
        persistedEmg.setTriggeredAtUtc(currentIstStartUtc.minusSeconds(120));
        persistedEmg = emergencyStopRepository.saveAndFlush(persistedEmg);

        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(resetPortUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "emg-persists-ist", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.emergencyLockActive").value(true))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("EMERGENCY_LOCK_ACTIVE")));

        // OPERATOR and ADMIN both denied resetting emergency lock (KILL_SWITCH_RESET only granted to RISK_OFFICER)
        String persistedEmgUuid = persistedEmg.getExternalUuid().toString();
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + persistedEmgUuid + "/reset")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"clearanceConfirmed":true,"exposureReconciled":true,"clearanceNote":"Operator cannot self unlock"}
                    """))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + persistedEmgUuid + "/reset")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"clearanceConfirmed":true,"exposureReconciled":true,"clearanceNote":"Admin cannot bypass emergency lock"}
                    """))
            .andExpect(status().isForbidden());

        // RISK_OFFICER reset rejected even when exposureReconciled=true until real persisted BALANCED reconciliation exists
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + persistedEmgUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"clearanceConfirmed":true,"exposureReconciled":true,"clearanceNote":"Attempt reset before server-side reconciliation"}
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("EMERGENCY_RECONCILIATION_REQUIRED"));

        // Run real server-side operational reconciliation for resetPortfolio after stop trigger
        mockMvc.perform(post("/api/v1/paper/operations/" + resetPortUuid + "/reconcile")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));

        // RISK_OFFICER unlocks cleanly after real server-verified BALANCED reconciliation exists
        mockMvc.perform(post("/api/v1/risk/emergency-stops/" + persistedEmgUuid + "/reset")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"clearanceConfirmed":true,"clearanceNote":"Risk Officer verified server-side reconciliation safely"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.active").value(false));

        // 14. Maximum drawdown at exactly 8.0000% (peak snapshot $10,000, historical realized -$800 -> currentEquity $9,200)
        PortfolioSnapshotEntity ddSnap = new PortfolioSnapshotEntity();
        ddSnap.setPortfolio(resetPortfolio);
        ddSnap.setReportingCurrency("USDT");
        ddSnap.setCashBalanceReporting(new BigDecimal("10000.00000000"));
        ddSnap.setRealizedNetPnlReporting(BigDecimal.ZERO);
        ddSnap.setUnrealizedGrossPnlReporting(BigDecimal.ZERO);
        ddSnap.setTotalEquityReporting(new BigDecimal("10000.00000000"));
        ddSnap.setAvailableMarginReporting(new BigDecimal("10000.00000000"));
        ddSnap.setUsedMarginReporting(BigDecimal.ZERO);
        ddSnap.setCumulativeNetPnlReporting(BigDecimal.ZERO);
        ddSnap.setSnapshotAtUtc(yesterdayUtc.plusSeconds(60));
        snapshotRepository.saveAndFlush(ddSnap);

        // Realized loss on yesterday (so today's IST dailyLoss == 0% isolating drawdown gate cleanly!)
        postLedger(resetPortUuid, opJwt, "PAPER", "dd-loss-800", "REALIZED_GROSS_PNL", "-800.00000000", "0.00000000", yesterdayUtc.plusSeconds(300));
        mockMvc.perform(post("/api/v1/risk/evaluate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(evalJson(resetPortUuid, "PAPER", strategyVer, paxg, verifiedPaxgSpec,
                    "LONG", "2500", "2490", "0.10", "2.0000", "0", "0", "dd-8pct-breach", false)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.allowed").value(false))
            .andExpect(jsonPath("$.data.drawdownPct").value(8.0))
            .andExpect(jsonPath("$.data.peakEquitySource").value("PORTFOLIO_SNAPSHOTS"))
            .andExpect(jsonPath("$.data.reasonCodes", hasItem("MAX_PORTFOLIO_DRAWDOWN_BREACHED")));

        // 24 & 26. Risk events listing, acknowledgement, outbox emergency contract verification & sanitized audit trails
        MvcResult eventsRes = mockMvc.perform(get("/api/v1/risk/events?portfolioUuid=" + paperUuid)
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andReturn();
        String firstEventUuid = objectMapper.readTree(eventsRes.getResponse().getContentAsString())
            .path("data").path("items").get(0).path("externalUuid").asString();

        mockMvc.perform(post("/api/v1/risk/events/" + firstEventUuid + "/acknowledge")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"note":"Reviewed risk breach event"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.acknowledgedByUsername").value("risk_officer"));

        List<RiskEventEntity> allEvents = riskEventRepository.findAll();
        assertTrue(allEvents.stream().anyMatch(e -> e.getEventCategory() == RiskEventCategory.DAILY_LOSS_LIMIT));
        assertTrue(allEvents.stream().anyMatch(e -> e.getEventCategory() == RiskEventCategory.EMERGENCY_DRAWDOWN));
        assertTrue(allEvents.stream().anyMatch(e -> e.getEventCategory() == RiskEventCategory.PRE_TRADE_REJECTION));

        List<OutboxEventEntity> outboxes = outboxRepository.findAll();
        assertTrue(outboxes.stream().anyMatch(o -> "EMERGENCY_PENDING_ENTRIES_CANCEL_REQUESTED".equals(o.getEventType())));
        assertTrue(outboxes.stream().anyMatch(o -> "EMERGENCY_POSITION_CLOSE_REQUESTED".equals(o.getEventType())));

        List<AuditLogEntity> audits = auditLogRepository.findAll();
        assertTrue(audits.stream().anyMatch(a -> "EMERGENCY_LOSS_LOCK_ACTIVATED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "DAILY_LOSS_BLOCK_IST_RESET".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "EMERGENCY_STOP_MANUALLY_CLEARED".equals(a.getEventType())));
        for (AuditLogEntity audit : audits) {
            for (String s : List.of(
                String.valueOf(audit.getActionSummary()),
                String.valueOf(audit.getBeforeStateJson()),
                String.valueOf(audit.getAfterStateJson())
            )) {
                assertFalse(s.contains(opPass));
                assertFalse(s.contains(riskPass));
                assertFalse(s.contains(adminPass));
                assertFalse(s.contains(ephemeralJwtSecret));
                assertFalse(s.contains(opJwt));
            }
        }
    }

    private String evalJson(
        String portfolioUuid,
        String scope,
        StrategyVersionEntity strategyVer,
        InstrumentEntity instrument,
        ExchangeContractSpecEntity spec,
        String direction,
        String entry,
        String stopLoss,
        String qty,
        String leverage,
        String fee,
        String slippageBps,
        String idempKey,
        boolean reserveRisk
    ) {
        return """
            {
              "portfolioUuid":"%s",
              "expectedScope":"%s",
              "strategyVersionUuid":"%s",
              "instrumentUuid":"%s",
              "contractSpecUuid":"%s",
              "direction":"%s",
              "entryPrice":%s,
              "stopLossPrice":%s,
              "quantity":%s,
              "requestedLeverage":%s,
              "estimatedFeeAmount":%s,
              "estimatedSlippageBps":%s,
              "idempotencyKey":"%s",
              "reserveRisk":%s
            }
            """.formatted(
            portfolioUuid,
            scope,
            strategyVer.getExternalUuid(),
            instrument.getExternalUuid(),
            spec.getExternalUuid(),
            direction,
            entry,
            stopLoss,
            qty,
            leverage,
            fee,
            slippageBps,
            idempKey,
            reserveRisk
        );
    }

    private void postLedger(
        String portfolioUuid,
        String jwt,
        String scope,
        String idempKey,
        String entryType,
        String amount,
        String marginDelta,
        Instant occurredAt
    ) throws Exception {
        mockMvc.perform(post("/api/v1/portfolios/" + portfolioUuid + "/transactions")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"%s",
                      "idempotencyKey":"%s",
                      "entryType":"%s",
                      "settlementCurrency":"USDT",
                      "signedAmountSettlement":"%s",
                      "marginDeltaSettlement":"%s",
                      "occurredAtUtc":"%s"
                    }
                    """.formatted(scope, idempKey, entryType, amount, marginDelta, occurredAt.toString())))
            .andExpect(status().isCreated());
    }

    private String extractDataField(MvcResult result, String field) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode node = root.path("data").path(field);
        assertFalse(node.isMissingNode(), "Expected data." + field + " in response");
        return node.asString();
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

    private ExchangeEntity ensureExchange(String code, String displayName) {
        return exchangeRepository.findByExchangeCode(code).orElseGet(() -> {
            ExchangeEntity entity = new ExchangeEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setExchangeCode(code);
            entity.setDisplayName(displayName);
            entity.setRestBaseUrl("https://api.india.delta.exchange");
            entity.setWsBaseUrl("wss://socket.india.delta.exchange");
            entity.setIsActive(Boolean.FALSE);
            return exchangeRepository.saveAndFlush(entity);
        });
    }

    private ExchangeAccountEntity ensureExchangeAccount(UserEntity owner, ExchangeEntity exchange, String label) {
        ExchangeAccountEntity entity = new ExchangeAccountEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setUser(owner);
        entity.setExchange(exchange);
        entity.setAccountLabel(label);
        entity.setEnvironmentMode(EnvironmentMode.SANDBOX);
        entity.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
        entity.setLiveTradingEnabled(Boolean.FALSE);
        entity.setWithdrawalsDisabledVerified(Boolean.TRUE);
        return exchangeAccountRepository.saveAndFlush(entity);
    }

    private ExchangeContractSpecEntity createContractSpec(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        String exchangeSymbol,
        boolean specVerified
    ) {
        return createContractSpec(exchange, instrument, exchangeSymbol, specVerified, Instant.parse("2026-02-01T00:00:00Z"));
    }

    private ExchangeContractSpecEntity createContractSpec(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        String exchangeSymbol,
        boolean specVerified,
        Instant effectiveFromUtc
    ) {
        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExternalUuid(UuidV7Generator.generate());
        spec.setExchange(exchange);
        spec.setInstrument(instrument);
        spec.setExchangeSymbol(exchangeSymbol);
        spec.setExchangeProductId(switch (exchangeSymbol.toUpperCase()) {
            case "BTCUSD" -> 27L;
            case "ETHUSD" -> 3136L;
            case "PAXGUSD" -> 123006L;
            default -> null;
        });
        spec.setProductState("live");
        spec.setTradingStatus("operational");
        spec.setContractType(ContractType.LINEAR);
        spec.setBaseCurrency(instrument.getSymbol().replace("USD", ""));
        spec.setQuoteCurrency("USD");
        spec.setPriceDenomination("USD");
        spec.setSettlementCurrency("USDT");
        spec.setFeeDenomination("USDT");
        spec.setFundingDenomination("USDT");
        spec.setContractMultiplier(new BigDecimal("1.000000000000"));
        spec.setTickSize(new BigDecimal("0.50000000"));
        spec.setLotSize(new BigDecimal("0.001000000000"));
        spec.setMinOrderQty(new BigDecimal("0.001000000000"));
        spec.setInitialMarginRate(new BigDecimal("0.020000"));
        spec.setMaintenanceMarginRate(new BigDecimal("0.010000"));
        spec.setMaxExchangeLeverage(new BigDecimal("20.0000"));
        spec.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\"]");
        spec.setSupportsConditionalStop(Boolean.TRUE);
        spec.setSupportsReduceOnly(Boolean.TRUE);
        spec.setSpecVerified(specVerified);
        spec.setEffectiveFromUtc(effectiveFromUtc);
        return contractSpecRepository.saveAndFlush(spec);
    }

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug, String name) {
        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(owner);
        strat.setSlug(slug);
        strat.setName(name);
        strat = strategyRepository.saveAndFlush(strat);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setCreatedBy(owner);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("b".repeat(64));
        ver.setDslSpecJson("{\"name\":\"risk-test\"}");
        return strategyVersionRepository.saveAndFlush(ver);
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
            throw new IllegalStateException("Interrupted during risk integration test", e);
        }
    }
}
