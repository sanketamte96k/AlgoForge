package com.algoforge.repository;

import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.enums.NotificationDeliveryStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationDeliveryAttemptRepository
    extends JpaRepository<NotificationDeliveryAttemptEntity, Long> {

    List<NotificationDeliveryAttemptEntity> findByNotification_IdAndDeliveryStatus(
        Long notificationId,
        NotificationDeliveryStatus deliveryStatus
    );

    List<NotificationDeliveryAttemptEntity> findByUserSession_Id(Long userSessionId);
}
