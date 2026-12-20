package ua.uateacher.service;

import java.util.List;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.common.domain.ParsedPage;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.ExtractionOutcome;

/**
 * Stage 2 of processing (S-04.3, S-04.4): pages go to the model in chunks with the versioned extraction prompt;
 * outputs are checked deterministically and stored as PENDING proposals. A chunk whose output stays invalid is
 * counted and skipped; provider outages abort the run so it can be retried (D-87).
 */
public interface ExtractionService {
    ExtractionOutcome run(DocumentVersionView version, ExtractionKind kind, List<ParsedPage> pages);
}
