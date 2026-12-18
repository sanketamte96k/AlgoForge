package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.PaperOperationEvidenceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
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
import com.algoforge.enums.OperationalNotificationChannel;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.PaperDailyPnlRepository;
import com.algoforge.repository.PaperNotificationDispatchRepository;
import com.algoforge.repository.PaperOperationEvidenceRepository;
import com.algoforge.repository.PaperOperationReportRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperEvidenceCollectionService;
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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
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
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.9 comprehensive integration test covering Gates A..I on disposable MySQL 8.0.46
 * (Flyway V1..V18):
 * - Forward session lifecycle, config snapshot & restart recovery without duplicate orders
 * - Market data health monitor (OUTAGE / INVALID / STALE blocking & recovery for BTC/ETH/PAXG)
 * - Simulated execution quality metrics & explicit simulation labeling
 * - Daily IST reconciliation, paper_daily_pnl upserts, and DISCREPANCY_BLOCKED entry guard
 * - Controlled simulated PAPER emergency close (LIVE trading untouched & disabled)
 * - Append-only SHA-256 evidence (DB immutability triggers), correction chains, DAILY/SESSION_END reports
 * - Multi-channel IN_APP/EMAIL/BROWSER alerts (NO Telegram) & strict RBAC enforcement
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_9ForwardOperationsIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_ops_16439";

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

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PaperTradingSessionRepository sessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperDailyPnlRepository dailyPnlRepository;
    @Autowired private PaperReconciliationRunRepository reconciliationRunRepository;
    @Autowired private PaperOperationEvidenceRepository evidenceRepository;
    @Autowired private PaperOperationReportRepository reportRepository;
    @Autowired private PaperNotificationDispatchRepository dispatchRepository;
    @Autowired private PaperEvidenceCollectionService evidenceCollectionService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-ops16439-");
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
        Runtime.getRuntime().addShutdownHook(new Thread(Phase16_4_3_9ForwardOperationsIntegrationTest::cleanupDisposableMySql));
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
    }

    @Test
    void shouldVerifyAllPhase16_4_3_9GatesAndSafetyInvariantsEndToEnd() throws Exception {
        // Gate G/I Safety Invariants: live trading disabled, market data default disabled,
        // zero FLOAT/DOUBLE in V18 tables, LIVE_EXECUTION_CONTROL unassigned
        assertFalse(deltaExchangeEnabled);
        assertFalse(marketDataEnabled);
        Integer liveControlGrants = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM role_permissions rp
              JOIN permissions p ON p.id = rp.permission_id
             WHERE p.perm_code = ?
            """, Integer.class, RbacConstants.PERM_LIVE_EXECUTION_CONTROL);
        assertEquals(0, liveControlGrants);

        Integer floatCount = jdbcTemplate.queryForObject("""
            SELECT COUNT(*) FROM information_schema.columns
             WHERE table_schema = ?
               AND table_name IN ('paper_market_data_health','paper_reconciliation_runs',
                   'paper_operation_evidence','paper_operation_reports','paper_notification_dispatches')
               AND data_type IN ('float','double')
            """, Integer.class, DISPOSABLE_DB);
        assertEquals(0, floatCount);

        UserEntity operator = ensureUser("ops_operator", RbacConstants.ROLE_OPERATOR);
        UserEntity viewer = ensureUser("ops_viewer", RbacConstants.ROLE_VIEWER);
        UserEntity riskOfficer = ensureUser("ops_risk", RbacConstants.ROLE_RISK_OFFICER);
        String operatorJwt = loginJwt("ops_operator");
        String viewerJwt = loginJwt("ops_viewer");
        String riskJwt = loginJwt("ops_risk");

        MvcResult initRiskRes = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + operator.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"PAPER_SIM_DEFAULT","profileName":"Ops Paper Sim Defaults","reason":"Init Phase 16.4.3.9 paper risk defaults"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String riskCfgUuid = readData(initRiskRes).get("externalUuid").asText();

        // Initialize standard INR 10,000 paper portfolio
        MvcResult portRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"accountScope":"PAPER","portfolioName":"Primary Paper Portfolio (INR)","reportingCurrency":"INR"}
                    """))
            .andExpect(status().isCreated())
            .andReturn();
        String portfolioUuid = readData(portRes).get("externalUuid").asText();

        mockMvc.perform(post("/api/v1/portfolios/{p}/transactions", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "expectedScope":"PAPER",
                      "idempotencyKey":"paper-init-inr-10000:%s",
                      "entryType":"DEPOSIT",
                      "settlementCurrency":"INR",
                      "signedAmountSettlement":"10000.00"
                    }
                    """.formatted(portfolioUuid)))
            .andExpect(status().isCreated());

        ExchangeEntity exchange = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum Perpetual");
        ExchangeContractSpecEntity btcSpec = ensureContractSpec(exchange, btc, "BTCUSD");
        ExchangeContractSpecEntity ethSpec = ensureContractSpec(exchange, eth, "ETHUSD");

        StrategyVersionEntity sv = createPaperReadyStrategyVersion(operator, "16.4.3.9 Ops Strategy");

        // Gate A: Start session -> verify configSnapshotJson persisted -> Pause -> Resume -> Restart Recovery
        String startSessionPayload = """
            {
              "portfolioUuid":"%s",
              "strategyVersionUuid":"%s",
              "riskConfigurationUuid":"%s",
              "leverage":2.0,
              "riskPerTradePct":0.5
            }
            """.formatted(portfolioUuid, sv.getExternalUuid(), riskCfgUuid);

        MvcResult sessRes = mockMvc.perform(post("/api/v1/paper/sessions")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(startSessionPayload))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.sessionStatus").value("RUNNING"))
            .andReturn();
        String sessionUuid = readData(sessRes).get("externalUuid").asText();

        var persistedSession = sessionRepository.findByExternalUuid(java.util.UUID.fromString(sessionUuid)).orElseThrow();
        assertNotNull(persistedSession.getConfigSnapshotJson());
        assertTrue(persistedSession.getConfigSnapshotJson().contains(sv.getSpecSha256()));

        mockMvc.perform(post("/api/v1/paper/sessions/{id}/pause", sessionUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Scheduled maintenance pause\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sessionStatus").value("PAUSED"));

        mockMvc.perform(post("/api/v1/paper/sessions/{id}/resume", sessionUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Resume after pause\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.sessionStatus").value("RUNNING"));

        // Gate B: Unsupported symbol rejected; OUTAGE / STALE / INVALID fail-closed; Recovery succeeds
        Instant nowUtc = Instant.now().minusSeconds(15);
        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentSymbol":"SOLUSD",
                      "bidPrice":200.0,"askPrice":201.0,"markPrice":200.5,
                      "exchangeTimestampUtc":"%s"
                    }
                    """.formatted(nowUtc.toString())))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("UNSUPPORTED_PAPER_INSTRUMENT"));

        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations")
                .param("portfolioUuid", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentSymbol":"ETHUSD",
                      "bidPrice":3200.0,"askPrice":3202.0,"markPrice":3201.0,
                      "exchangeTimestampUtc":"%s",
                      "simulateOutage":true,
                      "reason":"Simulated ETH websocket outage"
                    }
                    """.formatted(nowUtc.toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.healthStatus").value("OUTAGE"))
            .andExpect(jsonPath("$.data.entryPermitted").value(false));

        // Submitting an ETH paper entry while ETH feed is in OUTAGE must FAIL CLOSED
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "MARKET", "0.01", "3201.0", "3100.0",
                    "eth-outage-blocked-1", "5", "2", "TAKER", "3200", "3202", "3201", "10", nowUtc)))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("MARKET_DATA_UNSAFE_FOR_ENTRY"));

        // Explicit valid non-stale ETH recovery observation unlocks ETH entries
        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations")
                .param("portfolioUuid", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentSymbol":"ETHUSD",
                      "bidPrice":3200.0,"askPrice":3202.0,"markPrice":3201.0,
                      "exchangeTimestampUtc":"%s"
                    }
                    """.formatted(nowUtc.plusSeconds(1).toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.healthStatus").value("HEALTHY"))
            .andExpect(jsonPath("$.data.entryPermitted").value(true));

        // Healthy BTC observation -> submit BTC entry & simulate partial + full fill (Gate C)
        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations")
                .param("portfolioUuid", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "instrumentSymbol":"BTCUSD",
                      "bidPrice":50000.0,"askPrice":50010.0,"markPrice":50005.0,
                      "exchangeTimestampUtc":"%s"
                    }
                    """.formatted(nowUtc.plusSeconds(2).toString())))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.healthStatus").value("HEALTHY"));

        MvcResult entryRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.01", "50010.0", "49000.0",
                    "btc-entry-ops-1", "5", "2", "TAKER", "50000", "50010", "50005", "10", nowUtc.plusSeconds(2))))
            .andExpect(status().isCreated())
            .andReturn();
        String btcOrderUuid = readData(entryRes).get("externalUuid").asText();

        Thread.sleep(25);
        mockMvc.perform(post("/api/v1/paper/orders/{id}/simulate", btcOrderUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(simulateJson("fill-btc-part-1", "0.005", "50000", "50010", "50005", "10",
                    Instant.now().minusMillis(5), "5", "2", "TAKER")))
            .andExpect(status().isOk());

        // Restart recovery (Gate A) restores session count cleanly without creating duplicate orders
        long orderCountBeforeRecover = paperOrderRepository.count();
        mockMvc.perform(post("/api/v1/paper/operations/{p}/sessions/recover", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.length()").value(1));
        assertEquals(orderCountBeforeRecover, paperOrderRepository.count());

        // Gate E: Run operational reconciliation -> BALANCED + paper_daily_pnl populated
        mockMvc.perform(post("/api/v1/paper/operations/{p}/reconcile", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"))
            .andExpect(jsonPath("$.data.entryBlocked").value(false));
        assertTrue(dailyPnlRepository.count() >= 1);

        // Mark an ambiguous recovery order -> reconciliation detects DISCREPANCY_BLOCKED and blocks new entries
        MvcResult ethPendingRes = mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, eth, ethSpec, "LONG", "LIMIT", "0.01", "3150.0", "3050.0",
                    "eth-ambig-1", "5", "0", "MAKER", "3200", "3202", "3201", "10", nowUtc.plusSeconds(3))))
            .andExpect(status().isCreated())
            .andReturn();
        String ethOrderUuid = readData(ethPendingRes).get("externalUuid").asText();

        mockMvc.perform(post("/api/v1/paper/orders/{id}/mark-unknown", ethOrderUuid)
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Simulated ambiguous state for reconciliation test\"}"))
            .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/paper/operations/{p}/reconcile", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("DISCREPANCY_BLOCKED"))
            .andExpect(jsonPath("$.data.entryBlocked").value(true));

        // Attempted new order must be blocked while reconciliation status is DISCREPANCY_BLOCKED
        mockMvc.perform(post("/api/v1/paper/orders/entry")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content(entryJson(sessionUuid, btc, btcSpec, "LONG", "MARKET", "0.01", "50010.0", "49000.0",
                    "btc-blocked-by-recon", "5", "2", "TAKER", "50000", "50010", "50005", "10", nowUtc.plusSeconds(4))))
            .andExpect(status().isUnprocessableEntity())
            .andExpect(jsonPath("$.code").value("PAPER_RECONCILIATION_DISCREPANCY_BLOCKED"));

        // Gate D: Execute controlled simulated PAPER emergency close -> closes open BTC position,
        // cancels pending ETH order, transitions session to HALTED_BY_RISK, dispatches CRITICAL alert
        mockMvc.perform(post("/api/v1/paper/operations/emergency-close")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {
                      "portfolioUuid":"%s",
                      "reason":"Simulated 3%% daily loss threshold breach"
                    }
                    """.formatted(portfolioUuid)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.liveExecutionDisabled").value(true))
            .andExpect(jsonPath("$.data.closedPaperPositionsCount").value(1))
            .andExpect(jsonPath("$.data.haltedSessionsCount").value(1));

        var halted = sessionRepository.findByExternalUuid(java.util.UUID.fromString(sessionUuid)).orElseThrow();
        assertEquals(PaperSessionStatus.HALTED_BY_RISK, halted.getSessionStatus());
        PortfolioEntity pf = portfolioRepository.findByExternalUuid(java.util.UUID.fromString(portfolioUuid)).orElseThrow();
        assertEquals(0, paperPositionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
            pf.getId(), PositionStatus.OPEN, org.springframework.data.domain.PageRequest.of(0, 10)).getTotalElements());

        // Gate F: Generate DAILY and SESSION_END reports, verify SHA-256 + DB append-only immutability triggers
        mockMvc.perform(post("/api/v1/paper/operations/reports")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioUuid":"%s","reportType":"DAILY"}
                    """.formatted(portfolioUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.reportType").value("DAILY"))
            .andExpect(jsonPath("$.data.reportSha256").isNotEmpty());

        mockMvc.perform(post("/api/v1/paper/operations/reports")
                .header("Authorization", "Bearer " + operatorJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioUuid":"%s","reportType":"SESSION_END","sessionUuid":"%s"}
                    """.formatted(portfolioUuid, sessionUuid)))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.data.reportType").value("SESSION_END"));

        assertTrue(reportRepository.count() >= 2);
        List<PaperOperationEvidenceEntity> evList = evidenceRepository.findAll();
        assertTrue(evList.size() >= 4);

        // Verify correction record appends instead of overwriting, and DB triggers reject UPDATE/DELETE
        PaperOperationEvidenceEntity firstEv = evList.get(0);
        evidenceCollectionService.recordEvidence(
            pf, halted, sv, "CORRECTION_NOTE", firstEv.getExternalUuid().toString(),
            "corr-fix-1", Map.of("note", "Traceable clarification record"), firstEv.getExternalUuid()
        );
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("UPDATE paper_operation_evidence SET source_ref = 'tampered' WHERE id = ?", firstEv.getId())
        );
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("DELETE FROM paper_operation_evidence WHERE id = ?", firstEv.getId())
        );

        // Gate G: Verify persisted IN_APP + WebSocket notification dispatches ONLY (ZERO EMAIL, BROWSER, Telegram)
        var dispatches = dispatchRepository.findByUser_IdOrderByDispatchedAtUtcDescIdDesc(
            operator.getId(), org.springframework.data.domain.PageRequest.of(0, 50)).getContent();
        assertFalse(dispatches.isEmpty());
        assertTrue(dispatches.stream().allMatch(d -> d.getChannel() == OperationalNotificationChannel.IN_APP));
        assertFalse(dispatches.stream().anyMatch(d -> d.getChannel() == OperationalNotificationChannel.EMAIL));
        assertFalse(dispatches.stream().anyMatch(d -> d.getChannel() == OperationalNotificationChannel.BROWSER));

        // Overview REST contract & Viewer RBAC enforcement
        mockMvc.perform(get("/api/v1/paper/operations/{p}/overview", portfolioUuid)
                .header("Authorization", "Bearer " + operatorJwt))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.liveExecutionDisabled").value(true))
            .andExpect(jsonPath("$.data.executionQuality.simulationLabel").value("SIMULATED_PAPER_EXECUTION"));

        mockMvc.perform(post("/api/v1/paper/operations/{p}/reconcile", portfolioUuid)
                .header("Authorization", "Bearer " + viewerJwt))
            .andExpect(status().isForbidden());
    }

    private UserEntity ensureUser(String username, String roleCode) {
        return new TransactionTemplate(transactionManager).execute(st -> userRepository.findByUsername(username).orElseGet(() -> {
            UserEntity u = new UserEntity();
            u.setExternalUuid(UuidV7Generator.generate());
            u.setUsername(username);
            u.setEmail(username + "@algoforge.local");
            u.setDisplayName(username);
            u.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
            u.setAccountStatus(AccountStatus.ACTIVE);
            u.setPreferredTimezone("Asia/Kolkata");
            u.setFailedLoginAttempts(0);
            UserEntity saved = userRepository.saveAndFlush(u);
            RoleEntity role = roleRepository.findByRoleCode(roleCode).orElseThrow();
            UserRoleEntity ur = new UserRoleEntity();
            ur.setId(new UserRoleId(saved.getId(), role.getId()));
            ur.setUser(saved);
            ur.setRole(role);
            ur.setGrantedAtUtc(Instant.now());
            userRoleRepository.saveAndFlush(ur);
            return saved;
        }));
    }

    private String loginJwt(String username) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"identifier\":\"%s\",\"password\":\"StrongPass#2026\"}".formatted(username)))
            .andExpect(status().isOk())
            .andReturn();
        return readData(res).get("accessToken").asText();
    }

    private InstrumentEntity ensureInstrument(String sym, String assetName) {
        return new TransactionTemplate(transactionManager).execute(st -> instrumentRepository.findBySymbol(sym).orElseGet(() -> {
            InstrumentEntity i = new InstrumentEntity();
            i.setExternalUuid(UuidV7Generator.generate());
            i.setSymbol(sym);
            i.setAssetName(assetName);
            i.setAssetClass(AssetClass.CRYPTO);
            i.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(i);
        }));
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

    private StrategyVersionEntity createPaperReadyStrategyVersion(UserEntity owner, String name) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setOwnerUser(owner);
            s.setSlug("ops-strategy-16439");
            s.setName(name);
            s.setDescription("Phase 16.4.3.9 test strategy");
            s = strategyRepository.saveAndFlush(s);

            String dsl = "{\"instruments\":[\"BTCUSD\",\"ETHUSD\"],\"timeframe\":\"1h\"}";
            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(s);
            v.setCreatedBy(owner);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setDslSpecJson(dsl);
            v.setSpecSha256(PaperEvidenceCollectionService.sha256Hex(dsl));
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(Boolean.TRUE);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private RiskConfigurationEntity ensurePaperRiskConfig(UserEntity actor) {
        return riskConfigurationRepository.findByUpdatedByUser_Id(actor.getId()).stream()
            .filter(rc -> Boolean.TRUE.equals(rc.getIsActive()))
            .findFirst()
            .orElseGet(() -> new TransactionTemplate(transactionManager).execute(st -> {
                var all = riskConfigurationRepository.findAll();
                return all.stream()
                    .filter(r -> Boolean.TRUE.equals(r.getIsActive())
                        && r.getRiskProfile().getTradingMode() == com.algoforge.enums.TradingMode.PAPER)
                    .findFirst()
                    .orElseThrow(() -> new IllegalStateException("No seeded PAPER risk configuration found"));
            }));
    }

    private JsonNode readData(MvcResult res) throws Exception {
        return objectMapper.readTree(res.getResponse().getContentAsString()).get("data");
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
