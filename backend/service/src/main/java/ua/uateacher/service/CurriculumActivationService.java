package ua.uateacher.service;

import java.util.UUID;

/** C3: validates and activates a DRAFT version; the previous ACTIVE version of the curriculum is retired. */
public interface CurriculumActivationService {
    void activate(UUID versionId, int expectedVersion);
}
