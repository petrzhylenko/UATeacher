package ua.uateacher.api.listener;

import lombok.RequiredArgsConstructor;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;
import ua.uateacher.messaging.MessageContext;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.NotificationService;

/** Events parents hear about become notifications (S-18.1); dedup keys make redelivery harmless. */
@Component
@RequiredArgsConstructor
public class ParentNotificationListener {
    private final NotificationService notifications;

    @RabbitListener(queues = Topology.COMMS_NOTIFY_QUEUE)
    public void on(IntegrationMessage message) {
        MessageContext.runAs(
                message,
                () -> notifications.onEvent(message.id(), message.type(), message.householdId(), message.payload()));
    }
}
