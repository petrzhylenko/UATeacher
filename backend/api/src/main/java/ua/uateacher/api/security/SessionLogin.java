package ua.uateacher.api.security;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.Serial;
import java.io.Serializable;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.AuthenticatedUser;
import ua.uateacher.common.util.Ids;
import ua.uateacher.service.config.properties.AuthProperties;

/**
 * The session side of logging in (ARCH-05 §5.1): the parent's login challenge between password and TOTP, the
 * new session (new id, fixed idle timeout per role), and logout that invalidates the session on the server.
 */
@Component
@RequiredArgsConstructor
public class SessionLogin {
    static final String CHALLENGE = "uat.loginChallenge";

    private final SecurityContextRepository contexts;
    private final AuthProperties props;
    private final Clock clock;

    /** Between the parent's password and TOTP steps; holds the sealed TOTP secret during the first setup. */
    record Challenge(UUID id, UUID accountId, Instant expiresAt, byte[] sealedTotpSecret) implements Serializable {
        @Serial
        private static final long serialVersionUID = 1L;
    }

    public UUID startChallenge(UUID accountId) {
        HttpSession session = request().getSession(true);
        UUID id = Ids.next();
        session.setAttribute(
                CHALLENGE, new Challenge(id, accountId, clock.instant().plus(props.loginChallengeTimeout()), null));
        return id;
    }

    public UUID challengeAccount(UUID challengeId) {
        return challenge(challengeId).accountId();
    }

    public void keepTotpSecret(UUID challengeId, byte[] sealed) {
        Challenge c = challenge(challengeId);
        request().getSession().setAttribute(CHALLENGE, new Challenge(c.id(), c.accountId(), c.expiresAt(), sealed));
    }

    public byte[] totpSecret(UUID challengeId) {
        byte[] sealed = challenge(challengeId).sealedTotpSecret();
        if (Objects.isNull(sealed)) throw exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED);
        return sealed;
    }

    /** Starts the logged-in session: a new session id, the user in its security context, the idle timeout. */
    public void establish(AuthenticatedUser user) {
        HttpServletRequest req = request();
        HttpSession existing = req.getSession(false);
        if (Objects.nonNull(existing)) {
            existing.removeAttribute(CHALLENGE);
            req.changeSessionId(); // session fixation
        }
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(token(user));
        SecurityContextHolder.setContext(context);
        contexts.saveContext(context, req, response());
        Duration idle = user.role() == ActorType.STUDENT ? props.studentIdleTimeout() : props.parentIdleTimeout();
        req.getSession().setMaxInactiveInterval((int) idle.toSeconds());
    }

    /** Ends the session; returns who was logged in, if anyone. */
    public Optional<AuthenticatedUser> logout() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        Optional<AuthenticatedUser> user = Objects.nonNull(auth) && auth.getPrincipal() instanceof AuthenticatedUser u
                ? Optional.of(u)
                : Optional.empty();
        HttpSession session = request().getSession(false);
        if (Objects.nonNull(session)) session.invalidate();
        SecurityContextHolder.clearContext();
        return user;
    }

    static UsernamePasswordAuthenticationToken token(AuthenticatedUser user) {
        return UsernamePasswordAuthenticationToken.authenticated(
                user,
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.role().name())));
    }

    private Challenge challenge(UUID challengeId) {
        HttpSession session = request().getSession(false);
        if (Objects.isNull(session)
                || !(session.getAttribute(CHALLENGE) instanceof Challenge c)
                || !c.id().equals(challengeId)
                || c.expiresAt().isBefore(clock.instant())) throw exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED);
        return c;
    }

    private static ServletRequestAttributes attributes() {
        return (ServletRequestAttributes) RequestContextHolder.currentRequestAttributes();
    }

    private static HttpServletRequest request() {
        return attributes().getRequest();
    }

    private static HttpServletResponse response() {
        return Objects.requireNonNull(attributes().getResponse(), "No response bound to the request");
    }
}
