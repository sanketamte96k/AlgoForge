package com.algoforge.repository;

import com.algoforge.entity.RefreshTokenEntity;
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

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, Long> {

    Optional<RefreshTokenEntity> findByExternalUuid(UUID externalUuid);

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT rt FROM RefreshTokenEntity rt WHERE rt.tokenHash = :tokenHash")
    Optional<RefreshTokenEntity> findByTokenHashForUpdate(@Param("tokenHash") String tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT rt
          FROM RefreshTokenEntity rt
         WHERE rt.tokenFamilyId = :tokenFamilyId
           AND rt.revokedAtUtc IS NULL
         ORDER BY rt.id ASC
        """)
    List<RefreshTokenEntity> findActiveByTokenFamilyIdForUpdateOrderByIdAsc(
        @Param("tokenFamilyId") String tokenFamilyId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT rt
          FROM RefreshTokenEntity rt
         WHERE rt.userSession.id = :userSessionId
           AND rt.revokedAtUtc IS NULL
         ORDER BY rt.id ASC
        """)
    List<RefreshTokenEntity> findActiveByUserSessionIdForUpdateOrderByIdAsc(
        @Param("userSessionId") Long userSessionId
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
        SELECT rt
          FROM RefreshTokenEntity rt
         WHERE rt.user.id = :userId
           AND rt.revokedAtUtc IS NULL
         ORDER BY rt.id ASC
        """)
    List<RefreshTokenEntity> findActiveByUserIdForUpdateOrderByIdAsc(@Param("userId") Long userId);

    List<RefreshTokenEntity> findByTokenFamilyId(String tokenFamilyId);

    Slice<RefreshTokenEntity> findByTokenFamilyIdOrderByIdDesc(String tokenFamilyId, Pageable pageable);

    List<RefreshTokenEntity> findByUserSession_Id(Long userSessionId);

    List<RefreshTokenEntity> findByUser_IdAndExpiresAtUtcAfter(Long userId, Instant now);

    Slice<RefreshTokenEntity> findByUser_IdAndExpiresAtUtcAfterOrderByExpiresAtUtcDescIdDesc(
        Long userId,
        Instant now,
        Pageable pageable
    );
}
