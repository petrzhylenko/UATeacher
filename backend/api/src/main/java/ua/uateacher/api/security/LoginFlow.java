package ua.uateacher.api.security;

import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import ua.uateacher.common.security.AuthenticatedUser;
import ua.uateacher.common.security.RequestContext;
import ua.uateacher.common.util.Ids;
import ua.uateacher.contract.model.LoginChallengeResponse;
import ua.uateacher.contract.model.MeResponse;
import ua.uateacher.contract.model.TotpSetupResponse;
import ua.uateacher.contract.student.model.StudentMeResponse;
import ua.uateacher.service.AuthService;
import ua.uateacher.service.ParentService;
import ua.uateacher.service.StudentService;

/** The login steps of ARCH-06 §4: credential checks in {@link AuthService}, the session in {@link SessionLogin}. */
@Component
@RequiredArgsConstructor
public class LoginFlow {
    private final AuthService auth;
    private final SessionLogin session;
    private final ParentService parents;
    private final StudentService students;

    public LoginChallengeResponse parentPassword(String email, String password) {
        var accepted = auth.checkParentPassword(email, password);
        UUID challenge = session.startChallenge(accepted.accountId());
        return new LoginChallengeResponse(challenge, accepted.totpEnrolled(), !accepted.totpEnrolled());
    }

    public TotpSetupResponse parentTotpSetup(UUID challengeId) {
        var enrollment = auth.startTotpEnrollment(session.challengeAccount(challengeId));
        session.keepTotpSecret(challengeId, enrollment.sealedSecret());
        return new TotpSetupResponse(enrollment.secret(), enrollment.otpauthUri());
    }

    public MeResponse parentTotpSetupConfirm(UUID challengeId, String code) {
        AuthenticatedUser user = auth.confirmTotpEnrollment(
                session.challengeAccount(challengeId), session.totpSecret(challengeId), code);
        session.establish(user);
        return as(user, parents::me);
    }

    public MeResponse parentTotp(UUID challengeId, String code) {
        AuthenticatedUser user = auth.verifyParentTotp(session.challengeAccount(challengeId), code);
        session.establish(user);
        return as(user, parents::me);
    }

    public StudentMeResponse student(String username, String password) {
        AuthenticatedUser user = auth.loginStudent(username, password);
        session.establish(user);
        return as(user, students::me);
    }

    public void logout() {
        session.logout().ifPresent(auth::loggedOut);
    }

    /** Login endpoints run without a request context; the response is read as the user who just logged in. */
    private static <T> T as(AuthenticatedUser user, Supplier<T> body) {
        var ctx = new RequestContext.Context(user.actor(), user.householdId(), Ids.next());
        return RequestContext.callAs(ctx, body::get);
    }
}
