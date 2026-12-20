package ua.uateacher.service.model;

import java.util.List;
import java.util.UUID;

/** Result of an audit chain check: ids of entries whose hash or link does not match. */
public record AuditVerification(int checked, List<UUID> broken) {
    public boolean ok() {
        return broken.isEmpty();
    }
}
