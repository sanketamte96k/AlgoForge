package com.algoforge.repository;

import com.algoforge.entity.PaperPortfolioSnapshotEntity;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperPortfolioSnapshotRepository extends JpaRepository<PaperPortfolioSnapshotEntity, Long> {

    List<PaperPortfolioSnapshotEntity> findByPortfolio_IdOrderByCapturedAtUtcDesc(Long portfolioId);

    List<PaperPortfolioSnapshotEntity> findByPaperTradingSession_Id(Long paperTradingSessionId);
}
