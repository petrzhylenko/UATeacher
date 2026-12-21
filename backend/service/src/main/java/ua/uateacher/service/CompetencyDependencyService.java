package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.contract.model.AddDependencyRequest;

/** Prerequisite edges between competencies; the graph must stay acyclic (C4, S-03.2). */
public interface CompetencyDependencyService {
    UUID add(UUID competencyId, AddDependencyRequest request);

    void delete(UUID dependencyId);
}
