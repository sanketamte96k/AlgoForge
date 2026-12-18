package com.algoforge.service.notification;

import com.algoforge.common.api.PagedData;
import com.algoforge.common.exception.BusinessRuleViolationException;
import com.algoforge.common.exception.ResourceNotFoundException;
import com.algoforge.common.exception.UnauthorizedOperationException;
import com.algoforge.common.persistence.UuidV7Generator;
import com.algoforge.entity.NotificationEntity;
import com.algoforge.entity.OrderEntity;
import com.algoforge.entity.OutboxEventEntity;
import com.algoforge.entity.PaperOrderEntity;
import com.algoforge.entity.PaperTradingSessionEntity;
import com.algoforge.entity.RiskEventEntity;
import com.algoforge.entity.StrategyVersionEntity;
import com.algoforge.entity.UserEntity;
import com.algoforge.enums.NotificationCategory;
import com.algoforge.enums.OutboxPublishStatus;
import com.algoforge.repository.NotificationRepository;
import com.algoforge.repository.OrderRepository;
import com.algoforge.repository.OutboxEventRepository;
import com.algoforge.repository.PaperOrderRepository;
import com.algoforge.repository.PaperTradingSessionRepository;
import com.algoforge.repository.RiskEventRepository;
import com.algoforge.repository.StrategyVersionRepository;
import com.algoforge.repository.UserRepository;
import com.algoforge.service.notification.NotificationTemplateService.ResolvedTemplate;
import com.algoforge.service.notification.dto.NotificationDtos.CreateNotificationCommand;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationResponse;
import com.algoforge.service.notification.dto.NotificationDtos.NotificationUnreadCountResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

/**
 * Authoritative persistence-first Notification Service supporting per-user
 * idempotency, live-vs-paper order mutual exclusion, atomic
 * {@code NOTIFICATION_DISPATCH} outbox enqueueing inside the business
 * transaction, strict user ownership enforcement, deterministic pagination,
 * pessimistic locking for state transitions, and soft deletion.
 */
@Service
public class NotificationService {

    public static final String AGGREGATE_NOTIFICATION_DISPATCH = "NOTIFICATION_DISPATCH";

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MARK_ALL_BATCH_SIZE = 100;
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;
    private static final int MAX_CORRELATION_ID_LENGTH = 64;
    private static final int MAX_EVENT_TYPE_LENGTH = 64;

    private final NotificationRepository notificationRepository;
    private final OutboxEventRepository outboxEventRepository;
    private final NotificationTemplateService templateService;
    private final UserRepository userRepository;
    private final StrategyVersionRepository strategyVersionRepository;
    private final OrderRepository orderRepository;
    private final PaperTradingSessionRepository paperTradingSessionRepository;
    private final PaperOrderRepository paperOrderRepository;
    private final RiskEventRepository riskEventRepository;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readOnlyTx;
    private final TransactionTemplate idempotentRecoveryReadTx;
    private final ObjectMapper objectMapper;
    private final Clock utcClock;

    public NotificationService(
            NotificationRepository notificationRepository,
            OutboxEventRepository outboxEventRepository,
            NotificationTemplateService templateService,
            UserRepository userRepository,
            StrategyVersionRepository strategyVersionRepository,
            OrderRepository orderRepository,
            PaperTradingSessionRepository paperTradingSessionRepository,
            PaperOrderRepository paperOrderRepository,
            RiskEventRepository riskEventRepository,
            PlatformTransactionManager transactionManager,
            ObjectMapper objectMapper,
            Clock utcClock
    ) {
        this.notificationRepository = notificationRepository;
        this.outboxEventRepository = outboxEventRepository;
        this.templateService = templateService;
        this.userRepository = userRepository;
        this.strategyVersionRepository = strategyVersionRepository;
        this.orderRepository = orderRepository;
        this.paperTradingSessionRepository = paperTradingSessionRepository;
        this.paperOrderRepository = paperOrderRepository;
        this.riskEventRepository = riskEventRepository;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx = new TransactionTemplate(transactionManager);
        this.readOnlyTx.setReadOnly(true);
        this.idempotentRecoveryReadTx = new TransactionTemplate(transactionManager);
        this.idempotentRecoveryReadTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.idempotentRecoveryReadTx.setReadOnly(true);
        this.objectMapper = objectMapper;
        this.utcClock = utcClock;
    }

    public NotificationResponse createNotification(CreateNotificationCommand command) {
        if (command == null) {
            throw new BusinessRuleViolationException(
                    "INVALID_NOTIFICATION_COMMAND",
                    "Notification creation command is required."
            );
        }
        Long recipientUserId = command.recipientUserId();
        if (recipientUserId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "Recipient userId is required.");
        }
        String normalizedEventSource = NotificationPreferenceService.normalizeEventSource(command.eventSource());
        String normalizedIdempKey = normalizeIdempotencyKey(command.idempotencyKey());
        validateOrderReferenceMutualExclusion(command);

        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return persistOrGetInCurrentTransaction(
                    command,
                    recipientUserId,
                    normalizedEventSource,
                    normalizedIdempKey
            );
        }

        if (normalizedIdempKey != null) {
            Optional<NotificationResponse> existing = readOnlyTx.execute(status
                    -> notificationRepository.findByUser_IdAndIdempotencyKey(recipientUserId, normalizedIdempKey)
                            .map(NotificationService::toResponse)
            );
            if (existing != null && existing.isPresent()) {
                return existing.get();
            }
        }

        try {
            return writeTx.execute(status
                    -> persistOrGetInCurrentTransaction(command, recipientUserId, normalizedEventSource, normalizedIdempKey)
            );
        } catch (DataIntegrityViolationException ex) {
            if (normalizedIdempKey != null) {
                Optional<NotificationResponse> winner = idempotentRecoveryReadTx.execute(status
                        -> notificationRepository.findByUser_IdAndIdempotencyKey(recipientUserId, normalizedIdempKey)
                                .map(NotificationService::toResponse)
                );
                if (winner != null && winner.isPresent()) {
                    return winner.get();
                }
            }
            throw ex;
        }
    }

    private NotificationResponse persistOrGetInCurrentTransaction(
            CreateNotificationCommand command,
            Long recipientUserId,
            String normalizedEventSource,
            String normalizedIdempKey
    ) {
        if (normalizedIdempKey != null) {
            Optional<NotificationEntity> existing = notificationRepository.findByUser_IdAndIdempotencyKey(
                    recipientUserId,
                    normalizedIdempKey
            );
            if (existing.isPresent()) {
                return toResponse(existing.get());
            }
        }
        return persistNewNotification(command, recipientUserId, normalizedEventSource, normalizedIdempKey);
    }

    @Transactional(readOnly = true)
    public PagedData<NotificationResponse> getUserFeed(
            Long actorUserId,
            Boolean isReadFilter,
            NotificationCategory categoryFilter,
            Pageable pageable
    ) {
        requireExistingUser(actorUserId);
        Pageable bounded = normalizePageable(pageable);
        Page<NotificationEntity> page = notificationRepository.findActiveFeedByUser(
                actorUserId,
                isReadFilter,
                categoryFilter,
                bounded
        );
        return PagedData.fromPage(page, NotificationService::toResponse);
    }

    @Transactional(readOnly = true)
    public NotificationUnreadCountResponse getUnreadCount(Long actorUserId) {
        requireExistingUser(actorUserId);
        long count = notificationRepository.countByUser_IdAndDeletedAtUtcIsNullAndIsReadFalse(actorUserId);
        return new NotificationUnreadCountResponse(count);
    }

    @Transactional(readOnly = true)
    public NotificationResponse getNotificationDetail(Long actorUserId, UUID notificationUuid) {
        NotificationEntity entity = requireOwnedActiveNotification(actorUserId, notificationUuid, false);
        return toResponse(entity);
    }

    @Transactional
    public NotificationResponse markAsRead(Long actorUserId, UUID notificationUuid) {
        NotificationEntity entity = requireOwnedActiveNotification(actorUserId, notificationUuid, true);
        if (!Boolean.TRUE.equals(entity.getIsRead())) {
            entity.setIsRead(Boolean.TRUE);
            entity.setReadAtUtc(nowUtcMicros());
            entity = notificationRepository.saveAndFlush(entity);
        }
        return toResponse(entity);
    }

    @Transactional
    public int markAllAsRead(Long actorUserId) {
        requireExistingUser(actorUserId);
        Instant nowUtc = nowUtcMicros();
        int totalMarked = 0;

        while (true) {
            Slice<NotificationEntity> unreadSlice = notificationRepository.findUnreadActiveSliceByUserIdForUpdate(
                    actorUserId,
                    PageRequest.of(0, MARK_ALL_BATCH_SIZE)
            );
            if (unreadSlice.isEmpty()) {
                break;
            }
            for (NotificationEntity notification : unreadSlice.getContent()) {
                notification.setIsRead(Boolean.TRUE);
                notification.setReadAtUtc(nowUtc);
                totalMarked++;
            }
            notificationRepository.saveAllAndFlush(unreadSlice.getContent());
        }
        return totalMarked;
    }

    @Transactional
    public NotificationResponse softDelete(Long actorUserId, UUID notificationUuid) {
        if (actorUserId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "Actor userId is required.");
        }
        if (notificationUuid == null) {
            throw new BusinessRuleViolationException("INVALID_NOTIFICATION_UUID", "Notification UUID is required.");
        }
        NotificationEntity entity = notificationRepository.findByExternalUuidForUpdate(notificationUuid)
                .orElseThrow(() -> new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notification was not found."));
        enforceOwnership(entity, actorUserId);

        if (entity.getDeletedAtUtc() == null) {
            entity.setDeletedAtUtc(nowUtcMicros());
            entity = notificationRepository.saveAndFlush(entity);
        }
        return toResponse(entity);
    }

    private Instant nowUtcMicros() {
        return utcClock.instant().truncatedTo(ChronoUnit.MICROS);
    }

    private NotificationResponse persistNewNotification(
            CreateNotificationCommand command,
            Long recipientUserId,
            String normalizedEventSource,
            String normalizedIdempKey
    ) {
        UserEntity recipient = requireExistingUser(recipientUserId);
        StrategyVersionEntity strategyVersion = resolveStrategyVersion(command.strategyVersionUuid());
        OrderEntity liveOrder = resolveLiveOrder(command.liveOrderUuid());
        PaperTradingSessionEntity paperSession = resolvePaperSession(command.paperTradingSessionUuid());
        PaperOrderEntity paperOrder = resolvePaperOrder(command.paperOrderUuid());
        RiskEventEntity riskEvent = resolveRiskEvent(command.riskEventUuid());

        if (paperOrder != null
                && paperSession != null
                && !paperOrder.getPaperTradingSession().getId().equals(paperSession.getId())) {
            throw new BusinessRuleViolationException(
                    "PAPER_ORDER_SESSION_MISMATCH",
                    "Paper order does not belong to the specified paper trading session."
            );
        }

        ResolvedTemplate rendered = templateService.resolveAndRender(
                command.templateCode(),
                command.categoryOverride(),
                command.titleOverride(),
                command.messageOverride(),
                command.templateParameters()
        );

        NotificationEntity entity = new NotificationEntity();
        entity.setExternalUuid(UuidV7Generator.generate());
        entity.setUser(recipient);
        entity.setNotificationTemplate(rendered.templateEntity());
        entity.setStrategyVersion(strategyVersion);
        entity.setOrder(liveOrder);
        entity.setPaperTradingSession(paperSession);
        entity.setPaperOrder(paperOrder);
        entity.setRiskEvent(riskEvent);
        entity.setCategory(rendered.content().category());
        entity.setEventSource(normalizedEventSource);
        entity.setTitle(rendered.content().title());
        entity.setMessage(rendered.content().message());
        entity.setMetadataJson(serializeMetadata(command.metadata()));
        entity.setIsRead(Boolean.FALSE);
        entity.setCorrelationId(normalizeCorrelationId(command.correlationId()));
        entity.setIdempotencyKey(normalizedIdempKey);

        NotificationEntity saved = notificationRepository.saveAndFlush(entity);
        persistNotificationDispatchOutbox(saved, rendered.content().templateCode(), recipientUserId, normalizedIdempKey);
        return toResponse(saved);
    }

    private void persistNotificationDispatchOutbox(
            NotificationEntity saved,
            String templateCode,
            Long recipientUserId,
            String normalizedIdempKey
    ) {
        String outboxKey = buildOutboxIdempotencyKey(recipientUserId, normalizedIdempKey, saved.getExternalUuid());
        if (outboxEventRepository.findByIdempotencyKey(outboxKey).isPresent()) {
            return;
        }

        OutboxEventEntity outbox = new OutboxEventEntity();
        outbox.setAggregateType(AGGREGATE_NOTIFICATION_DISPATCH);
        outbox.setAggregateId(saved.getId());
        outbox.setEventType(resolveOutboxEventType(templateCode, saved.getEventSource()));
        outbox.setIdempotencyKey(outboxKey);
        outbox.setCorrelationId(saved.getCorrelationId());
        outbox.setPublishStatus(OutboxPublishStatus.PENDING);
        outbox.setRetryCount((byte) 0);
        outbox.setPayloadJson(serializeDispatchPayload(saved, templateCode));
        outboxEventRepository.saveAndFlush(outbox);
    }

    private String serializeDispatchPayload(NotificationEntity saved, String templateCode) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("notificationId", saved.getId());
        payload.put("notificationUuid", saved.getExternalUuid().toString());
        payload.put("userId", saved.getUser().getId());
        payload.put("userExternalUuid", saved.getUser().getExternalUuid().toString());
        payload.put("eventSource", saved.getEventSource());
        payload.put("category", saved.getCategory().name());
        payload.put("title", saved.getTitle());
        payload.put("correlationId", saved.getCorrelationId());
        if (templateCode != null) {
            payload.put("templateCode", templateCode);
        }
        if (saved.getStrategyVersion() != null) {
            payload.put("strategyVersionUuid", saved.getStrategyVersion().getExternalUuid().toString());
        }
        if (saved.getOrder() != null) {
            payload.put("orderUuid", saved.getOrder().getExternalUuid().toString());
        }
        if (saved.getPaperTradingSession() != null) {
            payload.put("paperTradingSessionUuid", saved.getPaperTradingSession().getExternalUuid().toString());
        }
        if (saved.getPaperOrder() != null) {
            payload.put("paperOrderUuid", saved.getPaperOrder().getExternalUuid().toString());
        }
        if (saved.getRiskEvent() != null) {
            payload.put("riskEventUuid", saved.getRiskEvent().getExternalUuid().toString());
        }
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JacksonException ex) {
            throw new IllegalStateException("Failed to serialize notification dispatch outbox payload.", ex);
        }
    }

    private static String resolveOutboxEventType(String templateCode, String eventSource) {
        String candidate = (templateCode != null && !templateCode.isBlank())
                ? templateCode.trim()
                : eventSource + "_NOTIFICATION";
        return candidate.length() <= MAX_EVENT_TYPE_LENGTH
                ? candidate
                : candidate.substring(0, MAX_EVENT_TYPE_LENGTH);
    }

    private static String buildOutboxIdempotencyKey(
            Long recipientUserId,
            String normalizedIdempKey,
            UUID notificationUuid
    ) {
        if (normalizedIdempKey == null) {
            return "nd:" + notificationUuid;
        }
        String direct = "nd:" + recipientUserId + ":" + normalizedIdempKey;
        if (direct.length() <= MAX_IDEMPOTENCY_KEY_LENGTH) {
            return direct;
        }
        return "nd:" + recipientUserId + ":" + sha256Hex(normalizedIdempKey).substring(0, 64);
    }

    private static String sha256Hex(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm unavailable.", ex);
        }
    }

    private NotificationEntity requireOwnedActiveNotification(
            Long actorUserId,
            UUID notificationUuid,
            boolean lockForUpdate
    ) {
        if (actorUserId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "Actor userId is required.");
        }
        if (notificationUuid == null) {
            throw new BusinessRuleViolationException("INVALID_NOTIFICATION_UUID", "Notification UUID is required.");
        }
        NotificationEntity entity = (lockForUpdate
                ? notificationRepository.findByExternalUuidForUpdate(notificationUuid)
                : notificationRepository.findByExternalUuid(notificationUuid))
                .orElseThrow(() -> new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notification was not found."));
        enforceOwnership(entity, actorUserId);
        if (entity.getDeletedAtUtc() != null) {
            throw new ResourceNotFoundException("NOTIFICATION_NOT_FOUND", "Notification was not found.");
        }
        return entity;
    }

    private static void enforceOwnership(NotificationEntity entity, Long actorUserId) {
        if (!entity.getUser().getId().equals(actorUserId)) {
            throw new UnauthorizedOperationException(
                    "NOTIFICATION_OWNERSHIP_DENIED",
                    "You do not have permission to access this notification."
            );
        }
    }

    private UserEntity requireExistingUser(Long userId) {
        if (userId == null) {
            throw new BusinessRuleViolationException("INVALID_USER_ID", "User ID is required.");
        }
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("USER_NOT_FOUND", "User account was not found."));
    }

    private StrategyVersionEntity resolveStrategyVersion(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return strategyVersionRepository.findByExternalUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Strategy version was not found."));
    }

    private OrderEntity resolveLiveOrder(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return orderRepository.findByExternalUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Order was not found."));
    }

    private PaperTradingSessionEntity resolvePaperSession(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return paperTradingSessionRepository.findByExternalUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper trading session was not found."));
    }

    private PaperOrderEntity resolvePaperOrder(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return paperOrderRepository.findByExternalUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Paper order was not found."));
    }

    private RiskEventEntity resolveRiskEvent(UUID uuid) {
        if (uuid == null) {
            return null;
        }
        return riskEventRepository.findByExternalUuid(uuid)
                .orElseThrow(() -> new ResourceNotFoundException("Risk event was not found."));
    }

    private static void validateOrderReferenceMutualExclusion(CreateNotificationCommand command) {
        if (command.liveOrderUuid() != null
                && (command.paperOrderUuid() != null || command.paperTradingSessionUuid() != null)) {
            throw new BusinessRuleViolationException(
                    "CONFLICTING_ORDER_REFERENCE",
                    "A notification cannot reference both a live order and a paper-trading order or session."
            );
        }
    }

    private String serializeMetadata(Map<String, ?> metadata) {
        if (metadata == null || metadata.isEmpty()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(metadata);
        } catch (JacksonException ex) {
            throw new BusinessRuleViolationException(
                    "INVALID_NOTIFICATION_METADATA",
                    "Notification metadata could not be serialized to JSON."
            );
        }
    }

    private static String normalizeIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return null;
        }
        String trimmed = idempotencyKey.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new BusinessRuleViolationException(
                    "INVALID_IDEMPOTENCY_KEY",
                    "Notification idempotencyKey must not exceed " + MAX_IDEMPOTENCY_KEY_LENGTH + " characters."
            );
        }
        return trimmed;
    }

    private static String normalizeCorrelationId(String correlationId) {
        String candidate = correlationId;
        if (candidate == null || candidate.isBlank()) {
            candidate = MDC.get("correlationId");
        }
        if (candidate == null || candidate.isBlank()) {
            candidate = UuidV7Generator.generate().toString();
        }
        String trimmed = candidate.trim();
        return trimmed.length() <= MAX_CORRELATION_ID_LENGTH
                ? trimmed
                : trimmed.substring(0, MAX_CORRELATION_ID_LENGTH);
    }

    private static Pageable normalizePageable(Pageable pageable) {
        if (pageable == null || pageable.isUnpaged()) {
            return PageRequest.of(0, DEFAULT_PAGE_SIZE);
        }
        int page = Math.max(0, pageable.getPageNumber());
        int size = Math.min(MAX_PAGE_SIZE, Math.max(1, pageable.getPageSize()));
        return PageRequest.of(page, size);
    }

    static NotificationResponse toResponse(NotificationEntity entity) {
        return new NotificationResponse(
                entity.getExternalUuid(),
                entity.getUser().getExternalUuid(),
                entity.getNotificationTemplate() != null ? entity.getNotificationTemplate().getTemplateCode() : null,
                entity.getCategory(),
                entity.getEventSource(),
                entity.getTitle(),
                entity.getMessage(),
                entity.getMetadataJson(),
                Boolean.TRUE.equals(entity.getIsRead()),
                entity.getReadAtUtc(),
                entity.getDeletedAtUtc(),
                entity.getIdempotencyKey(),
                entity.getCorrelationId(),
                entity.getStrategyVersion() != null ? entity.getStrategyVersion().getExternalUuid() : null,
                entity.getOrder() != null ? entity.getOrder().getExternalUuid() : null,
                entity.getPaperTradingSession() != null ? entity.getPaperTradingSession().getExternalUuid() : null,
                entity.getPaperOrder() != null ? entity.getPaperOrder().getExternalUuid() : null,
                entity.getRiskEvent() != null ? entity.getRiskEvent().getExternalUuid() : null,
                entity.getCreatedAtUtc()
        );
    }
}
