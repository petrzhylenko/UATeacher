package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.common.domain.DeadLetterStatus;
import ua.uateacher.contract.model.DeadLetterResponse;
import ua.uateacher.service.model.IncomingDeadLetter;

/** Dead letters for the admin view: store, list, replay, discard (T-01.5.4). */
public interface DeadLetterService {
    void store(IncomingDeadLetter message);

    List<DeadLetterResponse> list(DeadLetterStatus status);

    void replay(UUID id);

    void discard(UUID id);
}
