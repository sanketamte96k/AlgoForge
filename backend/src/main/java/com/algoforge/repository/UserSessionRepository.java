package com.algoforge.repository;

import com.algoforge.entity.UserSessionEntity;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserSessionRepository extends JpaRepository<UserSessionEntity, Long> {

    Optional<UserSessionEntity> findByExternalUuid(UUID externalUuid);

    Optional<UserSessionEntity> findBySessionJti(String sessionJti);

    List<UserSessionEntity> findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfter(Long userId, Instant now);

    Slice<UserSessionEntity> findByUser_IdAndRevokedAtUtcIsNullAndExpiresAtUtcAfterOrderByExpiresAtUtcDescIdDesc(
        Long userId,
        Instant now,
        Pageable pageable
    );
}
