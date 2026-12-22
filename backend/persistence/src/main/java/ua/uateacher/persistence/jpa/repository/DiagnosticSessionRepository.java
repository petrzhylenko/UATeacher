package ua.uateacher.persistence.jpa.repository;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.DiagnosticStatus;
import ua.uateacher.persistence.jpa.entity.DiagnosticSession;

public interface DiagnosticSessionRepository extends JpaRepository<DiagnosticSession, UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from DiagnosticSession s where s.id = :id")
    Optional<DiagnosticSession> findLockedById(UUID id);

    Optional<DiagnosticSession> findByEnrollmentIdAndStatus(UUID enrollmentId, DiagnosticStatus status);

    List<DiagnosticSession> findByStudentIdAndStatusOrderByStartedAt(UUID studentId, DiagnosticStatus status);

    List<DiagnosticSession> findByStudentIdAndHouseholdIdOrderByStartedAtDesc(UUID studentId, UUID householdId);
}
