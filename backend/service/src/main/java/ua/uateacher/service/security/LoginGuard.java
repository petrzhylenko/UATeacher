package ua.uateacher.service.security;

import static ua.uateacher.common.exception.ExceptionUtils.exception;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import ua.uateacher.common.domain.Actor;
import ua.uateacher.common.domain.AuditEntry;
import ua.uateacher.common.exception.ErrorCode;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.AuditService;

/**
 * Failed-login counting and lockout (ARCH-05 §5.1): 5 failures lock the account for 5 minutes, and each further
 * lockout doubles (up to a day). Failures are written in their own transaction, so they stay recorded although
 * the request itself fails.
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class LoginGuard {
    static final int MAX_FAILURES = 5;
    static final Duration FIRST_LOCKOUT = Duration.ofMinutes(5);
    static final Duration MAX_LOCKOUT = Duration.ofDays(1);

    private final UserAccountRepository accounts;
    private final AuditService audit;
    private final PlatformTransactionManager txManager;
    private final Clock clock;

    public void requireNotLocked(UserAccount account) {
        Instant until = account.getLockedUntil();
        if (Objects.nonNull(until) && until.isAfter(clock.instant())) throw exception(ErrorCode.LOGIN_LOCKED);
    }

    /** Counts a failure (wrong password or code) and throws the matching error. */
    public RuntimeException failure(UUID accountId, ErrorCode code, String reason) {
        TransactionTemplate tx = new TransactionTemplate(txManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        boolean locked = Boolean.TRUE.equals(tx.execute(s -> {
            UserAccount a = accounts.findById(accountId).orElseThrow();
            a.setFailedLoginCount(a.getFailedLoginCount() + 1);
            boolean lock = a.getFailedLoginCount() >= MAX_FAILURES;
            Map<String, Object> details = Map.of("reason", reason, "failures", a.getFailedLoginCount());
            if (lock) {
                Duration d = lockout(a.getLockoutLevel());
                a.setLockedUntil(clock.instant().plus(d));
                a.setLockoutLevel(a.getLockoutLevel() + 1);
                a.setFailedLoginCount(0);
                details = Map.of("reason", reason, "lockedForSeconds", d.toSeconds());
            }
            accounts.save(a);
            audit.record(
                    a.getHouseholdId(),
                    Actor.system("auth"),
                    AuditEntry.of(lock ? "LOGIN_LOCKED" : "LOGIN_FAILED", "UserAccount", a.getId(), details),
                    null);
            return lock;
        }));
        if (locked) log.warn("Account {} locked after repeated login failures", accountId);
        else log.info("Login failure for account {} ({})", accountId, reason);
        return exception(locked ? ErrorCode.LOGIN_LOCKED : code);
    }

    /** Resets the counters after a complete login. Runs in the caller's transaction. */
    public void success(UserAccount account) {
        account.setFailedLoginCount(0);
        account.setLockoutLevel(0);
        account.setLockedUntil(null);
        account.setLastLoginAt(clock.instant());
    }

    static Duration lockout(int level) {
        Duration d = FIRST_LOCKOUT.multipliedBy(1L << Math.min(level, 20));
        return d.compareTo(MAX_LOCKOUT) > 0 ? MAX_LOCKOUT : d;
    }
}
