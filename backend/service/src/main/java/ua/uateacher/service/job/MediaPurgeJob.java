package ua.uateacher.service.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.uateacher.service.MediaService;

/** Nightly purge of raw media past its retention (T-01.6.3). */
@Component
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class MediaPurgeJob {
    private final MediaService media;

    @Scheduled(cron = "${uat.jobs.media-purge-cron:0 15 3 * * *}", zone = "Europe/Kyiv")
    public void purge() {
        log.info("Media purge started");
        int purged = media.purgeExpired();
        log.info("Media purge finished: {} object(s)", purged);
    }
}
