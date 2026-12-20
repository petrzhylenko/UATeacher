package ua.uateacher.service.config.properties;

import java.util.UUID;
import org.springframework.boot.context.properties.ConfigurationProperties;
import ua.uateacher.common.security.AuthMode;

@ConfigurationProperties("uat.auth")
public record AuthProperties(AuthMode mode, DevParent dev) {
    public record DevParent(UUID householdId, UUID parentId, String householdName, String parentName) {}
}
