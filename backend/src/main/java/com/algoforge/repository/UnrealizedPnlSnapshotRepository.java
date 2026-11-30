package com.algoforge.repository;

import com.algoforge.entity.UnrealizedPnlSnapshotEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UnrealizedPnlSnapshotRepository extends JpaRepository<UnrealizedPnlSnapshotEntity, Long> {

    List<UnrealizedPnlSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    List<UnrealizedPnlSnapshotEntity> findByPosition_Id(Long positionId);

    List<UnrealizedPnlSnapshotEntity> findByPaperPosition_Id(Long paperPositionId);
}
