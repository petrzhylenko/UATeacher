package ua.uateacher.service.config.properties;

import java.time.Duration;
import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import ua.uateacher.common.security.AuthMode;

/**
 * Authentication settings (ARCH-05 §5.1). {@code totpKey} is the base64 AES-256 key that encrypts TOTP secrets at
 * rest; it comes from the environment, never from the repository.
 */
@ConfigurationProperties("uat.auth")
public record AuthProperties(
        AuthMode mode,
        DevParent dev,
        String totpKey,
        @DefaultValue("UATeacher") String totpIssuer,
        @DefaultValue("30m") Duration parentIdleTimeout,
        @DefaultValue("8h") Duration studentIdleTimeout,
        @DefaultValue("5m") Duration loginChallengeTimeout) {

    /**
     * The household and parent of the dev and test profiles. With {@code parentEmail} and {@code parentPassword}
     * set, the parent can log in for real (TOTP is set up at the first login).
     */
    public record DevParent(
            UUID householdId,
            UUID parentId,
            String householdName,
            String parentName,
            String parentEmail,
            String parentPassword) {}
}
