package ua.uateacher.common.dto;

import java.util.List;
import java.util.Map;

/** Status of a version for the review screen: the version, proposal counts by status and runs. */
public record VersionStatusResponse(
        DocumentVersionResponse version,
        Map<String,
        Integer> proposalCounts,
        List<ExtractionRunResponse> runs) {}
