package ua.uateacher.api.listener;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.DocumentProcessingService;

/** Consumes {@code content.document.process} jobs; the work itself runs on the processing workers (D-86). */
@Component
@RequiredArgsConstructor
@Slf4j
public class DocumentProcessingListener {
    private final DocumentProcessingService processing;

    @RabbitListener(queues = Topology.DOCUMENT_PROCESS_QUEUE)
    public void onProcessJob(IntegrationMessage message) {
        UUID versionId = message.payloadId("documentVersionId");
        log.info(
                "Job {} {} received for version {} (correlation {})",
                message.id(),
                message.type(),
                versionId,
                message.correlationId());
        MessageContext.runAs(message, () -> processing.start(message.id(), versionId));
    }
}
