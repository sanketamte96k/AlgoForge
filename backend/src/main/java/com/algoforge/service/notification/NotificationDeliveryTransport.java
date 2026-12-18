package com.algoforge.service.notification;

import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;

/**
 * Real-time notification transport abstraction invoked by {@link NotificationOutboxDispatcher}
 * only after transactional persistence commits. WebSocket implementations distinguish outbound
 * transport acceptance ({@link NotificationDeliveryOutcome#TRANSPORT_ACCEPTED_AWAITING_ACK})
 * from client confirmation ({@code ACKED}).
 */
public interface NotificationDeliveryTransport {

    NotificationDeliveryResult deliver(
        NotificationResponse notification,
        NotificationDeliveryEligibility eligibility
    );

    enum NotificationDeliveryOutcome {
        /** Transport confirmed delivery (e.g. non-ACK mode or test double). */
        DELIVERED,
        /** Outbound WebSocket channel accepted the STOMP frame; awaiting authenticated client ACK. */
        TRANSPORT_ACCEPTED_AWAITING_ACK,
        /** Transport is disabled or user has no active authenticated WebSocket session; inbox remains intact. */
        TRANSPORT_UNAVAILABLE,
        /** Transient transport/serialization failure eligible for bounded exponential backoff retry. */
        RETRYABLE_FAILURE
    }

    record NotificationDeliveryResult(
        NotificationDeliveryOutcome outcome,
        String detail,
        String sessionJti
    ) {

        public NotificationDeliveryResult(NotificationDeliveryOutcome outcome, String detail) {
            this(outcome, detail, null);
        }

        public NotificationDeliveryResult {
            if (outcome == null) {
                throw new IllegalArgumentException("NotificationDeliveryOutcome is required.");
            }
            if (detail != null && detail.length() > 255) {
                detail = detail.substring(0, 255);
            }
            if (sessionJti != null && sessionJti.length() > 64) {
                sessionJti = sessionJti.substring(0, 64);
            }
        }

        public static NotificationDeliveryResult delivered(String detail) {
            return new NotificationDeliveryResult(NotificationDeliveryOutcome.DELIVERED, detail, null);
        }

        public static NotificationDeliveryResult acceptedAwaitingAck(String detail, String sessionJti) {
            return new NotificationDeliveryResult(
                NotificationDeliveryOutcome.TRANSPORT_ACCEPTED_AWAITING_ACK,
                detail,
                sessionJti
            );
        }

        public static NotificationDeliveryResult transportUnavailable(String detail) {
            return new NotificationDeliveryResult(NotificationDeliveryOutcome.TRANSPORT_UNAVAILABLE, detail, null);
        }

        public static NotificationDeliveryResult retryableFailure(String detail) {
            return new NotificationDeliveryResult(NotificationDeliveryOutcome.RETRYABLE_FAILURE, detail, null);
        }
    }
}
