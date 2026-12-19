package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.TradeTransactionEntity;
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
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.OrderIntent;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PaperTransactionType;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.ReversiblePaperTransactionType;
import com.algoforge.enums.ReversiblePortfolioEntryType;
import com.algoforge.enums.ReversibleTradeTransactionCategory;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradeTransactionCategory;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.TradeTransactionRepository;
import com.algoforge.repository.TradingSessionRepository;
import com.algoforge.repository.UserRepository;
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
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated concurrency and pessimistic-locking integration tests running against an ephemeral
 * MySQL 8.0.46 instance initialized inside a temporary directory and destroyed on completion.
 * No rows are ever written to algoforge_dev.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ConcurrencyLockingIsolationTest {

    private static final String DISPOSABLE_DB = "algoforge_disposable_test";

    private static Path tempRoot;
    private static int ephemeralPort;
    private static Process mysqldProcess;
    private static TimeZone previousDefaultTimeZone;
    private static String disposableRuntimePassword;
    private static String disposableMigratorPassword;

    @Autowired private DataSource dataSource;
    @Autowired private PlatformTransactionManager transactionManager;

    @Autowired private UserRepository userRepository;
    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private ExchangeContractSpecRepository exchangeContractSpecRepository;
    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository portfolioBalanceRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private RiskProfileRepository riskProfileRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyDeploymentRecordRepository strategyDeploymentRecordRepository;
    @Autowired private TradingSessionRepository tradingSessionRepository;
    @Autowired private PaperTradingSessionRepository paperTradingSessionRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PositionRepository positionRepository;
    @Autowired private TradeTransactionRepository tradeTransactionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-");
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
            "--mysqlx=0",
            "--innodb-lock-wait-timeout=15"
        );
        serverPb.redirectErrorStream(true);
        serverPb.redirectOutput(logFile.toFile());
        mysqldProcess = serverPb.start();

        Runtime.getRuntime().addShutdownHook(new Thread(ConcurrencyLockingIsolationTest::cleanupDisposableMySql));

        waitUntilReadyAndCreateDatabase(ephemeralPort, logFile);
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
    static void overrideDisposableDatasource(DynamicPropertyRegistry registry) {
        String url = "jdbc:mysql://127.0.0.1:" + ephemeralPort + "/" + DISPOSABLE_DB
            + "?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC&connectionTimeZone=UTC&characterEncoding=UTF-8";
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "algoforge_app");
        registry.add("spring.datasource.password", () -> disposableRuntimePassword);
        registry.add("spring.datasource.hikari.maximum-pool-size", () -> "8");
        registry.add("spring.jpa.hibernate.ddl-auto", () -> "validate");
        registry.add("spring.flyway.enabled", () -> "true");
        registry.add("spring.flyway.url", () -> url);
        registry.add("spring.flyway.user", () -> "algoforge_migrator");
        registry.add("spring.flyway.password", () -> disposableMigratorPassword);
        registry.add("spring.flyway.schemas", () -> DISPOSABLE_DB);
        registry.add("spring.flyway.clean-disabled", () -> "true");
    }

    @Test
    void contextIsIsolatedStrictlyAgainstDisposableMySqlInstance() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals(DISPOSABLE_DB, connection.getCatalog());
            String jdbcUrl = connection.getMetaData().getURL();
            assertTrue(jdbcUrl.contains(":" + ephemeralPort + "/"), "Expected ephemeral port in URL: " + jdbcUrl);
            assertNotEquals("algoforge_dev", connection.getCatalog());
        }
    }

    @Test
    void pessimisticWriteSerializesConcurrentPortfolioBalanceUpdates() throws Exception {
        TestContextFixture fixture = createBaseFixture("bal");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        Long portfolioId = fixture.livePortfolio.getId();
        txTemplate.executeWithoutResult(status -> {
            PortfolioBalanceEntity balance = new PortfolioBalanceEntity();
            balance.setPortfolio(portfolioRepository.getReferenceById(portfolioId));
            balance.setCurrency("USDT");
            balance.setCashBalance(new BigDecimal("1000.00000000"));
            balance.setLockedMargin(BigDecimal.ZERO);
            balance.setAvailableBalance(new BigDecimal("1000.00000000"));
            balance.setTotalEquityCurrency(new BigDecimal("1000.00000000"));
            portfolioBalanceRepository.saveAndFlush(balance);
        });

        CountDownLatch t1Locked = new CountDownLatch(1);
        AtomicLong t1CommitNanos = new AtomicLong();
        AtomicLong t2LockAcquiredNanos = new AtomicLong();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<BigDecimal> f1 = pool.submit(() -> txTemplate.execute(status -> {
                PortfolioBalanceEntity bal = portfolioBalanceRepository
                    .findByPortfolioIdAndCurrencyForUpdate(portfolioId, "USDT")
                    .orElseThrow();
                t1Locked.countDown();
                sleepMillis(250);
                BigDecimal updated = bal.getCashBalance().add(new BigDecimal("100.00000000"));
                bal.setCashBalance(updated);
                bal.setAvailableBalance(updated);
                bal.setTotalEquityCurrency(updated);
                portfolioBalanceRepository.saveAndFlush(bal);
                t1CommitNanos.set(System.nanoTime());
                return updated;
            }));

            Future<BigDecimal> f2 = pool.submit(() -> {
                assertTrue(t1Locked.await(5, TimeUnit.SECONDS));
                return txTemplate.execute(status -> {
                    PortfolioBalanceEntity bal = portfolioBalanceRepository
                        .findByPortfolioIdAndCurrencyForUpdate(portfolioId, "USDT")
                        .orElseThrow();
                    t2LockAcquiredNanos.set(System.nanoTime());
                    BigDecimal updated = bal.getCashBalance().add(new BigDecimal("50.00000000"));
                    bal.setCashBalance(updated);
                    bal.setAvailableBalance(updated);
                    bal.setTotalEquityCurrency(updated);
                    portfolioBalanceRepository.saveAndFlush(bal);
                    return updated;
                });
            });

            BigDecimal res1 = f1.get(15, TimeUnit.SECONDS);
            BigDecimal res2 = f2.get(15, TimeUnit.SECONDS);

            assertEquals(0, new BigDecimal("1100.00000000").compareTo(res1));
            assertEquals(0, new BigDecimal("1150.00000000").compareTo(res2));
            assertTrue(
                t2LockAcquiredNanos.get() >= t1CommitNanos.get(),
                "Thread 2 should acquire PESSIMISTIC_WRITE row lock only after Thread 1 commits"
            );

            PortfolioBalanceEntity reloaded = txTemplate.execute(status ->
                portfolioBalanceRepository.findByPortfolioIdForUpdateOrderByCurrencyAsc(portfolioId).get(0)
            );
            assertEquals(0, new BigDecimal("1150.00000000").compareTo(reloaded.getCashBalance()));
            assertEquals(2L, reloaded.getVersion());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void pessimisticWriteAndReversalExistsCheckPreventDuplicateReversalsAcrossAllThreeLedgers() throws Exception {
        TestContextFixture fixture = createBaseFixture("rev");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        // 1. PortfolioTransactionEntity concurrent reversal serialization & duplicate rejection
        PortfolioTransactionEntity origPortfolioTx = txTemplate.execute(status -> {
            PortfolioTransactionEntity tx = new PortfolioTransactionEntity();
            tx.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
            tx.setIdempotencyKey("ptx-orig-" + UUID.randomUUID());
            tx.setCorrelationId("corr-orig-1");
            tx.setEntryType(PortfolioTransactionEntryType.DEPOSIT);
            tx.setCountsTowardTradingPnl(false);
            tx.setSettlementCurrency("USDT");
            tx.setSignedAmountSettlement(new BigDecimal("500.00000000"));
            tx.setMarginDeltaSettlement(BigDecimal.ZERO);
            tx.setCashBalanceAfter(new BigDecimal("500.00000000"));
            tx.setLockedMarginAfter(BigDecimal.ZERO);
            tx.setAvailableBalanceAfter(new BigDecimal("500.00000000"));
            return portfolioTransactionRepository.saveAndFlush(tx);
        });

        CountDownLatch ptxT1Locked = new CountDownLatch(1);
        AtomicInteger ptxSuccess = new AtomicInteger();
        AtomicInteger ptxRejected = new AtomicInteger();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Void> task1 = () -> {
                executeSerializedPortfolioReversal(
                    txTemplate, origPortfolioTx.getId(), ptxT1Locked, 200, ptxSuccess, ptxRejected
                );
                return null;
            };
            Callable<Void> task2 = () -> {
                assertTrue(ptxT1Locked.await(5, TimeUnit.SECONDS));
                executeSerializedPortfolioReversal(
                    txTemplate, origPortfolioTx.getId(), null, 0, ptxSuccess, ptxRejected
                );
                return null;
            };

            Future<Void> f1 = pool.submit(task1);
            Future<Void> f2 = pool.submit(task2);
            f1.get(15, TimeUnit.SECONDS);
            f2.get(15, TimeUnit.SECONDS);

            assertEquals(1, ptxSuccess.get());
            assertEquals(1, ptxRejected.get());
            assertTrue(Boolean.TRUE.equals(txTemplate.execute(status ->
                portfolioTransactionRepository.existsByReversalOfTx_Id(origPortfolioTx.getId())
            )));

            // Also verify direct duplicate bypass attempt fails at DB unique constraint layer
            assertThrows(DataIntegrityViolationException.class, () -> txTemplate.executeWithoutResult(status -> {
                PortfolioTransactionEntity dup = new PortfolioTransactionEntity();
                dup.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
                dup.setReversalOfTx(portfolioTransactionRepository.getReferenceById(origPortfolioTx.getId()));
                dup.setIdempotencyKey("ptx-dup-bypass-" + UUID.randomUUID());
                dup.setCorrelationId("corr-dup-bypass");
                dup.setEntryType(PortfolioTransactionEntryType.CORRECTION_REVERSAL);
                dup.setReversedEntryType(ReversiblePortfolioEntryType.DEPOSIT);
                dup.setCountsTowardTradingPnl(false);
                dup.setSettlementCurrency("USDT");
                dup.setSignedAmountSettlement(new BigDecimal("-500.00000000"));
                dup.setMarginDeltaSettlement(BigDecimal.ZERO);
                dup.setCashBalanceAfter(BigDecimal.ZERO);
                dup.setLockedMarginAfter(BigDecimal.ZERO);
                dup.setAvailableBalanceAfter(BigDecimal.ZERO);
                portfolioTransactionRepository.saveAndFlush(dup);
            }));

            // Verify ordered multi-row lock helper on portfolio_transactions
            List<PortfolioTransactionEntity> orderedPtx = txTemplate.execute(status ->
                portfolioTransactionRepository.findAllByIdInForUpdateOrderByIdAsc(
                    List.of(origPortfolioTx.getId() + 1, origPortfolioTx.getId())
                )
            );
            assertEquals(2, orderedPtx.size());
            assertTrue(orderedPtx.get(0).getId() < orderedPtx.get(1).getId());
        } finally {
            pool.shutdownNow();
        }

        // 2. TradeTransactionEntity concurrent reversal guard & ordered lock
        TradeTransactionEntity origTradeTx = txTemplate.execute(status -> {
            TradeTransactionEntity tx = new TradeTransactionEntity();
            tx.setTradingSession(tradingSessionRepository.getReferenceById(fixture.tradingSession.getId()));
            tx.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
            tx.setIdempotencyKey("ttx-orig-" + UUID.randomUUID());
            tx.setCorrelationId("corr-ttx-1");
            tx.setTxCategory(TradeTransactionCategory.TRADING_FEE);
            tx.setCurrency("USDT");
            tx.setSignedAmount(new BigDecimal("-12.50000000"));
            return tradeTransactionRepository.saveAndFlush(tx);
        });

        CountDownLatch ttxT1Locked = new CountDownLatch(1);
        AtomicInteger ttxSuccess = new AtomicInteger();
        AtomicInteger ttxRejected = new AtomicInteger();
        ExecutorService tradePool = Executors.newFixedThreadPool(2);
        try {
            Future<?> tf1 = tradePool.submit(() -> executeSerializedTradeReversal(
                txTemplate, origTradeTx.getId(), ttxT1Locked, 200, ttxSuccess, ttxRejected
            ));
            Future<?> tf2 = tradePool.submit(() -> {
                assertTrue(ttxT1Locked.await(5, TimeUnit.SECONDS));
                executeSerializedTradeReversal(
                    txTemplate, origTradeTx.getId(), null, 0, ttxSuccess, ttxRejected
                );
                return null;
            });
            tf1.get(15, TimeUnit.SECONDS);
            tf2.get(15, TimeUnit.SECONDS);
            assertEquals(1, ttxSuccess.get());
            assertEquals(1, ttxRejected.get());
        } finally {
            tradePool.shutdownNow();
        }

        // 3. PaperTransactionEntity concurrent reversal guard & UUID lookup lock
        PaperTransactionEntity origPaperTx = txTemplate.execute(status -> {
            PaperTransactionEntity tx = new PaperTransactionEntity();
            tx.setPortfolio(portfolioRepository.getReferenceById(fixture.paperPortfolio.getId()));
            tx.setPaperTradingSession(paperTradingSessionRepository.getReferenceById(fixture.paperSession.getId()));
            tx.setIdempotencyKey("papertx-orig-" + UUID.randomUUID());
            tx.setTxType(PaperTransactionType.FEE);
            tx.setCountsTowardTradingPnl(true);
            tx.setSettlementCurrency("USDT");
            tx.setSignedAmountSettlement(new BigDecimal("-4.25000000"));
            return paperTransactionRepository.saveAndFlush(tx);
        });

        CountDownLatch paptLocked = new CountDownLatch(1);
        AtomicInteger paptSuccess = new AtomicInteger();
        AtomicInteger paptRejected = new AtomicInteger();
        ExecutorService paperPool = Executors.newFixedThreadPool(2);
        try {
            Future<?> pf1 = paperPool.submit(() -> executeSerializedPaperReversal(
                txTemplate, origPaperTx.getExternalUuid(), paptLocked, 200, paptSuccess, paptRejected
            ));
            Future<?> pf2 = paperPool.submit(() -> {
                assertTrue(paptLocked.await(5, TimeUnit.SECONDS));
                executeSerializedPaperReversal(
                    txTemplate, origPaperTx.getExternalUuid(), null, 0, paptSuccess, paptRejected
                );
                return null;
            });
            pf1.get(15, TimeUnit.SECONDS);
            pf2.get(15, TimeUnit.SECONDS);
            assertEquals(1, paptSuccess.get());
            assertEquals(1, paptRejected.get());
        } finally {
            paperPool.shutdownNow();
        }
    }

    @Test
    void outboxClaimPendingBatchForUpdateSkipLockedYieldsDisjointNonOverlappingBatches() throws Exception {
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();
        String batchTag = "skip-locked-" + UUID.randomUUID();
        List<Long> insertedIds = new ArrayList<>();

        for (int i = 0; i < 10; i++) {
            final int index = i;
            Long id = txTemplate.execute(status -> {
                OutboxEventEntity event = new OutboxEventEntity();
                event.setAggregateType("Order");
                event.setAggregateId(1000L + index);
                event.setEventType("ORDER_PLACED");
                event.setIdempotencyKey(batchTag + "-" + index);
                event.setCorrelationId("corr-" + batchTag);
                event.setPayloadJson("{\"seq\":" + index + "}");
                event.setPublishStatus(OutboxPublishStatus.PENDING);
                return outboxEventRepository.saveAndFlush(event).getId();
            });
            insertedIds.add(id);
            sleepMillis(2);
        }

        CountDownLatch worker1Claimed = new CountDownLatch(1);
        CountDownLatch worker2Claimed = new CountDownLatch(1);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<List<Long>> worker1 = pool.submit(() -> txTemplate.execute(status -> {
                List<OutboxEventEntity> claimed = outboxEventRepository.claimPendingBatchForUpdateSkipLocked(4);
                worker1Claimed.countDown();
                try {
                    assertTrue(worker2Claimed.await(10, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                List<Long> ids = claimed.stream().map(OutboxEventEntity::getId).toList();
                for (OutboxEventEntity ev : claimed) {
                    ev.setPublishStatus(OutboxPublishStatus.PUBLISHED);
                    ev.setPublishedAtUtc(Instant.now());
                }
                outboxEventRepository.saveAllAndFlush(claimed);
                return ids;
            }));

            Future<List<Long>> worker2 = pool.submit(() -> {
                assertTrue(worker1Claimed.await(10, TimeUnit.SECONDS));
                return txTemplate.execute(status -> {
                    List<OutboxEventEntity> claimed = outboxEventRepository.claimPendingBatchForUpdateSkipLocked(4);
                    worker2Claimed.countDown();
                    List<Long> ids = claimed.stream().map(OutboxEventEntity::getId).toList();
                    for (OutboxEventEntity ev : claimed) {
                        ev.setPublishStatus(OutboxPublishStatus.PUBLISHED);
                        ev.setPublishedAtUtc(Instant.now());
                    }
                    outboxEventRepository.saveAllAndFlush(claimed);
                    return ids;
                });
            });

            List<Long> batch1 = worker1.get(15, TimeUnit.SECONDS);
            List<Long> batch2 = worker2.get(15, TimeUnit.SECONDS);

            assertEquals(4, batch1.size());
            assertEquals(4, batch2.size());

            Set<Long> intersection = new HashSet<>(batch1);
            intersection.retainAll(batch2);
            assertTrue(intersection.isEmpty(), "SKIP LOCKED batches must be strictly disjoint");

            List<Long> batch3 = txTemplate.execute(status -> {
                List<OutboxEventEntity> claimed = outboxEventRepository.claimPendingBatchForUpdateSkipLocked(10);
                for (OutboxEventEntity ev : claimed) {
                    ev.setPublishStatus(OutboxPublishStatus.PUBLISHED);
                    ev.setPublishedAtUtc(Instant.now());
                }
                outboxEventRepository.saveAllAndFlush(claimed);
                return claimed.stream().map(OutboxEventEntity::getId).toList();
            });
            assertEquals(2, batch3.size());

            Set<Long> allClaimed = new HashSet<>();
            allClaimed.addAll(batch1);
            allClaimed.addAll(batch2);
            allClaimed.addAll(batch3);
            assertEquals(10, allClaimed.size());
            assertTrue(allClaimed.containsAll(insertedIds));

            // Mark all processed and confirm queue is drained
            assertTrue(Boolean.TRUE.equals(txTemplate.execute(status ->
                outboxEventRepository.claimPendingBatchForUpdateSkipLocked(10).isEmpty()
            )));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void pessimisticAndOptimisticLockingContractsWorkForOrdersAndPositions() {
        TestContextFixture fixture = createBaseFixture("ordpos");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        String clientOrderId = "cli-live-" + UUID.randomUUID();
        String orderIdemp = "idemp-live-" + UUID.randomUUID();
        String paperClientOrderId = "cli-paper-" + UUID.randomUUID();
        String paperOrderIdemp = "idemp-paper-" + UUID.randomUUID();

        Long livePosId = txTemplate.execute(status -> {
            PositionEntity pos = new PositionEntity();
            pos.setTradingSession(tradingSessionRepository.getReferenceById(fixture.tradingSession.getId()));
            pos.setStrategyVersion(strategyVersionRepository.getReferenceById(fixture.strategyVersion.getId()));
            pos.setExchangeAccount(exchangeAccountRepository.getReferenceById(fixture.exchangeAccount.getId()));
            pos.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
            pos.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
            pos.setExchangeContractSpec(exchangeContractSpecRepository.getReferenceById(fixture.contractSpec.getId()));
            pos.setDirection(TradeSide.LONG);
            pos.setStatus(LivePositionStatus.OPEN);
            pos.setContractType(ContractType.LINEAR);
            pos.setSettlementCurrency("USDT");
            pos.setContractMultiplier(BigDecimal.ONE);
            pos.setOpenQuantity(new BigDecimal("1.500000000000"));
            pos.setAvgEntryPrice(new BigDecimal("65000.00000000"));
            pos.setCurrentMarkPrice(new BigDecimal("65200.00000000"));
            pos.setEffectiveLeverage(new BigDecimal("3.0000"));
            return positionRepository.saveAndFlush(pos).getId();
        });

        Long liveOrderId = txTemplate.execute(status -> {
            OrderEntity order = new OrderEntity();
            order.setTradingSession(tradingSessionRepository.getReferenceById(fixture.tradingSession.getId()));
            order.setPosition(positionRepository.getReferenceById(livePosId));
            order.setExchangeAccount(exchangeAccountRepository.getReferenceById(fixture.exchangeAccount.getId()));
            order.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
            order.setExchangeContractSpec(exchangeContractSpecRepository.getReferenceById(fixture.contractSpec.getId()));
            order.setClientOrderId(clientOrderId);
            order.setIdempotencyKey(orderIdemp);
            order.setCorrelationId("corr-live-order");
            order.setDirection(TradeSide.LONG);
            order.setIntent(LiveOrderIntent.AUTOMATED_ENTRY);
            order.setOrderType(OrderType.LIMIT);
            order.setRequestedQuantity(new BigDecimal("1.500000000000"));
            order.setRemainingQuantity(new BigDecimal("1.500000000000"));
            order.setRequestedPrice(new BigDecimal("65000.00000000"));
            order.setStatus(LiveOrderStatus.ACKNOWLEDGED);
            return orderRepository.saveAndFlush(order).getId();
        });

        Long paperPosId = txTemplate.execute(status -> {
            PaperPositionEntity pos = new PaperPositionEntity();
            pos.setPaperTradingSession(paperTradingSessionRepository.getReferenceById(fixture.paperSession.getId()));
            pos.setStrategyVersion(strategyVersionRepository.getReferenceById(fixture.strategyVersion.getId()));
            pos.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
            pos.setPortfolio(portfolioRepository.getReferenceById(fixture.paperPortfolio.getId()));
            pos.setDirection(TradeSide.SHORT);
            pos.setStatus(PositionStatus.OPEN);
            pos.setSettlementCurrency("USDT");
            pos.setQuantity(new BigDecimal("2.000000000000"));
            pos.setEntryPrice(new BigDecimal("64000.00000000"));
            pos.setMarkPrice(new BigDecimal("63900.00000000"));
            pos.setLeverage(new BigDecimal("2.0000"));
            pos.setOpenedAtUtc(Instant.now());
            return paperPositionRepository.saveAndFlush(pos).getId();
        });

        Long paperOrderId = txTemplate.execute(status -> {
            PaperOrderEntity order = new PaperOrderEntity();
            order.setPaperTradingSession(paperTradingSessionRepository.getReferenceById(fixture.paperSession.getId()));
            order.setPaperPosition(paperPositionRepository.getReferenceById(paperPosId));
            order.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
            order.setClientOrderId(paperClientOrderId);
            order.setIdempotencyKey(paperOrderIdemp);
            order.setCorrelationId("corr-paper-order");
            order.setDirection(TradeSide.SHORT);
            order.setIntent(OrderIntent.ENTRY);
            order.setOrderType(OrderType.MARKET);
            order.setQuantity(new BigDecimal("2.000000000000"));
            order.setRemainingQuantity(new BigDecimal("2.000000000000"));
            order.setRequestedPrice(new BigDecimal("64000.00000000"));
            order.setStatus(OrderStatus.SUBMITTED);
            return paperOrderRepository.saveAndFlush(order).getId();
        });

        txTemplate.executeWithoutResult(status -> {
            assertEquals(liveOrderId, orderRepository.findByClientOrderIdForUpdate(clientOrderId).orElseThrow().getId());
            assertEquals(liveOrderId, orderRepository.findByIdempotencyKeyForUpdate(orderIdemp).orElseThrow().getId());
            assertFalse(orderRepository.findByStatusForUpdate(LiveOrderStatus.ACKNOWLEDGED, PageRequest.of(0, 5)).isEmpty());

            assertEquals(livePosId, positionRepository.findByIdForUpdate(livePosId).orElseThrow().getId());
            assertEquals(
                1,
                positionRepository.findByStatusAndExchangeAccountIdAndInstrumentIdForUpdate(
                    LivePositionStatus.OPEN,
                    fixture.exchangeAccount.getId(),
                    fixture.instrument.getId(),
                    PageRequest.of(0, 5)
                ).size()
            );

            assertEquals(paperOrderId, paperOrderRepository.findByClientOrderIdForUpdate(paperClientOrderId).orElseThrow().getId());
            assertEquals(paperOrderId, paperOrderRepository.findByIdempotencyKeyForUpdate(paperOrderIdemp).orElseThrow().getId());

            assertEquals(paperPosId, paperPositionRepository.findByIdForUpdate(paperPosId).orElseThrow().getId());
            assertEquals(
                1,
                paperPositionRepository.findByStatusAndInstrumentIdAndPortfolioIdForUpdate(
                    PositionStatus.OPEN,
                    fixture.instrument.getId(),
                    fixture.paperPortfolio.getId(),
                    PageRequest.of(0, 5)
                ).size()
            );
        });

        // Verify @Version optimistic locking remains intact against stale detached updates
        OrderEntity staleOrderCopy1 = txTemplate.execute(status -> orderRepository.findById(liveOrderId).orElseThrow());
        OrderEntity staleOrderCopy2 = txTemplate.execute(status -> orderRepository.findById(liveOrderId).orElseThrow());

        txTemplate.executeWithoutResult(status -> {
            staleOrderCopy1.setStatus(LiveOrderStatus.FILLED);
            staleOrderCopy1.setFilledQuantity(new BigDecimal("1.500000000000"));
            staleOrderCopy1.setRemainingQuantity(BigDecimal.ZERO);
            orderRepository.saveAndFlush(staleOrderCopy1);
        });

        assertThrows(ObjectOptimisticLockingFailureException.class, () ->
            txTemplate.executeWithoutResult(status -> {
                staleOrderCopy2.setStatus(LiveOrderStatus.CANCELLED);
                orderRepository.saveAndFlush(staleOrderCopy2);
            })
        );
    }

    private void executeSerializedPortfolioReversal(
        TransactionTemplate txTemplate,
        Long origTxId,
        CountDownLatch lockAcquiredSignal,
        long holdMillis,
        AtomicInteger successCounter,
        AtomicInteger duplicateCounter
    ) {
        try {
            txTemplate.executeWithoutResult(status -> {
                PortfolioTransactionEntity orig = portfolioTransactionRepository
                    .findByIdForUpdate(origTxId)
                    .orElseThrow();
                if (lockAcquiredSignal != null) {
                    lockAcquiredSignal.countDown();
                }
                if (holdMillis > 0) {
                    sleepMillis(holdMillis);
                }
                if (portfolioTransactionRepository.existsByReversalOfTx_Id(orig.getId())) {
                    throw new DuplicateReversalException("Already reversed portfolio_transactions id=" + orig.getId());
                }
                PortfolioTransactionEntity rev = new PortfolioTransactionEntity();
                rev.setPortfolio(orig.getPortfolio());
                rev.setReversalOfTx(orig);
                rev.setIdempotencyKey("ptx-rev-" + UUID.randomUUID());
                rev.setCorrelationId("corr-ptx-rev");
                rev.setEntryType(PortfolioTransactionEntryType.CORRECTION_REVERSAL);
                rev.setReversedEntryType(ReversiblePortfolioEntryType.valueOf(orig.getEntryType().name()));
                rev.setCountsTowardTradingPnl(orig.getCountsTowardTradingPnl());
                rev.setSettlementCurrency(orig.getSettlementCurrency());
                rev.setSignedAmountSettlement(orig.getSignedAmountSettlement().negate());
                rev.setMarginDeltaSettlement(orig.getMarginDeltaSettlement().negate());
                rev.setCashBalanceAfter(BigDecimal.ZERO);
                rev.setLockedMarginAfter(BigDecimal.ZERO);
                rev.setAvailableBalanceAfter(BigDecimal.ZERO);
                portfolioTransactionRepository.saveAndFlush(rev);
                successCounter.incrementAndGet();
            });
        } catch (DuplicateReversalException ex) {
            duplicateCounter.incrementAndGet();
        }
    }

    private void executeSerializedTradeReversal(
        TransactionTemplate txTemplate,
        Long origTxId,
        CountDownLatch lockAcquiredSignal,
        long holdMillis,
        AtomicInteger successCounter,
        AtomicInteger duplicateCounter
    ) {
        try {
            txTemplate.executeWithoutResult(status -> {
                TradeTransactionEntity orig = tradeTransactionRepository
                    .findByIdForUpdate(origTxId)
                    .orElseThrow();
                if (lockAcquiredSignal != null) {
                    lockAcquiredSignal.countDown();
                }
                if (holdMillis > 0) {
                    sleepMillis(holdMillis);
                }
                if (tradeTransactionRepository.existsByReversalOfTx_Id(orig.getId())) {
                    throw new DuplicateReversalException("Already reversed trade_transactions id=" + orig.getId());
                }
                TradeTransactionEntity rev = new TradeTransactionEntity();
                rev.setTradingSession(orig.getTradingSession());
                rev.setPortfolio(orig.getPortfolio());
                rev.setReversalOfTx(orig);
                rev.setIdempotencyKey("ttx-rev-" + UUID.randomUUID());
                rev.setCorrelationId("corr-ttx-rev");
                rev.setTxCategory(TradeTransactionCategory.CORRECTION_REVERSAL);
                rev.setReversedTxCategory(ReversibleTradeTransactionCategory.valueOf(orig.getTxCategory().name()));
                rev.setCurrency(orig.getCurrency());
                rev.setSignedAmount(orig.getSignedAmount().negate());
                tradeTransactionRepository.saveAndFlush(rev);
                successCounter.incrementAndGet();
            });
        } catch (DuplicateReversalException ex) {
            duplicateCounter.incrementAndGet();
        }
    }

    private void executeSerializedPaperReversal(
        TransactionTemplate txTemplate,
        UUID origExternalUuid,
        CountDownLatch lockAcquiredSignal,
        long holdMillis,
        AtomicInteger successCounter,
        AtomicInteger duplicateCounter
    ) {
        try {
            txTemplate.executeWithoutResult(status -> {
                PaperTransactionEntity orig = paperTransactionRepository
                    .findByExternalUuidForUpdate(origExternalUuid)
                    .orElseThrow();
                if (lockAcquiredSignal != null) {
                    lockAcquiredSignal.countDown();
                }
                if (holdMillis > 0) {
                    sleepMillis(holdMillis);
                }
                if (paperTransactionRepository.existsByReversalOfTx_Id(orig.getId())) {
                    throw new DuplicateReversalException("Already reversed paper_transactions id=" + orig.getId());
                }
                PaperTransactionEntity rev = new PaperTransactionEntity();
                rev.setPortfolio(orig.getPortfolio());
                rev.setPaperTradingSession(orig.getPaperTradingSession());
                rev.setReversalOfTx(orig);
                rev.setIdempotencyKey("papertx-rev-" + UUID.randomUUID());
                rev.setTxType(PaperTransactionType.CORRECTION_REVERSAL);
                rev.setReversedTxType(ReversiblePaperTransactionType.valueOf(orig.getTxType().name()));
                rev.setCountsTowardTradingPnl(orig.getCountsTowardTradingPnl());
                rev.setSettlementCurrency(orig.getSettlementCurrency());
                rev.setSignedAmountSettlement(orig.getSignedAmountSettlement().negate());
                paperTransactionRepository.saveAndFlush(rev);
                successCounter.incrementAndGet();
            });
        } catch (DuplicateReversalException ex) {
            duplicateCounter.incrementAndGet();
        }
    }

    private TransactionTemplate newRequiresNewTxTemplate() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private TestContextFixture createBaseFixture(String tag) {
        String suffix = tag + "-" + UUID.randomUUID().toString().substring(0, 8);
        return newRequiresNewTxTemplate().execute(status -> {
            UserEntity user = new UserEntity();
            user.setEmail(suffix + "@algoforge.test");
            user.setUsername("u_" + suffix.replace("-", "_"));
            user.setPasswordHash("$argon2id$test");
            user.setDisplayName("Lock Tester " + suffix);
            user.setAccountStatus(AccountStatus.ACTIVE);
            user = userRepository.saveAndFlush(user);

            ExchangeEntity exchange = new ExchangeEntity();
            exchange.setExchangeCode(("EX_" + suffix).toUpperCase().substring(0, Math.min(20, ("EX_" + suffix).length())));
            exchange.setDisplayName("Delta Test " + suffix);
            exchange.setRestBaseUrl("https://testnet-api.delta.exchange");
            exchange.setWsBaseUrl("wss://socket-ind.testnet.deltaex.org");
            exchange.setIsActive(true);
            exchange = exchangeRepository.saveAndFlush(exchange);

            ExchangeAccountEntity exAccount = new ExchangeAccountEntity();
            exAccount.setUser(user);
            exAccount.setExchange(exchange);
            exAccount.setAccountLabel("acc-" + suffix);
            exAccount.setEnvironmentMode(EnvironmentMode.SANDBOX);
            exAccount.setConnectionStatus(ExchangeConnectionStatus.CONNECTED);
            exAccount = exchangeAccountRepository.saveAndFlush(exAccount);

            InstrumentEntity instrument = new InstrumentEntity();
            instrument.setSymbol(("B" + UUID.randomUUID().toString().substring(0, 6)).toUpperCase());
            instrument.setAssetName("Bitcoin " + suffix);
            instrument.setAssetClass(AssetClass.CRYPTO);
            instrument = instrumentRepository.saveAndFlush(instrument);

            ExchangeContractSpecEntity spec = new ExchangeContractSpecEntity();
            spec.setExchange(exchange);
            spec.setInstrument(instrument);
            spec.setExchangeSymbol(instrument.getSymbol() + "USD");
            spec.setContractType(ContractType.LINEAR);
            spec.setPnlFormulaCode("STANDARD");
            spec.setBaseCurrency(instrument.getSymbol());
            spec.setQuoteCurrency("USDT");
            spec.setPriceDenomination("USDT");
            spec.setSettlementCurrency("USDT");
            spec.setFeeDenomination("USDT");
            spec.setFundingDenomination("USDT");
            spec.setContractMultiplier(BigDecimal.ONE);
            spec.setTickSize(new BigDecimal("0.50000000"));
            spec.setLotSize(new BigDecimal("0.001000000000"));
            spec.setMinOrderQty(new BigDecimal("0.001000000000"));
            spec.setInitialMarginRate(new BigDecimal("0.050000"));
            spec.setMaintenanceMarginRate(new BigDecimal("0.025000"));
            spec.setMaxExchangeLeverage(new BigDecimal("20.0000"));
            spec.setSupportedOrderTypesJson("[\"MARKET\",\"LIMIT\"]");
            spec.setSupportsConditionalStop(true);
            spec.setSupportsReduceOnly(true);
            spec.setSpecVerified(true);
            spec.setEffectiveFromUtc(Instant.now().minusSeconds(60));
            spec = exchangeContractSpecRepository.saveAndFlush(spec);

            PortfolioEntity livePortfolio = new PortfolioEntity();
            livePortfolio.setUser(user);
            livePortfolio.setExchangeAccount(exAccount);
            livePortfolio.setAccountScope(AccountScope.LIVE);
            livePortfolio.setPortfolioName("live-" + suffix);
            livePortfolio.setReportingCurrency("USDT");
            livePortfolio = portfolioRepository.saveAndFlush(livePortfolio);

            PortfolioEntity paperPortfolio = new PortfolioEntity();
            paperPortfolio.setUser(user);
            paperPortfolio.setAccountScope(AccountScope.PAPER);
            paperPortfolio.setPortfolioName("paper-" + suffix);
            paperPortfolio.setReportingCurrency("USDT");
            paperPortfolio = portfolioRepository.saveAndFlush(paperPortfolio);

            StrategyEntity strategy = new StrategyEntity();
            strategy.setOwnerUser(user);
            strategy.setSlug("strat-" + suffix);
            strategy.setName("Strategy " + suffix);
            strategy = strategyRepository.saveAndFlush(strategy);

            StrategyVersionEntity version = new StrategyVersionEntity();
            version.setStrategy(strategy);
            version.setCreatedBy(user);
            version.setVersionSemver("1.0.0");
            version.setVersionNumber(1);
            version.setSpecSha256("a".repeat(64));
            version.setDslSpecJson("{\"entry\":\"ema\"}");
            version.setLifecycleState(StrategyLifecycleState.LIVE_APPROVED);
            version.setIsImmutable(true);
            version.setLockedAtUtc(Instant.now());
            version = strategyVersionRepository.saveAndFlush(version);

            StrategyDeploymentRecordEntity deployment = new StrategyDeploymentRecordEntity();
            deployment.setStrategyVersion(version);
            deployment.setRequestedBy(user);
            deployment.setApprovedBy(user);
            deployment.setExchangeAccount(exAccount);
            deployment.setTargetMode(DeploymentTargetMode.LIVE);
            deployment.setDeploymentStatus(DeploymentStatus.ACTIVE);
            deployment.setApprovedAtUtc(Instant.now());
            deployment = strategyDeploymentRecordRepository.saveAndFlush(deployment);

            RiskProfileEntity riskProfile = new RiskProfileEntity();
            riskProfile.setUser(user);
            riskProfile.setProfileCode(("RP_" + suffix).toUpperCase().substring(0, Math.min(20, ("RP_" + suffix).length())));
            riskProfile.setProfileName("Risk " + suffix);
            riskProfile.setTradingMode(TradingMode.LIVE);
            riskProfile.setIsDefault(true);
            riskProfile = riskProfileRepository.saveAndFlush(riskProfile);

            RiskConfigurationEntity riskConfig = new RiskConfigurationEntity();
            riskConfig.setRiskProfile(riskProfile);
            riskConfig.setUpdatedByUser(user);
            riskConfig.setConfigVersion(1);
            riskConfig.setTradingDayTimezone("Asia/Kolkata");
            riskConfig.setDailyCutoffLocalTime(LocalTime.MIDNIGHT);
            riskConfig.setRiskPerTradePct(new BigDecimal("1.0000"));
            riskConfig.setMaxLeverage(new BigDecimal("10.0000"));
            riskConfig.setDailyLossLimitPct(new BigDecimal("5.0000"));
            riskConfig.setEmergencyLossLimitPct(new BigDecimal("8.0000"));
            riskConfig.setMaxPortfolioDrawdownPct(new BigDecimal("15.0000"));
            riskConfig.setMaxMarginUtilizationPct(new BigDecimal("50.0000"));
            riskConfig.setMinLiquidationBufferPct(new BigDecimal("20.0000"));
            riskConfig.setCorrelationThreshold(new BigDecimal("0.7000"));
            riskConfig.setMaxCorrelatedExposurePct(new BigDecimal("30.0000"));
            riskConfig = riskConfigurationRepository.saveAndFlush(riskConfig);

            TradingSessionEntity tradingSession = new TradingSessionEntity();
            tradingSession.setUser(user);
            tradingSession.setStrategyVersion(version);
            tradingSession.setExchangeAccount(exAccount);
            tradingSession.setRiskConfiguration(riskConfig);
            tradingSession.setPortfolio(livePortfolio);
            tradingSession.setStrategyDeploymentRecord(deployment);
            tradingSession.setSessionStatus(LiveSessionStatus.ACTIVE);
            tradingSession.setStartedAtUtc(Instant.now());
            tradingSession = tradingSessionRepository.saveAndFlush(tradingSession);

            PaperTradingSessionEntity paperSession = new PaperTradingSessionEntity();
            paperSession.setUser(user);
            paperSession.setStrategyVersion(version);
            paperSession.setRiskConfiguration(riskConfig);
            paperSession.setPortfolio(paperPortfolio);
            paperSession.setSessionStatus(PaperSessionStatus.RUNNING);
            paperSession.setLeverage(new BigDecimal("3.0000"));
            paperSession.setRiskPerTradePct(new BigDecimal("1.0000"));
            paperSession = paperTradingSessionRepository.saveAndFlush(paperSession);

            return new TestContextFixture(
                exAccount, instrument, spec, livePortfolio, paperPortfolio, version, tradingSession, paperSession
            );
        });
    }

    private record TestContextFixture(
        ExchangeAccountEntity exchangeAccount,
        InstrumentEntity instrument,
        ExchangeContractSpecEntity contractSpec,
        PortfolioEntity livePortfolio,
        PortfolioEntity paperPortfolio,
        StrategyVersionEntity strategyVersion,
        TradingSessionEntity tradingSession,
        PaperTradingSessionEntity paperSession
    ) {}

    private static final class DuplicateReversalException extends RuntimeException {
        DuplicateReversalException(String message) {
            super(message);
        }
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

    private static void waitUntilReadyAndCreateDatabase(int port, Path logFile) throws Exception {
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
                stmt.execute("CREATE USER IF NOT EXISTS 'algoforge_migrator'@'127.0.0.1' IDENTIFIED BY '" + disposableMigratorPassword + "'");
                stmt.execute(
                    "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, DROP, REFERENCES, INDEX, ALTER, "
                        + "CREATE VIEW, SHOW VIEW, TRIGGER ON " + DISPOSABLE_DB + ".* TO 'algoforge_migrator'@'127.0.0.1'"
                );
                stmt.execute("CREATE USER IF NOT EXISTS 'algoforge_app'@'127.0.0.1' IDENTIFIED BY '" + disposableRuntimePassword + "'");
                stmt.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON " + DISPOSABLE_DB + ".* TO 'algoforge_app'@'127.0.0.1'");
                stmt.execute("FLUSH PRIVILEGES");
                return;
            } catch (Exception ex) {
                lastError = ex;
                sleepMillis(150);
            }
        }
        throw new IllegalStateException(
            "Disposable MySQL failed to become ready on port " + port + ": " + readLogTail(logFile), lastError
        );
    }

    private static String generateEphemeralSecret() {
        byte[] buf = new byte[24];
        new SecureRandom().nextBytes(buf);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buf);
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
                // Fall back to process destroy below if server is already shutting down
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
                            // Retried on next attempt
                        }
                    });
                } catch (IOException ignored) {
                    // Retried on next attempt
                }
                if (!Files.exists(root)) {
                    break;
                }
                try {
                    Thread.sleep(150);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private static String readLogTail(Path logFile) {
        try {
            if (!Files.exists(logFile)) {
                return "<no log file>";
            }
            String content = Files.readString(logFile);
            int max = 2000;
            return content.length() <= max ? content : content.substring(content.length() - max);
        } catch (IOException e) {
            return "<unreadable log: " + e.getMessage() + ">";
        }
    }

    private static void sleepMillis(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted during concurrency test wait", e);
        }
    }
}
