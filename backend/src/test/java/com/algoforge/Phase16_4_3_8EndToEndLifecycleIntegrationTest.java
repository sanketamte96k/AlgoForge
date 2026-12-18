package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.QuantEngineProperties;
import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioSnapshotEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestExecutionTiming;
import com.algoforge.enums.BacktestRunMode;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.WalkForwardSplitMethod;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.ValidationRunRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
import com.algoforge.service.notification.NotificationOutboxDispatcher;
import com.algoforge.service.notification.NotificationOutboxDispatcher.DispatchBatchSummary;
import com.algoforge.service.strategy.StrategyLifecycleService;
import com.algoforge.service.strategy.dto.StrategyDtos.TransitionLifecycleRequest;
import jakarta.persistence.EntityManager;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.8 comprehensive end-to-end lifecycle & forward paper-trading readiness test
 * against an isolated disposable MySQL 8.0.46 (Flyway V1..V17):
 * Strategy creation -> immutable version -> hybrid backtest + Python fail-closed check ->
 * Stages A-C qualification -> VALIDATION -> PAPER_TRADING -> paper session + risk controls +
 * partial fills + funding + reconciliation -> 60-day / 50-trade attribution & restart persistence ->
 * independent review & live-trading kill-switch block -> notification outbox isolation.
 */
@SpringBootTest(
    classes = {AlgoForgeApplication.class, Phase16_4_3_8EndToEndLifecycleIntegrationTest.MockQuantTransportConfig.class},
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_8EndToEndLifecycleIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_e2e_16438";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Value("${algoforge.exchange.delta-india.enabled:false}")
    private boolean deltaExchangeEnabled;

    @Value("${algoforge.market-data.delta-india.enabled:false}")
    private boolean marketDataEnabled;

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private EntityManager entityManager;
    @Autowired private TestQuantTransport testQuantTransport;
    @Autowired private QuantEngineProperties quantProperties;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private HistoricalCandleRepository candleRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestConfigurationRepository backtestConfigRepository;
    @Autowired private BacktestMetricsRepository backtestMetricsRepository;
    @Autowired private WalkForwardRunRepository walkForwardRunRepository;
    @Autowired private OutOfSampleResultRepository oosResultRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository portfolioBalanceRepository;
    @Autowired private PortfolioSnapshotRepository snapshotRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private com.algoforge.repository.PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private com.algoforge.service.execution.paper.PaperMarketDataHealthService marketDataHealthService;
    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private NotificationOutboxDispatcher outboxDispatcher;
    @Autowired private StrategyLifecycleService strategyLifecycleService;

    private MockMvc mockMvc;

    record TestQuantTransport(RestClient restClient, MockRestServiceServer server) {
    }

    @TestConfiguration
    static class MockQuantTransportConfig {
        @Bean
        TestQuantTransport testQuantTransport() {
            RestClient.Builder builder = RestClient.builder();
            MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
            return new TestQuantTransport(builder.build(), server);
        }

        @Bean
        @Primary
        @Qualifier("quantEngineRestClient")
        RestClient testQuantRestClient(TestQuantTransport transport) {
            return transport.restClient();
        }
    }

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-e2e16438-");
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
        Runtime.getRuntime().addShutdownHook(new Thread(Phase16_4_3_8EndToEndLifecycleIntegrationTest::cleanupDisposableMySql));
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
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
    }

    @BeforeEach
    void setupEach() {
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
        testQuantTransport.server().reset();
    }

    @Test
    void shouldExecuteCompleteStrategyLifecyclePaperQualificationIsolationAndOutboxSafety() throws Exception {
        assertFalse(deltaExchangeEnabled, "Delta India trading must remain disabled");
        assertFalse(marketDataEnabled, "Market data integration must remain disabled by default");

        // Verify LIVE_EXECUTION_CONTROL is NOT assigned to any seeded role in V12..V17
        try (
            Connection c = DriverManager.getConnection(
                "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB + "?useSSL=false&allowPublicKeyRetrieval=true",
                "algoforge_migrator",
                disposableMigratorPassword
            );
            PreparedStatement ps = c.prepareStatement("""
                SELECT COUNT(*) FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE p.perm_code = ?
                """)
        ) {
            ps.setString(1, RbacConstants.PERM_LIVE_EXECUTION_CONTROL);
            try (ResultSet rs = ps.executeQuery()) {
                assertTrue(rs.next());
                assertEquals(0, rs.getInt(1), "LIVE_EXECUTION_CONTROL must remain unassigned in V1..V17 seeds");
            }
        }

        UserEntity operatorA = ensureUser("e2e_op_a", RbacConstants.ROLE_OPERATOR);
        UserEntity operatorB = ensureUser("e2e_op_b", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("e2e_risk_1", RbacConstants.ROLE_RISK_OFFICER);
        UserEntity admin = ensureUser("e2e_admin_1", RbacConstants.ROLE_ADMIN);

        String opAJwt = loginJwt("e2e_op_a");
        String opBJwt = loginJwt("e2e_op_b");
        String riskJwt = loginJwt("e2e_risk_1");
        String adminJwt = loginJwt("e2e_admin_1");

        // Ensure market instruments & DELTA_INDIA exchange contract specs
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum Perpetual");
        InstrumentEntity paxg = ensureInstrument("PAXG", "Paxos Gold Perpetual");
        InstrumentEntity sol = ensureInstrument("SOLUSD", "Solana Unsupported Test");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA).orElseThrow();
        ExchangeAccountEntity adminExch = ensureExchangeAccount(admin, delta, "e2e-admin-live");
        ExchangeContractSpecEntity btcSpec = ensureContractSpec(delta, btc, "BTCUSD");
        ExchangeContractSpecEntity ethSpec = ensureContractSpec(delta, eth, "ETHUSD");
        seedHealthyFeed(btc, "BTC", new BigDecimal("50000.00000000"));
        seedHealthyFeed(eth, "ETH", new BigDecimal("2500.00000000"));
        seedHealthyFeed(paxg, "PAXG", new BigDecimal("2600.00000000"));

        // =========================================================================
        // A. STRATEGY CREATION & IMMUTABLE VERSIONING (BTCUSD/ETHUSD/PAXGUSD only)
        // =========================================================================
        MvcResult stratRes = mockMvc.perform(post("/api/v1/strategies")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"name":"E2E BTC Trend v1","slug":"e2e-btc-trend-1","description":"Phase 16.4.3.8 E2E strategy"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String strategyUuid = extractDataField(stratRes, "externalUuid");

        // Reject unsupported SOLUSD symbol at strategy version creation time
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "0.9.0",
                      "changeSummary": "Unsupported asset attempt",
                      "dslSpecJson": "{\\"instruments\\":[\\"SOLUSD\\"],\\"timeframe\\":\\"1h\\"}",
                      "parameters": [{"paramKey":"emaFast","paramLabel":"Fast EMA","paramType":"INT","paramValue":"20"}],
                      "lockImmediately": true
                    }
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_STRATEGY_INSTRUMENT"));

        // Create approved immutable v1.0.0 for BTCUSD
        MvcResult verRes = mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "versionSemver": "1.0.0",
                      "changeSummary": "Approved BTCUSD baseline",
                      "dslSpecJson": "{\\"instruments\\":[\\"BTCUSD\\"],\\"timeframe\\":\\"1h\\",\\"indicators\\":[{\\"alias\\":\\"sma_2\\",\\"indicator\\":\\"SMA\\",\\"period\\":2}],\\"longRules\\":{\\"allConditions\\":[{\\"id\\":\\"c1\\",\\"lhs\\":\\"close\\",\\"operator\\":\\"GT\\",\\"rhsType\\":\\"REFERENCE\\",\\"rhsReference\\":\\"sma_2\\"}]}}",
                      "parameters": [
                        {"paramKey":"emaFast","paramLabel":"Fast EMA","paramType":"INT","paramValue":"20"},
                        {"paramKey":"riskPct","paramLabel":"Risk Pct","paramType":"DECIMAL","paramValue":"0.5000"}
                      ],
                      "lockImmediately": true
                    }
                    """))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.lifecycleState").value("DEVELOPMENT"))
            .andExpect(jsonPath("$.data.immutable").value(true))
            .andReturn();
        String versionUuid = extractDataField(verRes, "externalUuid");
        String specSha256 = extractDataField(verRes, "specSha256");
        StrategyVersionEntity verEntity = strategyVersionRepository.findByExternalUuid(UUID.fromString(versionUuid)).orElseThrow();

        // Separate version for cross-version isolation check
        StrategyVersionEntity otherVersion = createExtraImmutableVersion(operatorA, "e2e-other-ver");

        // Advance DEVELOPMENT -> BACKTESTING
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"BACKTESTING","reason":"Ready for hybrid backtest"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("BACKTESTING"));

        // =========================================================================
        // B. HISTORICAL BACKTESTING + PYTHON FAIL-CLOSED ISOLATION
        // =========================================================================
        quantProperties.setEnabled(true);
        Instant btStart = Instant.parse("2026-03-01T00:00:00Z");
        Instant btEnd = Instant.parse("2026-03-01T05:00:00Z");
        seedClosedCandles("BTC", StrategyTimeframe.H1, btStart, 5);

        // Fail-closed test: Python outage must persist FAILED run and NOT unlock VALIDATION
        testQuantTransport.server().expect(method(HttpMethod.POST))
            .andExpect(requestTo("http://127.0.0.1:8095/api/v1/quant/backtests/simulate"))
            .andRespond(withStatus(HttpStatus.SERVICE_UNAVAILABLE));

        mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "e2e-bt-fail-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "instruments": ["BTCUSD"],
                      "timeframe": "1h",
                      "startDateUtc": "%s",
                      "endDateUtc": "%s",
                      "idempotencyKey": "e2e-bt-outage",
                      "autoExecute": true
                    }
                    """.formatted(versionUuid, btStart, btEnd)))
            .andExpect(status().isServiceUnavailable())
            .andExpect(jsonPath("$.code").value("QUANT_ENGINE_UNAVAILABLE"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"VALIDATION","reason":"Attempt with failed backtest only"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("BACKTEST_REQUIRED_FOR_VALIDATION"));

        // Passing Hybrid Backtest run via MockRestServiceServer (Stage A >= 50 trades, PF 1.85, DD 4.0%, +INR net)
        testQuantTransport.server().reset();
        String pySuccessJson = """
            {
              "contractVersion": "1.0.0",
              "correlationId": "e2e-bt-ok-1",
              "status": "COMPLETED",
              "degraded": false,
              "strategyId": "%s",
              "strategyVersion": "1.0.0",
              "strategySpecHash": "%s",
              "timeframe": "1h",
              "runMode": "IN_SAMPLE",
              "executionTiming": "NEXT_BAR_OPEN",
              "sameBarConflictPolicy": "CONSERVATIVE_STOP_FIRST",
              "startDateUtc": "%s",
              "endDateUtc": "%s",
              "simulatedAtUtc": "2026-04-02T00:00:00Z",
              "settlementCurrency": "INR",
              "vectorizedCandidateSignals": 60,
              "metrics": {
                "initialCapital": "10000.00000000",
                "finalEquity": "11200.00000000",
                "grossPnl": "1250.00000000",
                "grossProfit": "1850.00000000",
                "grossLoss": "-600.00000000",
                "totalFees": "30.00000000",
                "totalSlippage": "20.00000000",
                "totalFunding": "0.00000000",
                "netPnl": "1200.00000000",
                "netReturnPct": "12.0000",
                "profitFactor": "1.8500",
                "winRatePct": "60.0000",
                "totalTrades": 60,
                "winningTrades": 36,
                "losingTrades": 24,
                "averageWin": "50.00000000",
                "averageLoss": "-25.00000000",
                "payoffRatio": "2.0000",
                "expectancyPerTrade": "20.00000000",
                "maxDrawdownPct": "4.0000",
                "cagrPct": null,
                "sharpeRatio": "1.4500",
                "sortinoRatio": "1.8000",
                "calmarRatio": null,
                "avgHoldingSeconds": 7200,
                "longPerformance": {"trades": 60, "wins": 36, "losses": 24, "winRatePct": "60.0000", "grossProfit": "1850.00000000", "grossLoss": "-600.00000000", "netPnl": "1200.00000000"},
                "shortPerformance": {"trades": 0, "wins": 0, "losses": 0, "winRatePct": null, "grossProfit": "0.00000000", "grossLoss": "0.00000000", "netPnl": "0.00000000"},
                "instrumentBreakdown": [],
                "dailyPnl": [],
                "costAssumptions": {"fullyCosted": true, "feeScheduleAvailable": true, "fundingHistoryAvailable": false, "fundingObservationsCount": 0, "assumptions": []},
                "metricNotes": {}
              },
              "trades": [
                {
                  "tradeSeq": 1,
                  "instrument": "BTCUSD",
                  "canonicalSymbol": "BTC",
                  "side": "LONG",
                  "contractType": "LINEAR",
                  "settlementCurrency": "INR",
                  "signalTimeUtc": "2026-03-01T01:00:00Z",
                  "entryTimeUtc": "2026-03-01T02:00:00Z",
                  "exitTimeUtc": "2026-03-01T03:00:00Z",
                  "entryPrice": "85000.00000000",
                  "exitPrice": "86000.00000000",
                  "quantity": "0.100000000000",
                  "requestedQuantity": "0.100000000000",
                  "partialFill": false,
                  "leverageUsed": "2.0000",
                  "grossPnl": "100.00000000",
                  "feeCost": "1.00000000",
                  "fundingCost": "0.00000000",
                  "slippageCost": "0.50000000",
                  "netPnl": "98.50000000",
                  "exitReason": "TAKE_PROFIT",
                  "holdingSeconds": 3600
                }
              ],
              "equityCurve": [
                {
                  "snapshotTimeUtc": "2026-03-01T04:00:00Z",
                  "equity": "11200.00000000",
                  "cashBalance": "11200.00000000",
                  "realizedPnl": "1200.00000000",
                  "unrealizedPnl": "0.00000000",
                  "usedMargin": "0.00000000",
                  "availableMargin": "11200.00000000",
                  "cumulativeNetPnl": "1200.00000000",
                  "drawdownPct": "4.0000"
                }
              ],
              "riskEvents": [],
              "dataQualityByInstrument": {},
              "reconciliation": {"reconciled": true, "initialCapital": "10000", "realizedGrossPnl": "1250", "totalFees": "30", "totalSlippage": "20", "netFundingSigned": "0", "endingUnrealizedPnl": "0", "expectedFinalEquity": "11200", "observedFinalEquity": "11200", "discrepancy": "0"}
            }
            """.formatted(strategyUuid, specSha256, btStart, btEnd);

        testQuantTransport.server().expect(method(HttpMethod.POST))
            .andExpect(requestTo("http://127.0.0.1:8095/api/v1/quant/backtests/simulate"))
            .andRespond(withSuccess(pySuccessJson, MediaType.APPLICATION_JSON));

        MvcResult btOkRes = mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .header("X-Correlation-Id", "e2e-bt-ok-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "instruments": ["BTCUSD"],
                      "timeframe": "1h",
                      "runMode": "IN_SAMPLE",
                      "startDateUtc": "%s",
                      "endDateUtc": "%s",
                      "idempotencyKey": "e2e-bt-ok-1",
                      "autoExecute": true
                    }
                    """.formatted(versionUuid, btStart, btEnd)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.strategySpecHash").value(specSha256))
            .andReturn();
        String btRunUuid = extractDataField(btOkRes, "runUuid");

        // Seed Stage B OOS & Stage C Walk-Forward chronologically after IN_SAMPLE
        BacktestRunEntity oosRun = seedCompletedBacktest(verEntity, operatorA, BacktestRunMode.OUT_OF_SAMPLE,
            Instant.parse("2026-04-02T00:00:00Z"), Instant.parse("2026-06-01T00:00:00Z"),
            "1.7000", "3.2000", "14.00", "280.00", 20);
        WalkForwardRunEntity wfRun = seedCompletedWalkForward(verEntity, operatorA);

        // =========================================================================
        // C. VALIDATION STAGES A-C & LIFECYCLE SEAM FIX (VALIDATION -> PAPER_TRADING)
        // =========================================================================
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"VALIDATION","reason":"Stage A completed backtest"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("VALIDATION"));

        // Before validation run exists, VALIDATION -> PAPER_TRADING must still fail 422
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"No validation run yet"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("VALIDATION_PASS_REQUIRED"));

        // Evaluate Stages A-C -> PENDING_PAPER_TRADING (overallOutcome=INCOMPLETE)
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "idempotencyKey": "e2e-val-stage-abc"
                    }
                    """.formatted(versionUuid, btRunUuid, oosRun.getExternalUuid(), wfRun.getExternalUuid())))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PENDING_PAPER_TRADING"))
            .andExpect(jsonPath("$.data.overallOutcome").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false));

        // Phase 16.4.3.8 Seam Fix: Stages A-C completed -> VALIDATION -> PAPER_TRADING MUST SUCCEED!
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"PAPER_TRADING","reason":"Stages A-C passed; entering forward paper qualification"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("PAPER_TRADING"));

        // =========================================================================
        // D. PAPER TRADING SESSION, RISK CONTROLS, ORDERS/FILLS, RECOVERY & ISOLATION
        // =========================================================================
        MvcResult initRiskRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + operatorA.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"PAPER_SIM_DEFAULT","profileName":"E2E Paper Sim Defaults","reason":"Init E2E paper risk defaults"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String riskCfgUuid = extractDataField(initRiskRes, "externalUuid");

        MvcResult paperPortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"E2E Paper Vault INR","reportingCurrency":"INR"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String paperPortfolioUuid = extractDataField(paperPortRes, "externalUuid");
        PortfolioEntity paperPortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(paperPortfolioUuid)).orElseThrow();

        // Other user's paper portfolio & Admin LIVE portfolio for strict isolation
        MvcResult otherPaperRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + opBJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Other Op Paper Vault","reportingCurrency":"INR"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String otherPortfolioUuid = extractDataField(otherPaperRes, "externalUuid");

        MvcResult livePortRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"LIVE","portfolioName":"E2E Isolated Live Vault","reportingCurrency":"INR","exchangeAccountUuid":"%s"}
                    """.formatted(adminExch.getExternalUuid())))
            .andExpect(status().isCreated())
            .andReturn();
        String livePortfolioUuid = extractDataField(livePortRes, "externalUuid");
        PortfolioEntity livePortfolio = portfolioRepository.findByExternalUuid(UUID.fromString(livePortfolioUuid)).orElseThrow();

        // Seed yesterday's INR 10,000.00 deposit & snapshot
        Instant yesterdayUtc = LocalDate.now(ZoneId.of("Asia/Kolkata")).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant().minusSeconds(3600);
        postInrDeposit(paperPortfolioUuid, opAJwt, "e2e-paper-10k", yesterdayUtc);

        PortfolioSnapshotEntity snap = new PortfolioSnapshotEntity();
        snap.setPortfolio(paperPortfolio);
        snap.setReportingCurrency("INR");
        snap.setCashBalanceReporting(new BigDecimal("10000.00000000"));
        snap.setRealizedNetPnlReporting(BigDecimal.ZERO);
        snap.setUnrealizedGrossPnlReporting(BigDecimal.ZERO);
        snap.setTotalEquityReporting(new BigDecimal("10000.00000000"));
        snap.setAvailableMarginReporting(new BigDecimal("10000.00000000"));
        snap.setUsedMarginReporting(BigDecimal.ZERO);
        snap.setCumulativeNetPnlReporting(BigDecimal.ZERO);
        snap.setSnapshotAtUtc(yesterdayUtc.plusSeconds(60));
        snapshotRepository.saveAndFlush(snap);

        // Cross-account qualification portfolio rejection
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","backtestRunUuid":"%s","paperPortfolioUuid":"%s"}
                    """.formatted(versionUuid, btRunUuid, otherPortfolioUuid)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("CROSS_ACCOUNT_EVIDENCE_REJECTED"));

        // Start running paper session
        MvcResult sessRes = mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "portfolioUuid":"%s",
                      "strategyVersionUuid":"%s",
                      "riskConfigurationUuid":"%s",
                      "leverage":"5.0000",
                      "riskPerTradePct":"0.5000"
                    }
                    """.formatted(paperPortfolioUuid, versionUuid, riskCfgUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.sessionStatus").value("RUNNING"))
            .andReturn();
        String sessionUuid = extractDataField(sessRes, "externalUuid");

        // Unsupported SOLUSD rejected on paper order entry
        Instant obsNow = Instant.now().minusSeconds(2);
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "sessionUuid":"%s",
                      "instrumentUuid":"%s",
                      "direction":"LONG",
                      "orderType":"MARKET",
                      "quantity":0.01,
                      "requestedPrice":100.00,
                      "stopLossPrice":95.00,
                      "idempotencyKey":"e2e-sol-reject",
                      "marketObservation":{"bidPrice":99.0,"askPrice":100.0,"markPrice":99.5,"availableLiquidityQty":10.0,"observedAtUtc":"%s"},
                      "costAssumptions":{"configuredFeeRateBps":5.0,"configuredSlippageBps":5.0,"feeRole":"TAKER"},
                      "profileCode":"PAPER_SIM_DEFAULT"
                    }
                    """.formatted(sessionUuid, sol.getExternalUuid(), obsNow)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_PAPER_INSTRUMENT"));

        // Create approved BTC entry order -> idempotent replay -> partial fills -> funding -> complete close
        MvcResult btcEntryRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "LIMIT", "0.020000000000",
                    "50000.00000000", "49500.00000000", "e2e-btc-ord-1", "5.000000", "0.000000",
                    "MAKER", "49990.00000000", "50000.00000000", "49995.00000000", "5.0", obsNow)))
            .andExpect(status().isCreated())
            .andReturn();
        String btcOrderUuid = extractDataField(btcEntryRes, "externalUuid");

        // Idempotent replay returns exact same order
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "LIMIT", "0.020000000000",
                    "50000.00000000", "49500.00000000", "e2e-btc-ord-1", "5.000000", "0.000000",
                    "MAKER", "49990.00000000", "50000.00000000", "49995.00000000", "5.0", obsNow)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.externalUuid").value(btcOrderUuid));

        Thread.sleep(25);
        // Partial fill #1 (0.01) & #2 (0.01)
        MvcResult pf1 = mockMvc.perform(post("/api/v1/paper/orders/" + btcOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("e2e-fill-1", "0.010000000000", "49990.00000000", "50000.00000000", "49995.00000000",
                    "5.0", Instant.now().minusMillis(5), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("PARTIALLY_FILLED"))
            .andReturn();
        String btcPosUuid = extractDataField(pf1, "positionUuid");

        mockMvc.perform(post("/api/v1/paper/orders/" + btcOrderUuid + "/simulate")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("e2e-fill-2", null, "49990.00000000", "50000.00000000", "49995.00000000",
                    "5.0", Instant.now().minusMillis(5), "5.000000", "0.000000", "MAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"));

        // Funding charge & close BTC position -> 1 real PositionStatus.CLOSED trade
        mockMvc.perform(post("/api/v1/paper/positions/funding")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"positionUuid":"%s","idempotencyKey":"e2e-fund-1","fundingRate":-0.0003,"signedFundingAmount":-1.50000000,"settledAtUtc":"%s"}
                    """.formatted(btcPosUuid, Instant.now().minusMillis(5))))
            .andExpect(status().isOk());

        MvcResult exitRes = mockMvc.perform(post("/api/v1/paper/orders/exit")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "positionUuid":"%s",
                      "orderType":"MARKET",
                      "quantity":0.020000000000,
                      "requestedPrice":52000.00000000,
                      "idempotencyKey":"e2e-btc-exit-1",
                      "marketObservation":{"bidPrice":52000.0,"askPrice":52010.0,"markPrice":52005.0,"availableLiquidityQty":5.0,"observedAtUtc":"%s"}
                    }
                    """.formatted(btcPosUuid, Instant.now().minusMillis(5))))
            .andExpect(status().isCreated())
            .andReturn();
        String exitOrdUuid = extractDataField(exitRes, "externalUuid");
        Thread.sleep(25);
        mockMvc.perform(post("/api/v1/paper/orders/" + exitOrdUuid + "/simulate")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("e2e-exit-fill-1", null, "52000.00000000", "52010.00000000", "52005.00000000",
                    "5.0", Instant.now().minusMillis(5), "5.000000", "0.000000", "TAKER")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.resultingOrderStatus").value("FILLED"));

        // Submit & CANCEL an ETH limit order + submit & leave OPEN another ETH order (must NOT count as completed trades!)
        MvcResult cancelRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "LIMIT", "0.100000000000",
                    "2500.00000000", "2420.00000000", "e2e-eth-cancel-1", "5.000000", "0.000000",
                    "MAKER", "2540.00000000", "2550.00000000", "2545.00000000", "10.0", Instant.now().minusSeconds(1))))
            .andExpect(status().isCreated())
            .andReturn();
        String cancelOrdUuid = extractDataField(cancelRes, "externalUuid");
        mockMvc.perform(post("/api/v1/paper/orders/" + cancelOrdUuid + "/cancel")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"reason":"Cancel test non-filled order"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "LIMIT", "0.100000000000",
                    "2480.00000000", "2400.00000000", "e2e-eth-open-1", "5.000000", "0.000000",
                    "MAKER", "2540.00000000", "2550.00000000", "2545.00000000", "10.0", Instant.now().minusSeconds(1))))
            .andExpect(status().isCreated());

        // Reconcile paper portfolio -> BALANCED & verify isolated LIVE portfolio untouched
        mockMvc.perform(get("/api/v1/paper/portfolios/" + paperPortfolioUuid + "/reconcile")
                .header("Authorization", "Bearer " + opAJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.balanced").value(true))
            .andExpect(jsonPath("$.data.ambiguousOrdersCount").value(0));

        assertTrue(portfolioTransactionRepository.findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDescIdDesc(livePortfolio.getId(), "INR", org.springframework.data.domain.PageRequest.of(0, 10)).isEmpty());

        // Seed 2 closed trades on otherVersion into same portfolio -> must NOT bleed into verEntity count!
        seedClosedPaperTrades(otherVersion, paperPortfolio, paperSessionRepository.findByExternalUuid(UUID.fromString(sessionUuid)).orElseThrow(), btc, Instant.now().minus(5, ChronoUnit.DAYS), 2);

        // =========================================================================
        // E. FORWARD PAPER QUALIFICATION: INCOMPLETE COUNTS, RESTART SURVIVAL & 60D/50T
        // =========================================================================
        // With 1 closed BTC trade, 1 cancelled ETH order, 1 open ETH order, and 2 otherVersion trades -> MUST count ONLY 1!
        mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s"
                    }
                    """.formatted(versionUuid, btRunUuid, oosRun.getExternalUuid(), wfRun.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PAPER_TRADING_IN_PROGRESS"))
            .andExpect(jsonPath("$.data.overallOutcome").value("INCOMPLETE"))
            .andExpect(jsonPath("$.data.summary.paperProgress.actualCompletedTrades").value(1))
            .andExpect(jsonPath("$.data.summary.paperProgress.actualDays").value(0));

        // Add 49 more closed trades for verEntity at 30 elapsed calendar days -> 50 trades, < 60 days -> STILL PAPER_TRADING_IN_PROGRESS
        PaperTradingSessionEntity runningSession = paperSessionRepository.findByExternalUuid(UUID.fromString(sessionUuid)).orElseThrow();
        Instant thirtyDaysAgo = Instant.now().minus(30, ChronoUnit.DAYS);
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            jdbcTemplate.update("UPDATE paper_trading_sessions SET started_at_utc = ? WHERE id = ?",
                java.sql.Timestamp.from(thirtyDaysAgo), runningSession.getId())
        );
        seedClosedPaperTrades(verEntity, paperPortfolio, runningSession, btc, thirtyDaysAgo.plusSeconds(60), 49);

        // Clear persistence context to verify restart-style DB state durability
        entityManager.clear();

        MvcResult partialProgRes = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s"
                    }
                    """.formatted(versionUuid, btRunUuid, oosRun.getExternalUuid(), wfRun.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("PAPER_TRADING_IN_PROGRESS"))
            .andExpect(jsonPath("$.data.summary.paperProgress.actualCompletedTrades").value(50))
            .andExpect(jsonPath("$.data.summary.paperProgress.actualDays").value(30))
            .andReturn();
        String inProgRunUuid = extractDataField(partialProgRes, "runUuid");

        // Cannot bypass 60-day threshold for independent approval
        mockMvc.perform(post("/api/v1/strategy-validation/runs/" + inProgRunUuid + "/review")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"Attempt premature approval at 30d"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("QUALIFICATION_NOT_READY_FOR_REVIEW"));

        // Advance session start timestamp to 61 real elapsed days & re-evaluate -> READY_FOR_INDEPENDENT_REVIEW
        Instant sixtyOneDaysAgo = Instant.now().minus(61, ChronoUnit.DAYS);
        new TransactionTemplate(transactionManager).executeWithoutResult(st ->
            jdbcTemplate.update("UPDATE paper_trading_sessions SET started_at_utc = ? WHERE id = ?",
                java.sql.Timestamp.from(sixtyOneDaysAgo), runningSession.getId())
        );

        MvcResult readyRes = mockMvc.perform(post("/api/v1/strategy-validation/runs")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "backtestRunUuid": "%s",
                      "oosBacktestRunUuid": "%s",
                      "walkForwardRunUuid": "%s",
                      "paperPortfolioUuid": "%s"
                    }
                    """.formatted(versionUuid, btRunUuid, oosRun.getExternalUuid(), wfRun.getExternalUuid(), paperPortfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.qualificationStatus").value("READY_FOR_INDEPENDENT_REVIEW"))
            .andExpect(jsonPath("$.data.overallOutcome").value("PASS"))
            .andExpect(jsonPath("$.data.summary.eligibleForDeploymentReview").value(true))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false))
            .andReturn();
        String readyRunUuid = extractDataField(readyRes, "runUuid");

        // =========================================================================
        // F. INDEPENDENT DEPLOYMENT REVIEW, LIVE TRADING BLOCK & OUTBOX ISOLATION
        // =========================================================================
        // Self-review forbidden
        mockMvc.perform(post("/api/v1/strategy-validation/runs/" + readyRunUuid + "/review")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"Self review attempt"}
                    """))
            .andExpect(status().isForbidden());

        // Missing 2FA rejected for Risk Officer
        mockMvc.perform(post("/api/v1/strategy-validation/runs/" + readyRunUuid + "/review")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":false,"reason":"Missing 2FA test"}
                    """))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("TWO_FACTOR_REQUIRED"));

        // Independent Risk Officer approval -> APPROVED_FOR_DEPLOYMENT_REVIEW (live still disabled)
        mockMvc.perform(post("/api/v1/strategy-validation/runs/" + readyRunUuid + "/review")
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"decision":"APPROVED","twoFactorVerified":true,"reason":"All 4 qualification stages verified over 61d and 50 paper trades."}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.qualificationStatus").value("APPROVED_FOR_DEPLOYMENT_REVIEW"))
            .andExpect(jsonPath("$.data.liveExecutionAuthorized").value(false));

        // Lifecycle advance PAPER_TRADING -> MANUAL_APPROVAL_PENDING -> LIVE_APPROVED, then LIVE_ACTIVE blocked!
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + opAJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"MANUAL_APPROVAL_PENDING","reason":"Submitting qualified strategy for deployment review"}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("MANUAL_APPROVAL_PENDING"));

        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/approve-live")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"justification":"Independent admin review approved for deployment registry only","twoFactorVerified":true}
                    """))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.lifecycleState").value("LIVE_APPROVED"));

        // Attempting LIVE_ACTIVE via HTTP is forbidden without LIVE_EXECUTION_CONTROL
        mockMvc.perform(post("/api/v1/strategies/" + strategyUuid + "/versions/" + versionUuid + "/lifecycle")
                .header("Authorization", "Bearer " + adminJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"targetState":"LIVE_ACTIVE","reason":"Attempt live activation"}
                    """))
            .andExpect(status().isForbidden());

        // Even with programmatic LIVE_EXECUTION_CONTROL authority, disabled Delta flag blocks activation 422 LIVE_EXCHANGE_DISABLED
        List<SimpleGrantedAuthority> liveControlAuths = List.of(new SimpleGrantedAuthority(RbacConstants.PERM_LIVE_EXECUTION_CONTROL));
        org.springframework.security.core.context.SecurityContextHolder.getContext().setAuthentication(
            new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(admin.getUsername(), null, liveControlAuths)
        );
        try {
            Exception liveEx = org.junit.jupiter.api.Assertions.assertThrows(
                com.algoforge.common.exception.BusinessRuleViolationException.class,
                () -> strategyLifecycleService.transitionLifecycle(
                    UUID.fromString(strategyUuid),
                    UUID.fromString(versionUuid),
                    new TransitionLifecycleRequest(StrategyLifecycleState.LIVE_ACTIVE, "Attempt programmatic live activation", true),
                    admin.getId(),
                    liveControlAuths,
                    "127.0.0.1",
                    "corr-live-block"
                )
            );
            assertEquals("LIVE_EXCHANGE_DISABLED", ((com.algoforge.common.exception.BusinessRuleViolationException) liveEx).getErrorCode());
        } finally {
            org.springframework.security.core.context.SecurityContextHolder.clearContext();
        }

        // Outbox Isolation Check: insert non-notification workflow outbox rows -> NotificationOutboxDispatcher must NEVER touch them!
        String nonNotifKey = "workflow-isolation-" + UUID.randomUUID();
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            for (String agg : List.of("RISK_RESERVATION", "PAPER_ORDER_RECOVERY", "PAPER_FILL_IDEMPOTENCY", "EMERGENCY_EXECUTION_CONTROL")) {
                OutboxEventEntity oe = new OutboxEventEntity();
                oe.setAggregateType(agg);
                oe.setAggregateId(999999L);
                oe.setEventType(agg + "_TEST");
                oe.setPayloadJson("{\"isolated\":true}");
                oe.setCorrelationId("corr-outbox-iso");
                oe.setIdempotencyKey(nonNotifKey + ":" + agg);
                oe.setPublishStatus(OutboxPublishStatus.PENDING);
                outboxEventRepository.saveAndFlush(oe);
            }
        });

        DispatchBatchSummary summary = outboxDispatcher.dispatchPendingBatch(100);
        assertNotNull(summary);
        for (String agg : List.of("RISK_RESERVATION", "PAPER_ORDER_RECOVERY", "PAPER_FILL_IDEMPOTENCY", "EMERGENCY_EXECUTION_CONTROL")) {
            OutboxEventEntity untouched = outboxEventRepository.findByIdempotencyKey(nonNotifKey + ":" + agg).orElseThrow();
            assertEquals(OutboxPublishStatus.PENDING, untouched.getPublishStatus(),
                "NotificationOutboxDispatcher must never consume " + agg);
        }
    }

    private void postInrDeposit(String portfolioUuid, String jwt, String idempKey, Instant occurredAt) throws Exception {
        mockMvc.perform(post("/api/v1/portfolios/" + portfolioUuid + "/transactions")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"%s",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"INR",
                      "signedAmountSettlement":10000.00000000,
                      "marginDeltaSettlement":0.00000000,
                      "referenceEntityType":"MANUAL_ADJUSTMENT",
                      "referenceEntityId":1,
                      "occurredAtUtc":"%s"
                    }
                    """.formatted(idempKey, occurredAt)))
            .andExpect(status().isCreated());
    }

    private void seedClosedPaperTrades(
        StrategyVersionEntity ver,
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        InstrumentEntity btc,
        Instant baseTime,
        int count
    ) {
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            for (int i = 0; i < count; i++) {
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
                BigDecimal gross = (i % 4 == 3) ? new BigDecimal("-80.00000000") : new BigDecimal("110.00000000");
                p.setRealizedGrossPnl(gross);
                p.setPostedFees(BigDecimal.ZERO);
                p.setPostedFundingSigned(BigDecimal.ZERO);
                p.setAnalyticalSlippageVsReq(BigDecimal.ZERO);
                p.setNetPnlCumulative(gross);
                p.setOpenedAtUtc(baseTime.plus(i + 1L, ChronoUnit.MINUTES));
                p.setClosedAtUtc(baseTime.plus(i + 2L, ChronoUnit.MINUTES));
                paperPositionRepository.saveAndFlush(p);
            }
        });
    }

    private void seedClosedCandles(String symbol, StrategyTimeframe tf, Instant start, int count) {
        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            ExchangeEntity exch = exchangeRepository.findByExchangeCode(MarketDataInstrumentCatalog.EXCHANGE_CODE_DELTA_INDIA).orElseThrow();
            InstrumentEntity inst = instrumentRepository.findBySymbol(symbol).orElseThrow();
            MarketDataSourceEntity src = marketDataSourceRepository.findBySourceCode(MarketDataInstrumentCatalog.DATA_SOURCE_DELTA_INDIA_REST).orElseThrow();
            long step = MarketDataInstrumentCatalog.durationSeconds(tf);
            List<HistoricalCandleEntity> items = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                Instant openT = start.plusSeconds(i * step);
                HistoricalCandleEntity c = new HistoricalCandleEntity();
                c.setExchange(exch);
                c.setInstrument(inst);
                c.setMarketDataSource(src);
                c.setTimeframe(tf);
                c.setOpenTimeUtc(openT);
                c.setCloseTimeUtc(openT.plusSeconds(step));
                c.setOpenPrice(new BigDecimal("85000.00"));
                c.setHighPrice(new BigDecimal("86200.00"));
                c.setLowPrice(new BigDecimal("84800.00"));
                c.setClosePrice(new BigDecimal("86000.00"));
                c.setVolume(new BigDecimal("100.0"));
                c.setIsClosed(true);
                c.setQualityFlag(CandleQualityFlag.CLEAN);
                c.setArchivedInParquet(false);
                items.add(c);
            }
            candleRepository.saveAllAndFlush(items);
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
            bt.setCorrelationId("bt-seed-" + UUID.randomUUID().toString().substring(0, 8));
            bt.setStrategySpecHash(ver.getSpecSha256());
            bt.setIsDegraded(false);
            bt.setStartedAtUtc(Instant.now().minusSeconds(60));
            bt.setCompletedAtUtc(Instant.now());
            BacktestRunEntity saved = backtestRunRepository.saveAndFlush(bt);

            BacktestConfigurationEntity cfg = new BacktestConfigurationEntity();
            cfg.setBacktestRun(saved);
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
            m.setBacktestRun(saved);
            m.setGrossPnl(new BigDecimal(netPnl));
            m.setFinalEquity(new BigDecimal("10000.00000000").add(new BigDecimal(netPnl)));
            m.setGrossProfit(new BigDecimal(netPnl));
            m.setGrossLoss(BigDecimal.ZERO);
            m.setTotalFees(BigDecimal.TEN);
            m.setTotalFunding(BigDecimal.ZERO);
            m.setTotalSlippage(BigDecimal.TEN);
            m.setNetPnl(new BigDecimal(netPnl));
            m.setNetReturnPct(new BigDecimal("2.8000"));
            m.setProfitFactor(new BigDecimal(pf));
            m.setMaxDrawdownPct(new BigDecimal(dd));
            m.setExpectancyPerTrade(new BigDecimal(exp));
            m.setTotalTrades(trades);
            m.setWinningTrades((int) Math.round(trades * 0.6));
            m.setLosingTrades(trades - (int) Math.round(trades * 0.6));
            backtestMetricsRepository.saveAndFlush(m);
            return saved;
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
            wf.setStabilityScore(new BigDecimal("0.7800"));
            wf.setStatus(AsyncJobStatus.COMPLETED);
            WalkForwardRunEntity savedWf = walkForwardRunRepository.saveAndFlush(wf);

            Instant base = Instant.parse("2026-04-01T00:00:00Z");
            for (short i = 1; i <= 3; i++) {
                OutOfSampleResultEntity fold = new OutOfSampleResultEntity();
                fold.setWalkForwardRun(savedWf);
                fold.setFoldIndex(i);
                fold.setOosStartUtc(base.plus(i * 10L, ChronoUnit.DAYS));
                fold.setOosEndUtc(base.plus((i + 1) * 10L, ChronoUnit.DAYS));
                fold.setOosNetPnl(new BigDecimal("150.00000000"));
                fold.setOosSharpe(new BigDecimal("1.4000"));
                fold.setOosProfitFactor(new BigDecimal("1.6800"));
                fold.setOosMaxDrawdownPct(new BigDecimal("3.8000"));
                fold.setOosTradesCount(18);
                fold.setPassedFold(Boolean.TRUE);
                oosResultRepository.saveAndFlush(fold);
            }
            return savedWf;
        });
    }

    private StrategyVersionEntity createExtraImmutableVersion(UserEntity owner, String slug) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setOwnerUser(owner);
            s.setSlug(slug);
            s.setName("Extra Strategy " + slug);
            s = strategyRepository.saveAndFlush(s);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setStrategy(s);
            v.setCreatedBy(owner);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setSpecSha256("e".repeat(64));
            v.setDslSpecJson("{\"instruments\":[\"BTCUSD\"]}");
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(true);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private UserEntity ensureUser(String username, String roleCode) {
        return new TransactionTemplate(transactionManager).execute(st ->
            userRepository.findByUsername(username).orElseGet(() -> {
                UserEntity u = new UserEntity();
                u.setExternalUuid(UuidV7Generator.generate());
                u.setUsername(username);
                u.setEmail(username + "@algoforge.test");
                u.setPasswordHash(passwordEncoder.encode("E2eSecret!2026"));
                u.setDisplayName(username);
                u.setAccountStatus(AccountStatus.ACTIVE);
                u.setFailedLoginAttempts(0);
                UserEntity saved = userRepository.saveAndFlush(u);
                RoleEntity r = roleRepository.findByRoleCode(roleCode).orElseThrow();
                UserRoleEntity ur = new UserRoleEntity();
                ur.setId(new UserRoleId(saved.getId(), r.getId()));
                ur.setUser(saved);
                ur.setRole(r);
                ur.setGrantedAtUtc(Instant.now());
                userRoleRepository.saveAndFlush(ur);
                return saved;
            })
        );
    }

    private String loginJwt(String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"identifier":"%s","password":"E2eSecret!2026"}
                    """.formatted(username)))
            .andExpect(status().isOk())
            .andReturn();
        return extractDataField(res, "accessToken");
    }

    private String extractDataField(MvcResult result, String field) throws Exception {
        JsonNode root = objectMapper.readTree(result.getResponse().getContentAsString());
        JsonNode node = root.path("data").path(field);
        assertFalse(node.isMissingNode(), "Expected data." + field + " in " + result.getResponse().getContentAsString());
        return node.asString();
    }

    private InstrumentEntity ensureInstrument(String symbol, String name) {
        return instrumentRepository.findBySymbol(symbol).orElseGet(() -> {
            InstrumentEntity entity = new InstrumentEntity();
            entity.setExternalUuid(UuidV7Generator.generate());
            entity.setSymbol(symbol);
            entity.setAssetName(name);
            entity.setAssetClass(AssetClass.CRYPTO);
            entity.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(entity);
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
        return exchangeAccountRepository.saveAndFlush(entity);
    }

    private ExchangeContractSpecEntity ensureContractSpec(ExchangeEntity exchange, InstrumentEntity inst, String sym) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            List<ExchangeContractSpecEntity> existing = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(exchange.getId(), inst.getId());
            for (ExchangeContractSpecEntity oldSpec : existing) {
                if (Boolean.TRUE.equals(oldSpec.getSpecVerified())
                    && oldSpec.getMinOrderQty().compareTo(new BigDecimal("0.01")) <= 0) {
                    return oldSpec;
                }
                oldSpec.setEffectiveToUtc(Instant.parse("2026-01-31T23:59:59Z"));
                contractSpecRepository.saveAndFlush(oldSpec);
            }
            ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
            spec.setExternalUuid(UuidV7Generator.generate());
            spec.setExchange(exchange);
            spec.setInstrument(inst);
            spec.setExchangeSymbol(sym);
            spec.setExchangeProductId(switch (sym.toUpperCase()) {
                case "BTCUSD" -> 27L;
                case "ETHUSD" -> 3136L;
                case "PAXGUSD" -> 123006L;
                default -> null;
            });
            spec.setProductState("live");
            spec.setTradingStatus("operational");
            spec.setContractType(ContractType.LINEAR);
            spec.setBaseCurrency(inst.getSymbol().replace("USD", ""));
            spec.setQuoteCurrency("USD");
            spec.setPriceDenomination("USD");
            spec.setSettlementCurrency("INR");
            spec.setFeeDenomination("INR");
            spec.setFundingDenomination("INR");
            spec.setContractMultiplier(new BigDecimal("1.000000000000"));
            spec.setTickSize(new BigDecimal("0.50000000"));
            spec.setLotSize(new BigDecimal("0.001000000000"));
            spec.setMinOrderQty(new BigDecimal("0.001000000000"));
            spec.setInitialMarginRate(new BigDecimal("0.020000"));
            spec.setMaintenanceMarginRate(new BigDecimal("0.010000"));
            spec.setMaxExchangeLeverage(new BigDecimal("25.0000"));
            spec.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\",\"STOP_MARKET\",\"STOP_LIMIT\"]");
            spec.setSupportsConditionalStop(Boolean.TRUE);
            spec.setSupportsReduceOnly(Boolean.TRUE);
            spec.setSpecVerified(Boolean.TRUE);
            spec.setEffectiveFromUtc(Instant.parse("2026-02-01T00:00:00Z"));
            return contractSpecRepository.saveAndFlush(spec);
        });
    }

    private static String entryJson(
        String sessionUuid, InstrumentEntity instrument, ExchangeContractSpecEntity spec,
        String direction, String orderType, String qty, String requestedPrice, String stopLossPrice,
        String idempotencyKey, String feeBps, String slippageBps, String feeRole,
        String bid, String ask, String mark, String liquidity, Instant observedAt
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

    private static String simulateJson(
        String fillIdempKey, String maxFillQty, String bid, String ask, String mark,
        String liquidity, Instant observedAt, String feeBps, String slippageBps, String feeRole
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

    private static void waitUntilReadyAndProvisionAccounts(int port, Path logFile) throws Exception {
        String rootUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        Exception lastError = null;
        for (int attempt = 0; attempt < 120; attempt++) {
            try (Connection conn = DriverManager.getConnection(rootUrl, "root", ""); Statement stmt = conn.createStatement()) {
                stmt.execute("CREATE DATABASE `" + DISPOSABLE_DB + "` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'");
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

    private void seedHealthyFeed(InstrumentEntity instrument, String canonical, BigDecimal mark) {
        var ctx = org.springframework.security.core.context.SecurityContextHolder.getContext();
        var prev = ctx.getAuthentication();
        try {
            ctx.setAuthentication(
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
            ctx.setAuthentication(prev);
        }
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
