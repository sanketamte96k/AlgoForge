package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.PaperDailyPnlEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperOrderFillEntity;
import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.SignalEntity;
import com.algoforge.enums.OrderStatus;
import com.algoforge.enums.PaperSessionStatus;
import com.algoforge.enums.PositionStatus;
import com.algoforge.repository.PaperDailyPnlRepository;
import com.algoforge.repository.PaperOrderFillRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperPortfolioSnapshotRepository;
import com.algoforge.repository.PaperPositionRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.PaperTransactionRepository;
import com.algoforge.repository.SignalRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 8 V7
 * Signals &amp; Paper Trading entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class SignalsAndPaperTradingSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private SignalRepository signalRepository;
    @Autowired private PaperTradingSessionRepository paperTradingSessionRepository;
    @Autowired private PaperPositionRepository paperPositionRepository;
    @Autowired private PaperOrderRepository paperOrderRepository;
    @Autowired private PaperOrderFillRepository paperOrderFillRepository;
    @Autowired private PaperTransactionRepository paperTransactionRepository;
    @Autowired private PaperPortfolioSnapshotRepository paperPortfolioSnapshotRepository;
    @Autowired private PaperDailyPnlRepository paperDailyPnlRepository;

    @Test
    void allEightV7EntitiesAreDiscoveredAndValidatedWithV1ThroughV6() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 62);
        assertTrue(discoveredClasses.containsAll(Set.of(
            SignalEntity.class,
            PaperTradingSessionEntity.class,
            PaperPositionEntity.class,
            PaperOrderEntity.class,
            PaperOrderFillEntity.class,
            PaperTransactionEntity.class,
            PaperPortfolioSnapshotEntity.class,
            PaperDailyPnlEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalVersionAndForeignKeyMappingsMatchV7Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<SignalEntity> sigType = metamodel.entity(SignalEntity.class);
        assertEquals(Long.class, sigType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, sigType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, sigType.getSingularAttribute("referencePrice").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sigType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sigType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sigType.getAttribute("riskConfiguration").getPersistentAttributeType());

        EntityType<PaperTradingSessionEntity> ptsType = metamodel.entity(PaperTradingSessionEntity.class);
        assertEquals(UUID.class, ptsType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptsType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptsType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptsType.getAttribute("riskConfiguration").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptsType.getAttribute("portfolio").getPersistentAttributeType());

        EntityType<PaperPositionEntity> ppType = metamodel.entity(PaperPositionEntity.class);
        assertEquals(UUID.class, ppType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, ppType.getSingularAttribute("quantity").getJavaType());
        assertEquals(BigDecimal.class, ppType.getSingularAttribute("netPnlCumulative").getJavaType());
        assertTrue(ppType.hasVersionAttribute());

        EntityType<PaperOrderEntity> poType = metamodel.entity(PaperOrderEntity.class);
        assertEquals(UUID.class, poType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, poType.getAttribute("paperTradingSession").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, poType.getAttribute("signal").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, poType.getAttribute("paperPosition").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, poType.getAttribute("instrument").getPersistentAttributeType());
        assertTrue(poType.hasVersionAttribute());

        EntityType<PaperOrderFillEntity> pofType = metamodel.entity(PaperOrderFillEntity.class);
        assertEquals(Short.class, pofType.getSingularAttribute("fillSequence").getJavaType());
        assertEquals(BigDecimal.class, pofType.getSingularAttribute("simulatedSlippageBps").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, pofType.getAttribute("paperOrder").getPersistentAttributeType());

        EntityType<PaperTransactionEntity> ptxType = metamodel.entity(PaperTransactionEntity.class);
        assertEquals(UUID.class, ptxType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptxType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptxType.getAttribute("paperTradingSession").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, ptxType.getAttribute("reversalOfTx").getPersistentAttributeType());
        assertEquals(BigDecimal.class, ptxType.getSingularAttribute("signedAmountSettlement").getJavaType());

        EntityType<PaperPortfolioSnapshotEntity> ppsType = metamodel.entity(PaperPortfolioSnapshotEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ppsType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ppsType.getAttribute("paperTradingSession").getPersistentAttributeType());
        assertEquals(BigDecimal.class, ppsType.getSingularAttribute("virtualEquity").getJavaType());

        EntityType<PaperDailyPnlEntity> pdpType = metamodel.entity(PaperDailyPnlEntity.class);
        assertEquals(LocalDate.class, pdpType.getSingularAttribute("pnlDate").getJavaType());
        assertEquals(BigDecimal.class, pdpType.getSingularAttribute("netPnl").getJavaType());
    }

    @Test
    void allEightV7RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, signalRepository.count());
        assertEquals(0L, paperTradingSessionRepository.count());
        assertEquals(0L, paperPositionRepository.count());
        assertEquals(0L, paperOrderRepository.count());
        assertEquals(0L, paperOrderFillRepository.count());
        assertEquals(0L, paperTransactionRepository.count());
        assertEquals(0L, paperPortfolioSnapshotRepository.count());
        assertEquals(0L, paperDailyPnlRepository.count());

        assertTrue(signalRepository.findByIdempotencyKey("missing-sig").isEmpty());
        assertTrue(paperTradingSessionRepository.findBySessionStatusAndStrategyVersion_Id(PaperSessionStatus.RUNNING, 1L).isEmpty());
        assertTrue(paperPositionRepository.findByStatusAndInstrument_IdAndPortfolio_Id(PositionStatus.OPEN, 1L, 1L).isEmpty());
        assertTrue(paperOrderRepository.findByPaperTradingSession_IdAndStatusOrderByCreatedAtUtcDesc(1L, OrderStatus.CREATED).isEmpty());
        assertTrue(paperOrderFillRepository.findByPaperOrder_IdOrderByFilledAtUtcAsc(1L).isEmpty());
        assertTrue(paperTransactionRepository.findByIdempotencyKey("missing-ptx").isEmpty());
        assertTrue(paperPortfolioSnapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcDesc(1L).isEmpty());
        assertTrue(paperDailyPnlRepository.findByPortfolio_IdOrderByPnlDateDesc(1L).isEmpty());
    }
}
