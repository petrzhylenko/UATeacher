package ua.uateacher.api.listener;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.PlanTrigger;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.PlannerService;
import ua.uateacher.service.config.properties.PlanningProperties;

/**
 * Replans a student on mastery, gap and decay events and on task changes (ARCH-01 §9 triggers). Runs are cheap and
 * idempotent per inputs hash (P3), so no debounce is needed yet.
 */
@Component
@Slf4j
public class PlanningTriggerListener {
    private static final Map<String, PlanTrigger> TRIGGERS = Map.of(
            MessageTypes.MASTERY_CHANGED, PlanTrigger.MASTERY_CHANGED,
            MessageTypes.GAP_DETECTED, PlanTrigger.GAP_DETECTED,
            MessageTypes.COMPETENCY_DECAYING, PlanTrigger.COMPETENCY_DECAYING,
            MessageTypes.TASK_CREATED, PlanTrigger.TASK_CREATED,
            MessageTypes.TASK_STATUS_CHANGED, PlanTrigger.TASK_STATUS_CHANGED);

    private final PlannerService planner;
    private final AtomicBoolean enabled;

    public PlanningTriggerListener(PlannerService planner, PlanningProperties props) {
        this.planner = planner;
        this.enabled = new AtomicBoolean(props.triggersOn());
    }

    /** Off in tests by default ({@code uat.planning.triggers}); a test may switch it on around its own events. */
    public void setEnabled(boolean on) {
        enabled.set(on);
    }

    @RabbitListener(queues = Topology.PLANNING_TRIGGER_QUEUE)
    public void onEvent(IntegrationMessage message) {
        PlanTrigger trigger = TRIGGERS.get(message.type());
        UUID studentId = message.payloadId("studentId");
        if (!enabled.get() || Objects.isNull(trigger) || Objects.isNull(studentId)) return;
        UUID ref = Objects.nonNull(message.aggregate()) ? message.aggregate().id() : null;
        log.debug("Event {} {} → planner run for student {}", message.id(), message.type(), studentId);
        MessageContext.runAs(message, () -> planner.onTrigger(message.id(), studentId, trigger, ref));
    }
}
