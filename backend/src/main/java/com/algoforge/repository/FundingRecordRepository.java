package com.algoforge.repository;

import com.algoforge.entity.FundingRecordEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FundingRecordRepository extends JpaRepository<FundingRecordEntity, Long> {

    Optional<FundingRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<FundingRecordEntity> findByIdempotencyKey(String idempotencyKey);

    List<FundingRecordEntity> findByPortfolio_IdAndInstrument_IdOrderBySettledAtUtcDesc(
        Long portfolioId,
        Long instrumentId
    );

    List<FundingRecordEntity> findByPosition_Id(Long positionId);

    List<FundingRecordEntity> findByPaperPosition_Id(Long paperPositionId);
}
