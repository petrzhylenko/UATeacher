package ua.uateacher.service.bootstrap;

import java.util.Arrays;
import java.util.Locale;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationStartedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import tools.jackson.databind.node.JsonNodeFactory;
import ua.uateacher.common.security.AuthMode;
import ua.uateacher.persistence.jpa.entity.Household;
import ua.uateacher.persistence.jpa.entity.Parent;
import ua.uateacher.persistence.jpa.entity.UserAccount;
import ua.uateacher.persistence.jpa.repository.HouseholdRepository;
import ua.uateacher.persistence.jpa.repository.ParentRepository;
import ua.uateacher.persistence.jpa.repository.UserAccountRepository;
import ua.uateacher.service.config.properties.AuthProperties;
import ua.uateacher.service.security.PasswordHashing;

/**
 * Dev and test profiles only (never prod): creates the configured household and parent once. With
 * {@code uat.auth.dev.parent-email} and {@code parent-password} set, the parent can log in for real; the
 * password is set while the account has none, so a later change of the configured value does not reset it.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class DevDataInitializer {
    static final String NO_LOGIN = "!dev-stub-no-login";

    private final AuthProperties props;
    private final Environment env;
    private final HouseholdRepository households;
    private final UserAccountRepository accounts;
    private final ParentRepository parents;
    private final PasswordHashing hashing;

    @EventListener(ApplicationStartedEvent.class)
    @Transactional
    public void ensureDevParent() {
        boolean prod = Arrays.asList(env.getActiveProfiles()).contains("prod");
        if (prod && props.mode() == AuthMode.DEV_STUB)
            throw new IllegalStateException("uat.auth.mode=DEV_STUB is not allowed in the prod profile");
        var dev = props.dev();
        if (prod || Objects.isNull(dev) || Objects.isNull(dev.householdId())) return;
        if (!households.existsById(dev.householdId())) {
            households.save(Household.builder()
                    .id(dev.householdId())
                    .name(dev.householdName())
                    .build());
            log.info("Dev household {} created", dev.householdId());
        }
        boolean canLogin = StringUtils.hasText(dev.parentEmail()) && StringUtils.hasText(dev.parentPassword());
        UserAccount account = accounts.findById(dev.parentId()).orElse(null);
        if (Objects.isNull(account)) {
            accounts.save(UserAccount.builder()
                    .id(dev.parentId())
                    .householdId(dev.householdId())
                    .username(
                            canLogin
                                    ? dev.parentEmail().trim().toLowerCase(Locale.ROOT)
                                    : "dev-parent-" + dev.parentId().toString().substring(0, 8))
                    .passwordHash(canLogin ? hashing.hash(dev.parentPassword()) : NO_LOGIN)
                    .role("PARENT")
                    .status("ACTIVE")
                    .build());
        } else if (canLogin && NO_LOGIN.equals(account.getPasswordHash())) {
            account.setUsername(dev.parentEmail().trim().toLowerCase(Locale.ROOT));
            account.setPasswordHash(hashing.hash(dev.parentPassword()));
            accounts.save(account);
            log.info("Dev parent {} can now log in", dev.parentId());
        }
        if (!parents.existsById(dev.parentId())) {
            parents.insert(Parent.builder()
                    .id(dev.parentId())
                    .householdId(dev.householdId())
                    .userAccountId(dev.parentId())
                    .displayName(dev.parentName())
                    .email(canLogin ? dev.parentEmail().trim().toLowerCase(Locale.ROOT) : null)
                    .notificationPrefs(JsonNodeFactory.instance.objectNode())
                    .build());
            log.info("Dev parent {} created", dev.parentId());
        }
        if (props.mode() == AuthMode.DEV_STUB)
            log.warn("DEV_STUB authentication: every parent request acts as parent {}", dev.parentId());
    }
}
