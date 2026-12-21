package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.Consent;

public interface ConsentRepository extends JpaRepository<Consent, UUID>, WithInsert<Consent> {
    List<Consent> findByStudentIdAndRevokedAtIsNull(UUID studentId);
}
