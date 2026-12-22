package ua.uateacher.integration.telegram;

import java.util.List;

/**
 * The Telegram Bot API as the backend uses it: outbound long polling for updates and plain-text messages (D-21, no
 * inbound webhook on the student PC).
 */
public interface TelegramClient {
    /** Updates after {@code offset}, waiting up to {@code timeoutSeconds} for the first one. */
    List<Update> getUpdates(long offset, int timeoutSeconds);

    /** Sends plain text (no parse mode: model text is never interpreted as markup, ARCH-09 §8.6). */
    void sendMessage(String chatId, String text);

    /** An incoming message; {@code chatType} is {@code private}, {@code group}, {@code supergroup} or {@code channel}. */
    record Update(long updateId, String chatId, String chatType, String fromUserId, String text) {}

    /** A failed call; {@code retryable} is false for errors that will not go away (a blocked bot, a bad chat). */
    class TelegramException extends RuntimeException {
        private final boolean retryable;

        public TelegramException(String message, boolean retryable, Throwable cause) {
            super(message, cause);
            this.retryable = retryable;
        }

        public boolean retryable() {
            return retryable;
        }
    }
}
