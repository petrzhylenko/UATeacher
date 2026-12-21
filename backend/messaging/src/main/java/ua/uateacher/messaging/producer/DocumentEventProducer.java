package ua.uateacher.messaging.producer;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.Builder;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Events about document versions (ARCH-07 §8). Call inside the transaction that changed the status. */
@Component
@RequiredArgsConstructor
public class DocumentEventProducer {
    private static final String AGGREGATE = "DocumentVersion";
    private final OutboxPublisher outbox;

    public void processed(
            UUID documentId, UUID versionId, int aggregateVersion, String docType, int pageCount, int proposals) {
        outbox.event(
                MessageTypes.DOCUMENT_VERSION_PROCESSED,
                AGGREGATE,
                versionId,
                aggregateVersion,
                Map.of(
                        "documentId", documentId.toString(),
                        "documentVersionId", versionId.toString(),
                        "docType", docType,
                        "pageCount", pageCount,
                        "proposalCount", proposals));
    }

    public void failed(UUID versionId, int aggregateVersion, String reason) {
        outbox.event(
                MessageTypes.DOCUMENT_VERSION_FAILED,
                AGGREGATE,
                versionId,
                aggregateVersion,
                Map.of("documentVersionId", versionId.toString(), "reason", reason));
    }

    @Builder
    public record Activated(
            UUID documentId,
            UUID versionId,
            int aggregateVersion,
            String docType,
            int appliedProposals,
            int materialsCreated,
            UUID subjectId,
            UUID curriculumVersionId) {}

    public void activated(Activated a) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("documentId", a.documentId().toString());
        payload.put("documentVersionId", a.versionId().toString());
        payload.put("docType", a.docType());
        payload.put("appliedProposals", a.appliedProposals());
        payload.put("materialsCreated", a.materialsCreated());
        if (Objects.nonNull(a.subjectId()))
            payload.put("subjectId", a.subjectId().toString());
        if (Objects.nonNull(a.curriculumVersionId()))
            payload.put("curriculumVersionId", a.curriculumVersionId().toString());
        outbox.event(MessageTypes.DOCUMENT_VERSION_ACTIVATED, AGGREGATE, a.versionId(), a.aggregateVersion(), payload);
    }
}
