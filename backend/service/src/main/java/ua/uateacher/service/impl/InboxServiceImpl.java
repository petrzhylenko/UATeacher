package ua.uateacher.service.impl;

import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.persistence.jpa.repository.InboxMessageRepository;
import ua.uateacher.service.InboxService;

@Service
@RequiredArgsConstructor
@Slf4j
public class InboxServiceImpl implements InboxService {
    private final InboxMessageRepository inbox;

    @Override
    @Transactional
    public boolean firstTime(String consumer, UUID messageId) {
        boolean first = inbox.record(consumer, messageId) == 1;
        if (!first) log.info("Message {} already handled by {}: skipped", messageId, consumer);
        return first;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean processed(String consumer, UUID messageId) {
        return inbox.processed(consumer, messageId);
    }
}
