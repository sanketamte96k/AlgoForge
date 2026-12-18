package com.algoforge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.entity.FeeRecordEntity;
import com.algoforge.entity.FundingRecordEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OrderFillEntity;
import com.algoforge.entity.PaperTransactionEntity;
import com.algoforge.entity.PortfolioTransactionEntity;
import com.algoforge.entity.RealizedPnlRecordEntity;
import com.algoforge.entity.TradeTransactionEntity;
import jakarta.persistence.CascadeType;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import java.lang.reflect.Field;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.EnableTransactionManagement;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Verifies transactional boundary conventions (read-only vs atomic write, rollback semantics),
 * service package readiness, absence of cascading deletes on financial entities, and zero
 * mutating repository queries.
 */
@SpringBootTest(classes = TransactionConventionTest.Config.class, webEnvironment = SpringBootTest.WebEnvironment.NONE)
class TransactionConventionTest {

    @Configuration
    @EnableTransactionManagement
    static class Config {

        @Bean
        RecordingTransactionManager transactionManager() {
            return new RecordingTransactionManager();
        }

        @Bean
        ProbeService probeService() {
            return new ProbeService();
        }
    }

    static class RecordingTransactionManager extends AbstractPlatformTransactionManager {

        int commits;
        int rollbacks;
        boolean lastReadOnly;

        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {
            this.lastReadOnly = definition.isReadOnly();
        }

        @Override
        protected void doCommit(DefaultTransactionStatus status) {
            this.commits++;
        }

        @Override
        protected void doRollback(DefaultTransactionStatus status) {
            this.rollbacks++;
        }
    }

    @Service
    static class ProbeService {

        @Transactional(readOnly = true)
        boolean inspectReadOnlyBoundary() {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            return TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        }

        @Transactional
        boolean executeWriteBoundary() {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            return TransactionSynchronizationManager.isCurrentTransactionReadOnly();
        }

        @Transactional
        void failBusinessRule() {
            assertTrue(TransactionSynchronizationManager.isActualTransactionActive());
            throw new BusinessRuleViolationException("Simulated atomic ledger rollback");
        }
    }

    @Autowired
    private ProbeService probeService;

    @Autowired
    private RecordingTransactionManager transactionManager;

    @Test
    void shouldApplyReadOnlyAndAtomicWriteRollbackTransactionBoundaries() {
        int commitsBefore = transactionManager.commits;
        int rollbacksBefore = transactionManager.rollbacks;

        assertTrue(probeService.inspectReadOnlyBoundary());
        assertTrue(transactionManager.lastReadOnly);
        assertEquals(commitsBefore + 1, transactionManager.commits);

        assertFalse(probeService.executeWriteBoundary());
        assertFalse(transactionManager.lastReadOnly);
        assertEquals(commitsBefore + 2, transactionManager.commits);

        assertThrows(BusinessRuleViolationException.class, () -> probeService.failBusinessRule());
        assertEquals(rollbacksBefore + 1, transactionManager.rollbacks);
    }

    @Test
    void shouldPreserveNoCascadingDeletesOnFinancialEntitiesAndZeroModifyingRepos() throws Exception {
        List<Class<?>> financialEntities = List.of(
            PortfolioTransactionEntity.class,
            TradeTransactionEntity.class,
            PaperTransactionEntity.class,
            OrderEntity.class,
            OrderFillEntity.class,
            FeeRecordEntity.class,
            FundingRecordEntity.class,
            RealizedPnlRecordEntity.class
        );

        for (Class<?> entityClass : financialEntities) {
            for (Field field : entityClass.getDeclaredFields()) {
                OneToMany otm = field.getAnnotation(OneToMany.class);
                if (otm != null) {
                    for (CascadeType c : otm.cascade()) {
                        assertFalse(c == CascadeType.REMOVE || c == CascadeType.ALL);
                    }
                }
                OneToOne oto = field.getAnnotation(OneToOne.class);
                if (oto != null) {
                    for (CascadeType c : oto.cascade()) {
                        assertFalse(c == CascadeType.REMOVE || c == CascadeType.ALL);
                    }
                }
            }
        }

        // Verify Modifying annotation is absent from every repository interface.
        var resolver = new org.springframework.core.io.support.PathMatchingResourcePatternResolver();
        var resources = resolver.getResources("classpath*:com/algoforge/repository/*.class");
        assertEquals(105, resources.length);
        for (var resource : resources) {
            String fileName = resource.getFilename();
            String className = "com.algoforge.repository." + fileName.substring(0, fileName.length() - 6);
            Class<?> repoClass = Class.forName(className);
            for (var method : repoClass.getDeclaredMethods()) {
                assertFalse(
                    method.isAnnotationPresent(Modifying.class),
                    () -> "Unexpected @Modifying method on repository: " + repoClass.getSimpleName()
                );
            }
        }
    }

    @Test
    void shouldExposeAllNineDomainServicePackages() throws Exception {
        for (String pkg : List.of(
            "com.algoforge.service.identity.package-info",
            "com.algoforge.service.strategy.package-info",
            "com.algoforge.service.research.package-info",
            "com.algoforge.service.portfolio.package-info",
            "com.algoforge.service.ledger.package-info",
            "com.algoforge.service.risk.package-info",
            "com.algoforge.service.execution.package-info",
            "com.algoforge.service.notification.package-info",
            "com.algoforge.service.audit.package-info"
        )) {
            Class.forName(pkg);
        }
    }
}
