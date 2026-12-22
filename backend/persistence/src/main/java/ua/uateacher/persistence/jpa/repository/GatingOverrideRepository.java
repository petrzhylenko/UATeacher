package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.GatingOverride;

public interface GatingOverrideRepository extends JpaRepository<GatingOverride, UUID> {
    List<GatingOverride> findByStudentIdOrderByValidFromDesc(UUID studentId);

    List<GatingOverride> findByStudentIdAndRevokedAtIsNull(UUID studentId);

    boolean existsByStudentIdAndCompetencyIdAndRevokedAtIsNull(UUID studentId, UUID competencyId);

    Optional<GatingOverride> findByIdAndHouseholdId(UUID id, UUID householdId);
}
