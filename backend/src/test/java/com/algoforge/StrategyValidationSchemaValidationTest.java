package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.ValidationApprovalEntity;
import com.algoforge.entity.ValidationCheckEntity;
import com.algoforge.entity.ValidationEvidenceEntity;
import com.algoforge.entity.ValidationFailureEntity;
import com.algoforge.entity.ValidationResultEntity;
import com.algoforge.entity.ValidationRunEntity;
import com.algoforge.enums.ApprovalDecision;
import com.algoforge.enums.ValidationOutcome;
import com.algoforge.repository.ValidationApprovalRepository;
import com.algoforge.repository.ValidationCheckRepository;
import com.algoforge.repository.ValidationEvidenceRepository;
import com.algoforge.repository.ValidationFailureRepository;
import com.algoforge.repository.ValidationResultRepository;
import com.algoforge.repository.ValidationRunRepository;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 6 V5
 * Strategy Validation entities against an isolated disposable MySQL instance (V1-V13).
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class StrategyValidationSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private ValidationRunRepository validationRunRepository;
    @Autowired private ValidationCheckRepository validationCheckRepository;
    @Autowired private ValidationResultRepository validationResultRepository;
    @Autowired private ValidationEvidenceRepository validationEvidenceRepository;
    @Autowired private ValidationApprovalRepository validationApprovalRepository;
    @Autowired private ValidationFailureRepository validationFailureRepository;

    @Test
    void allSixV5EntitiesAreDiscoveredAndValidatedWithV1ThroughV4() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 42);
        assertTrue(discoveredClasses.containsAll(Set.of(
            ValidationRunEntity.class,
            ValidationCheckEntity.class,
            ValidationResultEntity.class,
            ValidationEvidenceEntity.class,
            ValidationApprovalEntity.class,
            ValidationFailureEntity.class
        )));
    }

    @Test
    void primaryKeyUuidDecimalJsonAndForeignKeyMappingsMatchV5Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<ValidationRunEntity> runType = metamodel.entity(ValidationRunEntity.class);
        assertEquals(Long.class, runType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, runType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, runType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, runType.getAttribute("backtestRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, runType.getAttribute("initiatedBy").getPersistentAttributeType());

        EntityType<ValidationCheckEntity> checkType = metamodel.entity(ValidationCheckEntity.class);
        assertEquals(Long.class, checkType.getId(Long.class).getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, checkType.getAttribute("validationRun").getPersistentAttributeType());

        EntityType<ValidationResultEntity> resultType = metamodel.entity(ValidationResultEntity.class);
        assertEquals(Long.class, resultType.getId(Long.class).getJavaType());
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, resultType.getAttribute("validationRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, resultType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(BigDecimal.class, resultType.getSingularAttribute("reqMinProfitFactor").getJavaType());
        assertEquals(BigDecimal.class, resultType.getSingularAttribute("reqMaxDrawdownPct").getJavaType());
        assertEquals(BigDecimal.class, resultType.getSingularAttribute("monteCarloP95DdPct").getJavaType());

        EntityType<ValidationEvidenceEntity> evidenceType = metamodel.entity(ValidationEvidenceEntity.class);
        assertEquals(Long.class, evidenceType.getId(Long.class).getJavaType());
        assertEquals(String.class, evidenceType.getSingularAttribute("payloadJson").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, evidenceType.getAttribute("validationRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, evidenceType.getAttribute("validationCheck").getPersistentAttributeType());

        EntityType<ValidationApprovalEntity> approvalType = metamodel.entity(ValidationApprovalEntity.class);
        assertEquals(Long.class, approvalType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, approvalType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, approvalType.getAttribute("validationRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, approvalType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, approvalType.getAttribute("approvedByUser").getPersistentAttributeType());

        EntityType<ValidationFailureEntity> failureType = metamodel.entity(ValidationFailureEntity.class);
        assertEquals(Long.class, failureType.getId(Long.class).getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, failureType.getAttribute("validationRun").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, failureType.getAttribute("validationCheck").getPersistentAttributeType());
    }

    @Test
    void allSixV5RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(0L, validationRunRepository.count());
        assertEquals(0L, validationCheckRepository.count());
        assertEquals(0L, validationResultRepository.count());
        assertEquals(0L, validationEvidenceRepository.count());
        assertEquals(0L, validationApprovalRepository.count());
        assertEquals(0L, validationFailureRepository.count());

        assertTrue(validationRunRepository.findByExternalUuid(UUID.randomUUID()).isEmpty());
        assertTrue(validationRunRepository.findByStrategyVersion_IdAndOverallOutcomeOrderByCreatedAtUtcDesc(1L, ValidationOutcome.INCOMPLETE).isEmpty());
        assertTrue(validationCheckRepository.findByValidationRun_IdAndCheckOutcome(1L, ValidationOutcome.PASS).isEmpty());
        assertTrue(validationResultRepository.findByValidationRun_Id(1L).isEmpty());
        assertTrue(validationEvidenceRepository.findByValidationRun_Id(1L).isEmpty());
        assertTrue(validationApprovalRepository.findByStrategyVersion_IdAndApprovalDecisionOrderByDecidedAtUtcDesc(1L, ApprovalDecision.APPROVED).isEmpty());
        assertTrue(validationFailureRepository.findByValidationRun_Id(1L).isEmpty());
    }
}
