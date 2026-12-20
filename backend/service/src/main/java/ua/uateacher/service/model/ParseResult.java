package ua.uateacher.service.model;

import java.util.List;
import ua.uateacher.common.domain.ParsedPage;

/** Stage 1 output: page texts, the Mongo id they are stored under, and text-layer facts. */
public record ParseResult(List<ParsedPage> pages, String parsedRef, boolean hasTextLayer, boolean ocrRequired) {}
