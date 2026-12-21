package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.notFound;
import static ua.uateacher.common.exception.ExceptionUtils.throwIf;

import java.time.Clock;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import ua.uateacher.common.domain.DeadLetterStatus;
import ua.uateacher.common.dto.DeadLetterResponse;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.util.Ids;
import ua.uateacher.messaging.producer.DeadLetterProducer;
import ua.uateacher.persistence.jpa.entity.DeadLetter;
import ua.uateacher.persistence.jpa.repository.DeadLetterRepository;
import ua.uateacher.service.DeadLetterService;
import ua.uateacher.service.mapper.AdminMapper;
import ua.uateacher.service.model.IncomingDeadLetter;
import ua.uateacher.service.validation.ValidationUtils;

@Service
@RequiredArgsConstructor
@Slf4j
public class DeadLetterServiceImpl implements DeadLetterService {
    private final DeadLetterRepository deadLetters;
    private final DeadLetterProducer producer;
    private final AdminMapper mapper;
    private final Clock clock;

    @Override
    @Transactional
    public void store(IncomingDeadLetter m) {
        DeadLetter d = deadLetters.insert(DeadLetter.builder()
                .id(Ids.next())
                .messageId(m.messageId())
                .type(Objects.nonNull(m.type()) ? m.type() : m.routingKey())
                .exchange(m.exchange())
                .routingKey(m.routingKey())
                .queue(m.queue())
                .reason(m.reason())
                .body(m.body())
                .status(DeadLetterStatus.NEW)
                .receivedAt(clock.instant())
                .build());
        log.warn(
                "Dead letter {} stored: message {} type={} queue={} reason={}",
                d.getId(),
                m.messageId(),
                m.type(),
                m.queue(),
                m.reason());
    }

    @Override
    @Transactional(readOnly = true)
    public List<DeadLetterResponse> list(String status) {
        var rows = Objects.isNull(status)
                ? deadLetters.findTop200ByOrderByReceivedAtDesc()
                : deadLetters.findTop200ByStatusOrderByReceivedAtDesc(parse(status));
        return mapper.deadLetters(rows);
    }

    @Override
    @Transactional
    public void replay(UUID id) {
        DeadLetter d = unresolved(id);
        producer.replay(d.getExchange(), d.getRoutingKey(), d.getBody(), d.getMessageId(), d.getType(), id);
        resolve(d, DeadLetterStatus.REPLAYED);
        log.info("Dead letter {} replayed to {}/{}", id, d.getExchange(), d.getRoutingKey());
    }

    @Override
    @Transactional
    public void discard(UUID id) {
        resolve(unresolved(id), DeadLetterStatus.DISCARDED);
        log.info("Dead letter {} discarded", id);
    }

    private void resolve(DeadLetter d, DeadLetterStatus status) {
        d.setStatus(status);
        d.setResolvedAt(clock.instant());
        deadLetters.save(d);
    }

    private DeadLetter unresolved(UUID id) {
        DeadLetter d = deadLetters.findById(id).orElseThrow(() -> notFound("DeadLetter"));
        throwIf(d.getStatus() != DeadLetterStatus.NEW, ErrorCode.DEAD_LETTER_RESOLVED, id);
        return d;
    }

    private static DeadLetterStatus parse(String status) {
        return ValidationUtils.parseEnum(DeadLetterStatus.class, status, "status");
    }
}
