package com.algoforge.repository;

import com.algoforge.entity.PaperNotificationDispatchEntity;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaperNotificationDispatchRepository extends JpaRepository<PaperNotificationDispatchEntity, Long> {

    Optional<PaperNotificationDispatchEntity> findByExternalUuid(UUID externalUuid);

    Optional<PaperNotificationDispatchEntity> findByIdempotencyKey(String idempotencyKey);

    Page<PaperNotificationDispatchEntity> findByUser_IdOrderByDispatchedAtUtcDescIdDesc(
        Long userId,
        Pageable pageable
    );
}
