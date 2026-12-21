package ua.uateacher.integration.config.properties;

import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** S3-compatible object storage (D-29): SeaweedFS by default (D-80), any S3 endpoint works. */
@ConfigurationProperties("uat.s3")
public record S3Properties(String endpoint, String region, String accessKey, String secretKey, String bucketPrefix) {
    public String bucket(String logical) {
        return (Objects.requireNonNullElse(bucketPrefix, "")) + logical;
    }
}
