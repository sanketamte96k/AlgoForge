package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.StrategyDeploymentRecordEntity;
import com.algoforge.entity.StrategyEntity;
import com.algoforge.entity.StrategyIndicatorEntity;
import com.algoforge.entity.StrategyInstrumentEntity;
import com.algoforge.entity.StrategyLifecycleEventEntity;
import com.algoforge.entity.StrategyParameterEntity;
import com.algoforge.entity.StrategyTimeframeEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.AccountStatus;
import com.algoforge.enums.DeploymentStatus;
import com.algoforge.enums.DeploymentTargetMode;
import com.algoforge.enums.StrategyLifecycleState;
import com.algoforge.enums.StrategyParamType;
import com.algoforge.repository.StrategyDeploymentRecordRepository;
import com.algoforge.repository.StrategyIndicatorRepository;
import com.algoforge.repository.StrategyInstrumentRepository;
import com.algoforge.repository.StrategyLifecycleEventRepository;
import com.algoforge.repository.StrategyParameterRepository;
import com.algoforge.repository.StrategyRepository;
import com.algoforge.repository.StrategyTimeframeRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.PersistenceException;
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
import org.springframework.transaction.annotation.Transactional;

/**
 * Runs live Hibernate schema validation (ddl-auto=validate) for V3 Strategy Management
 * entities alongside V1 and V2, plus transactional-rollback verification of V11 triggers.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class StrategyManagementSchemaValidationTest {

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private EntityManager entityManager;
    @Autowired private Environment environment;

    @Autowired private UserRepository userRepository;
    @Autowired private StrategyRepository strategyRepository;
    @Autowired private StrategyVersionRepository strategyVersionRepository;
    @Autowired private StrategyParameterRepository strategyParameterRepository;
    @Autowired private StrategyInstrumentRepository strategyInstrumentRepository;
    @Autowired private StrategyTimeframeRepository strategyTimeframeRepository;
    @Autowired private StrategyIndicatorRepository strategyIndicatorRepository;
    @Autowired private StrategyLifecycleEventRepository strategyLifecycleEventRepository;
    @Autowired private StrategyDeploymentRecordRepository strategyDeploymentRecordRepository;

    @Test
    void allEightV3EntitiesAreDiscoveredAndValidatedWithV1AndV2() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 26);
        assertTrue(discoveredClasses.containsAll(Set.of(
            StrategyEntity.class,
            StrategyVersionEntity.class,
            StrategyParameterEntity.class,
            StrategyInstrumentEntity.class,
            StrategyTimeframeEntity.class,
            StrategyIndicatorEntity.class,
            StrategyLifecycleEventEntity.class,
            StrategyDeploymentRecordEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalAndForeignKeyMappingsMatchV3Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<StrategyEntity> strategyType = metamodel.entity(StrategyEntity.class);
        assertEquals(Long.class, strategyType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, strategyType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, strategyType.getAttribute("ownerUser").getPersistentAttributeType());

        EntityType<StrategyVersionEntity> versionType = metamodel.entity(StrategyVersionEntity.class);
        assertEquals(Long.class, versionType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, versionType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, versionType.getAttribute("strategy").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, versionType.getAttribute("parentVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, versionType.getAttribute("createdBy").getPersistentAttributeType());

        EntityType<StrategyParameterEntity> paramType = metamodel.entity(StrategyParameterEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, paramType.getAttribute("strategyVersion").getPersistentAttributeType());

        EntityType<StrategyInstrumentEntity> instType = metamodel.entity(StrategyInstrumentEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, instType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, instType.getAttribute("instrument").getPersistentAttributeType());
        assertEquals(BigDecimal.class, instType.getSingularAttribute("maxStrategyLeverage").getJavaType());

        EntityType<StrategyTimeframeEntity> tfType = metamodel.entity(StrategyTimeframeEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, tfType.getAttribute("strategyVersion").getPersistentAttributeType());

        EntityType<StrategyIndicatorEntity> indType = metamodel.entity(StrategyIndicatorEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, indType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, indType.getAttribute("strategyTimeframe").getPersistentAttributeType());

        EntityType<StrategyLifecycleEventEntity> eventType = metamodel.entity(StrategyLifecycleEventEntity.class);
        assertEquals(UUID.class, eventType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eventType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eventType.getAttribute("actorUser").getPersistentAttributeType());

        EntityType<StrategyDeploymentRecordEntity> deployType = metamodel.entity(StrategyDeploymentRecordEntity.class);
        assertEquals(UUID.class, deployType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, deployType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, deployType.getAttribute("requestedBy").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, deployType.getAttribute("approvedBy").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, deployType.getAttribute("exchangeAccount").getPersistentAttributeType());
    }

    @Test
    void allEightV3RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, strategyRepository.count());
        assertEquals(0L, strategyVersionRepository.count());
        assertEquals(0L, strategyParameterRepository.count());
        assertEquals(0L, strategyInstrumentRepository.count());
        assertEquals(0L, strategyTimeframeRepository.count());
        assertEquals(0L, strategyIndicatorRepository.count());
        assertEquals(0L, strategyLifecycleEventRepository.count());
        assertEquals(0L, strategyDeploymentRecordRepository.count());

        assertTrue(strategyRepository.findByOwnerUser_IdAndSlug(1L, "missing").isEmpty());
        assertTrue(strategyVersionRepository.findByLifecycleStateAndStrategy_Id(StrategyLifecycleState.DEVELOPMENT, 1L).isEmpty());
        assertTrue(strategyParameterRepository.findByStrategyVersion_Id(1L).isEmpty());
        assertTrue(strategyInstrumentRepository.findByStrategyVersion_IdAndInstrument_Id(1L, 1L).isEmpty());
        assertTrue(strategyTimeframeRepository.findByStrategyVersion_Id(1L).isEmpty());
        assertTrue(strategyIndicatorRepository.findByStrategyTimeframe_Id(1L).isEmpty());
        assertTrue(strategyLifecycleEventRepository.findByStrategyVersion_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(strategyDeploymentRecordRepository.findByTargetModeAndDeploymentStatusAndStrategyVersion_Id(
            DeploymentTargetMode.PAPER, DeploymentStatus.REQUESTED, 1L
        ).isEmpty());
    }

    @Test
    @Transactional
    void databaseImmutabilityTriggersEnforceLockedVersionAndAllowLifecycleTransition() {
        UserEntity user = new UserEntity();
        user.setEmail("strat-test@algoforge.local");
        user.setUsername("strat_test_user");
        user.setPasswordHash("$argon2id$test");
        user.setDisplayName("Strategy Tester");
        user.setAccountStatus(AccountStatus.ACTIVE);
        user = userRepository.saveAndFlush(user);

        StrategyEntity strategy = new StrategyEntity();
        strategy.setOwnerUser(user);
        strategy.setSlug("test-ema-v3");
        strategy.setName("Test EMA V3");
        strategy = strategyRepository.saveAndFlush(strategy);

        StrategyVersionEntity version = new StrategyVersionEntity();
        version.setStrategy(strategy);
        version.setCreatedBy(user);
        version.setVersionSemver("1.0.0");
        version.setVersionNumber(1);
        version.setSpecSha256("a".repeat(64));
        version.setDslSpecJson("{\"entry\":\"ema_cross\"}");
        version.setLifecycleState(StrategyLifecycleState.DEVELOPMENT);
        version.setIsImmutable(false);
        version = strategyVersionRepository.saveAndFlush(version);

        StrategyParameterEntity param = new StrategyParameterEntity();
        param.setStrategyVersion(version);
        param.setParamKey("fastEma");
        param.setParamLabel("Fast EMA");
        param.setParamType(StrategyParamType.INT);
        param.setParamValue("12");
        param = strategyParameterRepository.saveAndFlush(param);

        // Lock version as immutable when entering BACKTESTING
        version.setLifecycleState(StrategyLifecycleState.BACKTESTING);
        version.setIsImmutable(true);
        version.setLockedAtUtc(Instant.now());
        version = strategyVersionRepository.saveAndFlush(version);

        // Advancing lifecycleState on an immutable version remains permitted by trigger
        version.setLifecycleState(StrategyLifecycleState.VALIDATION);
        version = strategyVersionRepository.saveAndFlush(version);
        assertEquals(StrategyLifecycleState.VALIDATION, version.getLifecycleState());

        // Attempting to mutate dsl_spec_json on immutable version is blocked by V11 trigger
        Long versionId = version.getId();
        Long paramId = param.getId();
        assertThrows(PersistenceException.class, () ->
            entityManager.createNativeQuery("UPDATE strategy_versions SET spec_sha256 = :sha WHERE id = :id")
                .setParameter("sha", "b".repeat(64))
                .setParameter("id", versionId)
                .executeUpdate()
        );

        // Attempting to mutate child strategy_parameters after lock is blocked by V11 trigger
        assertThrows(PersistenceException.class, () ->
            entityManager.createNativeQuery("UPDATE strategy_parameters SET param_value = '21' WHERE id = :id")
                .setParameter("id", paramId)
                .executeUpdate()
        );
    }
}
