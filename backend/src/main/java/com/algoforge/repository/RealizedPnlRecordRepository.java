package com.algoforge.repository;

import com.algoforge.entity.RealizedPnlRecordEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RealizedPnlRecordRepository extends JpaRepository<RealizedPnlRecordEntity, Long> {

    Optional<RealizedPnlRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<RealizedPnlRecordEntity> findByIdempotencyKey(String idempotencyKey);

    List<RealizedPnlRecordEntity> findByPortfolio_IdAndInstrument_IdOrderByRealizedAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    List<RealizedPnlRecordEntity> findByPosition_Id(Long positionId);

    List<RealizedPnlRecordEntity> findByPaperPosition_Id(Long paperPositionId);
}
