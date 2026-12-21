package ua.uateacher.messaging.config;

import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import ua.uateacher.messaging.IntegrationMessage;

@Configuration(proxyBeanMethods = false)
public class AmqpConfig {
    private static final tools.jackson.databind.json.JsonMapper JSON = tools.jackson.databind.json.JsonMapper.shared();

    /**
     * Adds the routing headers of ARCH-07 §3 ({@code x-message-id}, {@code x-type}, {@code x-event-version}) to
     * every envelope sent, whatever sends it (Modulith externalization does not apply our header mapping).
     */
    @Bean
    org.springframework.boot.rabbitmq.autoconfigure.RabbitTemplateCustomizer envelopeHeaders() {
        return template -> template.addBeforePublishPostProcessors(message -> {
            var props = message.getMessageProperties();
            if (!IntegrationMessage.class.getName().equals(props.getHeaders().get("__TypeId__"))) return message;
            try {
                var node = JSON.readTree(message.getBody());
                props.setHeader("x-message-id", node.path("id").asString());
                props.setHeader("x-type", node.path("type").asString());
                props.setHeader("x-event-version", node.path("version").asInt());
                props.setMessageId(node.path("id").asString());
            } catch (tools.jackson.core.JacksonException e) {
                // not decodable: leave untouched, the consumer will dead-letter it
            }
            return message;
        });
    }
    /**
     * JSON bodies for everything sent through RabbitTemplate, including Modulith externalization. Listeners take a
     * typed {@link IntegrationMessage}; the envelope's package must be trusted for {@code __TypeId__}.
     */
    @Bean
    MessageConverter amqpMessageConverter() {
        return new JacksonJsonMessageConverter("ua.uateacher.messaging");
    }
}
