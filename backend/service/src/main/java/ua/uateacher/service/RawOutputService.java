package ua.uateacher.service;

import ua.uateacher.service.model.RawOutput;

/** Raw model outputs in Mongo {@code ai_analysis_results}. */
public interface RawOutputService {
    /** @return the Mongo id, stored as {@code trace_ref} of the invocation */
    String save(RawOutput output);
}
