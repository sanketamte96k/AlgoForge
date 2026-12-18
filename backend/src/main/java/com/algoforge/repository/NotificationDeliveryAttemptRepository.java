package com.algoforge.repository;

import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.enums.NotificationDeliveryStatus;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDeliveryAttemptRepository
    extends JpaRepository<NotificationDeliveryAttemptEntity, Long> {

    Optional<NotificationDeliveryAttemptEntity> findTopByNotification_IdOrderByAttemptNumberDescIdDesc(
        Long notificationId
    );

    boolean existsByNotification_IdAndDeliveryStatusIn(
        Long notificationId,
        Collection<NotificationDeliveryStatus> statuses
    );

    List<NotificationDeliveryAttemptEntity> findByNotification_IdAndDeliveryStatus(
        Long notificationId,
        NotificationDeliveryStatus deliveryStatus
    );

    Slice<NotificationDeliveryAttemptEntity> findByNotification_IdAndDeliveryStatusOrderByIdAsc(
        Long notificationId,
        NotificationDeliveryStatus deliveryStatus,
        Pageable pageable
    );

    /**
     * @deprecated Unbounded session delivery log; use
     *     {@link #findByUserSession_IdOrderByAttemptedAtUtcDescIdDesc(Long, Pageable)} instead.
     */
    @Deprecated(since = "16.4.1.2")
    List<NotificationDeliveryAttemptEntity> findByUserSession_Id(Long userSessionId);

    Slice<NotificationDeliveryAttemptEntity> findByUserSession_IdOrderByAttemptedAtUtcDescIdDesc(
        Long userSessionId,
        Pageable pageable
    );
}
