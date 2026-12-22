package ua.uateacher.persistence.jpa.repository;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.MasteryAlgorithm;

public interface MasteryAlgorithmRepository extends JpaRepository<MasteryAlgorithm, String> {
    @Query("select a from MasteryAlgorithm a where a.status = 'ACTIVE'")
    Optional<MasteryAlgorithm> findActive();
}
