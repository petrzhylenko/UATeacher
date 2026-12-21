package ua.uateacher.messaging.producer;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** {@code curriculum.enrollment.changed} (ARCH-07 §7.2); diagnostics start only from {@code STARTED} (D-73). */
@Component
@RequiredArgsConstructor
public class EnrollmentEventProducer {
    public enum Change {
        PENDING_CREATED,
        PENDING_CANCELLED,
        STARTED,
        ENDED
    }

    private final OutboxPublisher outbox;

    /** @param curriculumVersionId null for the {@code PENDING_*} changes */
    public void changed(
            UUID enrollmentId,
            int aggregateVersion,
            UUID studentId,
            String subjectCode,
            UUID curriculumVersionId,
            int grade,
            Change change) {
        Map<String, Object> payload = new HashMap<>();
        payload.put("enrollmentId", enrollmentId.toString());
        payload.put("studentId", studentId.toString());
        payload.put("subjectCode", subjectCode);
        payload.put("grade", grade);
        payload.put("change", change.name());
        if (Objects.nonNull(curriculumVersionId)) payload.put("curriculumVersionId", curriculumVersionId.toString());
        outbox.event(MessageTypes.ENROLLMENT_CHANGED, "Enrollment", enrollmentId, aggregateVersion, payload);
    }
}
