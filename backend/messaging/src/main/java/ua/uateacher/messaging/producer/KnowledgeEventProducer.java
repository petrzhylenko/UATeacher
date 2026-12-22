package ua.uateacher.messaging.producer;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/**
 * Knowledge's events (ARCH-07 §5): mastery changed, gap detected, competency decaying. Ids, levels and numbers only, no
 * names (D-47). Call inside the transaction that writes the projection (K2).
 */
@Component
@RequiredArgsConstructor
public class KnowledgeEventProducer {
    private final OutboxPublisher outbox;

    public record Change(
            UUID studentId,
            UUID competencyId,
            String subjectCode,
            String fromLevel,
            String toLevel,
            BigDecimal masteryScore,
            BigDecimal confidence,
            boolean decaying,
            String algorithmVersion) {}

    public void masteryChanged(Change c) {
        Map<String, Object> p = base(c.studentId(), c.competencyId(), c.subjectCode());
        p.put("fromLevel", c.fromLevel());
        p.put("toLevel", c.toLevel());
        p.put("masteryScore", c.masteryScore());
        p.put("confidence", c.confidence());
        p.put("decaying", c.decaying());
        p.put("algorithmVersion", c.algorithmVersion());
        outbox.event(MessageTypes.MASTERY_CHANGED, "StudentCompetency", c.studentId(), null, p);
    }

    public void gapDetected(Change c, List<UUID> isPrerequisiteOf) {
        Map<String, Object> p = base(c.studentId(), c.competencyId(), c.subjectCode());
        p.put("masteryScore", c.masteryScore());
        p.put("confidence", c.confidence());
        p.put("isPrerequisiteOf", isPrerequisiteOf.stream().map(UUID::toString).toList());
        outbox.event(MessageTypes.GAP_DETECTED, "StudentCompetency", c.studentId(), null, p);
    }

    public void decaying(UUID studentId, UUID competencyId, String subjectCode, BigDecimal retention, String level) {
        Map<String, Object> p = base(studentId, competencyId, subjectCode);
        p.put("retention", retention);
        p.put("level", level);
        outbox.event(MessageTypes.COMPETENCY_DECAYING, "StudentCompetency", studentId, null, p);
    }

    public void overrideCreated(UUID overrideId, UUID studentId, UUID competencyId, UUID parentId) {
        Map<String, Object> p = new HashMap<>();
        p.put("overrideId", overrideId.toString());
        p.put("studentId", studentId.toString());
        p.put("competencyId", competencyId.toString());
        p.put("parentId", parentId.toString());
        outbox.event(MessageTypes.GATING_OVERRIDE_CREATED, "GatingOverride", overrideId, null, p);
    }

    private static Map<String, Object> base(UUID studentId, UUID competencyId, String subjectCode) {
        Map<String, Object> p = new HashMap<>();
        p.put("studentId", studentId.toString());
        p.put("competencyId", competencyId.toString());
        if (Objects.nonNull(subjectCode)) p.put("subjectCode", subjectCode);
        return p;
    }
}
