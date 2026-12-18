package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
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
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OperationalAlertSeverity;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.PaperReconciliationStatus;
import com.algoforge.enums.PaperReportType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperEmergencyCloseExecutionRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperReconciliationRunRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.execution.paper.PaperEvidenceCollectionService;
import com.algoforge.service.execution.paper.PaperMarketDataHealthService;
import com.algoforge.service.execution.paper.PaperMarketDataInstanceCoordinator;
import com.algoforge.service.execution.paper.PaperOperationalNotificationService;
import com.algoforge.service.execution.paper.PaperOperationalReconciliationService;
import com.algoforge.service.execution.paper.PaperOrderService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.cache.RedisRespTransport;
import com.algoforge.service.risk.EmergencyStopService;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.EmergencyStopResponse;
import com.algoforge.service.risk.dto.RiskDtos.ResetEmergencyStopRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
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
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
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
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.AuthenticationCredentialsNotFoundException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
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
 * Phase 16.4.3.14 integration tests on isolated disposable MySQL 8.0.46 (Flyway V1..V19)
 * proving real InnoDB REPEATABLE READ concurrency safety for M-CONC-1 & M-CONC-2 plus
 * LOW-3-NULL-PREC, LOW-4-DTO-DUP, LOW-4-DIST, and LOW-1-FALLBACK.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase16_4_3_14RemediationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_remediation_164314";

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
    @Autowired private PortfolioBalanceRepository balanceRepository;
    @Autowired private PaperTradingSessionRepository sessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private PaperEmergencyCloseExecutionRepository emergencyCloseExecutionRepository;
    @Autowired private PaperReconciliationRunRepository reconciliationRunRepository;
    @Autowired private PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired private AuditLogRepository auditLogRepository;

    @Autowired private EmergencyStopService emergencyStopService;
    @Autowired private PortfolioRiskManager portfolioRiskManager;
    @Autowired private PaperOperationalReconciliationService reconciliationService;
    @Autowired private PaperMarketDataHealthService marketDataHealthService;
    @Autowired private PaperMarketDataInstanceCoordinator springInstanceCoordinator;
    @Autowired private PaperOrderService paperOrderService;
    @Autowired private PaperEvidenceCollectionService evidenceCollectionService;
    @Autowired private PaperOperationalNotificationService operationalNotificationService;

    private MockMvc mockMvc;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-164314-");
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "14");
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
    @Order(2)
    void mConc1EmergencyStopResetConcurrencyAndMvccSafetyUnderRepeatableRead() throws Exception {
        UserEntity op = ensureUser("c1_op", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("c1_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("c1_op");
        String portUuid = createAndSeedPaperPortfolio(jwtOp, "C1 Port", "INR", new BigDecimal("10000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();

        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity btcSpec = ensureValidBtcSpec(delta, btc);
        RiskConfigurationEntity rc = ensureRiskConfig(op, loginJwt("c1_risk"), "C1_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "c1-strat");
        PaperTradingSessionEntity sess = createSession(op, port, sv, rc);

        EmergencyStopEventEntity stop = saveActiveStop(port, riskOfficer, EmergencyStopScope.PORTFOLIO, Instant.now().minusSeconds(30));
        UUID stopUuid = stop.getExternalUuid();

        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
        assertEquals(PaperReconciliationStatus.BALANCED, reconciliationService.runOperationalReconciliation(
            port.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c1-recon-1"
        ).status());

        // Race 1: Concurrent transaction holds portfolio FOR UPDATE, starts IN_PROGRESS emergency close;
        // resetEmergencyStop waits on portfolio lock and MUST see newly committed IN_PROGRESS under REPEATABLE READ.
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch holderLockedPortfolio = new CountDownLatch(1);
        CountDownLatch releaseHolder = new CountDownLatch(1);

        Future<?> writerTask = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioEntity lockedPort = portfolioRepository.findByIdForUpdate(port.getId()).orElseThrow();
            holderLockedPortfolio.countDown();
            awaitLatch(releaseHolder);
            PaperEmergencyCloseExecutionEntity exec = new PaperEmergencyCloseExecutionEntity();
            exec.setExternalUuid(UuidV7Generator.generate());
            exec.setPortfolio(lockedPort);
            exec.setEmergencyStopEvent(stop);
            exec.setExecutionStatus(PaperEmergencyCloseStatus.IN_PROGRESS);
            exec.setCorrelationId("corr-race-close");
            exec.setStartedAtUtc(Instant.now());
            exec.setUpdatedAtUtc(Instant.now());
            emergencyCloseExecutionRepository.saveAndFlush(exec);
        }));

        assertTrue(holderLockedPortfolio.await(5, TimeUnit.SECONDS));
        Future<EmergencyStopResponse> racingReset1 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
            try {
                return emergencyStopService.resetEmergencyStop(
                    stopUuid,
                    new ResetEmergencyStopRequest(true, false, "Race with IN_PROGRESS close"),
                    riskOfficer.getId(), true, "127.0.0.1", "corr-race-reset-1"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        Thread.sleep(150);
        // Reset MUST be blocked waiting on portfolio FOR UPDATE while writer holds lock
        assertFalse(racingReset1.isDone());
        releaseHolder.countDown();
        writerTask.get(10, TimeUnit.SECONDS);

        ExecutionException ex1 = assertThrows(ExecutionException.class, () -> racingReset1.get(10, TimeUnit.SECONDS));
        assertTrue(ex1.getCause() instanceof BusinessRuleViolationException brv
            && "EMERGENCY_CLOSE_PENDING".equals(brv.getErrorCode()));
        assertTrue(emergencyStopRepository.findByExternalUuid(stopUuid).orElseThrow().getIsActive());

        // Complete the close & run post-close BALANCED reconciliation, then race reset against DISCREPANCY_BLOCKED
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperEmergencyCloseExecutionEntity exec = emergencyCloseExecutionRepository
                .findTop1ByPortfolio_IdOrderByStartedAtUtcDescIdDesc(port.getId()).orElseThrow();
            exec.setExecutionStatus(PaperEmergencyCloseStatus.COMPLETED);
            exec.setCompletedAtUtc(Instant.now());
            emergencyCloseExecutionRepository.saveAndFlush(exec);
        });
        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
        reconciliationService.runOperationalReconciliation(
            port.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c1-recon-2"
        );

        // Race 2: Holder commits DISCREPANCY_BLOCKED recon while reset waits on portfolio FOR UPDATE
        CountDownLatch holder2Locked = new CountDownLatch(1);
        CountDownLatch releaseHolder2 = new CountDownLatch(1);
        Future<?> badReconWriter = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            portfolioRepository.findByIdForUpdate(port.getId()).orElseThrow();
            holder2Locked.countDown();
            awaitLatch(releaseHolder2);
            PortfolioBalanceEntity bal = balanceRepository.findByPortfolio_IdAndCurrency(port.getId(), "INR").orElseThrow();
            bal.setCashBalance(new BigDecimal("9950.00000000"));
            balanceRepository.saveAndFlush(bal);
            authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
            reconciliationService.runOperationalReconciliation(
                port.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c1-recon-bad"
            );
            SecurityContextHolder.clearContext();
        }));
        assertTrue(holder2Locked.await(5, TimeUnit.SECONDS));
        Future<EmergencyStopResponse> racingReset2 = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
            try {
                return emergencyStopService.resetEmergencyStop(
                    stopUuid,
                    new ResetEmergencyStopRequest(true, true, "Race with DISCREPANCY_BLOCKED recon"),
                    riskOfficer.getId(), true, "127.0.0.1", "corr-race-reset-2"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        Thread.sleep(150);
        assertFalse(racingReset2.isDone());
        releaseHolder2.countDown();
        badReconWriter.get(10, TimeUnit.SECONDS);

        ExecutionException ex2 = assertThrows(ExecutionException.class, () -> racingReset2.get(10, TimeUnit.SECONDS));
        assertTrue(ex2.getCause() instanceof BusinessRuleViolationException brv
            && "EMERGENCY_RECONCILIATION_NOT_BALANCED".equals(brv.getErrorCode()));
        assertTrue(emergencyStopRepository.findByExternalUuid(stopUuid).orElseThrow().getIsActive());

        // Restore balance -> BALANCED recon
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PortfolioBalanceEntity bal = balanceRepository.findByPortfolio_IdAndCurrency(port.getId(), "INR").orElseThrow();
            bal.setCashBalance(new BigDecimal("10000.00000000"));
            balanceRepository.saveAndFlush(bal);
        });
        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
        reconciliationService.runOperationalReconciliation(
            port.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c1-recon-3"
        );

        // Order creation boundary MUST also block TOCTOU when active stop holds even with synthetic RiskEvaluationDecision
        RiskEvaluationDecision fakeAllowed = new RiskEvaluationDecision(
            true, "ALLOW", List.of("RISK_CHECKS_PASSED"), "synthetic", portUuid, AccountScope.PAPER,
            sv.getExternalUuid().toString(), btc.getExternalUuid().toString(), "BTC", rc.getExternalUuid().toString(),
            "EXCHANGE_SPEC_VERIFIED", true, "NOT_IMPLEMENTED", "note", false, false, false, 0, false, "NONE",
            "toctou-key-1", Instant.now().plusSeconds(60), BigDecimal.TEN, BigDecimal.TEN, "SNAPSHOT",
            BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
            BigDecimal.TEN, BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN, BigDecimal.ZERO, null, List.of(), Instant.now()
        );
        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE));
        BusinessRuleViolationException orderBlocked = assertThrows(BusinessRuleViolationException.class, () ->
            paperOrderService.createApprovedEntryOrder(
                new SubmitPaperEntryRequest(
                    sess.getExternalUuid().toString(), btc.getExternalUuid().toString(), btcSpec.getExternalUuid().toString(),
                    TradeSide.LONG, OrderType.MARKET, new BigDecimal("0.010"), new BigDecimal("50000.00"),
                    new BigDecimal("49500.00"), "toctou-key-1",
                    new SimulatedMarketObservationInput(new BigDecimal("49995"), new BigDecimal("50005"), new BigDecimal("50000"),
                        new BigDecimal("5"), Instant.now()),
                    new SimulationCostAssumptionsInput(new BigDecimal("5"), BigDecimal.ZERO, FeeRole.TAKER),
                    "C1_RISK"
                ),
                fakeAllowed, op.getId(), "127.0.0.1", "corr-toctou-ord"
            )
        );
        assertEquals("EMERGENCY_LOCK_ACTIVE", orderBlocked.getErrorCode());

        // Reset with exposureReconciled=false succeeds when persisted server-side evidence is valid (client boolean ignored!)
        authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
        EmergencyStopResponse cleared = emergencyStopService.resetEmergencyStop(
            stopUuid,
            new ResetEmergencyStopRequest(true, false, "Reset ignoring exposureReconciled=false"),
            riskOfficer.getId(), true, "127.0.0.1", "corr-reset-false-flag"
        );
        assertFalse(cleared.active());
        assertFalse(auditLogRepository.findAll().stream()
            .filter(a -> "EMERGENCY_STOP_RESET_REJECTED".equals(a.getEventType())).toList().isEmpty());
        pool.shutdownNow();
    }

    @Test
    @Order(1)
    void mConc2GlobalResetLocksAllPaperPortfoliosAndDetectsPendingReservationAndPortfolioTransactions() throws Exception {
        UserEntity op = ensureUser("c2_op", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("c2_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("c2_op");

        String port1Uuid = createAndSeedPaperPortfolio(jwtOp, "C2 Port 1", "INR", new BigDecimal("10000.00000000"));
        String port2Uuid = createAndSeedPaperPortfolio(jwtOp, "C2 Port 2", "INR", new BigDecimal("10000.00000000"));
        PortfolioEntity port1 = portfolioRepository.findByExternalUuid(UUID.fromString(port1Uuid)).orElseThrow();
        PortfolioEntity port2 = portfolioRepository.findByExternalUuid(UUID.fromString(port2Uuid)).orElseThrow();

        EmergencyStopEventEntity globalStop = saveActiveStop(null, riskOfficer, EmergencyStopScope.GLOBAL, Instant.now().minusSeconds(30));
        UUID globalUuid = globalStop.getExternalUuid();

        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
        reconciliationService.runOperationalReconciliation(
            port1.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c2-p1-r1"
        );
        reconciliationService.runOperationalReconciliation(
            port2.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c2-p2-r1"
        );

        // 1. Port2 has PENDING RISK_RESERVATION outbox row (no orders/positions yet) -> GLOBAL reset MUST fail & preserve stop
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            OutboxEventEntity res = new OutboxEventEntity();
            res.setAggregateType("RISK_RESERVATION");
            res.setAggregateId(port2.getId());
            res.setEventType("RISK_ENTRY_RESERVED");
            res.setIdempotencyKey("risk-res:" + port2.getId() + ":c2-pending-res");
            res.setCorrelationId("corr-c2-res");
            res.setPayloadJson("{}");
            res.setPublishStatus(OutboxPublishStatus.PENDING);
            res.setRetryCount((byte) 0);
            outboxEventRepository.saveAndFlush(res);
        });
        authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
        BusinessRuleViolationException resEx = assertThrows(BusinessRuleViolationException.class, () ->
            emergencyStopService.resetEmergencyStop(
                globalUuid, new ResetEmergencyStopRequest(true, true, "Global with pending reservation"),
                riskOfficer.getId(), true, "127.0.0.1", "corr-c2-fail-res"
            )
        );
        assertEquals("EMERGENCY_EXPOSURE_UNRESOLVED", resEx.getErrorCode());
        assertTrue(emergencyStopRepository.findByExternalUuid(globalUuid).orElseThrow().getIsActive());

        // Clear reservation cleanly -> post newer DEPOSIT on Port2 (portfolio_transactions supersedes prior recon)
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            OutboxEventEntity res = outboxEventRepository.findByIdempotencyKey("risk-res:" + port2.getId() + ":c2-pending-res").orElseThrow();
            res.setPublishStatus(OutboxPublishStatus.PUBLISHED);
            res.setPublishedAtUtc(Instant.now());
            outboxEventRepository.saveAndFlush(res);
        });
        Thread.sleep(25);
        mockMvc.perform(post("/api/v1/portfolios/" + port2Uuid + "/transactions")
                .header("Authorization", "Bearer " + jwtOp)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"expectedScope\":\"PAPER\",\"idempotencyKey\":\"c2-p2-dep\",\"entryType\":\"DEPOSIT\",\"settlementCurrency\":\"INR\",\"signedAmountSettlement\":\"250.00000000\"}"))
            .andExpect(status().isCreated());

        authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
        BusinessRuleViolationException txEx = assertThrows(BusinessRuleViolationException.class, () ->
            emergencyStopService.resetEmergencyStop(
                globalUuid, new ResetEmergencyStopRequest(true, true, "Global with newer deposit"),
                riskOfficer.getId(), true, "127.0.0.1", "corr-c2-fail-dep"
            )
        );
        assertEquals("EMERGENCY_RECONCILIATION_SUPERSEDED", txEx.getErrorCode());
        assertTrue(emergencyStopRepository.findByExternalUuid(globalUuid).orElseThrow().getIsActive());

        // 2. Reconcile Port2 cleanly, then hold Port2 FOR UPDATE to prove GLOBAL reset blocks on Port2 lock before deciding
        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ));
        reconciliationService.runOperationalReconciliation(
            port2.getExternalUuid(), LocalDate.now(), "INR", op.getId(), false, "127.0.0.1", "c2-p2-r2"
        );
        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch port2Locked = new CountDownLatch(1);
        CountDownLatch releasePort2 = new CountDownLatch(1);
        Future<?> p2Holder = pool.submit(() -> new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            portfolioRepository.findByIdForUpdate(port2.getId()).orElseThrow();
            port2Locked.countDown();
            awaitLatch(releasePort2);
        }));
        assertTrue(port2Locked.await(5, TimeUnit.SECONDS));

        Future<EmergencyStopResponse> globalResetFuture = pool.submit(() -> {
            authenticateUser(riskOfficer, List.of(RbacConstants.PERM_KILL_SWITCH_RESET, RbacConstants.PERM_AUDIT_READ));
            try {
                return emergencyStopService.resetEmergencyStop(
                    globalUuid, new ResetEmergencyStopRequest(true, null, "Synchronized global reset"),
                    riskOfficer.getId(), true, "127.0.0.1", "corr-c2-ok"
                );
            } finally {
                SecurityContextHolder.clearContext();
            }
        });
        Thread.sleep(150);
        assertFalse(globalResetFuture.isDone(), "GLOBAL reset MUST block waiting on Port2 FOR UPDATE lock");
        releasePort2.countDown();
        p2Holder.get(10, TimeUnit.SECONDS);

        EmergencyStopResponse globalCleared = globalResetFuture.get(10, TimeUnit.SECONDS);
        assertFalse(globalCleared.active());
        pool.shutdownNow();
    }

    @Test
    @Order(3)
    void low3NullContractMetadataAndOrderPrecisionFailClosedBeforeReservation() throws Exception {
        UserEntity op = ensureUser("l3_prec_op", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("l3_prec_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwt = loginJwt("l3_prec_op");
        String riskJwt = loginJwt("l3_prec_risk");

        String portUuid = createAndSeedPaperPortfolio(jwt, "L3 Prec Port", "INR", new BigDecimal("10000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        ensureRiskConfig(op, riskJwt, "L3_PREC_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "l3-prec-strat");
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        ExchangeContractSpecEntity validSpec = ensureValidBtcSpec(delta, btc);

        // Null productId / null productState / null tradingStatus specs MUST fail immediately (even with specVerified=true)
        ExchangeContractSpecEntity nullProdSpec = saveSpecWithMetadata(delta, btc, "BTCUSD", null, "live", "operational", true);
        ExchangeContractSpecEntity nullStateSpec = saveSpecWithMetadata(delta, btc, "BTCUSD", 27L, null, "operational", true);

        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE));
        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(),
                    nullProdSpec.getExternalUuid().toString(), "50000.00", "49500.00", "0.010", "prec-1"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "c-prec-1"
            )).getErrorCode());

        assertEquals("CONTRACT_SPEC_METADATA_INCOMPLETE", assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(),
                    nullStateSpec.getExternalUuid().toString(), "50000.00", "49500.00", "0.010", "prec-2"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "c-prec-2"
            )).getErrorCode());

        // Bad tick size (50000.25 for 0.50 tick) and bad lot size (0.0015 for 0.001 lot) MUST fail BEFORE creating reservation!
        assertEquals("ORDER_PRICE_TICK_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(),
                    validSpec.getExternalUuid().toString(), "50000.25", "49500.00", "0.010", "prec-tick"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "c-prec-tick"
            )).getErrorCode());

        assertEquals("ORDER_QUANTITY_LOT_MISMATCH", assertThrows(BusinessRuleViolationException.class, () ->
            portfolioRiskManager.evaluateEntry(
                riskReq(portUuid, sv.getExternalUuid().toString(), btc.getExternalUuid().toString(),
                    validSpec.getExternalUuid().toString(), "50000.00", "49500.00", "0.0015", "prec-lot"),
                op.getId(), SecurityContextHolder.getContext().getAuthentication().getAuthorities(), "127.0.0.1", "c-prec-lot"
            )).getErrorCode());

        assertTrue(Boolean.TRUE.equals(new TransactionTemplate(transactionManager).execute(st ->
            outboxEventRepository
                .findByAggregateTypeAndAggregateIdAndPublishStatusOrderByIdAscForUpdate("RISK_RESERVATION", port.getId(), OutboxPublishStatus.PENDING)
                .isEmpty()
        )), "Rejected metadata/precision checks must not create RISK_RESERVATION rows");
    }

    @Test
    @Order(4)
    void low4SingleInstanceEnforcementFailoverRollbackDtoAndRedisFailure() throws Exception {
        UserEntity op = ensureUser("l4_inst_op", RbacConstants.ROLE_OPERATOR);
        String jwtOp = loginJwt("l4_inst_op");
        String portUuid = createAndSeedPaperPortfolio(jwtOp, "L4 Inst Port", "INR", new BigDecimal("10000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");

        // Spring active coordinator (Instance 1) already holds the MySQL GET_LOCK on DISPOSABLE_DB.
        authenticateUser(op, List.of(RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ));
        try {
            // 1. Rolled-back observation MUST NOT populate runtime confirmation
            Instant rollbackTs = Instant.now().minusSeconds(2);
            new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
                st.setRollbackOnly();
                marketDataHealthService.recordObservation(
                    new RecordMarketObservationRequest(
                        "BTCUSD", new BigDecimal("50000"), new BigDecimal("50010"), new BigDecimal("50005"),
                        rollbackTs, null, false, null
                    ),
                    port, op.getId(), "corr-l4-rollback"
                );
            });
            assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class,
                () -> marketDataHealthService.assertHealthyForEntry(btc)).getErrorCode());

            // 2. Committed observation on Instance 1 activates BTC entries cleanly
            Instant tCommit = Instant.now().minusSeconds(1);
            InstrumentFeedHealthItem committedItem = marketDataHealthService.recordObservation(
                new RecordMarketObservationRequest(
                    "BTCUSD", new BigDecimal("50100"), new BigDecimal("50110"), new BigDecimal("50105"),
                    tCommit, null, false, null
                ),
                port, op.getId(), "corr-l4-commit"
            );
            assertTrue(committedItem.entryPermitted());
            marketDataHealthService.assertHealthyForEntry(btc);

            // 3. Spin up Instance 2 against the SAME MySQL 8.0.46 DataSource -> MUST fence in STANDBY
            MarketDataProperties noRedisProps = new MarketDataProperties();
            noRedisProps.getRedis().setEnabled(false);
            PaperMarketDataInstanceCoordinator coord2 = PaperMarketDataInstanceCoordinator.createForTesting(
                dataSource, noRedisProps, null, serviceHealthEventRepository, Clock.systemUTC(), true, false
            );
            PaperMarketDataHealthService svc2 = new PaperMarketDataHealthService(
                marketDataHealthRepository, instrumentRepository, serviceHealthEventRepository,
                operationalNotificationService, evidenceCollectionService, coord2, Clock.systemUTC(), 60L
            );

            try {
                assertFalse(coord2.inspectCoordinationStatus().authorizedForEntries());
                MarketDataHealthSummaryResponse standbySummary = svc2.getHealthSummary();
                assertFalse(standbySummary.overallHealthyForEntries());
                assertTrue(standbySummary.safetyBanner() != null && standbySummary.safetyBanner().contains("SINGLE-INSTANCE STANDBY"));
                assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertThrows(BusinessRuleViolationException.class,
                    () -> svc2.assertHealthyForEntry(btc)).getErrorCode());

                // 4. Failover: Instance 1 cleanly steps down; Instance 2 promotes to leader
                //    Persisted HEALTHY state on DB MUST still block entries on svc2 until a fresh observation arrives,
                //    AND duplicate / out-of-order replay DTOs MUST return entryPermitted=false!
                springInstanceCoordinator.releaseLease();

                assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class,
                    () -> svc2.assertHealthyForEntry(btc)).getErrorCode());
                InstrumentFeedHealthItem dupDto = new TransactionTemplate(transactionManager).execute(st ->
                    svc2.recordObservation(
                        new RecordMarketObservationRequest(
                            "BTCUSD", new BigDecimal("50100"), new BigDecimal("50110"), new BigDecimal("50105"),
                            tCommit, null, false, null
                        ),
                        port, op.getId(), "corr-l4-dup-dto"
                    )
                );
                assertFalse(dupDto.entryPermitted());
                assertEquals(PaperFeedHealthStatus.UNKNOWN, dupDto.healthStatus());

                InstrumentFeedHealthItem oooDto = new TransactionTemplate(transactionManager).execute(st ->
                    svc2.recordObservation(
                        new RecordMarketObservationRequest(
                            "BTCUSD", new BigDecimal("49900"), new BigDecimal("49910"), new BigDecimal("49905"),
                            tCommit.minusSeconds(10), null, false, null
                        ),
                        port, op.getId(), "corr-l4-ooo-dto"
                    )
                );
                assertFalse(oooDto.entryPermitted());
                assertEquals(PaperFeedHealthStatus.UNKNOWN, oooDto.healthStatus());

                // While svc2 is active leader, restarting Instance 1 remains fenced as STANDBY
                springInstanceCoordinator.onStartupAcquireLease();
                assertFalse(springInstanceCoordinator.inspectCoordinationStatus().authorizedForEntries());
                assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertThrows(BusinessRuleViolationException.class,
                    () -> marketDataHealthService.assertHealthyForEntry(btc)).getErrorCode());

                // Fresh committed observation on promoted svc2 unlocks BTC cleanly
                InstrumentFeedHealthItem freshSvc2 = new TransactionTemplate(transactionManager).execute(st ->
                    svc2.recordObservation(
                        new RecordMarketObservationRequest(
                            "BTCUSD", new BigDecimal("50200"), new BigDecimal("50210"), new BigDecimal("50205"),
                            Instant.now(), null, false, null
                        ),
                        port, op.getId(), "corr-l4-svc2-ok"
                    )
                );
                assertTrue(freshSvc2.entryPermitted());
                svc2.assertHealthyForEntry(btc);
            } finally {
                coord2.releaseLease();
            }

            // 5. Redis coordination enabled & unavailable MUST fail closed!
            MarketDataProperties failingRedisProps = new MarketDataProperties();
            failingRedisProps.getRedis().setEnabled(true);
            RedisRespTransport deadRedis = new RedisRespTransport() {
                @Override public boolean ping() throws IOException { throw new IOException("Connection refused"); }
                @Override public void setEx(String key, String value, long ttlSeconds) throws IOException { throw new IOException("Connection refused"); }
                @Override public Optional<String> get(String key) throws IOException { throw new IOException("Connection refused"); }
                @Override public long ttlSeconds(String key) throws IOException { throw new IOException("Connection refused"); }
            };
            PaperMarketDataInstanceCoordinator redisFailCoord = PaperMarketDataInstanceCoordinator.createForTesting(
                dataSource, failingRedisProps, deadRedis, serviceHealthEventRepository, Clock.systemUTC(), false, false
            );
            PaperMarketDataHealthService redisFailSvc = new PaperMarketDataHealthService(
                marketDataHealthRepository, instrumentRepository, serviceHealthEventRepository,
                operationalNotificationService, evidenceCollectionService, redisFailCoord, Clock.systemUTC(), 60L
            );
            assertEquals("MARKET_DATA_COORDINATION_UNAVAILABLE", assertThrows(BusinessRuleViolationException.class,
                () -> redisFailSvc.assertHealthyForEntry(btc)).getErrorCode());
            assertFalse(redisFailSvc.getHealthSummary().overallHealthyForEntries());
        } finally {
            // Restore Spring coordinator lease cleanly for subsequent tests
            springInstanceCoordinator.onStartupAcquireLease();
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    @Order(5)
    void low1DirectAndProxiedServiceAuthorizationEliminatesFallbackAndNormalizesReportException() throws Exception {
        UserEntity userA = ensureUser("l1_auth_a", RbacConstants.ROLE_OPERATOR);
        UserEntity userB = ensureUser("l1_auth_b", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("l1_auth_risk", RbacConstants.ROLE_RISK_OFFICER);
        String jwtA = loginJwt("l1_auth_a");
        String portAUuid = createAndSeedPaperPortfolio(jwtA, "L1 Auth Port A", "INR", new BigDecimal("10000.00000000"));
        UUID portAUuidObj = UUID.fromString(portAUuid);

        operationalNotificationService.emitOperationalAlert(
            userB.getId(), "PAPER_EMERGENCY_CLOSE", OperationalAlertSeverity.WARNING,
            "L1_TEST", "Alert B", "Scoped alert", Map.of("k", "v"), "l1-b-1", "corr-l1-1", null, null, null
        );

        // Unwrap underlying raw target of PaperEvidenceCollectionService & PaperOperationalNotificationService
        // to prove even unproxied direct Java calls cannot bypass auth with null/anonymous/empty authorities!
        PaperEvidenceCollectionService unproxiedEvidence = unwrapTarget(evidenceCollectionService, PaperEvidenceCollectionService.class);
        PaperOperationalNotificationService unproxiedNotif = unwrapTarget(operationalNotificationService, PaperOperationalNotificationService.class);

        // 1. Null authentication -> Spring proxy throws AuthenticationCredentialsNotFoundException; unproxied throws UNAUTHENTICATED
        SecurityContextHolder.clearContext();
        assertThrows(AuthenticationCredentialsNotFoundException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));
        assertThrows(UnauthorizedOperationException.class, () ->
            unproxiedEvidence.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));
        assertThrows(UnauthorizedOperationException.class, () ->
            unproxiedNotif.listRecentDispatches(userB.getId(), 0, 10));

        // 2. Anonymous authentication (ROLE_ANONYMOUS) -> NEVER implies AUDIT_READ!
        SecurityContextHolder.getContext().setAuthentication(
            new AnonymousAuthenticationToken("anon-key", "anonymousUser", List.of(new SimpleGrantedAuthority("ROLE_ANONYMOUS")))
        );
        assertThrows(AccessDeniedException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));
        assertThrows(UnauthorizedOperationException.class, () ->
            unproxiedEvidence.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));
        assertThrows(UnauthorizedOperationException.class, () ->
            unproxiedNotif.listRecentDispatches(userB.getId(), 0, 10));

        // 3. Authenticated user with EMPTY authorities -> NEVER implies AUDIT_READ!
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(userB.getId(), "N/A", List.of())
        );
        assertThrows(AccessDeniedException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));
        assertThrows(UnauthorizedOperationException.class, () ->
            unproxiedEvidence.listPortfolioEvidence(portAUuidObj, null, userA.getId(), true, 0, 10));

        // 4. Non-owner without AUDIT_READ denied; owner allowed; non-owner with AUDIT_READ allowed
        authenticateUser(userB, List.of(RbacConstants.PERM_PAPER_READ));
        assertThrows(UnauthorizedOperationException.class, () ->
            evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userB.getId(), true, 0, 10));
        authenticateUser(userA, List.of(RbacConstants.PERM_PAPER_READ));
        assertNotNull(evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, userA.getId(), false, 0, 10));
        authenticateUser(riskOfficer, List.of(RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_AUDIT_READ));
        assertNotNull(evidenceCollectionService.listPortfolioEvidence(portAUuidObj, null, riskOfficer.getId(), true, 0, 10));
        assertNotNull(operationalNotificationService.listRecentDispatches(userB.getId(), 0, 10));

        // 5. listPortfolioReports on LIVE scope throws consistent BusinessRuleViolationException(PAPER_SCOPE_REQUIRED)
        PortfolioEntity livePort = new TransactionTemplate(transactionManager).execute(st -> {
            ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
            ExchangeAccountEntity acct = new ExchangeAccountEntity();
            acct.setExternalUuid(UuidV7Generator.generate());
            acct.setUser(userA);
            acct.setExchange(delta);
            acct.setAccountLabel("l1-live-scope-acct");
            acct.setEnvironmentMode(EnvironmentMode.SANDBOX);
            acct.setConnectionStatus(ExchangeConnectionStatus.DISCONNECTED);
            acct.setLiveTradingEnabled(Boolean.FALSE);
            acct.setWithdrawalsDisabledVerified(Boolean.TRUE);
            acct = exchangeAccountRepository.saveAndFlush(acct);

            PortfolioEntity p = new PortfolioEntity();
            p.setExternalUuid(UuidV7Generator.generate());
            p.setUser(userA);
            p.setExchangeAccount(acct);
            p.setAccountScope(AccountScope.LIVE);
            p.setPortfolioName("L1 Live Scope Check");
            p.setReportingCurrency("USD");
            p.setIsActive(Boolean.TRUE);
            return portfolioRepository.saveAndFlush(p);
        });
        assertEquals("PAPER_SCOPE_REQUIRED", assertThrows(BusinessRuleViolationException.class, () ->
            evidenceCollectionService.listPortfolioReports(
                livePort.getExternalUuid(), PaperReportType.DAILY, riskOfficer.getId(), true, 0, 10
            )).getErrorCode());
    }

    @SuppressWarnings("unchecked")
    private static <T> T unwrapTarget(T bean, Class<T> targetClass) throws Exception {
        if (org.springframework.aop.support.AopUtils.isAopProxy(bean)
            && bean instanceof org.springframework.aop.framework.Advised advised) {
            return (T) advised.getTargetSource().getTarget();
        }
        return bean;
    }

    private static void awaitLatch(CountDownLatch latch) {
        try {
            if (!latch.await(15, TimeUnit.SECONDS)) {
                throw new IllegalStateException("Timed out waiting on concurrency latch.");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ie);
        }
    }

    private static RiskEntryEvaluationRequest riskReq(
        String portUuid, String svUuid, String instUuid, String specUuid,
        String entryPrice, String stopPrice, String qty, String idempKey
    ) {
        return new RiskEntryEvaluationRequest(
            portUuid, AccountScope.PAPER, svUuid, instUuid, specUuid, false,
            TradeSide.LONG, new BigDecimal(entryPrice), new BigDecimal(stopPrice),
            new BigDecimal(qty), new BigDecimal("5.0000"), BigDecimal.ZERO, BigDecimal.ZERO,
            idempKey, true, "L3_PREC_RISK"
        );
    }

    private EmergencyStopEventEntity saveActiveStop(
        PortfolioEntity portfolio, UserEntity actor, EmergencyStopScope scope, Instant triggeredAtUtc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            EmergencyStopEventEntity stop = new EmergencyStopEventEntity();
            stop.setExternalUuid(UuidV7Generator.generate());
            stop.setPortfolio(portfolio);
            stop.setTriggeredByUser(actor);
            stop.setTriggerSource(EmergencyStopTriggerSource.MANUAL_OPERATOR);
            stop.setScope(scope);
            stop.setIsActive(Boolean.TRUE);
            stop.setCancelledOrdersCount(0);
            stop.setReason("Phase 16.4.3.14 test emergency stop");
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
            v.setSpecSha256("b".repeat(64));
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
            sess.setConfigSnapshotJson("{\"remediation14\":true}");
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

    private ExchangeContractSpecEntity ensureValidBtcSpec(ExchangeEntity exchange, InstrumentEntity btc) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            List<ExchangeContractSpecEntity> existing = contractSpecRepository
                .findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(exchange.getId(), btc.getId());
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
            return saveSpecWithMetadata(exchange, btc, "BTCUSD", 27L, "live", "operational", true);
        });
    }

    private ExchangeContractSpecEntity saveSpecWithMetadata(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        String exSym,
        Long productId,
        String productState,
        String tradingStatus,
        boolean verified
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            ExchangeContractSpecEntity sp = new ExchangeContractSpecEntity();
            sp.setExternalUuid(UuidV7Generator.generate());
            sp.setExchange(exchange);
            sp.setInstrument(instrument);
            sp.setExchangeSymbol(exSym);
            sp.setExchangeProductId(productId);
            sp.setProductState(productState);
            sp.setTradingStatus(tradingStatus);
            sp.setContractType(ContractType.LINEAR);
            sp.setBaseCurrency("BTC");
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
            sp.setSpecVerified(verified);
            sp.setEffectiveFromUtc(
                Instant.now().minusSeconds(3600L + SPEC_SEQ.incrementAndGet()).truncatedTo(ChronoUnit.MICROS)
            );
            return contractSpecRepository.saveAndFlush(sp);
        });
    }

    private static void authenticateUser(UserEntity user, List<String> authorities) {
        var granted = authorities.stream().map(SimpleGrantedAuthority::new).toList();
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(
                new AuthenticatedUserPrincipal(user.getId(), user.getExternalUuid(), user.getUsername(), null, granted),
                "N/A",
                granted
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
