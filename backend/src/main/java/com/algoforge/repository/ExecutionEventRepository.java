package com.algoforge.repository;

import com.algoforge.entity.ExecutionEventEntity;
import com.algoforge.enums.ExecutionEventSeverity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ExecutionEventRepository extends JpaRepository<ExecutionEventEntity, Long> {

    Optional<ExecutionEventEntity> findByExternalUuid(UUID externalUuid);

    List<ExecutionEventEntity> findByOrder_IdOrderByOccurredAtUtcDesc(Long orderId);

    List<ExecutionEventEntity> findByEventSeverityOrderByOccurredAtUtcDesc(ExecutionEventSeverity eventSeverity);
}
