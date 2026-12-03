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

    long countByPortfolio_IdAndStatusIn(Long portfolioId, Collection<PositionStatus> statuses);

    long countByPortfolio_IdAndStrategyVersion_IdAndStatusIn(
        Long portfolioId,
        Long strategyVersionId,
        Collection<PositionStatus> statuses
    );
}
