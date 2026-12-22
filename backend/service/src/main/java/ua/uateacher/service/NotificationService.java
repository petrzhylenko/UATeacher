package ua.uateacher.service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import ua.uateacher.common.domain.NotificationType;
import ua.uateacher.contract.model.NotificationResponse;

/** Parent notifications: queued once per verified binding and key, sent with retries (S-18.1). */
public interface NotificationService {
    /**
     * Queues {@code body} for every verified binding of the household (except {@code exceptParentId}'s, if given), in
     * the caller's transaction; a key already queued is skipped. Returns how many were queued.
     */
    int notifyHousehold(
            UUID householdId,
            NotificationType type,
            String dedupRef,
            Map<String, ?> payload,
            String body,
            UUID exceptParentId);

    /** Events that parents hear about: content to review, an inconclusive evaluation, a blocked task. */
    void onEvent(UUID messageId, String type, UUID householdId, Map<String, Object> payload);

    /** Sends the due notifications; returns how many were sent. */
    int sendDue();

    List<NotificationResponse> list(Integer limit);
}
