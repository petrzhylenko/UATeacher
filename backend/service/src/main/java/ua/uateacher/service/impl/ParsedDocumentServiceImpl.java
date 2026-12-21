package ua.uateacher.service.impl;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import ua.uateacher.common.domain.PageSource;
import ua.uateacher.common.domain.ParsedPage;
import ua.uateacher.persistence.mongo.document.OcrResult;
import ua.uateacher.persistence.mongo.document.ParsedDocument;
import ua.uateacher.persistence.mongo.repository.OcrResultRepository;
import ua.uateacher.persistence.mongo.repository.ParsedDocumentRepository;
import ua.uateacher.service.ParsedDocumentService;

@Service
@RequiredArgsConstructor
@Slf4j
public class ParsedDocumentServiceImpl implements ParsedDocumentService {
    private final ParsedDocumentRepository parsed;
    private final OcrResultRepository ocr;
    private final Clock clock;

    @Override
    public String save(UUID householdId, UUID documentVersionId, List<ParsedPage> pages) {
        long removed = parsed.deleteByDocumentVersionId(documentVersionId.toString());
        var doc = parsed.save(new ParsedDocument(
                null,
                householdId.toString(),
                documentVersionId.toString(),
                1,
                clock.instant(),
                pages.size(),
                pages.stream()
                        .map(p -> new ParsedDocument.Page(
                                p.page(),
                                p.text(),
                                p.source().name(),
                                Objects.isNull(p.imageMediaId())
                                        ? null
                                        : p.imageMediaId().toString()))
                        .toList()));
        log.info(
                "Parsed pages of version {} stored as {} ({} pages, {} older result(s) replaced)",
                documentVersionId,
                doc.id(),
                pages.size(),
                removed);
        return doc.id();
    }

    @Override
    public Optional<List<ParsedPage>> load(UUID householdId, UUID documentVersionId) {
        return parsed.findFirstByDocumentVersionIdAndHouseholdId(documentVersionId.toString(), householdId.toString())
                .map(d -> d.pages().stream()
                        .map(p -> new ParsedPage(
                                p.page(),
                                p.text(),
                                PageSource.valueOf(p.source()),
                                Objects.isNull(p.imageMediaId()) ? null : UUID.fromString(p.imageMediaId())))
                        .toList());
    }

    @Override
    public void saveTranscription(UUID householdId, UUID documentVersionId, int page, String text, UUID invocationId) {
        ocr.save(new OcrResult(
                null,
                householdId.toString(),
                documentVersionId.toString(),
                1,
                clock.instant(),
                page,
                "VISION_LLM",
                invocationId.toString(),
                text));
        log.debug("Transcription of page {} of version {} stored ({} chars)", page, documentVersionId, text.length());
    }
}
