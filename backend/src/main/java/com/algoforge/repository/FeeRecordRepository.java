package com.algoforge.repository;

import com.algoforge.entity.FeeRecordEntity;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FeeRecordRepository extends JpaRepository<FeeRecordEntity, Long> {

    Optional<FeeRecordEntity> findByExternalUuid(UUID externalUuid);

    Optional<FeeRecordEntity> findByIdempotencyKey(String idempotencyKey);

    List<FeeRecordEntity> findByPortfolio_IdOrderByChargedAtUtcDesc(Long portfolioId);

    List<FeeRecordEntity> findByOrder_Id(Long orderId);

    List<FeeRecordEntity> findByPaperOrder_Id(Long paperOrderId);
}
