package ua.uateacher.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;
import ua.uateacher.common.domain.BindingStatus;
import ua.uateacher.common.domain.Channel;
import ua.uateacher.common.domain.NotificationStatus;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.NotificationResponse;
import ua.uateacher.integration.telegram.TelegramClient;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.persistence.jpa.entity.ChannelBinding;
import ua.uateacher.persistence.jpa.entity.Notification;
import ua.uateacher.persistence.jpa.repository.ChannelBindingRepository;
import ua.uateacher.persistence.jpa.repository.LearningTaskRepository;
import ua.uateacher.persistence.jpa.repository.NotificationRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.service.NotificationService;
import ua.uateacher.service.support.ParentTexts;

/**
 * Notifications (S-18.1): one row per verified binding and dedup key, so a redelivered event or a rerun job sends
 * nothing twice; the sender retries transient Telegram failures with backoff (30 s, 1, 2, 4, 8 min) and gives up after
 * {@value #MAX_ATTEMPTS} attempts or at once on a permanent error (bot blocked, chat gone).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class NotificationServiceImpl implements NotificationService {
    static final int MAX_ATTEMPTS = 6;
    static final int BATCH = 20;
    private static final JsonMapper JSON = JsonMapper.shared();

    private final NotificationRepository notifications;
    private final ChannelBindingRepository bindings;
    private final StudentRepository students;
    private final LearningTaskRepository tasks;
    private final ObjectProvider<TelegramClient> telegram;
    private final TransactionTemplate tx;
    private final Clock clock;

    @Override
    @Transactional
    public int notifyHousehold(
            UUID householdId,
            NotificationType type,
            String dedupRef,
            Map<String, ?> payload,
            String body,
            UUID exceptParentId) {
        Instant now = clock.instant();
        int queued = 0;
        for (ChannelBinding b :
                bindings.findByHouseholdIdAndStatusOrderByCreatedAt(householdId, BindingStatus.VERIFIED)) {
            if (b.getParentId().equals(exceptParentId)) continue;
            String key = type.name() + ":" + dedupRef + ":" + b.getId();
            if (notifications.existsByDedupKey(key)) continue;
            notifications.save(Notification.builder()
                    .id(Ids.next())
                    .householdId(householdId)
                    .recipientParentId(b.getParentId())
                    .bindingId(b.getId())
                    .channel(Channel.TELEGRAM)
                    .notificationType(type)
                    .payload(JSON.valueToTree(payload))
                    .body(ParentTexts.truncate(body))
                    .dedupKey(key)
                    .status(NotificationStatus.PENDING)
                    .nextAttemptAt(now)
                    .createdAt(now)
                    .build());
            queued++;
        }
        if (queued > 0) log.info("{} notification(s) {} queued for household {}", queued, type, householdId);
        return queued;
    }

    @Override
    @Transactional
    public void onEvent(UUID messageId, String type, UUID householdId, Map<String, Object> payload) {
        if (Objects.isNull(householdId)) return;
        switch (type) {
            case MessageTypes.DOCUMENT_VERSION_PROCESSED -> {
                int proposals = ((Number) payload.getOrDefault("proposalCount", 0)).intValue();
                notifyHousehold(
                        householdId,
                        NotificationType.CONTENT_REVIEW_WAITING,
                        String.valueOf(payload.get("documentVersionId")),
                        Map.of("documentVersionId", payload.get("documentVersionId"), "proposalCount", proposals),
                        ParentTexts.contentReview(proposals),
                        null);
            }
            case MessageTypes.EVALUATION_INCONCLUSIVE -> {
                UUID studentId = UUID.fromString((String) payload.get("studentId"));
                UUID taskId = UUID.fromString((String) payload.get("taskId"));
                String reason = (String) payload.get("reason");
                notifyHousehold(
                        householdId,
                        NotificationType.EVALUATION_INCONCLUSIVE,
                        String.valueOf(payload.get("evaluationId")),
                        Map.of(
                                "evaluationId",
                                payload.get("evaluationId"),
                                "taskId",
                                taskId.toString(),
                                "reason",
                                reason),
                        ParentTexts.evaluationInconclusive(firstName(studentId), title(taskId), reason),
                        null);
            }
            case MessageTypes.TASK_STATUS_CHANGED -> {
                if (!"BLOCKED".equals(payload.get("to"))) return;
                UUID studentId = UUID.fromString((String) payload.get("studentId"));
                UUID taskId = UUID.fromString((String) payload.get("taskId"));
                notifyHousehold(
                        householdId,
                        NotificationType.TASK_BLOCKED,
                        messageId.toString(),
                        Map.of("taskId", taskId.toString(), "reason", String.valueOf(payload.get("reason"))),
                        ParentTexts.taskBlocked(firstName(studentId), title(taskId)),
                        null);
            }
            default -> log.debug("Message {} of type {} is not a parent notification", messageId, type);
        }
    }

    private String firstName(UUID studentId) {
        return students.findById(studentId).map(s -> s.getFirstName()).orElse("Учень");
    }

    private String title(UUID taskId) {
        return tasks.findById(taskId).map(t -> t.getTitleUk()).orElse("завдання");
    }

    // ------------------------------------------------------------------ sending

    @Override
    public int sendDue() {
        TelegramClient client = telegram.getIfAvailable();
        if (Objects.isNull(client)) return 0;
        int sent = 0;
        while (true) {
            Integer batch = tx.execute(t -> sendBatch(client));
            if (Objects.isNull(batch) || batch < 0) break;
            sent += batch;
        }
        return sent;
    }

    /** Sent count of one batch, or -1 when nothing was due. Rows stay locked (SKIP LOCKED) while they are sent. */
    private int sendBatch(TelegramClient client) {
        Instant now = clock.instant();
        List<Notification> due = notifications.lockDue(now, BATCH);
        if (due.isEmpty()) return -1;
        int sent = 0;
        for (Notification n : due) {
            ChannelBinding b = n.getBinding();
            if (b.getStatus() != BindingStatus.VERIFIED) {
                n.setStatus(NotificationStatus.CANCELLED);
                continue;
            }
            n.setAttempts(n.getAttempts() + 1);
            try {
                client.sendMessage(b.getChatId(), n.getBody());
                n.setStatus(NotificationStatus.SENT);
                n.setSentAt(clock.instant());
                n.setLastError(null);
                sent++;
            } catch (RuntimeException e) {
                boolean retryable = !(e instanceof TelegramClient.TelegramException te) || te.retryable();
                n.setLastError(
                        Objects.requireNonNullElse(e.getMessage(), e.getClass().getSimpleName()));
                if (!retryable || n.getAttempts() >= MAX_ATTEMPTS) {
                    n.setStatus(NotificationStatus.FAILED);
                    log.warn(
                            "Notification {} failed after {} attempt(s): {}",
                            n.getId(),
                            n.getAttempts(),
                            e.getMessage());
                } else {
                    n.setNextAttemptAt(now.plus(backoff(n.getAttempts())));
                    log.info("Notification {} will be retried: {}", n.getId(), e.getMessage());
                }
            }
        }
        notifications.saveAll(due);
        return sent;
    }

    static Duration backoff(int attempts) {
        return Duration.ofSeconds(30L << Math.min(attempts - 1, 6));
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificationResponse> list(Integer limit) {
        int n = Objects.requireNonNullElse(limit, 50);
        return notifications.findByHouseholdIdOrderByCreatedAtDesc(RequestContext.householdId(), Limit.of(n)).stream()
                .map(x -> new NotificationResponse(
                        x.getId(),
                        x.getNotificationType(),
                        x.getStatus(),
                        x.getBinding().getParent().getDisplayName(),
                        x.getBody(),
                        x.getAttempts(),
                        x.getCreatedAt(),
                        x.getSentAt(),
                        x.getLastError()))
                .toList();
    }
}
