package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.ExecutionEventSeverity;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.enums.TradeTransactionCategory;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.DailyPnlRepository;
import com.algoforge.repository.ExecutionEventRepository;
import com.algoforge.repository.ExposureSnapshotRepository;
import com.algoforge.repository.FeeRecordRepository;
import com.algoforge.repository.FundingRateRecordRepository;
import com.algoforge.repository.FundingRecordRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.LeverageHistoryRepository;
import com.algoforge.repository.MarginSnapshotRepository;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OrderFillRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperDailyPnlRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionEventRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.RealizedPnlRecordRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.SignalRepository;
import com.algoforge.repository.SystemEventRepository;
import com.algoforge.repository.TradeTransactionRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
import java.sql.Connection;
import java.time.Instant;
import java.time.LocalDate;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies against an isolated disposable V1-V13 MySQL instance (with Hibernate
 * ddl-auto=validate) that all new Pageable, Page, Slice, and keyset/seek
 * repository query methods compile cleanly and return empty pages/slices on an
 * empty schema.
 */
@SpringBootTest(
        classes = AlgoForgeApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.MOCK,
        properties = {
            "spring.jpa.hibernate.ddl-auto=validate",
            "spring.flyway.enabled=false"
        }
)
class PaginationReadOnlyTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired
    private DataSource dataSource;
    @Autowired
    private Environment environment;

    @Autowired
    private HistoricalCandleRepository historicalCandleRepository;
    @Autowired
    private FundingRateRecordRepository fundingRateRecordRepository;
    @Autowired
    private BacktestRunRepository backtestRunRepository;
    @Autowired
    private BacktestTradeRepository backtestTradeRepository;
    @Autowired
    private BacktestEquitySnapshotRepository backtestEquitySnapshotRepository;
    @Autowired
    private SignalRepository signalRepository;
    @Autowired
    private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired
    private PortfolioSnapshotRepository portfolioSnapshotRepository;
    @Autowired
    private DailyPnlRepository dailyPnlRepository;
    @Autowired
    private PaperPositionRepository paperPositionRepository;
    @Autowired
    private PaperOrderRepository paperOrderRepository;
    @Autowired
    private PaperOrderFillRepository paperOrderFillRepository;
    @Autowired
    private PaperTransactionRepository paperTransactionRepository;
    @Autowired
    private PaperPortfolioSnapshotRepository paperPortfolioSnapshotRepository;
    @Autowired
    private PaperDailyPnlRepository paperDailyPnlRepository;
    @Autowired
    private OrderRepository orderRepository;
    @Autowired
    private OrderFillRepository orderFillRepository;
    @Autowired
    private PositionRepository positionRepository;
    @Autowired
    private PositionEventRepository positionEventRepository;
    @Autowired
    private TradeTransactionRepository tradeTransactionRepository;
    @Autowired
    private ExecutionEventRepository executionEventRepository;
    @Autowired
    private RealizedPnlRecordRepository realizedPnlRecordRepository;
    @Autowired
    private UnrealizedPnlSnapshotRepository unrealizedPnlSnapshotRepository;
    @Autowired
    private FeeRecordRepository feeRecordRepository;
    @Autowired
    private FundingRecordRepository fundingRecordRepository;
    @Autowired
    private RiskEventRepository riskEventRepository;
    @Autowired
    private MarginSnapshotRepository marginSnapshotRepository;
    @Autowired
    private ExposureSnapshotRepository exposureSnapshotRepository;
    @Autowired
    private LeverageHistoryRepository leverageHistoryRepository;
    @Autowired
    private NotificationRepository notificationRepository;
    @Autowired
    private NotificationDeliveryAttemptRepository notificationDeliveryAttemptRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;
    @Autowired
    private SecurityEventRepository securityEventRepository;
    @Autowired
    private SystemEventRepository systemEventRepository;
    @Autowired
    private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired
    private OutboxEventRepository outboxEventRepository;

    @Test
    void validatesTargetSchemaAndBootstrapAgainstAlgoforgeDev() throws Exception {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));
        try (Connection connection = dataSource.getConnection()) {
            assertNotEquals("algoforge_dev", connection.getCatalog());
            assertEquals(DisposableSchemaValidationMySqlSupport.DISPOSABLE_DB, connection.getCatalog());
        }
    }

    @Test
    @Transactional(readOnly = true)
    void boundedPageSliceAndKeysetQueriesExecuteCleanlyWithZeroRows() {
        Pageable page = PageRequest.of(0, 10);
        Instant now = Instant.now();

        assertTrue(historicalCandleRepository.findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDescIdDesc(
                -1L, StrategyTimeframe.M5, page
        ).isEmpty());
        assertTrue(historicalCandleRepository.findSliceBeforeCursor(-1L, StrategyTimeframe.M5, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(historicalCandleRepository.findForwardSliceAfterOpenTime(-1L, -1L, StrategyTimeframe.M5, Instant.EPOCH, page).isEmpty());

        assertTrue(fundingRateRecordRepository.findByInstrument_IdOrderByFundingTimestampUtcDescIdDesc(-1L, page).isEmpty());
        assertTrue(fundingRateRecordRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());

        var emptyRuns = backtestRunRepository.findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
                -1L, BacktestStatus.COMPLETED, page
        );
        assertEquals(0L, emptyRuns.getTotalElements());
        assertFalse(emptyRuns.hasNext());

        assertTrue(backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAscIdAsc(-1L, page).isEmpty());
        assertTrue(backtestTradeRepository.findByBacktestRun_IdAndTradeSeqGreaterThanOrderByTradeSeqAscIdAsc(-1L, 0, page).isEmpty());
        assertTrue(backtestEquitySnapshotRepository.findByBacktestRun_IdOrderBySnapshotTimeUtcAscIdAsc(-1L, page).isEmpty());

        assertTrue(signalRepository.findByStrategyVersion_IdOrderByBarCloseTimeUtcDescIdDesc(-1L, page).isEmpty());
        assertTrue(signalRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());

        assertTrue(portfolioTransactionRepository.findByPortfolio_IdAndSettlementCurrencyOrderByOccurredAtUtcDescIdDesc(
                -1L, "USDT", page
        ).isEmpty());
        assertTrue(portfolioTransactionRepository.findSliceBeforeCursor(-1L, "USDT", now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(portfolioTransactionRepository.findByPortfolio_IdAndCountsTowardTradingPnlAndIdGreaterThanOrderByIdAsc(
                -1L, true, 0L, page
        ).isEmpty());
        assertTrue(portfolioSnapshotRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(dailyPnlRepository.findByPortfolio_IdAndPnlDateLessThanEqualOrderByPnlDateDescIdDesc(
                -1L, LocalDate.now(), page
        ).isEmpty());

        assertTrue(paperPositionRepository.findByStatusAndInstrument_IdAndPortfolio_IdOrderByIdAsc(
                PositionStatus.OPEN, -1L, -1L, page
        ).isEmpty());
        assertTrue(paperOrderRepository.findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDescIdDesc(
                -1L, OrderStatus.FILLED, page
        ).isEmpty());
        assertTrue(paperOrderFillRepository.findByPaperOrder_IdOrderByFilledAtUtcAscIdAsc(-1L, page).isEmpty());
        assertTrue(paperTransactionRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(paperPortfolioSnapshotRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(paperDailyPnlRepository.findByPortfolio_IdOrderByPnlDateDescIdDesc(-1L, page).isEmpty());

        assertTrue(orderRepository.findByStatusOrderByCreatedAtUtcDescIdDesc(LiveOrderStatus.FILLED, page).isEmpty());
        assertTrue(orderFillRepository.findByOrder_IdOrderByFilledAtUtcAscIdAsc(-1L, page).isEmpty());
        assertTrue(positionRepository.findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
                -1L, LivePositionStatus.OPEN, page
        ).isEmpty());
        assertTrue(positionEventRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(tradeTransactionRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(tradeTransactionRepository.findByPosition_IdAndTxCategoryOrderByOccurredAtUtcAscIdAsc(
                -1L, TradeTransactionCategory.TRADING_FEE, page
        ).isEmpty());
        assertTrue(executionEventRepository.findSliceBySeverityBeforeCursor(
                ExecutionEventSeverity.DANGER, now, Long.MAX_VALUE, page
        ).isEmpty());

        assertTrue(realizedPnlRecordRepository.findSliceBeforeCursor(-1L, -1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(unrealizedPnlSnapshotRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(feeRecordRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(fundingRecordRepository.findSliceBeforeCursor(-1L, -1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(riskEventRepository.findBySeverityAndResolvedAtUtcIsNullOrderByOccurredAtUtcDescIdDesc(
                RiskEventSeverity.CRITICAL, page
        ).isEmpty());
        assertTrue(riskEventRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(marginSnapshotRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(exposureSnapshotRepository.findSliceBeforeCursor(-1L, -1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(leverageHistoryRepository.findSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());

        assertTrue(notificationRepository.findByUser_IdAndDeletedAtUtcIsNullAndIsReadAndCategoryOrderByCreatedAtUtcDescIdDesc(
                -1L, false, NotificationCategory.CRITICAL, page
        ).isEmpty());
        assertTrue(notificationRepository.findFeedSliceBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(notificationDeliveryAttemptRepository.findByUserSession_IdOrderByAttemptedAtUtcDescIdDesc(-1L, page).isEmpty());
        assertTrue(auditLogRepository.findSliceByEventTypeBeforeCursor("TEST", now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(securityEventRepository.findSliceByUserBeforeCursor(-1L, now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(systemEventRepository.findSliceByServiceBeforeCursor("core", now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(serviceHealthEventRepository.findSliceByComponentBeforeCursor("mysql", now, Long.MAX_VALUE, page).isEmpty());
        assertTrue(outboxEventRepository.findByPublishStatusOrderByCreatedAtUtcAscIdAsc(OutboxPublishStatus.PENDING, page).isEmpty());
        assertTrue(outboxEventRepository.findNextSliceByPublishStatusAfterCursor(
                OutboxPublishStatus.PENDING, Instant.EPOCH, 0L, page
        ).isEmpty());
    }
}
