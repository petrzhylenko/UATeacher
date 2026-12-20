package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.common.dto.CurriculumResponse;
import ua.uateacher.common.dto.CurriculumVersionResponse;

/** Read side of the parent console's curriculum screens (S-03.1). */
public interface CurriculumQueryService {
    /** The household's curricula and the shared catalog, with their versions. */
    List<CurriculumResponse> curricula();

    /** One version with its subject trees and dependencies. */
    CurriculumVersionResponse version(UUID versionId);
}
