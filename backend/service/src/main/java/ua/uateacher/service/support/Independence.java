package ua.uateacher.service.support;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import lombok.experimental.UtilityClass;
import ua.uateacher.persistence.jpa.entity.HintEvent;
import ua.uateacher.persistence.jpa.entity.TaskItem;

/**
 * ARCH-01 §5.1 independence of an attempt, deterministic (D-112, evidence inputs v2): each item loses a share of its
 * points by the highest hint level asked for it (nudge 0.25, method 0.5, worked step 0.75); independence is the
 * point-weighted rest. No hints → 1.0; an Examiner attempt never has hints (A5).
 */
@UtilityClass
public class Independence {
    private static final BigDecimal[] PENALTY = {
        BigDecimal.ZERO, new BigDecimal("0.25"), new BigDecimal("0.50"), new BigDecimal("0.75")
    };

    public BigDecimal of(Collection<TaskItem> items, Collection<HintEvent> hints) {
        if (hints.isEmpty() || items.isEmpty()) return BigDecimal.ONE;
        Map<UUID, Integer> level = new HashMap<>();
        for (HintEvent h : hints) level.merge(h.getTaskItemId(), h.getHintLevel(), Math::max);
        BigDecimal total = BigDecimal.ZERO;
        BigDecimal lost = BigDecimal.ZERO;
        for (TaskItem i : items) {
            total = total.add(i.getPoints());
            int l = Math.min(level.getOrDefault(i.getId(), 0), PENALTY.length - 1);
            lost = lost.add(i.getPoints().multiply(PENALTY[l]));
        }
        if (total.signum() == 0) return BigDecimal.ONE;
        return BigDecimal.ONE.subtract(lost.divide(total, 4, RoundingMode.HALF_UP));
    }
}
