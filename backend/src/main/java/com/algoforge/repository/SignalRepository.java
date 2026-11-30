package com.algoforge.repository;

import com.algoforge.entity.SignalEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SignalRepository extends JpaRepository<SignalEntity, Long> {

    Optional<SignalEntity> findByExternalUuid(UUID externalUuid);

    Optional<SignalEntity> findByIdempotencyKey(String idempotencyKey);

    List<SignalEntity> findByStrategyVersion_IdOrderByBarCloseTimeUtcDesc(Long strategyVersionId);

    List<SignalEntity> findByCorrelationId(String correlationId);
}
