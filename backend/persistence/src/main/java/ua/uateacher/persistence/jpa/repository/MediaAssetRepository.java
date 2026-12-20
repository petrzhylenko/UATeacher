package ua.uateacher.persistence.jpa.repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import ua.uateacher.persistence.jpa.entity.MediaAsset;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, UUID>, WithInsert<MediaAsset> {
    Optional<MediaAsset> findByBucketAndObjectKey(String bucket, String objectKey);

    /** Raw media past its retention that was not purged yet (T-01.6.3). */
    List<MediaAsset> findTop500ByDeletedAtIsNullAndDeleteAfterBeforeOrderByDeleteAfter(Instant now);
}
