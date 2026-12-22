package ua.uateacher.service.job;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.uateacher.service.ReportService;

/** Every hour: households whose local time is the report hour get their students' daily reports (S-18.2). */
@Component
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class DailyReportJob {
    private final ReportService reports;
    private final Clock clock;

    @Scheduled(cron = "${uat.jobs.daily-report-cron:0 0 * * * *}", zone = "UTC")
    public void run() {
        int built = reports.runDue(clock.instant());
        if (built > 0) log.info("Daily reports built: {}", built);
    }
}
