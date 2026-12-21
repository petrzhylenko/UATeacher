package ua.uateacher.service.impl;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.CanonicalJson;
import ua.uateacher.common.util.Hashes;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.AuditLogEntry;
import ua.uateacher.persistence.jpa.repository.AuditLogRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.model.AuditVerification;

/**
 * Each entry's hash covers the previous hash and the entry's canonical content, so editing or removing a row
 * breaks verification. Appends for one household are serialized with a transaction-scoped advisory lock.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuditServiceImpl implements AuditService {
    private final AuditLogRepository auditLog;
    private final Clock clock;

    @Override
    @Transactional
    public UUID record(AuditEntry entry) {
        var ctx = RequestContext.require();
        return record(ctx.householdId(), ctx.actor(), entry, ctx.correlationId());
    }

    @Override
    @Transactional
    public UUID record(UUID householdId, Actor actor, AuditEntry entry, UUID correlationId) {
        auditLog.lock("audit:" + householdId);
        String prev = auditLog.lastHash(householdId).orElse(null);
        UUID id = Ids.next();
        Instant at = clock.instant().truncatedTo(ChronoUnit.MICROS);
        String detailsJson = CanonicalJson.of(Objects.requireNonNullElse(entry.details(), Map.of()));
        auditLog.insert(AuditLogEntry.builder()
                .id(id)
                .householdId(householdId)
                .occurredAt(at)
                .actorType(actor.type())
                .actorId(actor.id())
                .action(entry.action())
                .entityType(entry.entityType())
                .entityId(entry.entityId())
                .details(CanonicalJson.mapper().readTree(detailsJson))
                .reason(entry.reason())
                .correlationId(correlationId)
                .prevHash(prev)
                .hash(hash(prev, id, householdId, at, actor, entry, detailsJson, correlationId))
                .build());
        log.info(
                "Audit {} {}:{} by {} (household {}, correlation {})",
                entry.action(),
                entry.entityType(),
                entry.entityId(),
                actor.type(),
                householdId,
                correlationId);
        return id;
    }

    @Override
    @Transactional(readOnly = true)
    public AuditVerification verify(UUID householdId) {
        List<UUID> broken = new ArrayList<>();
        String expectedPrev = null;
        List<AuditLogEntry> entries = auditLog.findByHouseholdIdOrderBySeq(householdId);
        for (AuditLogEntry e : entries) {
            var actor = new Actor(e.getActorType(), e.getActorId());
            var entry = new AuditEntry(e.getAction(), e.getEntityType(), e.getEntityId(), null, e.getReason());
            String recomputed = hash(
                    e.getPrevHash(),
                    e.getId(),
                    householdId,
                    e.getOccurredAt(),
                    actor,
                    entry,
                    CanonicalJson.of(e.getDetails()),
                    e.getCorrelationId());
            boolean linkOk = Objects.isNull(expectedPrev)
                    ? Objects.isNull(e.getPrevHash())
                    : expectedPrev.equals(e.getPrevHash());
            if (!linkOk || !recomputed.equals(e.getHash())) broken.add(e.getId());
            expectedPrev = e.getHash();
        }
        if (broken.isEmpty())
            log.debug("Audit chain of household {} verified: {} entries", householdId, entries.size());
        else
            log.error(
                    "Audit chain of household {} is broken at {} of {} entries",
                    householdId,
                    broken.size(),
                    entries.size());
        return new AuditVerification(entries.size(), broken);
    }

    static String hash(
            String prev,
            UUID id,
            UUID household,
            Instant at,
            Actor actor,
            AuditEntry e,
            String detailsJson,
            UUID corr) {
        return Hashes.sha256(String.join(
                "\u001f",
                Objects.requireNonNullElse(prev, ""),
                id.toString(),
                household.toString(),
                at.toString(),
                actor.type().name(),
                Objects.requireNonNullElse(actor.id(), ""),
                e.action(),
                e.entityType(),
                Objects.isNull(e.entityId()) ? "" : e.entityId().toString(),
                detailsJson,
                Objects.requireNonNullElse(e.reason(), ""),
                Objects.isNull(corr) ? "" : corr.toString()));
    }
}
