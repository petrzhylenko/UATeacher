package ua.uateacher.messaging.producer;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.messaging.MessageTypes;
import ua.uateacher.messaging.OutboxPublisher;

/** Planning's events (ARCH-07 §5); ids, dates and counts only (D-47). Call inside the run's transaction. */
@Component
@RequiredArgsConstructor
public class PlanningEventProducer {
    private final OutboxPublisher outbox;

    public void planGenerated(
            UUID planRunId,
            UUID studentId,
            Instant horizonFrom,
            Instant horizonTo,
            String trigger,
            boolean coverageDeviation,
            int itemsCreated) {
        Map<String, Object> p = new HashMap<>();
        p.put("planRunId", planRunId.toString());
        p.put("studentId", studentId.toString());
        p.put("horizonFrom", horizonFrom.toString());
        p.put("horizonTo", horizonTo.toString());
        p.put("trigger", trigger);
        p.put("coverageDeviation", coverageDeviation);
        p.put("itemsCreated", itemsCreated);
        outbox.event(MessageTypes.PLAN_GENERATED, "PlanRun", planRunId, null, p);
    }

    public void scheduleUpdated(UUID studentId, List<LocalDate> dates, UUID planRunId) {
        outbox.event(
                MessageTypes.SCHEDULE_UPDATED,
                "Schedule",
                studentId,
                null,
                Map.of(
                        "studentId", studentId.toString(),
                        "dates", dates.stream().map(LocalDate::toString).toList(),
                        "planRunId", planRunId.toString()));
    }
}
