package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.EmergencyStopEventEntity;
import com.algoforge.entity.ExposureSnapshotEntity;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.FundingRecordEntity;
import com.algoforge.entity.LeverageHistoryEntity;
import com.algoforge.entity.MarginSnapshotEntity;
import com.algoforge.entity.RealizedPnlRecordEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.RiskViolationEntity;
import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import com.algoforge.enums.EmergencyStopScope;
import com.algoforge.enums.RiskEventSeverity;
import com.algoforge.repository.EmergencyStopEventRepository;
import com.algoforge.repository.ExposureSnapshotRepository;
import com.algoforge.repository.FeeRecordRepository;
import com.algoforge.repository.FundingRecordRepository;
import com.algoforge.repository.LeverageHistoryRepository;
import com.algoforge.repository.MarginSnapshotRepository;
import com.algoforge.repository.RealizedPnlRecordRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.RiskViolationRepository;
import com.algoforge.repository.UnrealizedPnlSnapshotRepository;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 10 V9
 * P&amp;L, Fees, Funding &amp; Risk Events entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class PnlFeeFundingAndRiskEventsSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private RealizedPnlRecordRepository realizedPnlRecordRepository;
    @Autowired private UnrealizedPnlSnapshotRepository unrealizedPnlSnapshotRepository;
    @Autowired private FeeRecordRepository feeRecordRepository;
    @Autowired private FundingRecordRepository fundingRecordRepository;
    @Autowired private RiskEventRepository riskEventRepository;
    @Autowired private RiskViolationRepository riskViolationRepository;
    @Autowired private EmergencyStopEventRepository emergencyStopEventRepository;
    @Autowired private MarginSnapshotRepository marginSnapshotRepository;
    @Autowired private ExposureSnapshotRepository exposureSnapshotRepository;
    @Autowired private LeverageHistoryRepository leverageHistoryRepository;

    @Test
    void allTenV9EntitiesAreDiscoveredAndValidatedWithV1ThroughV8() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 82);
        Set<Class<?>> v9Classes = Set.of(
            RealizedPnlRecordEntity.class,
            UnrealizedPnlSnapshotEntity.class,
            FeeRecordEntity.class,
            FundingRecordEntity.class,
            RiskEventEntity.class,
            RiskViolationEntity.class,
            EmergencyStopEventEntity.class,
            MarginSnapshotEntity.class,
            ExposureSnapshotEntity.class,
            LeverageHistoryEntity.class
        );
        assertTrue(discoveredClasses.containsAll(v9Classes));

        for (Class<?> entityClass : v9Classes) {
            EntityType<?> entityType = entityManagerFactory.getMetamodel().entity(entityClass);
            for (Attribute<?, ?> attribute : entityType.getAttributes()) {
                Class<?> javaType = attribute.getJavaType();
                assertFalse(
                    javaType == float.class || javaType == Float.class
                        || javaType == double.class || javaType == Double.class,
                    "Unexpected floating-point type in " + entityClass.getSimpleName() + "." + attribute.getName()
                );
            }
        }
    }

    @Test
    void primaryKeyUuidDecimalAndForeignKeyMappingsMatchV9Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<RealizedPnlRecordEntity> rprType = metamodel.entity(RealizedPnlRecordEntity.class);
        assertEquals(Long.class, rprType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, rprType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, rprType.getSingularAttribute("closedQty").getJavaType());
        assertEquals(BigDecimal.class, rprType.getSingularAttribute("netRealizedPnlLifetime").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rprType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rprType.getAttribute("position").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rprType.getAttribute("paperPosition").getPersistentAttributeType());

        EntityType<UnrealizedPnlSnapshotEntity> upsType = metamodel.entity(UnrealizedPnlSnapshotEntity.class);
        assertEquals(BigDecimal.class, upsType.getSingularAttribute("markPrice").getJavaType());
        assertEquals(BigDecimal.class, upsType.getSingularAttribute("unrealizedGrossPnl").getJavaType());

        EntityType<FeeRecordEntity> feeType = metamodel.entity(FeeRecordEntity.class);
        assertEquals(UUID.class, feeType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, feeType.getSingularAttribute("feeAmount").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, feeType.getAttribute("orderFill").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, feeType.getAttribute("paperOrderFill").getPersistentAttributeType());

        EntityType<FundingRecordEntity> fundType = metamodel.entity(FundingRecordEntity.class);
        assertEquals(UUID.class, fundType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(BigDecimal.class, fundType.getSingularAttribute("appliedRate").getJavaType());
        assertEquals(BigDecimal.class, fundType.getSingularAttribute("signedFundingAmount").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, fundType.getAttribute("fundingRateRecord").getPersistentAttributeType());

        EntityType<RiskEventEntity> reType = metamodel.entity(RiskEventEntity.class);
        assertEquals(UUID.class, reType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("riskConfiguration").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("acknowledgedByUser").getPersistentAttributeType());

        EntityType<RiskViolationEntity> rvType = metamodel.entity(RiskViolationEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rvType.getAttribute("riskEvent").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rvType.getAttribute("strategyVersion").getPersistentAttributeType());

        EntityType<EmergencyStopEventEntity> eseType = metamodel.entity(EmergencyStopEventEntity.class);
        assertEquals(UUID.class, eseType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eseType.getAttribute("triggeredByUser").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eseType.getAttribute("resetByUser").getPersistentAttributeType());

        EntityType<MarginSnapshotEntity> msType = metamodel.entity(MarginSnapshotEntity.class);
        assertEquals(BigDecimal.class, msType.getSingularAttribute("marginUtilizationPct").getJavaType());

        EntityType<ExposureSnapshotEntity> esType = metamodel.entity(ExposureSnapshotEntity.class);
        assertEquals(BigDecimal.class, esType.getSingularAttribute("correlationAdjustedExposurePct").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, esType.getAttribute("instrument").getPersistentAttributeType());

        EntityType<LeverageHistoryEntity> lhType = metamodel.entity(LeverageHistoryEntity.class);
        assertEquals(BigDecimal.class, lhType.getSingularAttribute("appliedLeverage").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, lhType.getAttribute("position").getPersistentAttributeType());
    }

    @Test
    void allTenV9RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, realizedPnlRecordRepository.count());
        assertEquals(0L, unrealizedPnlSnapshotRepository.count());
        assertEquals(0L, feeRecordRepository.count());
        assertEquals(0L, fundingRecordRepository.count());
        assertEquals(0L, riskEventRepository.count());
        assertEquals(0L, riskViolationRepository.count());
        assertEquals(0L, emergencyStopEventRepository.count());
        assertEquals(0L, marginSnapshotRepository.count());
        assertEquals(0L, exposureSnapshotRepository.count());
        assertEquals(0L, leverageHistoryRepository.count());

        assertTrue(realizedPnlRecordRepository.findByIdempotencyKey("missing-rpr").isEmpty());
        assertTrue(unrealizedPnlSnapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcDesc(1L).isEmpty());
        assertTrue(feeRecordRepository.findByIdempotencyKey("missing-fee").isEmpty());
        assertTrue(fundingRecordRepository.findByIdempotencyKey("missing-fund").isEmpty());
        assertTrue(riskEventRepository.findBySeverityAndResolvedAtUtcIsNullOrderByOccurredAtUtcDesc(RiskEventSeverity.CRITICAL).isEmpty());
        assertTrue(riskViolationRepository.findByRiskEvent_Id(1L).isEmpty());
        assertTrue(emergencyStopEventRepository.findByIsActiveAndScopeOrderByTriggeredAtUtcDesc(Boolean.TRUE, EmergencyStopScope.GLOBAL).isEmpty());
        assertTrue(marginSnapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcDesc(1L).isEmpty());
        assertTrue(exposureSnapshotRepository.findByPortfolio_IdOrderByCapturedAtUtcDesc(1L).isEmpty());
        assertTrue(leverageHistoryRepository.findByPortfolio_IdOrderByRecordedAtUtcDesc(1L).isEmpty());
    }
}
