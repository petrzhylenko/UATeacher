package ua.uateacher.persistence.jpa.repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.common.domain.MasteryLevel;
import ua.uateacher.persistence.jpa.entity.StudentCompetency;

public interface StudentCompetencyRepository extends JpaRepository<StudentCompetency, StudentCompetency.Key> {
    Optional<StudentCompetency> findByStudentIdAndCompetencyId(UUID studentId, UUID competencyId);

    List<StudentCompetency> findByStudentIdAndCompetencyIdIn(UUID studentId, Collection<UUID> competencyIds);

    List<StudentCompetency> findByStudentIdAndDecayingTrue(UUID studentId);

    List<StudentCompetency> findByLevelIn(Collection<MasteryLevel> levels);

    @Query("select count(s) from StudentCompetency s where s.algorithmVersion <> :version")
    long countOutdated(String version);
}
