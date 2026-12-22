package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.contract.student.model.HintView;

/** Trainer hints (T-08.4.2): graded, never the answer, refused on Examiner tasks (A5). */
public interface HintService {
    /** The next hint level for the item of the student's DRAFT attempt; calls the model outside any transaction. */
    HintView request(UUID attemptId, UUID itemId);
}
