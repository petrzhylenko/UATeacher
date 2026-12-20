package ua.uateacher.common.dto;

import java.util.UUID;

/** Progress of one extraction run. */
public record ExtractionRunResponse(
        UUID id,
        String kind,
        String status,
        int chunksTotal,
        int chunksDone,
        int chunksFailed,
        int proposals,
        String errorCode) {}
