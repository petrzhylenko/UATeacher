package ua.uateacher.messaging.producer;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Events about curriculum versions (ARCH-07 §8). Call inside the activating transaction. */
@Component
@RequiredArgsConstructor
public class CurriculumEventProducer {
    private static final String AGGREGATE = "CurriculumVersion";
    private final OutboxPublisher outbox;

    public void activated(UUID versionId, int aggregateVersion, UUID curriculumId, List<UUID> subjectIds) {
        outbox.event(
                MessageTypes.CURRICULUM_VERSION_ACTIVATED,
                AGGREGATE,
                versionId,
                aggregateVersion,
                Map.of(
                        "curriculumVersionId", versionId.toString(),
                        "curriculumId", curriculumId.toString(),
                        "subjectIds", subjectIds.stream().map(UUID::toString).toList()));
    }

    public void retired(UUID versionId, int aggregateVersion, UUID supersededBy) {
        outbox.event(
                MessageTypes.CURRICULUM_VERSION_RETIRED,
                AGGREGATE,
                versionId,
                aggregateVersion,
                Map.of("curriculumVersionId", versionId.toString(), "supersededBy", supersededBy.toString()));
    }
}
