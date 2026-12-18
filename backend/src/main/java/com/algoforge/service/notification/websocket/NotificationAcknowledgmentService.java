package com.algoforge.service.notification.websocket;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.entity.NotificationDeliveryAttemptEntity;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.UserSessionEntity;
import com.algoforge.enums.NotificationDeliveryChannel;
import com.algoforge.enums.NotificationDeliveryStatus;
import com.algoforge.repository.NotificationDeliveryAttemptRepository;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.UserSessionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Authenticated, ownership-enforced client acknowledgment recorder for real-time WebSocket
 * notification frames. Client acknowledgments are recorded strictly under the verified
 * notification owner's user ID and are distinct from server-side transport acceptance.
 */
@Service
public class NotificationAcknowledgmentService {

    private static final int MAX_ATTEMPT_BYTE = Byte.MAX_VALUE;

    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryAttemptRepository attemptRepository;
    private final UserSessionRepository userSessionRepository;
    private final Clock utcClock;

    public NotificationAcknowledgmentService(
        NotificationRepository notificationRepository,
        NotificationDeliveryAttemptRepository attemptRepository,
        UserSessionRepository userSessionRepository,
        Clock utcClock
    ) {
        this.notificationRepository = notificationRepository;
        this.attemptRepository = attemptRepository;
        this.userSessionRepository = userSessionRepository;
        this.utcClock = utcClock;
    }

    @Transactional
    public void recordClientAck(Long actorUserId, String sessionJti, UUID notificationUuid) {
        if (actorUserId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "Authenticated userId is required.");
        }
        if (notificationUuid == null) {
            throw new BusinessRuleViolationException("INVALID_NOTIFICATION_UUID", "notificationId is required.");
        }

        NotificationEntity notification = notificationRepository.findByExternalUuidForUpdate(notificationUuid)
            .orElseThrow(() -> new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notification was not found."));
        if (!notification.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                "NOTIFICATION_OWNERSHIP_DENIED",
                "You do not have permission to acknowledge this notification."
            );
        }

        if (attemptRepository.existsByNotification_IdAndDeliveryStatusIn(
            notification.getId(),
            java.util.EnumSet.of(NotificationDeliveryStatus.ACKED)
        )) {
            return;
        }

        Optional<NotificationDeliveryAttemptEntity> latest = attemptRepository
            .findTopByNotification_IdOrderByAttemptNumberDescIdDesc(notification.getId());
        int nextAttempt = latest
            .map(a -> Math.min(MAX_ATTEMPT_BYTE, Byte.toUnsignedInt(a.getAttemptNumber()) + 1))
            .orElse(1);

        UserSessionEntity userSession = (sessionJti == null || sessionJti.isBlank())
            ? null
            : userSessionRepository.findBySessionJti(sessionJti).orElse(null);

        Instant nowUtc = utcClock.instant().truncatedTo(ChronoUnit.MICROS);
        NotificationDeliveryAttemptEntity ackAttempt = new NotificationDeliveryAttemptEntity();
        ackAttempt.setNotification(notification);
        ackAttempt.setUserSession(userSession);
        ackAttempt.setDeliveryChannel(NotificationDeliveryChannel.WEBSOCKET);
        ackAttempt.setDeliveryStatus(NotificationDeliveryStatus.ACKED);
        ackAttempt.setAttemptNumber((byte) nextAttempt);
        ackAttempt.setErrorDetail("Client STOMP acknowledgment confirmed.");
        ackAttempt.setAttemptedAtUtc(nowUtc);
        attemptRepository.saveAndFlush(ackAttempt);
    }
}
