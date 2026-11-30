package com.algoforge.repository;

import com.algoforge.entity.AuditLogEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLogEntity, Long> {

    Optional<AuditLogEntity> findByExternalUuid(UUID externalUuid);

    List<AuditLogEntity> findByEventTypeOrderByOccurredAtUtcDesc(String eventType);

    List<AuditLogEntity> findByEntityTypeAndEntityIdOrderByOccurredAtUtcDesc(String entityType, String entityId);

    List<AuditLogEntity> findByActorUser_IdOrderByOccurredAtUtcDesc(Long actorUserId);

    List<AuditLogEntity> findByCorrelationId(String correlationId);
}
