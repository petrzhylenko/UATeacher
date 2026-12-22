package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.GradeScaleVersion;

public interface GradeScaleVersionRepository extends JpaRepository<GradeScaleVersion, UUID> {
    @Query(
            value =
                    "select v.* from assessment.grade_scale_version v join assessment.grade_scale s on s.id = v.grade_scale_id"
                            + " where s.code = :code and v.status = 'ACTIVE'",
            nativeQuery = true)
    Optional<GradeScaleVersion> findActive(String code);
}
