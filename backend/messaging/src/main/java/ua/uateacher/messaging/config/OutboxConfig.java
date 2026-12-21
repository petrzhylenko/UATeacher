package ua.uateacher.messaging.config;

import java.util.Map;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.modulith.events.EventExternalizationConfiguration;
import org.springframework.modulith.events.RoutingTarget;
import ua.uateacher.messaging.IntegrationMessage;

/** Every {@link IntegrationMessage} is externalized: exchange by kind, routing key = type (ARCH-07 §3). */
@Configuration(proxyBeanMethods = false)
class OutboxConfig {
    @Bean
    EventExternalizationConfiguration eventExternalization() {
        return EventExternalizationConfiguration.externalizing()
                .select(e -> e instanceof IntegrationMessage)
                .route(
                        IntegrationMessage.class,
                        m -> RoutingTarget.forTarget(m.exchange()).andKey(m.type()))
                .headers(
                        IntegrationMessage.class,
                        m -> Map.of(
                                "x-message-id", m.id().toString(),
                                "x-event-version", m.version(),
                                "x-type", m.type()))
                .build();
    }
}
