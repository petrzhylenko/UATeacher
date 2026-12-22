package ua.uateacher.integration.telegram;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Predicate;

/** In-memory Telegram for tests and offline development: tests push updates and read what was sent. */
public class FakeTelegramClient implements TelegramClient {
    public record Sent(String chatId, String text) {}

    private final BlockingQueue<Update> updates = new LinkedBlockingQueue<>();
    private final List<Sent> sent = new CopyOnWriteArrayList<>();
    private volatile Predicate<String> failFor = chat -> false;
    private volatile boolean failRetryable = true;
    private long nextUpdateId = 1;

    /** A message from a Telegram user, as the bot would receive it. */
    public synchronized void receive(String chatId, String chatType, String fromUserId, String text) {
        updates.add(new Update(nextUpdateId++, chatId, chatType, fromUserId, text));
    }

    public List<Sent> sent() {
        return List.copyOf(sent);
    }

    public List<Sent> sentTo(String chatId) {
        return sent.stream().filter(s -> s.chatId().equals(chatId)).toList();
    }

    /** Makes {@link #sendMessage} fail for chats matching the predicate. */
    public void failFor(Predicate<String> chats, boolean retryable) {
        this.failFor = chats;
        this.failRetryable = retryable;
    }

    public void reset() {
        updates.clear();
        sent.clear();
        failFor = chat -> false;
        failRetryable = true;
    }

    @Override
    public List<Update> getUpdates(long offset, int timeoutSeconds) {
        List<Update> out = new ArrayList<>();
        try {
            Update first = updates.poll(Math.min(timeoutSeconds, 1), TimeUnit.SECONDS);
            if (first != null) out.add(first);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return out;
        }
        updates.drainTo(out);
        return out;
    }

    @Override
    public void sendMessage(String chatId, String text) {
        if (failFor.test(chatId)) throw new TelegramException("fake failure", failRetryable, null);
        sent.add(new Sent(chatId, text));
    }
}
