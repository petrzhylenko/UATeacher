package ua.uateacher.api.listener;

import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.DiagnosticService;

/** Writes diagnostic items, and opens a diagnostic when an enrollment starts (D-73). */
@Component
@RequiredArgsConstructor
@Slf4j
public class DiagnosticListener {
    private final DiagnosticService diagnostics;

    @RabbitListener(queues = Topology.DIAGNOSTIC_GENERATE_QUEUE)
    public void onGenerate(IntegrationMessage message) {
        UUID sessionId = message.payloadId("diagnosticSessionId");
        if (Objects.isNull(sessionId)) return;
        log.debug("Job {} {} for diagnostic session {}", message.id(), message.type(), sessionId);
        MessageContext.runAs(message, () -> diagnostics.onGenerate(message.id(), sessionId));
    }

    @RabbitListener(queues = Topology.ASSESSMENT_ENROLLMENT_QUEUE)
    public void onEnrollmentChanged(IntegrationMessage message) {
        UUID enrollmentId = message.payloadId("enrollmentId");
        if (Objects.isNull(enrollmentId)) return;
        MessageContext.runAs(
                message,
                () -> diagnostics.onEnrollmentChanged(
                        message.id(),
                        enrollmentId,
                        String.valueOf(message.payload().get("change"))));
    }
}
