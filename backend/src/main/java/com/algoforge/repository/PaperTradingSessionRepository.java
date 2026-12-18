package com.algoforge.repository;

import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.enums.PaperSessionStatus;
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

public interface PaperTradingSessionRepository extends JpaRepository<PaperTradingSessionEntity, Long> {

    Optional<PaperTradingSessionEntity> findByExternalUuid(UUID externalUuid);

    @Query("SELECT pts.portfolio.id FROM PaperTradingSessionEntity pts WHERE pts.externalUuid = :externalUuid")
    Optional<Long> findPortfolioIdByExternalUuid(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pts FROM PaperTradingSessionEntity pts WHERE pts.id = :id")
    Optional<PaperTradingSessionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT pts FROM PaperTradingSessionEntity pts WHERE pts.externalUuid = :externalUuid")
    Optional<PaperTradingSessionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<PaperTradingSessionEntity> findTop1ByPortfolio_IdAndStrategyVersion_IdAndSessionStatusInOrderByIdDesc(
        Long portfolioId,
        Long strategyVersionId,
        Collection<PaperSessionStatus> statuses
    );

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

    Page<PaperTradingSessionEntity> findByStrategyVersion_IdOrderByCreatedAtUtcAscIdAsc(
        Long strategyVersionId,
        Pageable pageable
    );

    Slice<PaperTradingSessionEntity> findByStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
        Long strategyVersionId,
        Long afterId,
        Pageable pageable
    );

    Slice<PaperTradingSessionEntity> findByPortfolio_IdAndStrategyVersion_IdAndIdGreaterThanOrderByIdAsc(
        Long portfolioId,
        Long strategyVersionId,
        Long afterId,
        Pageable pageable
    );

    long countByPortfolio_IdAndStrategyVersion_Id(Long portfolioId, Long strategyVersionId);

    @Query("SELECT COALESCE(MAX(s.id), 0) FROM PaperTradingSessionEntity s WHERE s.portfolio.id = :portfolioId AND s.strategyVersion.id = :strategyVersionId")
    long findMaxIdByPortfolioAndStrategyVersion(@Param("portfolioId") Long portfolioId, @Param("strategyVersionId") Long strategyVersionId);

    @Query("SELECT MAX(s.updatedAtUtc) FROM PaperTradingSessionEntity s WHERE s.portfolio.id = :portfolioId AND s.strategyVersion.id = :strategyVersionId")
    java.time.Instant findMaxUpdatedAtUtcByPortfolioAndStrategyVersion(@Param("portfolioId") Long portfolioId, @Param("strategyVersionId") Long strategyVersionId);

    boolean existsByPortfolio_Id(Long portfolioId);
}
