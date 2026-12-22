package ua.uateacher.service;

import java.util.UUID;

/** Work's side of gating (ARCH-01 §5.3): blocked tasks reopen when their prerequisites are met or overridden. */
public interface TaskGatingService {
    /** Re-checks the student's tasks blocked by PREREQUISITE_GAP; unblocks those that may start now. */
    int recheck(UUID messageId, UUID studentId);
}
