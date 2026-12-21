package ua.uateacher.service.impl;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.common.domain.ExtractionKind;
import ua.uateacher.integration.llm.AiException;
import ua.uateacher.messaging.producer.DocumentEventProducer;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.service.DocumentPipeline;
import ua.uateacher.service.DocumentQueryService;
import ua.uateacher.service.ExtractionService;
import ua.uateacher.service.PageParsingService;
import ua.uateacher.service.exception.DocumentRejectedException;
import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.ExtractionOutcome;
import ua.uateacher.service.model.ParseResult;

@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentPipelineImpl implements DocumentPipeline {
    private final DocumentVersionRepository versions;
    private final DocumentQueryService queries;
    private final PageParsingService parsing;
    private final ExtractionService extraction;
    private final DocumentEventProducer events;
    private final TransactionTemplate tx;

    @Override
    public void process(UUID versionId) {
        long started = System.nanoTime();
        DocumentVersionView v = queries.view(versionId);
        log.info("Processing version {} of document {} ({})", versionId, v.documentId(), v.docType());
        try {
            ParseResult parsed = parsing.parse(v);
            update(versionId, dv -> {
                dv.setPageCount(parsed.pages().size());
                dv.setHasTextLayer(parsed.hasTextLayer());
                dv.setOcrRequired(parsed.ocrRequired());
                dv.setParsedRef(parsed.parsedRef());
            });
            ExtractionKind kind = v.docType().extraction();
            ExtractionOutcome outcome =
                    Objects.isNull(kind) ? ExtractionOutcome.NONE : extraction.run(v, kind, parsed.pages());
            tx.executeWithoutResult(s -> {
                DocumentVersion saved = update(versionId, dv -> {
                    dv.setStatus(DocumentVersionStatus.EXTRACTED);
                    dv.setStatusReason(outcome.failedChunks() > 0 ? "SOME_CHUNKS_INVALID" : null);
                });
                events.processed(
                        v.documentId(),
                        versionId,
                        saved.getVersion(),
                        v.docType().name(),
                        parsed.pages().size(),
                        outcome.proposals());
            });
            log.info(
                    "Version {} EXTRACTED in {} s: {} pages, {} proposals from {} chunks ({} invalid)",
                    versionId,
                    (System.nanoTime() - started) / 1_000_000_000,
                    parsed.pages().size(),
                    outcome.proposals(),
                    outcome.chunks(),
                    outcome.failedChunks());
        } catch (DocumentRejectedException e) {
            fail(versionId, e.getCode(), e.getMessage());
        } catch (AiException e) {
            fail(versionId, "AI_" + e.reason(), e.getMessage());
        } catch (RuntimeException e) {
            log.error("Processing of version {} failed", versionId, e);
            fail(versionId, "INTERNAL_ERROR", e.getClass().getSimpleName());
        }
    }

    private void fail(UUID versionId, String code, String detail) {
        log.warn("Version {} FAILED: {} ({})", versionId, code, detail);
        tx.executeWithoutResult(s -> {
            DocumentVersion saved = update(versionId, dv -> {
                dv.setStatus(DocumentVersionStatus.FAILED);
                dv.setStatusReason(code);
            });
            events.failed(versionId, saved.getVersion(), code);
        });
    }

    /** Re-reads the version and saves the change; flushes so the new optimistic version is known. */
    private DocumentVersion update(UUID versionId, Consumer<DocumentVersion> change) {
        return tx.execute(s -> {
            DocumentVersion dv = versions.findById(versionId).orElseThrow();
            change.accept(dv);
            return versions.saveAndFlush(dv);
        });
    }
}
