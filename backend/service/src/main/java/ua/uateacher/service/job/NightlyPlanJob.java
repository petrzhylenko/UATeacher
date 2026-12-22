package ua.uateacher.service.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.uateacher.service.PlannerService;

/** Nightly replan of every student (ARCH-01 §9 triggers), after the mastery decay check. */
@Component
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class NightlyPlanJob {
    private final PlannerService planner;

    @Scheduled(cron = "${uat.jobs.nightly-plan-cron:0 0 4 * * *}", zone = "Europe/Kyiv")
    public void run() {
        log.info("Nightly planning started");
        log.info("Nightly planning finished: {} student(s)", planner.runNightly());
    }
}
