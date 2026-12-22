package ua.uateacher.persistence.jpa.repository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.Notification;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    boolean existsByDedupKey(String dedupKey);

    /** Due PENDING notifications, locked so a second sender skips them (Postgres SKIP LOCKED). */
    @Query(value = """
                    select * from comms.notification
                    where status = 'PENDING' and next_attempt_at <= :now
                    order by next_attempt_at
                    limit :limit
                    for update skip locked""", nativeQuery = true)
    List<Notification> lockDue(Instant now, int limit);

    List<Notification> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId, Limit limit);
}
