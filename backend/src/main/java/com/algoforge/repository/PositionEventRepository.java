package com.algoforge.repository;

import com.algoforge.entity.PositionEventEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PositionEventRepository extends JpaRepository<PositionEventEntity, Long> {

    Optional<PositionEventEntity> findByExternalUuid(UUID externalUuid);

    List<PositionEventEntity> findByPosition_IdOrderByOccurredAtUtcDesc(Long positionId);

    List<PositionEventEntity> findByOrder_Id(Long orderId);
}
