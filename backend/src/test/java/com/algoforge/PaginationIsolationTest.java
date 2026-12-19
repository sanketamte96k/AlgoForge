package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.BacktestEquitySnapshotEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.BacktestTradeEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OrderFillEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.AssetClass;
import com.algoforge.enums.AuditActorType;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.CandleQualityFlag;
import com.algoforge.enums.ContractType;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.EnvironmentMode;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.enums.FeeRole;
import com.algoforge.enums.LiquidityRole;
import com.algoforge.enums.LiveOrderIntent;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.MarketDataSourceType;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OrderType;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PortfolioTransactionEntryType;
import com.algoforge.enums.RiskEventCategory;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeSide;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.FeeRecordRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OrderFillRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyVersionRepository;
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
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.sql.DataSource;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Slice;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Isolated pagination, Slice, Page, keyset/seek, deterministic tie-breaking, and
 * locking-compatibility tests executed against an ephemeral disposable MySQL 8.0.46 instance.
 * Zero rows are ever written to algoforge_dev.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK
)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class PaginationIsolationTest {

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
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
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
    @Autowired private HistoricalCandleRepository historicalCandleRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestTradeRepository backtestTradeRepository;
    @Autowired private BacktestEquitySnapshotRepository backtestEquitySnapshotRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderFillRepository orderFillRepository;
    @Autowired private FeeRecordRepository feeRecordRepository;
    @Autowired private RiskEventRepository riskEventRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @BeforeAll
    static void startDisposableMySql() throws Exception {
        previousDefaultTimeZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        disposableRuntimePassword = generateEphemeralSecret();
        disposableMigratorPassword = generateEphemeralSecret();

        tempRoot = Files.createTempDirectory("algoforge-mysql-pag-");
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

        Runtime.getRuntime().addShutdownHook(new Thread(PaginationIsolationTest::cleanupDisposableMySql));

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
    void contextStrictlyIsolatedAgainstDisposableMySql() throws Exception {
        try (Connection connection = dataSource.getConnection()) {
            assertEquals(DISPOSABLE_DB, connection.getCatalog());
            assertTrue(connection.getMetaData().getURL().contains(":" + ephemeralPort + "/"));
            assertNotEquals("algoforge_dev", connection.getCatalog());
        }
    }

    @Test
    void historicalCandlesSliceAndKeysetSeekPaginateWithoutDuplicatesOrGaps() {
        BaseFixture fixture = createBaseFixture("hc");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        Instant baseOpen = Instant.parse("2026-10-01T00:00:00Z");
        List<Long> ascendingInsertedIds = txTemplate.execute(status -> {
            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 7; i++) {
                Instant open = baseOpen.plusSeconds(i * 300L);
                HistoricalCandleEntity c = new HistoricalCandleEntity();
                c.setExchange(exchangeRepository.getReferenceById(fixture.exchange.getId()));
                c.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
                c.setMarketDataSource(marketDataSourceRepository.getReferenceById(fixture.marketDataSource.getId()));
                c.setTimeframe(StrategyTimeframe.M5);
                c.setOpenTimeUtc(open);
                c.setCloseTimeUtc(open.plusSeconds(300L));
                c.setOpenPrice(new BigDecimal("65000.00000000"));
                c.setHighPrice(new BigDecimal("65100.00000000"));
                c.setLowPrice(new BigDecimal("64950.00000000"));
                c.setClosePrice(new BigDecimal("65050.00000000"));
                c.setVolume(new BigDecimal("12.345000000000"));
                c.setQualityFlag(CandleQualityFlag.CLEAN);
                ids.add(historicalCandleRepository.saveAndFlush(c).getId());
            }
            return ids;
        });

        txTemplate.executeWithoutResult(status -> {
            Long instId = fixture.instrument.getId();
            Long exchId = fixture.exchange.getId();

            // Slice pagination descending (3 + 3 + 1 + empty overflow)
            List<Long> collectedDesc = new ArrayList<>();
            Slice<HistoricalCandleEntity> s0 = historicalCandleRepository
                .findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(instId, StrategyTimeframe.M5, PageRequest.of(0, 3));
            assertEquals(3, s0.getNumberOfElements());
            assertTrue(s0.hasNext());
            s0.forEach(c -> collectedDesc.add(c.getId()));

            Slice<HistoricalCandleEntity> s1 = historicalCandleRepository
                .findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(instId, StrategyTimeframe.M5, PageRequest.of(1, 3));
            assertEquals(3, s1.getNumberOfElements());
            assertTrue(s1.hasNext());
            s1.forEach(c -> collectedDesc.add(c.getId()));

            Slice<HistoricalCandleEntity> s2 = historicalCandleRepository
                .findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(instId, StrategyTimeframe.M5, PageRequest.of(2, 3));
            assertEquals(1, s2.getNumberOfElements());
            assertFalse(s2.hasNext());
            assertTrue(s2.isLast());
            s2.forEach(c -> collectedDesc.add(c.getId()));

            Slice<HistoricalCandleEntity> s3 = historicalCandleRepository
                .findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(instId, StrategyTimeframe.M5, PageRequest.of(3, 3));
            assertTrue(s3.isEmpty());
            assertFalse(s3.hasNext());

            List<Long> expectedDesc = ascendingInsertedIds.reversed();
            assertEquals(expectedDesc, collectedDesc);

            // Backward keyset seek using (openTimeUtc, id) cursor
            List<Long> keysetDesc = new ArrayList<>();
            Instant cursorTime = baseOpen.plusSeconds(10_000L);
            Long cursorId = Long.MAX_VALUE;
            while (true) {
                Slice<HistoricalCandleEntity> batch = historicalCandleRepository.findSliceBeforeCursor(
                    instId, StrategyTimeframe.M5, cursorTime, cursorId, PageRequest.of(0, 3)
                );
                for (HistoricalCandleEntity c : batch) {
                    keysetDesc.add(c.getId());
                }
                if (!batch.hasNext()) {
                    break;
                }
                HistoricalCandleEntity tail = batch.getContent().getLast();
                cursorTime = tail.getOpenTimeUtc();
                cursorId = tail.getId();
            }
            assertEquals(expectedDesc, keysetDesc);

            // Forward keyset seek for backtest replay
            List<Long> forwardIds = new ArrayList<>();
            Instant afterOpen = baseOpen.minusSeconds(1L);
            while (true) {
                Slice<HistoricalCandleEntity> batch = historicalCandleRepository.findForwardSliceAfterOpenTime(
                    exchId, instId, StrategyTimeframe.M5, afterOpen, PageRequest.of(0, 4)
                );
                for (HistoricalCandleEntity c : batch) {
                    forwardIds.add(c.getId());
                }
                if (!batch.hasNext()) {
                    break;
                }
                afterOpen = batch.getContent().getLast().getOpenTimeUtc();
            }
            assertEquals(ascendingInsertedIds, forwardIds);
        });
    }

    @Test
    void backtestTradesAndEquitySnapshotsPaginateDeterministically() {
        BaseFixture fixture = createBaseFixture("bt");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        Long runId = txTemplate.execute(status -> {
            BacktestRunEntity run = new BacktestRunEntity();
            run.setStrategyVersion(strategyVersionRepository.getReferenceById(fixture.strategyVersion.getId()));
            run.setRequestedBy(userRepository.getReferenceById(fixture.user.getId()));
            run.setMarketDataSource(marketDataSourceRepository.getReferenceById(fixture.marketDataSource.getId()));
            run.setStatus(BacktestStatus.COMPLETED);
            run.setCorrelationId("corr-bt-" + UUID.randomUUID());
            run = backtestRunRepository.saveAndFlush(run);

            Instant t0 = Instant.parse("2026-10-02T00:00:00Z");
            for (int i = 1; i <= 5; i++) {
                BacktestTradeEntity trade = new BacktestTradeEntity();
                trade.setBacktestRun(run);
                trade.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
                trade.setTradeSeq(i);
                trade.setSide(TradeSide.LONG);
                trade.setContractType(ContractType.LINEAR);
                trade.setSettlementCurrency("USDT");
                trade.setEntryTimeUtc(t0.plusSeconds(i * 600L));
                trade.setExitTimeUtc(t0.plusSeconds(i * 600L + 300L));
                trade.setEntryPrice(new BigDecimal("60000.00000000"));
                trade.setExitPrice(new BigDecimal("60100.00000000"));
                trade.setQuantity(BigDecimal.ONE);
                trade.setGrossPnl(new BigDecimal("100.00000000"));
                trade.setFeeCost(new BigDecimal("2.00000000"));
                trade.setFundingCost(BigDecimal.ZERO);
                trade.setNetPnl(new BigDecimal("98.00000000"));
                trade.setExitReason("TP");
                backtestTradeRepository.saveAndFlush(trade);

                BacktestEquitySnapshotEntity snap = new BacktestEquitySnapshotEntity();
                snap.setBacktestRun(run);
                snap.setSnapshotTimeUtc(t0.plusSeconds(i * 600L));
                snap.setEquity(new BigDecimal("10000.00000000").add(new BigDecimal(i * 98)));
                snap.setCumulativeNetPnl(new BigDecimal(i * 98));
                snap.setDrawdownPct(BigDecimal.ZERO);
                backtestEquitySnapshotRepository.saveAndFlush(snap);
            }
            return run.getId();
        });

        txTemplate.executeWithoutResult(status -> {
            Page<BacktestTradeEntity> p0 = backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(
                runId, PageRequest.of(0, 2)
            );
            Page<BacktestTradeEntity> p1 = backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(
                runId, PageRequest.of(1, 2)
            );
            Page<BacktestTradeEntity> p2 = backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(
                runId, PageRequest.of(2, 2)
            );
            Page<BacktestTradeEntity> p3 = backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(
                runId, PageRequest.of(3, 2)
            );

            assertEquals(5L, p0.getTotalElements());
            assertEquals(3, p0.getTotalPages());
            assertEquals(2, p0.getNumberOfElements());
            assertEquals(2, p1.getNumberOfElements());
            assertEquals(1, p2.getNumberOfElements());
            assertFalse(p2.hasNext());
            assertTrue(p3.isEmpty());

            List<Integer> seqs = new ArrayList<>();
            p0.forEach(t -> seqs.add(t.getTradeSeq()));
            p1.forEach(t -> seqs.add(t.getTradeSeq()));
            p2.forEach(t -> seqs.add(t.getTradeSeq()));
            assertEquals(List.of(1, 2, 3, 4, 5), seqs);

            // Trade keyset seek by tradeSeq
            List<Integer> seekSeqs = new ArrayList<>();
            int afterSeq = 0;
            while (true) {
                Slice<BacktestTradeEntity> batch = backtestTradeRepository
                    .findByBacktestRun_IdAndTradeSeqGreaterThanOrderByTradeSeqAscIdAsc(runId, afterSeq, PageRequest.of(0, 2));
                for (BacktestTradeEntity t : batch) {
                    seekSeqs.add(t.getTradeSeq());
                }
                if (!batch.hasNext()) {
                    break;
                }
                afterSeq = batch.getContent().getLast().getTradeSeq();
            }
            assertEquals(List.of(1, 2, 3, 4, 5), seekSeqs);

            // Equity snapshots keyset seek
            List<Instant> snapTimes = new ArrayList<>();
            Instant afterSnap = Instant.EPOCH;
            while (true) {
                Slice<BacktestEquitySnapshotEntity> batch = backtestEquitySnapshotRepository
                    .findByBacktestRun_IdAndSnapshotTimeUtcGreaterThanOrderBySnapshotTimeUtcAscIdAsc(
                        runId, afterSnap, PageRequest.of(0, 3)
                    );
                for (BacktestEquitySnapshotEntity s : batch) {
                    snapTimes.add(s.getSnapshotTimeUtc());
                }
                if (!batch.hasNext()) {
                    break;
                }
                afterSnap = batch.getContent().getLast().getSnapshotTimeUtc();
            }
            assertEquals(5, snapTimes.size());
        });
    }

    @Test
    void ledgersFeesAndRiskEventsPaginateDeterministicallyWithTieBreakersAndPreserveCompleteReconciliation() {
        BaseFixture fixture = createBaseFixture("ledger");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        Instant tiedOccurredAt = Instant.parse("2026-10-03T12:00:00Z");
        List<Long> insertedPtxIds = txTemplate.execute(status -> {
            OrderEntity feeOrder = new OrderEntity();
            feeOrder.setTradingSession(tradingSessionRepository.getReferenceById(fixture.tradingSession.getId()));
            feeOrder.setExchangeAccount(exchangeAccountRepository.getReferenceById(fixture.exchangeAccount.getId()));
            feeOrder.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
            feeOrder.setExchangeContractSpec(exchangeContractSpecRepository.getReferenceById(fixture.contractSpec.getId()));
            feeOrder.setClientOrderId("cli-fee-" + UUID.randomUUID());
            feeOrder.setIdempotencyKey("idemp-fee-" + UUID.randomUUID());
            feeOrder.setCorrelationId("corr-fee-order");
            feeOrder.setDirection(TradeSide.LONG);
            feeOrder.setIntent(LiveOrderIntent.AUTOMATED_ENTRY);
            feeOrder.setOrderType(OrderType.LIMIT);
            feeOrder.setRequestedQuantity(new BigDecimal("5.000000000000"));
            feeOrder.setRemainingQuantity(BigDecimal.ZERO);
            feeOrder.setRequestedPrice(new BigDecimal("60000.00000000"));
            feeOrder.setStatus(LiveOrderStatus.FILLED);
            feeOrder = orderRepository.saveAndFlush(feeOrder);

            List<Long> ids = new ArrayList<>();
            for (int i = 0; i < 5; i++) {
                Instant occurred = (i == 2 || i == 3) ? tiedOccurredAt : tiedOccurredAt.minusSeconds((4 - i) * 60L);
                PortfolioTransactionEntity pt = new PortfolioTransactionEntity();
                pt.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
                pt.setIdempotencyKey("ptx-pag-" + i + "-" + UUID.randomUUID());
                pt.setCorrelationId("corr-ptx-" + i);
                pt.setEntryType(i == 0 ? PortfolioTransactionEntryType.DEPOSIT : PortfolioTransactionEntryType.REALIZED_GROSS_PNL);
                pt.setCountsTowardTradingPnl(i > 0);
                pt.setSettlementCurrency("USDT");
                pt.setSignedAmountSettlement(new BigDecimal("100.00000000"));
                pt.setMarginDeltaSettlement(BigDecimal.ZERO);
                pt.setCashBalanceAfter(new BigDecimal((i + 1) * 100));
                pt.setLockedMarginAfter(BigDecimal.ZERO);
                pt.setAvailableBalanceAfter(new BigDecimal((i + 1) * 100));
                pt.setOccurredAtUtc(occurred);
                ids.add(portfolioTransactionRepository.saveAndFlush(pt).getId());

                OrderFillEntity fill = new OrderFillEntity();
                fill.setOrder(feeOrder);
                fill.setExchangeAccount(exchangeAccountRepository.getReferenceById(fixture.exchangeAccount.getId()));
                fill.setExchangeFillId("exf-" + i + "-" + UUID.randomUUID());
                fill.setIdempotencyKey("fill-idemp-" + i + "-" + UUID.randomUUID());
                fill.setFillQuantity(BigDecimal.ONE);
                fill.setFillPrice(new BigDecimal("60000.00000000"));
                fill.setFeeAmount(new BigDecimal("1.25000000"));
                fill.setFeeCurrency("USDT");
                fill.setLiquidityRole(LiquidityRole.TAKER);
                fill.setPayloadSha256("f".repeat(64));
                fill.setFilledAtUtc(occurred);
                fill = orderFillRepository.saveAndFlush(fill);

                FeeRecordEntity fee = new FeeRecordEntity();
                fee.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
                fee.setOrder(feeOrder);
                fee.setOrderFill(fill);
                fee.setIdempotencyKey("fee-pag-" + i + "-" + UUID.randomUUID());
                fee.setFeeCurrency("USDT");
                fee.setFeeAmount(new BigDecimal("1.25000000"));
                fee.setFeeRole(FeeRole.TAKER);
                fee.setChargedAtUtc(occurred);
                feeRecordRepository.saveAndFlush(fee);

                RiskEventEntity re = new RiskEventEntity();
                re.setRiskConfiguration(riskConfigurationRepository.getReferenceById(fixture.riskConfiguration.getId()));
                re.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
                re.setEventCategory(RiskEventCategory.MARGIN_WARNING);
                re.setSeverity(RiskEventSeverity.WARNING);
                re.setActionTaken("ALERT");
                re.setCorrelationId("corr-risk-" + i);
                re.setDetail("Threshold check " + i);
                re.setOccurredAtUtc(occurred);
                riskEventRepository.saveAndFlush(re);
            }
            return ids;
        });

        txTemplate.executeWithoutResult(status -> {
            Long portId = fixture.livePortfolio.getId();

            // Keyset cursor pagination handles equal timestamps (i=2 and i=3) cleanly via id tie-breaker
            List<Long> seekIdsDesc = new ArrayList<>();
            Instant cursorTime = Instant.parse("2027-01-01T00:00:00Z");
            Long cursorId = Long.MAX_VALUE;
            while (true) {
                Slice<PortfolioTransactionEntity> batch = portfolioTransactionRepository.findSliceBeforeCursor(
                    portId, "USDT", cursorTime, cursorId, PageRequest.of(0, 2)
                );
                for (PortfolioTransactionEntity pt : batch) {
                    seekIdsDesc.add(pt.getId());
                }
                if (!batch.hasNext()) {
                    break;
                }
                PortfolioTransactionEntity last = batch.getContent().getLast();
                cursorTime = last.getOccurredAtUtc();
                cursorId = last.getId();
            }
            assertEquals(5, seekIdsDesc.size());
            assertEquals(5, new HashSet<>(seekIdsDesc).size());
            // Highest id among tied timestamps must precede lower id
            assertTrue(seekIdsDesc.indexOf(insertedPtxIds.get(3)) < seekIdsDesc.indexOf(insertedPtxIds.get(2)));

            // Complete reconciliation query & streamed reconciliation query agree 100%
            List<PortfolioTransactionEntity> fullPnlRows = portfolioTransactionRepository
                .findByPortfolio_IdAndCountsTowardTradingPnlOrderByOccurredAtUtcAsc(portId, true);
            List<Long> streamedPnlIds = new ArrayList<>();
            long afterId = 0L;
            while (true) {
                Slice<PortfolioTransactionEntity> chunk = portfolioTransactionRepository
                    .findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc(
                        portId, true, afterId, PageRequest.of(0, 2)
                    );
                for (PortfolioTransactionEntity pt : chunk) {
                    streamedPnlIds.add(pt.getId());
                }
                if (!chunk.hasNext()) {
                    break;
                }
                afterId = chunk.getContent().getLast().getId();
            }
            assertEquals(4, fullPnlRows.size());
            assertEquals(4, streamedPnlIds.size());
            assertEquals(
                fullPnlRows.stream().map(PortfolioTransactionEntity::getId).collect(java.util.stream.Collectors.toSet()),
                new HashSet<>(streamedPnlIds)
            );

            // Verify FeeRecord & RiskEvent bounded pages
            Page<FeeRecordEntity> feePage = feeRecordRepository.findByPortfolio_IdOrderByChargedAtUtcDescIdDesc(
                portId, PageRequest.of(0, 3)
            );
            assertEquals(5L, feePage.getTotalElements());
            assertEquals(3, feePage.getNumberOfElements());

            Page<RiskEventEntity> riskPage = riskEventRepository.findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(
                portId, PageRequest.of(0, 4)
            );
            assertEquals(5L, riskPage.getTotalElements());
            assertEquals(4, riskPage.getNumberOfElements());
        });
    }

    @Test
    void notificationsAuditLogsOutboxMonitoringAndLockingCompatibilityHold() {
        BaseFixture fixture = createBaseFixture("compat");
        TransactionTemplate txTemplate = newRequiresNewTxTemplate();

        Instant sharedAuditTime = Instant.parse("2026-10-04T08:00:00Z");
        txTemplate.executeWithoutResult(status -> {
            UserEntity user = userRepository.getReferenceById(fixture.user.getId());
            for (int i = 0; i < 5; i++) {
                NotificationEntity n = new NotificationEntity();
                n.setUser(user);
                n.setCategory(NotificationCategory.INFORMATIONAL);
                n.setEventSource("TEST");
                n.setTitle("Notice " + i);
                n.setMessage("Body " + i);
                if (i == 4) {
                    n.setDeletedAtUtc(Instant.now());
                }
                notificationRepository.saveAndFlush(n);

                AuditLogEntity al = new AuditLogEntity();
                al.setActorUser(user);
                al.setActorType(AuditActorType.SYSTEM);
                al.setEventType("PAGINATION_TEST");
                al.setEntityType("Order");
                al.setEntityId("ord-" + i);
                al.setActionSummary("Summary " + i);
                al.setCorrelationId("corr-al-" + i);
                al.setOccurredAtUtc((i == 1 || i == 2) ? sharedAuditTime : sharedAuditTime.plusSeconds(i));
                auditLogRepository.saveAndFlush(al);
            }

            for (int i = 0; i < 5; i++) {
                OutboxEventEntity oe = new OutboxEventEntity();
                oe.setAggregateType("Order");
                oe.setAggregateId(500L + i);
                oe.setEventType("ORDER_CREATED");
                oe.setIdempotencyKey("oe-pag-" + i + "-" + UUID.randomUUID());
                oe.setCorrelationId("corr-oe-pag");
                oe.setPayloadJson("{\"i\":" + i + "}");
                oe.setPublishStatus(i < 3 ? OutboxPublishStatus.PENDING : OutboxPublishStatus.PUBLISHED);
                outboxEventRepository.saveAndFlush(oe);
            }

            PortfolioBalanceEntity bal = new PortfolioBalanceEntity();
            bal.setPortfolio(portfolioRepository.getReferenceById(fixture.livePortfolio.getId()));
            bal.setCurrency("USDT");
            bal.setCashBalance(new BigDecimal("500.00000000"));
            bal.setLockedMargin(BigDecimal.ZERO);
            bal.setAvailableBalance(new BigDecimal("500.00000000"));
            bal.setTotalEquityCurrency(new BigDecimal("500.00000000"));
            portfolioBalanceRepository.saveAndFlush(bal);

            for (int i = 0; i < 3; i++) {
                OrderEntity order = new OrderEntity();
                order.setTradingSession(tradingSessionRepository.getReferenceById(fixture.tradingSession.getId()));
                order.setExchangeAccount(exchangeAccountRepository.getReferenceById(fixture.exchangeAccount.getId()));
                order.setInstrument(instrumentRepository.getReferenceById(fixture.instrument.getId()));
                order.setExchangeContractSpec(exchangeContractSpecRepository.getReferenceById(fixture.contractSpec.getId()));
                order.setClientOrderId("cli-pag-" + i + "-" + UUID.randomUUID());
                order.setIdempotencyKey("idemp-pag-" + i + "-" + UUID.randomUUID());
                order.setCorrelationId("corr-ord-pag");
                order.setDirection(TradeSide.LONG);
                order.setIntent(LiveOrderIntent.AUTOMATED_ENTRY);
                order.setOrderType(OrderType.LIMIT);
                order.setRequestedQuantity(BigDecimal.ONE);
                order.setRemainingQuantity(BigDecimal.ONE);
                order.setRequestedPrice(new BigDecimal("60000.00000000"));
                order.setStatus(LiveOrderStatus.CREATED);
                orderRepository.saveAndFlush(order);
            }
        });

        txTemplate.executeWithoutResult(status -> {
            // Soft-deleted notification filtered out: 4 active remain across 2 pages of 2
            Page<NotificationEntity> nPage = notificationRepository
                .findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDescIdDesc(fixture.user.getId(), PageRequest.of(0, 2));
            assertEquals(4L, nPage.getTotalElements());
            assertEquals(2, nPage.getTotalPages());

            // Keyset seek on audit logs with tied timestamp yields all 5 unique IDs
            Set<Long> auditIds = new HashSet<>();
            Instant cursorT = Instant.parse("2027-01-01T00:00:00Z");
            Long cursorId = Long.MAX_VALUE;
            while (true) {
                Slice<AuditLogEntity> slice = auditLogRepository.findSliceByEventTypeBeforeCursor(
                    "PAGINATION_TEST", cursorT, cursorId, PageRequest.of(0, 2)
                );
                slice.forEach(a -> auditIds.add(a.getId()));
                if (!slice.hasNext()) {
                    break;
                }
                AuditLogEntity tail = slice.getContent().getLast();
                cursorT = tail.getOccurredAtUtc();
                cursorId = tail.getId();
            }
            assertEquals(5, auditIds.size());

            // Read-only Outbox monitoring Page & keyset seek + SKIP LOCKED claimer coexistence
            Page<OutboxEventEntity> pendingPage = outboxEventRepository
                .findByPublishStatusOrderByCreatedAtUtcAscIdAsc(OutboxPublishStatus.PENDING, PageRequest.of(0, 2));
            assertEquals(3L, pendingPage.getTotalElements());

            Slice<OutboxEventEntity> afterCursor = outboxEventRepository.findNextSliceByPublishStatusAfterCursor(
                OutboxPublishStatus.PENDING, Instant.EPOCH, 0L, PageRequest.of(0, 10)
            );
            assertEquals(3, afterCursor.getNumberOfElements());

            List<OutboxEventEntity> claimed = outboxEventRepository.claimPendingBatchForUpdateSkipLocked(2);
            assertEquals(2, claimed.size());

            // Existing pessimistic locks on orders & portfolio balances still operate cleanly
            assertEquals(2, orderRepository.findByStatusForUpdate(LiveOrderStatus.CREATED, PageRequest.of(0, 2)).size());
            assertTrue(portfolioBalanceRepository.findByPortfolioIdAndCurrencyForUpdate(
                fixture.livePortfolio.getId(), "USDT"
            ).isPresent());
        });
    }

    private TransactionTemplate newRequiresNewTxTemplate() {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return template;
    }

    private BaseFixture createBaseFixture(String tag) {
        String suffix = tag + "-" + UUID.randomUUID().toString().substring(0, 8);
        return newRequiresNewTxTemplate().execute(status -> {
            UserEntity user = new UserEntity();
            user.setEmail(suffix + "@algoforge.test");
            user.setUsername("u_" + suffix.replace("-", "_"));
            user.setPasswordHash("$argon2id$test");
            user.setDisplayName("Pag Tester " + suffix);
            user.setAccountStatus(AccountStatus.ACTIVE);
            user = userRepository.saveAndFlush(user);

            ExchangeEntity exchange = new ExchangeEntity();
            exchange.setExchangeCode(("EX_" + suffix).toUpperCase().substring(0, Math.min(20, ("EX_" + suffix).length())));
            exchange.setDisplayName("Delta Pag " + suffix);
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
            instrument.setSymbol(("P" + UUID.randomUUID().toString().substring(0, 6)).toUpperCase());
            instrument.setAssetName("Asset " + suffix);
            instrument.setAssetClass(AssetClass.CRYPTO);
            instrument = instrumentRepository.saveAndFlush(instrument);

            MarketDataSourceEntity mds = new MarketDataSourceEntity();
            mds.setSourceCode("MDS_" + suffix.toUpperCase());
            mds.setSourceType(MarketDataSourceType.EXCHANGE_REST);
            mds.setPriority((byte) 1);
            mds = marketDataSourceRepository.saveAndFlush(mds);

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

            return new BaseFixture(
                user, exchange, exAccount, instrument, mds, spec, livePortfolio, version, riskConfig, tradingSession
            );
        });
    }

    private record BaseFixture(
        UserEntity user,
        ExchangeEntity exchange,
        ExchangeAccountEntity exchangeAccount,
        InstrumentEntity instrument,
        MarketDataSourceEntity marketDataSource,
        ExchangeContractSpecEntity contractSpec,
        PortfolioEntity livePortfolio,
        StrategyVersionEntity strategyVersion,
        RiskConfigurationEntity riskConfiguration,
        TradingSessionEntity tradingSession
    ) {}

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
                // Fall back to process destroy below
            }
            try {
                if (!proc.waitFor(10, java.util.concurrent.TimeUnit.SECONDS)) {
                    proc.destroy();
                    if (!proc.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                        proc.destroyForcibly();
                        proc.waitFor(5, java.util.concurrent.TimeUnit.SECONDS);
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
                            // Retry next attempt
                        }
                    });
                } catch (IOException ignored) {
                    // Retry next attempt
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
            throw new IllegalStateException("Interrupted during pagination test wait", e);
        }
    }
}
