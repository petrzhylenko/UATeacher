package ua.uateacher.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.NoSuchBucketException;
import software.amazon.awssdk.services.s3.model.S3Exception;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.domain.Buckets;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.common.util.Hashes;
import ua.uateacher.common.util.Ids;
import ua.uateacher.integration.config.properties.S3Properties;
import ua.uateacher.persistence.jpa.entity.MediaAsset;
import ua.uateacher.persistence.jpa.repository.MediaAssetRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.MediaService;

@Service
@RequiredArgsConstructor
@Slf4j
public class MediaServiceImpl implements MediaService {
    static final Duration RAW_MEDIA_RETENTION = Duration.ofDays(30);

    private final S3Client s3;
    private final S3Properties props;
    private final MediaAssetRepository assets;
    private final Clock clock;
    private final AuditService audit;

    /** Creates the buckets of ARCH-02 §16 if missing (T-01.6.1). */
    @EventListener(ApplicationReadyEvent.class)
    public void ensureBuckets() {
        for (String b : Buckets.ALL) {
            String name = props.bucket(b);
            try {
                s3.headBucket(r -> r.bucket(name));
                log.debug("Bucket {} exists", name);
            } catch (NoSuchBucketException e) {
                create(name);
            } catch (S3Exception e) {
                if (e.statusCode() != 404) throw e;
                create(name);
            }
        }
    }

    private void create(String bucket) {
        s3.createBucket(r -> r.bucket(bucket));
        log.info("Created bucket {}", bucket);
    }

    @Override
    @Transactional
    public MediaAsset put(
            UUID householdId,
            Actor actor,
            MediaKind kind,
            String logicalBucket,
            String objectKey,
            String contentType,
            byte[] bytes,
            Retention retention) {
        String bucket = props.bucket(logicalBucket);
        String sha = Hashes.sha256(bytes);
        s3.putObject(r -> r.bucket(bucket).key(objectKey).contentType(contentType), RequestBody.fromBytes(bytes));
        Optional<MediaAsset> existing = assets.findByBucketAndObjectKey(bucket, objectKey);
        if (existing.isPresent()) {
            MediaAsset a = existing.get();
            a.setSizeBytes(bytes.length);
            a.setSha256(sha);
            a.setContentType(contentType);
            a.setDeletedAt(null);
            log.debug("Replaced media {} ({} bytes) at {}/{}", a.getId(), bytes.length, bucket, objectKey);
            return assets.save(a);
        }
        Instant deleteAfter =
                retention == Retention.RAW_MEDIA_30D ? clock.instant().plus(RAW_MEDIA_RETENTION) : null;
        MediaAsset asset = assets.insert(MediaAsset.builder()
                .id(Ids.next())
                .householdId(householdId)
                .kind(kind)
                .bucket(bucket)
                .objectKey(objectKey)
                .contentType(contentType)
                .sizeBytes(bytes.length)
                .sha256(sha)
                .retentionClass(retention)
                .deleteAfter(deleteAfter)
                .createdByActor(actor)
                .build());
        log.debug(
                "Stored media {} {} ({} bytes, {}) at {}/{}",
                asset.getId(),
                kind,
                bytes.length,
                retention,
                bucket,
                objectKey);
        return asset;
    }

    @Override
    public Optional<MediaAsset> find(UUID id) {
        return assets.findById(id);
    }

    @Override
    public InputStream open(MediaAsset asset) {
        if (Objects.nonNull(asset.getDeletedAt()))
            throw new IllegalStateException("Media asset " + asset.getId() + " was purged");
        return s3.getObject(r -> r.bucket(asset.getBucket()).key(asset.getObjectKey()));
    }

    @Override
    public byte[] read(MediaAsset asset) {
        try (InputStream in = open(asset)) {
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @Override
    @Transactional
    public int purgeExpired() {
        List<MediaAsset> expired =
                assets.findTop500ByDeletedAtIsNullAndDeleteAfterBeforeOrderByDeleteAfter(clock.instant());
        for (MediaAsset a : expired) {
            s3.deleteObject(r -> r.bucket(a.getBucket()).key(a.getObjectKey()));
            a.setDeletedAt(clock.instant());
            assets.save(a);
            audit.record(
                    a.getHouseholdId(),
                    Actor.system("media-purge"),
                    AuditEntry.of(
                            "MEDIA_PURGED",
                            "MediaAsset",
                            a.getId(),
                            Map.of("kind", a.getKind().name())),
                    null);
        }
        if (!expired.isEmpty()) log.info("Purged {} expired media objects", expired.size());
        return expired.size();
    }
}
