package com.algoforge.repository;

import com.algoforge.entity.RefreshTokenEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenRepository extends JpaRepository<RefreshTokenEntity, Long> {

    Optional<RefreshTokenEntity> findByExternalUuid(UUID externalUuid);

    Optional<RefreshTokenEntity> findByTokenHash(String tokenHash);

    List<RefreshTokenEntity> findByTokenFamilyId(String tokenFamilyId);

    List<RefreshTokenEntity> findByUserSession_Id(Long userSessionId);

    List<RefreshTokenEntity> findByUser_IdAndExpiresAtUtcAfter(Long userId, Instant now);
}
