package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.AuditLogEntity;
import com.algoforge.entity.ConfigurationChangeLogEntity;
import com.algoforge.entity.ExchangeConnectionEventEntity;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.NotificationPreferenceEntity;
import com.algoforge.entity.NotificationTemplateEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.SecurityEventEntity;
import com.algoforge.entity.ServiceHealthEventEntity;
import com.algoforge.entity.StrategyDeploymentAuditEntity;
import com.algoforge.entity.SystemEventEntity;
import com.algoforge.enums.ConfigChangeDomain;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.repository.AuditLogRepository;
import com.algoforge.repository.ConfigurationChangeLogRepository;
import com.algoforge.repository.ExchangeConnectionEventRepository;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationPreferenceRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.NotificationTemplateRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.SecurityEventRepository;
import com.algoforge.repository.ServiceHealthEventRepository;
import com.algoforge.repository.StrategyDeploymentAuditRepository;
import com.algoforge.repository.SystemEventRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) for all 12 V10
 * Notifications, Audit &amp; Outbox entities (including V13 NotificationEntity extensions)
 * against an isolated disposable MySQL instance (V1-V13), leaving algoforge_dev untouched.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class NotificationsAuditAndOutboxSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private NotificationTemplateRepository notificationTemplateRepository;
    @Autowired private NotificationRepository notificationRepository;
    @Autowired private NotificationPreferenceRepository notificationPreferenceRepository;
    @Autowired private NotificationDeliveryAttemptRepository notificationDeliveryAttemptRepository;
    @Autowired private AuditLogRepository auditLogRepository;
    @Autowired private SecurityEventRepository securityEventRepository;
    @Autowired private SystemEventRepository systemEventRepository;
    @Autowired private ServiceHealthEventRepository serviceHealthEventRepository;
    @Autowired private ConfigurationChangeLogRepository configurationChangeLogRepository;
    @Autowired private StrategyDeploymentAuditRepository strategyDeploymentAuditRepository;
    @Autowired private ExchangeConnectionEventRepository exchangeConnectionEventRepository;
    @Autowired private OutboxEventRepository outboxEventRepository;

    @Test
    void allNinetyFourEntitiesFromV1ThroughV10AreDiscoveredAndValidated() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 94);
        Set<Class<?>> v10Classes = Set.of(
            NotificationTemplateEntity.class,
            NotificationEntity.class,
            NotificationPreferenceEntity.class,
            NotificationDeliveryAttemptEntity.class,
            AuditLogEntity.class,
            SecurityEventEntity.class,
            SystemEventEntity.class,
            ServiceHealthEventEntity.class,
            ConfigurationChangeLogEntity.class,
            StrategyDeploymentAuditEntity.class,
            ExchangeConnectionEventEntity.class,
            OutboxEventEntity.class
        );
        assertTrue(discoveredClasses.containsAll(v10Classes));

        for (Class<?> entityClass : v10Classes) {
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
    void primaryKeyUuidJsonAndForeignKeyMappingsMatchV10Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<NotificationTemplateEntity> tplType = metamodel.entity(NotificationTemplateEntity.class);
        assertEquals(Long.class, tplType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, tplType.getSingularAttribute("externalUuid").getJavaType());

        EntityType<NotificationEntity> notifType = metamodel.entity(NotificationEntity.class);
        assertEquals(UUID.class, notifType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(String.class, notifType.getSingularAttribute("message").getJavaType());
        assertEquals(String.class, notifType.getSingularAttribute("metadataJson").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("notificationTemplate").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("order").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("paperTradingSession").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("paperOrder").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, notifType.getAttribute("riskEvent").getPersistentAttributeType());
        assertEquals(String.class, notifType.getSingularAttribute("idempotencyKey").getJavaType());

        EntityType<NotificationPreferenceEntity> prefType = metamodel.entity(NotificationPreferenceEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, prefType.getAttribute("user").getPersistentAttributeType());

        EntityType<NotificationDeliveryAttemptEntity> ndaType = metamodel.entity(NotificationDeliveryAttemptEntity.class);
        assertEquals(Byte.class, ndaType.getSingularAttribute("attemptNumber").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ndaType.getAttribute("notification").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, ndaType.getAttribute("userSession").getPersistentAttributeType());

        EntityType<AuditLogEntity> alType = metamodel.entity(AuditLogEntity.class);
        assertEquals(UUID.class, alType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(String.class, alType.getSingularAttribute("beforeStateJson").getJavaType());
        assertEquals(String.class, alType.getSingularAttribute("afterStateJson").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, alType.getAttribute("actorUser").getPersistentAttributeType());

        EntityType<SecurityEventEntity> seType = metamodel.entity(SecurityEventEntity.class);
        assertEquals(UUID.class, seType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, seType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, seType.getAttribute("userSession").getPersistentAttributeType());

        EntityType<SystemEventEntity> sysType = metamodel.entity(SystemEventEntity.class);
        assertEquals(String.class, sysType.getSingularAttribute("payloadJson").getJavaType());

        EntityType<ServiceHealthEventEntity> sheType = metamodel.entity(ServiceHealthEventEntity.class);
        assertEquals(Integer.class, sheType.getSingularAttribute("latencyMs").getJavaType());

        EntityType<ConfigurationChangeLogEntity> cclType = metamodel.entity(ConfigurationChangeLogEntity.class);
        assertEquals(UUID.class, cclType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(String.class, cclType.getSingularAttribute("newJson").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, cclType.getAttribute("changedByUser").getPersistentAttributeType());

        EntityType<StrategyDeploymentAuditEntity> sdaType = metamodel.entity(StrategyDeploymentAuditEntity.class);
        assertEquals(UUID.class, sdaType.getSingularAttribute("externalUuid").getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sdaType.getAttribute("strategyVersion").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sdaType.getAttribute("strategyDeploymentRecord").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, sdaType.getAttribute("actorUser").getPersistentAttributeType());

        EntityType<ExchangeConnectionEventEntity> eceType = metamodel.entity(ExchangeConnectionEventEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eceType.getAttribute("exchange").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, eceType.getAttribute("exchangeAccount").getPersistentAttributeType());

        EntityType<OutboxEventEntity> outboxType = metamodel.entity(OutboxEventEntity.class);
        assertEquals(String.class, outboxType.getSingularAttribute("payloadJson").getJavaType());
        assertEquals(Byte.class, outboxType.getSingularAttribute("retryCount").getJavaType());
    }

    @Test
    void allTwelveV10RepositoriesLoadAndExecuteReadOnlyQueries() {
        assertEquals(24L, notificationTemplateRepository.count());
        assertEquals(0L, notificationRepository.count());
        assertEquals(0L, notificationPreferenceRepository.count());
        assertEquals(0L, notificationDeliveryAttemptRepository.count());
        assertEquals(0L, auditLogRepository.count());
        assertEquals(0L, securityEventRepository.count());
        assertEquals(0L, systemEventRepository.count());
        assertEquals(0L, serviceHealthEventRepository.count());
        assertEquals(0L, configurationChangeLogRepository.count());
        assertEquals(0L, strategyDeploymentAuditRepository.count());
        assertEquals(0L, exchangeConnectionEventRepository.count());
        assertEquals(0L, outboxEventRepository.count());

        assertEquals(9, notificationTemplateRepository.findByCategoryAndIsActive(NotificationCategory.CRITICAL, Boolean.TRUE).size());
        assertTrue(notificationRepository.findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDesc(1L).isEmpty());
        assertTrue(notificationPreferenceRepository.findByUser_Id(1L).isEmpty());
        assertTrue(notificationDeliveryAttemptRepository.findByUserSession_Id(1L).isEmpty());
        assertTrue(auditLogRepository.findByCorrelationId("missing-corr").isEmpty());
        assertTrue(securityEventRepository.findByUser_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(systemEventRepository.findByServiceNameOrderByOccurredAtUtcDesc("algoforge-backend").isEmpty());
        assertTrue(serviceHealthEventRepository.findByComponentNameOrderByCheckedAtUtcDesc("mysql").isEmpty());
        assertTrue(configurationChangeLogRepository.findByConfigDomainOrderByChangedAtUtcDesc(ConfigChangeDomain.RISK).isEmpty());
        assertTrue(strategyDeploymentAuditRepository.findByStrategyVersion_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(exchangeConnectionEventRepository.findByExchange_IdOrderByOccurredAtUtcDesc(1L).isEmpty());
        assertTrue(outboxEventRepository.findByPublishStatusOrderByCreatedAtUtcAsc(OutboxPublishStatus.PENDING).isEmpty());
    }
}
