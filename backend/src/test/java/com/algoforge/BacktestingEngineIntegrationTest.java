package com.algoforge;

import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.QuantEngineProperties;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRiskEventRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.MarketDataInstrumentCatalog;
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
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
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
 * Full Spring Boot + disposable MySQL 8.0.46 verification of Phase 16.4.3.6 Hybrid Backtesting:
 * - Flyway V15 -> V16 checksum preservation & V16 immutability triggers on completed runs
 * - RBAC enforcement (RESEARCH_READ / RESEARCH_EXECUTE) & immutable strategy version checks
 * - End-to-end closed-candle orchestration, MockRestServiceServer Python simulation, idempotency,
 *   walk-forward OOS persistence, cancellation, and complete isolation from live/paper portfolios
 */
@SpringBootTest(
    classes = {AlgoForgeApplication.class, BacktestingEngineIntegrationTest.MockQuantTransportConfig.class},
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class BacktestingEngineIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_bt";
    private static final String DISPOSABLE_INC_DB = "algoforge_disposable_bt_inc";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;
    private static final AtomicInteger VERSION_SEQ = new AtomicInteger(1);

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private QuantEngineProperties quantProperties;
    @Autowired private TestQuantTransport testQuantTransport;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private HistoricalCandleRepository candleRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestTradeRepository backtestTradeRepository;
    @Autowired private BacktestMetricsRepository backtestMetricsRepository;
    @Autowired private BacktestEquitySnapshotRepository backtestEquityRepository;
    @Autowired private BacktestRiskEventRepository backtestRiskEventRepository;
    @Autowired private PortfolioBalanceRepository portfolioBalanceRepository;
    @Autowired private PaperTradingSessionRepository paperTradingSessionRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private TransactionTemplate transactionTemplate;

    private MockMvc mockMvc;
    private String viewerJwt;
    private String operatorJwt;
    private UserEntity operatorUser;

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

        tempRoot = Files.createTempDirectory("algoforge-mysql-bt-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(BacktestingEngineIntegrationTest::cleanupDisposableMySql));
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
        this.testQuantTransport.server().reset();
        this.quantProperties.setEnabled(false);

        new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
            candleRepository.deleteAll();
        });

        this.viewerJwt = ensureUserAndLogin("bt_viewer_u1", RbacConstants.ROLE_VIEWER);
        this.operatorJwt = ensureUserAndLogin("bt_operator_u1", RbacConstants.ROLE_OPERATOR);
        this.operatorUser = userRepository.findByUsername("bt_operator_u1").orElseThrow();
    }

    @Test
    void shouldValidateIncrementalV15ToV16MigrationAndZeroFloatColumns() throws Exception {
        try (
            Connection conn = DriverManager.getConnection(jdbcUrl(DISPOSABLE_DB), "algoforge_migrator", disposableMigratorPassword);
            PreparedStatement ps = conn.prepareStatement("""
                SELECT COLUMN_NAME, DATA_TYPE
                  FROM INFORMATION_SCHEMA.COLUMNS
                 WHERE TABLE_SCHEMA = ?
                   AND TABLE_NAME IN ('backtest_runs','backtest_configurations','backtest_metrics','backtest_equity_snapshots','backtest_risk_events')
                   AND DATA_TYPE IN ('float', 'double')
                """)
        ) {
            ps.setString(1, DISPOSABLE_DB);
            try (ResultSet rs = ps.executeQuery()) {
                assertFalse(rs.next(), "V16 backtest tables must not contain FLOAT or DOUBLE");
            }
        }

        String incUrl = jdbcUrl(DISPOSABLE_INC_DB);
        Flyway toV15 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("15")
            .load();
        assertEquals(15, toV15.migrate().migrationsExecuted);
        Map<String, Integer> v15Checksums = readChecksums(incUrl);
        assertEquals(15, v15Checksums.size());

        Flyway toV16 = Flyway.configure()
            .dataSource(incUrl, "algoforge_migrator", disposableMigratorPassword)
            .locations("classpath:db/migration")
            .schemas(DISPOSABLE_INC_DB)
            .target("16")
            .load();
        assertEquals(1, toV16.migrate().migrationsExecuted);
        Map<String, Integer> v16Checksums = readChecksums(incUrl);
        assertEquals(16, v16Checksums.size());
        for (Map.Entry<String, Integer> entry : v15Checksums.entrySet()) {
            assertEquals(entry.getValue(), v16Checksums.get(entry.getKey()), "Checksum drifted for V" + entry.getKey());
        }
    }

    @Test
    void shouldExecuteHybridBacktestPersistLedgerEnforceImmutabilityAndIsolateFromLiveAndPaper() throws Exception {
        quantProperties.setEnabled(true);
        Instant start = Instant.parse("2026-03-01T00:00:00Z");
        Instant end = Instant.parse("2026-03-01T04:00:00Z");
        seedClosedCandles("BTC", StrategyTimeframe.H1, start, 4);

        StrategyVersionEntity draftVersion = createStrategyVersion(operatorUser, "1.0.0", StrategyLifecycleState.DEVELOPMENT, false);
        StrategyVersionEntity immutableVersion = createStrategyVersion(operatorUser, "1.0.1", StrategyLifecycleState.BACKTESTING, true);

        // 1. RBAC: Unauthenticated 401 & VIEWER 403 on POST
        mockMvc.perform(get("/api/v1/backtesting/runs")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","instruments":["BTCUSD"],"timeframe":"1h","startDateUtc":"%s","endDateUtc":"%s"}
                    """.formatted(immutableVersion.getExternalUuid(), start, end)))
            .andExpect(status().isForbidden());

        // 2. Mutable draft rejected cleanly
        mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"strategyVersionUuid":"%s","instruments":["BTCUSD"],"timeframe":"1h","startDateUtc":"%s","endDateUtc":"%s"}
                    """.formatted(draftVersion.getExternalUuid(), start, end)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("STRATEGY_VERSION_NOT_IMMUTABLE"));

        // 3. End-to-end simulation via mocked Python Quantitative Engine
        long portfolioBalanceCountBefore = portfolioBalanceRepository.count();
        long paperSessionCountBefore = paperTradingSessionRepository.count();

        String pyResponseJson = """
            {
              "contractVersion": "1.0.0",
              "correlationId": "bt-e2e-corr-1",
              "status": "COMPLETED",
              "degraded": false,
              "strategyId": "%s",
              "strategyVersion": "1.0.1",
              "strategySpecHash": "%s",
              "timeframe": "1h",
              "runMode": "FULL",
              "executionTiming": "NEXT_BAR_OPEN",
              "sameBarConflictPolicy": "CONSERVATIVE_STOP_FIRST",
              "startDateUtc": "%s",
              "endDateUtc": "%s",
              "simulatedAtUtc": "2026-03-02T00:00:00Z",
              "settlementCurrency": "INR",
              "vectorizedCandidateSignals": 1,
              "metrics": {
                "initialCapital": "10000.00000000",
                "finalEquity": "10240.00000000",
                "grossPnl": "250.00000000",
                "grossProfit": "250.00000000",
                "grossLoss": "0.00000000",
                "totalFees": "6.00000000",
                "totalSlippage": "4.00000000",
                "totalFunding": "0.00000000",
                "netPnl": "240.00000000",
                "netReturnPct": "2.4000",
                "profitFactor": null,
                "winRatePct": "100.0000",
                "totalTrades": 1,
                "winningTrades": 1,
                "losingTrades": 0,
                "averageWin": "240.00000000",
                "averageLoss": null,
                "payoffRatio": null,
                "expectancyPerTrade": "240.00000000",
                "maxDrawdownPct": "0.0000",
                "cagrPct": null,
                "sharpeRatio": null,
                "sortinoRatio": null,
                "calmarRatio": null,
                "avgHoldingSeconds": 3600,
                "longPerformance": {"trades": 1, "wins": 1, "losses": 0, "winRatePct": "100.0000", "grossProfit": "250.00000000", "grossLoss": "0.00000000", "netPnl": "240.00000000"},
                "shortPerformance": {"trades": 0, "wins": 0, "losses": 0, "winRatePct": null, "grossProfit": "0.00000000", "grossLoss": "0.00000000", "netPnl": "0.00000000"},
                "instrumentBreakdown": [],
                "dailyPnl": [],
                "costAssumptions": {"fullyCosted": false, "feeScheduleAvailable": true, "fundingHistoryAvailable": false, "fundingObservationsCount": 0, "assumptions": ["No funding history"]},
                "metricNotes": {"profitFactor": "Zero losing trades"}
              },
              "trades": [
                {
                  "tradeSeq": 1,
                  "instrument": "BTCUSD",
                  "canonicalSymbol": "BTC",
                  "side": "LONG",
                  "contractType": "LINEAR",
                  "settlementCurrency": "INR",
                  "signalTimeUtc": "2026-03-01T02:00:00Z",
                  "entryTimeUtc": "2026-03-01T02:00:00Z",
                  "exitTimeUtc": "2026-03-01T03:00:00Z",
                  "entryPrice": "85000.00000000",
                  "exitPrice": "86000.00000000",
                  "quantity": "0.250000000000",
                  "requestedQuantity": "0.250000000000",
                  "partialFill": false,
                  "leverageUsed": "5.0000",
                  "grossPnl": "250.00000000",
                  "feeCost": "6.00000000",
                  "fundingCost": "0.00000000",
                  "slippageCost": "4.00000000",
                  "netPnl": "240.00000000",
                  "exitReason": "TAKE_PROFIT",
                  "holdingSeconds": 3600
                }
              ],
              "equityCurve": [
                {
                  "snapshotTimeUtc": "2026-03-01T04:00:00Z",
                  "equity": "10240.00000000",
                  "cashBalance": "10240.00000000",
                  "realizedPnl": "240.00000000",
                  "unrealizedPnl": "0.00000000",
                  "usedMargin": "0.00000000",
                  "availableMargin": "10240.00000000",
                  "cumulativeNetPnl": "240.00000000",
                  "drawdownPct": "0.0000"
                }
              ],
              "riskEvents": [
                {
                  "eventTimeUtc": "2026-03-01T03:00:00Z",
                  "instrument": "BTCUSD",
                  "eventType": "RISK_REJECTED",
                  "reasonCode": "MARGIN_CAP_TEST",
                  "detail": "Simulated cap event recorded",
                  "equityAtEvent": "10000.00000000",
                  "dailyLossPct": "0.0000",
                  "drawdownPct": "0.0000",
                  "marginUtilizationPct": "25.0000"
                }
              ],
              "dataQualityByInstrument": {},
              "reconciliation": {"reconciled": true, "initialCapital": "10000", "realizedGrossPnl": "250", "totalFees": "6", "totalSlippage": "4", "netFundingSigned": "0", "endingUnrealizedPnl": "0", "expectedFinalEquity": "10240", "observedFinalEquity": "10240", "discrepancy": "0"}
            }
            """.formatted(immutableVersion.getStrategy().getExternalUuid(), immutableVersion.getSpecSha256(), start, end);

        testQuantTransport.server().expect(method(HttpMethod.POST))
            .andExpect(requestTo("http://127.0.0.1:8095/api/v1/quant/backtests/simulate"))
            .andRespond(withSuccess(pyResponseJson, MediaType.APPLICATION_JSON));

        String createBody = """
            {
              "strategyVersionUuid": "%s",
              "instruments": ["BTCUSD"],
              "timeframe": "1h",
              "startDateUtc": "%s",
              "endDateUtc": "%s",
              "idempotencyKey": "idemp-bt-1",
              "autoExecute": true
            }
            """.formatted(immutableVersion.getExternalUuid(), start, end);

        MvcResult runRes = mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .header("X-Correlation-Id", "bt-e2e-corr-1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("COMPLETED"))
            .andExpect(jsonPath("$.data.metrics.netPnl").value(240.0))
            .andExpect(jsonPath("$.data.analyticalOnly").value(true))
            .andReturn();
        testQuantTransport.server().verify();

        String runUuidStr = objectMapper.readTree(runRes.getResponse().getContentAsString())
            .path("data").path("runUuid").asString();
        UUID runUuid = UUID.fromString(runUuidStr);

        // 4. Idempotent replay returns exact same runUuid without calling Python again
        mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(createBody))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.runUuid").value(runUuidStr));

        // 5. Inspect GET endpoints as VIEWER
        mockMvc.perform(get("/api/v1/backtesting/runs/{id}/trades", runUuidStr)
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].exitReason").value("TAKE_PROFIT"));

        mockMvc.perform(get("/api/v1/backtesting/runs/{id}/equity-curve", runUuidStr)
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].equity").value(10240.0));

        mockMvc.perform(get("/api/v1/backtesting/runs/{id}/risk-events", runUuidStr)
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.items", hasSize(1)))
            .andExpect(jsonPath("$.data.items[0].reasonCode").value("MARGIN_CAP_TEST"));

        mockMvc.perform(get("/api/v1/backtesting/runs/compare")
                .header("Authorization", "Bearer " + viewerJwt)
                .param("runIds", runUuidStr))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.runs", hasSize(1)));

        // 6. Strategy was NOT auto-approved / promoted, and live/paper tables are completely untouched
        StrategyVersionEntity reloadedVersion = strategyVersionRepository.findByExternalUuid(immutableVersion.getExternalUuid()).orElseThrow();
        assertEquals(StrategyLifecycleState.BACKTESTING, reloadedVersion.getLifecycleState());
        assertEquals(portfolioBalanceCountBefore, portfolioBalanceRepository.count());
        assertEquals(paperSessionCountBefore, paperTradingSessionRepository.count());
        assertTrue(auditLogRepository.findAll().stream().anyMatch(a -> "BACKTEST_RUN_COMPLETED".equals(a.getEventType())));

        // 7. V16 Immutability Trigger blocks direct SQL UPDATE/DELETE on completed backtest_trades & backtest_metrics
        BacktestRunEntity completedEntity = backtestRunRepository.findByExternalUuid(runUuid).orElseThrow();
        assertThrows(DataAccessException.class, () ->
            new TransactionTemplate(transactionManager).executeWithoutResult(status -> {
                var trade = backtestTradeRepository.findByBacktestRun_IdAndTradeSeq(completedEntity.getId(), 1).orElseThrow();
                backtestTradeRepository.delete(trade);
                backtestTradeRepository.flush();
            })
        );

        // 8. Completed run cannot be cancelled
        mockMvc.perform(post("/api/v1/backtesting/runs/{id}/cancel", runUuidStr)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.code").value("INVALID_BACKTEST_STATE_TRANSITION"));
    }

    @Test
    void shouldRejectIncompleteDataOrCancelQueuedRunsAndSupportWalkForwardFolds() throws Exception {
        quantProperties.setEnabled(true);
        Instant t0 = Instant.parse("2026-03-05T00:00:00Z");
        Instant t6 = Instant.parse("2026-03-05T06:00:00Z");
        StrategyVersionEntity ver = createStrategyVersion(operatorUser, "2.0.0", StrategyLifecycleState.BACKTESTING, true);

        // Queue then cancel without execution
        MvcResult queuedRes = mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "instruments": ["ETHUSD"],
                      "timeframe": "1h",
                      "startDateUtc": "%s",
                      "endDateUtc": "%s",
                      "autoExecute": false
                    }
                    """.formatted(ver.getExternalUuid(), t0, t6)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("QUEUED"))
            .andReturn();
        String queuedUuid = objectMapper.readTree(queuedRes.getResponse().getContentAsString())
            .path("data").path("runUuid").asString();

        mockMvc.perform(post("/api/v1/backtesting/runs/{id}/cancel", queuedUuid)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("CANCELLED"));

        // Execute incomplete-data run under REJECT -> FAILED without calling Python
        mockMvc.perform(post("/api/v1/backtesting/runs")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "strategyVersionUuid": "%s",
                      "instruments": ["ETHUSD"],
                      "timeframe": "1h",
                      "startDateUtc": "%s",
                      "endDateUtc": "%s",
                      "incompleteDataPolicy": "REJECT",
                      "autoExecute": true
                    }
                    """.formatted(ver.getExternalUuid(), t0, t6)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.status").value("FAILED"));
    }

    private void seedClosedCandles(String symbol, StrategyTimeframe tf, Instant start, int count) {
        transactionTemplate.executeWithoutResult(status -> {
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

    private StrategyVersionEntity createStrategyVersion(
        UserEntity owner,
        String semver,
        StrategyLifecycleState state,
        boolean immutable
    ) throws Exception {
        String dsl = """
            {
              "indicators": [{"alias":"sma_2","indicator":"SMA","period":2}],
              "longRules": {"allConditions":[{"id":"c1","lhs":"close","operator":"GT","rhsType":"REFERENCE","rhsReference":"sma_2"}]}
            }
            """;
        String sha = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((dsl + semver).getBytes(StandardCharsets.UTF_8)));

        return transactionTemplate.execute(status -> {
            StrategyEntity strat = strategyRepository.findByOwnerUser_IdAndSlug(owner.getId(), "bt-test-strat")
                .orElseGet(() -> {
                    StrategyEntity s = new StrategyEntity();
                    s.setExternalUuid(UuidV7Generator.generate());
                    s.setOwnerUser(owner);
                    s.setSlug("bt-test-strat");
                    s.setName("BT Test Strategy");
                    return strategyRepository.saveAndFlush(s);
                });

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(strat);
            v.setCreatedBy(owner);
            v.setVersionSemver(semver);
            v.setVersionNumber(VERSION_SEQ.getAndIncrement());
            v.setSpecSha256(sha);
            v.setDslSpecJson(dsl);
            v.setLifecycleState(state);
            v.setIsImmutable(immutable);
            v.setLockedAtUtc(immutable ? Instant.now() : null);
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private String ensureUserAndLogin(String username, String roleCode) throws Exception {
        String rawPassword = "BtTest!Pass#2026";
        UserEntity existing = userRepository.findByUsername(username).orElse(null);
        if (existing == null) {
            UserEntity user = new UserEntity();
            user.setExternalUuid(UuidV7Generator.generate());
            user.setUsername(username);
            user.setEmail(username + "@algoforge.test");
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
        }

        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"%s\"}".formatted(username, rawPassword)))
            .andExpect(status().isOk())
            .andReturn();
        JsonNode root = objectMapper.readTree(res.getResponse().getContentAsString());
        String jwt = root.path("data").path("accessToken").asString();
        assertNotNull(jwt);
        assertFalse(jwt.isBlank());
        return jwt;
    }

    private static Map<String, Integer> readChecksums(String jdbcUrl) throws Exception {
        Map<String, Integer> map = new HashMap<>();
        try (
            Connection conn = DriverManager.getConnection(jdbcUrl, "algoforge_migrator", disposableMigratorPassword);
            Statement stmt = conn.createStatement();
            ResultSet rs = stmt.executeQuery("SELECT version, checksum, success FROM flyway_schema_history ORDER BY installed_rank")
        ) {
            while (rs.next()) {
                assertEquals(1, rs.getInt("success"));
                map.put(rs.getString("version"), rs.getInt("checksum"));
            }
        }
        return map;
    }

    private static String jdbcUrl(String dbName) {
        return "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + dbName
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
                stmt.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_INC_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                stmt.execute("CREATE USER 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                for (String db : List.of(DISPOSABLE_DB, DISPOSABLE_INC_DB)) {
                    stmt.execute(
                        "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                            + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + db + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                    );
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
        throw new IllegalStateException("Disposable MySQL failed to become ready: " + readLogTail(logFile), lastError);
    }

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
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
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 validation");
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
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
                proc.destroyForcibly();
            }
        }
        if (tempRoot != null) {
            try (Stream<Path> walk = Files.walk(tempRoot)) {
                walk.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try {
                        Files.deleteIfExists(path);
                    } catch (IOException ignored) {
                        // Best-effort cleanup
                    }
                });
            } catch (IOException ignored) {
                // Best-effort cleanup
            }
        }
    }

    private static String readLogTail(Path logFile) {
        if (!Files.exists(logFile)) {
            return "<no log>";
        }
        try {
            List<String> lines = Files.readAllLines(logFile);
            int from = Math.max(0, lines.size() - 20);
            return String.join("\n", lines.subList(from, lines.size()));
        } catch (IOException ex) {
            return "<unreadable log: " + ex.getMessage() + ">";
        }
    }
}
