package ua.uateacher.service;

import java.io.InputStream;
import java.util.Optional;
import java.util.UUID;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.MediaKind;
import ua.uateacher.common.domain.Retention;
import ua.uateacher.persistence.jpa.entity.MediaAsset;

/** Every binary goes through a MediaAsset with a retention class (X7, S-01.6). */
public interface MediaService {
    /** Stores the bytes and records the asset in the caller's transaction; the same key replaces the object. */
    MediaAsset put(
            UUID householdId,
            Actor actor,
            MediaKind kind,
            String logicalBucket,
            String objectKey,
            String contentType,
            byte[] bytes,
            Retention retention);

    Optional<MediaAsset> find(UUID id);

    InputStream open(MediaAsset asset);

    byte[] read(MediaAsset asset);

    /** Deletes expired objects, keeps the row as a tombstone, audits each purge (T-01.6.3). */
    int purgeExpired();
}
