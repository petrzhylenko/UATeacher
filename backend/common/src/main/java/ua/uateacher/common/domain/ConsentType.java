package ua.uateacher.common.domain;

/** Consents a parent grants for the student (ARCH-05 §7.3); none is required in M1 (D-74). */
public enum ConsentType {
    DEVICE_MONITORING,
    MICROPHONE,
    CLOUD_SPEECH,
    CAMERA_PRESENCE,
    CAMERA_READING,
    MEDIA_RETENTION
}
