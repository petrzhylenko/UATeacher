package ua.uateacher.persistence.jpa.repository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.ScheduleItemStatus;
import ua.uateacher.persistence.jpa.entity.ScheduleItem;

public interface ScheduleItemRepository extends JpaRepository<ScheduleItem, UUID> {
    List<ScheduleItem> findByStudentIdAndStatusOrderByStartsAt(UUID studentId, ScheduleItemStatus status);

    /** Items overlapping [from, to), any status, in time order. */
    @Query("""
            select i from ScheduleItem i
            where i.studentId = :studentId and i.startsAt < :to and i.endsAt > :from
            order by i.startsAt, i.endsAt
            """)
    List<ScheduleItem> findBetween(UUID studentId, Instant from, Instant to);

    @Query("""
            select i from ScheduleItem i
            where i.studentId = :studentId and i.status in :statuses and i.taskId in :taskIds
            order by i.startsAt desc
            """)
    List<ScheduleItem> findForTasks(UUID studentId, Collection<ScheduleItemStatus> statuses, Collection<UUID> taskIds);
}
