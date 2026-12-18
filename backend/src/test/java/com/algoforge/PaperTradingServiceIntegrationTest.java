package com.algoforge;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.FundingRecordEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioSnapshotEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RealizedPnlRecordEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.FeeRecordRepository;
import com.algoforge.repository.FundingRecordRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OrderFillRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.RealizedPnlRecordRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperFillService;
import com.algoforge.service.identity.RbacConstants;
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
 * Isolated disposable MySQL 8.0.46 verification of Phase 16.4.2.8 Paper Trading &amp; Simulation
 * Services covering all 34 required scenarios: entry validation, strategy/allowlist/portfolio guards,
 * central risk approval/rejection before order creation, market/limit/stop simulation, partial &amp;
 * multi-fill weighted averages, idempotency, overfill/state-transition/cancellation guarantees,
 * position scaling/partial/full closing, dual-ledger fees/funding/realized/unrealized P&amp;L,
 * strict paper-vs-live separation, PESSIMISTIC_WRITE concurrency, 2% daily &amp; 3% emergency locks,
 * stale/future data guards, UNKNOWN &amp; interrupted fill recovery, non-mutating reconciliation,
 * RBAC, metrics/snapshots, sanitized audit logs, and Delta Exchange disabled verification.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PaperTradingServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_paper_test";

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

    @Autowired private PaperFillService paperFillService;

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
    @Autowired private PortfolioBalanceRepository balanceRepository;
    @Autowired private PortfolioSnapshotRepository snapshotRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperOrderFillRepository paperFillRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private PaperPortfolioSnapshotRepository paperPortfolioSnapshotRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private FeeRecordRepository feeRecordRepository;
    @Autowired private FundingRecordRepository fundingRecordRepository;
    @Autowired private RealizedPnlRecordRepository realizedPnlRepository;
    @Autowired private UnrealizedPnlSnapshotRepository unrealizedSnapshotRepository;
    @Autowired private PositionRepository livePositionRepository;
    @Autowired private OrderRepository liveOrderRepository;
    @Autowired private OrderFillRepository liveOrderFillRepository;
    @Autowired private RiskEventRepository riskEventRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private OutboxEventRepository outboxRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private com.algoforge.repository.PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private com.algoforge.service.execution.paper.PaperMarketDataHealthService marketDataHealthService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-paper-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(PaperTradingServiceIntegrationTest::cleanupDisposableMySql));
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
    void shouldVerifyAllThirtyFourPaperTradingSimulatorAccountingRiskRecoveryAndAuditScenarios()
        throws Exception {

        // #34 Delta Exchange must remain strictly disabled
        assertFalse(deltaIndiaEnabled);

        String opPass = "PaperOp!2026";
        String otherPass = "PaperOther!2026";
        String riskPass = "PaperRisk!2026";
        String viewerPass = "PaperView!2026";
        String adminPass = "PaperAdm!2026";

        UserEntity op = createVerifiedUserWithRole("paper_op", "paper.op@algoforge.test", opPass, RbacConstants.ROLE_OPERATOR);
        UserEntity otherOp = createVerifiedUserWithRole("paper_other", "paper.other@algoforge.test", otherPass, RbacConstants.ROLE_OPERATOR);
        createVerifiedUserWithRole("paper_risk", "paper.risk@algoforge.test", riskPass, RbacConstants.ROLE_RISK_OFFICER);
        createVerifiedUserWithRole("paper_viewer", "paper.view@algoforge.test", viewerPass, RbacConstants.ROLE_VIEWER);
        UserEntity admin = createVerifiedUserWithRole("paper_admin", "paper.adm@algoforge.test", adminPass, RbacConstants.ROLE_ADMIN);

        String opJwt = loginJwt("paper_op", opPass);
        String otherJwt = loginJwt("paper_other", otherPass);
        String riskJwt = loginJwt("paper_risk", riskPass);
        String viewerJwt = loginJwt("paper_viewer", viewerPass);
        String adminJwt = loginJwt("paper_admin", adminPass);

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETHUSD", "Ethereum Perpetual");
        InstrumentEntity paxg = ensureInstrument("PAXGUSD", "Paxos Gold Perpetual");
        InstrumentEntity sol = ensureInstrument("SOLUSD", "Solana Perpetual");
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeAccountEntity adminExchAcct = ensureExchangeAccount(admin, delta, "paper-admin-live");

        ExchangeContractSpecEntity btcSpec = createContractSpec(delta, btc, "BTCUSD");
        ExchangeContractSpecEntity ethSpec = createContractSpec(delta, eth, "ETHUSD");
        ExchangeContractSpecEntity paxgSpec = createContractSpec(delta, paxg, "PAXGUSD");
        ExchangeContractSpecEntity solSpec = createContractSpec(delta, sol, "SOLUSD");
        seedHealthyFeed(btc, "BTC", new BigDecimal("50000.00000000"));
        seedHealthyFeed(eth, "ETH", new BigDecimal("2500.00000000"));
        seedHealthyFeed(paxg, "PAXG", new BigDecimal("2600.00000000"));

        StrategyVersionEntity draftVer = createStrategyVersion(op, "paper-draft", "Paper Draft Strategy", StrategyLifecycleState.DEVELOPMENT, false);
        StrategyVersionEntity paperVer = createStrategyVersion(op, "paper-live-v1", "Paper Strategy V1", StrategyLifecycleState.PAPER_TRADING, true);
        StrategyVersionEntity secondPaperVer = createStrategyVersion(op, "paper-live-v2", "Paper Strategy V2", StrategyLifecycleState.PAPER_TRADING, true);

        // Initialize RiskConfiguration (0.5% trade risk, 2% daily loss, 3% emergency stop)
        MvcResult initCfgRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + op.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"PAPER_SIM_DEFAULT","profileName":"Paper Sim Defaults","reason":"Initialize paper simulation defaults"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String riskCfgUuid = extractDataField(initCfgRes, "externalUuid");

        // Create PAPER portfolio ($10,000.00000000 USDT) + LIVE portfolio for scope guard
        MvcResult paperPortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"AlgoForge Paper Vault","reportingCurrency":"USDT"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String paperUuid = extractDataField(paperPortRes, "externalUuid");
        PortfolioEntity paperPortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(paperUuid)).orElseThrow();

        MvcResult livePortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"Admin Live Vault","reportingCurrency":"USDT","exchangeAccountUuid":"%s"}
                    """.formatted(adminExchAcct.getExternalUuid())))
            .andExpect(status().isCreated())
            .andReturn();
        String liveUuid = extractDataField(livePortRes, "externalUuid");

        // Deposit $10,000 before today's IST start so today's opening equity = $10,000.00
        Instant currentIstStartUtc = LocalDate.now(ZoneId.of("Asia/Kolkata"))
            .atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant();
        Instant yesterdayUtc = currentIstStartUtc.minusSeconds(3600);
        postLedger(paperUuid, opJwt, "PAPER", "paper-seed-10k", "DEPOSIT", "10000.00000000", "0.00000000", yesterdayUtc);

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

        // #2 & #4: Reject non-PAPER_TRADING / mutable strategy version and LIVE portfolio session start
        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, draftVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("MUTABLE_STRATEGY_VERSION_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + otherJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, paperVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isForbidden()); // #32 cross-user owner guard

        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, paperVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isForbidden()); // #32 VIEWER cannot deploy/execute paper trading

        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(liveUuid, paperVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isForbidden()); // Non-owner + LIVE portfolio guard

        // Start valid RUNNING paper session
        MvcResult sessRes = mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, paperVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.sessionStatus").value("RUNNING"))
            .andReturn();
        String sessionUuid = extractDataField(sessRes, "externalUuid");

        // Duplicate RUNNING session rejected
        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, paperVer.getExternalUuid().toString(), riskCfgUuid, "5.0000", "0.5000")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("ACTIVE_PAPER_SESSION_EXISTS"));

        // Pause -> rejected entry -> Resume cleanly
        mockMvc.perform(post("/api/v1/paper/sessions/" + sessionUuid + "/pause")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Temporary pause check"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sessionStatus").value("PAUSED"));

        Instant obsNow = freshObsUtc();
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.050000000000", "50000.00000000",
                    "49500.00000000", "paused-entry-1", "10.000000", "5.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", obsNow)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("PAPER_SESSION_NOT_RUNNING"));

        mockMvc.perform(post("/api/v1/paper/sessions/" + sessionUuid + "/resume")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Resume trading session"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sessionStatus").value("RUNNING"));

        // #1 & #3: Bean validation failure (quantity <= 0) & SOLUSD allowlist rejection
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "-1.000000000000", "50000.00000000",
                    "49500.00000000", "invalid-qty-1", "10.000000", "5.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", obsNow)))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, sol, solSpec, "LONG", "MARKET", "1.000000000000", "150.00000000",
                    "145.00000000", "sol-rejected-1", "10.000000", "5.000000", "TAKER",
                    "150.00000000", "150.10000000", "150.05000000", "10.0", obsNow)))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_PAPER_INSTRUMENT"));

        // #29: Future & stale market observation rejected cleanly at signal intake
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.050000000000", "50000.00000000",
                    "49500.00000000", "future-obs-1", "10.000000", "5.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", Instant.now().plusSeconds(15))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("FUTURE_MARKET_DATA_FORBIDDEN"));

        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.050000000000", "50000.00000000",
                    "49500.00000000", "stale-obs-1", "10.000000", "5.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", Instant.now().minusSeconds(120))))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("STALE_MARKET_DATA"));

        // #6: PortfolioRiskManager rejection prevents paper_orders persistence & commits RiskEvent
        long ordersBeforeRiskReject = paperOrderRepository.count();
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.250000000000", "50000.00000000",
                    "49500.00000000", "risk-reject-btc-1", "10.000000", "5.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", freshObsUtc())))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("RISK_GATE_REJECTED"));
        assertEquals(ordersBeforeRiskReject, paperOrderRepository.count(), "Rejected risk evaluation must never create a paper order");
        assertTrue(riskEventRepository.count() > 0, "Committed risk event expected even after rejection");

        // #5, #7, #17, #22, #26: Approved MARKET BTC entry -> simulated fill with explicit slippage & fee -> position open & reservation released
        MvcResult mktOrderRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.020000000000", "50000.00000000",
                    "49500.00000000", "btc-mkt-entry-1", "10.000000", "10.000000", "TAKER",
                    "50000.00000000", "50010.00000000", "50005.00000000", "2.0", freshObsUtc())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("SUBMITTED"))
            .andReturn();
        String mktOrderUuid = extractDataField(mktOrderRes, "externalUuid");
        String resKey1 = "risk-res:" + paperPortfolio.getId() + ":btc-mkt-entry-1";
        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findByIdempotencyKey(resKey1).orElseThrow().getPublishStatus());

        Thread.sleep(20);
        Instant obsAfterOrder1 = freshObsUtc();
        // #7: ask=50000.00 + 10 bps slippage = 50050.00000000; qty=0.02 -> notional=1001.00; fee=10 bps = 1.00100000
        MvcResult mktFillRes = mockMvc.perform(post("/api/v1/paper/orders/" + mktOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-btc-mkt-1", null, "49990.00000000", "50000.00000000", "49995.00000000",
                    "2.0", obsAfterOrder1, "10.000000", "10.000000", "TAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fillPrice").value(50050.0))
            .andExpect(jsonPath("$.data.simulatedFee").value(1.001))
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"))
            .andExpect(jsonPath("$.data.simulationLabel").value("SIMULATED_PAPER_EXECUTION"))
            .andReturn();
        String posUuidBtc = extractDataField(mktFillRes, "positionUuid");
        assertEquals(OutboxPublishStatus.PUBLISHED, outboxRepository.findByIdempotencyKey(resKey1).orElseThrow().getPublishStatus());

        // #15: Terminal FILLED -> CANCELLED transition forbidden
        mockMvc.perform(post("/api/v1/paper/orders/" + mktOrderUuid + "/cancel")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Attempt invalid cancel after fill"}
                    """))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("INVALID_ORDER_STATE_TRANSITION"));

        // #12: Duplicate fillIdempotencyKey returns existing fill cleanly without duplicate row, conflicting qty throws 409
        mockMvc.perform(post("/api/v1/paper/orders/" + mktOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-btc-mkt-1", null, "49990.00000000", "50000.00000000", "49995.00000000",
                    "2.0", obsAfterOrder1, "10.000000", "10.000000", "TAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fillSequence").value(1));
        assertEquals(1L, paperFillRepository.findByPaperOrder_IdOrderByFillSequenceAsc(
            paperOrderRepository.findByExternalUuid(UUID.fromString(mktOrderUuid)).orElseThrow().getId(),
            PageRequest.of(0, 10)).getTotalElements());

        // #8, #9, #10, #11, #13, #14, #18: LIMIT BTC scaling order -> non-crossed rejection -> partial fill #1 (0.015 @ 50800) -> fill #2 (0.015 @ 51200) -> scaled weighted avg entry on paper_position (0.05 @ 50620)!
        MvcResult limitOrderRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "LIMIT", "0.030000000000", "51300.00000000",
                    "50800.00000000", "btc-lmt-scale-1", "5.000000", "0.000000", "MAKER",
                    "51290.00000000", "51300.00000000", "51295.00000000", "2.0", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        String limitOrderUuid = extractDataField(limitOrderRes, "externalUuid");

        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/acknowledge")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("ACKNOWLEDGED"));

        Thread.sleep(20);
        // #8 Limit non-crossed: ask 51500 > limit 51300
        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("lmt-reject-noncross", null, "51490.00000000", "51500.00000000", "51495.00000000",
                    "2.0", freshObsUtc(), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("LIMIT_PRICE_NOT_CROSSED"));

        // #29 Stale-for-order check: observation before order.createdAtUtc
        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("lmt-stale-order", null, "50790.00000000", "50800.00000000", "50795.00000000",
                    "2.0", Instant.now().minusSeconds(40), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("STALE_MARKET_DATA_FOR_ORDER"));

        // #10 Partial fill #1 (0.015 @ 50800)
        Instant lmtObs1 = freshObsUtc();
        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("lmt-fill-1", null, "50790.00000000", "50800.00000000", "50795.00000000",
                    "0.015000000000", lmtObs1, "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fillSequence").value(1))
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("PARTIALLY_FILLED"))
            .andExpect(jsonPath("$.data.orderRemainingQuantity").value(0.015));

        // #12 Conflicting duplicate fillIdempotencyKey -> 409 CONFLICT
        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("lmt-fill-1", "0.010000000000", "50790.00000000", "50800.00000000", "50795.00000000",
                    "0.015000000000", lmtObs1, "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("DUPLICATE_FILL_IDEMPOTENCY"));

        // #13 Overfill rejection directly via PaperFillService
        PaperOrderEntity limitOrderEntity = paperOrderRepository.findByExternalUuid(UUID.fromString(limitOrderUuid)).orElseThrow();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
            op.getUsername(), null, List.of(new SimpleGrantedAuthority("PAPER_TRADE_EXECUTE"), new SimpleGrantedAuthority("PORTFOLIO_LEDGER_WRITE"))
        ));
        BusinessRuleViolationException overfillEx = org.junit.jupiter.api.Assertions.assertThrows(
            BusinessRuleViolationException.class,
            () -> paperFillService.applySimulatedFill(
                UUID.fromString(limitOrderUuid), "overfill-key-1",
                new BigDecimal("0.030000000000"), new BigDecimal("51000.00000000"),
                BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.ZERO, FeeRole.MAKER,
                freshObsUtc(), op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
                "127.0.0.1", "corr-overfill"
            )
        );
        assertEquals("FILL_QUANTITY_EXCEEDS_REMAINING", overfillEx.getErrorCode());
        SecurityContextHolder.clearContext();

        // #11, #14, #18 Second sequential fill (0.015 @ 51200) completes limit order (avg = 51000.00) and scales BTC position to 0.05 qty!
        // Weighted avg BTC position entry: (0.02*50050 + 0.015*50800 + 0.015*51200) / 0.05 = (1001 + 762 + 768)/0.05 = 50620.00000000
        mockMvc.perform(post("/api/v1/paper/orders/" + limitOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("lmt-fill-2", null, "51190.00000000", "51200.00000000", "51195.00000000",
                    "0.050000000000", freshObsUtc(), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.fillSequence").value(2))
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"))
            .andExpect(jsonPath("$.data.orderRemainingQuantity").value(0));

        PaperPositionEntity btcPos = paperPositionRepository.findByExternalUuid(UUID.fromString(posUuidBtc)).orElseThrow();
        assertEquals(0, new BigDecimal("0.050000000000").compareTo(btcPos.getQuantity()));
        assertEquals(0, new BigDecimal("50620.00000000").compareTo(btcPos.getEntryPrice()));

        // #21 Mark-to-market creates UnrealizedPnlSnapshotEntity: mark=54620 => (54620 - 50620) * 0.05 = +200.00
        mockMvc.perform(post("/api/v1/paper/positions/mark-to-market")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(markToMarketJson(posUuidBtc, "54615.00000000", "54625.00000000", "54620.00000000", freshObsUtc())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.unrealizedGrossPnl").value(200.0));
        assertTrue(unrealizedSnapshotRepository.count() >= 1);

        // #23 Explicit funding settlement (-1.50000000 USDT) + replay idempotency
        Instant fundTime = freshObsUtc();
        mockMvc.perform(post("/api/v1/paper/positions/funding")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(fundingJson(posUuidBtc, "fund-btc-1", "-0.00030000", "-1.50000000", fundTime)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.postedFundingSigned").value(-1.5));

        mockMvc.perform(post("/api/v1/paper/positions/funding")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(fundingJson(posUuidBtc, "fund-btc-1", "-0.00030000", "-1.50000000", fundTime)))
            .andExpect(status().isOk());
        assertEquals(1L, fundingRecordRepository.count());

        // #16 Cancellation of open ENTRY order releases risk reservation
        MvcResult cancelTargetRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "LIMIT", "0.500000000000", "2500.00000000",
                    "2420.00000000", "eth-cancel-test", "5.000000", "0.000000", "MAKER",
                    "2540.00000000", "2550.00000000", "2545.00000000", "10.0", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        String cancelOrderUuid = extractDataField(cancelTargetRes, "externalUuid");
        String cancelResKey = "risk-res:" + paperPortfolio.getId() + ":eth-cancel-test";
        assertEquals(OutboxPublishStatus.PENDING, outboxRepository.findByIdempotencyKey(cancelResKey).orElseThrow().getPublishStatus());

        mockMvc.perform(post("/api/v1/paper/orders/" + cancelOrderUuid + "/cancel")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Signal invalidated before fill"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"));
        assertEquals(OutboxPublishStatus.PUBLISHED, outboxRepository.findByIdempotencyKey(cancelResKey).orElseThrow().getPublishStatus());

        // #19 Partial closing of BTC position (exit 0.02 @ bid=51620 => (51620 - 50620) * 0.02 = +20.00 gross)
        MvcResult partExitRes = mockMvc.perform(post("/api/v1/paper/orders/exit")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(exitJson(posUuidBtc, "MARKET", "0.020000000000", "51620.00000000", "btc-part-exit-1",
                    "51620.00000000", "51630.00000000", "51625.00000000", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        String partExitUuid = extractDataField(partExitRes, "externalUuid");
        Thread.sleep(20);
        mockMvc.perform(post("/api/v1/paper/orders/" + partExitUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-part-exit-1", null, "51620.00000000", "51630.00000000", "51625.00000000",
                    "2.0", freshObsUtc(), "0.000000", "0.000000", "TAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"));

        PaperPositionEntity btcAfterPartial = paperPositionRepository.findByExternalUuid(UUID.fromString(posUuidBtc)).orElseThrow();
        assertEquals(PositionStatus.OPEN, btcAfterPartial.getStatus());
        assertEquals(0, new BigDecimal("0.030000000000").compareTo(btcAfterPartial.getQuantity()));
        assertEquals(0, new BigDecimal("20.00000000").compareTo(btcAfterPartial.getRealizedGrossPnl()));

        // #25 Concurrency test: 2 threads race to fill remaining 0.02 of an ETH order via distinct fillIdempotencyKeys -> exact 1 winner, 1 clean rejection, zero overfill
        MvcResult concOrderRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "MARKET", "0.020000000000", "2500.00000000",
                    "2400.00000000", "eth-conc-entry", "5.000000", "0.000000", "TAKER",
                    "2499.00000000", "2500.00000000", "2499.50000000", "5.0", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        String concOrderUuid = extractDataField(concOrderRes, "externalUuid");
        Thread.sleep(20);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        List<Callable<Integer>> workers = List.of(
            () -> runConcurrentSimulate(opJwt, concOrderUuid, "conc-fill-a", ready, start),
            () -> runConcurrentSimulate(opJwt, concOrderUuid, "conc-fill-b", ready, start)
        );
        List<Future<Integer>> futures = new ArrayList<>();
        for (Callable<Integer> w : workers) {
            futures.add(pool.submit(w));
        }
        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();
        List<Integer> codes = new ArrayList<>();
        for (Future<Integer> f : futures) {
            codes.add(f.get(15, TimeUnit.SECONDS));
        }
        pool.shutdownNow();
        assertEquals(1, codes.stream().filter(c -> c == 200).count(), "Exactly one concurrent fill must succeed; got " + codes);
        assertEquals(1, codes.stream().filter(c -> c == 422).count(), "Second concurrent fill must fail cleanly on terminal order; got " + codes);
        assertEquals(1, paperFillRepository.findByPaperOrder_IdOrderByFillSequenceAsc(
            paperOrderRepository.findByExternalUuid(UUID.fromString(concOrderUuid)).orElseThrow().getId(),
            PageRequest.of(0, 10)).getTotalElements());

        // #30 UNKNOWN / ambiguous order state blocks execution/retries until reconciled via recover-unknown
        MvcResult paxgOrderRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, paxg, paxgSpec, "LONG", "LIMIT", "0.100000000000", "2600.00000000",
                    "2500.00000000", "paxg-unknown-test", "5.000000", "0.000000", "MAKER",
                    "2598.00000000", "2600.00000000", "2599.00000000", "5.0", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        String paxgOrderUuid = extractDataField(paxgOrderRes, "externalUuid");
        Thread.sleep(20);
        // Apply 1 partial fill of 0.04, then flag UNKNOWN
        mockMvc.perform(post("/api/v1/paper/orders/" + paxgOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("paxg-part-1", null, "2598.00000000", "2600.00000000", "2599.00000000",
                    "0.040000000000", freshObsUtc(), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/paper/orders/" + paxgOrderUuid + "/mark-unknown")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Simulated simulator worker crash mid-cycle"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.ambiguousRecoveryPending").value(true));

        // Execution attempt while UNKNOWN is blocked
        mockMvc.perform(post("/api/v1/paper/orders/" + paxgOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("paxg-blocked-retry", null, "2598.00000000", "2600.00000000", "2599.00000000",
                    "0.060000000000", freshObsUtc(), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("UNKNOWN_ORDER_REQUIRES_RECONCILIATION"));

        // Cross-user viewer without AUDIT_READ cannot read op's reconciliation; owner & ADMIN auditor succeed
        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperUuid + "/reconcile")
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());

        // Reconcile report flags ambiguousOrdersCount == 1 non-mutatingly
        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperUuid + "/reconcile")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(false))
            .andExpect(jsonPath("$.data.ambiguousOrdersCount").value(1));

        // #30 & #31 Resolve UNKNOWN strictly from persisted fill (0.04 filled, 0.06 remaining), then finish or cancel
        mockMvc.perform(post("/api/v1/paper/orders/" + paxgOrderUuid + "/recover-unknown")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"recoveryNote":"Verified persisted fill 0.04 against DB fills"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.ambiguousRecoveryPending").value(false))
            .andExpect(jsonPath("$.data.status").value("PARTIALLY_FILLED"))
            .andExpect(jsonPath("$.data.filledQuantity").value(0.04));

        // Finish remaining 0.06 PAXG fill cleanly after recovery (pos keeps OPEN while BTC incurs daily loss!)
        mockMvc.perform(post("/api/v1/paper/orders/" + paxgOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("paxg-part-2", null, "2598.00000000", "2600.00000000", "2599.00000000",
                    "0.060000000000", freshObsUtc(), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"));

        // #31 Clean portfolio reconciliation after UNKNOWN recovery
        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperUuid + "/reconcile")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(true))
            .andExpect(jsonPath("$.data.ambiguousOrdersCount").value(0));

        // #20, #27: Close remaining 0.03 BTC @ 43000 -> loss = (43000 - 50620) * 0.03 = -228.60 (total realized -208.60 > 2% daily limit $200, < 3% emergency $300)
        MvcResult fullExitBtcRes = mockMvc.perform(post("/api/v1/paper/orders/exit")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(exitJson(posUuidBtc, "MARKET", "0.030000000000", "43000.00000000", "btc-full-exit-2",
                    "43000.00000000", "43010.00000000", "43005.00000000", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        Thread.sleep(20);
        mockMvc.perform(post("/api/v1/paper/orders/" + extractDataField(fullExitBtcRes, "externalUuid") + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-full-exit-btc", null, "43000.00000000", "43010.00000000", "43005.00000000",
                    "2.0", freshObsUtc(), "0.000000", "0.000000", "TAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"));

        PaperPositionEntity closedBtc = paperPositionRepository.findByExternalUuid(UUID.fromString(posUuidBtc)).orElseThrow();
        assertEquals(PositionStatus.CLOSED, closedBtc.getStatus());
        assertNotNull(closedBtc.getClosedAtUtc());
        assertEquals(0, new BigDecimal("43000.00000000").compareTo(closedBtc.getExitPrice()));
        assertEquals(0, new BigDecimal("-208.60000000").compareTo(closedBtc.getRealizedGrossPnl()));

        // #27: 2% daily loss limit blocks new entry while keeping ETH and PAXG open positions untouched!
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "MARKET", "0.020000000000", "2500.00000000",
                    "2400.00000000", "blocked-daily-loss-1", "5.000000", "0.000000", "TAKER",
                    "2499.00000000", "2500.00000000", "2499.50000000", "5.0", freshObsUtc())))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("RISK_GATE_REJECTED"))
            .andExpect(jsonPath("$.message", containsString("DAILY_LOSS_LIMIT")));
        assertEquals(2L, paperPositionRepository.countByPortfolio_IdAndStatusIn(
            paperPortfolio.getId(), List.of(PositionStatus.OPEN)));

        // #28: Push loss past 3% emergency drawdown via PAXG exit loss and confirm EMERGENCY_STOP triggers without closing ETH
        PaperPositionEntity paxgPos = paperPositionRepository.findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(
                paperPortfolio.getId(), PageRequest.of(0, 10)).getContent().stream()
            .filter(p -> p.getInstrument().getId().equals(paxg.getId()))
            .findFirst().orElseThrow();
        MvcResult paxgExitRes = mockMvc.perform(post("/api/v1/paper/orders/exit")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(exitJson(paxgPos.getExternalUuid().toString(), "MARKET", "0.100000000000", "1200.00000000", "paxg-loss-exit",
                    "1200.00000000", "1201.00000000", "1200.50000000", freshObsUtc())))
            .andExpect(status().isCreated())
            .andReturn();
        Thread.sleep(20);
        mockMvc.perform(post("/api/v1/paper/orders/" + extractDataField(paxgExitRes, "externalUuid") + "/simulate")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-paxg-exit", null, "1200.00000000", "1201.00000000", "1200.50000000",
                    "2.0", freshObsUtc(), "0.000000", "0.000000", "TAKER")))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "MARKET", "0.020000000000", "2500.00000000",
                    "2400.00000000", "blocked-emerg-1", "5.000000", "0.000000", "TAKER",
                    "2499.00000000", "2500.00000000", "2499.50000000", "5.0", freshObsUtc())))
            .andExpect(status().isUnprocessableContent())
            .andExpect(jsonPath("$.code").value("RISK_GATE_REJECTED"));
        assertTrue(emergencyStopRepository.count() >= 1, "3% drawdown must persist EmergencyStopEvent");
        assertEquals(1L, paperPositionRepository.countByPortfolio_IdAndStatusIn(
            paperPortfolio.getId(), List.of(PositionStatus.OPEN)), "ETH open position must remain OPEN");

        // #32 Metrics, snapshot capture, & session stop + RBAC read checks
        mockMvc.perform(post("/api/v1/paper/portfolios/" + paperUuid + "/snapshots?sessionUuid=" + sessionUuid)
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isCreated());
        assertEquals(1L, paperPortfolioSnapshotRepository.count());

        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperUuid + "/metrics")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.totalSessions").value(1))
            .andExpect(jsonPath("$.data.openPositionsCount").value(1))
            .andExpect(jsonPath("$.data.closedPositionsCount").value(2))
            .andExpect(jsonPath("$.data.simulationLabel").value("SIMULATED_PAPER_EXECUTION"));

        mockMvc.perform(post("/api/v1/paper/sessions/" + sessionUuid + "/stop")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"End of paper verification session"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sessionStatus").value("STOPPED"));

        // Start & query second session under separate strategy version to confirm post-stop lifecycle cleanly works
        mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionJson(paperUuid, secondPaperVer.getExternalUuid().toString(), riskCfgUuid, "3.0000", "0.5000")))
            .andExpect(status().isCreated());

        // #24 Strict isolation: zero live positions/orders/fills created across the entire test!
        assertEquals(0L, livePositionRepository.count(), "Live positions table must remain strictly empty");
        assertEquals(0L, liveOrderRepository.count(), "Live orders table must remain strictly empty");
        assertEquals(0L, liveOrderFillRepository.count(), "Live order_fills table must remain strictly empty");
        assertTrue(paperPositionRepository.count() >= 3);
        assertTrue(paperOrderRepository.count() >= 6);
        assertTrue(paperFillRepository.count() >= 7);
        assertTrue(paperTransactionRepository.count() >= 4);
        assertTrue(feeRecordRepository.count() >= 4);
        assertTrue(realizedPnlRepository.count() >= 3);
        assertTrue(portfolioTransactionRepository.count() >= 6);

        // #33 Audit log verification & secret sanitization check
        List<AuditLogEntity> audits = auditLogRepository.findAll();
        assertTrue(audits.stream().anyMatch(a -> "PAPER_TRADING_SESSION_STARTED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "PAPER_ORDER_FILL_APPLIED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "PAPER_ORDER_UNKNOWN_RECOVERED".equals(a.getEventType())));
        assertTrue(audits.stream().anyMatch(a -> "PAPER_RECONCILIATION_RUN".equals(a.getEventType())));
        for (AuditLogEntity a : audits) {
            String combined = (a.getActionSummary() == null ? "" : a.getActionSummary())
                + (a.getAfterStateJson() == null ? "" : a.getAfterStateJson());
            assertFalse(combined.contains(opPass));
            assertFalse(combined.contains(opJwt));
            assertFalse(combined.contains(ephemeralJwtSecret));
        }

        // #31 Final non-mutating reconciliation still completely balanced
        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperUuid + "/reconcile")
                .header("Authorization", "Bearer " + opJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(true));
    }

    private int runConcurrentSimulate(
        String jwt,
        String orderUuid,
        String fillKey,
        CountDownLatch ready,
        CountDownLatch start
    ) throws Exception {
        ready.countDown();
        start.await(5, TimeUnit.SECONDS);
        MvcResult res = mockMvc.perform(post("/api/v1/paper/orders/" + orderUuid + "/simulate")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson(fillKey, null, "2499.00000000", "2500.00000000", "2499.50000000",
                    "5.0", freshObsUtc(), "5.000000", "0.000000", "TAKER")))
            .andReturn();
        return res.getResponse().getStatus();
    }

    private static Instant freshObsUtc() {
        return Instant.now().minusMillis(5);
    }

    private static String startSessionJson(
        String portfolioUuid,
        String strategyVersionUuid,
        String riskConfigUuid,
        String leverage,
        String riskPerTradePct
    ) {
        return """
            {
              "portfolioUuid":"%s",
              "strategyVersionUuid":"%s",
              "riskConfigurationUuid":"%s",
              "leverage":%s,
              "riskPerTradePct":%s
            }
            """.formatted(portfolioUuid, strategyVersionUuid, riskConfigUuid, leverage, riskPerTradePct);
    }

    private static String entryJson(
        String sessionUuid,
        InstrumentEntity instrument,
        ExchangeContractSpecEntity spec,
        String direction,
        String orderType,
        String qty,
        String requestedPrice,
        String stopLossPrice,
        String idempotencyKey,
        String feeBps,
        String slippageBps,
        String feeRole,
        String bid,
        String ask,
        String mark,
        String liquidity,
        Instant observedAt
    ) {
        return """
            {
              "sessionUuid":"%s",
              "instrumentUuid":"%s",
              "contractSpecUuid":"%s",
              "direction":"%s",
              "orderType":"%s",
              "quantity":%s,
              "requestedPrice":%s,
              "stopLossPrice":%s,
              "idempotencyKey":"%s",
              "marketObservation":{
                "bidPrice":%s,
                "askPrice":%s,
                "markPrice":%s,
                "availableLiquidityQty":%s,
                "observedAtUtc":"%s"
              },
              "costAssumptions":{
                "configuredFeeRateBps":%s,
                "configuredSlippageBps":%s,
                "feeRole":"%s"
              },
              "profileCode":"PAPER_SIM_DEFAULT"
            }
            """.formatted(
                sessionUuid, instrument.getExternalUuid(), spec.getExternalUuid(), direction, orderType,
                qty, requestedPrice, stopLossPrice, idempotencyKey,
                bid, ask, mark, liquidity, observedAt.toString(),
                feeBps, slippageBps, feeRole
            );
    }

    private static String exitJson(
        String positionUuid,
        String orderType,
        String qty,
        String reqPrice,
        String idempKey,
        String bid,
        String ask,
        String mark,
        Instant observedAt
    ) {
        return """
            {
              "positionUuid":"%s",
              "orderType":"%s",
              "quantity":%s,
              "requestedPrice":%s,
              "idempotencyKey":"%s",
              "marketObservation":{
                "bidPrice":%s,
                "askPrice":%s,
                "markPrice":%s,
                "availableLiquidityQty":10.0,
                "observedAtUtc":"%s"
              }
            }
            """.formatted(positionUuid, orderType, qty, reqPrice, idempKey, bid, ask, mark, observedAt.toString());
    }

    private static String simulateJson(
        String fillIdempKey,
        String maxFillQty,
        String bid,
        String ask,
        String mark,
        String liquidity,
        Instant observedAt,
        String feeBps,
        String slippageBps,
        String feeRole
    ) {
        String maxFillPart = maxFillQty == null ? "" : "\"maxFillQty\":" + maxFillQty + ",";
        return """
            {
              "fillIdempotencyKey":"%s",
              %s
              "marketObservation":{
                "bidPrice":%s,
                "askPrice":%s,
                "markPrice":%s,
                "availableLiquidityQty":%s,
                "observedAtUtc":"%s"
              },
              "costAssumptions":{
                "configuredFeeRateBps":%s,
                "configuredSlippageBps":%s,
                "feeRole":"%s"
              }
            }
            """.formatted(fillIdempKey, maxFillPart, bid, ask, mark, liquidity, observedAt.toString(),
                feeBps, slippageBps, feeRole);
    }

    private static String markToMarketJson(String posUuid, String bid, String ask, String mark, Instant obsAt) {
        return """
            {
              "positionUuid":"%s",
              "marketObservation":{
                "bidPrice":%s,
                "askPrice":%s,
                "markPrice":%s,
                "availableLiquidityQty":10.0,
                "observedAtUtc":"%s"
              }
            }
            """.formatted(posUuid, bid, ask, mark, obsAt.toString());
    }

    private static String fundingJson(String posUuid, String idempKey, String rate, String amount, Instant settledAt) {
        return """
            {
              "positionUuid":"%s",
              "idempotencyKey":"%s",
              "fundingRate":%s,
              "signedFundingAmount":%s,
              "settledAtUtc":"%s"
            }
            """.formatted(posUuid, idempKey, rate, amount, settledAt.toString());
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
                      "signedAmountSettlement":%s,
                      "marginDeltaSettlement":%s,
                      "referenceEntityType":"MANUAL_ADJUSTMENT",
                      "referenceEntityId":1,
                      "occurredAtUtc":"%s"
                    }
                    """.formatted(scope, idempKey, entryType, amount, marginDelta, occurredAt.toString())))
            .andExpect(status().isCreated());
    }

    private String extractDataField(MvcResult result, String field) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode node = root.path("data").path(field);
        assertFalse(node.isMissingNode(), "Expected data." + field + " in response: " + result.getResponse().getContentAsString());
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
        String exchangeSymbol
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
        spec.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\",\"STOP_MARKET\",\"STOP_LIMIT\"]");
        spec.setSupportsConditionalStop(Boolean.TRUE);
        spec.setSupportsReduceOnly(Boolean.TRUE);
        spec.setSpecVerified(Boolean.TRUE);
        spec.setEffectiveFromUtc(Instant.parse("2026-02-01T00:00:00Z"));
        return contractSpecRepository.saveAndFlush(spec);
    }

    private StrategyVersionEntity createStrategyVersion(
        UserEntity owner,
        String slug,
        String name,
        StrategyLifecycleState state,
        boolean immutable
    ) {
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
        ver.setSpecSha256("c".repeat(64));
        ver.setDslSpecJson("{\"name\":\"" + slug + "\"}");
        ver.setLifecycleState(state);
        ver.setIsImmutable(immutable);
        if (immutable) {
            ver.setLockedAtUtc(Instant.now());
        }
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

    private void seedHealthyFeed(InstrumentEntity instrument, String canonical, BigDecimal mark) {
        var prev = SecurityContextHolder.getContext().getAuthentication();
        try {
            SecurityContextHolder.getContext().setAuthentication(
                new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(
                    "seed-md",
                    "N/A",
                    List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("PAPER_TRADE_EXECUTE"))
                )
            );
            marketDataHealthService.recordObservation(
                new com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest(
                    instrument.getSymbol(),
                    mark.subtract(BigDecimal.ONE),
                    mark.add(BigDecimal.ONE),
                    mark,
                    Instant.now().minusSeconds(1),
                    null,
                    false,
                    "Test feed initialization"
                ),
                null,
                null,
                "corr-seed-md-" + canonical
            );
        } finally {
            SecurityContextHolder.getContext().setAuthentication(prev);
        }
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
                sleepMillis(200);
            }
        }
    }

    private static String readLogTail(Path logFile) {
        try {
            if (!Files.exists(logFile)) {
                return "<no log>";
            }
            List<String> lines = Files.readAllLines(logFile);
            int from = Math.max(0, lines.size() - 30);
            return String.join(System.lineSeparator(), lines.subList(from, lines.size()));
        } catch (IOException e) {
            return "<unreadable log: " + e.getMessage() + ">";
        }
    }

    private static void sleepMillis(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
