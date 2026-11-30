package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.TradeTransactionRepository;
import java.sql.Connection;
import java.util.List;
import java.util.UUID;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

/**
 * Verifies against algoforge_dev (with Hibernate ddl-auto=validate and zero test writes)
 * that all Phase 16.4.1.1 pessimistic locking queries, duplicate-reversal checks, and the
 * native MySQL 8.0 FOR UPDATE SKIP LOCKED outbox claim query compile and execute cleanly.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class ConcurrencyLockingReadOnlyTest {

    @Autowired private DataSource dataSource;
    @Autowired private Environment environment;

    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private TradeTransactionRepository tradeTransactionRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private PortfolioBalanceRepository portfolioBalanceRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private PositionRepository positionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @Test
    void validatesTargetSchemaAndLockingRepositoriesAgainstAlgoforgeDev() throws Exception {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));
        try (Connection connection = dataSource.getConnection()) {
            assertEquals("algoforge_dev", connection.getCatalog());
        }
    }

    @Test
    @Transactional
    void allPessimisticLockingAndSkipLockedQueriesExecuteReadOnlyWhenRecordsAreAbsent() {
        assertEquals(0L, portfolioTransactionRepository.count());
        assertEquals(0L, tradeTransactionRepository.count());
        assertEquals(0L, paperTransactionRepository.count());
        assertEquals(0L, portfolioBalanceRepository.count());
        assertEquals(0L, orderRepository.count());
        assertEquals(0L, positionRepository.count());
        assertEquals(0L, paperOrderRepository.count());
        assertEquals(0L, paperPositionRepository.count());
        assertEquals(0L, outboxEventRepository.count());

        assertFalse(portfolioTransactionRepository.existsByReversalOfTx_Id(-1L));
        assertTrue(portfolioTransactionRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(portfolioTransactionRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(portfolioTransactionRepository.findAllByIdInForUpdateOrderByIdAsc(List.of(-2L, -1L)).isEmpty());

        assertFalse(tradeTransactionRepository.existsByReversalOfTx_Id(-1L));
        assertTrue(tradeTransactionRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(tradeTransactionRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(tradeTransactionRepository.findAllByIdInForUpdateOrderByIdAsc(List.of(-2L, -1L)).isEmpty());

        assertFalse(paperTransactionRepository.existsByReversalOfTx_Id(-1L));
        assertTrue(paperTransactionRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(paperTransactionRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(paperTransactionRepository.findAllByIdInForUpdateOrderByIdAsc(List.of(-2L, -1L)).isEmpty());

        assertTrue(portfolioBalanceRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(portfolioBalanceRepository.findByPortfolioIdAndCurrencyForUpdate(-1L, "USDT").isEmpty());
        assertTrue(portfolioBalanceRepository.findByPortfolioIdForUpdateOrderByCurrencyAsc(-1L).isEmpty());

        assertTrue(orderRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(orderRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(orderRepository.findByClientOrderIdForUpdate("missing-client-order-id").isEmpty());
        assertTrue(orderRepository.findByIdempotencyKeyForUpdate("missing-idempotency-key").isEmpty());
        assertTrue(orderRepository.findByStatusForUpdate(LiveOrderStatus.ACKNOWLEDGED, PageRequest.of(0, 10)).isEmpty());

        assertTrue(positionRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(positionRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(
            positionRepository.findByStatusAndExchangeAccountIdAndInstrumentIdForUpdate(
                LivePositionStatus.OPEN, -1L, -1L, PageRequest.of(0, 10)
            ).isEmpty()
        );

        assertTrue(paperOrderRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(paperOrderRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(paperOrderRepository.findByClientOrderIdForUpdate("missing-paper-client-order-id").isEmpty());
        assertTrue(paperOrderRepository.findByIdempotencyKeyForUpdate("missing-paper-idempotency-key").isEmpty());

        assertTrue(paperPositionRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(paperPositionRepository.findByExternalUuidForUpdate(UUID.randomUUID()).isEmpty());
        assertTrue(
            paperPositionRepository.findByStatusAndInstrumentIdAndPortfolioIdForUpdate(
                PositionStatus.OPEN, -1L, -1L, PageRequest.of(0, 10)
            ).isEmpty()
        );

        assertTrue(outboxEventRepository.findByIdForUpdate(-1L).isEmpty());
        assertTrue(outboxEventRepository.findByIdempotencyKeyForUpdate("missing-outbox-key").isEmpty());
        assertTrue(outboxEventRepository.claimPendingBatchForUpdateSkipLocked(10).isEmpty());
    }
}
