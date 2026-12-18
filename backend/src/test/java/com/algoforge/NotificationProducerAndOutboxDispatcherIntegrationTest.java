package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.NotificationDispatchProperties;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.DeploymentAuditAction;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.EmergencyStopTriggerSource;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.MarketDataSourceType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.NotificationDeliveryChannel;
import com.algoforge.enums.NotificationDeliveryStatus;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.SecurityEventOutcome;
import com.algoforge.enums.SecurityEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.SystemEventSeverity;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.SystemEventRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.service.audit.SecurityAuditService;
import com.algoforge.service.audit.StrategyDeploymentAuditService;
import com.algoforge.service.audit.dto.AuditAndMonitoringDtos.RecordStrategyDeploymentAuditCommand;
import com.algoforge.service.execution.paper.PaperExecutionSimulator;
import com.algoforge.service.execution.paper.PaperFillService;
import com.algoforge.service.execution.paper.PaperOrderService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.MarkPaperOrderAmbiguousRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderFillResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperTradingSessionResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatePaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.StartPaperTradingSessionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperExitRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.notification.NotificationDeliveryTransport;
import com.algoforge.service.notification.NotificationOutboxDispatchScheduler;
import com.algoforge.service.notification.NotificationOutboxDispatcher;
import com.algoforge.service.notification.NotificationOutboxDispatcher.DispatchBatchSummary;
import com.algoforge.service.notification.NotificationPreferenceService;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.UnavailableWebSocketNotificationTransport;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceUpsertRequest;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.portfolio.PortfolioAccountService;
import com.algoforge.service.portfolio.PortfolioLedgerService;
import com.algoforge.service.portfolio.dto.PortfolioDtos.CreatePortfolioRequest;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PortfolioResponse;
import com.algoforge.service.portfolio.dto.PortfolioDtos.PostPortfolioTransactionRequest;
import com.algoforge.service.research.ResearchExecutionCallbackService;
import com.algoforge.service.risk.EmergencyStopService;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.RiskConfigurationService;
import com.algoforge.service.risk.dto.RiskDtos.InitializePaperRiskProfileRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskConfigurationResponse;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import com.algoforge.service.risk.dto.RiskDtos.TriggerEmergencyStopRequest;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiFunction;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated disposable MySQL 8.0.46 (Flyway V1-V13) integration tests for Phase 16.4.2.9.2.5:
 * transactional notification producers (Risk, Paper Trading, Strategy/Research, Security),
 * atomic NOTIFICATION_DISPATCH outbox persistence and rollback, isolated SKIP LOCKED claiming,
 * concurrency safety, bounded retry/backoff/FAILED transitions, secret redaction,
 * crash/replay idempotency, preference filtering, and disabled-by-default scheduler safety.
 */
@SpringBootTest(classes = {
    AlgoForgeApplication.class,
    NotificationProducerAndOutboxDispatcherIntegrationTest.TestTransportConfig.class
})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationProducerAndOutboxDispatcherIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_prod_disp_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;

    @Autowired private ApplicationContext applicationContext;
    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private PasswordEncoder passwordEncoder;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository deploymentRecordRepository;
    @Autowired private ResearchExperimentRepository experimentRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationDeliveryAttemptRepository deliveryAttemptRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private SystemEventRepository systemEventRepository;
    @Autowired private com.algoforge.repository.PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private com.algoforge.service.execution.paper.PaperMarketDataHealthService marketDataHealthService;

    @Autowired private NotificationService notificationService;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private NotificationOutboxDispatcher outboxDispatcher;
    @Autowired private NotificationDispatchProperties dispatchProperties;
    @Autowired private ControllableNotificationTransport controllableTransport;

    @Autowired private PortfolioAccountService portfolioAccountService;
    @Autowired private PortfolioLedgerService portfolioLedgerService;
    @Autowired private RiskConfigurationService riskConfigurationService;
    @Autowired private PortfolioRiskManager portfolioRiskManager;
    @Autowired private EmergencyStopService emergencyStopService;
    @Autowired private PaperTradingService paperTradingService;
    @Autowired private PaperOrderService paperOrderService;
    @Autowired private PaperExecutionSimulator paperExecutionSimulator;
    @Autowired private PaperFillService paperFillService;
    @Autowired private StrategyDeploymentAuditService deploymentAuditService;
    @Autowired private ResearchExecutionCallbackService researchCallbackService;
    @Autowired private SecurityAuditService securityAuditService;

    @TestConfiguration
    static class TestTransportConfig {
        @Bean
        @Primary
        ControllableNotificationTransport controllableNotificationTransport(
            UnavailableWebSocketNotificationTransport unavailableTransport
        ) {
            return new ControllableNotificationTransport(unavailableTransport);
        }
    }

    static class ControllableNotificationTransport implements NotificationDeliveryTransport {

        private final UnavailableWebSocketNotificationTransport fallbackOffline;
        private final AtomicReference<BiFunction<NotificationResponse, NotificationDeliveryEligibility, NotificationDeliveryResult>> handler;
        private final AtomicInteger invocationCount = new AtomicInteger(0);
        private final Set<UUID> deliveredNotificationUuids = ConcurrentHashMap.newKeySet();

        ControllableNotificationTransport(UnavailableWebSocketNotificationTransport fallbackOffline) {
            this.fallbackOffline = fallbackOffline;
            this.handler = new AtomicReference<>(fallbackOffline::deliver);
        }

        void useOfflineDefault() {
            handler.set(fallbackOffline::deliver);
            resetCounters();
        }

        void useCustom(BiFunction<NotificationResponse, NotificationDeliveryEligibility, NotificationDeliveryResult> fn) {
            handler.set(fn);
        }

        void resetCounters() {
            invocationCount.set(0);
            deliveredNotificationUuids.clear();
        }

        int getInvocationCount() {
            return invocationCount.get();
        }

        Set<UUID> getDeliveredNotificationUuids() {
            return Set.copyOf(deliveredNotificationUuids);
        }

        @Override
        public NotificationDeliveryResult deliver(
            NotificationResponse notification,
            NotificationDeliveryEligibility eligibility
        ) {
            invocationCount.incrementAndGet();
            NotificationDeliveryResult res = handler.get().apply(notification, eligibility);
            if (res != null && res.outcome() == NotificationDeliveryOutcome.DELIVERED) {
                deliveredNotificationUuids.add(notification.externalUuid());
            }
            return res;
        }
    }

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        tempRoot = Files.createTempDirectory("algoforge-mysql-p5-");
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

        Runtime.getRuntime().addShutdownHook(
            new Thread(NotificationProducerAndOutboxDispatcherIntegrationTest::cleanupDisposableMySql)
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
        String runtimeUrl = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> runtimeUrl);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "16");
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
        registry.add("algoforge.notifications.dispatch.scheduler-enabled", () -> "false");
        registry.add("algoforge.notifications.dispatch.max-retries", () -> "3");
        registry.add("algoforge.notifications.dispatch.initial-backoff-ms", () -> "400");
        registry.add("algoforge.notifications.dispatch.max-backoff-ms", () -> "2000");
        registry.add("algoforge.notifications.dispatch.batch-size", () -> "20");
    }

    @AfterEach
    void resetContextAndTransport() {
        SecurityContextHolder.clearContext();
        controllableTransport.useOfflineDefault();
    }

    @Test
    void schedulerDisabledByDefaultAndSingleProcessNonOverlapGuardPreventsConcurrentRuns() {
        assertFalse(dispatchProperties.isSchedulerEnabled());
        assertTrue(applicationContext.getBeansOfType(NotificationOutboxDispatchScheduler.class).isEmpty());
        assertEquals(NotificationDispatchProperties.MAX_ALLOWED_BATCH_SIZE, new NotificationDispatchProperties() {{
            setBatchSize(999);
        }}.effectiveBatchSize());
        assertEquals(NotificationDispatchProperties.MAX_DATABASE_RETRY_LIMIT, new NotificationDispatchProperties() {{
            setMaxRetries(999);
        }}.effectiveMaxRetries());

        // Verify scheduler overlap guard safely skips re-entrant calls within one JVM process
        AtomicInteger entered = new AtomicInteger(0);
        CountDownLatch insideDispatcher = new CountDownLatch(1);
        CountDownLatch releaseDispatcher = new CountDownLatch(1);
        NotificationOutboxDispatcher slowDispatcher = new NotificationOutboxDispatcher(
            outboxEventRepository,
            notificationRepository,
            deliveryAttemptRepository,
            preferenceService,
            controllableTransport,
            applicationContext.getBean(com.algoforge.service.audit.SystemMonitoringService.class),
            dispatchProperties,
            transactionManager,
            applicationContext.getBean(java.time.Clock.class)
        ) {
            @Override
            public DispatchBatchSummary dispatchPendingBatch() {
                entered.incrementAndGet();
                insideDispatcher.countDown();
                try {
                    assertTrue(releaseDispatcher.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException ex) {
                    Thread.currentThread().interrupt();
                }
                return new DispatchBatchSummary(0, 0, 0, 0, 0, 0, 0);
            }
        };

        NotificationOutboxDispatchScheduler scheduler = new NotificationOutboxDispatchScheduler(slowDispatcher);
        Thread worker = new Thread(scheduler::pollAndDispatch);
        worker.start();
        try {
            assertTrue(insideDispatcher.await(5, TimeUnit.SECONDS));
            scheduler.pollAndDispatch(); // Must skip cleanly while worker is inside dispatchPendingBatch()
            assertEquals(1, entered.get());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        } finally {
            releaseDispatcher.countDown();
            try {
                worker.join(5000);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    @Test
    void verifiesTransactionalProducersRollbackIsolationConcurrencyRetriesAndOfflinePersistence() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", conn.getCatalog());
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
        }

        UserEntity op = createUserWithRole("op_prod", RbacConstants.ROLE_OPERATOR);
        UserEntity secondUser = createUserWithRole("op_sec_user", RbacConstants.ROLE_OPERATOR);
        List<GrantedAuthority> opAuths = authoritiesFor(
            RbacConstants.PERM_PORTFOLIO_READ,
            RbacConstants.PERM_RISK_READ,
            RbacConstants.PERM_RISK_EDIT,
            RbacConstants.PERM_KILL_SWITCH_TRIGGER,
            RbacConstants.PERM_PAPER_READ,
            RbacConstants.PERM_PAPER_TRADE_EXECUTE,
            RbacConstants.PERM_STRATEGY_READ,
            RbacConstants.PERM_STRATEGY_WRITE,
            RbacConstants.PERM_STRATEGY_DEPLOY_PAPER
        );
        authenticate(op, opAuths);

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeContractSpecEntity btcSpec = ensureContractSpec(delta, btc);
        seedHealthyFeed(btc, "BTC", new BigDecimal("50000.00000000"));
        StrategyVersionEntity strategyVer = createStrategyVersion(op, "p5-strat", StrategyLifecycleState.PAPER_TRADING);

        PortfolioResponse portRes = portfolioAccountService.createPortfolio(
            new CreatePortfolioRequest(AccountScope.PAPER, "Producer Test Paper", "USDT", null),
            op.getId(),
            opAuths,
            "127.0.0.1",
            "corr-setup-port"
        );
        UUID portfolioUuid = UUID.fromString(portRes.externalUuid());
        Instant istMidnight = LocalDate.now(ZoneId.of("Asia/Kolkata")).atStartOfDay(ZoneId.of("Asia/Kolkata")).toInstant();
        portfolioLedgerService.postTransaction(
            portfolioUuid,
            new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                "seed-p5-10k",
                PortfolioTransactionEntryType.DEPOSIT,
                "USDT",
                new BigDecimal("10000.00000000"),
                BigDecimal.ZERO,
                null,
                "MANUAL_ADJUSTMENT",
                1L,
                istMidnight.minusSeconds(3600)
            ),
            op.getId(),
            opAuths,
            "127.0.0.1",
            "corr-seed-10k"
        );

        RiskConfigurationResponse riskCfg = riskConfigurationService.initializePaperSimulationDefaults(
            op.getId(),
            new InitializePaperRiskProfileRequest("P5_DEFAULT", "Phase 5 Policy", "Initialize paper defaults"),
            op.getId(),
            "127.0.0.1",
            "corr-init-risk"
        );

        // ---------------------------------------------------------------------
        // 1. Risk event (portfolio risk limit breach) creates notification & NOTIFICATION_DISPATCH atomically
        // ---------------------------------------------------------------------
        RiskEvaluationDecision limitRejected = portfolioRiskManager.evaluateEntry(
            new RiskEntryEvaluationRequest(
                portRes.externalUuid(),
                AccountScope.PAPER,
                strategyVer.getExternalUuid().toString(),
                btc.getExternalUuid().toString(),
                btcSpec.getExternalUuid().toString(),
                false,
                TradeSide.LONG,
                new BigDecimal("50000.00000000"),
                new BigDecimal("49000.00000000"),
                new BigDecimal("1.000000000000"), // $1,000 SL risk > $50 max risk budget
                new BigDecimal("10.0000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "risk-limit-req-1",
                true,
                "P5_DEFAULT"
            ),
            op.getId(),
            opAuths,
            "127.0.0.1",
            "corr-risk-limit-1"
        );
        assertFalse(limitRejected.allowed());
        List<NotificationResponse> opNotifsAfterLimit = notificationService.getUserFeed(
            op.getId(), null, null, PageRequest.of(0, 20)
        ).items();
        assertEquals(1, opNotifsAfterLimit.size());
        NotificationResponse limitNotif = opNotifsAfterLimit.get(0);
        assertEquals("RISK_LIMIT_BREACH", limitNotif.templateCode());
        assertEquals("corr-risk-limit-1", limitNotif.correlationId());
        assertNotNull(limitNotif.riskEventUuid());
        Long limitNotifDbId = notificationRepository.findByExternalUuid(limitNotif.externalUuid()).orElseThrow().getId();

        List<OutboxEventEntity> limitOutbox = outboxEventRepository.findByCorrelationId("corr-risk-limit-1");
        assertEquals(1, limitOutbox.size());
        assertEquals(NotificationService.AGGREGATE_NOTIFICATION_DISPATCH, limitOutbox.get(0).getAggregateType());
        assertEquals(OutboxPublishStatus.PENDING, limitOutbox.get(0).getPublishStatus());
        assertEquals(limitNotifDbId, limitOutbox.get(0).getAggregateId());

        // Daily loss limit reached (>= 2% daily realized loss today) creates daily loss breach + auto stop
        PortfolioEntity portfolioEntity = portfolioRepository.findByExternalUuid(portfolioUuid).orElseThrow();
        portfolioLedgerService.postTransaction(
            portfolioUuid,
            new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                "loss-p5-daily-2pct",
                PortfolioTransactionEntryType.REALIZED_GROSS_PNL,
                "USDT",
                new BigDecimal("-220.00000000"),
                BigDecimal.ZERO,
                null,
                "MANUAL_ADJUSTMENT",
                2L,
                istMidnight.plusSeconds(60)
            ),
            op.getId(),
            opAuths,
            "127.0.0.1",
            "corr-daily-loss-post"
        );
        RiskEvaluationDecision dailyRejected = portfolioRiskManager.evaluateEntry(
            new RiskEntryEvaluationRequest(
                portRes.externalUuid(),
                AccountScope.PAPER,
                strategyVer.getExternalUuid().toString(),
                btc.getExternalUuid().toString(),
                btcSpec.getExternalUuid().toString(),
                false,
                TradeSide.LONG,
                new BigDecimal("50000.00000000"),
                new BigDecimal("49900.00000000"),
                new BigDecimal("0.010000000000"),
                new BigDecimal("5.0000"),
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "risk-daily-req-1",
                false,
                "P5_DEFAULT"
            ),
            op.getId(),
            opAuths,
            "127.0.0.1",
            "corr-daily-loss-1"
        );
        assertFalse(dailyRejected.allowed());
        assertTrue(dailyRejected.dailyBlockActive());
        List<OutboxEventEntity> dailyOutbox = outboxEventRepository.findByCorrelationId("corr-daily-loss-1");
        assertTrue(dailyOutbox.stream().anyMatch(o -> "NOTIFICATION_DISPATCH".equals(o.getAggregateType())));
        assertTrue(dailyOutbox.stream().anyMatch(o -> "EMERGENCY_EXECUTION_CONTROL".equals(o.getAggregateType())));

        // Clear daily lock isn't required for manual kill switch trigger test; manual stop activates RISK_KILL_SWITCH
        emergencyStopService.triggerEmergencyStop(
            new TriggerEmergencyStopRequest(
                portRes.externalUuid(),
                EmergencyStopScope.PORTFOLIO,
                EmergencyStopTriggerSource.MANUAL_OPERATOR,
                "Manual operator emergency halt check"
            ),
            op.getId(),
            "127.0.0.1",
            "corr-kill-manual-1"
        );
        assertTrue(
            notificationService.getUserFeed(op.getId(), null, null, PageRequest.of(0, 20)).items()
                .stream()
                .anyMatch(n -> "RISK_KILL_SWITCH".equals(n.templateCode())
                    && "corr-kill-manual-1".equals(n.correlationId()))
        );

        // Create clean second paper portfolio + user for Paper Fill / Unknown / Close tests without stop lock
        authenticate(secondUser, opAuths);
        PortfolioResponse paper2 = portfolioAccountService.createPortfolio(
            new CreatePortfolioRequest(AccountScope.PAPER, "Clean Paper Exec", "USDT", null),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-create"
        );
        UUID p2Uuid = UUID.fromString(paper2.externalUuid());
        portfolioLedgerService.postTransaction(
            p2Uuid,
            new PostPortfolioTransactionRequest(
                AccountScope.PAPER,
                "seed-p2-10k",
                PortfolioTransactionEntryType.DEPOSIT,
                "USDT",
                new BigDecimal("10000.00000000"),
                BigDecimal.ZERO,
                null,
                "MANUAL_ADJUSTMENT",
                1L,
                Instant.now().minusSeconds(120)
            ),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-seed"
        );
        RiskConfigurationResponse p2RiskCfg = riskConfigurationService.initializePaperSimulationDefaults(
            secondUser.getId(),
            new InitializePaperRiskProfileRequest("P5_P2", "P2 Policy", "Initialize paper defaults"),
            secondUser.getId(),
            "127.0.0.1",
            "corr-p2-risk"
        );
        StrategyVersionEntity p2StratVer = createStrategyVersion(secondUser, "p2-strat", StrategyLifecycleState.PAPER_TRADING);

        PaperTradingSessionResponse session = paperTradingService.startSession(
            new StartPaperTradingSessionRequest(
                paper2.externalUuid(),
                p2StratVer.getExternalUuid().toString(),
                p2RiskCfg.externalUuid(),
                new BigDecimal("5.0000"),
                new BigDecimal("0.5000")
            ),
            secondUser.getId(),
            "127.0.0.1",
            "corr-p2-sess"
        );

        // ---------------------------------------------------------------------
        // 2. Paper fill creates ONE notification (and UNKNOWN recovery & EXIT close create their notifications)
        // ---------------------------------------------------------------------
        Instant obsTime = Instant.now().minusSeconds(2);
        SimulatedMarketObservationInput obs = new SimulatedMarketObservationInput(
            new BigDecimal("49995.00000000"),
            new BigDecimal("50005.00000000"),
            new BigDecimal("50000.00000000"),
            new BigDecimal("5.000000000000"),
            obsTime
        );
        SimulationCostAssumptionsInput costs = new SimulationCostAssumptionsInput(
            new BigDecimal("5.000000"),
            new BigDecimal("1.000000"),
            FeeRole.TAKER
        );
        PaperOrderResponse entryOrder = paperTradingService.submitEntrySignal(
            new SubmitPaperEntryRequest(
                session.externalUuid(),
                btc.getExternalUuid().toString(),
                btcSpec.getExternalUuid().toString(),
                TradeSide.LONG,
                OrderType.MARKET,
                new BigDecimal("0.050000000000"),
                new BigDecimal("50005.00000000"),
                new BigDecimal("49600.00000000"), // $2,500 notional <= 40% cap, $20.25 SL risk <= $50 budget
                "entry-p5-1",
                obs,
                costs,
                "P5_P2"
            ),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-entry"
        );

        long notifBeforeFill = notificationRepository.findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDescIdDesc(
            secondUser.getId(), PageRequest.of(0, 50)
        ).getTotalElements();
        assertEquals(0L, notifBeforeFill);

        SimulatedMarketObservationInput fillObs = new SimulatedMarketObservationInput(
            new BigDecimal("49995.00000000"),
            new BigDecimal("50005.00000000"),
            new BigDecimal("50000.00000000"),
            new BigDecimal("5.000000000000"),
            Instant.now()
        );
        PaperOrderFillResponse fillRes = paperExecutionSimulator.simulateExecution(
            UUID.fromString(entryOrder.externalUuid()),
            new SimulatePaperOrderRequest("fill-p5-1", null, fillObs, costs),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-fill-1"
        );
        assertNotNull(fillRes);

        // Replay same fill idempotency key -> still strictly 1 notification
        paperExecutionSimulator.simulateExecution(
            UUID.fromString(entryOrder.externalUuid()),
            new SimulatePaperOrderRequest("fill-p5-1", null, fillObs, costs),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-fill-replay"
        );

        List<NotificationResponse> afterEntryFillNotifs = notificationService.getUserFeed(
            secondUser.getId(), null, null, PageRequest.of(0, 50)
        ).items();
        assertEquals(1, afterEntryFillNotifs.size());
        assertEquals("PAPER_FILL", afterEntryFillNotifs.get(0).templateCode());
        assertEquals("corr-p2-fill-1", afterEntryFillNotifs.get(0).correlationId());

        // Mark an open exit order UNKNOWN -> PAPER_ORDER_UNKNOWN + close exit order -> PAPER_POSITION_CLOSED
        String openPositionUuid = fillRes.positionUuid();
        PaperOrderResponse unknownCandidate = paperTradingService.submitExitOrder(
            new SubmitPaperExitRequest(
                openPositionUuid,
                OrderType.LIMIT,
                new BigDecimal("0.020000000000"),
                new BigDecimal("51000.00000000"),
                "exit-unknown-1",
                obs
            ),
            secondUser.getId(),
            "127.0.0.1",
            "corr-p2-exit-unk"
        );
        paperOrderService.markOrderAmbiguousUnknown(
            UUID.fromString(unknownCandidate.externalUuid()),
            new MarkPaperOrderAmbiguousRequest("Simulated socket disconnect during exit"),
            secondUser.getId(),
            "127.0.0.1",
            "corr-p2-mark-unk"
        );
        // Submit a full closing exit order for the open position using simulateExecution
        PaperOrderResponse closingExitOrder = paperTradingService.submitExitOrder(
            new SubmitPaperExitRequest(
                openPositionUuid,
                OrderType.MARKET,
                new BigDecimal("0.050000000000"),
                new BigDecimal("50500.00000000"),
                "exit-close-all",
                obs
            ),
            secondUser.getId(),
            "127.0.0.1",
            "corr-p2-exit-close"
        );
        SimulatedMarketObservationInput exitFillObs = new SimulatedMarketObservationInput(
            new BigDecimal("50495.00000000"),
            new BigDecimal("50505.00000000"),
            new BigDecimal("50500.00000000"),
            new BigDecimal("5.000000000000"),
            Instant.now()
        );
        paperExecutionSimulator.simulateExecution(
            UUID.fromString(closingExitOrder.externalUuid()),
            new SimulatePaperOrderRequest("fill-exit-close", null, exitFillObs, costs),
            secondUser.getId(),
            opAuths,
            "127.0.0.1",
            "corr-p2-fill-close"
        );

        List<String> secondUserTemplates = notificationService.getUserFeed(
            secondUser.getId(), null, null, PageRequest.of(0, 50)
        ).items().stream().map(NotificationResponse::templateCode).toList();
        assertTrue(secondUserTemplates.contains("PAPER_FILL"));
        assertTrue(secondUserTemplates.contains("PAPER_ORDER_UNKNOWN"));
        assertTrue(secondUserTemplates.contains("PAPER_POSITION_CLOSED"));

        // ---------------------------------------------------------------------
        // Strategy deployment failure, Research validation failure, and High-severity Security event
        // ---------------------------------------------------------------------
        StrategyDeploymentRecordEntity deployRec = new StrategyDeploymentRecordEntity();
        deployRec.setExternalUuid(UuidV7Generator.generate());
        deployRec.setStrategyVersion(p2StratVer);
        deployRec.setRequestedBy(secondUser);
        deployRec.setTargetMode(DeploymentTargetMode.PAPER);
        deployRec.setDeploymentStatus(DeploymentStatus.REJECTED);
        deployRec = deploymentRecordRepository.saveAndFlush(deployRec);

        deploymentAuditService.recordDeploymentAudit(new RecordStrategyDeploymentAuditCommand(
            p2StratVer.getExternalUuid(),
            deployRec.getExternalUuid(),
            secondUser.getId(),
            DeploymentAuditAction.REJECTED,
            false,
            "Deployment rejected due to missing gate approval",
            "127.0.0.1",
            "corr-deploy-rej"
        ));

        MarketDataSourceEntity mds = ensureMarketDataSource();
        ResearchExperimentEntity exp = new ResearchExperimentEntity();
        exp.setExternalUuid(UuidV7Generator.generate());
        exp.setUser(secondUser);
        exp.setInstrument(btc);
        exp.setMarketDataSource(mds);
        exp.setStrategyVersion(p2StratVer);
        exp.setTitle("Validation Check");
        exp.setTimeframe("15m");
        exp.setDateFromUtc(Instant.now().minus(10, ChronoUnit.DAYS));
        exp.setDateToUtc(Instant.now().minus(1, ChronoUnit.DAYS));
        exp.setFeatureConfigJson("{\"features\":[]}");
        exp.setStatus(AsyncJobStatus.RUNNING);
        exp = experimentRepository.saveAndFlush(exp);

        SecurityContextHolder.clearContext(); // Internal worker transition
        researchCallbackService.recordFailure(exp.getExternalUuid(), "worker-1", "Out-of-sample sharpe below threshold", "corr-res-fail");

        securityAuditService.recordSecurityAndAudit(
            secondUser,
            AuditActorType.SYSTEM,
            null,
            "REFRESH_TOKEN_REUSE_DETECTED",
            SecurityEventSeverity.CRITICAL,
            SecurityEventOutcome.BLOCKED,
            "RefreshTokenFamily",
            "fam-123",
            "Refresh token reuse detected",
            null,
            Map.of("family", "fam-123"),
            "127.0.0.1",
            "corr-sec-crit"
        );

        List<String> allSecondUserTemplates = notificationService.getUserFeed(
            secondUser.getId(), null, null, PageRequest.of(0, 50)
        ).items().stream().map(NotificationResponse::templateCode).toList();
        assertTrue(allSecondUserTemplates.contains("STRATEGY_DEPLOYMENT_FAILED"));
        assertTrue(allSecondUserTemplates.contains("STRATEGY_VALIDATION_FAILED"));
        assertTrue(allSecondUserTemplates.contains("AUTH_SECURITY_ALERT"));

        // ---------------------------------------------------------------------
        // 3. Duplicate event does not duplicate notification or NOTIFICATION_DISPATCH outbox
        // ---------------------------------------------------------------------
        String dupKey = "dup-test-event-1";
        NotificationResponse firstDup = notificationService.createNotification(new CreateNotificationCommand(
            op.getId(), "RISK_LIMIT_BREACH", null, "RISK", null, null, null, null,
            dupKey, "corr-dup-1", null, null, null, null, null
        ));
        NotificationResponse secondDup = notificationService.createNotification(new CreateNotificationCommand(
            op.getId(), "RISK_LIMIT_BREACH", null, "RISK", null, null, null, null,
            dupKey, "corr-dup-1", null, null, null, null, null
        ));
        assertEquals(firstDup.externalUuid(), secondDup.externalUuid());
        assertEquals(1, outboxEventRepository.findByCorrelationId("corr-dup-1").size());

        // ---------------------------------------------------------------------
        // 4. Transaction rollback leaves neither NotificationEntity nor OutboxEventEntity behind
        // ---------------------------------------------------------------------
        long notifsBeforeRollback = notificationRepository.count();
        long outboxBeforeRollback = outboxEventRepository.count();
        TransactionTemplate txTemplate = new TransactionTemplate(transactionManager);
        assertThrows(IllegalStateException.class, () -> txTemplate.executeWithoutResult(status -> {
            notificationService.createNotification(new CreateNotificationCommand(
                op.getId(), "RISK_KILL_SWITCH", null, "RISK", null, null, null, null,
                "rollback-key-1", "corr-rollback-1", null, null, null, null, null
            ));
            throw new IllegalStateException("Simulated business failure after enqueue");
        }));
        assertEquals(notifsBeforeRollback, notificationRepository.count());
        assertEquals(outboxBeforeRollback, outboxEventRepository.count());
        assertTrue(notificationRepository.findByUser_IdAndIdempotencyKey(op.getId(), "rollback-key-1").isEmpty());
        assertTrue(outboxEventRepository.findByCorrelationId("corr-rollback-1").isEmpty());

        // ---------------------------------------------------------------------
        // 5, 6 & 11. Dispatcher claims ONLY NOTIFICATION_DISPATCH, leaves Risk/Paper outbox rows
        //            untouched, and when transport is unavailable preserves inbox & records DROPPED_OFFLINE
        // ---------------------------------------------------------------------
        OutboxEventEntity riskResRow = saveDomainOutbox("RISK_RESERVATION", 9001L, "RISK_ENTRY_RESERVED", "dom-risk-res", OutboxPublishStatus.PENDING);
        OutboxEventEntity emgCtrlRow = saveDomainOutbox("EMERGENCY_EXECUTION_CONTROL", 9002L, "EMERGENCY_CANCEL_REQUESTED", "dom-emg-ctrl", OutboxPublishStatus.PENDING);
        OutboxEventEntity paperRecRow = saveDomainOutbox("PAPER_ORDER_RECOVERY", 9003L, "UNKNOWN_AMBIGUOUS_EXECUTION", "dom-paper-rec", OutboxPublishStatus.PENDING);
        OutboxEventEntity paperFillIdempRow = saveDomainOutbox("PAPER_FILL_IDEMPOTENCY", 9004L, "PAPER_FILL_RECORDED", "dom-paper-fill", OutboxPublishStatus.PUBLISHED);

        controllableTransport.useOfflineDefault();
        DispatchBatchSummary offlineSummary = outboxDispatcher.dispatchPendingBatch(100);
        assertTrue(offlineSummary.claimedCount() >= 8);
        assertEquals(0, offlineSummary.deliveredCount());
        assertEquals(offlineSummary.claimedCount(), offlineSummary.droppedOfflineCount());

        // Persistent inbox notification remains intact and unread while delivery attempt is DROPPED_OFFLINE (never DELIVERED)
        PagedData<NotificationResponse> opInbox = notificationService.getUserFeed(op.getId(), false, null, PageRequest.of(0, 50));
        assertTrue(opInbox.totalElements() >= 3);
        NotificationEntity sampleLimitEntity = notificationRepository.findByExternalUuid(limitNotif.externalUuid()).orElseThrow();
        List<NotificationDeliveryAttemptEntity> offlineAttempts = deliveryAttemptRepository.findByNotification_IdAndDeliveryStatus(
            sampleLimitEntity.getId(), NotificationDeliveryStatus.DROPPED_OFFLINE
        );
        assertEquals(1, offlineAttempts.size());
        assertFalse(deliveryAttemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            sampleLimitEntity.getId(), Set.of(NotificationDeliveryStatus.DELIVERED, NotificationDeliveryStatus.ACKED)
        ));

        // Risk and Paper domain outbox records must remain 100% untouched
        assertOutboxUnchanged(riskResRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(emgCtrlRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(paperRecRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(paperFillIdempRow.getId(), OutboxPublishStatus.PUBLISHED, (byte) 0);

        // Drain any remaining NOTIFICATION_DISPATCH before concurrency test
        while (outboxDispatcher.dispatchPendingBatch(100).claimedCount() > 0) {
            // drain
        }

        // ---------------------------------------------------------------------
        // 7. Concurrent workers do NOT process the same NOTIFICATION_DISPATCH event twice
        // ---------------------------------------------------------------------
        controllableTransport.resetCounters();
        controllableTransport.useCustom((notif, elig) ->
            NotificationDeliveryTransport.NotificationDeliveryResult.delivered("Delivered over test WebSocket double")
        );

        int concurrentCount = 10;
        for (int i = 0; i < concurrentCount; i++) {
            notificationService.createNotification(new CreateNotificationCommand(
                op.getId(),
                "PAPER_FILL",
                null,
                "PAPER",
                null,
                null,
                null,
                Map.of("batchIdx", i),
                "conc-notif-" + i,
                "corr-conc-" + i,
                null,
                null,
                null,
                null,
                null
            ));
        }

        int workers = 4;
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger totalClaimedByWorkers = new AtomicInteger(0);
        try (ExecutorService pool = Executors.newFixedThreadPool(workers)) {
            List<Callable<Void>> tasks = new ArrayList<>();
            for (int w = 0; w < workers; w++) {
                tasks.add(() -> {
                    ready.countDown();
                    assertTrue(go.await(10, TimeUnit.SECONDS));
                    while (true) {
                        DispatchBatchSummary s = outboxDispatcher.dispatchPendingBatch(3);
                        if (s.claimedCount() == 0) {
                            break;
                        }
                        totalClaimedByWorkers.addAndGet(s.claimedCount());
                    }
                    return null;
                });
            }
            List<Future<Void>> futures = new ArrayList<>();
            for (Callable<Void> task : tasks) {
                futures.add(pool.submit(task));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<Void> f : futures) {
                f.get(30, TimeUnit.SECONDS);
            }
        }

        assertEquals(concurrentCount, totalClaimedByWorkers.get());
        assertEquals(concurrentCount, controllableTransport.getInvocationCount());
        assertEquals(concurrentCount, controllableTransport.getDeliveredNotificationUuids().size());

        // ---------------------------------------------------------------------
        // 8. Retry limits, exponential backoff, secret redaction, and FAILED transition
        // ---------------------------------------------------------------------
        NotificationResponse failingNotifResp = notificationService.createNotification(new CreateNotificationCommand(
            op.getId(),
            "RISK_KILL_SWITCH",
            null,
            "RISK",
            null,
            null,
            null,
            null,
            "retry-fail-key-1",
            "corr-retry-fail-1",
            null,
            null,
            null,
            null,
            null
        ));
        NotificationEntity failingNotif = notificationRepository.findByExternalUuid(failingNotifResp.externalUuid()).orElseThrow();
        OutboxEventEntity failingOutbox = outboxEventRepository.findByCorrelationId("corr-retry-fail-1").get(0);

        controllableTransport.resetCounters();
        controllableTransport.useCustom((notif, elig) -> {
            throw new IllegalStateException("Transport refused connection Bearer topSecretJwt999 password=plainTextSecret");
        });

        // Attempt 1 fails -> retryCount = 1, publishStatus = PENDING, secret redacted
        DispatchBatchSummary failAttempt1 = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, failAttempt1.retriedPendingCount());
        OutboxEventEntity afterFail1 = outboxEventRepository.findById(failingOutbox.getId()).orElseThrow();
        assertEquals((byte) 1, afterFail1.getRetryCount());
        assertEquals(OutboxPublishStatus.PENDING, afterFail1.getPublishStatus());
        NotificationDeliveryAttemptEntity attempt1Row = deliveryAttemptRepository
            .findTopByNotification_IdOrderByAttemptNumberDescIdDesc(failingNotif.getId()).orElseThrow();
        assertEquals(NotificationDeliveryStatus.PENDING, attempt1Row.getDeliveryStatus());
        assertTrue(attempt1Row.getErrorDetail().contains("[REDACTED]"));
        assertFalse(attempt1Row.getErrorDetail().contains("topSecretJwt999"));
        assertFalse(attempt1Row.getErrorDetail().contains("plainTextSecret"));

        // Immediate poll within backoff window defers cleanly without incrementing retryCount
        DispatchBatchSummary deferredPoll = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, deferredPoll.deferredBackoffCount());
        assertEquals((byte) 1, outboxEventRepository.findById(failingOutbox.getId()).orElseThrow().getRetryCount());

        // Wait past backoff (400ms) -> Attempt 2 fails -> retryCount = 2, still PENDING
        Thread.sleep(450L);
        DispatchBatchSummary failAttempt2 = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, failAttempt2.retriedPendingCount());
        assertEquals((byte) 2, outboxEventRepository.findById(failingOutbox.getId()).orElseThrow().getRetryCount());

        // Wait past backoff (800ms) -> Attempt 3 reaches maxRetries=3 -> transitions to FAILED, bounded retryCount = 3
        Thread.sleep(850L);
        DispatchBatchSummary failAttempt3 = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, failAttempt3.failedCount());
        OutboxEventEntity failedFinal = outboxEventRepository.findById(failingOutbox.getId()).orElseThrow();
        assertEquals(OutboxPublishStatus.FAILED, failedFinal.getPublishStatus());
        assertEquals((byte) 3, failedFinal.getRetryCount());
        assertTrue(systemEventRepository.findByCorrelationId("corr-retry-fail-1").stream()
            .anyMatch(se -> "NOTIFICATION_DISPATCH_FAILED".equals(se.getEventCode())
                && se.getSeverity() == SystemEventSeverity.ERROR
                && !se.getPayloadJson().contains("topSecretJwt999")));

        // Subsequent poll ignores FAILED outbox row
        assertEquals(0, outboxDispatcher.dispatchPendingBatch(10).claimedCount());

        // ---------------------------------------------------------------------
        // 9. Crash / replay idempotency: already DELIVERED attempt does not re-send on replay
        // ---------------------------------------------------------------------
        NotificationResponse crashNotifResp = notificationService.createNotification(new CreateNotificationCommand(
            op.getId(),
            "PAPER_FILL",
            null,
            "PAPER",
            null,
            null,
            null,
            null,
            "crash-replay-key-1",
            "corr-crash-1",
            null,
            null,
            null,
            null,
            null
        ));
        NotificationEntity crashNotif = notificationRepository.findByExternalUuid(crashNotifResp.externalUuid()).orElseThrow();
        NotificationDeliveryAttemptEntity preCommittedDelivered = new NotificationDeliveryAttemptEntity();
        preCommittedDelivered.setNotification(crashNotif);
        preCommittedDelivered.setDeliveryChannel(NotificationDeliveryChannel.WEBSOCKET);
        preCommittedDelivered.setDeliveryStatus(NotificationDeliveryStatus.DELIVERED);
        preCommittedDelivered.setAttemptNumber((byte) 1);
        preCommittedDelivered.setErrorDetail("Committed prior to simulated worker crash");
        preCommittedDelivered.setAttemptedAtUtc(Instant.now());
        deliveryAttemptRepository.saveAndFlush(preCommittedDelivered);

        controllableTransport.resetCounters();
        controllableTransport.useCustom((notif, elig) ->
            NotificationDeliveryTransport.NotificationDeliveryResult.delivered("Should not be called")
        );
        DispatchBatchSummary crashReplaySummary = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, crashReplaySummary.claimedCount());
        assertEquals(1, crashReplaySummary.deliveredCount());
        assertEquals(0, controllableTransport.getInvocationCount());
        OutboxEventEntity crashOutbox = outboxEventRepository.findByCorrelationId("corr-crash-1").get(0);
        assertEquals(OutboxPublishStatus.PUBLISHED, crashOutbox.getPublishStatus());

        // ---------------------------------------------------------------------
        // 10. Missing preference (default allowed) vs muted/disabled preference behavior
        // ---------------------------------------------------------------------
        UserEntity prefTestUser = createUserWithRole("pref_disp_user", RbacConstants.ROLE_OPERATOR);
        // No preference row exists for ("pref_disp_user", "RISK") -> default allows delivery
        assertTrue(preferenceService.evaluateDelivery(prefTestUser.getId(), "RISK", NotificationCategory.INFORMATIONAL).websocketToastAllowed());

        // Now disable websocket toast for "PAPER" and verify persistent notification stays in inbox without WebSocket delivery
        preferenceService.upsertPreference(
            prefTestUser.getId(),
            "PAPER",
            new NotificationPreferenceUpsertRequest(true, false, NotificationCategory.INFORMATIONAL, null)
        );
        NotificationResponse mutedNotifResp = notificationService.createNotification(new CreateNotificationCommand(
            prefTestUser.getId(),
            "PAPER_FILL",
            null,
            "PAPER",
            null,
            null,
            null,
            null,
            "pref-suppressed-1",
            "corr-pref-suppressed",
            null,
            null,
            null,
            null,
            null
        ));
        controllableTransport.resetCounters();
        DispatchBatchSummary suppressedSummary = outboxDispatcher.dispatchPendingBatch(10);
        assertEquals(1, suppressedSummary.suppressedCount());
        assertEquals(0, controllableTransport.getInvocationCount());
        assertEquals(1L, notificationService.getUnreadCount(prefTestUser.getId()).unreadCount());
        NotificationEntity suppressedEntity = notificationRepository.findByExternalUuid(mutedNotifResp.externalUuid()).orElseThrow();
        assertNull(suppressedEntity.getDeletedAtUtc());
        assertEquals(OutboxPublishStatus.PUBLISHED, outboxEventRepository.findByCorrelationId("corr-pref-suppressed").get(0).getPublishStatus());
        assertFalse(deliveryAttemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            suppressedEntity.getId(), Set.of(NotificationDeliveryStatus.DELIVERED)
        ));

        // ---------------------------------------------------------------------
        // Final isolation re-check: Risk and Paper domain outbox rows still untouched after all dispatcher runs
        // ---------------------------------------------------------------------
        assertOutboxUnchanged(riskResRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(emgCtrlRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(paperRecRow.getId(), OutboxPublishStatus.PENDING, (byte) 0);
        assertOutboxUnchanged(paperFillIdempRow.getId(), OutboxPublishStatus.PUBLISHED, (byte) 0);
    }

    private OutboxEventEntity saveDomainOutbox(
        String aggregateType,
        Long aggregateId,
        String eventType,
        String idempotencyKey,
        OutboxPublishStatus status
    ) {
        OutboxEventEntity oe = new OutboxEventEntity();
        oe.setAggregateType(aggregateType);
        oe.setAggregateId(aggregateId);
        oe.setEventType(eventType);
        oe.setIdempotencyKey(idempotencyKey);
        oe.setCorrelationId("corr-" + idempotencyKey);
        oe.setPayloadJson("{\"domain\":\"" + aggregateType + "\"}");
        oe.setPublishStatus(status);
        oe.setRetryCount((byte) 0);
        if (status == OutboxPublishStatus.PUBLISHED) {
            oe.setPublishedAtUtc(Instant.now());
        }
        return outboxEventRepository.saveAndFlush(oe);
    }

    private void assertOutboxUnchanged(Long outboxId, OutboxPublishStatus expectedStatus, byte expectedRetries) {
        OutboxEventEntity entity = outboxEventRepository.findById(outboxId).orElseThrow();
        assertEquals(expectedStatus, entity.getPublishStatus());
        assertEquals(expectedRetries, entity.getRetryCount());
        if (expectedStatus == OutboxPublishStatus.PENDING) {
            assertNull(entity.getPublishedAtUtc());
        }
    }

    private UserEntity createUserWithRole(String username, String roleCode) {
        UserEntity user = new UserEntity();
        user.setExternalUuid(UuidV7Generator.generate());
        user.setUsername(username);
        user.setEmail(username + "@algoforge.test");
        user.setPasswordHash(passwordEncoder.encode("StrongPass#2026"));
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

    private void seedHealthyFeed(InstrumentEntity instrument, String canonical, BigDecimal mark) {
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

    private ExchangeContractSpecEntity ensureContractSpec(ExchangeEntity exchange, InstrumentEntity instrument) {
        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExternalUuid(UuidV7Generator.generate());
        spec.setExchange(exchange);
        spec.setInstrument(instrument);
        spec.setExchangeSymbol(instrument.getSymbol());
        spec.setExchangeProductId(switch (instrument.getSymbol().toUpperCase()) {
            case "BTC", "BTCUSD" -> 27L;
            case "ETH", "ETHUSD" -> 3136L;
            case "PAXG", "PAXGUSD" -> 123006L;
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

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug, StrategyLifecycleState state) {
        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(owner);
        strat.setSlug(slug);
        strat.setName(slug);
        strat = strategyRepository.saveAndFlush(strat);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setCreatedBy(owner);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("e".repeat(64));
        ver.setDslSpecJson("{\"name\":\"" + slug + "\"}");
        ver.setLifecycleState(state);
        ver.setIsImmutable(Boolean.TRUE);
        ver.setLockedAtUtc(Instant.now());
        return strategyVersionRepository.saveAndFlush(ver);
    }

    private MarketDataSourceEntity ensureMarketDataSource() {
        List<MarketDataSourceEntity> all = marketDataSourceRepository.findAll();
        if (!all.isEmpty()) {
            return all.get(0);
        }
        MarketDataSourceEntity src = new MarketDataSourceEntity();
        src.setExternalUuid(UuidV7Generator.generate());
        src.setSourceCode("PARQUET_LOCAL_SIM");
        src.setSourceType(MarketDataSourceType.PARQUET_LOCAL);
        src.setPriority((byte) 1);
        return marketDataSourceRepository.saveAndFlush(src);
    }

    private static List<GrantedAuthority> authoritiesFor(String... perms) {
        List<GrantedAuthority> list = new ArrayList<>();
        for (String perm : perms) {
            list.add(new SimpleGrantedAuthority(perm));
        }
        return list;
    }

    private static void authenticate(UserEntity user, List<GrantedAuthority> auths) {
        AuthenticatedUserPrincipal principal = new AuthenticatedUserPrincipal(
            user.getId(),
            user.getExternalUuid(),
            user.getUsername(),
            "test-session-jti",
            auths
        );
        SecurityContextHolder.getContext().setAuthentication(
            new UsernamePasswordAuthenticationToken(principal, null, auths)
        );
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
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON " + DISPOSABLE_DB
                        + ".* TO 'algoforge_app'@'127.0.0.1'"
                );
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                Thread.sleep(250L);
            }
        }
        throw new IllegalStateException("Disposable MySQL did not become ready in time", lastError);
    }

    private static void cleanupDisposableMySql() {
        if (mysqldProcess != null) {
            mysqldProcess.destroy();
            try {
                if (!mysqldProcess.waitFor(10, TimeUnit.SECONDS)) {
                    mysqldProcess.destroyForcibly();
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                mysqldProcess.destroyForcibly();
            }
            mysqldProcess = null;
        }
        if (tempRoot != null && Files.exists(tempRoot)) {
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

    private static Path resolveMysqldExecutable() {
        String envPath = System.getenv("MYSQLD_PATH");
        if (envPath != null && !envPath.isBlank()) {
            Path p = Path.of(envPath);
            if (Files.isRegularFile(p)) {
                return p;
            }
        }
        Path standard = Path.of("C:\\Program Files\\MySQL\\MySQL Server 8.0\\bin\\mysqld.exe");
        if (Files.isRegularFile(standard)) {
            return standard;
        }
        throw new IllegalStateException("Could not locate mysqld.exe");
    }

    private static int allocateEphemeralPort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0)) {
            return socket.getLocalPort();
        }
    }

    private static String generateEphemeralSecret(int numBytes) {
        byte[] bytes = new byte[numBytes];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String readLogTail(Path logFile) {
        if (logFile == null || !Files.exists(logFile)) {
            return "<no log>";
        }
        try {
            List<String> lines = Files.readAllLines(logFile);
            int start = Math.max(0, lines.size() - 30);
            return String.join("\n", lines.subList(start, lines.size()));
        } catch (IOException ex) {
            return "<unreadable log: " + ex.getMessage() + ">";
        }
    }
}
