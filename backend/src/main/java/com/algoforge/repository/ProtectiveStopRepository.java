package com.algoforge.repository;

import com.algoforge.entity.ProtectiveStopEntity;
import com.algoforge.enums.ProtectiveStopStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProtectiveStopRepository extends JpaRepository<ProtectiveStopEntity, Long> {

    Optional<ProtectiveStopEntity> findByExternalUuid(UUID externalUuid);

    List<ProtectiveStopEntity> findByPosition_IdAndStopStatus(Long positionId, ProtectiveStopStatus stopStatus);

    List<ProtectiveStopEntity> findByActiveStopOrder_Id(Long activeStopOrderId);
}
