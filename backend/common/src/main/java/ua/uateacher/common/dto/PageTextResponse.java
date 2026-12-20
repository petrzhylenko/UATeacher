package ua.uateacher.common.dto;

/** Text of one page (text layer or transcription). */
public record PageTextResponse(
        int page,
        String source,
        String text) {}
