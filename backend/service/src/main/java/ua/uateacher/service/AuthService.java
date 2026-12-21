package ua.uateacher.service;

import java.util.UUID;
import ua.uateacher.common.security.AuthenticatedUser;

/**
 * Credential checks of the login flows (ARCH-06 §4). The web layer keeps the session; this service checks
 * passwords and one-time codes, counts failures, locks accounts and audits every outcome.
 */
public interface AuthService {
    /** The parent's password was right; the second factor is still to come. */
    record PasswordAccepted(UUID accountId, boolean totpEnrolled) {}

    /** A new TOTP secret for the authenticator app; {@code sealedSecret} is what the session keeps meanwhile. */
    record TotpEnrollment(String secret, String otpauthUri, byte[] sealedSecret) {}

    PasswordAccepted checkParentPassword(String email, String password);

    TotpEnrollment startTotpEnrollment(UUID accountId);

    AuthenticatedUser confirmTotpEnrollment(UUID accountId, byte[] sealedSecret, String code);

    AuthenticatedUser verifyParentTotp(UUID accountId, String code);

    AuthenticatedUser loginStudent(String username, String password);

    void loggedOut(AuthenticatedUser user);
}
