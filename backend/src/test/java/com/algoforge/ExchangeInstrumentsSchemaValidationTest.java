package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.EncryptedApiCredentialEntity;
import com.algoforge.entity.ExchangeAccountEntity;
import com.algoforge.entity.ExchangeContractSpecEntity;
import com.algoforge.entity.ExchangeEntity;
import com.algoforge.entity.FundingRateRecordEntity;
import com.algoforge.entity.InstrumentEntity;
import com.algoforge.entity.InstrumentMetadataEntity;
import com.algoforge.entity.MarketDataSourceEntity;
import com.algoforge.entity.TradingFeeScheduleEntity;
import com.algoforge.enums.ExchangeConnectionStatus;
import com.algoforge.repository.EncryptedApiCredentialRepository;
import com.algoforge.repository.ExchangeAccountRepository;
import com.algoforge.repository.ExchangeContractSpecRepository;
import com.algoforge.repository.ExchangeRepository;
import com.algoforge.repository.FundingRateRecordRepository;
import com.algoforge.repository.InstrumentMetadataRepository;
import com.algoforge.repository.InstrumentRepository;
import com.algoforge.repository.MarketDataSourceRepository;
import com.algoforge.repository.TradingFeeScheduleRepository;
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

/**
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all V2
 * Exchange & Instruments entities alongside existing V1 entities against algoforge_dev.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class ExchangeInstrumentsSchemaValidationTest {

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private ExchangeRepository exchangeRepository;
    @Autowired private InstrumentRepository instrumentRepository;
    @Autowired private MarketDataSourceRepository marketDataSourceRepository;
    @Autowired private ExchangeContractSpecRepository exchangeContractSpecRepository;
    @Autowired private InstrumentMetadataRepository instrumentMetadataRepository;
    @Autowired private TradingFeeScheduleRepository tradingFeeScheduleRepository;
    @Autowired private FundingRateRecordRepository fundingRateRecordRepository;
    @Autowired private ExchangeAccountRepository exchangeAccountRepository;
    @Autowired private EncryptedApiCredentialRepository encryptedApiCredentialRepository;

    @Test
    void allNineV2EntitiesAreDiscoveredAndValidatedWithV1Entities() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));
        assertEquals("false", environment.getProperty("algoforge.exchange.delta-india.enabled"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 18);
        assertTrue(discoveredClasses.containsAll(Set.of(
            ExchangeEntity.class,
            InstrumentEntity.class,
            MarketDataSourceEntity.class,
            ExchangeContractSpecEntity.class,
            InstrumentMetadataEntity.class,
            TradingFeeScheduleEntity.class,
            FundingRateRecordEntity.class,
            ExchangeAccountEntity.class,
            EncryptedApiCredentialEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalAndForeignKeyMappingsMatchV2Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<ExchangeEntity> exchangeType = metamodel.entity(ExchangeEntity.class);
        assertEquals(Long.class, exchangeType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, exchangeType.getSingularAttribute("externalUuid").getJavaType());

        EntityType<InstrumentEntity> instType = metamodel.entity(InstrumentEntity.class);
        assertEquals(Long.class, instType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, instType.getSingularAttribute("externalUuid").getJavaType());

        EntityType<ExchangeContractSpecEntity> specType = metamodel.entity(ExchangeContractSpecEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, specType.getAttribute("exchange").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, specType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("contractMultiplier").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("tickSize").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("lotSize").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("minOrderQty").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("initialMarginRate").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("maintenanceMarginRate").getJavaType());
        assertEquals(BigDecimal.class, specType.getSingularAttribute("maxExchangeLeverage").getJavaType());

        EntityType<InstrumentMetadataEntity> metaType = metamodel.entity(InstrumentMetadataEntity.class);
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, metaType.getAttribute("instrument").getPersistentAttributeType());

        EntityType<TradingFeeScheduleEntity> feeType = metamodel.entity(TradingFeeScheduleEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, feeType.getAttribute("exchange").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, feeType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, feeType.getSingularAttribute("makerFeeBps").getJavaType());
        assertEquals(BigDecimal.class, feeType.getSingularAttribute("takerFeeBps").getJavaType());

        EntityType<FundingRateRecordEntity> fundingType = metamodel.entity(FundingRateRecordEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, fundingType.getAttribute("exchange").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, fundingType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, fundingType.getAttribute("marketDataSource").getPersistentAttributeType());
        assertEquals(BigDecimal.class, fundingType.getSingularAttribute("fundingRate").getJavaType());
        assertEquals(BigDecimal.class, fundingType.getSingularAttribute("markPrice").getJavaType());

        EntityType<ExchangeAccountEntity> acctType = metamodel.entity(ExchangeAccountEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, acctType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, acctType.getAttribute("exchange").getPersistentAttributeType());

        EntityType<EncryptedApiCredentialEntity> credType = metamodel.entity(EncryptedApiCredentialEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, credType.getAttribute("exchangeAccount").getPersistentAttributeType());
    }

    @Test
    void allNineV2RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, exchangeRepository.count());
        assertEquals(0L, instrumentRepository.count());
        assertEquals(0L, marketDataSourceRepository.count());
        assertEquals(0L, exchangeContractSpecRepository.count());
        assertEquals(0L, instrumentMetadataRepository.count());
        assertEquals(0L, tradingFeeScheduleRepository.count());
        assertEquals(0L, fundingRateRecordRepository.count());
        assertEquals(0L, exchangeAccountRepository.count());
        assertEquals(0L, encryptedApiCredentialRepository.count());

        assertTrue(exchangeRepository.findByExchangeCode("DELTA_INDIA").isEmpty());
        assertTrue(instrumentRepository.findByIsSupportedTrueOrderBySymbolAsc().isEmpty());
        assertTrue(marketDataSourceRepository.findByIsActiveTrueOrderByPriorityAsc().isEmpty());
        assertTrue(exchangeContractSpecRepository.findByExchange_IdAndInstrument_IdAndEffectiveToUtcIsNull(1L, 1L).isEmpty());
        assertTrue(instrumentMetadataRepository.findByInstrument_Id(1L).isEmpty());
        assertTrue(tradingFeeScheduleRepository.findByExchange_IdAndInstrument_IdIsNullAndEffectiveToUtcIsNull(1L).isEmpty());
        assertTrue(fundingRateRecordRepository.findByExchange_IdAndInstrument_IdAndFundingTimestampUtc(1L, 1L, Instant.EPOCH).isEmpty());
        assertTrue(exchangeAccountRepository.findByUser_IdAndConnectionStatus(1L, ExchangeConnectionStatus.DISCONNECTED).isEmpty());
        assertTrue(encryptedApiCredentialRepository.findByExchangeAccount_IdAndIsActiveTrue(1L).isEmpty());
    }
}
