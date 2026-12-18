package com.algoforge.service.notification;

import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.entity.NotificationPreferenceEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.repository.NotificationPreferenceRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationDeliveryEligibility;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceResponse;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationPreferenceUpsertRequest;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manages per-user in-app and WebSocket toast notification preferences, severity thresholds,
 * mute-until windows, and concurrency-safe preference upserts under {@code uq_np_user_source}.
 * Strictly in-app and WebSocket only (no email, Telegram, or browser push).
 */
@Service
public class NotificationPreferenceService {

    public static final int MAX_EVENT_SOURCE_LENGTH = 64;

    private final NotificationPreferenceRepository preferenceRepository;
    private final UserRepository userRepository;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate recoveryWriteTx;
    private final Clock utcClock;

    public NotificationPreferenceService(
        NotificationPreferenceRepository preferenceRepository,
        UserRepository userRepository,
        PlatformTransactionManager transactionManager,
        Clock utcClock
    ) {
        this.preferenceRepository = preferenceRepository;
        this.userRepository = userRepository;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.recoveryWriteTx = new TransactionTemplate(transactionManager);
        this.recoveryWriteTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.utcClock = utcClock;
    }

    @Transactional(readOnly = true)
    public List<NotificationPreferenceResponse> listUserPreferences(Long userId) {
        requireExistingUser(userId);
        Instant nowUtc = utcClock.instant();
        return preferenceRepository.findByUser_IdOrderByEventSourceAscIdAsc(userId)
            .stream()
            .map(pref -> toResponse(pref, nowUtc))
            .toList();
    }

    @Transactional(readOnly = true)
    public NotificationPreferenceResponse getPreferenceOrDefault(Long userId, String eventSource) {
        requireExistingUser(userId);
        String normalizedSource = normalizeEventSource(eventSource);
        Instant nowUtc = utcClock.instant();
        return preferenceRepository.findByUser_IdAndEventSource(userId, normalizedSource)
            .map(pref -> toResponse(pref, nowUtc))
            .orElseGet(() -> new NotificationPreferenceResponse(
                normalizedSource,
                true,
                true,
                NotificationCategory.INFORMATIONAL,
                null,
                false,
                null,
                null
            ));
    }

    public NotificationPreferenceResponse upsertPreference(
        Long userId,
        String eventSource,
        NotificationPreferenceUpsertRequest request
    ) {
        if (request == null) {
            throw new BusinessRuleViolationException(
                "INVALID_NOTIFICATION_PREFERENCE",
                "Notification preference payload is required."
            );
        }
        String normalizedSource = normalizeEventSource(eventSource);
        int maxAttempts = 3;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                TransactionTemplate tx = attempt == 1 ? writeTx : recoveryWriteTx;
                return tx.execute(status -> upsertLocked(userId, normalizedSource, request));
            } catch (DataIntegrityViolationException | PessimisticLockingFailureException ex) {
                if (attempt == maxAttempts) {
                    throw ex;
                }
                if (ex instanceof DataIntegrityViolationException) {
                    Boolean rowExists = recoveryWriteTx.execute(status ->
                        preferenceRepository.findByUser_IdAndEventSource(userId, normalizedSource).isPresent()
                    );
                    if (!Boolean.TRUE.equals(rowExists)) {
                        throw ex;
                    }
                }
            }
        }
        throw new IllegalStateException("Unreachable upsert retry termination.");
    }

    @Transactional(readOnly = true)
    public NotificationDeliveryEligibility evaluateDelivery(
        Long userId,
        String eventSource,
        NotificationCategory category
    ) {
        requireExistingUser(userId);
        if (category == null) {
            throw new BusinessRuleViolationException(
                "INVALID_NOTIFICATION_CATEGORY",
                "Notification category is required."
            );
        }
        String normalizedSource = normalizeEventSource(eventSource);
        Optional<NotificationPreferenceEntity> prefOpt =
            preferenceRepository.findByUser_IdAndEventSource(userId, normalizedSource);

        if (prefOpt.isEmpty()) {
            return new NotificationDeliveryEligibility(true, true, false, NotificationCategory.INFORMATIONAL);
        }

        NotificationPreferenceEntity pref = prefOpt.get();
        Instant nowUtc = utcClock.instant();
        boolean muted = isCurrentlyMuted(pref, nowUtc);
        NotificationCategory minSeverity = pref.getMinSeverity() != null
            ? pref.getMinSeverity()
            : NotificationCategory.INFORMATIONAL;
        boolean meetsSeverity = severityRank(category) >= severityRank(minSeverity);

        boolean inAppAllowed = !muted && meetsSeverity && Boolean.TRUE.equals(pref.getInAppEnabled());
        boolean websocketToastAllowed = inAppAllowed && Boolean.TRUE.equals(pref.getWebsocketToastEnabled());

        return new NotificationDeliveryEligibility(inAppAllowed, websocketToastAllowed, muted, minSeverity);
    }

    @Transactional(readOnly = true)
    public boolean isInAppEnabled(Long userId, String eventSource, NotificationCategory category) {
        return evaluateDelivery(userId, eventSource, category).inAppAllowed();
    }

    @Transactional(readOnly = true)
    public boolean isWebsocketToastEnabled(Long userId, String eventSource, NotificationCategory category) {
        return evaluateDelivery(userId, eventSource, category).websocketToastAllowed();
    }

    private NotificationPreferenceResponse upsertLocked(
        Long userId,
        String normalizedSource,
        NotificationPreferenceUpsertRequest request
    ) {
        // Lock the parent user row first to serialize per-user first-time inserts without InnoDB gap-lock deadlocks.
        if (userId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "User ID is required.");
        }
        UserEntity user = userRepository.findByIdForUpdate(userId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account was not found."));
        Optional<NotificationPreferenceEntity> existingOpt =
            preferenceRepository.findByUserIdAndEventSourceForUpdate(userId, normalizedSource);

        NotificationPreferenceEntity entity = existingOpt.orElseGet(() -> {
            NotificationPreferenceEntity created = new NotificationPreferenceEntity();
            created.setUser(user);
            created.setEventSource(normalizedSource);
            return created;
        });

        if (request.inAppEnabled() != null) {
            entity.setInAppEnabled(request.inAppEnabled());
        } else if (entity.getInAppEnabled() == null) {
            entity.setInAppEnabled(Boolean.TRUE);
        }

        if (request.websocketToastEnabled() != null) {
            entity.setWebsocketToastEnabled(request.websocketToastEnabled());
        } else if (entity.getWebsocketToastEnabled() == null) {
            entity.setWebsocketToastEnabled(Boolean.TRUE);
        }

        if (request.minSeverity() != null) {
            entity.setMinSeverity(request.minSeverity());
        } else if (entity.getMinSeverity() == null) {
            entity.setMinSeverity(NotificationCategory.INFORMATIONAL);
        }

        entity.setMuteUntilUtc(
            request.muteUntilUtc() != null ? request.muteUntilUtc().truncatedTo(ChronoUnit.MICROS) : null
        );

        NotificationPreferenceEntity saved = preferenceRepository.saveAndFlush(entity);
        return toResponse(saved, utcClock.instant());
    }

    private UserEntity requireExistingUser(Long userId) {
        if (userId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "User ID is required.");
        }
        return userRepository.findById(userId)
            .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account was not found."));
    }

    private static NotificationPreferenceResponse toResponse(NotificationPreferenceEntity pref, Instant nowUtc) {
        NotificationCategory minSeverity = pref.getMinSeverity() != null
            ? pref.getMinSeverity()
            : NotificationCategory.INFORMATIONAL;
        return new NotificationPreferenceResponse(
            pref.getEventSource(),
            Boolean.TRUE.equals(pref.getInAppEnabled()),
            Boolean.TRUE.equals(pref.getWebsocketToastEnabled()),
            minSeverity,
            pref.getMuteUntilUtc(),
            isCurrentlyMuted(pref, nowUtc),
            pref.getCreatedAtUtc(),
            pref.getUpdatedAtUtc()
        );
    }

    private static boolean isCurrentlyMuted(NotificationPreferenceEntity pref, Instant nowUtc) {
        return pref.getMuteUntilUtc() != null && pref.getMuteUntilUtc().isAfter(nowUtc);
    }

    private static int severityRank(NotificationCategory category) {
        return switch (category) {
            case CRITICAL -> 3;
            case WARNING -> 2;
            case INFORMATIONAL -> 1;
        };
    }

    static String normalizeEventSource(String eventSource) {
        if (eventSource == null || eventSource.isBlank()) {
            throw new BusinessRuleViolationException(
                "INVALID_EVENT_SOURCE",
                "Notification eventSource must not be blank."
            );
        }
        String normalized = eventSource.trim().toUpperCase(Locale.ROOT);
        if (normalized.length() > MAX_EVENT_SOURCE_LENGTH) {
            throw new BusinessRuleViolationException(
                "INVALID_EVENT_SOURCE",
                "Notification eventSource must not exceed " + MAX_EVENT_SOURCE_LENGTH + " characters."
            );
        }
        return normalized;
    }
}
