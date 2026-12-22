package ua.uateacher.service.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.uateacher.service.KnowledgeService;

/** Nightly retention check: proficient and mastered competencies that fade get the DECAYING flag (T-06.4.1). */
@Component
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MasteryDecayJob {
    private final KnowledgeService knowledge;

    @Scheduled(cron = "${uat.jobs.mastery-decay-cron:0 30 3 * * *}", zone = "Europe/Kyiv")
    public void run() {
        log.info("Mastery decay check started");
        int checked = knowledge.decay();
        log.info("Mastery decay check finished: {} competenc(ies) checked", checked);
    }
}
