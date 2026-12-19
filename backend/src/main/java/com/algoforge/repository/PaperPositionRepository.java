package com.algoforge.repository;

import com.algoforge.entity.PaperPositionEntity;
import com.algoforge.enums.PositionStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperPositionRepository extends JpaRepository<PaperPositionEntity, Long> {

    Optional<PaperPositionEntity> findByExternalUuid(UUID externalUuid);

    @Query("SELECT pp.portfolio.id FROM PaperPositionEntity pp WHERE pp.externalUuid = :externalUuid")
    Optional<Long> findPortfolioIdByExternalUuid(@Param("externalUuid") UUID externalUuid);

    @Query("SELECT pp.paperTradingSession.id FROM PaperPositionEntity pp WHERE pp.externalUuid = :externalUuid")
    Optional<Long> findSessionIdByExternalUuid(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pp FROM PaperPositionEntity pp WHERE pp.id = :id")
    Optional<PaperPositionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pp FROM PaperPositionEntity pp WHERE pp.externalUuid = :externalUuid")
    Optional<PaperPositionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT pp
          FROM PaperPositionEntity pp
         WHERE pp.status = :status
           AND pp.instrument.id = :instrumentId
           AND pp.portfolio.id = :portfolioId
         ORDER BY pp.id ASC
        """)
    List<PaperPositionEntity> findByStatusAndInstrumentIdAndPortfolioIdForUpdate(
        @Param("status") PositionStatus status,
        @Param("instrumentId") Long instrumentId,
        @Param("portfolioId") Long portfolioId,
        Pageable pageable
    );

    List<PaperPositionEntity> findByStatusAndInstrument_IdAndPortfolio_Id(
        PositionStatus status,
        Long instrumentId,
        Long portfolioId
    );

    Slice<PaperPositionEntity> findByStatusAndInstrument_IdAndPortfolio_IdOrderByIdAsc(
        PositionStatus status,
        Long instrumentId,
        Long portfolioId,
        Pageable pageable
    );

    List<PaperPositionEntity> findByPaperTradingSession_Id(Long paperTradingSessionId);

    Page<PaperPositionEntity> findByPaperTradingSession_IdOrderByOpenedAtUtcDescIdDesc(
        Long paperTradingSessionId,
        Pageable pageable
    );

    Page<PaperPositionEntity> findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    Page<PaperPositionEntity> findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
        Long portfolioId,
        PositionStatus status,
        Pageable pageable
    );

    Page<PaperPositionEntity> findByStrategyVersion_IdOrderByOpenedAtUtcAscIdAsc(
        Long strategyVersionId,
        Pageable pageable
    );

    long countByPortfolio_IdAndStatusIn(Long portfolioId, Collection<PositionStatus> statuses);

    long countByPortfolio_IdAndStrategyVersion_IdAndStatusIn(
        Long portfolioId,
        Long strategyVersionId,
        Collection<PositionStatus> statuses
    );

    Slice<PaperPositionEntity> findByPortfolio_IdAndStatusAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        PositionStatus status,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperPositionEntity> findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
        Long strategyVersionId,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperPositionEntity> findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long strategyVersionId,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperPositionEntity> findByPortfolio_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long afterId,
        Pageable pageable
    );

    long countByPortfolio_IdAndStrategyVersion_Id(Long portfolioId, Long strategyVersionId);

    @Query("SELECT COALESCE(MAX(p.id), 0) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId AND p.strategyVersion.id = :strategyVersionId")
    long findMaxIdByPortfolioAndStrategyVersion(@Param("portfolioId") Long portfolioId, @Param("strategyVersionId") Long strategyVersionId);

    @Query("SELECT MAX(p.updatedAtUtc) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId AND p.strategyVersion.id = :strategyVersionId")
    java.time.Instant findMaxUpdatedAtUtcByPortfolioAndStrategyVersion(@Param("portfolioId") Long portfolioId, @Param("strategyVersionId") Long strategyVersionId);

    @Query("SELECT COALESCE(SUM(p.version), 0) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId AND p.strategyVersion.id = :strategyVersionId")
    long findVersionSumByPortfolioAndStrategyVersion(@Param("portfolioId") Long portfolioId, @Param("strategyVersionId") Long strategyVersionId);

    long countByPortfolio_Id(Long portfolioId);

    @Query("SELECT COALESCE(MAX(p.id), 0) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId")
    long findMaxIdByPortfolio(@Param("portfolioId") Long portfolioId);

    @Query("SELECT MAX(p.updatedAtUtc) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId")
    java.time.Instant findMaxUpdatedAtUtcByPortfolio(@Param("portfolioId") Long portfolioId);

    @Query("SELECT COALESCE(SUM(p.version), 0) FROM PaperPositionEntity p WHERE p.portfolio.id = :portfolioId")
    long findVersionSumByPortfolio(@Param("portfolioId") Long portfolioId);

    boolean existsByPortfolio_IdAndUpdatedAtUtcAfter(Long portfolioId, java.time.Instant afterUtc);
}
