package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.BacktestConfigurationEntity;
import com.algoforge.entity.BacktestEquitySnapshotEntity;
import com.algoforge.entity.BacktestMetricsEntity;
import com.algoforge.entity.BacktestRunEntity;
import com.algoforge.entity.BacktestTradeEntity;
import com.algoforge.entity.HistoricalCandleEntity;
import com.algoforge.entity.HistoricalDataJobEntity;
import com.algoforge.entity.OutOfSampleResultEntity;
import com.algoforge.entity.ResearchExperimentEntity;
import com.algoforge.entity.WalkForwardRunEntity;
import com.algoforge.enums.AsyncJobStatus;
import com.algoforge.enums.BacktestStatus;
import com.algoforge.enums.HistoricalDataJobStatus;
import com.algoforge.enums.StrategyTimeframe;
import com.algoforge.repository.BacktestConfigurationRepository;
import com.algoforge.repository.BacktestEquitySnapshotRepository;
import com.algoforge.repository.BacktestMetricsRepository;
import com.algoforge.repository.BacktestRunRepository;
import com.algoforge.repository.BacktestTradeRepository;
import com.algoforge.repository.HistoricalCandleRepository;
import com.algoforge.repository.HistoricalDataJobRepository;
import com.algoforge.repository.OutOfSampleResultRepository;
import com.algoforge.repository.ResearchExperimentRepository;
import com.algoforge.repository.WalkForwardRunRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.math.BigDecimal;
import java.time.Instant;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 10 V4
 * Research &amp; Backtesting entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class ResearchBacktestingSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private ResearchExperimentRepository researchExperimentRepository;
    @Autowired private HistoricalDataJobRepository historicalDataJobRepository;
    @Autowired private HistoricalCandleRepository historicalCandleRepository;
    @Autowired private BacktestRunRepository backtestRunRepository;
    @Autowired private BacktestConfigurationRepository backtestConfigurationRepository;
    @Autowired private BacktestMetricsRepository backtestMetricsRepository;
    @Autowired private BacktestTradeRepository backtestTradeRepository;
    @Autowired private BacktestEquitySnapshotRepository backtestEquitySnapshotRepository;
    @Autowired private WalkForwardRunRepository walkForwardRunRepository;
    @Autowired private OutOfSampleResultRepository outOfSampleResultRepository;

    @Test
    void allTenV4EntitiesAreDiscoveredAndValidatedWithV1ThroughV3() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 36);
        assertTrue(discoveredClasses.containsAll(Set.of(
            ResearchExperimentEntity.class,
            HistoricalDataJobEntity.class,
            HistoricalCandleEntity.class,
            BacktestRunEntity.class,
            BacktestConfigurationEntity.class,
            BacktestMetricsEntity.class,
            BacktestTradeEntity.class,
            BacktestEquitySnapshotEntity.class,
            WalkForwardRunEntity.class,
            OutOfSampleResultEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalJsonAndForeignKeyMappingsMatchV4Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<ResearchExperimentEntity> reType = metamodel.entity(ResearchExperimentEntity.class);
        assertEquals(Long.class, reType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, reType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(String.class, reType.getSingularAttribute("featureConfigJson").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("marketDataSource").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, reType.getAttribute("strategyVersion").getPersistentAttributeType());

        EntityType<HistoricalDataJobEntity> hdjType = metamodel.entity(HistoricalDataJobEntity.class);
        assertEquals(UUID.class, hdjType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, hdjType.getAttribute("exchange").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, hdjType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, hdjType.getAttribute("marketDataSource").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, hdjType.getAttribute("triggeredBy").getPersistentAttributeType());

        EntityType<HistoricalCandleEntity> hcType = metamodel.entity(HistoricalCandleEntity.class);
        assertEquals(BigDecimal.class, hcType.getSingularAttribute("openPrice").getJavaType());
        assertEquals(BigDecimal.class, hcType.getSingularAttribute("volume").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, hcType.getAttribute("historicalDataJob").getPersistentAttributeType());

        EntityType<BacktestRunEntity> btType = metamodel.entity(BacktestRunEntity.class);
        assertEquals(UUID.class, btType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, btType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, btType.getAttribute("requestedBy").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, btType.getAttribute("marketDataSource").getPersistentAttributeType());

        EntityType<BacktestConfigurationEntity> btcType = metamodel.entity(BacktestConfigurationEntity.class);
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, btcType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, btcType.getAttribute("exchangeContractSpec").getPersistentAttributeType());
        assertEquals(BigDecimal.class, btcType.getSingularAttribute("simulatedStartingEquity").getJavaType());

        EntityType<BacktestMetricsEntity> btmType = metamodel.entity(BacktestMetricsEntity.class);
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, btmType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(BigDecimal.class, btmType.getSingularAttribute("netPnl").getJavaType());
        assertEquals(BigDecimal.class, btmType.getSingularAttribute("profitFactor").getJavaType());

        EntityType<BacktestTradeEntity> bttType = metamodel.entity(BacktestTradeEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, bttType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, bttType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, bttType.getSingularAttribute("quantity").getJavaType());

        EntityType<BacktestEquitySnapshotEntity> bteType = metamodel.entity(BacktestEquitySnapshotEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, bteType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(BigDecimal.class, bteType.getSingularAttribute("equity").getJavaType());

        EntityType<WalkForwardRunEntity> wfType = metamodel.entity(WalkForwardRunEntity.class);
        assertEquals(UUID.class, wfType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, wfType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, wfType.getAttribute("requestedBy").getPersistentAttributeType());

        EntityType<OutOfSampleResultEntity> oosType = metamodel.entity(OutOfSampleResultEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, oosType.getAttribute("walkForwardRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, oosType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(BigDecimal.class, oosType.getSingularAttribute("oosNetPnl").getJavaType());
    }

    @Test
    void allTenV4RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, researchExperimentRepository.count());
        assertEquals(0L, historicalDataJobRepository.count());
        assertEquals(0L, historicalCandleRepository.count());
        assertEquals(0L, backtestRunRepository.count());
        assertEquals(0L, backtestConfigurationRepository.count());
        assertEquals(0L, backtestMetricsRepository.count());
        assertEquals(0L, backtestTradeRepository.count());
        assertEquals(0L, backtestEquitySnapshotRepository.count());
        assertEquals(0L, walkForwardRunRepository.count());
        assertEquals(0L, outOfSampleResultRepository.count());

        assertTrue(researchExperimentRepository.findByUser_IdOrderByCreatedAtUtcDesc(1L).isEmpty());
        assertTrue(historicalDataJobRepository.findByJobStatus(HistoricalDataJobStatus.QUEUED).isEmpty());
        assertTrue(historicalCandleRepository.findByInstrument_IdAndTimeframeOrderByOpenTimeUtcDesc(1L, StrategyTimeframe.H1).isEmpty());
        assertTrue(backtestRunRepository.findByStrategyVersion_IdAndStatusOrderByCreatedAtUtcDesc(1L, BacktestStatus.QUEUED).isEmpty());
        assertTrue(backtestConfigurationRepository.findByBacktestRun_Id(1L).isEmpty());
        assertTrue(backtestMetricsRepository.findByBacktestRun_Id(1L).isEmpty());
        assertTrue(backtestTradeRepository.findByBacktestRun_IdOrderByEntryTimeUtcAsc(1L).isEmpty());
        assertTrue(backtestEquitySnapshotRepository.findByBacktestRun_IdOrderBySnapshotTimeUtcAsc(1L).isEmpty());
        assertTrue(walkForwardRunRepository.findByStrategyVersion_IdOrderByCreatedAtUtcDesc(1L).isEmpty());
        assertTrue(outOfSampleResultRepository.findByWalkForwardRun_IdAndPassedFold(1L, Boolean.TRUE).isEmpty());
    }
}
