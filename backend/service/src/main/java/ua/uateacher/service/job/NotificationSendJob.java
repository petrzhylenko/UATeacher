package ua.uateacher.service.job;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import ua.uateacher.service.NotificationService;

/** Sends due parent notifications every few seconds (S-18.1); retries are due again after their backoff. */
@Component
@ConditionalOnProperty(name = "uat.jobs.scheduling", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class NotificationSendJob {
    private final NotificationService notifications;

    @Scheduled(fixedDelayString = "${uat.jobs.notification-send-delay:5000}")
    public void run() {
        try {
            int sent = notifications.sendDue();
            if (sent > 0) log.debug("{} notification(s) sent", sent);
        } catch (RuntimeException e) {
            log.error("Notification sending failed", e);
        }
    }
}
