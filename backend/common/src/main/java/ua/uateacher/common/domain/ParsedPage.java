package ua.uateacher.common.domain;

import java.util.UUID;

/** One page after parsing: its text (text layer or vision transcription) and its rendered image. */
public record ParsedPage(int page, String text, PageSource source, UUID imageMediaId) {}
