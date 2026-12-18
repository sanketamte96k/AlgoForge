package com.algoforge.repository;

import com.algoforge.entity.PaperReconciliationRunEntity;
import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperReconciliationRunRepository extends JpaRepository<PaperReconciliationRunEntity, Long> {

    Optional<PaperReconciliationRunEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperReconciliationRunEntity> findTop1ByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(Long portfolioId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT r
          FROM PaperReconciliationRunEntity r
         WHERE r.portfolio.id = :portfolioId
         ORDER BY r.reconciledAtUtc DESC, r.id DESC
        """)
    List<PaperReconciliationRunEntity> findByPortfolioIdOrderByLatestForUpdate(
        @Param("portfolioId") Long portfolioId,
        Pageable pageable
    );

    Page<PaperReconciliationRunEntity> findByPortfolio_IdOrderByReconciledAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );
}
