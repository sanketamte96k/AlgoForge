package com.algoforge.repository;

import com.algoforge.entity.SystemEventEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SystemEventRepository extends JpaRepository<SystemEventEntity, Long> {

    List<SystemEventEntity> findByServiceNameOrderByOccurredAtUtcDesc(String serviceName);

    List<SystemEventEntity> findByCorrelationId(String correlationId);
}
