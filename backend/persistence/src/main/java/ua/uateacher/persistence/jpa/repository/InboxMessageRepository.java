package ua.uateacher.persistence.jpa.repository;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import ua.uateacher.persistence.jpa.entity.InboxMessage;

public interface InboxMessageRepository extends JpaRepository<InboxMessage, InboxMessage.Key> {
    /** @return 1 if recorded now, 0 if the consumer had already processed the message */
    @Modifying
    @Query(value = """
            INSERT INTO platform.inbox_message (consumer, message_id) VALUES (:consumer, :messageId)
            ON CONFLICT DO NOTHING
            """, nativeQuery = true)
    int record(String consumer, UUID messageId);

    default boolean processed(String consumer, UUID messageId) {
        return existsById(new InboxMessage.Key(consumer, messageId));
    }
}
