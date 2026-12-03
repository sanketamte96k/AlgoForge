package com.algoforge.repository;

import com.algoforge.entity.RiskEventEntity;
import com.algoforge.enums.RiskEventSeverity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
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

public interface RiskEventRepository extends JpaRepository<RiskEventEntity, Long> {

    Optional<RiskEventEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT re FROM RiskEventEntity re WHERE re.externalUuid = :externalUuid")
    Optional<RiskEventEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    /**
     * @deprecated Unbounded risk event history; use
     *     {@link #findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<RiskEventEntity> findByPortfolio_IdOrderByOccurredAtUtcDesc(Long portfolioId);

    Page<RiskEventEntity> findByPortfolio_IdOrderByOccurredAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    @Query("""
        SELECT re
          FROM RiskEventEntity re
         WHERE re.portfolio.id = :portfolioId
           AND (
               re.occurredAtUtc < :cursorOccurredAtUtc
               OR (re.occurredAtUtc = :cursorOccurredAtUtc AND re.id < :cursorId)
           )
         ORDER BY re.occurredAtUtc DESC, re.id DESC
        """)
    Slice<RiskEventEntity> findSliceBeforeCursor(
        @Param("portfolioId") Long portfolioId,
        @Param("cursorOccurredAtUtc") Instant cursorOccurredAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );

    List<RiskEventEntity> findBySeverityAndResolvedAtUtcIsNullOrderByOccurredAtUtcDesc(RiskEventSeverity severity);

    Page<RiskEventEntity> findBySeverityAndResolvedAtUtcIsNullOrderByOccurredAtUtcDescIdDesc(
        RiskEventSeverity severity,
        Pageable pageable
    );

    List<RiskEventEntity> findByRiskConfiguration_Id(Long riskConfigurationId);

    Slice<RiskEventEntity> findByRiskConfiguration_IdOrderByOccurredAtUtcDescIdDesc(
        Long riskConfigurationId,
        Pageable pageable
    );

    Page<RiskEventEntity> findAllByOrderByOccurredAtUtcDescIdDesc(Pageable pageable);

    Page<RiskEventEntity> findByPortfolio_IdAndResolvedAtUtcIsNullOrderByOccurredAtUtcDescIdDesc(
        Long portfolioId,
        Pageable pageable
    );
}
