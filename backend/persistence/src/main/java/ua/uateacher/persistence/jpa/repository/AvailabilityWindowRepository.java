package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.AvailabilityWindow;

public interface AvailabilityWindowRepository
        extends JpaRepository<AvailabilityWindow, UUID>, WithInsert<AvailabilityWindow> {
    List<AvailabilityWindow> findByStudentIdOrderByWeekdayAscStartTimeAsc(UUID studentId);
}
