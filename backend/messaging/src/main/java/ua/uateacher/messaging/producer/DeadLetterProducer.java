package ua.uateacher.messaging.producer;

import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.IntegrationMessage;

/** Sends a stored dead letter back to where it was first published (admin replay, T-01.5.4). */
@Component
@RequiredArgsConstructor
public class DeadLetterProducer {
    private final RabbitTemplate rabbit;

    public void replay(
            String exchange, String routingKey, String body, UUID messageId, String type, UUID deadLetterId) {
        Message message = MessageBuilder.withBody(body.getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON)
                .setHeader("x-message-id", Objects.isNull(messageId) ? null : messageId.toString())
                .setHeader("x-type", type)
                .setHeader("x-replayed-from", deadLetterId.toString())
                .setHeader("__TypeId__", IntegrationMessage.class.getName())
                .build();
        rabbit.send(exchange, routingKey, message);
    }
}
