package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PaperOperationReportEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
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
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OperationalNotificationChannel;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PaperReportType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperEmergencyCloseExecutionRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.PaperNotificationDispatchRepository;
import com.algoforge.repository.PaperOperationReportRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioRiskWatermarkRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperOperationalNotificationService;
import com.algoforge.service.execution.paper.PaperOperationalReconciliationService;
import com.algoforge.service.execution.paper.PaperOperationalRiskService;
import com.algoforge.service.execution.paper.PaperOperationsOrchestrationService;
import com.algoforge.service.execution.paper.PaperTradingMetricsService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.GeneratePaperReportRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperEmergencyCloseResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationOutboxDispatcher;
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
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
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
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.PageRequest;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.10 comprehensive integration verification across Priorities A..F and H
 * on an isolated disposable MySQL 8.0.46 (Flyway V1..V19) instance.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class Phase16_4_3_10HardeningIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_hardening_164310";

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
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository balanceRepository;
    @Autowired private PaperTradingSessionRepository sessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperOrderFillRepository fillRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperPortfolioSnapshotRepository snapshotRepository;
    @Autowired private PaperPortfolioRiskWatermarkRepository watermarkRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private PaperEmergencyCloseExecutionRepository emergencyCloseExecutionRepository;
    @Autowired private PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private PaperOperationReportRepository reportRepository;
    @Autowired private PaperNotificationDispatchRepository dispatchRepository;
    @Autowired private PaperReconciliationRunRepository reconRunRepository;
    @Autowired private OutboxEventRepository outboxRepository;

    @Autowired private PaperTradingService paperTradingService;
    @Autowired private PaperTradingMetricsService metricsService;
    @Autowired private PaperMarketDataHealthService marketDataHealthService;
    @Autowired private PaperOperationalRiskService riskService;
    @Autowired private PaperOperationalReconciliationService reconciliationService;
    @Autowired private PaperOperationsOrchestrationService orchestrationService;
    @Autowired private PaperOperationalNotificationService notificationService;
    @Autowired private NotificationOutboxDispatcher outboxDispatcher;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-164310-");
        Path dataDir = tempRoot.resolve("mysql-data");
        Path logFile = tempRoot.resolve("mysqld-error.log");
        Files.createDirectories(dataDir);
        ephemeralPort = allocateEphemeralPort();
        Path mysqldExe = Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");

        Process initProc = new ProcessBuilder(
            mysqldExe.toString(),
            "--initialize-insecure",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath()
        ).redirectErrorStream(true).start();
        if (!initProc.waitFor(90, TimeUnit.SECONDS) || initProc.exitValue() != 0) {
            throw new IllegalStateException("mysqld --initialize-insecure failed.");
        }

        mysqldProcess = new ProcessBuilder(
            mysqldExe.toString(),
            "--no-defaults",
            "--basedir=" + mysqldExe.getParent().getParent(),
            "--port=" + ephemeralPort,
            "--bind-address=127.0.0.1",
            "--datadir=" + dataDir.toAbsolutePath(),
            "--log-error=" + logFile.toAbsolutePath(),
            "--log-bin-trust-function-creators=1",
            "--mysqlx=0",
            "--console"
        ).redirectErrorStream(true).start();
        waitUntilReadyAndProvision(ephemeralPort);
    }

    @AfterAll
    static void tearDownDisposableMySql() {
        try {
            cleanupDisposableMySql();
        } finally {
            SecurityContextHolder.clearContext();
            if (previousDefaultTimeZone != null) {
                TimeZone.setDefault(previousDefaultTimeZone);
            }
        }
    }

    @DynamicPropertySource
    static void registerProps(DynamicPropertyRegistry registry) {
        String url = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "algoforge_runtime");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.security.bcrypt-strength", () -> "10");
        registry.add("algoforge.security.jwt.signing-secret", () -> ephemeralJwtSecret);
        registry.add("algoforge.security.jwt.access-token-ttl-seconds", () -> "300");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
        registry.add("algoforge.notification.dispatcher.enabled", () -> "false");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    void shouldEnforceIdorNotificationsEmergencyCloseMarketDataReconciliationImmutabilityAndWatermarks() throws Exception {
        UserEntity userA = ensureUser("h10_user_a", RbacConstants.ROLE_OPERATOR);
        UserEntity userB = ensureUser("h10_user_b", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("h10_risk_officer", RbacConstants.ROLE_RISK_OFFICER);
        UserEntity viewer = ensureUser("h10_viewer", RbacConstants.ROLE_VIEWER);

        String jwtA = loginJwt("h10_user_a");
        String jwtB = loginJwt("h10_user_b");
        String riskJwt = loginJwt("h10_risk_officer");
        String viewerJwt = loginJwt("h10_viewer");

        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin Perpetual");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum Perpetual");
        InstrumentEntity usdtAlias = ensureInstrument("BTCUSDT", "Legacy Invalid Alias");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity btcSpec = ensureContractSpec(delta, btc, "BTCUSD");
        ensureContractSpec(delta, eth, "ETHUSD");

        String portAUuid = createAndSeedPaperPortfolio(jwtA, "User A Paper", new BigDecimal("10000.00000000"));
        String portBUuid = createAndSeedPaperPortfolio(jwtB, "User B Paper", new BigDecimal("10000.00000000"));
        PortfolioEntity portA = portfolioRepository.findByExternalUuid(UUID.fromString(portAUuid)).orElseThrow();
        PortfolioEntity portB = portfolioRepository.findByExternalUuid(UUID.fromString(portBUuid)).orElseThrow();

        RiskConfigurationEntity riskCfgA = ensureRiskConfig(userA, riskJwt, "H10_RISK_A");
        StrategyVersionEntity svA = ensurePaperStrategy(userA, "h10-strat-a");
        PaperTradingSessionEntity sessA = createSession(userA, portA, svA, riskCfgA);

        RiskConfigurationEntity riskCfgB = ensureRiskConfig(userB, riskJwt, "H10_RISK_B");
        StrategyVersionEntity svB = ensurePaperStrategy(userB, "h10-strat-b");
        createSession(userB, portB, svB, riskCfgB);

        // =========================================================================
        // PRIORITY A: Cross-user IDOR blocking across controller & service boundaries
        // =========================================================================
        mockMvc.perform(post("/api/v1/paper/operations/{p}/reconcile", portAUuid)
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.data.status").value("BALANCED"));

        // User A cannot reconcile User B's portfolio via REST
        mockMvc.perform(post("/api/v1/paper/operations/{p}/reconcile", portBUuid)
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isForbidden());

        // Direct service call with canAuditRead=false rejected
        authenticateUser(userA, List.of("PAPER_TRADE_EXECUTE", "PAPER_READ", "PORTFOLIO_READ"));
        assertThrows(UnauthorizedOperationException.class, () ->
            reconciliationService.runOperationalReconciliation(
                portB.getExternalUuid(), LocalDate.now(), "INR", userA.getId(), false, "127.0.0.1", "idor-svc-1"
            )
        );
        // Even spoofing canAuditRead=true under User A's security context fails because User A lacks AUDIT_READ
        assertThrows(UnauthorizedOperationException.class, () ->
            reconciliationService.runOperationalReconciliation(
                portB.getExternalUuid(), LocalDate.now(), "INR", userA.getId(), true, "127.0.0.1", "idor-spoof-1"
            )
        );
        // Report generation spoofing rejected
        assertThrows(UnauthorizedOperationException.class, () ->
            orchestrationService.generateOperationalReport(
                new GeneratePaperReportRequest(portBUuid, PaperReportType.DAILY, null, null),
                userA.getId(), true, "127.0.0.1", "idor-rep-spoof"
            )
        );
        SecurityContextHolder.clearContext();

        // User A cannot post market observations for User B's portfolio or random unknown portfolio UUID
        String validObsJson = """
            {"instrumentSymbol":"BTCUSD","bidPrice":50000,"askPrice":50010,"markPrice":50005,
             "exchangeTimestampUtc":"%s"}
            """.formatted(Instant.now().minusSeconds(1).toString());
        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations?portfolioUuid=" + portBUuid)
                .header("Authorization", "Bearer " + jwtA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validObsJson))
            .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/paper/operations/market-data/observations?portfolioUuid=" + UUID.randomUUID())
                .header("Authorization", "Bearer " + jwtA)
                .contentType(MediaType.APPLICATION_JSON)
                .content(validObsJson))
            .andExpect(status().isNotFound());

        authenticateUser(userA, List.of("PAPER_TRADE_EXECUTE"));
        assertThrows(UnauthorizedOperationException.class, () ->
            marketDataHealthService.recordObservation(
                new RecordMarketObservationRequest(
                    "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                    Instant.now().minusSeconds(1), null, false, null
                ),
                portB,
                userA.getId(),
                "idor-obs-svc"
            )
        );
        SecurityContextHolder.clearContext();

        // User A cannot read User B's reports or evidence, and Viewer lacks mutate perms
        mockMvc.perform(get("/api/v1/paper/operations/{p}/reports", portBUuid)
                .header("Authorization", "Bearer " + jwtA))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/paper/operations/reports")
                .header("Authorization", "Bearer " + jwtA)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioUuid":"%s","reportType":"DAILY"}
                    """.formatted(portBUuid)))
            .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/v1/paper/operations/reports")
                .header("Authorization", "Bearer " + viewerJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"portfolioUuid":"%s","reportType":"DAILY"}
                    """.formatted(portAUuid)))
            .andExpect(status().isForbidden());

        // =========================================================================
        // PRIORITY D: Allowlist + Fail-Closed UNKNOWN / missing / STALE / BTCUSDT
        // =========================================================================
        // Missing health row fails closed
        authenticateUser(userA, List.of("PAPER_TRADE_EXECUTE"));
        assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                new SubmitPaperEntryRequest(
                    sessA.getExternalUuid().toString(),
                    btc.getExternalUuid().toString(),
                    btcSpec.getExternalUuid().toString(),
                    TradeSide.LONG,
                    OrderType.MARKET,
                    new BigDecimal("0.010000000000"),
                    new BigDecimal("50005.00000000"),
                    new BigDecimal("49500.00000000"),
                    "md-fail-missing",
                    new SimulatedMarketObservationInput(
                        new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                        new BigDecimal("5"), Instant.now().minusSeconds(1)
                    ),
                    new SimulationCostAssumptionsInput(new BigDecimal("5"), BigDecimal.ZERO, FeeRole.TAKER),
                    "H10_RISK_A"
                ),
                userA.getId(),
                SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
                "127.0.0.1",
                "corr-missing-md"
            )
        );
        // Reject BTCUSDT
        assertThrows(BusinessRuleViolationException.class, () ->
            marketDataHealthService.recordObservation(
                new RecordMarketObservationRequest(
                    "BTCUSDT", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                    Instant.now().minusSeconds(1), null, false, null
                ),
                portA,
                userA.getId(),
                "md-reject-usdt"
            )
        );
        assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                new SubmitPaperEntryRequest(
                    sessA.getExternalUuid().toString(),
                    usdtAlias.getExternalUuid().toString(),
                    btcSpec.getExternalUuid().toString(),
                    TradeSide.LONG, OrderType.MARKET, new BigDecimal("0.01"),
                    new BigDecimal("50005"), new BigDecimal("49500"), "md-reject-usdt-entry",
                    new SimulatedMarketObservationInput(
                        new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                        new BigDecimal("5"), Instant.now().minusSeconds(1)
                    ),
                    new SimulationCostAssumptionsInput(new BigDecimal("5"), BigDecimal.ZERO, FeeRole.TAKER),
                    "H10_RISK_A"
                ),
                userA.getId(),
                SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
                "127.0.0.1",
                "corr-usdt-entry"
            )
        );
        // Explicit UNKNOWN health row fails closed
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperMarketDataHealthEntity unknownHealth = new PaperMarketDataHealthEntity();
            unknownHealth.setExternalUuid(UuidV7Generator.generate());
            unknownHealth.setInstrument(btc);
            unknownHealth.setInstrumentSymbol("BTC");
            unknownHealth.setHealthStatus(PaperFeedHealthStatus.UNKNOWN);
            marketDataHealthRepository.saveAndFlush(unknownHealth);
        });
        assertThrows(BusinessRuleViolationException.class, () ->
            marketDataHealthService.assertHealthyForEntry(btc)
        );
        // Recover cleanly to HEALTHY for BTC and ETH
        marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                Instant.now().minusSeconds(1), null, false, null
            ),
            portA, userA.getId(), "md-btc-ok"
        );
        marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "ETHUSD", new BigDecimal("2499"), new BigDecimal("2501"), new BigDecimal("2500"),
                Instant.now().minusSeconds(1), null, false, null
            ),
            portA, userA.getId(), "md-eth-ok"
        );
        marketDataHealthService.assertHealthyForEntry(btc);
        SecurityContextHolder.clearContext();

        // =========================================================================
        // PRIORITY B: Notification policy (IN_APP + NOTIFICATION_DISPATCH outbox ONLY)
        // =========================================================================
        notificationService.emitOperationalAlert(
            userA.getId(),
            "PAPER_EMERGENCY_CLOSE",
            OperationalAlertSeverity.CRITICAL,
            "H10_TEST",
            "Policy Test Alert",
            "Testing persisted IN_APP and WebSocket NOTIFICATION_DISPATCH policy only.",
            Map.of("k", "v"),
            "h10-notif-policy-1",
            "corr-notif-1",
            null,
            null,
            null
        );
        var dispatches = dispatchRepository.findByUser_IdOrderByDispatchedAtUtcDescIdDesc(
            userA.getId(), PageRequest.of(0, 50)).getContent();
        assertFalse(dispatches.isEmpty());
        assertTrue(dispatches.stream().allMatch(d -> d.getChannel() == OperationalNotificationChannel.IN_APP));
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("""
                INSERT INTO paper_notification_dispatches
                (external_uuid, notification_id, user_id, channel, severity, dispatch_status, idempotency_key, correlation_id, dispatched_at_utc)
                VALUES (UUID_TO_BIN(UUID()), ?, ?, 'EMAIL', 'CRITICAL', 'DELIVERED', 'fake-email-row', 'corr-fake', NOW(6))
                """,
                dispatches.get(0).getNotification().getId(),
                userA.getId()
            )
        );
        // Verify domain outbox types remain untouched by notification dispatcher
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            OutboxEventEntity riskRes = new OutboxEventEntity();
            riskRes.setAggregateType("RISK_RESERVATION");
            riskRes.setAggregateId(portA.getId());
            riskRes.setEventType("RISK_RESERVED");
            riskRes.setIdempotencyKey("risk-res:" + portA.getId() + ":domain-isolated-1");
            riskRes.setCorrelationId("corr-domain-iso");
            riskRes.setPayloadJson("{}");
            riskRes.setPublishStatus(OutboxPublishStatus.PENDING);
            outboxRepository.saveAndFlush(riskRes);
        });
        outboxDispatcher.dispatchPendingBatch();
        OutboxEventEntity untouchedDomain = outboxRepository.findByIdempotencyKey(
            "risk-res:" + portA.getId() + ":domain-isolated-1"
        ).orElseThrow();
        assertEquals(OutboxPublishStatus.PENDING, untouchedDomain.getPublishStatus());
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            outboxRepository.delete(untouchedDomain);
        });

        // =========================================================================
        // PRIORITY C: >100 pending orders + reservations + >100 open positions + partial retry + lock
        // =========================================================================
        seedOrdersAndPositionsForEmergencyCloseTest(portA, sessA, btc, eth, 108, 106);

        authenticateUser(riskOfficer, List.of("KILL_SWITCH_TRIGGER"));
        PaperEmergencyCloseResponse emRes = riskService.executeControlledPaperEmergencyClose(
            new TriggerPaperEmergencyCloseRequest(
                portAUuid,
                "H10 mass emergency liquidation >100 orders and >100 positions",
                new BigDecimal("50000"),
                new BigDecimal("2500"),
                null
            ),
            riskOfficer.getId(),
            SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
            "127.0.0.1",
            "corr-em-mass"
        );
        assertTrue(emRes.completed());
        assertEquals("COMPLETED", emRes.executionStatus());
        assertEquals(108, emRes.cancelledPendingOrdersCount());
        assertEquals(108, emRes.releasedReservationsCount());
        assertEquals(106, emRes.closedPaperPositionsCount());
        assertEquals(0, emRes.unresolvedOrdersCount());
        assertEquals(0, emRes.unresolvedPositionsCount());
        assertEquals(0L, paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(
            portA.getId(), List.of(OrderStatus.CREATED, OrderStatus.SUBMITTED, OrderStatus.ACKNOWLEDGED, OrderStatus.PARTIALLY_FILLED)));
        assertEquals(0L, paperPositionRepository.countByPortfolio_IdAndStatusIn(
            portA.getId(), List.of(PositionStatus.OPEN)));

        // Active EmergencyStop lock preserved
        assertTrue(emergencyStopRepository.findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(
            portA.getId(), PageRequest.of(0, 5)).hasContent());

        // Concurrent duplicate emergency close is idempotent and safe
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        Future<PaperEmergencyCloseResponse> f1 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of("KILL_SWITCH_TRIGGER"));
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            return riskService.executeControlledPaperEmergencyClose(
                new TriggerPaperEmergencyCloseRequest(portAUuid, "Concurrent duplicate call", new BigDecimal("50000"), new BigDecimal("2500"), null),
                riskOfficer.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-conc-1"
            );
        });
        Future<PaperEmergencyCloseResponse> f2 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of("KILL_SWITCH_TRIGGER"));
            ready.countDown();
            go.await(5, TimeUnit.SECONDS);
            return riskService.executeControlledPaperEmergencyClose(
                new TriggerPaperEmergencyCloseRequest(portAUuid, "Concurrent duplicate call", new BigDecimal("50000"), new BigDecimal("2500"), null),
                riskOfficer.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "corr-conc-2"
            );
        });
        ready.await(5, TimeUnit.SECONDS);
        go.countDown();
        assertTrue(f1.get(15, TimeUnit.SECONDS).completed());
        assertTrue(f2.get(15, TimeUnit.SECONDS).completed());
        pool.shutdownNow();

        // Partial failure + idempotent retry verification
        seedOrdersAndPositionsForEmergencyCloseTest(portA, sessA, btc, eth, 1, 2);
        // Pass valid BTC price (50000) and invalid ETH price (-1) so ETH close fails safely inside sub-tx
        PaperEmergencyCloseResponse partialRes = riskService.executeControlledPaperEmergencyClose(
            new TriggerPaperEmergencyCloseRequest(
                portAUuid,
                "Partial failure test",
                new BigDecimal("50000"),
                new BigDecimal("-1"),
                null
            ),
            riskOfficer.getId(),
            SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
            "127.0.0.1",
            "corr-em-partial"
        );
        assertFalse(partialRes.completed());
        assertEquals("PARTIAL_FAILURE", partialRes.executionStatus());
        assertEquals(1, partialRes.cancelledPendingOrdersCount());
        assertEquals(1, partialRes.closedPaperPositionsCount());
        assertEquals(1, partialRes.failedOperationsCount());
        assertEquals(1, partialRes.unresolvedPositionsCount());
        PaperEmergencyCloseExecutionEntity partialExec = emergencyCloseExecutionRepository
            .findTop1ByPortfolio_IdOrderByStartedAtUtcDescIdDesc(portA.getId()).orElseThrow();
        assertEquals(PaperEmergencyCloseStatus.PARTIAL_FAILURE, partialExec.getExecutionStatus());
        assertNull(partialExec.getCompletedAtUtc());

        // Safe retry finishes remaining ETH position cleanly while retaining active stop lock
        PaperEmergencyCloseResponse retryRes = riskService.executeControlledPaperEmergencyClose(
            new TriggerPaperEmergencyCloseRequest(
                portAUuid,
                "Retry partial emergency close",
                new BigDecimal("50000"),
                new BigDecimal("2500"),
                null
            ),
            riskOfficer.getId(),
            SecurityContextHolder.getContext().getAuthentication().getAuthorities(),
            "127.0.0.1",
            "corr-em-retry"
        );
        assertTrue(retryRes.completed());
        assertEquals("COMPLETED", retryRes.executionStatus());
        assertEquals(1, retryRes.closedPaperPositionsCount());
        assertEquals(0, retryRes.unresolvedPositionsCount());
        assertTrue(emergencyStopRepository.findByPortfolio_IdAndIsActiveTrueOrderByTriggeredAtUtcDescIdDesc(
            portA.getId(), PageRequest.of(0, 5)).hasContent());
        SecurityContextHolder.clearContext();

        // =========================================================================
        // PRIORITY F: V19 DB immutability triggers (config_snapshot_json & reports)
        // =========================================================================
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update(
                "UPDATE paper_trading_sessions SET config_snapshot_json = '{\"tampered\":true}' WHERE id = ?",
                sessA.getId()
            )
        );
        // Legitimate status update STILL succeeds
        assertEquals(1, jdbcTemplate.update(
            "UPDATE paper_trading_sessions SET halt_reason = 'Verified recovery halt note' WHERE id = ?",
            sessA.getId()
        ));

        authenticateUser(userA, List.of("PAPER_TRADE_EXECUTE", "PAPER_READ", "PORTFOLIO_READ"));
        var rep = orchestrationService.generateOperationalReport(
            new GeneratePaperReportRequest(portAUuid, PaperReportType.DAILY, sessA.getExternalUuid().toString(), null),
            userA.getId(), false, "127.0.0.1", "corr-rep-immut"
        );
        PaperOperationReportEntity repEntity = reportRepository.findByExternalUuid(UUID.fromString(rep.externalUuid())).orElseThrow();
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("UPDATE paper_operation_reports SET report_sha256 = '0' WHERE id = ?", repEntity.getId())
        );
        assertThrows(DataAccessException.class, () ->
            jdbcTemplate.update("DELETE FROM paper_operation_reports WHERE id = ?", repEntity.getId())
        );

        // =========================================================================
        // PRIORITY H: High-water mark drawdown >200 snapshots without truncation
        // =========================================================================
        // Seed 225 chronological snapshots: #1 has peak equity 15000.00, snapshots #2..#225 are 12000.00
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity balA = balanceRepository.findByPortfolio_IdAndCurrency(portA.getId(), "INR").orElseThrow();
            balA.setCashBalance(new BigDecimal("12000.00000000"));
            balA.setAvailableBalance(new BigDecimal("12000.00000000"));
            balA.setTotalEquityCurrency(new BigDecimal("12000.00000000"));
            balA.setUnrealizedGrossPnlCurrent(BigDecimal.ZERO.setScale(8));
            balanceRepository.saveAndFlush(balA);

            Instant t0 = Instant.now().minusSeconds(10_000);
            for (int i = 0; i < 225; i++) {
                PaperPortfolioSnapshotEntity sn = new PaperPortfolioSnapshotEntity();
                sn.setPortfolio(portA);
                sn.setPaperTradingSession(sessA);
                sn.setReportingCurrency("INR");
                BigDecimal eq = (i == 0) ? new BigDecimal("15000.00000000") : new BigDecimal("12000.00000000");
                sn.setVirtualCashBalance(eq);
                sn.setVirtualEquity(eq);
                sn.setUsedMargin(BigDecimal.ZERO.setScale(8));
                sn.setFreeMargin(eq);
                sn.setUnrealizedGrossPnl(BigDecimal.ZERO.setScale(8));
                sn.setRealizedNetPnlCumulative(BigDecimal.ZERO.setScale(8));
                sn.setCapturedAtUtc(t0.plusSeconds(i * 10L));
                snapshotRepository.save(sn);
            }
            snapshotRepository.flush();
        });
        var riskWith225 = riskService.computeRiskSummary(portA.getExternalUuid(), "INR", userA.getId(), false);
        assertEquals(0, new BigDecimal("15000.00000000").compareTo(riskWith225.peakEquityReference()));
        assertEquals(0, new BigDecimal("20.0000").compareTo(riskWith225.maxHistoricalDrawdownPct()));

        // Capture a live snapshot to persist watermark row, then verify durable watermark survives
        metricsService.capturePortfolioSnapshot(portA.getExternalUuid(), sessA.getExternalUuid(), userA.getId(), "127.0.0.1", "corr-wm-1");
        var wm = watermarkRepository.findByPortfolio_IdAndCurrency(portA.getId(), "INR").orElseThrow();
        assertEquals(0, new BigDecimal("15000.00000000").compareTo(wm.getPeakEquity()));
        assertEquals(0, new BigDecimal("20.0000").compareTo(wm.getMaxDrawdownPct()));

        // =========================================================================
        // PRIORITY E: Reconciliation detects orphan reservation & cash/ledger drift
        // =========================================================================
        // Test on clean portB
        authenticateUser(userB, List.of("PAPER_TRADE_EXECUTE", "PAPER_READ", "PORTFOLIO_READ"));
        assertEquals(PaperReconciliationStatus.BALANCED, reconciliationService.runOperationalReconciliation(
            portB.getExternalUuid(), LocalDate.now(), "INR", userB.getId(), false, "127.0.0.1", "corr-pb-ok"
        ).status());

        // Inject orphan PENDING RISK_RESERVATION (order absent) -> must fail closed as DISCREPANCY_BLOCKED
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            OutboxEventEntity orphanRes = new OutboxEventEntity();
            orphanRes.setAggregateType("RISK_RESERVATION");
            orphanRes.setAggregateId(portB.getId());
            orphanRes.setEventType("RISK_RESERVED");
            orphanRes.setIdempotencyKey("risk-res:" + portB.getId() + ":missing-order-key");
            orphanRes.setCorrelationId("corr-orphan");
            orphanRes.setPayloadJson("{}");
            orphanRes.setPublishStatus(OutboxPublishStatus.PENDING);
            outboxRepository.saveAndFlush(orphanRes);
        });
        var blockedRecon = reconciliationService.runOperationalReconciliation(
            portB.getExternalUuid(), LocalDate.now(), "INR", userB.getId(), false, "127.0.0.1", "corr-pb-bad"
        );
        assertEquals(PaperReconciliationStatus.DISCREPANCY_BLOCKED, blockedRecon.status());
        assertTrue(blockedRecon.entryBlocked());
        assertTrue(blockedRecon.discrepancies().stream().anyMatch(d -> d.contains("RISK_RESERVATION")));
        assertThrows(BusinessRuleViolationException.class, () -> reconciliationService.assertPortfolioNotBlocked(portB.getId()));
    }

    private void seedOrdersAndPositionsForEmergencyCloseTest(
        PortfolioEntity portfolio,
        PaperTradingSessionEntity session,
        InstrumentEntity btc,
        InstrumentEntity eth,
        int orderCount,
        int positionCount
    ) {
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            Instant now = Instant.now();
            for (int i = 0; i < orderCount; i++) {
                String orderKey = "h10-em-ord-" + UuidV7Generator.generate();
                PaperOrderEntity ord = new PaperOrderEntity();
                ord.setExternalUuid(UuidV7Generator.generate());
                ord.setPaperTradingSession(session);
                ord.setInstrument(btc);
                ord.setClientOrderId("H10-" + UuidV7Generator.generate().toString().replace("-", "").substring(0, 20));
                ord.setIdempotencyKey(orderKey);
                ord.setCorrelationId("corr-seed-ord-" + i);
                ord.setDirection(TradeSide.LONG);
                ord.setIntent(OrderIntent.ENTRY);
                ord.setOrderType(OrderType.LIMIT);
                ord.setQuantity(new BigDecimal("0.010000000000"));
                ord.setFilledQuantity(BigDecimal.ZERO.setScale(12));
                ord.setRemainingQuantity(new BigDecimal("0.010000000000"));
                ord.setRequestedPrice(new BigDecimal("49000.00000000"));
                ord.setStatus(OrderStatus.ACKNOWLEDGED);
                paperOrderRepository.save(ord);

                OutboxEventEntity res = new OutboxEventEntity();
                res.setAggregateType("RISK_RESERVATION");
                res.setAggregateId(portfolio.getId());
                res.setEventType("RISK_RESERVED");
                res.setIdempotencyKey("risk-res:" + portfolio.getId() + ":" + orderKey);
                res.setCorrelationId("corr-seed-res-" + i);
                res.setPayloadJson("{}");
                res.setPublishStatus(OutboxPublishStatus.PENDING);
                outboxRepository.save(res);
            }
            paperOrderRepository.flush();
            outboxRepository.flush();

            for (int i = 0; i < positionCount; i++) {
                InstrumentEntity inst = (positionCount == 2 && i == 1) ? eth : btc;
                BigDecimal px = (inst.equals(eth)) ? new BigDecimal("2500.00000000") : new BigDecimal("50000.00000000");

                PaperPositionEntity pos = new PaperPositionEntity();
                pos.setExternalUuid(UuidV7Generator.generate());
                pos.setPortfolio(portfolio);
                pos.setPaperTradingSession(session);
                pos.setStrategyVersion(session.getStrategyVersion());
                pos.setInstrument(inst);
                pos.setDirection(TradeSide.LONG);
                pos.setStatus(PositionStatus.OPEN);
                pos.setQuantity(new BigDecimal("0.010000000000"));
                pos.setEntryPrice(px);
                pos.setMarkPrice(px);
                pos.setLeverage(new BigDecimal("2.0000"));
                pos.setSettlementCurrency("INR");
                pos.setUnrealizedGrossPnl(BigDecimal.ZERO.setScale(8));
                pos.setRealizedGrossPnl(BigDecimal.ZERO.setScale(8));
                pos.setPostedFees(BigDecimal.ZERO.setScale(8));
                pos.setPostedFundingSigned(BigDecimal.ZERO.setScale(8));
                pos.setNetPnlCumulative(BigDecimal.ZERO.setScale(8));
                pos.setOpenedAtUtc(now);
                paperPositionRepository.save(pos);
            }
            paperPositionRepository.flush();
        });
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
        return objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("accessToken").asString();
    }

    private String createAndSeedPaperPortfolio(String jwt, String name, BigDecimal cash) throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"PAPER\",\"portfolioName\":\"%s\",\"reportingCurrency\":\"INR\"}".formatted(name)))
            .andExpect(status().isCreated())
            .andReturn();
        String portUuid = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/portfolios/" + portUuid + "/transactions")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"expectedScope":"PAPER","idempotencyKey":"seed-%s","entryType":"DEPOSIT",
                     "settlementCurrency":"INR","signedAmountSettlement":"%s"}
                    """.formatted(portUuid, cash.toPlainString())))
            .andExpect(status().isCreated());
        return portUuid;
    }

    private RiskConfigurationEntity ensureRiskConfig(UserEntity user, String riskJwt, String code) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + user.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"profileCode":"%s","profileName":"%s Name","reason":"Initialize Phase 16.4.3.10 paper defaults"}
                    """.formatted(code, code)))
            .andExpect(status().isCreated())
            .andReturn();
        String rcUuid = objectMapper.readTree(res.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        return riskConfigurationRepository.findByExternalUuid(UUID.fromString(rcUuid)).orElseThrow();
    }

    private StrategyVersionEntity ensurePaperStrategy(UserEntity owner, String slug) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            StrategyEntity s = new StrategyEntity();
            s.setExternalUuid(UuidV7Generator.generate());
            s.setOwnerUser(owner);
            s.setSlug(slug);
            s.setName(slug + " Name");
            StrategyEntity savedS = strategyRepository.saveAndFlush(s);

            StrategyVersionEntity v = new StrategyVersionEntity();
            v.setExternalUuid(UuidV7Generator.generate());
            v.setStrategy(savedS);
            v.setCreatedBy(owner);
            v.setVersionSemver("1.0.0");
            v.setVersionNumber(1);
            v.setSpecSha256("a".repeat(64));
            v.setDslSpecJson("{\"instruments\":[\"BTCUSD\"]}");
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(Boolean.TRUE);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private PaperTradingSessionEntity createSession(
        UserEntity user,
        PortfolioEntity portfolio,
        StrategyVersionEntity sv,
        RiskConfigurationEntity rc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            PaperTradingSessionEntity sess = new PaperTradingSessionEntity();
            sess.setExternalUuid(UuidV7Generator.generate());
            sess.setUser(user);
            sess.setPortfolio(portfolio);
            sess.setStrategyVersion(sv);
            sess.setRiskConfiguration(rc);
            sess.setSessionStatus(PaperSessionStatus.RUNNING);
            sess.setLeverage(new BigDecimal("2.0000"));
            sess.setRiskPerTradePct(new BigDecimal("0.5000"));
            sess.setConfigSnapshotJson("{\"immutableCheck\":true,\"leverage\":\"2.0000\"}");
            return sessionRepository.saveAndFlush(sess);
        });
    }

    private InstrumentEntity ensureInstrument(String sym, String name) {
        return new TransactionTemplate(transactionManager).execute(st -> instrumentRepository.findBySymbol(sym).orElseGet(() -> {
            InstrumentEntity inst = new InstrumentEntity();
            inst.setExternalUuid(UuidV7Generator.generate());
            inst.setSymbol(sym);
            inst.setAssetName(name);
            inst.setAssetClass(AssetClass.CRYPTO);
            inst.setIsSupported(Boolean.TRUE);
            return instrumentRepository.saveAndFlush(inst);
        }));
    }

    private ExchangeContractSpecEntity ensureContractSpec(ExchangeEntity exchange, InstrumentEntity instrument, String exSym) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            List<ExchangeContractSpecEntity> existing = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(exchange.getId(), instrument.getId());
            if (!existing.isEmpty()) {
                return existing.get(0);
            }
            ExchangeContractSpecEntity sp = new ExchangeContractSpecEntity();
            sp.setExternalUuid(UuidV7Generator.generate());
            sp.setExchange(exchange);
            sp.setInstrument(instrument);
            sp.setExchangeSymbol(exSym);
            sp.setExchangeProductId(switch (exSym.toUpperCase()) {
                case "BTCUSD" -> 27L;
                case "ETHUSD" -> 3136L;
                case "PAXGUSD" -> 123006L;
                default -> null;
            });
            sp.setProductState("live");
            sp.setTradingStatus("operational");
            sp.setContractType(ContractType.LINEAR);
            sp.setBaseCurrency(instrument.getSymbol().replace("USD", ""));
            sp.setQuoteCurrency("USD");
            sp.setPriceDenomination("USD");
            sp.setSettlementCurrency("INR");
            sp.setFeeDenomination("INR");
            sp.setFundingDenomination("INR");
            sp.setContractMultiplier(BigDecimal.ONE);
            sp.setTickSize(new BigDecimal("0.50000000"));
            sp.setLotSize(new BigDecimal("0.001000000000"));
            sp.setMinOrderQty(new BigDecimal("0.001000000000"));
            sp.setInitialMarginRate(new BigDecimal("0.020000"));
            sp.setMaintenanceMarginRate(new BigDecimal("0.010000"));
            sp.setMaxExchangeLeverage(new BigDecimal("25.0000"));
            sp.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\",\"STOP_MARKET\",\"STOP_LIMIT\"]");
            sp.setSupportsConditionalStop(Boolean.TRUE);
            sp.setSupportsReduceOnly(Boolean.TRUE);
            sp.setSpecVerified(Boolean.TRUE);
            sp.setEffectiveFromUtc(Instant.parse("2026-02-01T00:00:00Z"));
            return contractSpecRepository.saveAndFlush(sp);
        });
    }

    private static void authenticateUser(UserEntity user, List<String> authorities) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                user.getId(),
                "N/A",
                authorities.stream().map(SimpleGrantedAuthority::new).toList()
            )
        );
    }

    private static void waitUntilReadyAndProvision(int port) throws Exception {
        String adminUrl = "jdbc:mysql://127.0.0.1:" + port + "/?useSSL=false&allowPublicKeyRetrieval=true";
        long deadline = System.currentTimeMillis() + 30_000L;
        while (System.currentTimeMillis() < deadline) {
            try (Connection c = DriverManager.getConnection(adminUrl, "root", ""); Statement s = c.createStatement()) {
                s.execute("CREATE DATABASE IF NOT EXISTS " + DISPOSABLE_DB + " CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'localhost' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("CREATE USER IF NOT EXISTS 'algoforge_runtime'@'localhost' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'");
                s.execute("GRANT ALL PRIVILEGES ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'localhost'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'127.0.0.1'");
                s.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_runtime'@'localhost'");
                s.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                Thread.sleep(500);
            }
        }
        throw new IllegalStateException("Disposable MySQL failed to start.");
    }

    private static void cleanupDisposableMySql() {
        Process proc = mysqldProcess;
        if (proc != null && proc.isAlive()) {
            try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", ""); Statement s = c.createStatement()) {
                s.execute("SHUTDOWN");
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

    private static String generateEphemeralSecret(int byteLen) {
        byte[] buf = new byte[byteLen];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            socket.setReuseAddress(true);
            return socket.getLocalPort();
        }
    }
}
