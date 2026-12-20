package ua.uateacher.common.security;

/**
 * How web requests are authenticated. {@code DEV_STUB} treats every request as the configured dev parent; it
 * exists only until E-02 (sessions, TOTP) and is refused in the {@code prod} profile.
 */
public enum AuthMode {
    DEV_STUB,
    SESSION
}
