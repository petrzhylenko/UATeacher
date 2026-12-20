package ua.uateacher.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import ua.uateacher.common.domain.ParsedPage;

/** Derived parse results in Mongo (ARCH-02 §17): page texts per version and every vision transcription. */
public interface ParsedDocumentService {
    /** Replaces the parse result of the version; returns its id ({@code parsed_ref}). */
    String save(UUID householdId, UUID documentVersionId, List<ParsedPage> pages);

    Optional<List<ParsedPage>> load(UUID householdId, UUID documentVersionId);

    void saveTranscription(UUID householdId, UUID documentVersionId, int page, String text, UUID invocationId);
}
