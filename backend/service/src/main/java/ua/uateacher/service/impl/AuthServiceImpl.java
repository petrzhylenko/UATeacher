package ua.uateacher.service.impl;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;
import ua.uateacher.common.domain.ActorType;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.common.security.AuthenticatedUser;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.persistence.jpa.repository.StudentRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.AuditService;
import ua.uateacher.service.AuthService;
import ua.uateacher.service.config.properties.AuthProperties;
import ua.uateacher.service.security.Base32;
import ua.uateacher.service.security.LoginGuard;
import ua.uateacher.service.security.PasswordHashing;
import ua.uateacher.service.security.SecretCipher;
import ua.uateacher.service.security.Totp;

/**
 * Parent: password, then TOTP (set up at the first login). Student: username and password. An unknown login and a
 * wrong password give the same error after the same work, so the answer does not reveal which accounts exist.
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AuthServiceImpl implements AuthService {
    private static final List<String> PARENT_ROLES = List.of("PARENT", "ADMIN");

    private final UserAccountRepository accounts;
    private final ParentRepository parents;
    private final StudentRepository students;
    private final PasswordHashing hashing;
    private final SecretCipher cipher;
    private final LoginGuard guard;
    private final AuditService audit;
    private final AuthProperties props;
    private final TransactionTemplate tx;
    private final Clock clock;

    private volatile String dummyHash;

    @Override
    public PasswordAccepted checkParentPassword(String email, String password) {
        UserAccount account = checkPassword(email, password, PARENT_ROLES);
        return new PasswordAccepted(account.getId(), Objects.nonNull(account.getTotpSecretEnc()));
    }

    @Override
    public TotpEnrollment startTotpEnrollment(UUID accountId) {
        UserAccount account =
                accounts.findById(accountId).orElseThrow(() -> exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED));
        if (Objects.nonNull(account.getTotpSecretEnc()))
            throw exception(ErrorCode.INVALID_STATE, "Account", "TOTP_SET");
        byte[] secret = Totp.newSecret();
        String label = parents.findByUserAccountId(accountId)
                .map(p -> "parent-" + p.getId().toString().substring(0, 8))
                .orElse("parent");
        return new TotpEnrollment(
                Base32.encode(secret), Totp.uri(props.totpIssuer(), label, secret), cipher.encrypt(secret));
    }

    @Override
    public AuthenticatedUser confirmTotpEnrollment(UUID accountId, byte[] sealedSecret, String code) {
        UserAccount account =
                accounts.findById(accountId).orElseThrow(() -> exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED));
        guard.requireNotLocked(account);
        if (Objects.nonNull(account.getTotpSecretEnc()))
            throw exception(ErrorCode.INVALID_STATE, "Account", "TOTP_SET");
        OptionalLong step = Totp.verify(cipher.decrypt(sealedSecret), code, clock.instant(), null);
        if (step.isEmpty()) throw guard.failure(accountId, ErrorCode.INVALID_TOTP, "TOTP_SETUP_CODE");
        return tx.execute(s -> {
            UserAccount a = accounts.findById(accountId).orElseThrow();
            a.setTotpSecretEnc(sealedSecret);
            a.setTotpLastStep(step.getAsLong());
            audit.record(
                    a.getHouseholdId(),
                    parentActor(a).actor(),
                    AuditEntry.of("TOTP_ENROLLED", "UserAccount", a.getId(), Map.of()),
                    null);
            return succeed(a);
        });
    }

    @Override
    public AuthenticatedUser verifyParentTotp(UUID accountId, String code) {
        UserAccount account =
                accounts.findById(accountId).orElseThrow(() -> exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED));
        guard.requireNotLocked(account);
        if (Objects.isNull(account.getTotpSecretEnc())) throw exception(ErrorCode.LOGIN_CHALLENGE_EXPIRED);
        OptionalLong step = Totp.verify(
                cipher.decrypt(account.getTotpSecretEnc()), code, clock.instant(), account.getTotpLastStep());
        if (step.isEmpty()) throw guard.failure(accountId, ErrorCode.INVALID_TOTP, "TOTP_CODE");
        return tx.execute(s -> {
            UserAccount a = accounts.findById(accountId).orElseThrow();
            a.setTotpLastStep(step.getAsLong());
            return succeed(a);
        });
    }

    @Override
    public AuthenticatedUser loginStudent(String username, String password) {
        UserAccount account = checkPassword(username, password, List.of("STUDENT"));
        return tx.execute(s -> succeed(accounts.findById(account.getId()).orElseThrow()));
    }

    @Override
    public void loggedOut(AuthenticatedUser user) {
        audit.record(
                user.householdId(),
                user.actor(),
                AuditEntry.of("LOGOUT", "UserAccount", user.accountId(), Map.of()),
                null);
    }

    /** Password check shared by both flows; counts a wrong password against the account. */
    private UserAccount checkPassword(String login, String password, List<String> roles) {
        Optional<UserAccount> found = StringUtils.hasText(login)
                ? accounts.findByLogin(login.trim())
                        .filter(a -> roles.contains(a.getRole()) && "ACTIVE".equals(a.getStatus()))
                : Optional.empty();
        if (found.isEmpty() || !StringUtils.hasText(password)) {
            hashing.matches(Objects.requireNonNullElse(password, ""), dummyHash()); // same work as a real check
            throw exception(ErrorCode.INVALID_CREDENTIALS);
        }
        UserAccount account = found.get();
        guard.requireNotLocked(account);
        if (!hashing.matches(password, account.getPasswordHash()))
            throw guard.failure(account.getId(), ErrorCode.INVALID_CREDENTIALS, "PASSWORD");
        return account;
    }

    /** Completes a login inside the caller's transaction: counters reset, audit, the session principal. */
    private AuthenticatedUser succeed(UserAccount account) {
        guard.success(account);
        accounts.save(account);
        AuthenticatedUser user = "STUDENT".equals(account.getRole()) ? studentActor(account) : parentActor(account);
        audit.record(
                account.getHouseholdId(),
                user.actor(),
                AuditEntry.of("LOGIN_SUCCEEDED", "UserAccount", account.getId(), Map.of("role", account.getRole())),
                null);
        log.info("Account {} logged in as {}", account.getId(), account.getRole());
        return user;
    }

    private AuthenticatedUser parentActor(UserAccount a) {
        var parent = parents.findByUserAccountId(a.getId()).orElseThrow(() -> exception(ErrorCode.INVALID_CREDENTIALS));
        return new AuthenticatedUser(a.getId(), parent.getId(), ActorType.valueOf(a.getRole()), a.getHouseholdId());
    }

    private AuthenticatedUser studentActor(UserAccount a) {
        var student =
                students.findByUserAccountId(a.getId()).orElseThrow(() -> exception(ErrorCode.INVALID_CREDENTIALS));
        return new AuthenticatedUser(a.getId(), student.getId(), ActorType.STUDENT, a.getHouseholdId());
    }

    private String dummyHash() {
        if (Objects.isNull(dummyHash)) dummyHash = hashing.hash("not-a-real-password");
        return dummyHash;
    }
}
