package com.algoforge.repository;

import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.enums.PaperSessionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperTradingSessionRepository extends JpaRepository<PaperTradingSessionEntity, Long> {

    Optional<PaperTradingSessionEntity> findByExternalUuid(UUID externalUuid);

    List<PaperTradingSessionEntity> findBySessionStatusAndStrategyVersion_Id(
        PaperSessionStatus sessionStatus,
        Long strategyVersionId
    );

    Slice<PaperTradingSessionEntity> findBySessionStatusAndStrategyVersion_IdOrderByIdDesc(
        PaperSessionStatus sessionStatus,
        Long strategyVersionId,
        Pageable pageable
    );

    List<PaperTradingSessionEntity> findByPortfolio_Id(Long portfolioId);

    Page<PaperTradingSessionEntity> findByPortfolio_IdOrderByCreatedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    List<PaperTradingSessionEntity> findByUser_Id(Long userId);

    Page<PaperTradingSessionEntity> findByUser_IdOrderByCreatedAtUtcDescIdDesc(Long userId, Pageable pageable);
}
