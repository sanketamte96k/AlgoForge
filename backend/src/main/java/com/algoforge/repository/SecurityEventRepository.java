package com.algoforge.repository;

import com.algoforge.entity.SecurityEventEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SecurityEventRepository extends JpaRepository<SecurityEventEntity, Long> {

    Optional<SecurityEventEntity> findByExternalUuid(UUID externalUuid);

    List<SecurityEventEntity> findByUser_IdOrderByOccurredAtUtcDesc(Long userId);

    List<SecurityEventEntity> findBySecurityEventTypeOrderByOccurredAtUtcDesc(String securityEventType);
}
