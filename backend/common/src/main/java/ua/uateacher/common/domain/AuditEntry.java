package ua.uateacher.common.domain;

import java.util.Map;
import java.util.UUID;

/** What to audit: an action on an entity, with parameters (no personal free text, ARCH-05). */
public record AuditEntry(String action, String entityType, UUID entityId, Map<String, ?> details, String reason) {
    public static AuditEntry of(String action, String entityType, UUID entityId, Map<String, ?> details) {
        return new AuditEntry(action, entityType, entityId, details, null);
    }
}
