package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.service.model.AuditVerification;

/** Append-only audit log with a per-household hash chain (D-16, S-01.4). */
public interface AuditService {
    /** Records in the caller's transaction, for the current request's actor and household. */
    UUID record(AuditEntry entry);

    UUID record(UUID householdId, Actor actor, AuditEntry entry, UUID correlationId);

    AuditVerification verify(UUID householdId);
}
