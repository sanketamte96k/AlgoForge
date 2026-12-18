package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.AssetAllocationEntity;
import com.algoforge.entity.DailyPnlEntity;
import com.algoforge.entity.InstrumentRiskLimitEntity;
import com.algoforge.entity.MonthlyPnlEntity;
import com.algoforge.entity.PortfolioBalanceEntity;
import com.algoforge.entity.PortfolioEntity;
import com.algoforge.entity.PortfolioRiskLimitEntity;
import com.algoforge.entity.PortfolioSnapshotEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RiskConfigurationEntity;
import com.algoforge.entity.RiskProfileEntity;
import com.algoforge.entity.StrategyRiskLimitEntity;
import com.algoforge.enums.AccountScope;
import com.algoforge.enums.TradingMode;
import com.algoforge.repository.AssetAllocationRepository;
import com.algoforge.repository.DailyPnlRepository;
import com.algoforge.repository.InstrumentRiskLimitRepository;
import com.algoforge.repository.MonthlyPnlRepository;
import com.algoforge.repository.PortfolioBalanceRepository;
import com.algoforge.repository.PortfolioRepository;
import com.algoforge.repository.PortfolioRiskLimitRepository;
import com.algoforge.repository.PortfolioSnapshotRepository;
import com.algoforge.repository.PortfolioTransactionRepository;
import com.algoforge.repository.RiskConfigurationRepository;
import com.algoforge.repository.RiskProfileRepository;
import com.algoforge.repository.StrategyRiskLimitRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 12 V6
 * Portfolio Accounts &amp; Risk Configuration entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class PortfolioAccountsAndRiskConfigSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private PortfolioRepository portfolioRepository;
    @Autowired private PortfolioBalanceRepository portfolioBalanceRepository;
    @Autowired private PortfolioTransactionRepository portfolioTransactionRepository;
    @Autowired private PortfolioSnapshotRepository portfolioSnapshotRepository;
    @Autowired private AssetAllocationRepository assetAllocationRepository;
    @Autowired private DailyPnlRepository dailyPnlRepository;
    @Autowired private MonthlyPnlRepository monthlyPnlRepository;
    @Autowired private RiskProfileRepository riskProfileRepository;
    @Autowired private RiskConfigurationRepository riskConfigurationRepository;
    @Autowired private PortfolioRiskLimitRepository portfolioRiskLimitRepository;
    @Autowired private StrategyRiskLimitRepository strategyRiskLimitRepository;
    @Autowired private InstrumentRiskLimitRepository instrumentRiskLimitRepository;

    @Test
    void allTwelveV6EntitiesAreDiscoveredAndValidatedWithV1ThroughV5() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 54);
        assertTrue(discoveredClasses.containsAll(Set.of(
            PortfolioEntity.class,
            PortfolioBalanceEntity.class,
            PortfolioTransactionEntity.class,
            PortfolioSnapshotEntity.class,
            AssetAllocationEntity.class,
            DailyPnlEntity.class,
            MonthlyPnlEntity.class,
            RiskProfileEntity.class,
            RiskConfigurationEntity.class,
            PortfolioRiskLimitEntity.class,
            StrategyRiskLimitEntity.class,
            InstrumentRiskLimitEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalTemporalVersionJsonAndForeignKeyMappingsMatchV6Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<PortfolioEntity> portType = metamodel.entity(PortfolioEntity.class);
        assertEquals(Long.class, portType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, portType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, portType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, portType.getAttribute("exchangeAccount").getPersistentAttributeType());

        EntityType<PortfolioBalanceEntity> pbType = metamodel.entity(PortfolioBalanceEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, pbType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(BigDecimal.class, pbType.getSingularAttribute("cashBalance").getJavaType());
        assertEquals(BigDecimal.class, pbType.getSingularAttribute("totalEquityCurrency").getJavaType());
        assertTrue(pbType.hasVersionAttribute());

        EntityType<PortfolioTransactionEntity> ptranType = metamodel.entity(PortfolioTransactionEntity.class);
        assertEquals(UUID.class, ptranType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ptranType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, ptranType.getAttribute("reversalOfTx").getPersistentAttributeType());
        assertEquals(BigDecimal.class, ptranType.getSingularAttribute("fxRateToReporting").getJavaType());

        EntityType<PortfolioSnapshotEntity> psnapType = metamodel.entity(PortfolioSnapshotEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, psnapType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(String.class, psnapType.getSingularAttribute("fxRatesSnapshotJson").getJavaType());

        EntityType<AssetAllocationEntity> aaType = metamodel.entity(AssetAllocationEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, aaType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, aaType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, aaType.getSingularAttribute("targetWeightPct").getJavaType());

        EntityType<DailyPnlEntity> dpnlType = metamodel.entity(DailyPnlEntity.class);
        assertEquals(LocalDate.class, dpnlType.getSingularAttribute("pnlDate").getJavaType());
        assertEquals(BigDecimal.class, dpnlType.getSingularAttribute("netPnl").getJavaType());

        EntityType<MonthlyPnlEntity> mpnlType = metamodel.entity(MonthlyPnlEntity.class);
        assertEquals(Short.class, mpnlType.getSingularAttribute("pnlYear").getJavaType());
        assertEquals(Byte.class, mpnlType.getSingularAttribute("pnlMonth").getJavaType());
        assertEquals(BigDecimal.class, mpnlType.getSingularAttribute("monthlyNetPnl").getJavaType());

        EntityType<RiskProfileEntity> rpType = metamodel.entity(RiskProfileEntity.class);
        assertEquals(UUID.class, rpType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rpType.getAttribute("user").getPersistentAttributeType());

        EntityType<RiskConfigurationEntity> rcType = metamodel.entity(RiskConfigurationEntity.class);
        assertEquals(UUID.class, rcType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rcType.getAttribute("riskProfile").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rcType.getAttribute("updatedByUser").getPersistentAttributeType());
        assertEquals(LocalTime.class, rcType.getSingularAttribute("dailyCutoffLocalTime").getJavaType());
        assertEquals(BigDecimal.class, rcType.getSingularAttribute("riskPerTradePct").getJavaType());
        assertTrue(rcType.hasVersionAttribute());

        EntityType<PortfolioRiskLimitEntity> prlType = metamodel.entity(PortfolioRiskLimitEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, prlType.getAttribute("riskConfiguration").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, prlType.getAttribute("portfolio").getPersistentAttributeType());
        assertEquals(Short.class, prlType.getSingularAttribute("maxConcurrentPositions").getJavaType());

        EntityType<StrategyRiskLimitEntity> srlType = metamodel.entity(StrategyRiskLimitEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, srlType.getAttribute("riskConfiguration").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, srlType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(BigDecimal.class, srlType.getSingularAttribute("maxStrategyAllocationPct").getJavaType());

        EntityType<InstrumentRiskLimitEntity> irlType = metamodel.entity(InstrumentRiskLimitEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, irlType.getAttribute("riskConfiguration").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, irlType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, irlType.getSingularAttribute("maxAllowedSlippageBps").getJavaType());
    }

    @Test
    void allTwelveV6RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, portfolioRepository.count());
        assertEquals(0L, portfolioBalanceRepository.count());
        assertEquals(0L, portfolioTransactionRepository.count());
        assertEquals(0L, portfolioSnapshotRepository.count());
        assertEquals(0L, assetAllocationRepository.count());
        assertEquals(0L, dailyPnlRepository.count());
        assertEquals(0L, monthlyPnlRepository.count());
        assertEquals(0L, riskProfileRepository.count());
        assertEquals(0L, riskConfigurationRepository.count());
        assertEquals(0L, portfolioRiskLimitRepository.count());
        assertEquals(0L, strategyRiskLimitRepository.count());
        assertEquals(0L, instrumentRiskLimitRepository.count());

        assertTrue(portfolioRepository.findByUser_IdAndAccountScope(1L, AccountScope.PAPER).isEmpty());
        assertTrue(portfolioBalanceRepository.findByPortfolio_Id(1L).isEmpty());
        assertTrue(portfolioTransactionRepository.findByIdempotencyKey("missing-key").isEmpty());
        assertTrue(portfolioSnapshotRepository.findByPortfolio_IdOrderBySnapshotAtUtcDesc(1L).isEmpty());
        assertTrue(assetAllocationRepository.findByPortfolio_Id(1L).isEmpty());
        assertTrue(dailyPnlRepository.findByPortfolio_IdOrderByPnlDateDesc(1L).isEmpty());
        assertTrue(monthlyPnlRepository.findByPortfolio_IdOrderByPnlYearDescPnlMonthDesc(1L).isEmpty());
        assertTrue(riskProfileRepository.findByUser_IdAndTradingMode(1L, TradingMode.PAPER).isEmpty());
        assertTrue(riskConfigurationRepository.findByRiskProfile_IdAndIsActive(1L, Boolean.TRUE).isEmpty());
        assertTrue(portfolioRiskLimitRepository.findByPortfolio_Id(1L).isEmpty());
        assertTrue(strategyRiskLimitRepository.findByStrategyVersion_Id(1L).isEmpty());
        assertTrue(instrumentRiskLimitRepository.findByInstrument_Id(1L).isEmpty());
    }
}
