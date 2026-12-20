package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.common.dto.DeadLetterResponse;
import ua.uateacher.service.model.IncomingDeadLetter;

/** Dead letters for the admin view: store, list, replay, discard (T-01.5.4). */
public interface DeadLetterService {
    void store(IncomingDeadLetter message);

    List<DeadLetterResponse> list(String status);

    void replay(UUID id);

    void discard(UUID id);
}
