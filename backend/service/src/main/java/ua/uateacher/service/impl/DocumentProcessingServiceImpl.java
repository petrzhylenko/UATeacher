package ua.uateacher.service.impl;

import jakarta.annotation.PreDestroy;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.DocumentVersionStatus;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.DocumentVersion;
import ua.uateacher.persistence.jpa.repository.DocumentVersionRepository;
import ua.uateacher.service.DocumentPipeline;
import ua.uateacher.service.DocumentProcessingService;
import ua.uateacher.service.InboxService;
import ua.uateacher.service.config.properties.ContentProperties;

/**
 * A job only starts the work: a large book takes longer than a broker delivery may stay unacknowledged.
 * Workers are virtual threads, at most {@code uat.content.workers} at a time. The database status is the durable
 * state, so versions left PROCESSING by a restart are resumed at startup (D-86).
 */
@Service
@Slf4j
public class DocumentProcessingServiceImpl implements DocumentProcessingService {
    private static final Actor ACTOR = Actor.system("content-processor");

    private final DocumentVersionRepository versions;
    private final DocumentPipeline pipeline;
    private final InboxService inbox;
    private final TransactionTemplate tx;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();
    private final Semaphore slots;
    private final int workerCount;

    public DocumentProcessingServiceImpl(
            DocumentVersionRepository versions,
            DocumentPipeline pipeline,
            InboxService inbox,
            TransactionTemplate tx,
            ContentProperties props) {
        this.versions = versions;
        this.pipeline = pipeline;
        this.inbox = inbox;
        this.tx = tx;
        this.workerCount = props.workerCount();
        this.slots = new Semaphore(workerCount);
    }

    @Override
    public void start(UUID messageId, UUID versionId) {
        Boolean begin = tx.execute(s -> {
            if (!inbox.firstTime(CONSUMER, messageId)) return false;
            DocumentVersion v = versions.findLockedById(versionId).orElse(null);
            if (Objects.isNull(v)) {
                log.warn("Processing job {} for unknown version {}: ignored", messageId, versionId);
                return false;
            }
            if (v.getStatus() != DocumentVersionStatus.UPLOADED) {
                log.info(
                        "Processing job {}: version {} is {}, not UPLOADED: ignored",
                        messageId,
                        versionId,
                        v.getStatus());
                return false;
            }
            v.setStatus(DocumentVersionStatus.PROCESSING);
            versions.save(v);
            return true;
        });
        if (Boolean.TRUE.equals(begin)) {
            log.info("Processing job {}: version {} marked PROCESSING", messageId, versionId);
            submit(versionId, RequestContext.householdId(), RequestContext.correlationId());
        }
    }

    private record Interrupted(UUID versionId, UUID householdId) {}

    @EventListener(ApplicationReadyEvent.class)
    public void resumeInterrupted() {
        List<Interrupted> interrupted = tx.execute(s -> versions.findByStatus(DocumentVersionStatus.PROCESSING).stream()
                .map(v -> new Interrupted(v.getId(), v.getDocument().getHouseholdId()))
                .toList());
        if (Objects.isNull(interrupted) || interrupted.isEmpty()) return;
        log.info("Resuming {} document version(s) interrupted by a restart", interrupted.size());
        for (Interrupted i : interrupted) submit(i.versionId(), i.householdId(), Ids.next());
    }

    private void submit(UUID versionId, UUID householdId, UUID correlationId) {
        var ctx = new RequestContext.Context(ACTOR, householdId, correlationId);
        workers.submit(() -> {
            if (slots.availablePermits() == 0)
                log.info("Version {} waits for a free worker ({} busy)", versionId, workerCount);
            slots.acquireUninterruptibly();
            try {
                RequestContext.runAs(ctx, () -> pipeline.process(versionId));
            } catch (RuntimeException e) {
                log.error("Worker for version {} failed unexpectedly", versionId, e);
            } finally {
                slots.release();
            }
        });
    }

    @PreDestroy
    void stop() throws InterruptedException {
        workers.shutdownNow();
        if (!workers.awaitTermination(10, TimeUnit.SECONDS))
            log.warn("Document workers did not stop in 10 s; their versions resume at the next start");
    }
}
