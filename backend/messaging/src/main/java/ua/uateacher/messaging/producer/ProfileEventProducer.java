package ua.uateacher.messaging.producer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.ConsentType;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Events of the profile module (ARCH-07 §7.1). Thin payloads: ids only, never the student's name (D-47). */
@Component
@RequiredArgsConstructor
public class ProfileEventProducer {
    private final OutboxPublisher outbox;

    public void studentOnboarded(
            UUID studentId, int grade, List<UUID> activeEnrollmentIds, List<String> pendingSubjectCodes) {
        outbox.event(
                MessageTypes.STUDENT_ONBOARDED,
                "Student",
                studentId,
                0,
                Map.of(
                        "studentId",
                        studentId.toString(),
                        "grade",
                        grade,
                        "activeEnrollmentIds",
                        activeEnrollmentIds.stream().map(UUID::toString).toList(),
                        "pendingSubjectCodes",
                        pendingSubjectCodes));
    }

    public void consentGranted(UUID studentId, UUID consentId, ConsentType type, String textVersion) {
        outbox.event(
                MessageTypes.CONSENT_GRANTED,
                "Consent",
                consentId,
                0,
                Map.of(
                        "studentId", studentId.toString(),
                        "consentId", consentId.toString(),
                        "consentType", type.name(),
                        "textVersion", textVersion));
    }
}
