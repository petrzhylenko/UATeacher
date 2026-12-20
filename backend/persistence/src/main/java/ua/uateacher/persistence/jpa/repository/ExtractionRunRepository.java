package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.ExtractionRun;

public interface ExtractionRunRepository extends JpaRepository<ExtractionRun, UUID>, WithInsert<ExtractionRun> {
    List<ExtractionRun> findByDocumentVersionIdOrderByStartedAtDesc(UUID documentVersionId);

    /** Atomic counter update, so the review screen sees progress while the run goes on. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("""
            update ExtractionRun r set r.chunksDone = r.chunksDone + 1, r.chunksFailed = r.chunksFailed + :failed
            where r.id = :id
            """)
    int chunkDone(UUID id, int failed);
}
