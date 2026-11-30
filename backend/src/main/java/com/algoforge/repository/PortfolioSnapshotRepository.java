package com.algoforge.repository;

import com.algoforge.entity.PortfolioSnapshotEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PortfolioSnapshotRepository extends JpaRepository<PortfolioSnapshotEntity, Long> {

    Optional<PortfolioSnapshotEntity> findByPortfolio_IdAndSnapshotAtUtc(Long portfolioId, Instant snapshotAtUtc);

    List<PortfolioSnapshotEntity> findByPortfolio_IdOrderBySnapshotAtUtcDesc(Long portfolioId);
}
