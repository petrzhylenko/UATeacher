package ua.uateacher.persistence.jpa.repository;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.ErrorCode;

public interface ErrorCodeRepository extends JpaRepository<ErrorCode, String> {
    /** Active codes of the subject plus the codes for every subject. */
    @Query("select e from ErrorCode e where e.status = 'ACTIVE' and (e.subjectId is null or e.subjectId = :subjectId)"
            + " order by e.code")
    List<ErrorCode> findForSubject(UUID subjectId);
}
