package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.LiveOrderIntent;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.NotificationPreferenceRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.NotificationTemplateRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.TradingSessionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.notification.NotificationPreferenceService;
import com.algoforge.service.notification.NotificationService;
import com.algoforge.service.notification.NotificationTemplateService;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceUpsertRequest;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.dto.NotificationDtos.RenderedNotificationContent;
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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Isolated disposable MySQL 8.0.46 verification for Phase 16.4.2.9.2.2:
 * V13 NotificationEntity schema mapping, NotificationTemplateService,
 * NotificationPreferenceService (concurrency, minSeverity, mute expiry, defaults),
 * and NotificationService (per-user idempotency, live/paper mutual exclusion, ownership,
 * mark-read/soft-delete idempotency, mark-all-read, unread counts, and deterministic pagination).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class NotificationServiceIntegrationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_notif_svc_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;

    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired private DataSource dataSource;
    @Autowired private NotificationTemplateService templateService;
    @Autowired private NotificationPreferenceService preferenceService;
    @Autowired private NotificationService notificationService;

    @Autowired private NotificationTemplateRepository templateRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationPreferenceRepository preferenceRepository;

    @Autowired private UserRepository userRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private ExchangeContractSpecRepository contractSpecRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private RiskProfileRepository riskProfileRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository deploymentRecordRepository;
    @Autowired private PaperTradingSessionRepository paperSessionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private TradingSessionRepository tradingSessionRepository;
    @Autowired private OrderRepository orderRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));

        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-notif-svc-");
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
            throw new IllegalStateException(
                "Failed to initialize disposable MySQL data dir: " + readLogTail(logFile)
            );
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
            new Thread(NotificationServiceIntegrationTest::cleanupDisposableMySql)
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
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "12");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> runtimeUrl);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
        registry.add("algoforge.exchange.delta-india.enabled", () -> "false");
    }

    @Test
    void confirmsIsolatedDisposableDatabaseAndV13TemplatesWithStrictPlaceholderSubstitution() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", conn.getCatalog());
            assertEquals(DISPOSABLE_DB, conn.getCatalog());
        }

        // All 8 V13 seeded templates validate as active
        List<String> expectedTemplates = List.of(
            "RISK_KILL_SWITCH",
            "RISK_LIMIT_BREACH",
            "PAPER_ORDER_UNKNOWN",
            "PAPER_FILL",
            "PAPER_POSITION_CLOSED",
            "AUTH_SECURITY_ALERT",
            "STRATEGY_VALIDATION_FAILED",
            "STRATEGY_DEPLOYMENT_FAILED"
        );
        for (String code : expectedTemplates) {
            NotificationTemplateEntity active = templateService.getActiveTemplate(code);
            assertTrue(active.getIsActive());
            RenderedNotificationContent rendered = templateService.render(code, null, null, null, Map.of());
            assertEquals(code, rendered.templateCode());
            assertEquals(active.getCategory(), rendered.category());
            assertEquals(active.getTitlePattern(), rendered.title());
        }

        // Whitelisted placeholder substitution & BigDecimal plain formatting without expression evaluation
        RenderedNotificationContent customSubstituted = templateService.render(
            "PAPER_FILL",
            null,
            "Filled {symbol} {side}",
            "Qty={quantity}, Price={price}, Expr=${1+1}",
            Map.of(
                "symbol", "BTCUSD",
                "side", "LONG",
                "quantity", new BigDecimal("0.0100"),
                "price", new BigDecimal("95000.50")
            )
        );
        assertEquals("Filled BTCUSD LONG", customSubstituted.title());
        assertEquals("Qty=0.0100, Price=95000.50, Expr=${1+1}", customSubstituted.message());

        // Unsupported placeholder parameter keys rejected strictly
        assertThrows(
            BusinessRuleViolationException.class,
            () -> templateService.render(
                "PAPER_FILL",
                null,
                "Bad {script}",
                "Body",
                Map.of("script", "System.exit(1)")
            )
        );

        // Fallback works cleanly when unknown template code provides explicit title/message
        RenderedNotificationContent fallback = templateService.render(
            "CUSTOM_FALLBACK_CODE",
            NotificationCategory.WARNING,
            "Custom Fallback",
            "Fallback body text",
            Map.of()
        );
        assertEquals(NotificationCategory.WARNING, fallback.category());
        assertEquals("Custom Fallback", fallback.title());

        // Deactivated DB template is rejected cleanly
        NotificationTemplateEntity customTpl = new NotificationTemplateEntity();
        customTpl.setTemplateCode("TEMP_DISABLED_ALERT");
        customTpl.setCategory(NotificationCategory.WARNING);
        customTpl.setTitlePattern("Disabled");
        customTpl.setBodyPattern("Should not render");
        customTpl.setIsActive(Boolean.FALSE);
        templateRepository.saveAndFlush(customTpl);

        assertThrows(
            BusinessRuleViolationException.class,
            () -> templateService.getActiveTemplate("TEMP_DISABLED_ALERT")
        );
        assertThrows(
            BusinessRuleViolationException.class,
            () -> templateService.render("TEMP_DISABLED_ALERT", null, null, null, Map.of())
        );
    }

    @Test
    void notificationIdempotencyConcurrencyCrossUserIsolationAndLiveVsPaperMutualExclusion() throws Exception {
        UserEntity userA = createUser("notif_user_a");
        UserEntity userB = createUser("notif_user_b");

        InstrumentEntity btc = ensureInstrument("BTCUSD", "Bitcoin Perpetual");
        ExchangeEntity delta = ensureExchange("DELTA_INDIA", "Delta Exchange India");
        ExchangeAccountEntity exchAcct = createExchangeAccount(userA, delta, "acct-live-sim");
        ExchangeContractSpecEntity spec = ensureContractSpec(delta, btc, "BTCUSD");
        PortfolioEntity paperPortfolio = createPortfolio(userA, AccountScope.PAPER, null, "Paper Vault");
        PortfolioEntity livePortfolio = createPortfolio(userA, AccountScope.LIVE, exchAcct, "Live Vault");
        RiskConfigurationEntity paperRiskCfg = createRiskConfig(userA, TradingMode.PAPER, "PAPER_DEF");
        RiskConfigurationEntity liveRiskCfg = createRiskConfig(userA, TradingMode.LIVE, "LIVE_DEF");
        StrategyVersionEntity strategyVer = createStrategyVersion(userA, "notif-strat-v1");

        PaperTradingSessionEntity paperSession1 = createPaperSession(userA, strategyVer, paperRiskCfg, paperPortfolio);
        PaperTradingSessionEntity paperSession2 = createPaperSession(userA, strategyVer, paperRiskCfg, paperPortfolio);
        PaperOrderEntity paperOrder = createPaperOrder(paperSession1, btc, "notif-po-1", "notif-po-idem-1");

        StrategyDeploymentRecordEntity depRecord = createDeploymentRecord(strategyVer, userA, exchAcct);
        TradingSessionEntity liveSession = createTradingSession(userA, strategyVer, exchAcct, liveRiskCfg, livePortfolio, depRecord);
        OrderEntity liveOrder = createLiveOrder(liveSession, exchAcct, btc, spec, userA, "notif-lo-1", "notif-lo-idem-1");

        // 2 & 5. Valid paper-order notification
        NotificationResponse paperResp = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(),
            "PAPER_FILL",
            null,
            "PAPER",
            null,
            null,
            Map.of(),
            Map.of("fillQty", "0.0100", "symbol", "BTCUSD"),
            "paper-fill-unique-1",
            "corr-paper-1",
            strategyVer.getExternalUuid(),
            null,
            paperSession1.getExternalUuid(),
            paperOrder.getExternalUuid(),
            null
        ));
        assertNotNull(paperResp.externalUuid());
        assertEquals(NotificationCategory.INFORMATIONAL, paperResp.category());
        assertEquals("PAPER_FILL", paperResp.templateCode());
        assertEquals(paperSession1.getExternalUuid(), paperResp.paperTradingSessionUuid());
        assertEquals(paperOrder.getExternalUuid(), paperResp.paperOrderUuid());
        assertNull(paperResp.orderUuid());
        assertNotNull(paperResp.createdAtUtc());

        // 5. Valid live-order notification
        NotificationResponse liveResp = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(),
            null,
            NotificationCategory.WARNING,
            "EXECUTION",
            "Live Order Warning",
            "Simulated live order warning reference check",
            Map.of(),
            null,
            "live-ord-unique-1",
            "corr-live-1",
            null,
            liveOrder.getExternalUuid(),
            null,
            null,
            null
        ));
        assertEquals(liveOrder.getExternalUuid(), liveResp.orderUuid());
        assertNull(liveResp.paperOrderUuid());
        assertNull(liveResp.paperTradingSessionUuid());

        // 5. Mutual exclusion between live order and paper order / paper session
        BusinessRuleViolationException conflictEx = assertThrows(
            BusinessRuleViolationException.class,
            () -> notificationService.createNotification(new CreateNotificationCommand(
                userA.getId(),
                "PAPER_FILL",
                null,
                "PAPER",
                null,
                null,
                Map.of(),
                null,
                "conflict-1",
                null,
                null,
                liveOrder.getExternalUuid(),
                null,
                paperOrder.getExternalUuid(),
                null
            ))
        );
        assertEquals("CONFLICTING_ORDER_REFERENCE", conflictEx.getErrorCode());

        assertThrows(
            BusinessRuleViolationException.class,
            () -> notificationService.createNotification(new CreateNotificationCommand(
                userA.getId(),
                "PAPER_FILL",
                null,
                "PAPER",
                null,
                null,
                Map.of(),
                null,
                "conflict-2",
                null,
                null,
                liveOrder.getExternalUuid(),
                paperSession1.getExternalUuid(),
                null,
                null
            ))
        );

        // Paper order vs mismatched paper session rejected
        assertThrows(
            BusinessRuleViolationException.class,
            () -> notificationService.createNotification(new CreateNotificationCommand(
                userA.getId(),
                "PAPER_FILL",
                null,
                "PAPER",
                null,
                null,
                Map.of(),
                null,
                "mismatch-1",
                null,
                null,
                null,
                paperSession2.getExternalUuid(),
                paperOrder.getExternalUuid(),
                null
            ))
        );

        // 3. Sequential duplicate idempotency replay returns identical externalUuid
        NotificationResponse replay = notificationService.createNotification(new CreateNotificationCommand(
            userA.getId(),
            "PAPER_FILL",
            null,
            "PAPER",
            null,
            null,
            Map.of(),
            null,
            "paper-fill-unique-1",
            "corr-paper-replay",
            null,
            null,
            null,
            null,
            null
        ));
        assertEquals(paperResp.externalUuid(), replay.externalUuid());

        // 4. Cross-user idempotency isolation: same idempotencyKey allowed for User B
        NotificationResponse userBResp = notificationService.createNotification(new CreateNotificationCommand(
            userB.getId(),
            "PAPER_FILL",
            null,
            "PAPER",
            null,
            null,
            Map.of(),
            null,
            "paper-fill-unique-1",
            "corr-user-b",
            null,
            null,
            null,
            null,
            null
        ));
        assertNotEquals(paperResp.externalUuid(), userBResp.externalUuid());

        // 3. Concurrent multi-thread idempotency race on same (userA, raceKey) creates exactly 1 row
        int threads = 8;
        String raceKey = "concurrent-race-key-" + UUID.randomUUID();
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<UUID> returnedUuids = new ArrayList<>();
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<NotificationResponse>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(start.await(10, TimeUnit.SECONDS));
                    return notificationService.createNotification(new CreateNotificationCommand(
                        userA.getId(),
                        "RISK_LIMIT_BREACH",
                        null,
                        "RISK",
                        null,
                        null,
                        Map.of(),
                        null,
                        raceKey,
                        "corr-race",
                        null,
                        null,
                        null,
                        null,
                        null
                    ));
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            start.countDown();
            for (Future<NotificationResponse> f : futures) {
                returnedUuids.add(f.get(15, TimeUnit.SECONDS).externalUuid());
            }
        }
        assertEquals(1, new HashSet<>(returnedUuids).size());
        assertTrue(notificationRepository.findByUser_IdAndIdempotencyKey(userA.getId(), raceKey).isPresent());
    }

    @Test
    void preferenceUpsertConcurrencySeverityFilteringMuteExpiryAndDefaultsWorkCorrectly() throws Exception {
        UserEntity user = createUser("pref_user");

        // Default behavior when no preference row exists
        NotificationPreferenceResponse defaultPref = preferenceService.getPreferenceOrDefault(user.getId(), "RISK");
        assertTrue(defaultPref.inAppEnabled());
        assertTrue(defaultPref.websocketToastEnabled());
        assertEquals(NotificationCategory.INFORMATIONAL, defaultPref.minSeverity());
        assertFalse(defaultPref.currentlyMuted());

        NotificationDeliveryEligibility defaultElig = preferenceService.evaluateDelivery(
            user.getId(), "RISK", NotificationCategory.INFORMATIONAL
        );
        assertTrue(defaultElig.inAppAllowed());
        assertTrue(defaultElig.websocketToastAllowed());
        assertFalse(defaultElig.muted());

        // 6. Concurrent upserts on same (user, eventSource) succeed cleanly with 1 row
        int threads = 10;
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(threads)) {
            List<Future<NotificationPreferenceResponse>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                final boolean toastEnabled = (i % 2 == 0);
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    assertTrue(go.await(10, TimeUnit.SECONDS));
                    return preferenceService.upsertPreference(
                        user.getId(),
                        "RISK",
                        new NotificationPreferenceUpsertRequest(true, toastEnabled, NotificationCategory.WARNING, null)
                    );
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<NotificationPreferenceResponse> f : futures) {
                assertNotNull(f.get(15, TimeUnit.SECONDS));
            }
        }
        assertEquals(1, preferenceRepository.findByUser_IdOrderByEventSourceAscIdAsc(user.getId()).size());

        // 7. Minimum severity filtering (WARNING allows CRITICAL+WARNING, suppresses INFORMATIONAL)
        assertTrue(preferenceService.isInAppEnabled(user.getId(), "RISK", NotificationCategory.CRITICAL));
        assertTrue(preferenceService.isInAppEnabled(user.getId(), "RISK", NotificationCategory.WARNING));
        assertFalse(preferenceService.isInAppEnabled(user.getId(), "RISK", NotificationCategory.INFORMATIONAL));

        preferenceService.upsertPreference(
            user.getId(),
            "RISK",
            new NotificationPreferenceUpsertRequest(true, false, NotificationCategory.CRITICAL, null)
        );
        NotificationDeliveryEligibility critElig = preferenceService.evaluateDelivery(
            user.getId(), "RISK", NotificationCategory.CRITICAL
        );
        assertTrue(critElig.inAppAllowed());
        assertFalse(critElig.websocketToastAllowed());
        assertFalse(preferenceService.isInAppEnabled(user.getId(), "RISK", NotificationCategory.WARNING));

        // 8. Mute-until future suppresses delivery; expired mute restores delivery
        Instant futureMute = Instant.now().plus(5, ChronoUnit.MINUTES);
        preferenceService.upsertPreference(
            user.getId(),
            "PAPER",
            new NotificationPreferenceUpsertRequest(true, true, NotificationCategory.INFORMATIONAL, futureMute)
        );
        NotificationDeliveryEligibility mutedElig = preferenceService.evaluateDelivery(
            user.getId(), "PAPER", NotificationCategory.CRITICAL
        );
        assertTrue(mutedElig.muted());
        assertFalse(mutedElig.inAppAllowed());
        assertFalse(mutedElig.websocketToastAllowed());

        // Short mute boundary transition to expired
        Instant shortMute = Instant.now().plusMillis(300);
        preferenceService.upsertPreference(
            user.getId(),
            "PAPER",
            new NotificationPreferenceUpsertRequest(true, true, NotificationCategory.INFORMATIONAL, shortMute)
        );
        Thread.sleep(450);
        NotificationDeliveryEligibility expiredElig = preferenceService.evaluateDelivery(
            user.getId(), "PAPER", NotificationCategory.INFORMATIONAL
        );
        assertFalse(expiredElig.muted());
        assertTrue(expiredElig.inAppAllowed());
        assertTrue(expiredElig.websocketToastAllowed());

        // Explicit past timestamp also unmuted and inAppEnabled=false blocks both channels
        preferenceService.upsertPreference(
            user.getId(),
            "PAPER",
            new NotificationPreferenceUpsertRequest(false, true, NotificationCategory.INFORMATIONAL, Instant.now().minusSeconds(60))
        );
        NotificationDeliveryEligibility disabledInApp = preferenceService.evaluateDelivery(
            user.getId(), "PAPER", NotificationCategory.CRITICAL
        );
        assertFalse(disabledInApp.muted());
        assertFalse(disabledInApp.inAppAllowed());
        assertFalse(disabledInApp.websocketToastAllowed());
    }

    @Test
    void feedPaginationUnreadCountsMarkReadIdempotencyMarkAllReadSoftDeleteAndOwnershipEnforcement()
        throws Exception {
        UserEntity owner = createUser("feed_owner");
        UserEntity intruder = createUser("feed_intruder");

        List<NotificationResponse> created = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            NotificationCategory cat = (i % 2 == 0) ? NotificationCategory.WARNING : NotificationCategory.INFORMATIONAL;
            created.add(notificationService.createNotification(new CreateNotificationCommand(
                owner.getId(),
                null,
                cat,
                "PAPER",
                "Alert #" + i,
                "Feed message #" + i,
                Map.of(),
                null,
                "feed-item-" + i,
                null,
                null,
                null,
                null,
                null,
                null
            )));
            Thread.sleep(5);
        }
        NotificationResponse intruderNotif = notificationService.createNotification(new CreateNotificationCommand(
            intruder.getId(),
            "AUTH_SECURITY_ALERT",
            null,
            "AUTH",
            null,
            null,
            Map.of(),
            null,
            "intruder-1",
            null,
            null,
            null,
            null,
            null,
            null
        ));

        // 9. Unread counts scoped by user
        assertEquals(5L, notificationService.getUnreadCount(owner.getId()).unreadCount());
        assertEquals(1L, notificationService.getUnreadCount(intruder.getId()).unreadCount());

        // 14. Deterministic pagination ordering (createdAtUtc DESC, id DESC)
        PagedData<NotificationResponse> page0 = notificationService.getUserFeed(owner.getId(), null, null, PageRequest.of(0, 3));
        PagedData<NotificationResponse> page1 = notificationService.getUserFeed(owner.getId(), null, null, PageRequest.of(1, 3));
        assertEquals(5L, page0.totalElements());
        assertEquals(3, page0.items().size());
        assertEquals(2, page1.items().size());

        List<UUID> combinedUuids = new ArrayList<>();
        page0.items().forEach(r -> combinedUuids.add(r.externalUuid()));
        page1.items().forEach(r -> combinedUuids.add(r.externalUuid()));
        List<UUID> expectedDesc = List.of(
            created.get(4).externalUuid(),
            created.get(3).externalUuid(),
            created.get(2).externalUuid(),
            created.get(1).externalUuid(),
            created.get(0).externalUuid()
        );
        assertEquals(expectedDesc, combinedUuids);

        // Filtered feed (WARNING only -> Alerts #4, #2)
        PagedData<NotificationResponse> warningFeed = notificationService.getUserFeed(
            owner.getId(), false, NotificationCategory.WARNING, PageRequest.of(0, 10)
        );
        assertEquals(
            List.of(created.get(3).externalUuid(), created.get(1).externalUuid()),
            warningFeed.items().stream().map(NotificationResponse::externalUuid).toList()
        );

        // 13. Cross-user ownership rejection across detail, mark-read, soft-delete
        UUID targetUuid = created.get(0).externalUuid();
        assertThrows(
            UnauthorizedOperationException.class,
            () -> notificationService.getNotificationDetail(intruder.getId(), targetUuid)
        );
        assertThrows(
            UnauthorizedOperationException.class,
            () -> notificationService.markAsRead(intruder.getId(), targetUuid)
        );
        assertThrows(
            UnauthorizedOperationException.class,
            () -> notificationService.softDelete(intruder.getId(), targetUuid)
        );

        // 10. Mark-read idempotency preserves original readAtUtc
        NotificationResponse firstRead = notificationService.markAsRead(owner.getId(), targetUuid);
        assertTrue(firstRead.isRead());
        assertNotNull(firstRead.readAtUtc());
        assertEquals(4L, notificationService.getUnreadCount(owner.getId()).unreadCount());

        Thread.sleep(30);
        NotificationResponse repeatRead = notificationService.markAsRead(owner.getId(), targetUuid);
        assertEquals(firstRead.readAtUtc(), repeatRead.readAtUtc());
        assertEquals(4L, notificationService.getUnreadCount(owner.getId()).unreadCount());

        // 12. Soft delete preserves original deletedAtUtc and excludes from feed, unread count, detail, and mark-read
        UUID unreadDeleteUuid = created.get(1).externalUuid();
        NotificationResponse deletedFirst = notificationService.softDelete(owner.getId(), unreadDeleteUuid);
        assertNotNull(deletedFirst.deletedAtUtc());
        assertEquals(3L, notificationService.getUnreadCount(owner.getId()).unreadCount());

        Thread.sleep(30);
        NotificationResponse deletedRepeat = notificationService.softDelete(owner.getId(), unreadDeleteUuid);
        assertEquals(deletedFirst.deletedAtUtc(), deletedRepeat.deletedAtUtc());

        assertThrows(
            ResourceNotFoundException.class,
            () -> notificationService.getNotificationDetail(owner.getId(), unreadDeleteUuid)
        );
        assertThrows(
            ResourceNotFoundException.class,
            () -> notificationService.markAsRead(owner.getId(), unreadDeleteUuid)
        );

        PagedData<NotificationResponse> afterDeleteFeed = notificationService.getUserFeed(
            owner.getId(), null, null, PageRequest.of(0, 10)
        );
        assertEquals(4L, afterDeleteFeed.totalElements());
        assertFalse(afterDeleteFeed.items().stream().anyMatch(n -> n.externalUuid().equals(unreadDeleteUuid)));

        // 11. Mark-all-read marks remaining 3 active unread items for owner without touching intruder's item
        int markedCount = notificationService.markAllAsRead(owner.getId());
        assertEquals(3, markedCount);
        assertEquals(0L, notificationService.getUnreadCount(owner.getId()).unreadCount());
        assertEquals(1L, notificationService.getUnreadCount(intruder.getId()).unreadCount());
        assertFalse(notificationService.getNotificationDetail(intruder.getId(), intruderNotif.externalUuid()).isRead());
        assertEquals(0, notificationService.markAllAsRead(owner.getId()));
    }

    private UserEntity createUser(String username) {
        UserEntity user = new UserEntity();
        user.setEmail(username + "@algoforge.test");
        user.setUsername(username);
        user.setPasswordHash("$argon2id$test");
        user.setDisplayName(username);
        user.setAccountStatus(AccountStatus.ACTIVE);
        return userRepository.saveAndFlush(user);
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

    private ExchangeAccountEntity createExchangeAccount(UserEntity owner, ExchangeEntity exchange, String label) {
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

    private ExchangeContractSpecEntity ensureContractSpec(
        ExchangeEntity exchange,
        InstrumentEntity instrument,
        String exchangeSymbol
    ) {
        ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
        spec.setExternalUuid(UuidV7Generator.generate());
        spec.setExchange(exchange);
        spec.setInstrument(instrument);
        spec.setExchangeSymbol(exchangeSymbol);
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
        spec.setEffectiveFromUtc(Instant.parse("2026-01-01T00:00:00Z"));
        return contractSpecRepository.saveAndFlush(spec);
    }

    private PortfolioEntity createPortfolio(
        UserEntity user,
        AccountScope scope,
        ExchangeAccountEntity exchangeAccount,
        String name
    ) {
        PortfolioEntity portfolio = new PortfolioEntity();
        portfolio.setExternalUuid(UuidV7Generator.generate());
        portfolio.setUser(user);
        portfolio.setAccountScope(scope);
        portfolio.setExchangeAccount(exchangeAccount);
        portfolio.setPortfolioName(name);
        portfolio.setReportingCurrency("USDT");
        return portfolioRepository.saveAndFlush(portfolio);
    }

    private RiskConfigurationEntity createRiskConfig(UserEntity user, TradingMode mode, String profileCode) {
        RiskProfileEntity profile = new RiskProfileEntity();
        profile.setExternalUuid(UuidV7Generator.generate());
        profile.setUser(user);
        profile.setProfileCode(profileCode);
        profile.setProfileName(profileCode);
        profile.setTradingMode(mode);
        profile.setIsDefault(Boolean.TRUE);
        profile = riskProfileRepository.saveAndFlush(profile);

        RiskConfigurationEntity cfg = new RiskConfigurationEntity();
        cfg.setExternalUuid(UuidV7Generator.generate());
        cfg.setRiskProfile(profile);
        cfg.setUpdatedByUser(user);
        cfg.setConfigVersion(1);
        cfg.setIsActive(Boolean.TRUE);
        cfg.setRiskPerTradePct(new BigDecimal("0.5000"));
        cfg.setMaxLeverage(new BigDecimal("5.0000"));
        cfg.setDailyLossLimitPct(new BigDecimal("2.0000"));
        cfg.setEmergencyLossLimitPct(new BigDecimal("3.0000"));
        cfg.setMaxPortfolioDrawdownPct(new BigDecimal("10.0000"));
        cfg.setMaxMarginUtilizationPct(new BigDecimal("50.0000"));
        cfg.setMinLiquidationBufferPct(new BigDecimal("10.0000"));
        cfg.setMaxCorrelatedExposurePct(new BigDecimal("30.0000"));
        return riskConfigurationRepository.saveAndFlush(cfg);
    }

    private StrategyVersionEntity createStrategyVersion(UserEntity owner, String slug) {
        StrategyEntity strat = new StrategyEntity();
        strat.setOwnerUser(owner);
        strat.setSlug(slug);
        strat.setName("Strategy " + slug);
        strat = strategyRepository.saveAndFlush(strat);

        StrategyVersionEntity ver = new StrategyVersionEntity();
        ver.setStrategy(strat);
        ver.setCreatedBy(owner);
        ver.setVersionSemver("1.0.0");
        ver.setVersionNumber(1);
        ver.setSpecSha256("d".repeat(64));
        ver.setDslSpecJson("{\"name\":\"" + slug + "\"}");
        ver.setLifecycleState(StrategyLifecycleState.PAPER_TRADING);
        ver.setIsImmutable(Boolean.TRUE);
        ver.setLockedAtUtc(Instant.now());
        return strategyVersionRepository.saveAndFlush(ver);
    }

    private PaperTradingSessionEntity createPaperSession(
        UserEntity user,
        StrategyVersionEntity ver,
        RiskConfigurationEntity riskCfg,
        PortfolioEntity portfolio
    ) {
        PaperTradingSessionEntity session = new PaperTradingSessionEntity();
        session.setUser(user);
        session.setStrategyVersion(ver);
        session.setRiskConfiguration(riskCfg);
        session.setPortfolio(portfolio);
        session.setSessionStatus(PaperSessionStatus.RUNNING);
        session.setLeverage(new BigDecimal("2.0000"));
        session.setRiskPerTradePct(new BigDecimal("0.5000"));
        session.setStartedAtUtc(Instant.now());
        return paperSessionRepository.saveAndFlush(session);
    }

    private PaperOrderEntity createPaperOrder(
        PaperTradingSessionEntity session,
        InstrumentEntity instrument,
        String clientOrderId,
        String idempotencyKey
    ) {
        PaperOrderEntity order = new PaperOrderEntity();
        order.setPaperTradingSession(session);
        order.setInstrument(instrument);
        order.setClientOrderId(clientOrderId);
        order.setIdempotencyKey(idempotencyKey);
        order.setCorrelationId("corr-" + clientOrderId);
        order.setDirection(TradeSide.LONG);
        order.setIntent(OrderIntent.ENTRY);
        order.setOrderType(OrderType.MARKET);
        order.setQuantity(new BigDecimal("0.010000000000"));
        order.setFilledQuantity(BigDecimal.ZERO);
        order.setRemainingQuantity(new BigDecimal("0.010000000000"));
        order.setRequestedPrice(new BigDecimal("95000.00000000"));
        order.setStatus(OrderStatus.CREATED);
        return paperOrderRepository.saveAndFlush(order);
    }

    private StrategyDeploymentRecordEntity createDeploymentRecord(
        StrategyVersionEntity ver,
        UserEntity actor,
        ExchangeAccountEntity exchAcct
    ) {
        StrategyDeploymentRecordEntity rec = new StrategyDeploymentRecordEntity();
        rec.setExternalUuid(UuidV7Generator.generate());
        rec.setStrategyVersion(ver);
        rec.setRequestedBy(actor);
        rec.setExchangeAccount(exchAcct);
        rec.setTargetMode(DeploymentTargetMode.LIVE);
        rec.setDeploymentStatus(DeploymentStatus.REQUESTED);
        rec.setNotes("Live simulation FK test record");
        return deploymentRecordRepository.saveAndFlush(rec);
    }

    private TradingSessionEntity createTradingSession(
        UserEntity user,
        StrategyVersionEntity ver,
        ExchangeAccountEntity exchAcct,
        RiskConfigurationEntity riskCfg,
        PortfolioEntity portfolio,
        StrategyDeploymentRecordEntity depRecord
    ) {
        TradingSessionEntity session = new TradingSessionEntity();
        session.setExternalUuid(UuidV7Generator.generate());
        session.setUser(user);
        session.setStrategyVersion(ver);
        session.setExchangeAccount(exchAcct);
        session.setRiskConfiguration(riskCfg);
        session.setPortfolio(portfolio);
        session.setStrategyDeploymentRecord(depRecord);
        session.setSessionStatus(LiveSessionStatus.READY);
        return tradingSessionRepository.saveAndFlush(session);
    }

    private OrderEntity createLiveOrder(
        TradingSessionEntity session,
        ExchangeAccountEntity exchAcct,
        InstrumentEntity instrument,
        ExchangeContractSpecEntity spec,
        UserEntity actor,
        String clientOrderId,
        String idempotencyKey
    ) {
        OrderEntity order = new OrderEntity();
        order.setExternalUuid(UuidV7Generator.generate());
        order.setTradingSession(session);
        order.setExchangeAccount(exchAcct);
        order.setInstrument(instrument);
        order.setExchangeContractSpec(spec);
        order.setInitiatedByUser(actor);
        order.setClientOrderId(clientOrderId);
        order.setIdempotencyKey(idempotencyKey);
        order.setCorrelationId("corr-" + clientOrderId);
        order.setDirection(TradeSide.LONG);
        order.setIntent(LiveOrderIntent.AUTOMATED_ENTRY);
        order.setOrderType(OrderType.LIMIT);
        order.setReduceOnly(Boolean.FALSE);
        order.setRequestedQuantity(new BigDecimal("0.010000000000"));
        order.setFilledQuantity(BigDecimal.ZERO);
        order.setRemainingQuantity(new BigDecimal("0.010000000000"));
        order.setRequestedPrice(new BigDecimal("94000.00000000"));
        order.setStatus(LiveOrderStatus.CREATED);
        order.setReconciliationRequired(Boolean.FALSE);
        return orderRepository.saveAndFlush(order);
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
                Thread.sleep(150);
            }
        }
        throw new IllegalStateException(
            "Disposable MySQL failed to become ready on port " + port + ": " + readLogTail(logFile),
            lastError
        );
    }

    private static String generateEphemeralSecret() {
        byte[] buf = new byte[24];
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
        throw new IllegalStateException("Unable to locate mysqld.exe for disposable MySQL 8 test instance");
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
