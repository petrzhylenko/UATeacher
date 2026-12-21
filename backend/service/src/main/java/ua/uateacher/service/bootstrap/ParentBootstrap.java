package ua.uateacher.service.bootstrap;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.node.JsonNodeFactory;
import ua.uateacher.common.util.Ids;
import ua.uateacher.persistence.jpa.entity.Household;
import ua.uateacher.persistence.jpa.entity.Parent;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.security.PasswordHashing;

/**
 * Creates the household and its first parent (T-02.1.3) when started with {@code --uat.bootstrap.parent-email=…}
 * (plus {@code household-name}, {@code parent-name}); the password comes from {@code UAT_BOOTSTRAP_PASSWORD}, never
 * from the command line. Idempotent: an existing account with that e-mail is left unchanged. TOTP is set up at the
 * parent's first login; the student is created later in the onboarding wizard.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class ParentBootstrap {
    static final int MIN_PARENT_PASSWORD = 10; // ARCH-05 §5.1

    private final Environment env;
    private final HouseholdRepository households;
    private final UserAccountRepository accounts;
    private final ParentRepository parents;
    private final PasswordHashing hashing;

    @EventListener(ApplicationStartedEvent.class)
    @Transactional
    public void bootstrap() {
        String email = env.getProperty("uat.bootstrap.parent-email");
        if (!StringUtils.hasText(email)) return;
        String login = email.trim().toLowerCase(Locale.ROOT);
        if (accounts.findByLogin(login).isPresent()) {
            log.info("Bootstrap: the parent account exists already; nothing changed");
            return;
        }
        String password = env.getProperty("UAT_BOOTSTRAP_PASSWORD", "");
        if (password.length() < MIN_PARENT_PASSWORD)
            throw new IllegalStateException(
                    "Bootstrap needs UAT_BOOTSTRAP_PASSWORD with at least " + MIN_PARENT_PASSWORD + " characters");
        Household household = households.save(Household.builder()
                .id(Ids.next())
                .name(env.getProperty("uat.bootstrap.household-name", "Родина"))
                .build());
        UserAccount account = accounts.insert(UserAccount.builder()
                .id(Ids.next())
                .householdId(household.getId())
                .username(login)
                .passwordHash(hashing.hash(password))
                .role("PARENT")
                .status("ACTIVE")
                .build());
        parents.insert(Parent.builder()
                .id(Ids.next())
                .householdId(household.getId())
                .userAccountId(account.getId())
                .displayName(env.getProperty("uat.bootstrap.parent-name", "Батьки"))
                .email(login)
                .notificationPrefs(JsonNodeFactory.instance.objectNode())
                .build());
        log.info("Bootstrap: household {} and its first parent created", household.getId());
    }
}
