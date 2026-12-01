package com.algoforge.repository;

import com.algoforge.entity.NotificationEntity;
import com.algoforge.enums.NotificationCategory;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationRepository extends JpaRepository<NotificationEntity, Long> {

    Optional<NotificationEntity> findByExternalUuid(UUID externalUuid);

    /**
     * @deprecated Unbounded notification feed; use
     *     {@link #findByUser_IdAndDeletedAtUtcIsNullAndIsReadAndCategoryOrderByCreatedAtUtcDescIdDesc(Long, Boolean, NotificationCategory, Pageable)}
     *     instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullAndIsReadAndCategoryOrderByCreatedAtUtcDesc(
        Long userId,
        Boolean isRead,
        NotificationCategory category
    );

    Page<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullAndIsReadAndCategoryOrderByCreatedAtUtcDescIdDesc(
        Long userId,
        Boolean isRead,
        NotificationCategory category,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded notification feed; use
     *     {@link #findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDescIdDesc(Long, Pageable)}
     *     or {@link #findFeedSliceBeforeCursor(Long, Instant, Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDesc(Long userId);

    Page<NotificationEntity> findByUser_IdAndDeletedAtUtcIsNullOrderByCreatedAtUtcDescIdDesc(
        Long userId,
        Pageable pageable
    );

    @Query("""
        SELECT n
          FROM NotificationEntity n
         WHERE n.user.id = :userId
           AND n.deletedAtUtc IS NULL
           AND (
               n.createdAtUtc < :cursorCreatedAtUtc
               OR (n.createdAtUtc = :cursorCreatedAtUtc AND n.id < :cursorId)
           )
         ORDER BY n.createdAtUtc DESC, n.id DESC
        """)
    Slice<NotificationEntity> findFeedSliceBeforeCursor(
        @Param("userId") Long userId,
        @Param("cursorCreatedAtUtc") Instant cursorCreatedAtUtc,
        @Param("cursorId") Long cursorId,
        Pageable pageable
    );
}
