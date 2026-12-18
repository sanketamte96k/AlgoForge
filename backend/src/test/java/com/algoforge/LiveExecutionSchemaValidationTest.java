package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.ExchangeOrderMappingEntity;
import com.algoforge.entity.ExecutionEventEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OrderFillEntity;
import com.algoforge.entity.OrderReconciliationRecordEntity;
import com.algoforge.entity.PositionEntity;
import com.algoforge.entity.PositionEventEntity;
import com.algoforge.entity.ProtectiveStopEntity;
import com.algoforge.entity.TradeTransactionEntity;
import com.algoforge.entity.TradingSessionEntity;
import com.algoforge.enums.LiveOrderStatus;
import com.algoforge.enums.LivePositionStatus;
import com.algoforge.enums.LiveSessionStatus;
import com.algoforge.enums.ReconciliationStatus;
import com.algoforge.repository.ExchangeOrderMappingRepository;
import com.algoforge.repository.ExecutionEventRepository;
import com.algoforge.repository.OrderFillRepository;
import com.algoforge.repository.OrderReconciliationRecordRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.PositionEventRepository;
import com.algoforge.repository.PositionRepository;
import com.algoforge.repository.ProtectiveStopRepository;
import com.algoforge.repository.TradeTransactionRepository;
import com.algoforge.repository.TradingSessionRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.math.BigDecimal;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 10 V8
 * Live Execution entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class LiveExecutionSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private TradingSessionRepository tradingSessionRepository;
    @Autowired private PositionRepository positionRepository;
    @Autowired private OrderRepository orderRepository;
    @Autowired private OrderFillRepository orderFillRepository;
    @Autowired private PositionEventRepository positionEventRepository;
    @Autowired private TradeTransactionRepository tradeTransactionRepository;
    @Autowired private ExecutionEventRepository executionEventRepository;
    @Autowired private OrderReconciliationRecordRepository orderReconciliationRecordRepository;
    @Autowired private ExchangeOrderMappingRepository exchangeOrderMappingRepository;
    @Autowired private ProtectiveStopRepository protectiveStopRepository;

    @Test
    void allTenV8EntitiesAreDiscoveredAndValidatedWithV1ThroughV7() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 72);
        assertTrue(discoveredClasses.containsAll(Set.of(
            TradingSessionEntity.class,
            PositionEntity.class,
            OrderEntity.class,
            OrderFillEntity.class,
            PositionEventEntity.class,
            TradeTransactionEntity.class,
            ExecutionEventEntity.class,
            OrderReconciliationRecordEntity.class,
            ExchangeOrderMappingEntity.class,
            ProtectiveStopEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalJsonVersionAndForeignKeyMappingsMatchV8Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<TradingSessionEntity> tsType = metamodel.entity(TradingSessionEntity.class);
        assertEquals(Long.class, tsType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, tsType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, tsType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, tsType.getAttribute("strategyDeploymentRecord").getPersistentAttributeType());

        EntityType<PositionEntity> posType = metamodel.entity(PositionEntity.class);
        assertEquals(UUID.class, posType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, posType.getSingularAttribute("openQuantity").getJavaType());
        assertEquals(BigDecimal.class, posType.getSingularAttribute("netPnlCumulative").getJavaType());
        assertTrue(posType.hasVersionAttribute());

        EntityType<OrderEntity> ordType = metamodel.entity(OrderEntity.class);
        assertEquals(UUID.class, ordType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ordType.getAttribute("tradingSession").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ordType.getAttribute("exchangeContractSpec").getPersistentAttributeType());
        assertEquals(BigDecimal.class, ordType.getSingularAttribute("requestedQuantity").getJavaType());
        assertTrue(ordType.hasVersionAttribute());

        EntityType<OrderFillEntity> ofType = metamodel.entity(OrderFillEntity.class);
        assertEquals(UUID.class, ofType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, ofType.getSingularAttribute("slippageBps").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ofType.getAttribute("order").getPersistentAttributeType());

        EntityType<PositionEventEntity> peType = metamodel.entity(PositionEventEntity.class);
        assertEquals(UUID.class, peType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, peType.getSingularAttribute("qtyDelta").getJavaType());

        EntityType<TradeTransactionEntity> ttType = metamodel.entity(TradeTransactionEntity.class);
        assertEquals(UUID.class, ttType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, ttType.getAttribute("reversalOfTx").getPersistentAttributeType());
        assertEquals(BigDecimal.class, ttType.getSingularAttribute("signedAmount").getJavaType());

        EntityType<ExecutionEventEntity> eeType = metamodel.entity(ExecutionEventEntity.class);
        assertEquals(UUID.class, eeType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eeType.getAttribute("order").getPersistentAttributeType());

        EntityType<OrderReconciliationRecordEntity> orrType = metamodel.entity(OrderReconciliationRecordEntity.class);
        assertEquals(String.class, orrType.getSingularAttribute("exchangeQueryPayload").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, orrType.getAttribute("resolvedByUser").getPersistentAttributeType());

        EntityType<ExchangeOrderMappingEntity> eomType = metamodel.entity(ExchangeOrderMappingEntity.class);
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, eomType.getAttribute("order").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eomType.getAttribute("exchangeAccount").getPersistentAttributeType());

        EntityType<ProtectiveStopEntity> psType = metamodel.entity(ProtectiveStopEntity.class);
        assertEquals(Short.class, psType.getSingularAttribute("retryAttempts").getJavaType());
        assertEquals(BigDecimal.class, psType.getSingularAttribute("triggerPrice").getJavaType());
    }

    @Test
    void allTenV8RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, tradingSessionRepository.count());
        assertEquals(0L, positionRepository.count());
        assertEquals(0L, orderRepository.count());
        assertEquals(0L, orderFillRepository.count());
        assertEquals(0L, positionEventRepository.count());
        assertEquals(0L, tradeTransactionRepository.count());
        assertEquals(0L, executionEventRepository.count());
        assertEquals(0L, orderReconciliationRecordRepository.count());
        assertEquals(0L, exchangeOrderMappingRepository.count());
        assertEquals(0L, protectiveStopRepository.count());

        assertTrue(tradingSessionRepository.findByExchangeAccount_IdAndSessionStatus(1L, LiveSessionStatus.READY).isEmpty());
        assertTrue(positionRepository.findByStatusAndExchangeAccount_IdAndInstrument_Id(LivePositionStatus.OPEN, 1L, 1L).isEmpty());
        assertTrue(orderRepository.findByStatusOrderByCreatedAtUtcDesc(LiveOrderStatus.UNKNOWN).isEmpty());
        assertTrue(orderFillRepository.findByIdempotencyKey("missing-fill").isEmpty());
        assertTrue(positionEventRepository.findByPosition_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(tradeTransactionRepository.findByIdempotencyKey("missing-tt").isEmpty());
        assertTrue(executionEventRepository.findByOrder_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(orderReconciliationRecordRepository.findByReconciliationStatusAndExchangeAccount_IdOrderByDetectedAtUtcAsc(ReconciliationStatus.PENDING, 1L).isEmpty());
        assertTrue(exchangeOrderMappingRepository.findByOrder_Id(1L).isEmpty());
        assertTrue(protectiveStopRepository.findByPosition_IdAndStopStatus(1L, com.algoforge.enums.ProtectiveStopStatus.ACTIVE).isEmpty());
    }
}
