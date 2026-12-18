package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.entity.PermissionEntity;
import com.algoforge.entity.RecoveryCodeEntity;
import com.algoforge.entity.RefreshTokenEntity;
import com.algoforge.entity.RoleEntity;
import com.algoforge.entity.RolePermissionEntity;
import com.algoforge.entity.RolePermissionId;
import com.algoforge.entity.TwoFactorCredentialEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.entity.UserRoleEntity;
import com.algoforge.entity.UserRoleId;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.repository.PermissionRepository;
import com.algoforge.repository.RecoveryCodeRepository;
import com.algoforge.repository.RefreshTokenRepository;
import com.algoforge.repository.RolePermissionRepository;
import com.algoforge.repository.RoleRepository;
import com.algoforge.repository.TwoFactorCredentialRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.repository.UserRoleRepository;
import com.algoforge.repository.UserSessionRepository;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import jakarta.persistence.metamodel.SingularAttribute;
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
 * Runs read-only Hibernate schema validation (ddl-auto=validate) against an isolated disposable
 * MySQL 8.0.46 instance (V1-V13) without executing Flyway in-context or touching algoforge_dev.
 */
@SpringBootTest(
    classes = AlgoForgeApplication.class,
    webEnvironment = SpringBootTest.WebEnvironment.MOCK,
    properties = {
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false"
    }
)
class IdentityRbacSchemaValidationTest {

    @DynamicPropertySource
    static void registerDisposableDatasource(DynamicPropertyRegistry registry) {
        DisposableSchemaValidationMySqlSupport.registerReadOnlySchemaValidationProperties(registry);
    }

    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;

    @Autowired private UserRepository userRepository;
    @Autowired private RoleRepository roleRepository;
    @Autowired private PermissionRepository permissionRepository;
    @Autowired private UserRoleRepository userRoleRepository;
    @Autowired private RolePermissionRepository rolePermissionRepository;
    @Autowired private UserSessionRepository userSessionRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private TwoFactorCredentialRepository twoFactorCredentialRepository;
    @Autowired private RecoveryCodeRepository recoveryCodeRepository;

    @Test
    void allNineV1EntitiesAreDiscoveredAndValidatedAgainstMySqlSchema() {
        assertEquals("validate", environment.getProperty("spring.jpa.hibernate.ddl-auto"));

        Set<Class<?>> discoveredClasses = entityManagerFactory.getMetamodel()
            .getEntities()
            .stream()
            .map(EntityType::getJavaType)
            .collect(Collectors.toSet());

        assertTrue(discoveredClasses.size() >= 9);
        assertTrue(discoveredClasses.containsAll(Set.of(
            UserEntity.class,
            RoleEntity.class,
            PermissionEntity.class,
            UserRoleEntity.class,
            RolePermissionEntity.class,
            UserSessionEntity.class,
            RefreshTokenEntity.class,
            TwoFactorCredentialEntity.class,
            RecoveryCodeEntity.class
        )));
    }

    @Test
    void primaryKeyUuidAndForeignKeyMappingsMatchV1Schema() {
        var metamodel = entityManagerFactory.getMetamodel();

        EntityType<UserEntity> userType = metamodel.entity(UserEntity.class);
        assertEquals(Long.class, userType.getId(Long.class).getJavaType());
        assertEquals(UUID.class, userType.getSingularAttribute("externalUuid").getJavaType());

        EntityType<RefreshTokenEntity> refreshType = metamodel.entity(RefreshTokenEntity.class);
        SingularAttribute<? super RefreshTokenEntity, ?> refreshUuid = refreshType.getSingularAttribute("externalUuid");
        assertEquals(UUID.class, refreshUuid.getJavaType());
        assertTrue(refreshUuid.isOptional());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, refreshType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, refreshType.getAttribute("userSession").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, refreshType.getAttribute("replacedBy").getPersistentAttributeType());

        EntityType<UserRoleEntity> userRoleType = metamodel.entity(UserRoleEntity.class);
        assertEquals(UserRoleId.class, userRoleType.getIdType().getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, userRoleType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, userRoleType.getAttribute("role").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, userRoleType.getAttribute("grantedBy").getPersistentAttributeType());

        EntityType<RolePermissionEntity> rolePermType = metamodel.entity(RolePermissionEntity.class);
        assertEquals(RolePermissionId.class, rolePermType.getIdType().getJavaType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rolePermType.getAttribute("role").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, rolePermType.getAttribute("permission").getPersistentAttributeType());

        EntityType<TwoFactorCredentialEntity> tfaType = metamodel.entity(TwoFactorCredentialEntity.class);
        assertEquals(Attribute.PersistentAttributeType.ONE_TO_ONE, tfaType.getAttribute("user").getPersistentAttributeType());

        EntityType<RecoveryCodeEntity> recoveryType = metamodel.entity(RecoveryCodeEntity.class);
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, recoveryType.getAttribute("user").getPersistentAttributeType());
        assertEquals(Attribute.PersistentAttributeType.MANY_TO_ONE, recoveryType.getAttribute("twoFactorCredential").getPersistentAttributeType());
    }

    @Test
    void allNineRepositoryBeansLoadAndExecuteReadOnlyQueries() {
        assertNotNull(userRepository);
        assertNotNull(roleRepository);
        assertNotNull(permissionRepository);
        assertNotNull(userRoleRepository);
        assertNotNull(rolePermissionRepository);
        assertNotNull(userSessionRepository);
        assertNotNull(refreshTokenRepository);
        assertNotNull(twoFactorCredentialRepository);
        assertNotNull(recoveryCodeRepository);

        assertEquals(0L, userRepository.count());
        assertEquals(4L, roleRepository.count());
        assertEquals(29L, permissionRepository.count());
        assertEquals(0L, userRoleRepository.count());
        assertTrue(rolePermissionRepository.count() > 0L);
        assertEquals(0L, userSessionRepository.count());
        assertEquals(0L, refreshTokenRepository.count());
        assertEquals(0L, twoFactorCredentialRepository.count());
        assertEquals(0L, recoveryCodeRepository.count());

        assertFalse(userRepository.existsByEmail("nonexistent@algoforge.local"));
        assertTrue(roleRepository.findByRoleCode("ADMIN").isPresent());
        assertFalse(permissionRepository.findByCategory("RISK").isEmpty());
        assertTrue(userRoleRepository.findByIdUserId(1L).isEmpty());
        assertFalse(rolePermissionRepository.findByIdRoleId(1L).isEmpty());
        assertTrue(userSessionRepository.findBySessionJti("missing-jti").isEmpty());
        assertTrue(refreshTokenRepository.findByTokenHash("0".repeat(64)).isEmpty());
        assertTrue(twoFactorCredentialRepository.findByUser_Id(1L).isEmpty());
        assertTrue(recoveryCodeRepository.findByUser_IdAndUsedAtUtcIsNull(1L).isEmpty());
    }
}
