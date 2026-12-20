package ua.uateacher.service;

import java.util.UUID;

/** Idempotent consumption (T-01.5.3): a consumer handles each message id once. */
public interface InboxService {
    /** True if the message was not processed before; records it in the caller's transaction. */
    boolean firstTime(String consumer, UUID messageId);

    boolean processed(String consumer, UUID messageId);
}
