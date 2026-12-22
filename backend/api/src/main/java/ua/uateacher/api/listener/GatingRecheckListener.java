package ua.uateacher.api.listener;

import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.TaskGatingService;

/** Re-checks gated tasks when a competency becomes proficient or the parent grants an override (ARCH-01 §5.3). */
@Component
@RequiredArgsConstructor
@Slf4j
public class GatingRecheckListener {
    private static final Set<String> MET = Set.of("PROFICIENT", "MASTERED");
    private final TaskGatingService gating;

    @RabbitListener(queues = Topology.WORK_GATING_QUEUE)
    public void onKnowledgeEvent(IntegrationMessage message) {
        UUID studentId = message.payloadId("studentId");
        if (Objects.isNull(studentId)) return;
        if (MessageTypes.MASTERY_CHANGED.equals(message.type())
                && !MET.contains(String.valueOf(message.payload().get("toLevel")))) {
            log.debug(
                    "Event {}: level {} cannot unblock anything",
                    message.id(),
                    message.payload().get("toLevel"));
            return;
        }
        log.info("Event {} {} received: re-checking gated tasks", message.id(), message.type());
        MessageContext.runAs(message, () -> {
            int unblocked = gating.recheck(message.id(), studentId);
            if (unblocked > 0) log.info("{} task(s) unblocked after event {}", unblocked, message.id());
        });
    }
}
