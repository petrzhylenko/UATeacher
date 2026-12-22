package ua.uateacher.api.telegram;

import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;
import ua.uateacher.integration.config.properties.TelegramProperties;
import ua.uateacher.integration.telegram.TelegramClient;
import ua.uateacher.service.ChannelBindingService;

/**
 * Long polling of the Telegram bot on one virtual thread (D-21: outbound only, nothing listens on the student PC).
 * Runs only when a Telegram client is configured. A failing poll backs off up to a minute.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class TelegramPoller implements SmartLifecycle {
    private final ObjectProvider<TelegramClient> telegram;
    private final ChannelBindingService bindings;
    private final TelegramProperties props;
    private volatile boolean running;
    private Thread thread;

    @Override
    public synchronized void start() {
        TelegramClient client = telegram.getIfAvailable();
        if (Objects.isNull(client) || running) return;
        running = true;
        thread = Thread.ofVirtual().name("telegram-poller").start(() -> loop(client));
        log.info("Telegram polling started");
    }

    @Override
    public synchronized void stop() {
        running = false;
        if (Objects.nonNull(thread)) thread.interrupt();
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void loop(TelegramClient client) {
        long offset = 0;
        long backoffMs = 1000;
        while (running) {
            try {
                List<TelegramClient.Update> updates = client.getUpdates(offset, props.pollTimeout());
                for (TelegramClient.Update u : updates) {
                    offset = Math.max(offset, u.updateId() + 1);
                    try {
                        bindings.onTelegramMessage(u.chatId(), u.chatType(), u.fromUserId(), u.text());
                    } catch (RuntimeException e) {
                        log.error("Telegram update {} not handled", u.updateId(), e);
                    }
                }
                backoffMs = 1000;
            } catch (RuntimeException e) {
                if (!running) break;
                log.warn("Telegram polling failed, retrying in {} ms: {}", backoffMs, e.getMessage());
                try {
                    Thread.sleep(backoffMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    break;
                }
                backoffMs = Math.min(backoffMs * 2, 60_000);
            }
            if (Thread.currentThread().isInterrupted()) break;
        }
        log.info("Telegram polling stopped");
    }
}
