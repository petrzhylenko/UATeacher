package ua.uateacher.service;

import java.util.UUID;

/** The whole pipeline for one version (parse, then extract); every outcome ends in EXTRACTED or FAILED. */
public interface DocumentPipeline {
    void process(UUID versionId);
}
