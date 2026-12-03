package com.algoforge.repository;

import com.algoforge.entity.PortfolioSnapshotEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PortfolioSnapshotRepository extends JpaRepository<PortfolioSnapshotEntity, Long> {

    Optional<PortfolioSnapshotEntity> findByPortfolio_IdAndSnapshotAtUtc(Long portfolioId, Instant snapshotAtUtc);

    /**
     * @deprecated Unbounded snapshot history; use
     *     {@link #findByPortfolio_IdOrderBySnapshotAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<PortfolioSnapshotEntity> findByPortfolio_IdOrderBySnapshotAtUtcDesc(Long portfolioId);

    Slice<PortfolioSnapshotEntity> findByPortfolio_IdOrderBySnapshotAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    Slice<PortfolioSnapshotEntity> findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long afterId,
        Pageable pageable
    );

    @Query("""
        SELECT ps
          FROM PortfolioSnapshotEntity ps
         WHERE ps.portfolio.id = :portfolioId
           AND (
               ps.snapshotAtUtc < :cursorSnapshotAtUtc
               OR (ps.snapshotAtUtc = :cursorSnapshotAtUtc AND ps.id < :cursorId)
           )
         ORDER BY ps.snapshotAtUtc DESC, ps.id DESC
        """)
    Slice<PortfolioSnapshotEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorSnapshotAtUtc") Instant cursorSnapshotAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );
}
