package ua.uateacher.api.controller;

import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RestController;
import ua.uateacher.common.domain.DeadLetterStatus;
import ua.uateacher.contract.api.AdminApi;
import ua.uateacher.contract.model.DeadLetterResponse;
import ua.uateacher.service.DeadLetterService;

/** Admin view of failed messages (parent = admin in the MVP, D-1). */
@RestController
@RequiredArgsConstructor
public class DeadLetterController implements AdminApi {
    private final DeadLetterService deadLetters;

    @Override
    public List<DeadLetterResponse> listDeadLetters(DeadLetterStatus status) {
        return deadLetters.list(status);
    }

    @Override
    public void replayDeadLetter(UUID id) {
        deadLetters.replay(id);
    }

    @Override
    public void discardDeadLetter(UUID id) {
        deadLetters.discard(id);
    }
}
