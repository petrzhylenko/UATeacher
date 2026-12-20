package ua.uateacher.messaging.producer;

import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Jobs for document processing. Call inside the transaction that created or reset the version. */
@Component
@RequiredArgsConstructor
public class DocumentJobProducer {
    private final OutboxPublisher outbox;

    /** Parse and extract the version ({@code content.document.process}). */
    public void requestProcessing(UUID documentVersionId) {
        outbox.job(
                MessageTypes.DOCUMENT_PROCESS,
                "DocumentVersion",
                documentVersionId,
                Map.of("documentVersionId", documentVersionId.toString()));
    }
}
