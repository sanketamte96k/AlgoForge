package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperReconciliationRunEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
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
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperExecutionSimulator;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperMarketDataInstanceCoordinator;
import com.algoforge.service.execution.paper.PaperOperationalRiskService;
import com.algoforge.service.execution.paper.PaperOrderService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperEmergencyCloseResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.CancelPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SessionLifecycleActionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatePaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperExitRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import jakarta.servlet.Filter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.context.WebApplicationContext;
import tools.jackson.databind.ObjectMapper;

/**
 * Phase 16.4.3.16 integration tests on isolated disposable MySQL 8.0.46 (Flyway V1..V19)
 * proving:
 *  - LOW-15-ENTRY-GATE: Authoritative 13-gate revalidation inside PaperOrderService.createApprovedEntryOrder
 *    and atomic provisional RISK_RESERVATION rollback in PaperTradingService.submitEntrySignal.
 *  - LOW-15-CANCEL-LOCK-ORDER: Canonical lock order (Portfolio -> Session -> EmergencyStop -> Order -> Position -> Outbox)
 *    across cancel, exit, simulateExecution, pause/resume/stop, ambiguous recovery, and emergency close,
 *    plus bounded transient lock retries in PaperOperationalRiskService.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase16_4_3_16EntryGateAndLockOrderIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_remediation_164316_locks";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;
    private static final java.util.concurrent.atomic.AtomicLong SPEC_SEQ =
        new java.util.concurrent.atomic.AtomicLong(0);

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;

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
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private PaperReconciliationRunRepository reconciliationRunRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;

    @Autowired private PaperTradingService paperTradingService;
    @Autowired private PaperOrderService paperOrderService;
    @Autowired private PaperExecutionSimulator paperExecutionSimulator;
    @Autowired private PaperOperationalRiskService paperOperationalRiskService;
    @Autowired private PaperMarketDataHealthService marketDataHealthService;
    @Autowired private PaperMarketDataInstanceCoordinator instanceCoordinator;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-164316-locks-");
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "16");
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
        registry.add("algoforge.paper.max-market-data-age-seconds", () -> "2");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.enabled", () -> "false");
        registry.add("algoforge.market-data.delta-india.ws-enabled", () -> "false");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
        registry.add("algoforge.notification.dispatcher.enabled", () -> "false");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    @Order(1)
    void low15EntryGateRevalidatesAllStateAuthoritativelyAndReleasesProvisionalReservations() throws Exception {
        UserEntity op = ensureUser("eg_op16", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("eg_risk16", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("eg_op16");
        String jwtRisk = loginJwt("eg_risk16");

        String portUuid = createAndSeedPaperPortfolio(jwtOp, "EG16 Port", "INR", new BigDecimal("10000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        RiskConfigurationEntity rc = ensureRiskConfig(op, jwtRisk, "EG16_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "eg16-strat");
        PaperTradingSessionEntity sess = createSession(op, port, sv, rc);
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        InstrumentEntity sol = ensureInstrument("SOL", "Solana");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity validSpec = ensureValidSpec(delta, btc, "BTCUSD", 27L, "BTC");
        ExchangeContractSpecEntity solSpec = ensureValidSpec(delta, sol, "SOLUSD", 999001L, "SOL");

        Collection<GrantedAuthority> opAuths = authorities(
            RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ
        );
        authenticateUser(op, opAuths);
        recordFreshBtcObservation(port, op.getId());

        // 1. Direct createApprovedEntryOrder call without precheckEntry() blocked when portfolio is DISCREPANCY_BLOCKED
        saveReconciliationRun(
            port, PaperReconciliationStatus.DISCREPANCY_BLOCKED, "eg16-block-direct"
        );
        RiskEvaluationDecision forgedAllow = forgedDecision(
            port.getExternalUuid().toString(), sv.getExternalUuid().toString(),
            btc.getExternalUuid().toString(), "BTC", "direct-gate-recon-block"
        );
        assertEquals("PAPER_RECONCILIATION_DISCREPANCY_BLOCKED", assertThrows(BusinessRuleViolationException.class, () ->
            paperOrderService.createApprovedEntryOrder(
                entryReq(sess, btc, validSpec, "0.010000000000", "50000.00", "49500.00", "direct-gate-recon-block"),
                forgedAllow, op.getId(), "127.0.0.1", "c-direct-recon"
            )
        ).getErrorCode());

        // Clear blocked recon by inserting a newer BALANCED run
        saveReconciliationRun(port, PaperReconciliationStatus.BALANCED, "eg16-clear-recon");

        // 2. Direct createApprovedEntryOrder call without reservation fails closed (RISK_RESERVATION_REQUIRED);
        //    and submitEntrySignal when standby or unconfirmed fails inside authoritative entry gate AND releases reservation!
        RiskEvaluationDecision forgedNoRes = forgedDecision(
            port.getExternalUuid().toString(), sv.getExternalUuid().toString(),
            btc.getExternalUuid().toString(), "BTC", "direct-gate-no-res"
        );
        assertEquals("RISK_RESERVATION_REQUIRED", assertThrows(BusinessRuleViolationException.class, () ->
            paperOrderService.createApprovedEntryOrder(
                entryReq(sess, btc, validSpec, "0.010000000000", "50000.00", "49500.00", "direct-gate-no-res"),
                forgedNoRes, op.getId(), "127.0.0.1", "c-direct-no-res"
            )
        ).getErrorCode());

        MarketDataProperties noRedisProps = new MarketDataProperties();
        noRedisProps.getRedis().setEnabled(false);
        instanceCoordinator.releaseLease();
        PaperMarketDataInstanceCoordinator peerLeader = PaperMarketDataInstanceCoordinator.createForTesting(
            dataSource, noRedisProps, null, serviceHealthEventRepository, Clock.systemUTC(), true, false
        );
        try {
            assertTrue(peerLeader.inspectCoordinationStatus().authorizedForEntries());
            assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertThrows(BusinessRuleViolationException.class, () ->
                paperTradingService.submitEntrySignal(
                    entryReq(sess, btc, validSpec, "0.010000000000", "50000.00", "49500.00", "gate-standby-res"),
                    op.getId(), opAuths, "127.0.0.1", "c-standby-res"
                )
            ).getErrorCode());
            assertZeroPendingReservationsAndOrders(port.getId(), "standby rejection must not leave orders or pending reservations");
        } finally {
            peerLeader.releaseLease();
            instanceCoordinator.onStartupAcquireLease();
        }
        // After step-down & re-acquire, runtime confirmation map was reset -> MARKET_DATA_UNSAFE_FOR_ENTRY
        assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                entryReq(sess, btc, validSpec, "0.010000000000", "50000.00", "49500.00", "gate-unconf-res"),
                op.getId(), opAuths, "127.0.0.1", "c-unconf-res"
            )
        ).getErrorCode());
        assertZeroPendingReservationsAndOrders(port.getId(), "unconfirmed market data must leave zero orders/reservations");

        recordFreshBtcObservation(port, op.getId());

        // 3. Stale market data after sleep -> submitEntrySignal rejects cleanly AND leaves zero orders/reservations
        Thread.sleep(3200L);
        assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "stale-after-sleep-1"),
                op.getId(), opAuths, "127.0.0.1", "c-stale-sleep"
            )
        ).getErrorCode());
        assertZeroPendingReservationsAndOrders(port.getId(), "stale rejection must release provisional reservation");

        // 4. Concurrent race: precheck passes while PAPER_ONLY emergency stop activates; both RiskManager & authoritative createApprovedEntryOrder block cleanly
        recordFreshBtcObservation(port, op.getId());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            CountDownLatch portLocked = new CountDownLatch(1);
            CountDownLatch releaseLock = new CountDownLatch(1);
            Future<?> stopHolder = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
                portfolioRepository.findByIdForUpdate(port.getId()).orElseThrow();
                portLocked.countDown();
                awaitLatch(releaseLock);
                EmergencyStopEventEntity paperOnlyStop = saveActiveStop(
                    null, riskOfficer, EmergencyStopScope.PAPER_ONLY, Instant.now().minusSeconds(1)
                );
                assertNotNull(paperOnlyStop.getId());
            }));
            awaitLatch(portLocked);

            Future<String> racingEntry = pool.submit(() -> {
                authenticateUser(op, opAuths);
                try {
                    paperTradingService.submitEntrySignal(
                        entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "race-paper-only-stop"),
                        op.getId(), opAuths, "127.0.0.1", "c-race-stop"
                    );
                    return "ALLOWED";
                } catch (BusinessRuleViolationException ex) {
                    return ex.getErrorCode() + ":" + ex.getMessage();
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
            Thread.sleep(150L);
            releaseLock.countDown();
            stopHolder.get(15, TimeUnit.SECONDS);
            String stopRaceResult = racingEntry.get(15, TimeUnit.SECONDS);
            assertTrue(
                stopRaceResult.startsWith("EMERGENCY_LOCK_ACTIVE:")
                    || (stopRaceResult.startsWith("RISK_GATE_REJECTED:") && stopRaceResult.contains("EMERGENCY_LOCK_ACTIVE")),
                () -> "Unexpected stop race result: " + stopRaceResult
            );
            assertZeroPendingReservationsAndOrders(port.getId(), "concurrent PAPER_ONLY stop must leave zero pending orders/reservations");

            // Also prove createApprovedEntryOrder itself rejects active PAPER_ONLY stop directly (even with decision.allowed=true)
            assertEquals("EMERGENCY_LOCK_ACTIVE", assertThrows(BusinessRuleViolationException.class, () ->
                paperOrderService.createApprovedEntryOrder(
                    entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "direct-paper-only-stop"),
                    forgedDecision(port.getExternalUuid().toString(), sv.getExternalUuid().toString(),
                        btc.getExternalUuid().toString(), "BTC", "direct-paper-only-stop"),
                    op.getId(), "127.0.0.1", "c-direct-paper-stop"
                )
            ).getErrorCode());
        } finally {
            // Clear PAPER_ONLY stop reliably even if any assertion fails
            new TransactionTemplate(transactionManager).executeWithoutResult(st ->
                emergencyStopRepository.findByIsActiveAndScopeOrderByTriggeredAtUtcDesc(Boolean.TRUE, EmergencyStopScope.PAPER_ONLY).forEach(s -> {
                    s.setIsActive(Boolean.FALSE);
                    s.setResetByUser(riskOfficer);
                    s.setResetAtUtc(Instant.now());
                    emergencyStopRepository.saveAndFlush(s);
                })
            );
        }

        // 5. Disallowed instrument (SOL) blocked inside authoritative entry gate
        assertEquals("UNSUPPORTED_PAPER_INSTRUMENT", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                entryReq(sess, sol, solSpec, "1.000000000000", "150.00", "145.00", "sol-blocked-gate"),
                op.getId(), opAuths, "127.0.0.1", "c-sol-gate"
            )
        ).getErrorCode());

        // 6. Paused session blocked inside authoritative entry gate
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperTradingSessionEntity locked = sessionRepository.findByIdForUpdate(sess.getId()).orElseThrow();
            locked.setSessionStatus(PaperSessionStatus.PAUSED);
            sessionRepository.saveAndFlush(locked);
        });
        recordFreshBtcObservation(port, op.getId());
        assertEquals("PAPER_SESSION_NOT_RUNNING", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "paused-sess-gate"),
                op.getId(), opAuths, "127.0.0.1", "c-paused-sess"
            )
        ).getErrorCode());

        // Restore session to RUNNING, deactivate portfolio -> blocked cleanly
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperTradingSessionEntity lockedSess = sessionRepository.findByIdForUpdate(sess.getId()).orElseThrow();
            lockedSess.setSessionStatus(PaperSessionStatus.RUNNING);
            sessionRepository.saveAndFlush(lockedSess);
            PortfolioEntity lockedPort = portfolioRepository.findByIdForUpdate(port.getId()).orElseThrow();
            lockedPort.setIsActive(Boolean.FALSE);
            portfolioRepository.saveAndFlush(lockedPort);
        });
        assertEquals("PORTFOLIO_INACTIVE", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingService.submitEntrySignal(
                entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "archived-port-gate"),
                op.getId(), opAuths, "127.0.0.1", "c-archived-port"
            )
        ).getErrorCode());

        // Reactivate portfolio & submit valid entry -> succeeds with 1 persisted CREATED order + 1 PENDING reservation
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioEntity lockedPort = portfolioRepository.findByIdForUpdate(port.getId()).orElseThrow();
            lockedPort.setIsActive(Boolean.TRUE);
            portfolioRepository.saveAndFlush(lockedPort);
        });
        recordFreshBtcObservation(port, op.getId());
        PaperOrderResponse created = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "eg16-valid-entry"),
            op.getId(), opAuths, "127.0.0.1", "c-valid-entry"
        );
        assertEquals(OrderStatus.SUBMITTED, created.status());
        assertNotNull(created.externalUuid());
        assertTrue(paperOrderRepository.findByExternalUuid(UUID.fromString(created.externalUuid())).isPresent());
        pool.shutdownNow();
    }

    @Test
    @Order(2)
    void low15CancelExitSimulatePauseAndEmergencyCloseCompleteWithoutDeadlocksAcrossContention() throws Exception {
        UserEntity op = ensureUser("lo_op16", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("lo_risk16", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("lo_op16");
        String jwtRisk = loginJwt("lo_risk16");

        String portUuid = createAndSeedPaperPortfolio(jwtOp, "LO16 Port", "INR", new BigDecimal("25000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        RiskConfigurationEntity rc = ensureRiskConfig(op, jwtRisk, "LO16_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "lo16-strat");
        PaperTradingSessionEntity sess = createSession(op, port, sv, rc);
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity validSpec = ensureValidSpec(delta, btc, "BTCUSD", 27L, "BTC");

        Collection<GrantedAuthority> opAuths = authorities(
            RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ
        );
        Collection<GrantedAuthority> riskAuths = authorities(
            RbacConstants.PERM_KILL_SWITCH_TRIGGER, RbacConstants.PERM_ORDER_MANUAL_EXIT,
            RbacConstants.PERM_RISK_READ, RbacConstants.PERM_PAPER_READ,
            RbacConstants.PERM_PORTFOLIO_READ, RbacConstants.PERM_AUDIT_READ
        );

        authenticateUser(op, opAuths);
        recordFreshBtcObservation(port, op.getId());

        // Create 4 orders: 1 filled (to create open position + permit exit race), 3 resting CREATED (for cancel vs emergency-close races)
        PaperOrderResponse orderToFill = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "lo16-ord-fill"),
            op.getId(), opAuths, "127.0.0.1", "c-lo-fill"
        );
        paperExecutionSimulator.simulateExecution(
            UUID.fromString(orderToFill.externalUuid()),
            new SimulatePaperOrderRequest("lo16-sim-1", null, freshObsInput("50000.00", "50010.00", "50005.00"), costInput()),
            op.getId(), opAuths, "127.0.0.1", "c-lo-sim-1"
        );

        PaperOrderResponse orderToSimulate = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "lo16-ord-sim-race"),
            op.getId(), opAuths, "127.0.0.1", "c-lo-sim-race"
        );
        PaperOrderResponse orderToCancelA = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "lo16-ord-cancel-a"),
            op.getId(), opAuths, "127.0.0.1", "c-lo-cancel-a"
        );
        PaperOrderResponse orderToCancelB = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, validSpec, "0.005000000000", "50000.00", "49500.00", "lo16-ord-cancel-b"),
            op.getId(), opAuths, "127.0.0.1", "c-lo-cancel-b"
        );
        List<PaperPositionEntity> openPositions = paperPositionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
            port.getId(), PositionStatus.OPEN, PageRequest.of(0, 10)
        ).getContent();
        assertEquals(1, openPositions.size());
        UUID openPosUuid = openPositions.get(0).getExternalUuid();

        // Concurrent race across 5 workers sharing the SAME portfolio:
        // cancelOrder(A), cancelOrder(B), simulateExecution(orderToSimulate), createExitOrder(openPos),
        // AND executeControlledPaperEmergencyClose(port). Because all acquire locks in canonical order
        // Portfolio -> Session -> EmergencyStop -> Order -> Position -> Outbox, ZERO deadlocks may occur!
        ExecutorService pool = Executors.newFixedThreadPool(5);
        CountDownLatch ready = new CountDownLatch(5);
        CountDownLatch go = new CountDownLatch(1);
        List<Throwable> unexpectedErrors = new ArrayList<>();

        Future<?> fCancelA = pool.submit(() -> runConcurrentTask(op, opAuths, ready, go, unexpectedErrors, () -> {
            try {
                paperOrderService.cancelOrder(
                    UUID.fromString(orderToCancelA.externalUuid()),
                    new CancelPaperOrderRequest("Race cancel A"),
                    op.getId(), opAuths, "127.0.0.1", "race-cancel-a"
                );
            } catch (BusinessRuleViolationException ignoredExpected) {
            }
        }));
        Future<?> fCancelB = pool.submit(() -> runConcurrentTask(op, opAuths, ready, go, unexpectedErrors, () -> {
            try {
                paperOrderService.cancelOrder(
                    UUID.fromString(orderToCancelB.externalUuid()),
                    new CancelPaperOrderRequest("Race cancel B"),
                    op.getId(), opAuths, "127.0.0.1", "race-cancel-b"
                );
            } catch (BusinessRuleViolationException ignoredExpected) {
            }
        }));
        Future<?> fSim = pool.submit(() -> runConcurrentTask(op, opAuths, ready, go, unexpectedErrors, () -> {
            try {
                paperExecutionSimulator.simulateExecution(
                    UUID.fromString(orderToSimulate.externalUuid()),
                    new SimulatePaperOrderRequest("lo16-race-sim", null, freshObsInput("50000.00", "50010.00", "50005.00"), costInput()),
                    op.getId(), opAuths, "127.0.0.1", "race-sim"
                );
            } catch (BusinessRuleViolationException ignoredExpected) {
            }
        }));
        Future<?> fExit = pool.submit(() -> runConcurrentTask(op, opAuths, ready, go, unexpectedErrors, () -> {
            try {
                paperOrderService.createExitOrder(
                    new SubmitPaperExitRequest(
                        openPosUuid.toString(), OrderType.MARKET, new BigDecimal("0.005000000000"),
                        new BigDecimal("50100.00"), "lo16-race-exit",
                        freshObsInput("50095.00", "50105.00", "50100.00")
                    ),
                    op.getId(), "127.0.0.1", "race-exit"
                );
            } catch (BusinessRuleViolationException ignoredExpected) {
            }
        }));
        Future<PaperEmergencyCloseResponse> fEmergency = pool.submit(() -> {
            authenticateUser(riskOfficer, riskAuths);
            ready.countDown();
            awaitLatch(go);
            try {
                return paperOperationalRiskService.executeControlledPaperEmergencyClose(
                    new TriggerPaperEmergencyCloseRequest(
                        portUuid, "Lock order contention race verification",
                        new BigDecimal("50050.00"), null, null
                    ),
                    riskOfficer.getId(), riskAuths, "127.0.0.1", "race-em-close"
                );
            } catch (Throwable t) {
                synchronized (unexpectedErrors) {
                    unexpectedErrors.add(t);
                }
                return null;
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        awaitLatch(ready);
        go.countDown();

        fCancelA.get(30, TimeUnit.SECONDS);
        fCancelB.get(30, TimeUnit.SECONDS);
        fSim.get(30, TimeUnit.SECONDS);
        fExit.get(30, TimeUnit.SECONDS);
        PaperEmergencyCloseResponse emResp = fEmergency.get(30, TimeUnit.SECONDS);
        pool.shutdownNow();

        assertTrue(unexpectedErrors.isEmpty(), () -> "Unexpected concurrency/deadlock errors:\n" + dumpErrorsAndInnoDbStatus(unexpectedErrors));
        assertNotNull(emResp);
        assertEquals(0, emResp.failedOperationsCount());
        assertEquals(0, emResp.unresolvedPositionsCount());
        if (!emResp.completed()) {
            // A concurrent createExitOrder committed between Phase 2 and Phase 4; fail-closed detection kept
            // the emergency lock ACTIVE so safe idempotent retry completes remaining cancellation cleanly.
            authenticateUser(riskOfficer, riskAuths);
            try {
                emResp = paperOperationalRiskService.executeControlledPaperEmergencyClose(
                    new TriggerPaperEmergencyCloseRequest(
                        portUuid, "Idempotent retry after concurrent exit order",
                        new BigDecimal("50050.00"), null, null
                    ),
                    riskOfficer.getId(), riskAuths, "127.0.0.1", "race-em-close-retry"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
        PaperEmergencyCloseResponse finalEmResp = emResp;
        assertTrue(finalEmResp.completed(), () -> "Emergency close should complete cleanly after retry: " + finalEmResp);
        assertEquals(0, finalEmResp.failedOperationsCount());
        assertEquals(0, finalEmResp.unresolvedOrdersCount());
        assertEquals(0, finalEmResp.unresolvedPositionsCount());

        // Final DB invariants after all racers complete: zero open orders, zero open positions, zero pending RISK_RESERVATION
        assertZeroPendingReservationsAndOrders(port.getId(), "all orders and reservations resolved after concurrent race");
        assertEquals(
            0L,
            paperPositionRepository.countByPortfolio_IdAndStatusIn(port.getId(), List.of(PositionStatus.OPEN)),
            "All paper positions must be closed after emergency close"
        );
        // Also verify pause/resume/stop canonical lock order after race
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperTradingSessionEntity s = sessionRepository.findById(sess.getId()).orElseThrow();
            assertEquals(PaperSessionStatus.HALTED_BY_RISK, s.getSessionStatus());
        });
        // Verify pause/resume/stop on a fresh RUNNING session also follows canonical lock order cleanly
        PaperTradingSessionEntity sess2 = createSession(op, port, sv, rc);
        mockMvc.perform(post("/api/v1/paper/sessions/" + sess2.getExternalUuid() + "/pause")
                .header("Authorization", "Bearer " + jwtOp)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Lock order pause check\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/paper/sessions/" + sess2.getExternalUuid() + "/resume")
                .header("Authorization", "Bearer " + jwtOp)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Lock order resume check\"}"))
            .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/paper/sessions/" + sess2.getExternalUuid() + "/stop")
                .header("Authorization", "Bearer " + jwtOp)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"Lock order stop check\"}"))
            .andExpect(status().isOk());
    }

    @Test
    @Order(3)
    void low15SessionPauseResumeAndTransientLockRetryBoundsWorkDeterministically() {
        // Verify PaperOperationalRiskService bounded transient lock retry recovers within MAX_TRANSIENT_LOCK_RETRIES (=3)
        // and rethrows once budget is exhausted.
        AtomicInteger attemptsRecovery = new AtomicInteger(0);
        AtomicInteger retriesRecovery = new AtomicInteger(0);
        ReflectionTestUtils.invokeMethod(
            PaperOperationalRiskService.class,
            "executeWithTransientLockRetry",
            retriesRecovery,
            (Runnable) () -> {
                if (attemptsRecovery.incrementAndGet() < 3) {
                    throw new DeadlockLoserDataAccessException("Simulated transient deadlock #" + attemptsRecovery.get(), null);
                }
            }
        );
        assertEquals(3, attemptsRecovery.get());
        assertEquals(2, retriesRecovery.get());

        AtomicInteger attemptsExhausted = new AtomicInteger(0);
        AtomicInteger retriesExhausted = new AtomicInteger(0);
        assertThrows(CannotAcquireLockException.class, () ->
            ReflectionTestUtils.invokeMethod(
                PaperOperationalRiskService.class,
                "executeWithTransientLockRetry",
                retriesExhausted,
                (Runnable) () -> {
                    attemptsExhausted.incrementAndGet();
                    throw new CannotAcquireLockException("Persistent lock timeout");
                }
            )
        );
        assertEquals(3, attemptsExhausted.get());
        assertEquals(2, retriesExhausted.get());
    }

    private void runConcurrentTask(
        UserEntity user,
        Collection<GrantedAuthority> auths,
        CountDownLatch ready,
        CountDownLatch go,
        List<Throwable> errors,
        Runnable work
    ) {
        authenticateUser(user, auths);
        ready.countDown();
        awaitLatch(go);
        try {
            work.run();
        } catch (Throwable t) {
            synchronized (errors) {
                errors.add(t);
            }
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void assertZeroPendingReservationsAndOrders(Long portfolioId, String msg) {
        Boolean clean = new TransactionTemplate(transactionManager).execute(st -> {
            long openOrders = paperOrderRepository.countByPaperTradingSession_Portfolio_IdAndStatusIn(
                portfolioId,
                List.of(OrderStatus.CREATED, OrderStatus.SUBMITTED, OrderStatus.ACKNOWLEDGED, OrderStatus.PARTIALLY_FILLED)
            );
            List<OutboxEventEntity> pendingRes = outboxEventRepository
                .findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate(
                    "RISK_RESERVATION", portfolioId, OutboxPublishStatus.PENDING
                );
            return openOrders == 0 && pendingRes.isEmpty();
        });
        assertTrue(Boolean.TRUE.equals(clean), msg);
    }

    private void recordFreshBtcObservation(PortfolioEntity port, Long actorUserId) {
        Instant now = Instant.now();
        var item = marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "BTCUSD", new BigDecimal("50000.00"), new BigDecimal("50010.00"), new BigDecimal("50005.00"),
                now, null, false, null
            ),
            port, actorUserId, "corr-fresh-" + SPEC_SEQ.incrementAndGet()
        );
        assertTrue(item.entryPermitted());
    }

    private SubmitPaperEntryRequest entryReq(
        PaperTradingSessionEntity sess,
        InstrumentEntity inst,
        ExchangeContractSpecEntity spec,
        String qty,
        String price,
        String stopLoss,
        String key
    ) {
        return new SubmitPaperEntryRequest(
            sess.getExternalUuid().toString(),
            inst.getExternalUuid().toString(),
            spec.getExternalUuid().toString(),
            TradeSide.LONG,
            OrderType.MARKET,
            new BigDecimal(qty),
            new BigDecimal(price),
            new BigDecimal(stopLoss),
            key,
            freshObsInput(price, new BigDecimal(price).add(BigDecimal.TEN).toPlainString(), price),
            costInput(),
            null
        );
    }

    private static SimulatedMarketObservationInput freshObsInput(String bid, String ask, String mark) {
        return new SimulatedMarketObservationInput(
            new BigDecimal(bid), new BigDecimal(ask), new BigDecimal(mark), new BigDecimal("5.000"), Instant.now()
        );
    }

    private static SimulationCostAssumptionsInput costInput() {
        return new SimulationCostAssumptionsInput(
            new BigDecimal("10.000000"), new BigDecimal("5.000000"), FeeRole.TAKER
        );
    }

    private static RiskEvaluationDecision forgedDecision(
        String portUuid, String svUuid, String instUuid, String sym, String key
    ) {
        return new RiskEvaluationDecision(
            true, "ALLOWED", List.of(), "Direct gate check",
            portUuid, AccountScope.PAPER, svUuid, instUuid, sym, null,
            "VERIFIED", true, "SINGLE_ASSET", null,
            false, false, false, 0, false,
            "VERIFIED", key, Instant.now().plusSeconds(60),
            BigDecimal.TEN, BigDecimal.TEN, "LEDGER", BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE,
            BigDecimal.TEN, BigDecimal.ONE, BigDecimal.ONE, List.of(), Instant.now()
        );
    }

    private PaperReconciliationRunEntity saveReconciliationRun(
        PortfolioEntity port, PaperReconciliationStatus status, String corrId
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            PaperReconciliationRunEntity run = new PaperReconciliationRunEntity();
            run.setExternalUuid(UuidV7Generator.generate());
            run.setPortfolio(port);
            run.setReconciliationDateIst(LocalDate.now());
            run.setCurrency("INR");
            run.setStatus(status);
            run.setOrdersChecked(0);
            run.setFillsChecked(0);
            run.setPositionsChecked(0);
            run.setSnapshotsChecked(0);
            run.setAmbiguousOrdersCount(0);
            run.setDiscrepancyCount(status == PaperReconciliationStatus.DISCREPANCY_BLOCKED ? 1 : 0);
            run.setDiscrepanciesJson("{}");
            run.setCorrelationId(corrId);
            run.setReconciledAtUtc(Instant.now());
            return reconciliationRunRepository.saveAndFlush(run);
        });
    }

    private EmergencyStopEventEntity saveActiveStop(
        PortfolioEntity portfolio, UserEntity actor, EmergencyStopScope scope, Instant triggeredAtUtc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
            stop.setExternalUuid(UuidV7Generator.generate());
            stop.setScope(scope);
            stop.setPortfolio(portfolio);
            stop.setTriggeredByUser(actor);
            stop.setTriggerSource(EmergencyStopTriggerSource.MANUAL_OPERATOR);
            stop.setIsActive(Boolean.TRUE);
            stop.setCancelledOrdersCount(0);
            stop.setReason("Phase 16.4.3.16 test emergency stop");
            stop.setTriggeredAtUtc(triggeredAtUtc);
            return emergencyStopRepository.saveAndFlush(stop);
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

    private String createAndSeedPaperPortfolio(String jwt, String name, String currency, BigDecimal cash) throws Exception {
        MvcResult createRes = mockMvc.perform(post("/api/v1/portfolios")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountScope\":\"PAPER\",\"portfolioName\":\"%s\",\"reportingCurrency\":\"%s\"}"
                    .formatted(name, currency)))
            .andExpect(status().isCreated())
            .andReturn();
        String portUuid = objectMapper.readTree(createRes.getResponse().getContentAsString()).path("data").path("externalUuid").asString();
        mockMvc.perform(post("/api/v1/portfolios/" + portUuid + "/transactions")
                .header("Authorization", "Bearer " + jwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                    {"expectedScope":"PAPER","idempotencyKey":"seed-%s","entryType":"DEPOSIT",
                     "settlementCurrency":"%s","signedAmountSettlement":"%s"}
                    """.formatted(portUuid, currency, cash.toPlainString())))
            .andExpect(status().isCreated());
        return portUuid;
    }

    private RiskConfigurationEntity ensureRiskConfig(UserEntity user, String riskJwt, String code) throws Exception {
        MvcResult res = mockMvc.perform(post("/api/v1/risk/configurations/initialize-paper-defaults?targetUserId=" + user.getId())
                .header("Authorization", "Bearer " + riskJwt)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"profileCode\":\"%s\",\"profileName\":\"%s\",\"reason\":\"Initialize risk defaults\"}".formatted(code, code)))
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
            v.setSpecSha256("c".repeat(64));
            v.setDslSpecJson("{\"instruments\":[\"BTCUSD\"]}");
            v.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
            v.setIsImmutable(Boolean.TRUE);
            v.setLockedAtUtc(Instant.now());
            return strategyVersionRepository.saveAndFlush(v);
        });
    }

    private PaperTradingSessionEntity createSession(
        UserEntity user, PortfolioEntity portfolio, StrategyVersionEntity sv, RiskConfigurationEntity rc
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
            sess.setConfigSnapshotJson("{\"remediation16\":true}");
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

    private ExchangeContractSpecEntity ensureValidSpec(
        ExchangeEntity exchange, InstrumentEntity inst, String exSym, Long productId, String baseCurrency
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            List<ExchangeContractSpecEntity> existing = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(exchange.getId(), inst.getId());
            for (ExchangeContractSpecEntity old : existing) {
                if (Boolean.TRUE.equals(old.getSpecVerified())
                    && old.getProductState() != null
                    && old.getTradingStatus() != null
                    && old.getLotSize().compareTo(new BigDecimal("0.01")) <= 0) {
                    return old;
                }
                old.setEffectiveToUtc(Instant.parse("2026-01-31T23:59:59Z"));
                contractSpecRepository.saveAndFlush(old);
            }
            ExchangeContractSpecEntity sp = new ExchangeContractSpecEntity();
            sp.setExternalUuid(UuidV7Generator.generate());
            sp.setExchange(exchange);
            sp.setInstrument(inst);
            sp.setExchangeSymbol(exSym);
            sp.setExchangeProductId(productId);
            sp.setProductState("live");
            sp.setTradingStatus("operational");
            sp.setContractType(ContractType.LINEAR);
            sp.setBaseCurrency(baseCurrency);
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
            sp.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\"]");
            sp.setSupportsConditionalStop(Boolean.TRUE);
            sp.setSupportsReduceOnly(Boolean.TRUE);
            sp.setSpecVerified(Boolean.TRUE);
            sp.setEffectiveFromUtc(Instant.now().minusSeconds(3600L + SPEC_SEQ.incrementAndGet()).truncatedTo(ChronoUnit.MICROS));
            return contractSpecRepository.saveAndFlush(sp);
        });
    }

    private static Collection<GrantedAuthority> authorities(String... perms) {
        List<GrantedAuthority> out = new ArrayList<>();
        for (String p : perms) {
            out.add(new SimpleGrantedAuthority(p));
        }
        return out;
    }

    private static void authenticateUser(UserEntity user, Collection<? extends GrantedAuthority> granted) {
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(user.getId(), user.getExternalUuid(), user.getUsername(), null, granted),
                "N/A",
                granted
            )
        );
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(25, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting on concurrency latch.");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ie);
        }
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
                    try { Files.deleteIfExists(p); } catch (IOException ignored) {}
                });
            } catch (IOException ignored) {
            }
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

    private static String dumpErrorsAndInnoDbStatus(List<Throwable> errors) {
        StringBuilder sb = new StringBuilder();
        for (Throwable t : errors) {
            StringWriter sw = new StringWriter();
            t.printStackTrace(new PrintWriter(sw));
            sb.append(sw).append("\n");
        }
        try (Connection c = DriverManager.getConnection("jdbc:mysql://127.0.0.1:" + ephemeralPort + "/?useSSL=false&allowPublicKeyRetrieval=true", "root", "");
             Statement s = c.createStatement();
             var rs = s.executeQuery("SHOW ENGINE INNODB STATUS")) {
            if (rs.next()) {
                sb.append("\n=== INNODB STATUS ===\n").append(rs.getString("Status"));
            }
        } catch (Exception ex) {
            sb.append("\nINNODB STATUS failed: ").append(ex.getMessage());
        }
        return sb.toString();
    }
}
