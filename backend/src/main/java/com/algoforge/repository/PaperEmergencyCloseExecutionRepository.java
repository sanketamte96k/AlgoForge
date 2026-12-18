package com.algoforge.repository;

import com.algoforge.entity.PaperEmergencyCloseExecutionEntity;
import com.algoforge.enums.PaperEmergencyCloseStatus;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PaperEmergencyCloseExecutionRepository extends JpaRepository<PaperEmergencyCloseExecutionEntity, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT e FROM PaperEmergencyCloseExecutionEntity e WHERE e.id = :id")
    Optional<PaperEmergencyCloseExecutionEntity> findByIdForUpdate(@Param("id") Long id);

    Optional<PaperEmergencyCloseExecutionEntity> findTop1ByPortfolio_IdOrderByStartedAtUtcDescIdDesc(Long portfolioId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT e
          FROM PaperEmergencyCloseExecutionEntity e
         WHERE e.portfolio.id = :portfolioId
         ORDER BY e.startedAtUtc DESC, e.id DESC
        """)
    List<PaperEmergencyCloseExecutionEntity> findByPortfolioOrderByLatestForUpdate(
        @Param("portfolioId") Long portfolioId,
        Pageable pageable
    );

    Optional<PaperEmergencyCloseExecutionEntity> findTop1ByPortfolio_IdAndEmergencyStopEvent_IdOrderByStartedAtUtcDescIdDesc(
        Long portfolioId,
        Long emergencyStopEventId
    );

    List<PaperEmergencyCloseExecutionEntity> findByPortfolio_IdAndEmergencyStopEvent_IdOrderByStartedAtUtcDescIdDesc(
        Long portfolioId,
        Long emergencyStopEventId,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT e
          FROM PaperEmergencyCloseExecutionEntity e
         WHERE e.portfolio.id = :portfolioId
           AND e.emergencyStopEvent.id = :stopId
         ORDER BY e.startedAtUtc DESC, e.id DESC
        """)
    List<PaperEmergencyCloseExecutionEntity> findByPortfolioAndStopOrderByLatestForUpdate(
        @Param("portfolioId") Long portfolioId,
        @Param("stopId") Long stopId,
        Pageable pageable
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT e
          FROM PaperEmergencyCloseExecutionEntity e
         WHERE e.portfolio.id = :portfolioId
           AND e.executionStatus IN :statuses
         ORDER BY e.id ASC
        """)
    List<PaperEmergencyCloseExecutionEntity> findByPortfolioAndStatusInForUpdate(
        @Param("portfolioId") Long portfolioId,
        @Param("statuses") Collection<PaperEmergencyCloseStatus> statuses,
        Pageable pageable
    );

    boolean existsByPortfolio_IdAndExecutionStatusIn(
        Long portfolioId,
        Collection<PaperEmergencyCloseStatus> statuses
    );

    boolean existsByPortfolio_IdAndUpdatedAtUtcAfter(Long portfolioId, Instant afterUtc);
}
