package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.Curriculum;

public interface CurriculumRepository extends JpaRepository<Curriculum, UUID>, WithInsert<Curriculum> {
    /** The household's curricula and the shared catalog (household null). */
    @Query("""
            select c from Curriculum c where c.householdId = :householdId or c.householdId is null
            order by c.createdAt desc
            """)
    List<Curriculum> visibleTo(UUID householdId);

    @Query("select c from Curriculum c where c.id = :id and (c.householdId = :householdId or c.householdId is null)")
    Optional<Curriculum> findVisible(UUID id, UUID householdId);
}
