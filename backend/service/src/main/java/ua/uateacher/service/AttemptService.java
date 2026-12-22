package ua.uateacher.service;

import java.util.List;
import java.util.UUID;
import ua.uateacher.contract.student.model.AttemptResponse;
import ua.uateacher.contract.student.model.AttemptSummary;
import ua.uateacher.contract.student.model.ItemAnswer;
import ua.uateacher.contract.student.model.ItemResponseView;

/** The signed-in student's attempts (S-08.4, T-08.4.1): start, autosave, submit. */
public interface AttemptService {
    AttemptResponse start(UUID taskId);

    List<AttemptSummary> list(UUID taskId);

    AttemptResponse get(UUID attemptId);

    ItemResponseView save(UUID attemptId, UUID itemId, ItemAnswer answer);

    AttemptSummary submit(UUID attemptId);
}
