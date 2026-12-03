package com.algoforge.repository;

import com.algoforge.entity.StrategyEntity;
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

public interface StrategyRepository extends JpaRepository<StrategyEntity, Long> {

    Optional<StrategyEntity> findByExternalUuid(UUID externalUuid);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StrategyEntity s WHERE s.id = :id")
    Optional<StrategyEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM StrategyEntity s WHERE s.externalUuid = :externalUuid")
    Optional<StrategyEntity> findByExternalUuidForUpdate(@Param("externalUuid") UUID externalUuid);

    Optional<StrategyEntity> findByOwnerUser_IdAndSlug(Long ownerUserId, String slug);

    boolean existsByOwnerUser_IdAndSlug(Long ownerUserId, String slug);

    /**
     * @deprecated Unbounded strategy listing; use
     *     {@link #findByOwnerUser_IdAndArchivedAtUtcIsNullOrderByUpdatedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.2.4")
    List<StrategyEntity> findByOwnerUser_IdAndArchivedAtUtcIsNull(Long ownerUserId);

    Page<StrategyEntity> findByOwnerUser_IdAndArchivedAtUtcIsNullOrderByUpdatedAtUtcDescIdDesc(
        Long ownerUserId,
        Pageable pageable
    );

    Page<StrategyEntity> findByOwnerUser_IdOrderByUpdatedAtUtcDescIdDesc(
        Long ownerUserId,
        Pageable pageable
    );

    Page<StrategyEntity> findByArchivedAtUtcIsNullOrderByUpdatedAtUtcDescIdDesc(Pageable pageable);

    Page<StrategyEntity> findAllByOrderByUpdatedAtUtcDescIdDesc(Pageable pageable);
}
