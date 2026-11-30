package com.algoforge.repository;

import com.algoforge.entity.NotificationEntity;
import com.algoforge.enums.NotificationCategory;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {

    Optional<NotificationEntity> findByExternalUuid(UUID externalUuid);

    List<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullAndIsReadAndCategoryOrderByCreatedAtUtcDesc(
        Long userId,
        Boolean isRead,
        NotificationCategory category
    );

    List<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDesc(Long userId);
}
