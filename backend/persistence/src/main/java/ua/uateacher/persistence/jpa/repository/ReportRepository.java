package ua.uateacher.persistence.jpa.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.common.domain.ReportType;
import ua.uateacher.persistence.jpa.entity.Report;

public interface ReportRepository extends JpaRepository<Report, UUID> {
    Optional<Report> findByStudentIdAndReportTypeAndPeriodFrom(UUID studentId, ReportType type, Instant periodFrom);

    List<Report> findByHouseholdIdOrderByCreatedAtDesc(UUID householdId, Limit limit);

    Optional<Report> findByIdAndHouseholdId(UUID id, UUID householdId);
}
