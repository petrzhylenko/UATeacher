package ua.uateacher.service.support;

import java.time.Instant;
import java.util.Objects;
import lombok.experimental.UtilityClass;
import ua.uateacher.common.domain.TaskStatus;
import ua.uateacher.persistence.jpa.entity.LearningTask;

/** W4: overdue is derived, never stored: the deadline passed and the task is neither DONE nor CANCELLED. */
@UtilityClass
public class TaskDeadlines {
    public boolean overdue(LearningTask t, Instant now) {
        return Objects.nonNull(t.getDeadline())
                && t.getDeadline().isBefore(now)
                && t.getStatus() != TaskStatus.DONE
                && t.getStatus() != TaskStatus.CANCELLED;
    }
}
