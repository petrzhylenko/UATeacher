package ua.uateacher.service.support;

import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;
import ua.uateacher.common.domain.ConsentType;

/**
 * Current versions of the consent texts and of the data-processing notice (ARCH-05 §7.3, P10). The Ukrainian texts
 * live in the console's i18n under the same version; a new text means a new version here.
 */
@Component
public class ConsentCatalog {
    public static final String TEXT_VERSION = "2026-12-v1";
    public static final String DATA_NOTICE_VERSION = "2026-12-v1";

    /** The milestone in which a feature starts to use each consent (ARCH-03). */
    private static final Map<ConsentType, String> NEEDED_FROM = Map.of(
            ConsentType.DEVICE_MONITORING, "M2",
            ConsentType.MICROPHONE, "M3",
            ConsentType.CLOUD_SPEECH, "M3",
            ConsentType.MEDIA_RETENTION, "M3",
            ConsentType.CAMERA_PRESENCE, "M4",
            ConsentType.CAMERA_READING, "M4");

    public List<ConsentType> types() {
        return List.of(ConsentType.values());
    }

    public String textVersion(ConsentType type) {
        return TEXT_VERSION;
    }

    public String neededFrom(ConsentType type) {
        return NEEDED_FROM.get(type);
    }

    public String dataNoticeVersion() {
        return DATA_NOTICE_VERSION;
    }
}
