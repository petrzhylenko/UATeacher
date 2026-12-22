package ua.uateacher.messaging.producer;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Diagnostic jobs and events (S-07.6); no names or answers (D-47). Call inside the transaction that changes the session. */
@Component
@RequiredArgsConstructor
public class DiagnosticEventProducer {
    private final OutboxPublisher outbox;

    /** {@code assessment.diagnosticItem.generate}: write the session's next item. */
    public void requestItem(UUID sessionId) {
        outbox.job(
                MessageTypes.DIAGNOSTIC_ITEM_GENERATE,
                "DiagnosticSession",
                sessionId,
                Map.of("diagnosticSessionId", sessionId.toString()));
    }

    /** {@code assessment.diagnostic.completed} (ARCH-07 §7.4). */
    public void completed(
            UUID sessionId,
            int aggregateVersion,
            UUID studentId,
            String subjectCode,
            UUID enrollmentId,
            int itemsAnswered) {
        outbox.event(
                MessageTypes.DIAGNOSTIC_COMPLETED,
                "DiagnosticSession",
                sessionId,
                aggregateVersion,
                Map.of(
                        "diagnosticSessionId", sessionId.toString(),
                        "studentId", studentId.toString(),
                        "subjectCode", subjectCode,
                        "enrollmentId", enrollmentId.toString(),
                        "itemsAnswered", itemsAnswered));
    }
}
