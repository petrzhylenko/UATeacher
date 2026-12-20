package ua.uateacher.service;

import ua.uateacher.persistence.jpa.entity.ModelInvocation;

/** Writes {@code ai.model_invocation} rows (X5) in their own transaction, so failed calls are logged too. */
public interface ModelInvocationService {
    void record(ModelInvocation invocation);
}
