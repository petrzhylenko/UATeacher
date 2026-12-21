package ua.uateacher.api.listener;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.Topology;
import ua.uateacher.service.DeadLetterService;
import ua.uateacher.service.model.IncomingDeadLetter;

/** Stores every dead-lettered message for the admin view (T-01.5.4). */
@Component
@RequiredArgsConstructor
@Slf4j
public class DeadLetterListener {
    private final DeadLetterService deadLetters;

    @RabbitListener(queues = Topology.DLQ)
    public void onDeadLetter(Message raw) {
        MessageProperties props = raw.getMessageProperties();
        Map<String, ?> death = firstDeath(props);
        deadLetters.store(IncomingDeadLetter.builder()
                .messageId(uuid(props.getHeaders().get("x-message-id")))
                .type(string(props.getHeaders().get("x-type")))
                .exchange(
                        Objects.nonNull(death.get("exchange"))
                                ? string(death.get("exchange"))
                                : props.getReceivedExchange())
                .routingKey(routingKey(death, props))
                .queue(string(death.get("queue")))
                .reason(string(death.get("reason")))
                .body(new String(raw.getBody(), StandardCharsets.UTF_8))
                .build());
    }

    /** The newest {@code x-death} entry: where the message was rejected and why. */
    private static Map<String, ?> firstDeath(MessageProperties props) {
        List<Map<String, ?>> deaths = props.getXDeathHeader();
        return Objects.isNull(deaths) || deaths.isEmpty() ? Map.of() : deaths.getFirst();
    }

    private static String routingKey(Map<String, ?> death, MessageProperties props) {
        if (death.get("routing-keys") instanceof List<?> keys && !keys.isEmpty())
            return String.valueOf(keys.getFirst());
        return props.getReceivedRoutingKey();
    }

    private static String string(Object v) {
        return Objects.isNull(v) ? null : v.toString();
    }

    private static UUID uuid(Object v) {
        try {
            return Objects.isNull(v) ? null : UUID.fromString(v.toString());
        } catch (IllegalArgumentException e) {
            log.warn("Dead letter with malformed x-message-id {}", v);
            return null;
        }
    }
}
