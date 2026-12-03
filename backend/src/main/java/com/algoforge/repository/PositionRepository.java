package com.algoforge.repository;

import com.algoforge.entity.PositionEntity;
import com.algoforge.enums.LivePositionStatus;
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

public interface PositionRepository extends JpaRepository<PositionEntity, Long> {

    Optional<PositionEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PositionEntity p WHERE p.id = :id")
    Optional<PositionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT p FROM PositionEntity p WHERE p.externalUuid = :externalUuid")
    Optional<PositionEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT p
          FROM PositionEntity p
         WHERE p.status = :status
           AND p.exchangeAccount.id = :exchangeAccountId
           AND p.instrument.id = :instrumentId
         ORDER BY p.id ASC
        """)
    List<PositionEntity> findByStatusAndExchangeAccountIdAndInstrumentIdForUpdate(
        @Param("status") LivePositionStatus status,
        @Param("exchangeAccountId") Long exchangeAccountId,
        @Param("instrumentId") Long instrumentId,
        Pageable pageable
    );

    List<PositionEntity> findByStatusAndExchangeAccount_IdAndInstrument_Id(
        LivePositionStatus status,
        Long exchangeAccountId,
        Long instrumentId
    );

    Slice<PositionEntity> findByStatusAndExchangeAccount_IdAndInstrument_IdOrderByIdAsc(
        LivePositionStatus status,
        Long exchangeAccountId,
        Long instrumentId,
        Pageable pageable
    );

    List<PositionEntity> findByPortfolio_IdAndStatus(Long portfolioId, LivePositionStatus status);

    Page<PositionEntity> findByPortfolio_IdAndStatusOrderByOpenedAtUtcDescIdDesc(
        Long portfolioId,
        LivePositionStatus status,
        Pageable pageable
    );

    Page<PositionEntity> findByPortfolio_IdOrderByOpenedAtUtcDescIdDesc(Long portfolioId, Pageable pageable);

    long countByPortfolio_IdAndStatusIn(Long portfolioId, Collection<LivePositionStatus> statuses);

    long countByPortfolio_IdAndStrategyVersion_IdAndStatusIn(
        Long portfolioId,
        Long strategyVersionId,
        Collection<LivePositionStatus> statuses
    );
}
