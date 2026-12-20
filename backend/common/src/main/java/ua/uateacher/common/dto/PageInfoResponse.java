package ua.uateacher.common.dto;

/** Page list entry of the viewer. */
public record PageInfoResponse(
        int page,
        String source,
        int chars) {}
