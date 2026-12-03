package com.algoforge.repository;

import com.algoforge.entity.UserSessionEntity;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserSessionRepository extends JpaRepository<UserSessionEntity, Long> {

    Optional<UserSessionEntity> findByExternalUuid(UUID externalUuid);

    Optional<UserSessionEntity> findBySessionJti(String sessionJti);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM UserSessionEntity s WHERE s.id = :id")
    Optional<UserSessionEntity> findByIdForUpdate(@Param("id") Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT s FROM UserSessionEntity s WHERE s.sessionJti = :sessionJti")
    Optional<UserSessionEntity> findBySessionJtiForUpdate(@Param("sessionJti") String sessionJti);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT s
          FROM UserSessionEntity s
         WHERE s.user.id = :userId
           AND s.revokedAtUtc IS NULL
         ORDER BY s.id ASC
        """)
    List<UserSessionEntity> findActiveByUserIdForUpdateOrderByIdAsc(@Param("userId") Long userId);

    List<UserSessionEntity> findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfter(Long userId, Instant now);

    Slice<UserSessionEntity> findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfterOrderByExpiresAtUtcDescIdDesc(
        Long userId,
        Instant now,
        Pageable pageable
    );
}
