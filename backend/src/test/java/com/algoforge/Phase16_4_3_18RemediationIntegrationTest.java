package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.config.MarketDataProperties;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperMarketDataHealthEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPositionEntity;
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
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperFeedHealthStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperMarketDataHealthRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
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
import com.algoforge.service.execution.paper.PaperTradingReconciliationService;
import com.algoforge.service.execution.paper.PaperTradingService;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.InstrumentFeedHealthItem;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.MarketDataHealthSummaryResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.PaperEmergencyCloseResponse;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.RecordMarketObservationRequest;
import com.algoforge.service.execution.paper.dto.PaperOperationsDtos.TriggerPaperEmergencyCloseRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.MarkPaperOrderAmbiguousRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.PaperOrderResponse;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.RecoverPaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SessionLifecycleActionRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatePaperOrderRequest;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulatedMarketObservationInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SimulationCostAssumptionsInput;
import com.algoforge.service.execution.paper.dto.PaperTradingDtos.SubmitPaperEntryRequest;
import com.algoforge.service.identity.AuthenticatedUserPrincipal;
import com.algoforge.service.identity.RbacConstants;
import com.algoforge.service.marketdata.cache.RedisRespTransport;
import com.algoforge.service.marketdata.cache.TcpRespRedisTransport;
import com.algoforge.service.risk.PortfolioRiskManager;
import com.algoforge.service.risk.dto.RiskDtos.ReleaseRiskReservationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEntryEvaluationRequest;
import com.algoforge.service.risk.dto.RiskDtos.RiskEvaluationDecision;
import com.zaxxer.hikari.HikariDataSource;
import com.zaxxer.hikari.HikariPoolMXBean;
import jakarta.servlet.Filter;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.math.BigDecimal;
import java.net.ServerSocket;
import java.net.Socket;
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
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collection;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.stream.Collectors;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DeadlockLoserDataAccessException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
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
 * Phase 16.4.3.18 integration tests on isolated disposable MySQL 8.0.46 (Flyway V1..V19)
 * verifying:
 *  - LOW-17-01: resolveAmbiguousOrder uses releaseReservationForLockedPortfolio (canonical PRIMARY lock order)
 *    with duplicate replay safety, concurrent resolution race safety, rollback recovery, and
 *    evaluateEntry + emergency-close lock-order compatibility (zero deadlocks).
 *  - LOW-17-02: getHealthSummary reports UNKNOWN/unseeded BTC/ETH/PAXG with entryPermitted=false and
 *    enforces accurate entryPermitted flags across UNKNOWN, unconfirmed HEALTHY, stale, OUTAGE,
 *    recovered, and standby views.
 *  - Concern A: Simulated Redis coordination outage & recovery without lease takeover (via loopback TCP RESP
 *    test server, NOT a real Redis server daemon) clears runtime confirmations and blocks entries fail-closed
 *    until fresh per-instrument committed observations arrive.
 *  - Concern B: Dedicated JDBC advisory-lock connection stays outside HikariDataSource pool under
 *    leak-detection-threshold=1200ms (zero false leak warnings), handles abrupt MySQL KILL CONNECTION,
 *    and disables authority before RELEASE_LOCK on shutdown.
 */
@SpringBootTest(classes = AlgoForgeApplication.class, webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class Phase16_4_3_18RemediationIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_remediation_164318";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static ControllableLoopbackRespServer redisMock;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;
    private static String ephemeralJwtSecret;
    private static final AtomicLong SEQ = new AtomicLong(0);

    @Autowired private WebApplicationContext webApplicationContext;
    @Autowired @Qualifier("springSecurityFilterChain") private Filter springSecurityFilterChain;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private DataSource dataSource;
    @Autowired private MarketDataProperties marketDataProperties;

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
    @Autowired private PaperOrderFillRepository paperOrderFillRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;
    @Autowired private PaperMarketDataHealthRepository marketDataHealthRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;

    @Autowired private PaperTradingService paperTradingService;
    @Autowired private PaperOrderService paperOrderService;
    @Autowired private PaperTradingReconciliationService paperTradingReconciliationService;
    @Autowired private PaperExecutionSimulator paperExecutionSimulator;
    @Autowired private PaperOperationalRiskService paperOperationalRiskService;
    @Autowired private PaperMarketDataHealthService marketDataHealthService;
    @Autowired private PaperMarketDataInstanceCoordinator instanceCoordinator;
    @Autowired private PortfolioRiskManager portfolioRiskManager;

    private MockMvc mockMvc;

    @BeforeAll
    static void startInfra() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret(24);
        disposableMigratorPassword = generateEphemeralSecret(24);
        ephemeralJwtSecret = generateEphemeralSecret(48);

        redisMock = new ControllableLoopbackRespServer();

        tempRoot = Files.createTempDirectory("algoforge-mysql-164318-");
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
    static void tearDownInfra() {
        try {
            if (redisMock != null) {
                redisMock.close();
            }
        } catch (Exception ignored) {
        }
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
        registry.add("spring.datasource.hikari.minimum-idle", () -> "1");
        registry.add("spring.datasource.hikari.leak-detection-threshold", () -> "1200");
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
        registry.add("algoforge.market-data.redis.enabled", () -> "true");
        registry.add("algoforge.market-data.redis.host", () -> "127.0.0.1");
        registry.add("algoforge.market-data.redis.port", () -> String.valueOf(redisMock.getPort()));
        registry.add("algoforge.market-data.redis.connect-timeout", () -> "500ms");
        registry.add("algoforge.market-data.redis.read-timeout", () -> "500ms");
        registry.add("algoforge.quant-engine.enabled", () -> "false");
        registry.add("algoforge.notification.dispatcher.enabled", () -> "false");
    }

    @BeforeEach
    void setupMvc() {
        SecurityContextHolder.clearContext();
        redisMock.setOutage(false);
        this.mockMvc = MockMvcBuilders.webAppContextSetup(webApplicationContext)
            .addFilters(springSecurityFilterChain)
            .build();
    }

    @Test
    @Order(1)
    void low1702GetHealthSummaryReportsUnknownUnseededInstrumentsBlockedAndEnforcesEntryPermittedStates() {
        UserEntity op = ensureUser("op_md18", RbacConstants.ROLE_OPERATOR);
        Collection<GrantedAuthority> opAuths = authorities(
            RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ
        );
        authenticateUser(op, opAuths);

        // 1. Fresh DB: NO persisted paper_market_data_health rows for BTC/ETH/PAXG, even while leader is active.
        assertTrue(instanceCoordinator.inspectCoordinationStatus().authorizedForEntries());
        MarketDataHealthSummaryResponse unseeded = marketDataHealthService.getHealthSummary();
        assertFalse(unseeded.overallHealthyForEntries(), "Unseeded summary must block entries");
        assertEquals(3, unseeded.instruments().size());
        for (InstrumentFeedHealthItem item : unseeded.instruments()) {
            assertEquals(PaperFeedHealthStatus.UNKNOWN, item.healthStatus());
            assertFalse(item.entryPermitted(), item.instrumentSymbol() + " must NOT permit entries when UNKNOWN/unseeded");
            assertNull(item.lastExchangeEventUtc());
        }

        // 2. Explicit persisted UNKNOWN row must also report entryPermitted=false
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum");
        InstrumentEntity paxg = ensureInstrument("PAXG", "PAX Gold");
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperMarketDataHealthEntity row = new PaperMarketDataHealthEntity();
            row.setExternalUuid(UuidV7Generator.generate());
            row.setInstrument(eth);
            row.setInstrumentSymbol("ETH");
            row.setHealthStatus(PaperFeedHealthStatus.UNKNOWN);
            row.setLastErrorDetail("Explicit persisted UNKNOWN row");
            marketDataHealthRepository.saveAndFlush(row);
        });
        Map<String, InstrumentFeedHealthItem> afterExplicitUnknown = bySymbol(marketDataHealthService.getHealthSummary());
        assertEquals(PaperFeedHealthStatus.UNKNOWN, afterExplicitUnknown.get("ETH").healthStatus());
        assertFalse(afterExplicitUnknown.get("ETH").entryPermitted());

        // 3. Record valid BTC observation only -> BTC becomes HEALTHY+entryPermitted=true; ETH & PAXG remain BLOCKED
        InstrumentFeedHealthItem btcItem = recordFreshObservation("BTCUSD", "50000.00", "50010.00", "50005.00", Instant.now(), op.getId());
        assertEquals(PaperFeedHealthStatus.HEALTHY, btcItem.healthStatus());
        assertTrue(btcItem.entryPermitted());

        MarketDataHealthSummaryResponse partial = marketDataHealthService.getHealthSummary();
        assertFalse(partial.overallHealthyForEntries(), "Summary must stay blocked while ETH and PAXG remain UNKNOWN");
        Map<String, InstrumentFeedHealthItem> partialMap = bySymbol(partial);
        assertTrue(partialMap.get("BTC").entryPermitted());
        assertFalse(partialMap.get("ETH").entryPermitted());
        assertFalse(partialMap.get("PAXG").entryPermitted());

        // 4. Stale HEALTHY row reports stale=true and entryPermitted=false
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperMarketDataHealthEntity btcRow = marketDataHealthRepository.findByInstrumentIdForUpdate(btc.getId()).orElseThrow();
            btcRow.setLastExchangeEventUtc(Instant.now().minusSeconds(15));
            marketDataHealthRepository.saveAndFlush(btcRow);
        });
        Map<String, InstrumentFeedHealthItem> staleMap = bySymbol(marketDataHealthService.getHealthSummary());
        assertTrue(staleMap.get("BTC").stale());
        assertFalse(staleMap.get("BTC").entryPermitted());

        // 5. Simulated OUTAGE and recovery transitions
        InstrumentFeedHealthItem btcOutage = marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                "BTCUSD", new BigDecimal("50000.00"), new BigDecimal("50010.00"), new BigDecimal("50005.00"),
                Instant.now(), null, true, "Simulated feed disconnect"
            ),
            null, op.getId(), "corr-md18-outage"
        );
        assertEquals(PaperFeedHealthStatus.OUTAGE, btcOutage.healthStatus());
        assertFalse(btcOutage.entryPermitted());

        // Recover BTC, ETH, and PAXG -> overallHealthyForEntries flips true cleanly
        Instant now = Instant.now();
        recordFreshObservation("BTCUSD", "50000.00", "50010.00", "50005.00", now, op.getId());
        recordFreshObservation("ETHUSD", "3200.00", "3202.00", "3201.00", now, op.getId());
        recordFreshObservation("PAXGUSD", "2700.00", "2702.00", "2701.00", now, op.getId());
        MarketDataHealthSummaryResponse allHealthy = marketDataHealthService.getHealthSummary();
        assertTrue(allHealthy.overallHealthyForEntries());
        assertTrue(bySymbol(allHealthy).values().stream().allMatch(InstrumentFeedHealthItem::entryPermitted));

        // 6. Standby coordinator reports blocked across all instruments; HEALTHY without local runtime confirm stays blocked
        RedisRespTransport transport = new TcpRespRedisTransport(marketDataProperties);
        PaperMarketDataInstanceCoordinator standbyCoord = PaperMarketDataInstanceCoordinator.createForTesting(
            dataSource, marketDataProperties, transport, serviceHealthEventRepository, Clock.systemUTC(), true, false
        );
        try {
            assertFalse(standbyCoord.inspectCoordinationStatus().authorizedForEntries());
            assertEquals(PaperFeedHealthStatus.HEALTHY, bySymbol(allHealthy).get("BTC").healthStatus());
            assertTrue(bySymbol(marketDataHealthService.getHealthSummary()).get("BTC").entryPermitted());

            // Unconfirmed persisted HEALTHY row: standbyCoord must report authorizedForEntries=false
            assertFalse(standbyCoord.inspectCoordinationStatus().authorizedForEntries());
            BusinessRuleViolationException standbyEx = assertThrows(
                BusinessRuleViolationException.class, standbyCoord::assertAuthorizedForPaperEntries
            );
            assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", standbyEx.getErrorCode());
        } finally {
            standbyCoord.releaseLease();
        }
    }

    @Test
    @Order(2)
    void concernBAdvisoryLockUsesDedicatedSessionOutsideHikariAndFencesAbruptKillSafely() throws Exception {
        Logger leakLogger = (Logger) LoggerFactory.getLogger("com.zaxxer.hikari.pool.ProxyLeakTask");
        ListAppender<ILoggingEvent> leakAppender = new ListAppender<>();
        leakAppender.start();
        leakLogger.addAppender(leakAppender);

        try {
            assertTrue(instanceCoordinator.inspectCoordinationStatus().singleInstanceActiveLeader());
            HikariDataSource hikari = (HikariDataSource) dataSource;
            HikariPoolMXBean poolMx = hikari.getHikariPoolMXBean();
            assertNotNull(poolMx);

            String lockName = expectedAdvisoryLockName();
            long initialConnId;
            try (Connection rootConn = openRootDbConnection()) {
                Long owner = queryIsUsedLock(rootConn, lockName);
                assertNotNull(owner, "Active leader must own MySQL GET_LOCK");
                initialConnId = owner;
                assertTrue(isConnectionAliveInProcesslist(rootConn, initialConnId));
            }

            // Sleep longer than configured leak-detection-threshold=1200ms while holding advisory lease
            Thread.sleep(1_600L);
            assertEquals(0, poolMx.getActiveConnections(), "Advisory lock session must NOT borrow from Hikari pool");
            portfolioRepository.count();
            assertEquals(0, poolMx.getActiveConnections(), "Idle after ordinary JPA query");

            long leakWarnings = leakAppender.list.stream()
                .filter(e -> e.getFormattedMessage().contains("Apparent connection leak"))
                .count();
            assertEquals(0L, leakWarnings, "Dedicated advisory-lock session must trigger ZERO Hikari leak warnings");

            // Stand up a standby peer coordinator and abruptly KILL the leader's MySQL session
            RedisRespTransport transport = new TcpRespRedisTransport(marketDataProperties);
            PaperMarketDataInstanceCoordinator standbyPeer = PaperMarketDataInstanceCoordinator.createForTesting(
                dataSource, marketDataProperties, transport, serviceHealthEventRepository, Clock.systemUTC(), true, false
            );
            try {
                assertFalse(standbyPeer.inspectCoordinationStatus().singleInstanceActiveLeader());

                try (Connection rootConn = openRootDbConnection()) {
                    try (Statement st = rootConn.createStatement()) {
                        st.execute("KILL CONNECTION " + initialConnId);
                    }
                    waitUntilLockOwnerChangesOrClears(rootConn, lockName, initialConnId);
                }

                // Peer inspects -> promotes cleanly to leader on a distinct MySQL CONNECTION_ID()
                var peerStatus = standbyPeer.inspectCoordinationStatus();
                assertTrue(peerStatus.singleInstanceActiveLeader(), "Standby peer must promote after abrupt leader kill");
                assertTrue(peerStatus.authorizedForEntries());

                // Killed original leader checks status -> must fence immediately into STANDBY & clear confirmations
                var origStatus = instanceCoordinator.inspectCoordinationStatus();
                assertFalse(origStatus.singleInstanceActiveLeader(), "Killed leader must enter STANDBY while peer holds lock");
                assertFalse(origStatus.authorizedForEntries());
                UserEntity op = ensureUser("op_md18", RbacConstants.ROLE_OPERATOR);
                authenticateUser(op, authorities(RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PAPER_TRADE_EXECUTE));
                assertFalse(
                    marketDataHealthService.getHealthSummary().overallHealthyForEntries(),
                    "Original leader runtime confirmations must clear on lease loss"
                );
            } finally {
                // @PreDestroy releaseLease disables local authority before RELEASE_LOCK(?)
                standbyPeer.releaseLease();
                assertFalse(standbyPeer.inspectCoordinationStatus().authorizedForEntries());
                assertThrows(BusinessRuleViolationException.class, standbyPeer::assertAuthorizedForPaperEntries);
            }

            // Original coordinator reacquires leadership cleanly now that peer released cleanly,
            // AND persisted HEALTHY rows without runtime confirmation must still report entryPermitted=false!
            assertTrue(instanceCoordinator.inspectCoordinationStatus().singleInstanceActiveLeader());
            MarketDataHealthSummaryResponse unconfirmedAfterReacquire = marketDataHealthService.getHealthSummary();
            assertFalse(unconfirmedAfterReacquire.overallHealthyForEntries());
            assertTrue(bySymbol(unconfirmedAfterReacquire).values().stream().noneMatch(InstrumentFeedHealthItem::entryPermitted));

            // Fail-fast startup rejects when lock is already held without leaking pooled connections
            IllegalStateException failFastEx = assertThrows(IllegalStateException.class, () ->
                PaperMarketDataInstanceCoordinator.createForTesting(
                    dataSource, marketDataProperties, transport, serviceHealthEventRepository, Clock.systemUTC(), true, true
                )
            );
            assertTrue(failFastEx.getMessage().contains("Single-instance enforcement failure"));
            assertEquals(0, poolMx.getActiveConnections());
        } finally {
            leakLogger.detachAppender(leakAppender);
        }
    }

    @Test
    @Order(3)
    void concernARedisOutageAndRecoveryWithoutTakeoverClearsConfirmationsAndRequiresFreshPerInstrumentObservations() throws Exception {
        // NOTE: Uses ControllableLoopbackRespServer over real TcpRespRedisTransport (no redis-server daemon on host).
        UserEntity op = ensureUser("op_redis18", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("risk_redis18", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("op_redis18");
        String jwtRisk = loginJwt("risk_redis18");

        String portUuid = createAndSeedPaperPortfolio(jwtOp, "Redis18 Port", "INR", new BigDecimal("25000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        RiskConfigurationEntity rc = ensureRiskConfig(op, jwtRisk, "RD18_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "rd18-strat");
        PaperTradingSessionEntity sess = createSession(op, port, sv, rc);

        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        InstrumentEntity eth = ensureInstrument("ETH", "Ethereum");
        InstrumentEntity paxg = ensureInstrument("PAXG", "PAX Gold");
        ExchangeContractSpecEntity btcSpec = ensureValidSpec(delta, btc, "BTCUSD", 27L, "BTC");

        Collection<GrantedAuthority> opAuths = authorities(
            RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ
        );
        authenticateUser(op, opAuths);

        // 1. Seed fresh observations for all 3 instruments & open 1 simulated BTC position
        Instant baseTs = Instant.now();
        recordFreshObservation("BTCUSD", "50000.00", "50010.00", "50005.00", baseTs, op.getId());
        recordFreshObservation("ETHUSD", "3200.00", "3202.00", "3201.00", baseTs, op.getId());
        recordFreshObservation("PAXGUSD", "2700.00", "2702.00", "2701.00", baseTs, op.getId());
        assertTrue(marketDataHealthService.getHealthSummary().overallHealthyForEntries());

        PaperOrderResponse openOrd = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, btcSpec, "0.005000000000", "50000.00", "49500.00", "rd18-open-1"),
            op.getId(), opAuths, "127.0.0.1", "corr-rd18-open"
        );
        paperExecutionSimulator.simulateExecution(
            UUID.fromString(openOrd.externalUuid()),
            new SimulatePaperOrderRequest("rd18-sim-open", null, freshObsInput("50000.00", "50010.00", "50005.00"), costInput()),
            op.getId(), opAuths, "127.0.0.1", "corr-rd18-sim"
        );
        assertEquals(1L, paperPositionRepository.countByPortfolio_IdAndStatusIn(port.getId(), List.of(PositionStatus.OPEN)));

        long lockConnBeforeOutage;
        try (Connection rootConn = openRootDbConnection()) {
            lockConnBeforeOutage = queryIsUsedLock(rootConn, expectedAdvisoryLockName());
        }

        // 2. Simulate Redis outage
        redisMock.setOutage(true);
        var outageStatus = instanceCoordinator.inspectCoordinationStatus();
        assertFalse(outageStatus.authorizedForEntries());
        assertTrue(outageStatus.redisCoordinationBlocked());
        assertTrue(outageStatus.restrictionBanner().contains("REDIS COORDINATION UNAVAILABLE"));

        // Entry checks fail closed cleanly
        assertEquals("MARKET_DATA_COORDINATION_UNAVAILABLE", assertThrows(BusinessRuleViolationException.class,
            () -> marketDataHealthService.assertHealthyForEntry(btc)).getErrorCode());
        assertEquals("MARKET_DATA_COORDINATION_UNAVAILABLE", assertThrows(BusinessRuleViolationException.class,
            () -> marketDataHealthService.assertHealthyForEntryAuthoritative(eth)).getErrorCode());

        // Attempt entry submission during Redis outage -> fails closed, zero dangling reservations
        assertEquals("MARKET_DATA_COORDINATION_UNAVAILABLE", assertThrows(BusinessRuleViolationException.class,
            () -> paperTradingService.submitEntrySignal(
                entryReq(sess, btc, btcSpec, "0.005000000000", "50000.00", "49500.00", "rd18-blocked-outage"),
                op.getId(), opAuths, "127.0.0.1", "corr-rd18-out-entry"
            )).getErrorCode());
        assertZeroPendingReservationsAndOrders(port.getId(), "Outage entry block must leave zero dangling reservations");

        // Outage-era observation cannot pre-confirm runtime confirmation
        InstrumentFeedHealthItem outageObs = recordFreshObservation("BTCUSD", "50020.00", "50030.00", "50025.00", Instant.now(), op.getId());
        assertFalse(outageObs.entryPermitted(), "Outage-era observation must NOT mark entryPermitted=true");

        // Open BTC position remains untouched across outage
        assertEquals(1L, paperPositionRepository.countByPortfolio_IdAndStatusIn(port.getId(), List.of(PositionStatus.OPEN)));

        // 3. Recover Redis WITHOUT changing the MySQL advisory lock CONNECTION_ID() (no lease takeover!)
        redisMock.setOutage(false);
        var postRecoveryStatus = instanceCoordinator.inspectCoordinationStatus();
        assertTrue(postRecoveryStatus.authorizedForEntries());
        assertFalse(postRecoveryStatus.redisCoordinationBlocked());
        try (Connection rootConn = openRootDbConnection()) {
            assertEquals(lockConnBeforeOutage, queryIsUsedLock(rootConn, expectedAdvisoryLockName()),
                "Adversarial scenario requires zero MySQL lease takeover during Redis recovery");
        }

        // Prior runtime confirmations MUST still be cleared -> summary + entry checks remain BLOCKED!
        MarketDataHealthSummaryResponse postRecSummary = marketDataHealthService.getHealthSummary();
        assertFalse(postRecSummary.overallHealthyForEntries());
        assertTrue(bySymbol(postRecSummary).values().stream().noneMatch(InstrumentFeedHealthItem::entryPermitted));
        assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class,
            () -> marketDataHealthService.assertHealthyForEntry(btc)).getErrorCode());
        assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class,
            () -> paperTradingService.submitEntrySignal(
                entryReq(sess, btc, btcSpec, "0.005000000000", "50000.00", "49500.00", "rd18-blocked-postrec"),
                op.getId(), opAuths, "127.0.0.1", "corr-rd18-postrec"
            )).getErrorCode());
        assertZeroPendingReservationsAndOrders(port.getId(), "Post-recovery pre-obs entry must leave zero reservations");

        // 4. Fresh observation on BTCUSD unlocks BTC ONLY; ETH & PAXG stay blocked!
        recordFreshObservation("BTCUSD", "50040.00", "50050.00", "50045.00", Instant.now(), op.getId());
        Map<String, InstrumentFeedHealthItem> perInstRecovery = bySymbol(marketDataHealthService.getHealthSummary());
        assertTrue(perInstRecovery.get("BTC").entryPermitted(), "Fresh BTC observation unlocks BTC");
        assertFalse(perInstRecovery.get("ETH").entryPermitted(), "Unrefreshed ETH must remain blocked");
        assertFalse(perInstRecovery.get("PAXG").entryPermitted(), "Unrefreshed PAXG must remain blocked");
        marketDataHealthService.assertHealthyForEntry(btc);
        assertEquals("MARKET_DATA_UNSAFE_FOR_ENTRY", assertThrows(BusinessRuleViolationException.class,
            () -> marketDataHealthService.assertHealthyForEntry(eth)).getErrorCode());

        // 5. Close BTC position cleanly & test Redis recovery when peer holds GET_LOCK -> coordinator stays fenced!
        paperOperationalRiskService.executeControlledPaperEmergencyClose(
            new TriggerPaperEmergencyCloseRequest(portUuid, "Close RD18 test position", new BigDecimal("50045.00"), null, null),
            riskOfficer.getId(),
            authorities(RbacConstants.PERM_KILL_SWITCH_TRIGGER, RbacConstants.PERM_ORDER_MANUAL_EXIT,
                RbacConstants.PERM_RISK_READ, RbacConstants.PERM_PAPER_READ,
                RbacConstants.PERM_PORTFOLIO_READ, RbacConstants.PERM_AUDIT_READ),
            "127.0.0.1", "corr-rd18-close"
        );

        RedisRespTransport transport = new TcpRespRedisTransport(marketDataProperties);
        PaperMarketDataInstanceCoordinator peerCoord = PaperMarketDataInstanceCoordinator.createForTesting(
            dataSource, marketDataProperties, transport, serviceHealthEventRepository, Clock.systemUTC(), true, false
        );
        try {
            redisMock.setOutage(true);
            assertFalse(peerCoord.inspectCoordinationStatus().authorizedForEntries());
            redisMock.setOutage(false);
            var peerPost = peerCoord.inspectCoordinationStatus();
            assertFalse(peerPost.singleInstanceActiveLeader(), "Peer must stay fenced when another instance holds GET_LOCK");
            assertFalse(peerPost.authorizedForEntries());
            assertEquals("MARKET_DATA_MULTI_INSTANCE_STANDBY", assertThrows(
                BusinessRuleViolationException.class, peerCoord::assertAuthorizedForPaperEntries
            ).getErrorCode());
        } finally {
            peerCoord.releaseLease();
        }
    }

    @Test
    @Order(4)
    void low1701ResolveAmbiguousOrderReleasesReservationViaLockedPortfolioSafelyAcrossRacesAndRollbacks() throws Exception {
        UserEntity op = ensureUser("op_ambig18", RbacConstants.ROLE_OPERATOR);
        UserEntity otherOp = ensureUser("other_ambig18", RbacConstants.ROLE_OPERATOR);
        UserEntity riskOfficer = ensureUser("risk_ambig18", RbacConstants.ROLE_RISK_OFFICER);
        String jwtOp = loginJwt("op_ambig18");
        String jwtRisk = loginJwt("risk_ambig18");

        String portUuid = createAndSeedPaperPortfolio(jwtOp, "Ambig18 Port", "INR", new BigDecimal("50000.00000000"));
        PortfolioEntity port = portfolioRepository.findByExternalUuid(UUID.fromString(portUuid)).orElseThrow();
        RiskConfigurationEntity rc = ensureRiskConfig(op, jwtRisk, "AMB18_RISK");
        StrategyVersionEntity sv = ensurePaperStrategy(op, "amb18-strat");
        PaperTradingSessionEntity sess = createSession(op, port, sv, rc);

        ExchangeEntity delta = exchangeRepository.findByExchangeCode("DELTA_INDIA").orElseThrow();
        InstrumentEntity btc = ensureInstrument("BTC", "Bitcoin");
        ExchangeContractSpecEntity btcSpec = ensureValidSpec(delta, btc, "BTCUSD", 27L, "BTC");

        Collection<GrantedAuthority> opAuths = authorities(
            RbacConstants.PERM_PAPER_TRADE_EXECUTE, RbacConstants.PERM_PAPER_READ, RbacConstants.PERM_PORTFOLIO_READ
        );
        Collection<GrantedAuthority> riskAuths = authorities(
            RbacConstants.PERM_KILL_SWITCH_TRIGGER, RbacConstants.PERM_ORDER_MANUAL_EXIT,
            RbacConstants.PERM_RISK_READ, RbacConstants.PERM_PAPER_READ,
            RbacConstants.PERM_PORTFOLIO_READ, RbacConstants.PERM_AUDIT_READ
        );
        authenticateUser(op, opAuths);
        recordFreshObservation("BTCUSD", "50000.00", "50010.00", "50005.00", Instant.now(), op.getId());

        // A. Happy path + failed unauthorized rollback + retry + duplicate replay
        PaperOrderResponse ordA = createAmbiguousOrderWithFullPersistedFill(sess, port, btc, btcSpec, op, opAuths, "ambig18-a");
        UUID ordAUuid = UUID.fromString(ordA.externalUuid());

        // Wrong owner attempt rolls back cleanly without releasing reservation or clearing paper-unknown
        authenticateUser(otherOp, opAuths);
        assertThrows(UnauthorizedOperationException.class, () ->
            paperTradingReconciliationService.resolveAmbiguousOrder(
                ordAUuid, new RecoverPaperOrderRequest("Unauthorized retry"),
                otherOp.getId(), opAuths, "127.0.0.1", "corr-amb-unauth"
            )
        );
        PaperOrderEntity ordAAfterFail = paperOrderRepository.findByExternalUuid(ordAUuid).orElseThrow();
        assertEquals(OrderStatus.SUBMITTED, ordAAfterFail.getStatus());
        assertEquals(OutboxPublishStatus.PENDING, findOutboxByKey("paper-unknown:" + ordAAfterFail.getId()).getPublishStatus());
        assertEquals(OutboxPublishStatus.PENDING, findReservationOutbox(port.getId(), ordAAfterFail.getIdempotencyKey()).getPublishStatus());

        // Owner retries cleanly -> releases reservation via releaseReservationForLockedPortfolio -> FILLED
        authenticateUser(op, opAuths);
        PaperOrderResponse resolvedA = paperTradingReconciliationService.resolveAmbiguousOrder(
            ordAUuid, new RecoverPaperOrderRequest("Owner reconcile full persisted fill"),
            op.getId(), opAuths, "127.0.0.1", "corr-amb-ok"
        );
        assertEquals(OrderStatus.FILLED, resolvedA.status());
        assertEquals(OutboxPublishStatus.PUBLISHED, findOutboxByKey("paper-unknown:" + ordAAfterFail.getId()).getPublishStatus());
        assertEquals(OutboxPublishStatus.PUBLISHED, findReservationOutbox(port.getId(), ordAAfterFail.getIdempotencyKey()).getPublishStatus());

        // Ledger & order reconciliation after resolution + reservation release must be BALANCED with 0 ambiguous orders
        var reconAfterA = paperTradingReconciliationService.reconcilePortfolio(
            UUID.fromString(portUuid), "INR", op.getId(), false, "127.0.0.1", "corr-recon-18"
        );
        assertTrue(reconAfterA.balanced(), () -> "Expected balanced reconciliation after resolution: " + reconAfterA.discrepancyNotes());
        assertEquals(0, reconAfterA.ambiguousOrdersCount());

        // Duplicate replay rejected cleanly
        assertEquals("ORDER_NOT_AMBIGUOUS", assertThrows(BusinessRuleViolationException.class, () ->
            paperTradingReconciliationService.resolveAmbiguousOrder(
                ordAUuid, new RecoverPaperOrderRequest("Duplicate replay check"),
                op.getId(), opAuths, "127.0.0.1", "corr-amb-dup"
            )
        ).getErrorCode());

        // B. Concurrent duplicate resolveAmbiguousOrder calls on the same order -> 1 wins, 1 rejects cleanly, 0 deadlocks
        PaperOrderResponse ordB = createAmbiguousOrderWithFullPersistedFill(sess, port, btc, btcSpec, op, opAuths, "ambig18-b");
        UUID ordBUuid = UUID.fromString(ordB.externalUuid());
        ExecutorService pool2 = Executors.newFixedThreadPool(2);
        CountDownLatch readyB = new CountDownLatch(2);
        CountDownLatch goB = new CountDownLatch(1);
        List<PaperOrderResponse> successesB = new ArrayList<>();
        List<String> expectedRejectsB = new ArrayList<>();
        List<Throwable> unexpectedB = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            final int idx = i;
            pool2.submit(() -> {
                authenticateUser(op, opAuths);
                readyB.countDown();
                awaitLatch(goB);
                try {
                    PaperOrderResponse r = paperTradingReconciliationService.resolveAmbiguousOrder(
                        ordBUuid, new RecoverPaperOrderRequest("Concurrent resolve " + idx),
                        op.getId(), opAuths, "127.0.0.1", "corr-conc-b-" + idx
                    );
                    synchronized (successesB) {
                        successesB.add(r);
                    }
                } catch (BusinessRuleViolationException ex) {
                    synchronized (expectedRejectsB) {
                        expectedRejectsB.add(ex.getErrorCode());
                    }
                } catch (Throwable t) {
                    synchronized (unexpectedB) {
                        unexpectedB.add(t);
                    }
                } finally {
                    SecurityContextHolder.clearContext();
                }
            });
        }
        awaitLatch(readyB);
        goB.countDown();
        pool2.shutdown();
        assertTrue(pool2.awaitTermination(20, TimeUnit.SECONDS));
        assertTrue(unexpectedB.isEmpty(), () -> "Unexpected errors:\n" + dumpErrorsAndInnoDbStatus(unexpectedB));
        assertEquals(1, successesB.size());
        assertEquals(List.of("ORDER_NOT_AMBIGUOUS"), expectedRejectsB);

        // C. High-contention lock-order race: resolveAmbiguousOrder vs evaluateEntry(external_uuid) vs emergencyClose(id)
        PaperOrderResponse ordC = createAmbiguousOrderWithFullPersistedFill(sess, port, btc, btcSpec, op, opAuths, "ambig18-c");
        UUID ordCUuid = UUID.fromString(ordC.externalUuid());

        ExecutorService pool3 = Executors.newFixedThreadPool(3);
        CountDownLatch ready3 = new CountDownLatch(3);
        CountDownLatch go3 = new CountDownLatch(1);
        List<Throwable> raceErrors = new ArrayList<>();

        Future<?> fResolve = pool3.submit(() -> {
            authenticateUser(op, opAuths);
            ready3.countDown();
            awaitLatch(go3);
            try {
                paperTradingReconciliationService.resolveAmbiguousOrder(
                    ordCUuid, new RecoverPaperOrderRequest("Cross-path race resolution"),
                    op.getId(), opAuths, "127.0.0.1", "corr-race-resolve"
                );
            } catch (BusinessRuleViolationException | CannotAcquireLockException | DeadlockLoserDataAccessException ex) {
                if (ex instanceof DeadlockLoserDataAccessException) {
                    synchronized (raceErrors) {
                        raceErrors.add(ex);
                    }
                }
            } catch (Throwable t) {
                synchronized (raceErrors) {
                    raceErrors.add(t);
                }
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        Future<RiskEvaluationDecision> fEval = pool3.submit(() -> {
            authenticateUser(op, opAuths);
            ready3.countDown();
            awaitLatch(go3);
            try {
                return portfolioRiskManager.evaluateEntry(
                    new RiskEntryEvaluationRequest(
                        portUuid, AccountScope.PAPER, sv.getExternalUuid().toString(),
                        btc.getExternalUuid().toString(), btcSpec.getExternalUuid().toString(), false,
                        TradeSide.LONG, new BigDecimal("50000.00"), new BigDecimal("49500.00"),
                        new BigDecimal("0.005000000000"), new BigDecimal("2.0000"),
                        new BigDecimal("5.00"), new BigDecimal("5.00"),
                        "race-eval-18", true, "AMB18_RISK"
                    ),
                    op.getId(), opAuths, "127.0.0.1", "corr-race-eval"
                );
            } catch (BusinessRuleViolationException expectedIgnored) {
                return null;
            } catch (Throwable t) {
                synchronized (raceErrors) {
                    raceErrors.add(t);
                }
                return null;
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        Future<PaperEmergencyCloseResponse> fEmergency = pool3.submit(() -> {
            authenticateUser(riskOfficer, riskAuths);
            ready3.countDown();
            awaitLatch(go3);
            try {
                return paperOperationalRiskService.executeControlledPaperEmergencyClose(
                    new TriggerPaperEmergencyCloseRequest(
                        portUuid, "Emergency close vs resolveAmbiguousOrder race",
                        new BigDecimal("50005.00"), null, null
                    ),
                    riskOfficer.getId(), riskAuths, "127.0.0.1", "corr-race-em"
                );
            } catch (Throwable t) {
                synchronized (raceErrors) {
                    raceErrors.add(t);
                }
                return null;
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        awaitLatch(ready3);
        go3.countDown();
        fResolve.get(30, TimeUnit.SECONDS);
        RiskEvaluationDecision evalRes = fEval.get(30, TimeUnit.SECONDS);
        fEmergency.get(30, TimeUnit.SECONDS);
        pool3.shutdownNow();

        assertTrue(raceErrors.isEmpty(), () -> "Deadlock/unexpected race failures:\n" + dumpErrorsAndInnoDbStatus(raceErrors));
        if (evalRes != null && evalRes.allowed() && evalRes.reservationIdempotencyKey() != null) {
            authenticateUser(op, opAuths);
            try {
                portfolioRiskManager.releaseReservation(
                    new ReleaseRiskReservationRequest(portUuid, "race-eval-18", "Release standalone race eval reservation"),
                    op.getId(), opAuths, "127.0.0.1", "corr-rel-race-eval"
                );
            } catch (BusinessRuleViolationException ignored) {
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
        assertZeroPendingReservationsAndOrdersAfterCleanup(port.getId(), ordCUuid, op, opAuths, riskOfficer, riskAuths, portUuid);
    }

    private void assertZeroPendingReservationsAndOrdersAfterCleanup(
        Long portfolioId,
        UUID ordCUuid,
        UserEntity op,
        Collection<GrantedAuthority> opAuths,
        UserEntity riskOfficer,
        Collection<GrantedAuthority> riskAuths,
        String portUuid
    ) {
        // Ensure any remaining ambiguous marker/eval reservation finishes cleanly on retry
        PaperOrderEntity ordC = paperOrderRepository.findByExternalUuid(ordCUuid).orElseThrow();
        if (ordC.getStatus() == OrderStatus.SUBMITTED || ordC.getStatus() == OrderStatus.ACKNOWLEDGED) {
            authenticateUser(op, opAuths);
            try {
                paperTradingReconciliationService.resolveAmbiguousOrder(
                    ordCUuid, new RecoverPaperOrderRequest("Post-race deterministic finalize"),
                    op.getId(), opAuths, "127.0.0.1", "corr-postrace-res"
                );
            } catch (BusinessRuleViolationException ignored) {
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
        authenticateUser(riskOfficer, riskAuths);
        try {
            paperOperationalRiskService.executeControlledPaperEmergencyClose(
                new TriggerPaperEmergencyCloseRequest(
                    portUuid, "Post-race idempotent cleanup",
                    new BigDecimal("50005.00"), null, null
                ),
                riskOfficer.getId(), riskAuths, "127.0.0.1", "corr-postrace-em"
            );
        } finally {
            SecurityContextHolder.clearContext();
        }
        assertZeroPendingReservationsAndOrders(portfolioId, "All orders & RISK_RESERVATION outbox entries must resolve cleanly");
    }

    private PaperOrderResponse createAmbiguousOrderWithFullPersistedFill(
        PaperTradingSessionEntity sess,
        PortfolioEntity port,
        InstrumentEntity btc,
        ExchangeContractSpecEntity btcSpec,
        UserEntity op,
        Collection<GrantedAuthority> opAuths,
        String keyPrefix
    ) {
        authenticateUser(op, opAuths);
        PaperOrderResponse created = paperTradingService.submitEntrySignal(
            entryReq(sess, btc, btcSpec, "0.005000000000", "50000.00", "49500.00", keyPrefix),
            op.getId(), opAuths, "127.0.0.1", "corr-" + keyPrefix
        );
        UUID ordUuid = UUID.fromString(created.externalUuid());
        new TransactionTemplate(transactionManager).executeWithoutResult(st -> {
            PaperOrderEntity ord = paperOrderRepository.findByExternalUuid(ordUuid).orElseThrow();
            PaperOrderFillEntity fill = new PaperOrderFillEntity();
            fill.setExternalUuid(UuidV7Generator.generate());
            fill.setPaperOrder(ord);
            fill.setFillSequence((short) 1);
            fill.setFillQty(new BigDecimal("0.005000000000"));
            fill.setFillPrice(new BigDecimal("50000.00000000"));
            fill.setSimulatedFee(BigDecimal.ZERO);
            fill.setSimulatedSlippageBps(BigDecimal.ZERO);
            fill.setFilledAtUtc(Instant.now());
            paperOrderFillRepository.saveAndFlush(fill);
        });
        return paperOrderService.markOrderAmbiguousUnknown(
            ordUuid,
            new MarkPaperOrderAmbiguousRequest("Simulated interrupted fill commit for " + keyPrefix),
            op.getId(), "127.0.0.1", "corr-amb-" + keyPrefix
        );
    }

    private OutboxEventEntity findReservationOutbox(Long portfolioId, String orderKey) {
        return findOutboxByKey("risk-res:" + portfolioId + ":" + orderKey);
    }

    private OutboxEventEntity findOutboxByKey(String idempotencyKey) {
        return new TransactionTemplate(transactionManager).execute(st ->
            outboxEventRepository.findByIdempotencyKeyForUpdate(idempotencyKey).orElseThrow()
        );
    }

    private InstrumentFeedHealthItem recordFreshObservation(
        String exSym, String bid, String ask, String mark, Instant ts, Long userId
    ) {
        return marketDataHealthService.recordObservation(
            new RecordMarketObservationRequest(
                exSym, new BigDecimal(bid), new BigDecimal(ask), new BigDecimal(mark), ts, null, false, null
            ),
            null, userId, "corr-obs-" + SEQ.incrementAndGet()
        );
    }

    private static Map<String, InstrumentFeedHealthItem> bySymbol(MarketDataHealthSummaryResponse resp) {
        return resp.instruments().stream()
            .collect(Collectors.toMap(InstrumentFeedHealthItem::instrumentSymbol, Function.identity()));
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
        UserEntity op, PortfolioEntity port, StrategyVersionEntity sv, RiskConfigurationEntity rc
    ) {
        return new TransactionTemplate(transactionManager).execute(st -> {
            PaperTradingSessionEntity sess = new PaperTradingSessionEntity();
            sess.setExternalUuid(UuidV7Generator.generate());
            sess.setUser(op);
            sess.setPortfolio(port);
            sess.setStrategyVersion(sv);
            sess.setRiskConfiguration(rc);
            sess.setSessionStatus(PaperSessionStatus.RUNNING);
            sess.setLeverage(new BigDecimal("2.0000"));
            sess.setRiskPerTradePct(new BigDecimal("0.5000"));
            sess.setConfigSnapshotJson("{\"remediation18\":true}");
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
            sp.setEffectiveFromUtc(Instant.now().minusSeconds(3600L + SEQ.incrementAndGet()).truncatedTo(ChronoUnit.MICROS));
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
                throw new IllegalStateException("Timed out waiting on latch.");
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ie);
        }
    }

    private static String expectedAdvisoryLockName() throws Exception {
        byte[] hash = MessageDigest.getInstance("SHA-256").digest(DISPOSABLE_DB.getBytes(StandardCharsets.UTF_8));
        return "af:pmd:" + HexFormat.of().formatHex(hash).substring(0, 32);
    }

    private static Connection openRootDbConnection() throws Exception {
        return DriverManager.getConnection(
            "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
                + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
            "root", ""
        );
    }

    private static Long queryIsUsedLock(Connection conn, String lockName) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT IS_USED_LOCK(?)")) {
            ps.setString(1, lockName);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    Number n = (Number) rs.getObject(1);
                    return n == null ? null : n.longValue();
                }
                return null;
            }
        }
    }

    private static boolean isConnectionAliveInProcesslist(Connection conn, long connId) throws Exception {
        try (PreparedStatement ps = conn.prepareStatement("SELECT COUNT(*) FROM information_schema.processlist WHERE ID = ?")) {
            ps.setLong(1, connId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getLong(1) > 0;
            }
        }
    }

    private static void waitUntilLockOwnerChangesOrClears(Connection conn, String lockName, long killedId) throws Exception {
        long deadline = System.currentTimeMillis() + 10_000L;
        while (System.currentTimeMillis() < deadline) {
            Long owner = queryIsUsedLock(conn, lockName);
            if ((owner == null || owner != killedId) && !isConnectionAliveInProcesslist(conn, killedId)) {
                return;
            }
            Thread.sleep(50L);
        }
        throw new AssertionError("Timed out waiting for killed MySQL session " + killedId + " to clear.");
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

    /**
     * Minimal loopback TCP RESP2 test double supporting toggleable outage/recovery on the same port.
     * NOT a real Redis server daemon; used only because no Redis daemon binary is installed on host.
     */
    private static final class ControllableLoopbackRespServer implements AutoCloseable {
        private final ServerSocket server;
        private volatile boolean outage = false;
        private volatile boolean closed = false;

        ControllableLoopbackRespServer() throws IOException {
            this.server = new ServerSocket(0);
            Thread t = new Thread(this::acceptLoop, "loopback-resp-18");
            t.setDaemon(true);
            t.start();
        }

        int getPort() {
            return server.getLocalPort();
        }

        void setOutage(boolean outage) {
            this.outage = outage;
        }

        private void acceptLoop() {
            while (!closed) {
                try {
                    Socket sock = server.accept();
                    Thread handler = new Thread(() -> handleClient(sock), "loopback-resp-18-client");
                    handler.setDaemon(true);
                    handler.start();
                } catch (IOException ex) {
                    if (!closed) {
                        // ignore transient close race
                    }
                }
            }
        }

        private void handleClient(Socket sock) {
            try (sock) {
                BufferedInputStream in = new BufferedInputStream(sock.getInputStream());
                OutputStream out = sock.getOutputStream();
                while (!closed && !sock.isClosed()) {
                    List<String> args = readRespCommand(in);
                    if (args == null || args.isEmpty()) {
                        return;
                    }
                    if (outage) {
                        out.write("-ERR simulated Redis outage\r\n".getBytes(StandardCharsets.UTF_8));
                        out.flush();
                        return;
                    }
                    String cmd = args.get(0).toUpperCase();
                    if ("PING".equals(cmd)) {
                        out.write("+PONG\r\n".getBytes(StandardCharsets.UTF_8));
                    } else if ("SET".equals(cmd)) {
                        out.write("+OK\r\n".getBytes(StandardCharsets.UTF_8));
                    } else if ("GET".equals(cmd)) {
                        out.write("$-1\r\n".getBytes(StandardCharsets.UTF_8));
                    } else {
                        out.write("+OK\r\n".getBytes(StandardCharsets.UTF_8));
                    }
                    out.flush();
                }
            } catch (IOException ignored) {
            }
        }

        private static List<String> readRespCommand(InputStream in) throws IOException {
            int first = in.read();
            if (first == -1) {
                return null;
            }
            if (first != '*') {
                return null;
            }
            int count = Integer.parseInt(readLine(in));
            List<String> parts = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                int dollar = in.read();
                if (dollar != '$') {
                    throw new EOFException("Expected $ bulk header");
                }
                int len = Integer.parseInt(readLine(in));
                byte[] bytes = in.readNBytes(len);
                readLine(in);
                parts.add(new String(bytes, StandardCharsets.UTF_8));
            }
            return parts;
        }

        private static String readLine(InputStream in) throws IOException {
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            int prev = -1;
            int cur;
            while ((cur = in.read()) != -1) {
                if (prev == '\r' && cur == '\n') {
                    byte[] arr = buf.toByteArray();
                    return new String(arr, 0, Math.max(0, arr.length - 1), StandardCharsets.UTF_8);
                }
                buf.write(cur);
                prev = cur;
            }
            throw new EOFException("EOF in RESP line");
        }

        @Override
        public void close() throws IOException {
            closed = true;
            server.close();
        }
    }
}
