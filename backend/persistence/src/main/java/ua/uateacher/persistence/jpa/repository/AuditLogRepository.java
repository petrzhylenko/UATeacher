package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.AuditLogEntry;

/** Append-only: rows are inserted, never updated or deleted (a database trigger enforces it, E7). */
public interface AuditLogRepository extends JpaRepository<AuditLogEntry, UUID>, WithInsert<AuditLogEntry> {
    /** Serializes appends of one household until the transaction ends. */
    @Query(value = "SELECT 1 FROM (SELECT pg_advisory_xact_lock(hashtext(:key))) AS l", nativeQuery = true)
    Integer lock(String key);

    @Query("select a.hash from AuditLogEntry a where a.householdId = :householdId order by a.seq desc limit 1")
    Optional<String> lastHash(UUID householdId);

    List<AuditLogEntry> findByHouseholdIdOrderBySeq(UUID householdId);
}
