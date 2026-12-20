package ua.uateacher.service;

import ua.uateacher.service.model.DocumentVersionView;
import ua.uateacher.service.model.ParseResult;

/**
 * Stage 1 of processing (S-04.2): page text from the PDF text layer, a PNG of every page for the viewer, and a
 * vision transcription for pages whose text layer is missing or too thin (configurable).
 *
 * @throws ua.uateacher.service.exception.DocumentRejectedException when the PDF cannot be processed
 */
public interface PageParsingService {
    ParseResult parse(DocumentVersionView version);
}
