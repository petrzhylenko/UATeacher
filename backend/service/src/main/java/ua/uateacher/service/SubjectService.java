package ua.uateacher.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ua.uateacher.contract.model.SubjectResponse;
import ua.uateacher.persistence.jpa.entity.Subject;

/** The subject catalog (shared by all households). */
public interface SubjectService {
    List<SubjectResponse> subjects();

    Optional<Subject> find(UUID id);

    Optional<Subject> findByCode(String code);

    /** The subject with this code, or a 422 on {@code field}. */
    Subject requireByCode(String code, String field);
}
