package ua.uateacher.api.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The two loopback connectors (D-30): the student app on {@code studentPort}, the parent console on
 * {@code parentPort} (the main {@code server.port}).
 */
@ConfigurationProperties("uat.web")
public record WebProperties(
        @DefaultValue("8080") int studentPort,
        @DefaultValue("8081") int parentPort,
        @DefaultValue("127.0.0.1") String address) {}
