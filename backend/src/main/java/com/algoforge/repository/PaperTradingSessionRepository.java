package com.algoforge.repository;

import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.enums.PaperSessionStatus;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperTradingSessionRepository extends JpaRepository<PaperTradingSessionEntity, Long> {

    Optional<PaperTradingSessionEntity> findByExternalUuid(UUID externalUuid);

    List<PaperTradingSessionEntity> findBySessionStatusAndStrategyVersion_Id(
        PaperSessionStatus sessionStatus,
        Long strategyVersionId
    );

    List<PaperTradingSessionEntity> findByPortfolio_Id(Long portfolioId);

    List<PaperTradingSessionEntity> findByUser_Id(Long userId);
}
